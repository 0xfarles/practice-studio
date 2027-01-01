package com.studio.mixer.ffm;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.studio.mixer.MixEngine;

/**
 * Enforces Studio Mixer's hardware output routing &amp; safety rules:
 * <ol>
 *   <li>Starts <b>disarmed</b> on launch (no audio sent to any hardware or virtual device).</li>
 *   <li>Only pre-highlights {@code BlackHole 2ch} in the selector when present; <b>never</b>
 *       auto-selects built-in speakers or headphones.</li>
 *   <li>Refuses missing, offline, mono, or non-48 kHz devices with a clear diagnostic banner
 *       and zero automatic fallback substitution.</li>
 *   <li>Optionally runs a lightweight 10 ms (480-frame @ 48 kHz) offline preview clock while
 *       disarmed so meters and <i>Give me space</i> can be tested without arming output.</li>
 * </ol>
 */
public final class OutputSessionController implements AutoCloseable {

    private final MixEngine engine;
    private final AudioOutputBackend backend;
    private final boolean enableOfflinePreviewWhenDisarmed;

    private final Object lock = new Object();
    private List<AudioOutputDevice> devices;
    private String selectedDeviceId;
    private boolean armed = false;
    private String statusMessage;
    private boolean errorStatus = false;
    private volatile Runnable onStateChange;
    private volatile BooleanSupplier externalClockActive = () -> false;
    private boolean closed = false;

    private ScheduledExecutorService offlineExecutor;
    private ScheduledFuture<?> offlineTask;
    private final float[] offlineScratch = new float[480 * 2];

    public OutputSessionController(
            MixEngine engine,
            AudioOutputBackend backend,
            boolean enableOfflinePreviewWhenDisarmed
    ) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.enableOfflinePreviewWhenDisarmed = enableOfflinePreviewWhenDisarmed;
        this.devices = backend.availableOutputDevices();

        AudioOutputDevice blackHole = findBlackHole2ch(this.devices);
        if (blackHole != null) {
            this.selectedDeviceId = blackHole.id();
            this.statusMessage = "Output disarmed · Ready to arm " + blackHole.name() + " (48 kHz stereo)";
        } else {
            // Never pre-select MacBook Pro Speakers or headphones when BlackHole 2ch is absent.
            this.selectedDeviceId = null;
            this.statusMessage = "Output disarmed · Select BlackHole 2ch explicitly (offline meter preview active)";
        }

        if (enableOfflinePreviewWhenDisarmed) {
            startOfflinePreviewClockLocked();
        }
    }

    public MixEngine engine() {
        return engine;
    }

    public AudioOutputBackend backend() {
        return backend;
    }

    public void setOnStateChange(Runnable listener) {
        this.onStateChange = listener;
    }

    /** Suppresses the 10 ms preview timer whenever an armed Room Monitor hardware clock is driving {@link MixEngine}. */
    public void setExternalClockActiveSupplier(BooleanSupplier supplier) {
        this.externalClockActive = supplier != null ? supplier : () -> false;
    }

    public List<AudioOutputDevice> devices() {
        synchronized (lock) {
            return devices;
        }
    }

    public String selectedDeviceId() {
        synchronized (lock) {
            return selectedDeviceId;
        }
    }

    public AudioOutputDevice selectedDevice() {
        synchronized (lock) {
            if (selectedDeviceId == null) {
                return null;
            }
            for (AudioOutputDevice d : devices) {
                if (d.id().equals(selectedDeviceId)) {
                    return d;
                }
            }
            return null;
        }
    }

    public boolean isArmed() {
        synchronized (lock) {
            return armed;
        }
    }

    public String statusMessage() {
        synchronized (lock) {
            return statusMessage;
        }
    }

    public boolean isErrorStatus() {
        synchronized (lock) {
            return errorStatus;
        }
    }

    public void refreshDevices() {
        List<AudioOutputDevice> refreshed = backend.availableOutputDevices();
        boolean disconnected = false;
        String disconnectReason = null;

        synchronized (lock) {
            this.devices = refreshed;
            if (!armed && selectedDeviceId == null) {
                AudioOutputDevice bh = findBlackHole2ch(refreshed);
                if (bh != null) {
                    selectedDeviceId = bh.id();
                    if (!errorStatus) {
                        statusMessage = "Output disarmed · Ready to arm " + bh.name() + " (48 kHz stereo)";
                    }
                }
            } else if (armed && selectedDeviceId != null) {
                boolean stillValid = false;
                for (AudioOutputDevice d : refreshed) {
                    if (d.id().equals(selectedDeviceId) && d.isCompatible48kStereo()) {
                        stillValid = true;
                        break;
                    }
                }
                if (!stillValid) {
                    disconnected = true;
                    disconnectReason = "Selected output device (" + selectedDeviceId
                            + ") is no longer available at 48 kHz stereo. Output disarmed; no fallback speaker substituted.";
                }
            }
        }

        if (disconnected) {
            handleUnexpectedDisconnect(disconnectReason);
        } else {
            notifyStateChange();
        }
    }

    public void selectDevice(String deviceId) {
        String normalized = (deviceId == null || deviceId.isBlank()) ? null : deviceId;
        boolean wasArmed;
        synchronized (lock) {
            wasArmed = armed;
        }
        if (wasArmed) {
            disarm(null);
        }

        synchronized (lock) {
            this.selectedDeviceId = normalized;
            this.errorStatus = false;
            AudioOutputDevice dev = selectedDevice();
            if (dev != null) {
                if (dev.isBlackHole2ch()) {
                    statusMessage = "Output disarmed · Selected " + dev.name() + " (click Arm Output to transmit)";
                } else {
                    statusMessage = "Output disarmed · Selected '" + dev.name()
                            + "' (caution: non-BlackHole device; keep room monitoring on FM9/Studio)";
                }
            } else {
                statusMessage = "Output disarmed · Offline 48 kHz preview mode (no hardware output)";
            }
        }
        notifyStateChange();
    }

    public boolean armOutput() {
        List<AudioOutputDevice> refreshed = backend.availableOutputDevices();
        String uid;
        synchronized (lock) {
            if (closed) {
                return false;
            }
            this.devices = refreshed;
            uid = this.selectedDeviceId;
            if (uid == null || uid.isBlank()) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = "No hardware output selected. Choose BlackHole 2ch explicitly before arming output.";
                notifyStateChange();
                return false;
            }
            stopOfflinePreviewClockLocked();
        }

        try {
            backend.startOutput(uid, engine, this::handleUnexpectedDisconnect);
            synchronized (lock) {
                this.armed = true;
                this.errorStatus = false;
                AudioOutputDevice dev = selectedDevice();
                String name = dev != null ? dev.name() : uid;
                this.statusMessage = "Armed · Sending 48 kHz stereo mix to " + name + " (mixer room monitor OFF)";
            }
            notifyStateChange();
            return true;
        } catch (IOException e) {
            backend.stopOutput();
            synchronized (lock) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = e.getMessage() != null ? e.getMessage() : e.toString();
                if (enableOfflinePreviewWhenDisarmed && !closed) {
                    startOfflinePreviewClockLocked();
                }
            }
            notifyStateChange();
            return false;
        }
    }

    public void disarm() {
        disarm("Output disarmed · Hardware output silent");
    }

    public void disarm(String customMessage) {
        backend.stopOutput();
        synchronized (lock) {
            this.armed = false;
            if (customMessage != null) {
                this.errorStatus = false;
                this.statusMessage = customMessage;
            }
            if (enableOfflinePreviewWhenDisarmed && !closed) {
                startOfflinePreviewClockLocked();
            }
        }
        notifyStateChange();
    }

    private void handleUnexpectedDisconnect(String reason) {
        backend.stopOutput();
        synchronized (lock) {
            this.armed = false;
            this.errorStatus = true;
            this.statusMessage = reason;
            if (enableOfflinePreviewWhenDisarmed && !closed) {
                startOfflinePreviewClockLocked();
            }
        }
        notifyStateChange();
    }

    private void startOfflinePreviewClockLocked() {
        if (armed || offlineTask != null || closed) {
            return;
        }
        if (offlineExecutor == null) {
            offlineExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "studio-mixer-offline-clock");
                t.setDaemon(true);
                return t;
            });
        }
        // 10 ms period = 480 frames @ 48,000 Hz
        offlineTask = offlineExecutor.scheduleAtFixedRate(() -> {
            if (!isArmed() && !externalClockActive.getAsBoolean()) {
                engine.processInterleaved(offlineScratch, 480);
            }
        }, 10L, 10L, TimeUnit.MILLISECONDS);
    }

    private void stopOfflinePreviewClockLocked() {
        if (offlineTask != null) {
            offlineTask.cancel(false);
            offlineTask = null;
        }
    }

    private void notifyStateChange() {
        Runnable cb = this.onStateChange;
        if (cb != null) {
            cb.run();
        }
    }

    private static AudioOutputDevice findBlackHole2ch(List<AudioOutputDevice> list) {
        for (AudioOutputDevice d : list) {
            if (d.isBlackHole2ch()) {
                return d;
            }
        }
        return null;
    }

    @Override
    public void close() {
        synchronized (lock) {
            closed = true;
            stopOfflinePreviewClockLocked();
            if (offlineExecutor != null) {
                offlineExecutor.shutdownNow();
                offlineExecutor = null;
            }
            armed = false;
        }
        backend.stopOutput();
    }
}
