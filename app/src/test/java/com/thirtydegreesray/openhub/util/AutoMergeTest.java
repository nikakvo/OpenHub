package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;

import org.junit.Test;

public class AutoMergeTest {

    private static AutoMerge read(String pull) {
        return AutoMerge.parse(JsonParser.parseString("{\"repository\":{\"pullRequest\":" + pull + "}}")
                .getAsJsonObject());
    }

    @Test
    public void offAndAllowed() {
        AutoMerge auto = read("{\"viewerCanEnableAutoMerge\":true,\"viewerCanDisableAutoMerge\":false,"
                + "\"autoMergeRequest\":null}");
        assertFalse(auto.active());
        assertTrue(auto.canEnable);
        assertFalse(auto.canDisable);
    }

    @Test
    public void onByItself() {
        AutoMerge auto = read("{\"viewerCanDisableAutoMerge\":true,\"autoMergeRequest\":{\"enabledBy\":"
                + "{\"login\":\"nikakvo\"},\"mergeMethod\":\"SQUASH\",\"pullRequest\":{\"number\":7}}}");
        assertTrue(auto.on);
        assertFalse(auto.onForStack);
        assertEquals("nikakvo", auto.by);
        assertEquals("squash", auto.method);
        assertTrue(auto.canDisable);
    }

    @Test
    public void coveredByAPullRequestAbove() {
        AutoMerge auto = read("{\"viewerCanDisableAutoMerge\":false,\"canDisableStack\":true,"
                + "\"autoMergeRequest\":null,\"stackRequest\":{\"mergeMethod\":\"MERGE\","
                + "\"pullRequest\":{\"number\":9}}}");
        assertTrue(auto.active());
        assertTrue(auto.onForStack);
        assertEquals(9, auto.number);
        assertTrue(auto.canDisable);
    }

    @Test
    public void noAnswerAndStackFields() {
        assertNull(AutoMerge.parse(null));
        assertNull(read("null"));
        assertFalse(AutoMerge.query(false).contains("includeStack"));
        assertTrue(AutoMerge.query(true).contains("includeStack:true"));
    }

    private static String entry(int number, String state, String status, int request) {
        return "{\"pullRequest\":{\"number\":" + number + ",\"state\":\"" + state + "\",\"mergeStateStatus\":\""
                + status + "\",\"autoMergeRequest\":" + (request == 0 ? "null"
                : "{\"pullRequest\":{\"number\":" + request + "}}") + "}}";
    }

    private static PullStacks.Entry open(int number) {
        return new PullStacks.Entry(number, "", "", "", true, false, false);
    }

    @Test
    public void theStackAroundIt() {
        AutoMerge auto = read("{\"number\":3,\"stack\":{\"entries\":{\"nodes\":[" + entry(1, "MERGED", "UNKNOWN", 3) + ","
                + entry(2, "OPEN", "CLEAN", 3) + "," + entry(3, "OPEN", "BLOCKED", 3) + ","
                + entry(4, "OPEN", "UNSTABLE", 0) + "]}}}");
        assertEquals(java.util.Collections.singletonList(2), auto.covers);
        assertTrue(auto.canMergeNow(java.util.Arrays.asList(open(2), open(4))));
        assertFalse(auto.canMergeNow(java.util.Arrays.asList(open(2), open(3))));
        assertFalse(auto.canMergeNow(new java.util.ArrayList<>()));
    }
}
