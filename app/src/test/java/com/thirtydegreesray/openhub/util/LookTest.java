package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LookTest {

    @Test
    public void automaticFollowsTheMenuAndTheTheme() {
        assertEquals(Look.MATRIX, Look.resolve(Look.AUTOMATIC, true, true));
        assertEquals(Look.CARDS, Look.resolve(Look.AUTOMATIC, false, true));
        assertEquals(Look.CARDS, Look.resolve(Look.AUTOMATIC, true, false));
        assertEquals(Look.CARDS, Look.resolve("from a newer version", false, false));
    }

    @Test
    public void aChosenLookStaysWithEveryMenu() {
        for (boolean menu : new boolean[]{true, false}) {
            for (boolean night : new boolean[]{true, false}) {
                assertEquals(Look.CARDS, Look.resolve(Look.CARDS, menu, night));
                assertEquals(Look.COMPACT, Look.resolve(Look.COMPACT, menu, night));
                assertEquals(Look.CLASSIC, Look.resolve(Look.CLASSIC, menu, night));
            }
        }
    }

    @Test
    public void matrixNeedsADarkTheme() {
        assertEquals(Look.MATRIX, Look.resolve(Look.MATRIX, false, true));
        assertEquals(Look.CARDS, Look.resolve(Look.MATRIX, true, false));
    }

    @Test
    public void profileHeader() {
        assertTrue(ProfileHeader.hasRain(ProfileHeader.AUTOMATIC, true, true));
        assertFalse(ProfileHeader.hasRain(ProfileHeader.AUTOMATIC, false, true));
        assertFalse(ProfileHeader.hasRain(ProfileHeader.AUTOMATIC, true, false));
        assertTrue(ProfileHeader.hasRain(ProfileHeader.RAIN, false, false));
        assertFalse(ProfileHeader.hasRain(ProfileHeader.PICTURE, true, true));
    }
}
