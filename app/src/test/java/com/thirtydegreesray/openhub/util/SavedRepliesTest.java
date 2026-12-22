package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SavedRepliesTest {

    private static SavedReplies.Reply reply(String id, String title) {
        return new SavedReplies.Reply(id, title, "Text of " + title, false);
    }

    @Test
    public void addsReplacesAndSorts() {
        List<SavedReplies.Reply> list = new ArrayList<>();
        list = SavedReplies.with(list, reply("1", "thanks"));
        list = SavedReplies.with(list, reply("2", "Logs"));
        list = SavedReplies.with(list, reply("1", "A log"));
        assertEquals(2, list.size());
        assertEquals("A log", list.get(0).title);
        assertEquals("Logs", list.get(1).title);
    }

    @Test
    public void staysTheSameWhenSaved() {
        List<SavedReplies.Reply> list = SavedReplies.with(new ArrayList<>(),
                new SavedReplies.Reply("1", "Quote \"it\"", "Line 1\n- line 2 \uD83D\uDE00", false));
        SavedReplies.Reply read = SavedReplies.read(SavedReplies.write(list)).get(0);
        assertEquals("Quote \"it\"", read.title);
        assertEquals("Line 1\n- line 2 \uD83D\uDE00", read.body);
        assertTrue(SavedReplies.read(null).isEmpty());
        assertTrue(SavedReplies.read("broken").isEmpty());
    }

    @Test
    public void readsGitHubsReplies() {
        List<SavedReplies.Reply> list = SavedReplies.parseGitHub(JsonParser.parseString("{\"viewer\":{\"savedReplies\":"
                + "{\"nodes\":[{\"id\":\"x\",\"title\":\"T\",\"body\":\"B\"},null]}}}").getAsJsonObject());
        assertEquals(1, list.size());
        assertTrue(list.get(0).gitHub);
        assertTrue(SavedReplies.parseGitHub(JsonParser.parseString("{\"viewer\":{\"savedReplies\":null}}")
                .getAsJsonObject()).isEmpty());
    }

    @Test
    public void oneLineGoesIntoTheSentence() {
        Attachments.Insertion result = SavedReplies.insert("Hi", 2, 2, "thanks! ");
        assertEquals("Hi thanks!", result.text);
        assertEquals(10, result.cursor);
        assertEquals("thanks!", SavedReplies.insert("", 0, 0, "thanks!").text);
        assertEquals("a X b", SavedReplies.insert("a old b", 5, 2, "X").text);
        // no-break spaces around a text copied from a web page
        assertEquals("X", SavedReplies.insert("", 0, 0, "\u00A0\u00A0X\u2003").text);
        assertEquals("Hi X", SavedReplies.insert("Hi", -1, -1, "X").text);
    }

    @Test
    public void severalLinesAreAParagraph() {
        assertEquals("Hi\n\nA\nB\n\n", SavedReplies.insert("Hi", 2, 2, "A\nB\n").text);
    }
}
