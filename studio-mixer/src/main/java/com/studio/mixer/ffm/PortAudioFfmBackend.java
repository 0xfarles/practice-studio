package com.studio.mixer.ffm;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.mixer.AudioConstants;
import com.studio.mixer.MixEngine;
import com.studio.mixer.ffm.CoreAudioFfmProbe.CoreAudioDeviceSnapshot;

/**
 * Pure Java 25 FFM output backend over PortAudio 19.7 ({@code libportaudio.dylib}) paired with
 * {@link CoreAudioFfmProbe} read-only device health &amp; sample-rate checks.
 *
 * <p>Real-time design:
 * <ul>
 *   <li>Opens PortAudio in <b>blocking output-only mode</b> ({@code inputParameters = NULL},
 *       {@code streamCallback = NULL}) so CoreAudio's real-time Mach callback runs purely inside
 *       native C ({@code libportaudio.2.dylib}) and <b>never</b> upcalls into the JVM.</li>
 *   <li>Pumps {@value #FRAMES_PER_BLOCK}-frame float32 stereo blocks on a dedicated high-priority
 *       daemon thread using preallocated primitive &amp; off-heap buffers (zero allocations in loop).</li>
 *   <li>Strictly binds to the explicitly chosen device (never opens default output / built-in speakers,
 *       never opens any microphone, and never mutates hardware sample rates).</li>
 * </ul>
 */
public final class PortAudioFfmBackend implements AudioOutputBackend {

    private static final Logger LOG = LoggerFactory.getLogger(PortAudioFfmBackend.class);

    public static final int FRAMES_PER_BLOCK = 256; // 5.33 ms @ 48 kHz
    private static final long PA_FLOAT_32 = 0x00000001L;
    private static final long PA_CLIP_OFF = 0x00000001L;
    private static final long PA_DITHER_OFF = 0x00000002L;
    private static final int PA_NO_ERROR = 0;
    private static final int PA_OUTPUT_UNDERFLOWED = -9980;

    // LP64 struct offsets for PaDeviceInfo (72 bytes) and PaStreamParameters (32 bytes)
    private static final long PA_DEVINFO_BYTES = 72L;
    private static final long PA_DEVINFO_NAME_OFFSET = 8L;
    private static final long PA_DEVINFO_MAX_OUT_CH_OFFSET = 24L;
    private static final long PA_DEVINFO_LOW_OUT_LATENCY_OFFSET = 40L;
    private static final long PA_DEVINFO_DEFAULT_SR_OFFSET = 64L;

    private static final long PA_STREAM_PARAMS_BYTES = 32L;
    private static final long PA_STREAM_PARAMS_DEVICE_OFFSET = 0L;
    private static final long PA_STREAM_PARAMS_CHANNELS_OFFSET = 4L;
    private static final long PA_STREAM_PARAMS_FORMAT_OFFSET = 8L;
    private static final long PA_STREAM_PARAMS_LATENCY_OFFSET = 16L;
    private static final long PA_STREAM_PARAMS_HOSTINFO_OFFSET = 24L;

    private static final List<Path> CANDIDATE_DYLIBS = List.of(
            Path.of("/opt/homebrew/lib/libportaudio.2.dylib"),
            Path.of("/opt/homebrew/lib/libportaudio.dylib"),
            Path.of("/usr/local/lib/libportaudio.2.dylib"),
            Path.of("/usr/local/lib/libportaudio.dylib")
    );

    private static final boolean NATIVE_LOADED;
    private static final MethodHandle MH_PA_INITIALIZE;
    private static final MethodHandle MH_PA_TERMINATE;
    private static final MethodHandle MH_PA_GET_DEVICE_COUNT;
    private static final MethodHandle MH_PA_GET_DEVICE_INFO;
    private static final MethodHandle MH_PA_GET_ERROR_TEXT;
    private static final MethodHandle MH_PA_OPEN_STREAM;
    private static final MethodHandle MH_PA_START_STREAM;
    private static final MethodHandle MH_PA_STOP_STREAM;
    private static final MethodHandle MH_PA_ABORT_STREAM;
    private static final MethodHandle MH_PA_CLOSE_STREAM;
    private static final MethodHandle MH_PA_WRITE_STREAM;

    private static final Object INIT_LOCK = new Object();
    private static boolean paInitialized = false;

    static {
        boolean ok = false;
        MethodHandle paInit = null;
        MethodHandle paTerm = null;
        MethodHandle paDevCount = null;
        MethodHandle paDevInfo = null;
        MethodHandle paErrText = null;
        MethodHandle paOpen = null;
        MethodHandle paStart = null;
        MethodHandle paStop = null;
        MethodHandle paAbort = null;
        MethodHandle paClose = null;
        MethodHandle paWrite = null;

        try {
            Path found = null;
            for (Path candidate : CANDIDATE_DYLIBS) {
                if (Files.exists(candidate)) {
                    found = candidate;
                    break;
                }
            }
            if (found != null) {
                Linker linker = Linker.nativeLinker();
                SymbolLookup pa = SymbolLookup.libraryLookup(found, Arena.global());

                paInit = linker.downcallHandle(
                        pa.find("Pa_Initialize").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT));
                paTerm = linker.downcallHandle(
                        pa.find("Pa_Terminate").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT));
                paDevCount = linker.downcallHandle(
                        pa.find("Pa_GetDeviceCount").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT));
                paDevInfo = linker.downcallHandle(
                        pa.find("Pa_GetDeviceInfo").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                paErrText = linker.downcallHandle(
                        pa.find("Pa_GetErrorText").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                paOpen = linker.downcallHandle(
                        pa.find("Pa_OpenStream").orElseThrow(),
                        FunctionDescriptor.of(
                                ValueLayout.JAVA_INT,
                                ValueLayout.ADDRESS,
                                ValueLayout.ADDRESS,
                                ValueLayout.ADDRESS,
                                ValueLayout.JAVA_DOUBLE,
                                ValueLayout.JAVA_LONG,
                                ValueLayout.JAVA_LONG,
                                ValueLayout.ADDRESS,
                                ValueLayout.ADDRESS));
                paStart = linker.downcallHandle(
                        pa.find("Pa_StartStream").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                paStop = linker.downcallHandle(
                        pa.find("Pa_StopStream").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                paAbort = linker.downcallHandle(
                        pa.find("Pa_AbortStream").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                paClose = linker.downcallHandle(
                        pa.find("Pa_CloseStream").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
                paWrite = linker.downcallHandle(
                        pa.find("Pa_WriteStream").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
                ok = true;
            }
        } catch (Throwable t) {
            ok = false;
        }

        NATIVE_LOADED = ok;
        MH_PA_INITIALIZE = paInit;
        MH_PA_TERMINATE = paTerm;
        MH_PA_GET_DEVICE_COUNT = paDevCount;
        MH_PA_GET_DEVICE_INFO = paDevInfo;
        MH_PA_GET_ERROR_TEXT = paErrText;
        MH_PA_OPEN_STREAM = paOpen;
        MH_PA_START_STREAM = paStart;
        MH_PA_STOP_STREAM = paStop;
        MH_PA_ABORT_STREAM = paAbort;
        MH_PA_CLOSE_STREAM = paClose;
        MH_PA_WRITE_STREAM = paWrite;
    }

    private final Object streamLock = new Object();
    private volatile boolean running = false;
    private volatile String activeId = null;
    private Thread writerThread;
    private Thread healthThread;
    private Arena streamArena;
    private MemorySegment activeStreamPtr = MemorySegment.NULL;
    private long underflowCount = 0L;

    public PortAudioFfmBackend() {
    }

    public static boolean isNativeAvailable() {
        return NATIVE_LOADED;
    }

    private static boolean ensurePortAudioInitialized() {
        if (!NATIVE_LOADED) {
            return false;
        }
        synchronized (INIT_LOCK) {
            if (paInitialized) {
                return true;
            }
            try {
                int err = (int) MH_PA_INITIALIZE.invokeExact();
                if (err == PA_NO_ERROR) {
                    paInitialized = true;
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                        synchronized (INIT_LOCK) {
                            if (paInitialized) {
                                try {
                                    int ignored = (int) MH_PA_TERMINATE.invokeExact();
                                } catch (Throwable ignored) {
                                }
                                paInitialized = false;
                            }
                        }
                    }, "studio-mixer-pa-shutdown"));
                    return true;
                }
            } catch (Throwable t) {
                LOG.warn("PortAudio Pa_Initialize failed: {}", t.toString());
            }
            return false;
        }
    }

    @Override
    public List<AudioOutputDevice> availableOutputDevices() {
        List<CoreAudioDeviceSnapshot> caList = CoreAudioFfmProbe.listOutputDevices();
        Map<String, CoreAudioDeviceSnapshot> caByName = new HashMap<>();
        for (CoreAudioDeviceSnapshot snap : caList) {
            caByName.putIfAbsent(snap.name().toLowerCase(Locale.ROOT), snap);
        }

        List<AudioOutputDevice> results = new ArrayList<>();
        if (ensurePortAudioInitialized()) {
            try {
                int count = (int) MH_PA_GET_DEVICE_COUNT.invokeExact();
                for (int idx = 0; idx < count; idx++) {
                    MemorySegment infoPtr = (MemorySegment) MH_PA_GET_DEVICE_INFO.invokeExact(idx);
                    if (infoPtr == null || MemorySegment.NULL.equals(infoPtr)) {
                        continue;
                    }
                    MemorySegment info = infoPtr.reinterpret(PA_DEVINFO_BYTES);
                    int maxOut = info.get(ValueLayout.JAVA_INT, PA_DEVINFO_MAX_OUT_CH_OFFSET);
                    if (maxOut <= 0) {
                        continue;
                    }
                    String name = readCString(info.get(ValueLayout.ADDRESS, PA_DEVINFO_NAME_OFFSET));
                    if (name == null || name.isBlank()) {
                        name = "PortAudio Device " + idx;
                    }
                    double defaultSr = info.get(ValueLayout.JAVA_DOUBLE, PA_DEVINFO_DEFAULT_SR_OFFSET);

                    CoreAudioDeviceSnapshot ca = caByName.get(name.toLowerCase(Locale.ROOT));
                    String uid = ca != null ? ca.uid() : ("pa:" + name);
                    double liveRate = (ca != null && ca.nominalSampleRateHz() > 0.0)
                            ? ca.nominalSampleRateHz()
                            : defaultSr;
                    boolean alive = ca == null || ca.alive();
                    int channels = ca != null ? Math.max(maxOut, ca.outputChannels()) : maxOut;

                    results.add(new AudioOutputDevice(uid, uid, name, idx, channels, liveRate, alive));
                }
            } catch (Throwable t) {
                LOG.warn("PortAudio device enumeration failed: {}", t.toString());
            }
        } else if (!caList.isEmpty()) {
            // Fallback read-only listing from CoreAudio probe even if PortAudio dylib is absent
            for (CoreAudioDeviceSnapshot ca : caList) {
                results.add(new AudioOutputDevice(
                        ca.uid(), ca.uid(), ca.name(), -1,
                        ca.outputChannels(), ca.nominalSampleRateHz(), ca.alive()));
            }
        }

        results.sort(Comparator
                .comparing(AudioOutputDevice::isBlackHole2ch).reversed()
                .thenComparing(Comparator.comparing(AudioOutputDevice::isBlackHoleFamily).reversed())
                .thenComparing(d -> d.name().toLowerCase(Locale.ROOT)));
        return List.copyOf(results);
    }

    @Override
    public void startOutput(
            String deviceId,
            MixEngine engine,
            Consumer<String> onUnexpectedDisconnect
    ) throws IOException {
        Objects.requireNonNull(engine, "engine");
        startPullOutput(deviceId, engine::processInterleaved, onUnexpectedDisconnect);
    }

    @Override
    public void startPullOutput(
            String deviceId,
            InterleavedAudioPuller puller,
            Consumer<String> onUnexpectedDisconnect
    ) throws IOException {
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(puller, "puller");
        stopOutput();

        if (!ensurePortAudioInitialized()) {
            throw new IOException("PortAudio native library unavailable (/opt/homebrew/lib/libportaudio.dylib). Output kept disarmed.");
        }

        List<AudioOutputDevice> current = availableOutputDevices();
        AudioOutputDevice target = null;
        for (AudioOutputDevice dev : current) {
            if (dev.id().equals(deviceId) || dev.uid().equals(deviceId) || dev.name().equalsIgnoreCase(deviceId)) {
                target = dev;
                break;
            }
        }
        if (target == null || target.paDeviceIndex() < 0) {
            throw new IOException("Selected output device (" + deviceId
                    + ") is missing or disconnected. Output disarmed; no fallback speaker substituted.");
        }
        if (!target.alive()) {
            throw new IOException("Output device '" + target.name()
                    + "' is offline. Output disarmed; no fallback speaker substituted.");
        }
        if (target.outputChannelCount() < AudioConstants.CHANNELS) {
            throw new IOException("Output device '" + target.name() + "' exposes "
                    + target.outputChannelCount() + " output channel(s); requires stereo (2+ ch).");
        }
        if (Math.abs(target.nominalSampleRateHz() - AudioConstants.SAMPLE_RATE_DOUBLE) > 0.5) {
            throw new IOException("'" + target.name() + "' is at " + Math.round(target.nominalSampleRateHz())
                    + " Hz (requires 48000 Hz in Audio MIDI Setup). System audio settings were left untouched; output disarmed.");
        }

        synchronized (streamLock) {
            Arena arena = Arena.ofShared();
            boolean succeeded = false;
            try {
                double lowLatency = 0.010;
                MemorySegment devInfoPtr = (MemorySegment) MH_PA_GET_DEVICE_INFO.invokeExact(target.paDeviceIndex());
                if (devInfoPtr != null && !MemorySegment.NULL.equals(devInfoPtr)) {
                    double reported = devInfoPtr.reinterpret(PA_DEVINFO_BYTES)
                            .get(ValueLayout.JAVA_DOUBLE, PA_DEVINFO_LOW_OUT_LATENCY_OFFSET);
                    if (Double.isFinite(reported) && reported >= 0.002 && reported <= 0.100) {
                        lowLatency = reported;
                    }
                }

                MemorySegment outParams = arena.allocate(PA_STREAM_PARAMS_BYTES, 8);
                outParams.set(ValueLayout.JAVA_INT, PA_STREAM_PARAMS_DEVICE_OFFSET, target.paDeviceIndex());
                outParams.set(ValueLayout.JAVA_INT, PA_STREAM_PARAMS_CHANNELS_OFFSET, AudioConstants.CHANNELS);
                outParams.set(ValueLayout.JAVA_LONG, PA_STREAM_PARAMS_FORMAT_OFFSET, PA_FLOAT_32);
                outParams.set(ValueLayout.JAVA_DOUBLE, PA_STREAM_PARAMS_LATENCY_OFFSET, lowLatency);
                outParams.set(ValueLayout.ADDRESS, PA_STREAM_PARAMS_HOSTINFO_OFFSET, MemorySegment.NULL);

                MemorySegment streamOutPtr = arena.allocate(ValueLayout.ADDRESS);
                int openErr = (int) MH_PA_OPEN_STREAM.invokeExact(
                        streamOutPtr,
                        MemorySegment.NULL, // strictly output-only: never open any microphone in Milestone 1
                        outParams,
                        AudioConstants.SAMPLE_RATE_DOUBLE,
                        (long) FRAMES_PER_BLOCK,
                        PA_CLIP_OFF | PA_DITHER_OFF,
                        MemorySegment.NULL, // blocking Pa_WriteStream mode: zero JVM upcalls on CoreAudio RT thread
                        MemorySegment.NULL
                );
                if (openErr != PA_NO_ERROR) {
                    throw new IOException("PortAudio Pa_OpenStream failed on '" + target.name()
                            + "': " + describePaError(openErr) + ". Output disarmed; no fallback speaker substituted.");
                }

                MemorySegment stream = streamOutPtr.get(ValueLayout.ADDRESS, 0);
                int startErr = (int) MH_PA_START_STREAM.invokeExact(stream);
                if (startErr != PA_NO_ERROR) {
                    int ignored = (int) MH_PA_CLOSE_STREAM.invokeExact(stream);
                    throw new IOException("PortAudio Pa_StartStream failed on '" + target.name()
                            + "': " + describePaError(startErr) + ". Output disarmed; no fallback speaker substituted.");
                }

                MemorySegment nativeAudioBuf = arena.allocate(
                        ValueLayout.JAVA_FLOAT, (long) FRAMES_PER_BLOCK * AudioConstants.CHANNELS);

                this.streamArena = arena;
                this.activeStreamPtr = stream;
                this.activeId = target.id();
                this.underflowCount = 0L;
                this.running = true;

                final String watchedUid = target.uid();
                final String watchedName = target.name();

                this.writerThread = new Thread(
                        () -> runBlockingWriteLoop(stream, nativeAudioBuf, puller, watchedName, onUnexpectedDisconnect),
                        "studio-mixer-pa-out");
                this.writerThread.setDaemon(true);
                this.writerThread.setPriority(Thread.MAX_PRIORITY);
                this.writerThread.start();

                if (CoreAudioFfmProbe.isAvailable()) {
                    this.healthThread = new Thread(
                            () -> runCoreAudioHealthWatchdog(watchedUid, watchedName, onUnexpectedDisconnect),
                            "studio-mixer-ca-watchdog");
                    this.healthThread.setDaemon(true);
                    this.healthThread.start();
                }

                succeeded = true;
            } catch (IOException ioe) {
                throw ioe;
            } catch (Throwable t) {
                throw new IOException("Native PortAudio startup failed: " + t.getMessage(), t);
            } finally {
                if (!succeeded) {
                    arena.close();
                }
            }
        }
    }

    private void runBlockingWriteLoop(
            MemorySegment stream,
            MemorySegment nativeAudioBuf,
            InterleavedAudioPuller puller,
            String deviceName,
            Consumer<String> onUnexpectedDisconnect
    ) {
        // Preallocated once on thread entry; zero heap allocations inside the loop.
        final float[] scratchInterleaved = new float[FRAMES_PER_BLOCK * AudioConstants.CHANNELS];
        final int floatCount = scratchInterleaved.length;

        while (running) {
            puller.fillInterleaved(scratchInterleaved, FRAMES_PER_BLOCK);
            try {
                MemorySegment.copy(scratchInterleaved, 0, nativeAudioBuf, ValueLayout.JAVA_FLOAT, 0L, floatCount);
                int err = (int) MH_PA_WRITE_STREAM.invokeExact(stream, nativeAudioBuf, (long) FRAMES_PER_BLOCK);
                if (err == PA_NO_ERROR) {
                    continue;
                }
                if (err == PA_OUTPUT_UNDERFLOWED) {
                    underflowCount++;
                    continue;
                }
                if (running) {
                    running = false;
                    if (onUnexpectedDisconnect != null) {
                        onUnexpectedDisconnect.accept("Output stream on '" + deviceName + "' stopped ("
                                + describePaError(err) + "). Output disarmed; no fallback speaker substituted.");
                    }
                }
                return;
            } catch (Throwable t) {
                if (running) {
                    running = false;
                    if (onUnexpectedDisconnect != null) {
                        onUnexpectedDisconnect.accept("Output stream error on '" + deviceName
                                + "'. Output disarmed; no fallback speaker substituted.");
                    }
                }
                return;
            }
        }
    }

    private void runCoreAudioHealthWatchdog(
            String watchedUid,
            String watchedName,
            Consumer<String> onUnexpectedDisconnect
    ) {
        while (running) {
            try {
                Thread.sleep(750L);
            } catch (InterruptedException ie) {
                return;
            }
            if (!running) {
                return;
            }
            List<CoreAudioDeviceSnapshot> live = CoreAudioFfmProbe.listOutputDevices();
            if (live.isEmpty()) {
                continue;
            }
            CoreAudioDeviceSnapshot found = null;
            for (CoreAudioDeviceSnapshot s : live) {
                if (s.uid().equals(watchedUid) || s.name().equalsIgnoreCase(watchedName)) {
                    found = s;
                    break;
                }
            }
            if (found == null || !found.alive()) {
                if (running) {
                    running = false;
                    if (onUnexpectedDisconnect != null) {
                        onUnexpectedDisconnect.accept("Output device '" + watchedName
                                + "' disconnected. Output disarmed; no fallback speaker substituted.");
                    }
                }
                return;
            }
            if (Math.abs(found.nominalSampleRateHz() - AudioConstants.SAMPLE_RATE_DOUBLE) > 0.5) {
                if (running) {
                    running = false;
                    if (onUnexpectedDisconnect != null) {
                        onUnexpectedDisconnect.accept("Output device '" + watchedName + "' changed sample rate to "
                                + Math.round(found.nominalSampleRateHz()) + " Hz (requires 48000 Hz). Output disarmed.");
                    }
                }
                return;
            }
        }
    }

    @Override
    public void stopOutput() {
        Thread writerToJoin;
        Thread watchdogToJoin;
        MemorySegment streamToClose;
        Arena arenaToClose;

        synchronized (streamLock) {
            running = false;
            activeId = null;
            writerToJoin = writerThread;
            watchdogToJoin = healthThread;
            writerThread = null;
            healthThread = null;
            streamToClose = activeStreamPtr;
            activeStreamPtr = MemorySegment.NULL;
            arenaToClose = streamArena;
            streamArena = null;
        }

        if (watchdogToJoin != null) {
            watchdogToJoin.interrupt();
        }
        if (writerToJoin != null && writerToJoin != Thread.currentThread()) {
            try {
                writerToJoin.join(500L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        if (streamToClose != null && !MemorySegment.NULL.equals(streamToClose)) {
            try {
                int ignored1 = (int) MH_PA_ABORT_STREAM.invokeExact(streamToClose);
                int ignored2 = (int) MH_PA_CLOSE_STREAM.invokeExact(streamToClose);
            } catch (Throwable ignored) {
            }
        }
        if (arenaToClose != null) {
            try {
                arenaToClose.close();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public boolean isRunningHardwareOutput() {
        return running;
    }

    @Override
    public String activeDeviceId() {
        return activeId;
    }

    public long underflowCount() {
        return underflowCount;
    }

    private static String describePaError(int err) {
        if (!NATIVE_LOADED || MH_PA_GET_ERROR_TEXT == null) {
            return "PaError " + err;
        }
        try {
            MemorySegment ptr = (MemorySegment) MH_PA_GET_ERROR_TEXT.invokeExact(err);
            String msg = readCString(ptr);
            return (msg == null || msg.isBlank()) ? ("PaError " + err) : (msg + " (" + err + ")");
        } catch (Throwable t) {
            return "PaError " + err;
        }
    }

    private static String readCString(MemorySegment ptr) {
        if (ptr == null || MemorySegment.NULL.equals(ptr)) {
            return null;
        }
        return ptr.reinterpret(512).getString(0, StandardCharsets.UTF_8);
    }
}
