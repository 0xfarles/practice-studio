package com.studio.fm9.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9FxProfileStoreAndBuiltinsTest {

    @Test
    void allThirtySevenBuiltInFactoryProfilesAndRoleBanksMatchFw13CatalogExactly() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        List<Fm9FxProfile> builtIns = Fm9BuiltinFxProfiles.all();
        assertEquals(37, builtIns.size(), "Expected 37 built-in factory profiles");

        // Verify all 4 built-in role banks resolve every slot cleanly
        List<Fm9FxPerformanceBank> banks = Fm9BuiltinFxProfiles.builtinBanks();
        assertEquals(4, banks.size(), "Expected 4 built-in role banks (Sync Key, Melodic Lead, Triad Comping, Multitap)");
        for (Fm9FxPerformanceBank bank : banks) {
            assertEquals(4, bank.slots().size(), bank.name() + " must have 4 slots");
            for (BankSlotBinding slot : bank.slots()) {
                assertTrue(Fm9BuiltinFxProfiles.findById(slot.profileId()).isPresent(),
                        "Bank " + bank.name() + " slot " + slot.slotIndex() + " points to missing profile " + slot.profileId());
            }
        }

        for (Fm9FxProfile profile : builtIns) {
            assertTrue(profile.builtIn(), profile.id() + " must be builtIn=true");
            BlockSpec blk = catalog.block(profile.targetFamily())
                    .orElseThrow(() -> new AssertionError("Unknown block family in " + profile.id()));
            assertTrue(blk.effectIdForInstance(profile.preferredInstance()).isPresent(),
                    "Invalid instance on " + profile.id());
            if ("SYNTH".equals(profile.targetFamily())) {
                assertEquals(1, profile.preferredInstance(), "FM9 hardware supports 1 SYNTH instance");
            }

            SubtypeSpec sub = null;
            if (!profile.subtype().isBlank()) {
                sub = blk.findSubtype(profile.subtype())
                        .orElseThrow(() -> new AssertionError(
                                "Unknown subtype '" + profile.subtype() + "' in " + profile.id()));
                assertTrue(catalog.resolveType(blk.family(), profile.subtype()).isPresent(),
                        "Could not resolve type for " + profile.id());
            }

            // Every static continuous/numeric_enum param must exist, not be enum, be in range, and be subtype-active
            for (Map.Entry<String, Double> e : profile.staticParams().entrySet()) {
                ParamSpec p = blk.findParam(e.getKey())
                        .orElseThrow(() -> new AssertionError(
                                "Unknown param " + e.getKey() + " in " + profile.id()));
                assertFalse(p.isEnum(), e.getKey() + " is an enum, not numeric, in " + profile.id());
                if (sub != null) {
                    assertTrue(sub.isPidActive(p.pid()),
                            e.getKey() + " (pid " + p.pid() + ") is INACTIVE on "
                                    + profile.subtype() + " in " + profile.id());
                }
                double val = e.getValue();
                assertTrue(val >= p.min() - 1e-4 && val <= p.max() + 1e-4,
                        e.getKey() + "=" + val + " out of range [" + p.min() + ".." + p.max() + "] in " + profile.id());
            }

            // Every static enum param must exist, be enum, resolve to a valid ordinal, and be subtype-active
            for (Map.Entry<String, String> e : profile.staticEnums().entrySet()) {
                ParamSpec p = blk.findParam(e.getKey())
                        .orElseThrow(() -> new AssertionError(
                                "Unknown enum param " + e.getKey() + " in " + profile.id()));
                assertTrue(p.isEnum(), e.getKey() + " is not an enum in " + profile.id());
                if (sub != null) {
                    assertTrue(sub.isPidActive(p.pid()),
                            e.getKey() + " (pid " + p.pid() + ") is INACTIVE on "
                                    + profile.subtype() + " in " + profile.id());
                }
                assertTrue(p.resolveOptionOrdinal(e.getValue()) >= 0,
                        "Invalid enum option '" + e.getValue() + "' for " + e.getKey() + " in " + profile.id());
            }

            // Every macro knob must reference a valid catalog param on that block
            assertFalse(profile.macros().isEmpty(), profile.id() + " should expose live macros");
            for (MacroKnobSpec macro : profile.macros()) {
                ParamSpec mp = blk.findParam(macro.paramName())
                        .orElseThrow(() -> new AssertionError(
                                "Unknown macro param " + macro.paramName() + " in " + profile.id()));
                if (!macro.curatedOptions().isEmpty()) {
                    for (String opt : macro.curatedOptions()) {
                        assertTrue(mp.resolveOptionOrdinal(opt) >= 0,
                                "Invalid curated option '" + opt + "' on macro " + macro.label());
                    }
                }
            }
        }
    }

    @Test
    void atomicJsonRoundTripCloneDeleteAndBankPersistence(@TempDir Path tempDir) throws Exception {
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir);
        assertEquals(37, store.listAll().size());
        assertTrue(store.listUserProfiles().isEmpty());

        Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
        Fm9FxProfile cloned = store.cloneToUser(halo, "My Warm Dorian Halo");
        assertFalse(cloned.builtIn());
        assertEquals("My Warm Dorian Halo", cloned.name());

        Fm9FxProfile tweaked = store.saveUser(cloned.withUpdatedParam("RESONATOR_LEVEL", -5.5, null));
        assertEquals(-5.5, tweaked.staticParams().get("RESONATOR_LEVEL"));

        Fm9FxProfile reloaded = store.findById(tweaked.id()).orElseThrow();
        assertEquals(-5.5, reloaded.staticParams().get("RESONATOR_LEVEL"));
        assertEquals(38, store.listAll().size());
        assertEquals(1, store.listUserProfiles().size());

        // Built-in profiles cannot be deleted
        assertFalse(store.deleteUser(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC));
        assertTrue(store.deleteUser(tweaked.id()));
        assertTrue(store.listUserProfiles().isEmpty());

        // Custom Performance Bank round-trip
        Fm9FxPerformanceBank customBank = new Fm9FxPerformanceBank(
                1, "custom", "Jam Bank",
                List.of(
                        new BankSlotBinding(0, "Harm", Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC, "A"),
                        new BankSlotBinding(1, "Drone", Fm9BuiltinFxProfiles.ID_SYNTH_DRONE, "A"),
                        new BankSlotBinding(2, "Arp", Fm9BuiltinFxProfiles.ID_SPACE_ARP, "C"),
                        new BankSlotBinding(3, "Reso", Fm9BuiltinFxProfiles.ID_RESONATOR_HALO, "A")
                ));
        store.saveActiveBank(customBank);
        Fm9FxPerformanceBank loadedBank = store.loadActiveBank();
        assertEquals("Jam Bank", loadedBank.name());
        assertEquals(Fm9BuiltinFxProfiles.ID_SYNTH_DRONE, loadedBank.slots().get(1).profileId());
    }

    @Test
    void captureFromLiveBlockFiltersModifiersBypassAndDynamicSyncKeys() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "E").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_SCALE", "DORIAN").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_HARM1", "3").ok());
            assertTrue(client.setParam("PITCH", 1, "PITCH_MIX", 40.0).ok());

            // Attach an expression pedal modifier to PITCH_MIX (pid 38)
            sim.attachModifier(0, 10, 110, 38);

            FullRigSnapshot snap = client.readFullRigSnapshot();
            RigBlockSnapshot pitch = snap.blocks().stream()
                    .filter(b -> "PITCH".equals(b.family()))
                    .findFirst()
                    .orElseThrow();

            Fm9FxProfile captured = Fm9FxProfileCapture.captureFromLiveBlock(
                    pitch, Fm9GridModel.fromSnapshot(snap, catalog), catalog, "Live Twin", "Captured live");

            assertFalse(captured.builtIn());
            assertEquals("PITCH", captured.targetFamily());
            assertEquals("Dual Diatonic", captured.subtype());
            assertEquals(PlacementStrategy.SERIAL_POST_CAB, captured.placement());
            assertTrue(captured.syncBinding().bindPitchKey());
            assertTrue(captured.syncBinding().bindPitchScale());
            assertEquals("3", captured.staticEnums().get("PITCH_HARM1"));
            assertFalse(captured.staticEnums().containsKey("PITCH_KEY"), "Dynamic PITCH_KEY must be stripped");
            assertFalse(captured.staticEnums().containsKey("PITCH_SCALE"), "Dynamic PITCH_SCALE must be stripped");
            assertFalse(captured.staticParams().containsKey("PITCH_MIX"), "Modifier-driven PITCH_MIX must be stripped");
            assertFalse(captured.staticParams().containsKey("PITCH_BYPASS"), "Bypass flag must be stripped");
        }
    }
}
