package com.studio.mixer.ffm;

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
import java.util.List;
import java.util.Locale;

/**
 * Pure Java 25 FFM read-only macOS CoreAudio hardware probe.
 *
 * <p>Reads {@code kAudioHardwarePropertyDevices}, device UID, name, live nominal sample rate,
 * {@code isAlive} flag, and output channel count directly from {@code CoreAudio.framework} without
 * spawning subprocesses or mutating any system audio settings, routes, or sample rates.
 */
public final class CoreAudioFfmProbe {

    public record CoreAudioDeviceSnapshot(
            int audioDeviceId,
            String uid,
            String name,
            int outputChannels,
            double nominalSampleRateHz,
            boolean alive
    ) {
    }

    private static final boolean IS_MAC = System.getProperty("os.name", "")
            .toLowerCase(Locale.ROOT).contains("mac");
    private static final int K_AUDIO_OBJECT_SYSTEM_OBJECT = 1;
    private static final int K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN = 0;
    private static final int K_CF_STRING_ENCODING_UTF8 = 0x08000100;

    private static final int SCOPE_GLOBAL = fourCC("glob");
    private static final int SCOPE_OUTPUT = fourCC("outp");

    private static final int PROP_DEVICES = fourCC("dev#");
    private static final int PROP_NAME = fourCC("lnam");
    private static final int PROP_DEVICE_UID = fourCC("uid ");
    private static final int PROP_NOMINAL_SAMPLE_RATE = fourCC("nsrt");
    private static final int PROP_DEVICE_IS_ALIVE = fourCC("livn");
    private static final int PROP_STREAM_CONFIGURATION = fourCC("slay");

    private static final boolean AVAILABLE;
    private static final MethodHandle MH_GET_PROP_SIZE;
    private static final MethodHandle MH_GET_PROP_DATA;
    private static final MethodHandle MH_CF_STRING_GET_CSTRING;
    private static final MethodHandle MH_CF_RELEASE;

    static {
        boolean ok = false;
        MethodHandle getSize = null;
        MethodHandle getData = null;
        MethodHandle cfGetCStr = null;
        MethodHandle cfRelease = null;

        if (IS_MAC) {
            try {
                Path caPath = Path.of("/System/Library/Frameworks/CoreAudio.framework/CoreAudio");
                Path cfPath = Path.of("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation");
                if (Files.exists(caPath) && Files.exists(cfPath)) {
                    Linker linker = Linker.nativeLinker();
                    SymbolLookup ca = SymbolLookup.libraryLookup(caPath, Arena.global());
                    SymbolLookup cf = SymbolLookup.libraryLookup(cfPath, Arena.global());

                    getSize = linker.downcallHandle(
                            ca.find("AudioObjectGetPropertyDataSize").orElseThrow(),
                            FunctionDescriptor.of(
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.ADDRESS
                            )
                    );
                    getData = linker.downcallHandle(
                            ca.find("AudioObjectGetPropertyData").orElseThrow(),
                            FunctionDescriptor.of(
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.JAVA_INT,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.ADDRESS
                            )
                    );
                    cfGetCStr = linker.downcallHandle(
                            cf.find("CFStringGetCString").orElseThrow(),
                            FunctionDescriptor.of(
                                    ValueLayout.JAVA_BYTE,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.ADDRESS,
                                    ValueLayout.JAVA_LONG,
                                    ValueLayout.JAVA_INT
                            )
                    );
                    cfRelease = linker.downcallHandle(
                            cf.find("CFRelease").orElseThrow(),
                            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)
                    );
                    ok = true;
                }
            } catch (Throwable ignored) {
                ok = false;
            }
        }

        AVAILABLE = ok;
        MH_GET_PROP_SIZE = getSize;
        MH_GET_PROP_DATA = getData;
        MH_CF_STRING_GET_CSTRING = cfGetCStr;
        MH_CF_RELEASE = cfRelease;
    }

    private CoreAudioFfmProbe() {
    }

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    /** Enumerates all macOS CoreAudio output-capable devices strictly read-only. */
    public static List<CoreAudioDeviceSnapshot> listOutputDevices() {
        if (!AVAILABLE) {
            return List.of();
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment addr = allocateAddress(arena, PROP_DEVICES, SCOPE_GLOBAL, K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN);
            MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_INT);
            int err = (int) MH_GET_PROP_SIZE.invokeExact(
                    K_AUDIO_OBJECT_SYSTEM_OBJECT, addr, 0, MemorySegment.NULL, sizePtr);
            int byteSize = sizePtr.get(ValueLayout.JAVA_INT, 0);
            if (err != 0 || byteSize <= 0) {
                return List.of();
            }

            int count = byteSize / Integer.BYTES;
            if (count <= 0) {
                return List.of();
            }
            MemorySegment idsBuf = arena.allocate(ValueLayout.JAVA_INT, count);
            err = (int) MH_GET_PROP_DATA.invokeExact(
                    K_AUDIO_OBJECT_SYSTEM_OBJECT, addr, 0, MemorySegment.NULL, sizePtr, idsBuf);
            if (err != 0) {
                return List.of();
            }

            List<CoreAudioDeviceSnapshot> result = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int devId = idsBuf.getAtIndex(ValueLayout.JAVA_INT, i);
                int outCh = readOutputChannelCount(arena, devId);
                if (outCh <= 0) {
                    continue;
                }
                String uid = readStringProperty(arena, devId, PROP_DEVICE_UID);
                if (uid == null || uid.isBlank()) {
                    continue;
                }
                String name = readStringProperty(arena, devId, PROP_NAME);
                if (name == null || name.isBlank()) {
                    name = uid;
                }
                double rate = readNominalSampleRate(arena, devId);
                boolean alive = readIsAlive(arena, devId);
                result.add(new CoreAudioDeviceSnapshot(devId, uid, name, outCh, rate, alive));
            }
            return List.copyOf(result);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static int readOutputChannelCount(Arena arena, int devId) throws Throwable {
        MemorySegment addr = allocateAddress(arena, PROP_STREAM_CONFIGURATION, SCOPE_OUTPUT, K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN);
        MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_INT);
        int err = (int) MH_GET_PROP_SIZE.invokeExact(devId, addr, 0, MemorySegment.NULL, sizePtr);
        int byteSize = sizePtr.get(ValueLayout.JAVA_INT, 0);
        if (err != 0 || byteSize < 8) {
            return 0;
        }

        MemorySegment abl = arena.allocate(byteSize, 8);
        err = (int) MH_GET_PROP_DATA.invokeExact(devId, addr, 0, MemorySegment.NULL, sizePtr, abl);
        if (err != 0) {
            return 0;
        }

        int numBuffers = abl.get(ValueLayout.JAVA_INT, 0);
        int totalChannels = 0;
        // LP64 AudioBufferList: 4-byte mNumberBuffers + 4-byte pad, then 16-byte AudioBuffer entries
        for (int b = 0; b < numBuffers; b++) {
            long offset = 8L + (long) b * 16L;
            if (offset + 4L <= byteSize) {
                totalChannels += abl.get(ValueLayout.JAVA_INT, offset);
            }
        }
        return totalChannels;
    }

    private static String readStringProperty(Arena arena, int devId, int selector) throws Throwable {
        MemorySegment addr = allocateAddress(arena, selector, SCOPE_GLOBAL, K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN);
        MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_INT);
        sizePtr.set(ValueLayout.JAVA_INT, 0, (int) ValueLayout.ADDRESS.byteSize());
        MemorySegment cfStrPtr = arena.allocate(ValueLayout.ADDRESS);

        int err = (int) MH_GET_PROP_DATA.invokeExact(devId, addr, 0, MemorySegment.NULL, sizePtr, cfStrPtr);
        if (err != 0) {
            return null;
        }
        MemorySegment cfStr = cfStrPtr.get(ValueLayout.ADDRESS, 0);
        if (cfStr == null || MemorySegment.NULL.equals(cfStr)) {
            return null;
        }
        try {
            MemorySegment cBuf = arena.allocate(512);
            byte ok = (byte) MH_CF_STRING_GET_CSTRING.invokeExact(cfStr, cBuf, 512L, K_CF_STRING_ENCODING_UTF8);
            if (ok == 0) {
                return null;
            }
            return cBuf.getString(0, StandardCharsets.UTF_8);
        } finally {
            MH_CF_RELEASE.invokeExact(cfStr);
        }
    }

    private static double readNominalSampleRate(Arena arena, int devId) throws Throwable {
        MemorySegment addr = allocateAddress(arena, PROP_NOMINAL_SAMPLE_RATE, SCOPE_GLOBAL, K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN);
        MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_INT);
        sizePtr.set(ValueLayout.JAVA_INT, 0, Double.BYTES);
        MemorySegment ratePtr = arena.allocate(ValueLayout.JAVA_DOUBLE);

        int err = (int) MH_GET_PROP_DATA.invokeExact(devId, addr, 0, MemorySegment.NULL, sizePtr, ratePtr);
        return err == 0 ? ratePtr.get(ValueLayout.JAVA_DOUBLE, 0) : 0.0;
    }

    private static boolean readIsAlive(Arena arena, int devId) throws Throwable {
        MemorySegment addr = allocateAddress(arena, PROP_DEVICE_IS_ALIVE, SCOPE_GLOBAL, K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN);
        MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_INT);
        sizePtr.set(ValueLayout.JAVA_INT, 0, Integer.BYTES);
        MemorySegment alivePtr = arena.allocate(ValueLayout.JAVA_INT);

        int err = (int) MH_GET_PROP_DATA.invokeExact(devId, addr, 0, MemorySegment.NULL, sizePtr, alivePtr);
        return err == 0 && alivePtr.get(ValueLayout.JAVA_INT, 0) != 0;
    }

    private static MemorySegment allocateAddress(Arena arena, int selector, int scope, int element) {
        MemorySegment seg = arena.allocate(12, 4);
        seg.set(ValueLayout.JAVA_INT, 0, selector);
        seg.set(ValueLayout.JAVA_INT, 4, scope);
        seg.set(ValueLayout.JAVA_INT, 8, element);
        return seg;
    }

    private static int fourCC(String s) {
        return ((s.charAt(0) & 0xFF) << 24)
                | ((s.charAt(1) & 0xFF) << 16)
                | ((s.charAt(2) & 0xFF) << 8)
                | (s.charAt(3) & 0xFF);
    }
}
