package com.studio.drive;

import java.awt.Component;
import java.util.regex.Pattern;

import javax.swing.JComponent;

/**
 * Stable automation identifiers carried as Swing client properties.
 *
 * <p>An ID names a control for automation. It is never display text and never contains the
 * product name, so relabelling a control or renaming the application does not change it.
 * Modules that cannot depend on this one (for example the mixer) set the same literal keys
 * through {@link JComponent#putClientProperty(Object, Object)}.
 */
public final class DriveIds {

    /** Client property holding the stable ID of a control. */
    public static final String ID = "studio.drive.id";
    /** Client property naming a non-standard role. The only value today is {@link #ROLE_HOLD}. */
    public static final String ROLE = "studio.drive.role";
    /** Client property holding the display unit of a numeric control, for example {@code dB}. */
    public static final String UNIT = "studio.drive.unit";
    /** Client property holding the real-unit size of one step of a numeric control. */
    public static final String SCALE = "studio.drive.scale";
    /** Client property holding the stable option key of a tab page. */
    public static final String OPTION = "studio.drive.option";

    /** Role of a press-and-hold surface driven through its mouse listeners. */
    public static final String ROLE_HOLD = "hold";

    private static final Pattern ID_GRAMMAR = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+){1,5}$");
    private static final Pattern KEY_GRAMMAR = Pattern.compile("^[a-z][a-z0-9_]*$");

    private DriveIds() {
    }

    public static boolean isValidId(String id) {
        return id != null && ID_GRAMMAR.matcher(id).matches();
    }

    public static boolean isValidOptionKey(String key) {
        return key != null && KEY_GRAMMAR.matcher(key).matches();
    }

    /** Tags a control with a stable ID. */
    public static <T extends JComponent> T tag(T component, String id) {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Not a valid Drive ID: " + id);
        }
        component.putClientProperty(ID, id);
        return component;
    }

    /** Tags a press-and-hold surface. */
    public static <T extends JComponent> T tagHold(T component, String id) {
        tag(component, id);
        component.putClientProperty(ROLE, ROLE_HOLD);
        return component;
    }

    /** Tags a numeric control whose integer steps are {@code scale} real units apart. */
    public static <T extends JComponent> T tagNumeric(T component, String id, String unit, double scale) {
        if (!(scale > 0.0)) {
            throw new IllegalArgumentException("Scale must be positive: " + scale);
        }
        tag(component, id);
        component.putClientProperty(UNIT, unit);
        component.putClientProperty(SCALE, scale);
        return component;
    }

    /** Gives a tab page the stable key scenarios select it by. */
    public static <T extends JComponent> T tagOption(T page, String key) {
        if (!isValidOptionKey(key)) {
            throw new IllegalArgumentException("Not a valid Drive option key: " + key);
        }
        page.putClientProperty(OPTION, key);
        return page;
    }

    /** Returns the stable ID of {@code component}, or {@code null} if it has none. */
    public static String idOf(Component component) {
        return stringProperty(component, ID);
    }

    public static String roleOf(Component component) {
        return stringProperty(component, ROLE);
    }

    public static String unitOf(Component component) {
        return stringProperty(component, UNIT);
    }

    public static String optionOf(Component component) {
        return stringProperty(component, OPTION);
    }

    /** Returns the declared scale of a numeric control, or 1.0 if none is declared. */
    public static double scaleOf(Component component) {
        if (component instanceof JComponent jc && jc.getClientProperty(SCALE) instanceof Number n
                && n.doubleValue() > 0.0) {
            return n.doubleValue();
        }
        return 1.0;
    }

    private static String stringProperty(Component component, String key) {
        if (component instanceof JComponent jc && jc.getClientProperty(key) instanceof String s && !s.isBlank()) {
            return s;
        }
        return null;
    }
}
