package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.List;

public class CollaboratorsTest {

    @Test
    public void bothAnswersGiveTheSamePeople() {
        List<Collaborators.Person> rest = Collaborators.parse(JsonParser.parseString(
                "[{\"login\":\"ann\",\"avatar_url\":\"https://a\",\"role_name\":\"write\"}]").getAsJsonArray());
        List<Collaborators.Person> graph = Collaborators.parseGraph(JsonParser.parseString(
                "{\"edges\":[{\"permission\":\"WRITE\",\"node\":{\"login\":\"ann\",\"avatarUrl\":\"https://a\"}}]}")
                .getAsJsonObject());
        for (List<Collaborators.Person> people : java.util.Arrays.asList(rest, graph)) {
            assertEquals(1, people.size());
            assertEquals("ann", people.get(0).login);
            assertEquals("https://a", people.get(0).avatarUrl);
            assertEquals("write", people.get(0).role);
        }
        assertTrue(Collaborators.parse(null).isEmpty());
        assertTrue(Collaborators.parseGraph(null).isEmpty());
    }

    @Test
    public void roles() {
        assertEquals("write", Collaborators.role("push"));
        assertEquals("read", Collaborators.role("pull"));
        assertEquals("Release manager", Collaborators.role("Release manager"));
        assertEquals("push", Collaborators.permission(Collaborators.index("write")));
        assertEquals(-1, Collaborators.index("Release manager"));
    }

    @Test
    public void logins() {
        assertEquals("nikakvo", Collaborators.login(" nikakvo "));
        assertEquals("nikakvo", Collaborators.login("@nikakvo"));
        assertEquals("nikakvo", Collaborators.login("https://github.com/nikakvo/"));
        assertNull(Collaborators.login(""));
        assertNull(Collaborators.login("ann smith"));
        assertNull(Collaborators.login("https://github.com/nikakvo/OpenHub"));
        assertNull(Collaborators.login("ann@example.com"));
    }
}
