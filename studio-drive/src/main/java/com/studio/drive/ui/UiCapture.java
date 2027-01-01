package com.studio.drive.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Paints the application's own components into an image.
 *
 * <p>This never reads the screen, so nothing outside the application can appear in a capture.
 * Must be called on the event dispatch thread.
 */
public final class UiCapture {

    public static final int DEFAULT_WIDTH = 1400;
    public static final int DEFAULT_HEIGHT = 840;

    private UiCapture() {
    }

    /** Paints {@code root}, laying it out at a default size first if it has never been shown. */
    public static BufferedImage paint(Component root) {
        if (root.getWidth() <= 0 || root.getHeight() <= 0) {
            root.setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
            layoutRecursively(root);
        }
        BufferedImage image = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            root.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void layoutRecursively(Component c) {
        c.doLayout();
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                layoutRecursively(child);
            }
        }
    }
}
