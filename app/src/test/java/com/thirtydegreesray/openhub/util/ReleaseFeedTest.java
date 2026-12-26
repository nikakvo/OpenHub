package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import org.junit.Test;

public class ReleaseFeedTest {

    private static final long NOON = 1766750400000L; // 2025-12-26T12:00:00Z

    @Test
    public void theMenuCountsWhatTheListMarksAsNew() {
        JsonArray repos = JsonParser.parseString("["
                + "{\"stable\":{\"published\":\"2025-12-26T13:00:00Z\"}},"
                + "{\"stable\":{\"published\":\"2025-12-26T12:00:00Z\"}},"
                + "{\"stable\":{\"published\":\"2025-12-20T12:00:00Z\"},\"pre\":{\"published\":\"2025-12-26T14:00:00Z\"}},"
                + "{\"pre\":{\"published\":\"2025-12-26T15:00:00Z\"}}]").getAsJsonArray();
        assertEquals(3, ReleaseFeed.countNew(repos, NOON, true));
        // pre-releases hidden in the list are not counted
        assertEquals(1, ReleaseFeed.countNew(repos, NOON, false));
        assertEquals(0, ReleaseFeed.countNew(new JsonArray(), NOON, true));
    }
}
