package com.studio.fm9.ui;

import java.util.function.Function;

import javax.swing.SwingUtilities;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.testsupport.ScriptedLlm;

/**
 * A workbench controller on the simulated FM9 with a scripted planner, for UI tests.
 * Background polling is not started: a test asks for a rig read with {@link #refresh()}.
 */
record SimWorkbench(
        SimFm9MidiTransport sim,
        LlmClientHandle llm,
        NativeFm9ToneEngine engine,
        StudioEventBus bus,
        Fm9TempoSyncConductor tempoSync,
        Fm9WorkbenchController controller
) implements AutoCloseable {

    static SimWorkbench open(String... planJson) {
        return openWith(engine -> engine, planJson);
    }

    /** As {@link #open}, with the controller talking to {@code wrap(engine)} instead of the engine itself. */
    static SimWorkbench openWith(Function<NativeFm9ToneEngine, Fm9ToneService> wrap, String... planJson) {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        LlmClientHandle llm = ScriptedLlm.handle(planJson);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llm, null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller =
                new Fm9WorkbenchController(wrap.apply(engine), tempoSync, () -> "", null, bus);
        return new SimWorkbench(sim, llm, engine, bus, tempoSync, controller);
    }

    void onEdt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    /** Runs {@code r} on the EDT, then waits until everything it started has finished. */
    void run(Runnable r) throws Exception {
        onEdt(r);
        settle();
    }

    void settle() throws Exception {
        controller.awaitWorkerIdleForTest();
        SwingUtilities.invokeAndWait(() -> { });
    }

    /** One rig read, as a background poll would do. */
    void refresh() throws Exception {
        run(controller::refreshNowAsync);
    }

    @Override
    public void close() {
        controller.close();
        tempoSync.close();
        engine.close();
        llm.close();
        bus.close();
    }
}
