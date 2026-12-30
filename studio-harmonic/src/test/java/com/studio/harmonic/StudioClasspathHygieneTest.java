package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Classpath hygiene guard (matching {@code javabot-cp}): guarantees JCEF
 * Chromium and Tesseract OCR natives never leak into Practice Studio v2.
 */
class StudioClasspathHygieneTest {

    @Test
    void jcefAndTesseractAreExcludedFromClasspath() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("org.cef.CefApp"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("org.bytedeco.tesseract.TessBaseAPI"));
    }
}
