package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TextFitTest {

    /** Five digits of a font whose letters are rounded to whole pixels, like on a phone. */
    private static double rounded(double size) {
        return 5 * Math.round(size * 0.6);
    }

    @Test
    public void aTextThatFitsKeepsItsSize() {
        assertEquals(33f, TextFit.size(33, 16.5f, 100, TextFitTest::rounded), 0);
        assertEquals(33f, TextFit.size(33, 16.5f, 0, size -> 0), 0);
    }

    @Test
    public void roundedLettersFitToo() {
        for (float full = 20; full < 90; full += 0.7f) {
            for (float share = 0.55f; share < 1; share += 0.03f) {
                float width = (float) rounded(full) * share;
                float size = TextFit.size(full, full / 2, width, TextFitTest::rounded);
                assertTrue(full + " " + share, rounded(size) <= width || size == full / 2);
                assertTrue(size <= full);
            }
        }
    }

    /** The line numbers of a diff: 11sp at density 3 in 30dp. */
    @Test
    public void lineNumberWithFiveDigits() {
        float size = TextFit.size(33, 16.5f, 90, TextFitTest::rounded);
        assertTrue(rounded(size) <= 90);
        assertTrue("not smaller than needed: " + size, size > 28);
    }

    @Test
    public void neverSmallerThanTheSmallest() {
        assertEquals(16.5f, TextFit.size(33, 16.5f, 10, TextFitTest::rounded), 0);
    }
}
