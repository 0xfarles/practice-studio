package com.studio.fm9.sysex;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pure-Java 25 macOS USB CoreMIDI transport ({@code java.lang.foreign} Panama FFM directly over
 * {@code /System/Library/Frameworks/CoreMIDI.framework/CoreMIDI}) for the Fractal FM9.
 *
 * <p>Why direct Panama FFM instead of {@code javax.sound.midi} on macOS:
 * OpenJDK's macOS {@code libjsound.dylib} {@code MIDI_OUT_SendLongMessage} has a native bug where
 * {@code MIDISend} is only invoked when {@code MIDIPacketListAdd} overflows its 8 KB packet buffer,
 * silently dropping every normal-sized SysEx frame (&lt; 8 KB). Calling {@code CoreMIDI.framework}
 * directly via Java 25 FFM requires zero third-party native dependencies, spawns zero non-daemon
 * Java Sound dispatcher threads, and reassembles multi-packet USB SysEx bursts ({@code 0x01 0x2E}
 * 755-byte grid dumps and {@code 0x1F} {@code 0x74/0x75/0x76} block dumps) deterministically.
 */
public final class CoreMidiFm9Transport implements Fm9MidiTransport {

    private static final Logger LOG = LoggerFactory.getLogger(CoreMidiFm9Transport.class);
    public static final long RECONNECT_SCAN_INTERVAL_MS = 2500L;
    public static final long DEFAULT_SETTLE_MS = 270L;
    public static final long TOPOLOGY_CELL_PACE_MS = 45L;
    public static final long TOPOLOGY_SETTLE_MS = 220L;
    public static final long MIN_INTER_FRAME_GAP_MS = 14L;

    private static final boolean IS_MAC = System.getProperty("os.name", "")
            .toLowerCase(Locale.ROOT).contains("mac");
    private static final boolean IS_ARM64 = System.getProperty("os.arch", "")
            .toLowerCase(Locale.ROOT).contains("aarch64")
            || System.getProperty("os.arch", "").toLowerCase(Locale.ROOT).contains("arm");
    private static final int K_CF_STRING_ENCODING_UTF8 = 0x08000100;
    private static final int MAX_SYSEX_BYTES = 65536;
    private static final long TX_PKTLIST_BYTES = 8192L;

    public record EndpointSummary(String direction, int endpointRef, String name, String displayName, String manufacturer) {
    }

    private final String portMatchSubstring;
    private final LinkedBlockingQueue<byte[]> inbox = new LinkedBlockingQueue<>(512);
    private final Object ioLock = new Object();

    // Accessed exclusively on CoreMIDI's single high-priority receive thread for this port
    private final ByteArrayOutputStream rxSysexBuf = new ByteArrayOutputStream(1024);
    private boolean rxInSysex = false;
    private volatile long rxPacketsSeen = 0L;
    private volatile long rxBytesSeen = 0L;
    private volatile String lastRxError = "";

    private Arena portArena;
    private int inputPortRef = 0;
    private int outputPortRef = 0;
    private int connectedSourceRef = 0;
    private int connectedDestRef = 0;
    private String activePortDescription = "Disconnected";
    private long lastScanMillis = 0L;
    private long lastTxMillis = 0L;
    private int consecutiveTimeouts = 0;
    private volatile boolean closed;

    public CoreMidiFm9Transport() {
        this("FM9");
    }

    public CoreMidiFm9Transport(String portMatchSubstring) {
        this.portMatchSubstring = (portMatchSubstring == null || portMatchSubstring.isBlank())
                ? "fm9"
                : portMatchSubstring.strip().toLowerCase(Locale.ROOT);
    }

    /** Lists all currently online macOS CoreMIDI sources and destinations for diagnostics. */
    public static List<EndpointSummary> listEndpoints() {
        if (!IS_MAC || !NativeCoreMidi.AVAILABLE || NativeCoreMidi.sharedClientRef() == 0) {
            return List.of();
        }
        List<EndpointSummary> out = new ArrayList<>();
        long numSrc = NativeCoreMidi.getNumberOfSources();
        for (long i = 0; i < numSrc; i++) {
            int ref = NativeCoreMidi.getSource(i);
            if (ref != 0) {
                out.add(new EndpointSummary(
                        "SOURCE (IN)",
                        ref,
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_NAME),
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_DISPLAY_NAME),
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_MANUFACTURER)));
            }
        }
        long numDst = NativeCoreMidi.getNumberOfDestinations();
        for (long i = 0; i < numDst; i++) {
            int ref = NativeCoreMidi.getDestination(i);
            if (ref != 0) {
                out.add(new EndpointSummary(
                        "DEST (OUT)",
                        ref,
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_NAME),
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_DISPLAY_NAME),
                        NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_MANUFACTURER)));
            }
        }
        return List.copyOf(out);
    }

    @Override
    public boolean isConnected() {
        if (closed) {
            return false;
        }
        synchronized (ioLock) {
            return ensureOpenLocked();
        }
    }

    @Override
    public String portDescription() {
        synchronized (ioLock) {
            return activePortDescription;
        }
    }

    public String rxDiagnostics() {
        return "packets=" + rxPacketsSeen + ", bytes=" + rxBytesSeen
                + (lastRxError.isEmpty() ? "" : ", lastErr=" + lastRxError);
    }

    @Override
    public long postWriteSettleMillis() {
        return DEFAULT_SETTLE_MS;
    }

    @Override
    public long topologyCellPaceMillis() {
        return TOPOLOGY_CELL_PACE_MS;
    }

    @Override
    public long postTopologySettleMillis() {
        return TOPOLOGY_SETTLE_MS;
    }

    @Override
    public void send(byte[] frame) {
        byte[] full = Fm9SysexProtocol.fromTransport(frame);
        Fm9WireGuard.assertSafe(full);
        synchronized (ioLock) {
            if (closed || !ensureOpenLocked()) {
                throw new IllegalStateException("FM9 USB-MIDI is not connected");
            }
            transmitLocked(full);
        }
    }

    @Override
    public List<byte[]> transact(
            byte[] request,
            Predicate<byte[]> isTerminalReply,
            long firstReplyTimeoutMs,
            long quietTimeoutMs
    ) {
        byte[] fullReq = Fm9SysexProtocol.fromTransport(request);
        Fm9WireGuard.assertSafe(fullReq);

        synchronized (ioLock) {
            if (closed || !ensureOpenLocked()) {
                return List.of();
            }
            inbox.clear();
            try {
                transmitLocked(fullReq);
            } catch (RuntimeException e) {
                LOG.warn("FM9 CoreMIDI transmit failed ({}), resetting endpoints", e.getMessage());
                closePortsLocked();
                return List.of();
            }

            List<byte[]> replies = new ArrayList<>();
            long deadline = System.currentTimeMillis() + Math.max(50L, firstReplyTimeoutMs);
            while (true) {
                long waitMs = deadline - System.currentTimeMillis();
                if (waitMs <= 0L) {
                    break;
                }
                byte[] rx;
                try {
                    rx = inbox.poll(waitMs, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (rx == null) {
                    break;
                }
                replies.add(rx);
                if (isTerminalReply != null && isTerminalReply.test(rx)) {
                    break;
                }
                deadline = System.currentTimeMillis() + Math.max(15L, quietTimeoutMs);
            }

            if (replies.isEmpty()) {
                consecutiveTimeouts++;
                if (consecutiveTimeouts >= 4) {
                    LOG.warn("4 consecutive silent FM9 requests — resetting CoreMIDI endpoints");
                    closePortsLocked();
                }
            } else {
                consecutiveTimeouts = 0;
            }
            return List.copyOf(replies);
        }
    }

    private void transmitLocked(byte[] fullFrame) {
        long now = System.currentTimeMillis();
        long elapsed = now - lastTxMillis;
        if (elapsed < MIN_INTER_FRAME_GAP_MS) {
            try {
                Thread.sleep(MIN_INTER_FRAME_GAP_MS - elapsed);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        int err = NativeCoreMidi.midiSendSysexBlocking(connectedDestRef, fullFrame, 1500L);
        if (err != 0) {
            throw new IllegalStateException("CoreMIDI MIDISendSysex failed with status=" + err);
        }
        lastTxMillis = System.currentTimeMillis();
    }

    private boolean ensureOpenLocked() {
        if (closed) {
            return false;
        }
        if (!IS_MAC || !NativeCoreMidi.AVAILABLE) {
            activePortDescription = "CoreMIDI unavailable";
            return false;
        }
        int client = NativeCoreMidi.sharedClientRef();
        if (client == 0) {
            activePortDescription = "CoreMIDI client init failed";
            return false;
        }
        if (inputPortRef != 0 && outputPortRef != 0 && connectedSourceRef != 0 && connectedDestRef != 0) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now - lastScanMillis < RECONNECT_SCAN_INTERVAL_MS) {
            return false;
        }
        lastScanMillis = now;
        closePortsLocked();

        int foundSrc = 0;
        String foundSrcName = "";
        long numSrc = NativeCoreMidi.getNumberOfSources();
        for (long i = 0; i < numSrc; i++) {
            int ref = NativeCoreMidi.getSource(i);
            if (ref == 0) {
                continue;
            }
            String name = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_NAME);
            String disp = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_DISPLAY_NAME);
            String mfr = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_MANUFACTURER);
            String hay = (name + " " + disp + " " + mfr).toLowerCase(Locale.ROOT);
            if (hay.contains(portMatchSubstring)) {
                foundSrc = ref;
                foundSrcName = !name.isBlank() ? name : disp;
                break;
            }
        }

        int foundDst = 0;
        String foundDstName = "";
        long numDst = NativeCoreMidi.getNumberOfDestinations();
        for (long i = 0; i < numDst; i++) {
            int ref = NativeCoreMidi.getDestination(i);
            if (ref == 0) {
                continue;
            }
            String name = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_NAME);
            String disp = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_DISPLAY_NAME);
            String mfr = NativeCoreMidi.getStringProperty(ref, NativeCoreMidi.PROP_MANUFACTURER);
            String hay = (name + " " + disp + " " + mfr).toLowerCase(Locale.ROOT);
            if (hay.contains(portMatchSubstring)) {
                foundDst = ref;
                foundDstName = !name.isBlank() ? name : disp;
                break;
            }
        }

        if (foundSrc == 0 || foundDst == 0) {
            activePortDescription = "FM9 USB-MIDI not found (check USB or close browser WebUSB)";
            return false;
        }

        Arena arena = Arena.ofShared();
        try {
            MethodHandle upcallTarget = MethodHandles.lookup().findVirtual(
                    CoreMidiFm9Transport.class,
                    "onMidiReadPacketList",
                    MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)
            ).bindTo(this);
            MemorySegment readProcStub = Linker.nativeLinker().upcallStub(
                    upcallTarget,
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    arena
            );

            int inPort = NativeCoreMidi.createInputPort(client, "PracticeStudio-FM9-In", readProcStub);
            int outPort = NativeCoreMidi.createOutputPort(client, "PracticeStudio-FM9-Out");
            if (inPort == 0 || outPort == 0) {
                if (inPort != 0) {
                    NativeCoreMidi.disposePort(inPort);
                }
                if (outPort != 0) {
                    NativeCoreMidi.disposePort(outPort);
                }
                arena.close();
                activePortDescription = "CoreMIDI port creation failed";
                return false;
            }

            rxSysexBuf.reset();
            rxInSysex = false;
            int connErr = NativeCoreMidi.connectSource(inPort, foundSrc);
            if (connErr != 0) {
                NativeCoreMidi.disposePort(inPort);
                NativeCoreMidi.disposePort(outPort);
                arena.close();
                activePortDescription = "CoreMIDI connect failed (OSStatus=" + connErr + ")";
                return false;
            }

            this.portArena = arena;
            this.inputPortRef = inPort;
            this.outputPortRef = outPort;
            this.connectedSourceRef = foundSrc;
            this.connectedDestRef = foundDst;
            this.consecutiveTimeouts = 0;
            this.activePortDescription = !foundDstName.isBlank() ? foundDstName : foundSrcName;
            LOG.info("Connected to Fractal FM9 via native CoreMIDI FFM (port={}, src={}, dst={})",
                    activePortDescription, foundSrc, foundDst);
            return true;
        } catch (Throwable t) {
            LOG.warn("Failed to open native CoreMIDI FFM transport: {}", t.toString());
            arena.close();
            activePortDescription = "CoreMIDI error (" + t.getMessage() + ")";
            return false;
        }
    }

    /**
     * Invoked on CoreMIDI's high-priority receive thread whenever MIDI 1.0 packets arrive
     * from the connected FM9 USB source.
     */
    @SuppressWarnings("unused")
    private void onMidiReadPacketList(
            MemorySegment pktListPtr,
            MemorySegment readProcRefCon,
            MemorySegment srcConnRefCon
    ) {
        if (closed || pktListPtr.equals(MemorySegment.NULL)) {
            return;
        }
        try {
            MemorySegment pktList = pktListPtr.reinterpret(MAX_SYSEX_BYTES);
            int numPackets = pktList.get(ValueLayout.JAVA_INT_UNALIGNED, 0L);
            rxPacketsSeen += numPackets;
            long offset = 4L; // #pragma pack(4): MIDIPacketList.packet[0] starts at byte 4
            for (int p = 0; p < numPackets; p++) {
                int len = pktList.get(ValueLayout.JAVA_SHORT_UNALIGNED, offset + 8L) & 0xFFFF;
                rxBytesSeen += len;
                long dataBase = offset + 10L;
                for (int i = 0; i < len; i++) {
                    int b = pktList.get(ValueLayout.JAVA_BYTE, dataBase + i) & 0xFF;
                    if (b >= 0xF8) {
                        // Real-time single-byte message (clock / active sensing) may interleave inside SysEx
                        continue;
                    }
                    if (b == 0xF0) {
                        rxSysexBuf.reset();
                        rxSysexBuf.write(0xF0);
                        rxInSysex = true;
                    } else if (b == 0xF7) {
                        if (rxInSysex) {
                            rxSysexBuf.write(0xF7);
                            rxInSysex = false;
                            byte[] frame = rxSysexBuf.toByteArray();
                            rxSysexBuf.reset();
                            if (Fm9SysexProtocol.isFractalFm9(frame) && Fm9SysexProtocol.verifyChecksum(frame)) {
                                if (!inbox.offer(frame)) {
                                    inbox.poll();
                                    inbox.offer(frame);
                                }
                            }
                        }
                    } else if ((b & 0x80) != 0) {
                        // Non-SysEx status byte aborts any partial SysEx
                        rxInSysex = false;
                        rxSysexBuf.reset();
                    } else if (rxInSysex) {
                        if (rxSysexBuf.size() < MAX_SYSEX_BYTES) {
                            rxSysexBuf.write(b);
                        } else {
                            rxInSysex = false;
                            rxSysexBuf.reset();
                        }
                    }
                }
                long endOffset = dataBase + len;
                offset = IS_ARM64 ? ((endOffset + 3L) & ~3L) : endOffset;
            }
        } catch (Throwable t) {
            lastRxError = t.toString();
        }
    }

    private void closePortsLocked() {
        if (inputPortRef != 0 && connectedSourceRef != 0) {
            NativeCoreMidi.disconnectSource(inputPortRef, connectedSourceRef);
        }
        if (inputPortRef != 0) {
            NativeCoreMidi.disposePort(inputPortRef);
        }
        if (outputPortRef != 0) {
            NativeCoreMidi.disposePort(outputPortRef);
        }
        inputPortRef = 0;
        outputPortRef = 0;
        connectedSourceRef = 0;
        connectedDestRef = 0;
        if (portArena != null) {
            try {
                portArena.close();
            } catch (Exception ignored) {
            }
            portArena = null;
        }
        inbox.clear();
    }

    @Override
    public void close() {
        closed = true;
        synchronized (ioLock) {
            closePortsLocked();
        }
    }

    /** Lazy Panama FFM bindings to macOS {@code CoreMIDI.framework} and {@code CoreFoundation.framework}. */
    private static final class NativeCoreMidi {
        static final boolean AVAILABLE;
        static final MemorySegment PROP_NAME;
        static final MemorySegment PROP_DISPLAY_NAME;
        static final MemorySegment PROP_MANUFACTURER;

        private static final MethodHandle CF_STRING_CREATE;
        private static final MethodHandle CF_STRING_GET_CSTRING;
        private static final MethodHandle CF_RELEASE;

        private static final MethodHandle MIDI_CLIENT_CREATE;
        private static final MethodHandle MIDI_INPUT_PORT_CREATE;
        private static final MethodHandle MIDI_OUTPUT_PORT_CREATE;
        private static final MethodHandle MIDI_PORT_DISPOSE;
        private static final MethodHandle MIDI_PORT_CONNECT_SOURCE;
        private static final MethodHandle MIDI_PORT_DISCONNECT_SOURCE;
        private static final MethodHandle MIDI_GET_NUM_SOURCES;
        private static final MethodHandle MIDI_GET_SOURCE;
        private static final MethodHandle MIDI_GET_NUM_DESTS;
        private static final MethodHandle MIDI_GET_DEST;
        private static final MethodHandle MIDI_OBJ_GET_STR_PROP;
        private static final MethodHandle MIDI_PKTLIST_INIT;
        private static final MethodHandle MIDI_PKTLIST_ADD;
        private static final MethodHandle MIDI_SEND;
        private static final MethodHandle MIDI_SEND_SYSEX;
        private static final MemorySegment SYSEX_COMPLETION_STUB;

        private static int sharedClient = 0;

        static {
            boolean ok = false;
            MemorySegment pName = MemorySegment.NULL;
            MemorySegment pDisp = MemorySegment.NULL;
            MemorySegment pMfr = MemorySegment.NULL;
            MethodHandle cfStrCreate = null;
            MethodHandle cfStrGet = null;
            MethodHandle cfRel = null;
            MethodHandle clientCreate = null;
            MethodHandle inCreate = null;
            MethodHandle outCreate = null;
            MethodHandle portDispose = null;
            MethodHandle connSrc = null;
            MethodHandle disconnSrc = null;
            MethodHandle numSrc = null;
            MethodHandle getSrc = null;
            MethodHandle numDst = null;
            MethodHandle getDst = null;
            MethodHandle getStrProp = null;
            MethodHandle pktInit = null;
            MethodHandle pktAdd = null;
            MethodHandle send = null;
            MethodHandle sendSysex = null;
            MemorySegment sysexDoneStub = MemorySegment.NULL;

            if (IS_MAC) {
                try {
                    Linker linker = Linker.nativeLinker();
                    Arena global = Arena.global();
                    SymbolLookup cf = SymbolLookup.libraryLookup(
                            "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", global);
                    SymbolLookup cm = SymbolLookup.libraryLookup(
                            "/System/Library/Frameworks/CoreMIDI.framework/CoreMIDI", global);

                    cfStrCreate = linker.downcallHandle(
                            cf.find("CFStringCreateWithCString").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                    cfStrGet = linker.downcallHandle(
                            cf.find("CFStringGetCString").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_BYTE, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
                    cfRel = linker.downcallHandle(
                            cf.find("CFRelease").orElseThrow(),
                            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

                    pName = (MemorySegment) cfStrCreate.invokeExact(
                            MemorySegment.NULL, global.allocateFrom("name"), K_CF_STRING_ENCODING_UTF8);
                    pDisp = (MemorySegment) cfStrCreate.invokeExact(
                            MemorySegment.NULL, global.allocateFrom("displayName"), K_CF_STRING_ENCODING_UTF8);
                    pMfr = (MemorySegment) cfStrCreate.invokeExact(
                            MemorySegment.NULL, global.allocateFrom("manufacturer"), K_CF_STRING_ENCODING_UTF8);

                    clientCreate = linker.downcallHandle(
                            cm.find("MIDIClientCreate").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                    inCreate = linker.downcallHandle(
                            cm.find("MIDIInputPortCreate").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                    outCreate = linker.downcallHandle(
                            cm.find("MIDIOutputPortCreate").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                    portDispose = linker.downcallHandle(
                            cm.find("MIDIPortDispose").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
                    connSrc = linker.downcallHandle(
                            cm.find("MIDIPortConnectSource").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                    disconnSrc = linker.downcallHandle(
                            cm.find("MIDIPortDisconnectSource").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
                    numSrc = linker.downcallHandle(
                            cm.find("MIDIGetNumberOfSources").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_LONG));
                    getSrc = linker.downcallHandle(
                            cm.find("MIDIGetSource").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
                    numDst = linker.downcallHandle(
                            cm.find("MIDIGetNumberOfDestinations").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_LONG));
                    getDst = linker.downcallHandle(
                            cm.find("MIDIGetDestination").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
                    getStrProp = linker.downcallHandle(
                            cm.find("MIDIObjectGetStringProperty").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                    pktInit = linker.downcallHandle(
                            cm.find("MIDIPacketListInit").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                    pktAdd = linker.downcallHandle(
                            cm.find("MIDIPacketListAdd").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
                    send = linker.downcallHandle(
                            cm.find("MIDISend").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                    sendSysex = linker.downcallHandle(
                            cm.find("MIDISendSysex").orElseThrow(),
                            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                    MethodHandle onSysexDone = MethodHandles.lookup().findStatic(
                            NativeCoreMidi.class,
                            "onSysexSendComplete",
                            MethodType.methodType(void.class, MemorySegment.class));
                    sysexDoneStub = linker.upcallStub(
                            onSysexDone,
                            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
                            global);
                    ok = true;
                } catch (Throwable t) {
                    LOG.warn("Native CoreMIDI FFM initialization failed: {}", t.toString());
                }
            }

            AVAILABLE = ok;
            PROP_NAME = pName;
            PROP_DISPLAY_NAME = pDisp;
            PROP_MANUFACTURER = pMfr;
            CF_STRING_CREATE = cfStrCreate;
            CF_STRING_GET_CSTRING = cfStrGet;
            CF_RELEASE = cfRel;
            MIDI_CLIENT_CREATE = clientCreate;
            MIDI_INPUT_PORT_CREATE = inCreate;
            MIDI_OUTPUT_PORT_CREATE = outCreate;
            MIDI_PORT_DISPOSE = portDispose;
            MIDI_PORT_CONNECT_SOURCE = connSrc;
            MIDI_PORT_DISCONNECT_SOURCE = disconnSrc;
            MIDI_GET_NUM_SOURCES = numSrc;
            MIDI_GET_SOURCE = getSrc;
            MIDI_GET_NUM_DESTS = numDst;
            MIDI_GET_DEST = getDst;
            MIDI_OBJ_GET_STR_PROP = getStrProp;
            MIDI_PKTLIST_INIT = pktInit;
            MIDI_PKTLIST_ADD = pktAdd;
            MIDI_SEND = send;
            MIDI_SEND_SYSEX = sendSysex;
            SYSEX_COMPLETION_STUB = sysexDoneStub;
        }

        @SuppressWarnings("unused")
        private static void onSysexSendComplete(MemorySegment reqPtr) {
            if (!reqPtr.equals(MemorySegment.NULL)) {
                // Mark reserved[0] (offset 21) = 1 once CoreMIDI invokes completionProc
                reqPtr.reinterpret(40L).set(ValueLayout.JAVA_BYTE, 21L, (byte) 1);
            }
        }

        static int midiSendSysexBlocking(int destRef, byte[] fullFrame, long timeoutMs) {
            try (Arena txArena = Arena.ofShared()) {
                MemorySegment dataSeg = txArena.allocate(fullFrame.length, 1L);
                MemorySegment.copy(fullFrame, 0, dataSeg, ValueLayout.JAVA_BYTE, 0L, fullFrame.length);
                // sizeof(MIDISysexSendRequest) == 40 on arm64:
                // 0: destination (u32), 8: data (ptr), 16: bytesToSend (u32), 20: complete (u8),
                // 21..23: reserved[3], 24: completionProc (ptr), 32: completionRefCon (ptr)
                MemorySegment req = txArena.allocate(40L, 8L);
                req.set(ValueLayout.JAVA_INT, 0L, destRef);
                req.set(ValueLayout.ADDRESS, 8L, dataSeg);
                req.set(ValueLayout.JAVA_INT, 16L, fullFrame.length);
                req.set(ValueLayout.JAVA_BYTE, 20L, (byte) 0);
                req.set(ValueLayout.JAVA_BYTE, 21L, (byte) 0);
                req.set(ValueLayout.ADDRESS, 24L, SYSEX_COMPLETION_STUB);
                req.set(ValueLayout.ADDRESS, 32L, MemorySegment.NULL);

                int err = (int) MIDI_SEND_SYSEX.invokeExact(req);
                if (err != 0) {
                    return err;
                }
                long deadline = System.currentTimeMillis() + Math.max(50L, timeoutMs);
                while (req.get(ValueLayout.JAVA_BYTE, 21L) == 0) {
                    if (System.currentTimeMillis() >= deadline) {
                        req.set(ValueLayout.JAVA_BYTE, 20L, (byte) 1);
                        Thread.sleep(25L);
                        return -2;
                    }
                    Thread.sleep(1L);
                }
                return 0;
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return -3;
            } catch (Throwable t) {
                return -1;
            }
        }

        static synchronized int sharedClientRef() {
            if (sharedClient != 0) {
                return sharedClient;
            }
            try (Arena a = Arena.ofConfined()) {
                MemorySegment cfName = createCfString(a, "PracticeStudio-FM9-CoreMIDI");
                MemorySegment outClient = a.allocate(ValueLayout.JAVA_INT);
                try {
                    int err = (int) MIDI_CLIENT_CREATE.invokeExact(
                            cfName, MemorySegment.NULL, MemorySegment.NULL, outClient);
                    if (err == 0) {
                        sharedClient = outClient.get(ValueLayout.JAVA_INT, 0L);
                    }
                } finally {
                    releaseCf(cfName);
                }
            } catch (Throwable t) {
                LOG.warn("MIDIClientCreate failed: {}", t.toString());
            }
            return sharedClient;
        }

        static int createInputPort(int clientRef, String name, MemorySegment readProcStub) {
            try (Arena a = Arena.ofConfined()) {
                MemorySegment cfName = createCfString(a, name);
                MemorySegment outPort = a.allocate(ValueLayout.JAVA_INT);
                try {
                    int err = (int) MIDI_INPUT_PORT_CREATE.invokeExact(
                            clientRef, cfName, readProcStub, MemorySegment.NULL, outPort);
                    return err == 0 ? outPort.get(ValueLayout.JAVA_INT, 0L) : 0;
                } finally {
                    releaseCf(cfName);
                }
            } catch (Throwable t) {
                return 0;
            }
        }

        static int createOutputPort(int clientRef, String name) {
            try (Arena a = Arena.ofConfined()) {
                MemorySegment cfName = createCfString(a, name);
                MemorySegment outPort = a.allocate(ValueLayout.JAVA_INT);
                try {
                    int err = (int) MIDI_OUTPUT_PORT_CREATE.invokeExact(clientRef, cfName, outPort);
                    return err == 0 ? outPort.get(ValueLayout.JAVA_INT, 0L) : 0;
                } finally {
                    releaseCf(cfName);
                }
            } catch (Throwable t) {
                return 0;
            }
        }

        static int connectSource(int inPortRef, int sourceRef) {
            try {
                return (int) MIDI_PORT_CONNECT_SOURCE.invokeExact(inPortRef, sourceRef, MemorySegment.NULL);
            } catch (Throwable t) {
                return -1;
            }
        }

        static void disconnectSource(int inPortRef, int sourceRef) {
            try {
                int ignored = (int) MIDI_PORT_DISCONNECT_SOURCE.invokeExact(inPortRef, sourceRef);
            } catch (Throwable ignored) {
            }
        }

        static void disposePort(int portRef) {
            try {
                int ignored = (int) MIDI_PORT_DISPOSE.invokeExact(portRef);
            } catch (Throwable ignored) {
            }
        }

        static long getNumberOfSources() {
            try {
                return (long) MIDI_GET_NUM_SOURCES.invokeExact();
            } catch (Throwable t) {
                return 0L;
            }
        }

        static int getSource(long idx) {
            try {
                return (int) MIDI_GET_SOURCE.invokeExact(idx);
            } catch (Throwable t) {
                return 0;
            }
        }

        static long getNumberOfDestinations() {
            try {
                return (long) MIDI_GET_NUM_DESTS.invokeExact();
            } catch (Throwable t) {
                return 0L;
            }
        }

        static int getDestination(long idx) {
            try {
                return (int) MIDI_GET_DEST.invokeExact(idx);
            } catch (Throwable t) {
                return 0;
            }
        }

        static String getStringProperty(int objRef, MemorySegment propKey) {
            try (Arena a = Arena.ofConfined()) {
                MemorySegment outCfStr = a.allocate(ValueLayout.ADDRESS);
                int err = (int) MIDI_OBJ_GET_STR_PROP.invokeExact(objRef, propKey, outCfStr);
                if (err != 0) {
                    return "";
                }
                MemorySegment cfStr = outCfStr.get(ValueLayout.ADDRESS, 0L);
                if (cfStr.equals(MemorySegment.NULL)) {
                    return "";
                }
                try {
                    MemorySegment buf = a.allocate(512L);
                    byte ok = (byte) CF_STRING_GET_CSTRING.invokeExact(
                            cfStr, buf, 512L, K_CF_STRING_ENCODING_UTF8);
                    return ok != 0 ? buf.getString(0L) : "";
                } finally {
                    releaseCf(cfStr);
                }
            } catch (Throwable t) {
                return "";
            }
        }

        static MemorySegment packetListInit(MemorySegment pktList) {
            try {
                return (MemorySegment) MIDI_PKTLIST_INIT.invokeExact(pktList);
            } catch (Throwable t) {
                return MemorySegment.NULL;
            }
        }

        static MemorySegment packetListAdd(
                MemorySegment pktList,
                long listSize,
                MemorySegment curPkt,
                long timeStamp,
                long nData,
                MemorySegment data
        ) {
            try {
                return (MemorySegment) MIDI_PKTLIST_ADD.invokeExact(
                        pktList, listSize, curPkt, timeStamp, nData, data);
            } catch (Throwable t) {
                return MemorySegment.NULL;
            }
        }

        static int midiSend(int outPortRef, int destRef, MemorySegment pktList) {
            try {
                return (int) MIDI_SEND.invokeExact(outPortRef, destRef, pktList);
            } catch (Throwable t) {
                return -1;
            }
        }

        private static MemorySegment createCfString(Arena a, String text) throws Throwable {
            MemorySegment cstr = a.allocateFrom(text == null ? "" : text);
            return (MemorySegment) CF_STRING_CREATE.invokeExact(
                    MemorySegment.NULL, cstr, K_CF_STRING_ENCODING_UTF8);
        }

        private static void releaseCf(MemorySegment cfRef) {
            if (cfRef != null && !cfRef.equals(MemorySegment.NULL)) {
                try {
                    CF_RELEASE.invokeExact(cfRef);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
