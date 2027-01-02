package com.studio.drive.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Frame;
import java.awt.Window;
import java.awt.event.HierarchyEvent;
import java.awt.event.HierarchyListener;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JSlider;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.DriveIds;

/**
 * Finds tagged controls and operates them through the same Swing entry points real input uses,
 * so the application's own listeners run.
 *
 * <p>Every method must be called on the event dispatch thread. A control is resolved and
 * checked in the same call that acts on it, so nothing can change in between.
 */
public final class UiDriver {

    /** Reports a modal dialog that would stop a user from reaching a control. */
    public interface ModalProbe {
        /** Returns the title of a showing modal dialog that does not contain {@code target}, or null. */
        String blockingModalTitle(Component target);
    }

    /** Looks at the real windows of this JVM. */
    public static final ModalProbe REAL_WINDOWS = target -> {
        Window owner = SwingUtilities.getWindowAncestor(target);
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog d && d.isShowing() && d.isModal() && !ownedBy(owner, d)) {
                if (d.getModalityType() == Dialog.ModalityType.DOCUMENT_MODAL
                        && document(owner) != document(d)) continue;
                String title = d.getTitle();
                return title == null || title.isBlank() ? "(untitled dialog)" : title;
            }
        }
        return null;
    };

    private static Window document(Window window) {
        while (window != null && window.getOwner() != null) window = window.getOwner();
        return window;
    }

    private static boolean ownedBy(Window window, Dialog dialog) {
        for (; window != null; window = window.getOwner()) {
            if (window == dialog) return true;
        }
        return false;
    }

    private final List<Component> roots;
    private final ModalProbe modalProbe;

    public UiDriver(List<? extends Component> roots, ModalProbe modalProbe) {
        this.roots = List.copyOf(roots);
        this.modalProbe = modalProbe;
    }

    // ------------------------------------------------------------------ inspection

    /** Describes every tagged control whose ID equals {@code scope} or starts with it plus a dot. */
    public List<UiNode> tree(String scope) {
        List<UiNode> nodes = new ArrayList<>();
        for (Map.Entry<String, List<JComponent>> e : index().entrySet()) {
            String id = e.getKey();
            if (scope == null || scope.isBlank() || id.equals(scope) || id.startsWith(scope + ".")) {
                nodes.add(describe(e.getValue().get(0), e.getValue().size()));
            }
        }
        return nodes;
    }

    /** Number of distinct IDs under the roots. */
    public int idCount() {
        return index().size();
    }

    /**
     * Returns all tagged components whose ID equals {@code scope} or starts with {@code scope + "."}.
     * Must be called on the event dispatch thread.
     */
    public List<JComponent> componentsInScope(String scope) {
        List<JComponent> out = new ArrayList<>();
        for (Map.Entry<String, List<JComponent>> e : index().entrySet()) {
            String id = e.getKey();
            if (scope == null || scope.isBlank() || id.equals(scope) || id.startsWith(scope + ".")) {
                out.addAll(e.getValue());
            }
        }
        return out;
    }

    public UiNode describe(String id) {
        JComponent c = resolve(id);
        String hidden = hiddenReason(c);
        if (hidden != null) {
            throw new DriveException(DriveError.NOT_VISIBLE, hidden, Map.of("target", id));
        }
        return describe(c, 1);
    }

    // ------------------------------------------------------------------ actions

    public void validateSelect(String id, String option) {
        JComponent c = resolve(id);
        var choices = describe(c, 1).choices();
        if (choices == null) throw unsupported(id, "select", c);
        if (!choices.contains(option)) throw unknownOption(id, option, choices);
    }

    public Map<String, Object> select(String id, String option) {
        return select(id, option, () -> {});
    }

    public Map<String, Object> select(String id, String option, Runnable beforeDispatch) {
        JComponent c = resolveActionable(id);
        Map<String, Object> dispatched = new LinkedHashMap<>();
        if (c instanceof JTabbedPane tabs) {
            int index = -1;
            List<String> available = new ArrayList<>();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                String key = DriveIds.optionOf(tabs.getComponentAt(i));
                if (key != null) {
                    available.add(key);
                    if (key.equals(option)) {
                        index = i;
                    }
                }
            }
            if (index < 0) {
                throw unknownOption(id, option, available);
            }
            if (!tabs.isEnabledAt(index)) {
                throw new DriveException(DriveError.DISABLED, "Tab '" + option + "' is disabled",
                        Map.of("target", id));
            }
            beforeDispatch.run();
            tabs.setSelectedIndex(index);
            dispatched.put("listeners", tabs.getChangeListeners().length);
        } else if (c instanceof JComboBox<?> combo) {
            Object match = null;
            List<String> available = new ArrayList<>();
            for (int i = 0; i < combo.getItemCount(); i++) {
                Object item = combo.getItemAt(i);
                String key = optionKey(item);
                available.add(key);
                if (key.equals(option)) {
                    match = item;
                }
            }
            if (match == null) {
                throw unknownOption(id, option, available);
            }
            beforeDispatch.run();
            combo.setSelectedItem(match);
            dispatched.put("listeners", combo.getActionListeners().length);
        } else {
            throw unsupported(id, "select", c);
        }
        dispatched.put("value", describe(c, 1).value());
        return dispatched;
    }

    public Map<String, Object> click(String id) {
        return click(id, () -> {});
    }

    public Map<String, Object> click(String id, Runnable beforeDispatch) {
        JComponent c = resolveActionable(id);
        if (!(c instanceof AbstractButton button)) {
            throw unsupported(id, "click", c);
        }
        beforeDispatch.run();
        button.doClick(0);
        Map<String, Object> dispatched = new LinkedHashMap<>();
        dispatched.put("listeners", button.getActionListeners().length);
        return dispatched;
    }

    /** Sets a numeric control to {@code value} in real units. The value must lie on the control's grid. */
    public Map<String, Object> set(String id, double value) {
        return set(id, value, () -> {});
    }

    public Map<String, Object> set(String id, double value, Runnable beforeDispatch) {
        JComponent c = resolveActionable(id);
        int rounded = validateSet(id, value, c);
        JSlider slider = (JSlider) c;
        double scale = DriveIds.scaleOf(slider);
        int before = slider.getValue();
        beforeDispatch.run();
        slider.setValue(rounded);
        Map<String, Object> dispatched = new LinkedHashMap<>();
        dispatched.put("listeners", slider.getChangeListeners().length);
        dispatched.put("changed", before != slider.getValue());
        dispatched.put("value", scaled(slider.getValue(), scale));
        return dispatched;
    }

    /** Validate static constraints without requiring the tab to already be selected. */
    public void validateSet(String id, double value) {
        validateSet(id, value, resolve(id));
    }

    private int validateSet(String id, double value, JComponent c) {
        if (!(c instanceof JSlider slider)) {
            throw unsupported(id, "set", c);
        }
        double scale = DriveIds.scaleOf(slider);
        double raw = value / scale;
        long rounded = Math.round(raw);
        if (Double.isNaN(raw) || Math.abs(raw - rounded) > 1e-6) {
            throw new DriveException(DriveError.INVALID_VALUE,
                    "Value " + value + " is not on the control's grid (step " + scale + ")",
                    Map.of("target", id, "step", scale));
        }
        if (rounded < slider.getMinimum() || rounded > slider.getMaximum()) {
            throw new DriveException(DriveError.INVALID_VALUE,
                    "Value " + value + " is outside " + scaled(slider.getMinimum(), scale) + " to "
                            + scaled(slider.getMaximum(), scale),
                    Map.of("target", id, "min", scaled(slider.getMinimum(), scale),
                            "max", scaled(slider.getMaximum(), scale)));
        }
        return (int) rounded;
    }

    public Map<String, Object> press(String id) {
        return press(id, ignored -> {});
    }

    /** Watch the original press surface until release. Never dispatch inside a tree mutation. */
    public Runnable watchHold(JComponent component, java.util.function.Consumer<String> onLoss) {
        Window window = SwingUtilities.getWindowAncestor(component);
        if (window == null) return () -> {};
        var focus = new WindowAdapter() {
            @Override public void windowLostFocus(WindowEvent e) {
                SwingUtilities.invokeLater(() -> onLoss.accept("focus_lost"));
            }
        };
        HierarchyListener visibility = event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !component.isShowing()) {
                SwingUtilities.invokeLater(() -> onLoss.accept("surface_hidden"));
            }
        };
        window.addWindowFocusListener(focus);
        component.addHierarchyListener(visibility);
        return () -> {
            window.removeWindowFocusListener(focus);
            component.removeHierarchyListener(visibility);
        };
    }

    public Map<String, Object> press(String id, java.util.function.Consumer<JComponent> beforeDispatch) {
        JComponent c = resolveActionable(id);
        int listeners = requireHold(id, c);
        beforeDispatch.accept(c);
        dispatchHold(c, new MouseEvent(c, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
                InputEvent.BUTTON1_DOWN_MASK, c.getWidth() / 2, c.getHeight() / 2, 1, false, MouseEvent.BUTTON1));
        Map<String, Object> dispatched = new LinkedHashMap<>();
        dispatched.put("listeners", listeners);
        return dispatched;
    }

    /**
     * Releases a hold surface. A release is cleanup, so it is delivered even if the control has
     * since been disabled or hidden. If the control has left the component tree it can no longer
     * be found, and the caller decides what that means for a hold it was tracking.
     */
    public Map<String, Object> release(String id) {
        return release(id, resolve(id));
    }

    public Map<String, Object> release(String id, JComponent original) {
        List<JComponent> found = index().get(id);
        if (found == null || found.size() != 1 || found.getFirst() != original) {
            throw new DriveException(DriveError.STALE_TARGET, "Held component was removed or replaced");
        }
        JComponent c = original;
        int listeners = requireHold(id, c);
        dispatchHold(c, new MouseEvent(c, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(),
                0, c.getWidth() / 2, c.getHeight() / 2, 1, false, MouseEvent.BUTTON1));
        Map<String, Object> dispatched = new LinkedHashMap<>();
        dispatched.put("listeners", listeners);
        return dispatched;
    }

    // The application can distinguish this exact event from unrelated physical input.
    private void dispatchHold(JComponent c, MouseEvent event) {
        String key = "studio.drive.mouseEvent";
        Object previous = c.getClientProperty(key);
        try {
            c.putClientProperty(key, event);
            c.dispatchEvent(event);
        } finally {
            c.putClientProperty(key, previous);
        }
    }

    // ------------------------------------------------------------------ resolution

    private JComponent resolve(String id) {
        List<JComponent> found = index().get(id);
        if (found == null || found.isEmpty()) {
            throw unknown(id);
        }
        if (found.size() > 1) {
            throw new DriveException(DriveError.AMBIGUOUS_TARGET,
                    found.size() + " controls carry the ID '" + id + "'",
                    Map.of("target", id, "matches", found.size(),
                            "hint", "Two components carry this ID. Fix the tag."));
        }
        return found.get(0);
    }

    private JComponent resolveActionable(String id) {
        JComponent c = resolve(id);
        if (!c.isEnabled()) {
            throw new DriveException(DriveError.DISABLED, "Control is disabled", Map.of("target", id));
        }
        String hidden = hiddenReason(c);
        if (hidden != null) {
            throw new DriveException(DriveError.NOT_VISIBLE, hidden, Map.of("target", id));
        }
        String modal = modalProbe.blockingModalTitle(c);
        if (modal != null) {
            throw new DriveException(DriveError.BLOCKED_BY_MODAL,
                    "A modal dialog is in front of the control: " + modal,
                    Map.of("target", id, "dialog", modal));
        }
        return c;
    }

    private int requireHold(String id, JComponent c) {
        if (!DriveIds.ROLE_HOLD.equals(DriveIds.roleOf(c))) {
            throw unsupported(id, "press/release", c);
        }
        int listeners = 0;
        for (MouseListener l : c.getMouseListeners()) {
            if (!(l instanceof ToolTipManager)) {
                listeners++;
            }
        }
        if (listeners == 0) {
            throw new DriveException(DriveError.NO_LISTENER,
                    "Hold surface has no mouse listener, so a press could not reach the application",
                    Map.of("target", id));
        }
        return listeners;
    }

    /** Returns why a user could not see the control, or null if they could. */
    private String hiddenReason(JComponent c) {
        boolean reachedRoot = false;
        Component cur = c;
        while (cur != null) {
            if (!cur.isVisible()) {
                return cur == c ? "Control is hidden" : "An enclosing container is hidden";
            }
            Container parent = cur.getParent();
            if (parent instanceof JTabbedPane tabs && tabs.indexOfComponent(cur) >= 0
                    && tabs.getSelectedComponent() != cur) {
                return "Control is on a tab that is not selected";
            }
            if (roots.contains(cur)) {
                reachedRoot = true;
                break;
            }
            cur = parent;
        }
        if (!reachedRoot) {
            return "Control is not attached to the application's component tree";
        }
        Window window = SwingUtilities.getWindowAncestor(c);
        if (window != null && (!c.isShowing() || c.getWidth() <= 0 || c.getHeight() <= 0
                || window instanceof Frame frame && (frame.getExtendedState() & Frame.ICONIFIED) != 0)) {
            return "Control is not showing on screen";
        }
        return null;
    }

    /** Maps every ID under the roots to the components carrying it, ordered by ID. */
    private Map<String, List<JComponent>> index() {
        Map<String, List<JComponent>> byId = new TreeMap<>();
        for (Component root : roots) {
            walk(root, byId);
        }
        return byId;
    }

    private static void walk(Component c, Map<String, List<JComponent>> byId) {
        String id = DriveIds.idOf(c);
        if (id != null && c instanceof JComponent jc) {
            byId.computeIfAbsent(id, k -> new ArrayList<>()).add(jc);
        }
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                walk(child, byId);
            }
        }
    }

    // ------------------------------------------------------------------ description

    private UiNode describe(JComponent c, int matches) {
        String explicitRole = DriveIds.roleOf(c);
        String role;
        String text = null;
        Object value = null;
        List<String> choices = null;
        Double min = null;
        Double max = null;
        Double step = null;
        String unit = DriveIds.unitOf(c);

        if (c instanceof JTabbedPane tabs) {
            role = "tabs";
            choices = new ArrayList<>();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                String key = DriveIds.optionOf(tabs.getComponentAt(i));
                if (key != null) {
                    choices.add(key);
                }
            }
            Component selected = tabs.getSelectedComponent();
            value = selected == null ? null : DriveIds.optionOf(selected);
        } else if (c instanceof JComboBox<?> combo) {
            role = "combo";
            choices = new ArrayList<>();
            for (int i = 0; i < combo.getItemCount(); i++) {
                choices.add(optionKey(combo.getItemAt(i)));
            }
            Object selected = combo.getSelectedItem();
            value = selected == null ? null : optionKey(selected);
        } else if (c instanceof JSlider slider) {
            role = "slider";
            double scale = DriveIds.scaleOf(slider);
            value = scaled(slider.getValue(), scale);
            min = scaled(slider.getMinimum(), scale);
            max = scaled(slider.getMaximum(), scale);
            step = scale;
        } else if (c instanceof JToggleButton toggle) {
            role = "toggle";
            text = toggle.getText();
            value = toggle.isSelected();
        } else if (c instanceof AbstractButton button) {
            role = "button";
            text = button.getText();
        } else if (c instanceof JLabel label) {
            role = "label";
            text = label.getText();
        } else {
            role = "panel";
        }
        if (explicitRole != null) {
            role = explicitRole;
        }
        return new UiNode(DriveIds.idOf(c), role, text, value, choices, min, max, step, unit,
                c.isEnabled(), hiddenReason(c) == null, matches);
    }

    /** Converts an integer control position to real units without binary rounding noise. */
    private static double scaled(int raw, double scale) {
        return java.math.BigDecimal.valueOf(raw).multiply(java.math.BigDecimal.valueOf(scale)).doubleValue();
    }

    /** Stable key of a combo item: the constant name for enums, otherwise its string form. */
    static String optionKey(Object item) {
        if (item instanceof Enum<?> e) {
            return e.name();
        }
        return String.valueOf(item);
    }

    private static DriveException unknown(String id) {
        return new DriveException(DriveError.UNKNOWN_TARGET, "No control carries the ID '" + id + "'",
                Map.of("target", String.valueOf(id)));
    }

    private static DriveException unknownOption(String id, String option, List<String> available) {
        return new DriveException(DriveError.UNKNOWN_OPTION, "'" + option + "' is not an option of " + id,
                Map.of("target", id, "option", String.valueOf(option), "choices", available));
    }

    private static DriveException unsupported(String id, String action, JComponent c) {
        return new DriveException(DriveError.UNSUPPORTED_ACTION,
                "'" + action + "' is not supported on this kind of control",
                Map.of("target", id, "component", c.getClass().getSimpleName()));
    }
}
