package com.studio.drive.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import javax.swing.JButton;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.DriveIds;
import com.studio.drive.ToyApp;

/** The driver reaches real listeners, and refuses anything a user could not do. */
class UiDriverTest {

    private ToyApp app;
    private UiDriver driver;

    @BeforeEach
    void setUp() {
        app = ToyApp.create();
        driver = new UiDriver(List.of(app.root), target -> null);
    }

    @Test
    void pressAndReleaseReachTheMouseListener() {
        Map<String, Object> pressed = onEdt(() -> driver.press("toy.hold"));
        assertEquals(1, pressed.get("listeners"));
        assertTrue(app.engine.held);
        assertEquals("HELD", app.status.getText());

        onEdt(() -> driver.release("toy.hold"));
        assertFalse(app.engine.held);
        assertEquals("IDLE", app.status.getText());
    }

    @Test
    void selectChoosesTabsByStableKeyNotByTitle() {
        app.tabs.setTitleAt(1, "Renamed For Display");
        onEdt(() -> driver.select("toy.tabs", "other"));
        assertEquals(1, app.tabs.getSelectedIndex());

        DriveException byTitle = expect(() -> driver.select("toy.tabs", "Renamed For Display"));
        assertEquals(DriveError.UNKNOWN_OPTION, byTitle.error());
        assertEquals(List.of("main", "other"), byTitle.details().get("choices"));
    }

    @Test
    void selectChoosesComboItemsByEnumNameAndRunsTheListener() {
        Map<String, Object> result = onEdt(() -> driver.select("toy.target", "BOTH"));
        assertEquals("BOTH", result.get("value"));
        assertEquals(ToyApp.Target.BOTH, app.engine.target);
        assertEquals(DriveError.UNKNOWN_OPTION, expect(() -> driver.select("toy.target", "NEITHER")).error());
    }

    @Test
    void setUsesRealUnitsAndRejectsValuesOffTheGridOrOutOfRange() {
        Map<String, Object> result = onEdt(() -> driver.set("toy.depth", -6.0));
        assertEquals(-6.0, result.get("value"));
        assertEquals(true, result.get("changed"));
        assertEquals(-6.0, app.engine.depthDb, 1e-12);

        assertEquals(DriveError.INVALID_VALUE, expect(() -> driver.set("toy.depth", -6.05)).error());
        assertEquals(DriveError.INVALID_VALUE, expect(() -> driver.set("toy.depth", -30.0)).error());
        assertEquals(-6.0, app.engine.depthDb, 1e-12, "a refused value must not reach the listener");
    }

    @Test
    void clickRunsTheActionListener() {
        onEdt(() -> driver.click("toy.button"));
        assertEquals(1, app.clicks);
    }

    @Test
    void twoControlsWithOneIdAreRefusedAndNothingIsDispatched() {
        ToyApp.onEdt(() -> {
            JButton twin = new JButton("Twin");
            DriveIds.tag(twin, "toy.button");
            twin.addActionListener(e -> app.clicks += 10);
            app.mainPage.add(twin);
        });
        DriveException e = expect(() -> driver.click("toy.button"));
        assertEquals(DriveError.AMBIGUOUS_TARGET, e.error());
        assertEquals(2, e.details().get("matches"));
        assertEquals(0, app.clicks);
    }

    @Test
    void unknownDisabledAndHiddenControlsAreRefused() {
        assertEquals(DriveError.UNKNOWN_TARGET, expect(() -> driver.click("toy.nothing")).error());

        ToyApp.onEdt(() -> app.button.setEnabled(false));
        assertEquals(DriveError.DISABLED, expect(() -> driver.click("toy.button")).error());
        ToyApp.onEdt(() -> app.button.setEnabled(true));

        // On a tab that is not selected: a user could not reach it.
        assertEquals(DriveError.NOT_VISIBLE, expect(() -> driver.click("toy.hidden_button")).error());

        // Inside a hidden container.
        ToyApp.onEdt(() -> app.mainPage.setVisible(false));
        assertEquals(DriveError.NOT_VISIBLE, expect(() -> driver.click("toy.button")).error());
        assertEquals(0, app.clicks);
    }

    @Test
    void aModalDialogInFrontBlocksTheAction() {
        UiDriver blocked = new UiDriver(List.of(app.root), target -> "Save Profile");
        DriveException e = expect(() -> blocked.click("toy.button"));
        assertEquals(DriveError.BLOCKED_BY_MODAL, e.error());
        assertEquals("Save Profile", e.details().get("dialog"));
        assertEquals(0, app.clicks);
    }

    @Test
    void aHoldSurfaceWithNoListenerIsRefused() {
        assertEquals(DriveError.NO_LISTENER, expect(() -> driver.press("toy.deaf_hold")).error());
    }

    @Test
    void actionsThatDoNotFitTheControlAreRefused() {
        assertEquals(DriveError.UNSUPPORTED_ACTION, expect(() -> driver.click("toy.status")).error());
        assertEquals(DriveError.UNSUPPORTED_ACTION, expect(() -> driver.press("toy.button")).error());
        assertEquals(DriveError.UNSUPPORTED_ACTION, expect(() -> driver.set("toy.target", 1.0)).error());
    }

    @Test
    void aControlOutsideTheRootsCannotBeFoundAtAll() {
        UiDriver narrow = new UiDriver(List.of(app.otherPage), target -> null);
        assertEquals(DriveError.UNKNOWN_TARGET, expect(() -> narrow.press("toy.hold")).error());
        assertFalse(app.engine.held);
    }

    @Test
    void aReleaseIsStillDeliveredAfterTheControlIsDisabled() {
        onEdt(() -> driver.press("toy.hold"));
        ToyApp.onEdt(() -> app.hold.setEnabled(false));
        onEdt(() -> driver.release("toy.hold"));
        assertFalse(app.engine.held, "a release is cleanup and must get through");
    }

    @Test
    void treeReportsTypedValueMetadata() {
        List<UiNode> nodes = onEdt(() -> driver.tree("toy"));
        UiNode depth = find(nodes, "toy.depth");
        assertEquals("slider", depth.role());
        assertEquals(-12.0, depth.value());
        assertEquals(-24.0, depth.min());
        assertEquals(0.0, depth.max());
        assertEquals(0.1, depth.step());
        assertEquals("dB", depth.unit());

        UiNode target = find(nodes, "toy.target");
        assertEquals("combo", target.role());
        assertEquals("A_ONLY", target.value());
        assertEquals(List.of("A_ONLY", "BOTH"), target.choices());

        UiNode tabs = find(nodes, "toy.tabs");
        assertEquals("main", tabs.value());
        assertEquals(List.of("main", "other"), tabs.choices());

        assertEquals("hold", find(nodes, "toy.hold").role());
        assertFalse(find(nodes, "toy.hidden_button").visible());
        assertTrue(onEdt(() -> driver.tree("toy.tabs")).size() == 1, "scope is an exact ID or a dotted prefix");
    }

    private static UiNode find(List<UiNode> nodes, String id) {
        UiNode node = nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
        assertNotNull(node, id);
        return node;
    }

    private static <T> T onEdt(Supplier<T> body) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        ToyApp.onEdt(() -> {
            try {
                result.set(body.get());
            } catch (RuntimeException e) {
                failure.set(e);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }

    private static DriveException expect(Supplier<?> body) {
        try {
            onEdt(body);
        } catch (DriveException e) {
            return e;
        }
        fail("Expected the action to be refused");
        return null;
    }
}
