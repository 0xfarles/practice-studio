package com.studio.fm9;

import java.util.List;
import java.util.Optional;

import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;

/**
 * Pure-Java conversational &amp; reviewed-plan service contract for Fractal FM9
 * USB-MIDI tone control, live track BPM sync, and lossless edit-buffer snapshots.
 */
public interface Fm9ToneService extends AutoCloseable {

    int MIN_TEMPO_BPM = 30;
    int MAX_TEMPO_BPM = 250;

    /** Queries current FM9 connectivity, loaded preset, active scene, and grid blocks. */
    Fm9RigState fetchState();

    /** Returns the full decoded 6x14 grid + parameter snapshot when supported. */
    default Optional<FullRigSnapshot> fetchFullSnapshot() {
        return Optional.empty();
    }

    /** Optional direct hardware/simulator API for interactive grid &amp; inspector controls. */
    default Optional<Fm9RigApi> directRigApi() {
        return Optional.empty();
    }

    /** Catalog backing block metadata, categories, subtypes, and DSP estimates. */
    default Fm9UnifiedCatalog catalog() {
        return Fm9UnifiedCatalog.loadDefault();
    }

    /** Returns true when an AI provider/API key is configured for chat &amp; natural-language planning. */
    default boolean isLlmAvailable() {
        return true;
    }

    /** Conversational tone discussion grounded in the live FM9 rig with zero hardware writes. */
    Fm9ChatReply chat(List<ChatMessage> messages);

    /** Generates a subtype-validated, human-reviewable FM9 change plan. */
    Fm9PlanProposal plan(String prompt, boolean wholeRig);

    /** Transmits a human-confirmed plan to the FM9 volatile edit buffer with 0x1F readback verification. */
    Fm9ApplyReport applyPlan(Fm9PlanProposal proposal);

    /** Fast 1-action tempo write (SysEx 0x14, 30..250 BPM) preserving Undo state. */
    boolean setTempo(int bpm);

    /** Fast 1-action scene switch (1..8) preserving Undo state. */
    boolean setScene(int scene1Based);

    /** Queries current Undo and A/B edit-buffer snapshot readiness. */
    Fm9SnapshotStatus fetchSnapshots();

    /** Restores the pre-apply Undo edit-buffer snapshot. */
    boolean undo();

    /** Toggles between A and B edit-buffer comparison slots. */
    boolean toggleAb();

    @Override
    void close();
}
