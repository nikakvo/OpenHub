package com.thirtydegreesray.openhub.mvp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import org.junit.Test;

/** What the activity lists read from GitHub's shortened events. */
public class EventPayloadTest {

    private static EventPayload read(String json) {
        return new Gson().fromJson(json, EventPayload.class);
    }

    @Test
    public void branchKeepsItsSlashes() {
        assertEquals("main", read("{\"ref\":\"refs/heads/main\"}").getBranch());
        assertEquals("feature/login", read("{\"ref\":\"refs/heads/feature/login\"}").getBranch());
        assertEquals("feature/login", read("{\"ref\":\"feature/login\"}").getBranch());
        assertNull(read("{\"ref\":null}").getBranch());
    }

    @Test
    public void newAndDeletedBranchesHaveNothingToCompare() {
        String zeros = "0000000000000000000000000000000000000000";
        assertTrue(read("{\"before\":\"a1\",\"head\":\"b2\"}").isComparable());
        assertFalse(read("{\"before\":\"" + zeros + "\",\"head\":\"b2\"}").isComparable());
        assertFalse(read("{\"before\":\"a1\",\"head\":\"" + zeros + "\"}").isComparable());
        assertFalse(read("{}").isComparable());
    }

    @Test
    public void pullRequestAndForkCanBeOpened() {
        assertEquals(42, read("{\"action\":\"opened\",\"number\":42,\"pull_request\":{\"number\":42}}").getPullNumber());
        assertEquals(0, read("{}").getPullNumber());
        assertEquals("me/new-name", read("{\"forkee\":{\"full_name\":\"me/new-name\"}}").getForkName());
        assertNull(read("{}").getForkName());
    }
}
