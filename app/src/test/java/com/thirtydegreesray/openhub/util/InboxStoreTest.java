package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import org.junit.Test;

public class InboxStoreTest {

    private static final String THREAD = "{\"id\":\"%d\",\"reason\":\"mention\",\"updated_at\":\"2026-12-21T10:00:00Z\","
            + "\"subject\":{\"title\":\"Crash\",\"type\":\"PullRequest\",\"url\":\"https://api.github.com/repos/o/r/pulls/7\"},"
            + "\"repository\":{\"full_name\":\"o/r\"}}";

    private static JsonArray threads(int count) {
        JsonArray array = new JsonArray();
        for (int i = 0; i < count; i++) array.add(JsonParser.parseString(String.format(THREAD, i)));
        return array;
    }

    @Test
    public void keepsWhatGitHubSent() {
        InboxStore.Snapshot inbox = InboxStore.read(InboxStore.write(threads(2), 5));
        assertEquals(InboxStore.State.OK, inbox.state);
        assertEquals(2, inbox.unread);
        assertEquals("2", inbox.count());
        assertEquals(5, inbox.time);
        InboxStore.Item item = inbox.items.get(1);
        assertEquals("1", item.id);
        assertEquals("PullRequest", item.type);
        assertEquals("Crash", item.title);
        assertEquals("o/r", item.repo);
        assertEquals("mention", item.reason);
        assertEquals("https://github.com/o/r/pull/7", item.url);
    }

    @Test
    public void fullPageMeansThereMayBeMore() {
        InboxStore.Snapshot inbox = InboxStore.read(InboxStore.write(threads(InboxStore.PAGE), 5));
        assertEquals("50+", inbox.count());
        assertEquals(InboxStore.MAX_ITEMS, inbox.items.size());
    }

    @Test
    public void nothingUnread() {
        InboxStore.Snapshot inbox = InboxStore.read(InboxStore.write(new JsonArray(), 5));
        assertEquals(InboxStore.State.OK, inbox.state);
        assertTrue(inbox.items.isEmpty());
    }

    @Test
    public void unreadableIsEmpty() {
        assertEquals(InboxStore.State.EMPTY, InboxStore.read(null).state);
        assertEquals(InboxStore.State.EMPTY, InboxStore.read("not json").state);
        assertEquals(InboxStore.State.EMPTY, InboxStore.read("{\"state\":\"FUTURE\"}").state);
    }
}
