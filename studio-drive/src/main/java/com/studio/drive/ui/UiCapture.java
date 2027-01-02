package com.studio.drive.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.Redactor;

/**
 * Paints the application's own components into an image.
 *
 * <p>This never reads the screen, so nothing outside the application can appear in a capture.
 * Must be called on the event dispatch thread. Used only for opt-in offline guide generation on
 * synthetic simulator roots; run evidence and MCP remain {@code screenshotPolicy: omitted}.
 */
public final class UiCapture {

    public static final int DEFAULT_WIDTH = 1400;
    public static final int DEFAULT_HEIGHT = 840;

    private UiCapture() {
    }

    /** Paints {@code root}, laying it out at a default size first if it has never been shown. */
    public static BufferedImage paint(Component root) {
        ensureLaidOut(root);
        BufferedImage image = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            root.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    /**
     * Paints {@code root} offscreen and returns an independent cropped image covering the union
     * bounding box of {@code targets} plus {@code paddingPx}.
     *
     * <p>Before painting, walks every visible component intersecting the crop region and refuses
     * to capture if any visible text contains a home path or credential pattern detected by
     * {@code redactor}.
     */
    public static BufferedImage paintScope(Component root, List<? extends Component> targets, int paddingPx,
                                           Redactor redactor) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(targets, "targets");
        Objects.requireNonNull(redactor, "redactor");
        if (targets.isEmpty()) {
            throw new DriveException(DriveError.UNKNOWN_TARGET, "No target components found for scoped capture");
        }
        if (paddingPx < 0 || paddingPx > 256) {
            throw new DriveException(DriveError.INVALID_VALUE, "paddingPx must be between 0 and 256");
        }
        ensureLaidOut(root);

        Rectangle union = null;
        for (Component target : targets) {
            if (target == null || !target.isVisible() || target.getWidth() <= 0 || target.getHeight() <= 0) {
                continue;
            }
            if (target != root && !SwingUtilities.isDescendingFrom(target, root)) {
                continue;
            }
            Rectangle bounds = target == root
                    ? new Rectangle(0, 0, root.getWidth(), root.getHeight())
                    : SwingUtilities.convertRectangle(target.getParent(), target.getBounds(), root);
            if (bounds.width <= 0 || bounds.height <= 0) {
                continue;
            }
            union = union == null ? bounds : union.union(bounds);
        }
        if (union == null) {
            throw new DriveException(DriveError.NOT_VISIBLE,
                    "None of the target components have visible non-zero bounds in root");
        }

        int x = Math.max(0, union.x - paddingPx);
        int y = Math.max(0, union.y - paddingPx);
        int right = Math.min(root.getWidth(), union.x + union.width + paddingPx);
        int bottom = Math.min(root.getHeight(), union.y + union.height + paddingPx);
        int w = right - x;
        int h = bottom - y;
        if (w <= 0 || h <= 0) {
            throw new DriveException(DriveError.NOT_VISIBLE, "Cropped capture region is empty");
        }
        Rectangle crop = new Rectangle(x, y, w, h);
        verifyNoSensitiveText(root, root, crop, redactor);

        BufferedImage full = paint(root);
        BufferedImage sub = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sub.createGraphics();
        try {
            g.drawImage(full, 0, 0, w, h, x, y, x + w, y + h, null);
        } finally {
            g.dispose();
        }
        return sub;
    }

    private static void ensureLaidOut(Component root) {
        if (root.getWidth() <= 0 || root.getHeight() <= 0) {
            root.setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        }
        layoutRecursively(root);
    }

    private static void layoutRecursively(Component c) {
        c.validate();
        c.doLayout();
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                layoutRecursively(child);
            }
        }
    }

    private static void verifyNoSensitiveText(Component root, Component current, Rectangle crop, Redactor redactor) {
        if (!current.isVisible()) {
            return;
        }
        Rectangle bounds = current == root
                ? new Rectangle(0, 0, root.getWidth(), root.getHeight())
                : (current.getParent() == null
                        ? new Rectangle()
                        : SwingUtilities.convertRectangle(current.getParent(), current.getBounds(), root));
        if (bounds.width > 0 && bounds.height > 0 && !bounds.intersects(crop)) {
            return;
        }
        checkComponentText(current, redactor);
        if (current instanceof JTabbedPane tabs) {
            for (int i = 0; i < tabs.getTabCount(); i++) {
                checkText(tabs.getTitleAt(i), redactor);
            }
            Component selected = tabs.getSelectedComponent();
            if (selected != null) {
                verifyNoSensitiveText(root, selected, crop, redactor);
            }
            return;
        }
        if (current instanceof Container container) {
            for (Component child : container.getComponents()) {
                verifyNoSensitiveText(root, child, crop, redactor);
            }
        }
    }

    private static void checkComponentText(Component c, Redactor redactor) {
        if (c instanceof JLabel label) {
            checkText(label.getText(), redactor);
        } else if (c instanceof AbstractButton button) {
            checkText(button.getText(), redactor);
        } else if (c instanceof JTextComponent text) {
            checkText(text.getText(), redactor);
        }
    }

    private static void checkText(String text, Redactor redactor) {
        if (redactor.containsSensitive(text)) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Refusing component capture because painted text contains a personal path or credential",
                    Map.of("reason", "sensitive_text_in_capture_region"));
        }
    }
}
