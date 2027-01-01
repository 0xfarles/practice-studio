package com.studio.mixer.ffm;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.studio.mixer.MixEngine;

/**
 * Optional Room Monitor hardware output session enforcing single-owner monitor handoff and
 * zero-feedback safety:
 *
 * <ul>
 *   <li>Starts <b>Disarmed</b> on launch so Practice Studio's existing {@code MonitorBusPumper}
 *       continues undisturbed until this Room Monitor output is explicitly armed and running.</li>
 *   <li>Refuses to arm on any {@code BlackHole} virtual device (feedback hazard into Hello A2A) or
 *       on the same device currently selected/armed for the Model Send (double-audio hazard).</li>
 *   <li>Fires {@code onActiveMonitorOwnerChanged.accept(true)} strictly after {@code startPullOutput}
 *       succeeds, and fires {@code onActiveMonitorOwnerChanged.accept(false)} immediately on disarm,
 *       device disconnect, or close — ensuring a <b>single active monitor owner at all times</b>.</li>
 * </ul>
 */
public final class MonitorOutputSessionController implements AutoCloseable {

    private final MixEngine engine;
    private final AudioOutputBackend backend;
    private final BooleanSupplier isModelSendArmed;
    private final Supplier<String> modelDeviceIdSupplier;
    private final Supplier<String> modelDeviceNameSupplier;
    private final Consumer<Boolean> onActiveMonitorOwnerChanged;

    private final Object lock = new Object();
    private List<AudioOutputDevice> devices;
    private String selectedDeviceId = null;
    private boolean armed = false;
    private String statusMessage = "Room Monitor disarmed · Studio's existing Room Monitor remains active";
    private boolean errorStatus = false;
    private volatile Runnable onStateChange;
    private boolean closed = false;

    public MonitorOutputSessionController(
            MixEngine engine,
            AudioOutputBackend backend,
            BooleanSupplier isModelSendArmed,
            Supplier<String> modelDeviceIdSupplier,
            Supplier<String> modelDeviceNameSupplier,
            Consumer<Boolean> onActiveMonitorOwnerChanged
    ) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.isModelSendArmed = Objects.requireNonNull(isModelSendArmed, "isModelSendArmed");
        this.modelDeviceIdSupplier = Objects.requireNonNull(modelDeviceIdSupplier, "modelDeviceIdSupplier");
        this.modelDeviceNameSupplier = Objects.requireNonNull(modelDeviceNameSupplier, "modelDeviceNameSupplier");
        this.onActiveMonitorOwnerChanged = onActiveMonitorOwnerChanged;
        this.devices = backend.availableOutputDevices();
    }

    public void setOnStateChange(Runnable listener) {
        this.onStateChange = listener;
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
        boolean lost = false;
        String reason = null;
        synchronized (lock) {
            this.devices = refreshed;
            if (armed && selectedDeviceId != null) {
                boolean ok = false;
                for (AudioOutputDevice d : refreshed) {
                    if (d.id().equals(selectedDeviceId) && d.isCompatible48kStereo()) {
                        ok = true;
                        break;
                    }
                }
                if (!ok) {
                    lost = true;
                    reason = "Room Monitor device (" + selectedDeviceId
                            + ") disconnected. Monitor disarmed; Studio Room Monitor restored.";
                }
            }
        }
        if (lost) {
            handleUnexpectedDisconnect(reason);
        } else {
            notifyStateChange();
        }
    }

    public void selectDevice(String deviceId) {
        String normalized = (deviceId == null || deviceId.isBlank()) ? null : deviceId;
        if (isArmed()) {
            disarm(null);
        }
        synchronized (lock) {
            this.selectedDeviceId = normalized;
            this.errorStatus = false;
            AudioOutputDevice dev = selectedDevice();
            if (dev == null) {
                statusMessage = "Room Monitor disarmed · Studio's existing Room Monitor remains active";
            } else if (dev.isBlackHoleFamily()) {
                errorStatus = true;
                statusMessage = "Blocked: '" + dev.name() + "' feeds Hello A2A input — choose headphones/speakers for Room Monitor";
            } else {
                statusMessage = "Room Monitor ready (" + dev.name() + ") · Click Arm Monitor to take over from Studio Monitor";
            }
        }
        notifyStateChange();
    }

    public boolean armMonitor() {
        List<AudioOutputDevice> refreshed = backend.availableOutputDevices();
        AudioOutputDevice target = null;
        synchronized (lock) {
            if (closed) {
                return false;
            }
            this.devices = refreshed;
            if (selectedDeviceId == null || selectedDeviceId.isBlank()) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = "Select headphones or speakers explicitly before arming Room Monitor.";
                notifyStateChange();
                return false;
            }
            for (AudioOutputDevice d : refreshed) {
                if (d.id().equals(selectedDeviceId)) {
                    target = d;
                    break;
                }
            }
            if (target == null) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = "Selected Room Monitor device (" + selectedDeviceId + ") is missing. Studio Monitor kept active.";
                notifyStateChange();
                return false;
            }
            if (target.isBlackHoleFamily()) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = "Refused to arm Room Monitor on '" + target.name()
                        + "' (BlackHole feeds Hello A2A input). Studio Monitor kept active.";
                notifyStateChange();
                return false;
            }
            String modelId = modelDeviceIdSupplier.get();
            String modelName = modelDeviceNameSupplier.get();
            if ((modelId != null && modelId.equals(target.id()))
                    || (modelName != null && modelName.equalsIgnoreCase(target.name()))) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = "Room Monitor device ('" + target.name()
                        + "') matches Model Send device. Choose separate headphones/speakers.";
                notifyStateChange();
                return false;
            }
        }

        engine.monitorOutputRing().clear();
        try {
            backend.startPullOutput(
                    target.id(),
                    (buf, frames) -> engine.pullMonitorInterleaved(buf, frames, !isModelSendArmed.getAsBoolean()),
                    this::handleUnexpectedDisconnect
            );
            synchronized (lock) {
                this.armed = true;
                this.errorStatus = false;
                this.statusMessage = "Room Monitor ARMED on " + target.name() + " (Guitar muted by default; Studio Monitor handed off)";
            }
            fireOwnerChanged(true);
            notifyStateChange();
            return true;
        } catch (IOException e) {
            backend.stopOutput();
            synchronized (lock) {
                this.armed = false;
                this.errorStatus = true;
                this.statusMessage = (e.getMessage() != null ? e.getMessage() : e.toString())
                        + " (Studio Room Monitor kept active)";
            }
            fireOwnerChanged(false);
            notifyStateChange();
            return false;
        }
    }

    public void disarm() {
        disarm("Room Monitor disarmed · Studio's existing Room Monitor restored");
    }

    public void disarm(String customMessage) {
        boolean wasArmed;
        synchronized (lock) {
            wasArmed = this.armed;
            this.armed = false;
            if (customMessage != null) {
                this.errorStatus = false;
                this.statusMessage = customMessage;
            }
        }
        backend.stopOutput();
        if (wasArmed) {
            fireOwnerChanged(false);
        }
        notifyStateChange();
    }

    private void handleUnexpectedDisconnect(String reason) {
        boolean wasArmed;
        synchronized (lock) {
            wasArmed = this.armed;
            this.armed = false;
            this.errorStatus = true;
            this.statusMessage = reason;
        }
        backend.stopOutput();
        if (wasArmed) {
            fireOwnerChanged(false);
        }
        notifyStateChange();
    }

    private void fireOwnerChanged(boolean mixerOwnsMonitor) {
        if (onActiveMonitorOwnerChanged != null) {
            onActiveMonitorOwnerChanged.accept(mixerOwnsMonitor);
        }
    }

    private void notifyStateChange() {
        Runnable cb = this.onStateChange;
        if (cb != null) {
            cb.run();
        }
    }

    @Override
    public void close() {
        boolean wasArmed;
        synchronized (lock) {
            closed = true;
            wasArmed = armed;
            armed = false;
        }
        backend.stopOutput();
        if (wasArmed) {
            fireOwnerChanged(false);
        }
    }
}
