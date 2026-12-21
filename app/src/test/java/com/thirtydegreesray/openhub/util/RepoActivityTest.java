package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

public class RepoActivityTest {

    private static final String API = "https://api.github.com/repos/";

    @Test
    public void queriesOnlyOtherPeoplesIssuesInOwnRepositories() {
        assertEquals("is:issue user:nikakvo -author:nikakvo created:>=2026-12-21T10:00:00Z",
                RepoActivity.query(false, "nikakvo", "2026-12-21T10:00:00Z"));
        assertTrue(RepoActivity.query(true, "a", "b").startsWith("is:pull-request "));
    }

    @Test
    public void looksBackButNeverBeforeTheStart() {
        assertEquals("2026-12-01T00:00:00Z", RepoActivity.since("2026-12-01T00:00:00Z", null));
        assertEquals("2026-12-01T00:00:00Z",
                RepoActivity.since("2026-12-01T00:00:00Z", "2026-12-02T00:00:00Z"));
        assertEquals("2026-12-18T10:00:00Z",
                RepoActivity.since("2026-12-01T00:00:00Z", "2026-12-20T10:00:00Z"));
        assertEquals("start", RepoActivity.since("start", "2026-12-20T10:00:00Z"));
    }

    @Test
    public void readsTheRepository() {
        assertEquals("o/r.x", RepoActivity.fullName(API + "o/r.x"));
        assertEquals("o/r", RepoActivity.fullName(API + "o/r/issues/5"));
        assertEquals("", RepoActivity.fullName(null));
        assertEquals("", RepoActivity.fullName(API + "o"));
    }

    @Test
    public void knowsInboxEntriesOfNewThreads() {
        String url = API + "Nikakvo/OpenHub/issues/18";
        assertEquals("nikakvo/openhub#18", RepoActivity.newThreadKey("nikakvo", "Issue", url, url));
        assertEquals("nikakvo/openhub#18", RepoActivity.newThreadKey("nikakvo", "Issue", url, ""));
        assertEquals("nikakvo/openhub#7", RepoActivity.newThreadKey("nikakvo", "PullRequest",
                API + "nikakvo/OpenHub/pulls/7", null));
        // a comment, another owner, something else than an issue
        assertNull(RepoActivity.newThreadKey("nikakvo", "Issue", url, API + "nikakvo/OpenHub/issues/comments/1"));
        assertNull(RepoActivity.newThreadKey("nik", "Issue", url, url));
        assertNull(RepoActivity.newThreadKey("nikakvo", "Release", API + "nikakvo/OpenHub/releases/1", null));
        assertNull(RepoActivity.newThreadKey("nikakvo", "Issue", null, null));
    }

    @Test
    public void tellsANewIssueFromALaterChange() {
        assertTrue(RepoActivity.sameEvent("2026-12-21T10:00:00Z", "2026-12-21T10:00:04Z"));
        assertFalse(RepoActivity.sameEvent("2026-12-21T10:00:00Z", "2026-12-21T12:00:00Z"));
        assertFalse(RepoActivity.sameEvent("", null));
    }

    @Test
    public void remembersTheNewest() {
        Map<String, String> seen = new LinkedHashMap<>();
        for (int i = 0; i < RepoActivity.MAX_SEEN + 5; i++) seen = RepoActivity.remember(seen, "k" + i, "t");
        assertEquals(RepoActivity.MAX_SEEN, seen.size());
        assertFalse(seen.containsKey("k4"));
        assertTrue(seen.containsKey("k5"));
    }

    @Test
    public void shortensTheText() {
        assertEquals("It crashes on start", RepoActivity.excerpt("<!-- Describe\nit -->\n\nIt crashes\r\non start\n", 50));
        assertEquals("abc…", RepoActivity.excerpt("abc def", 4));
        assertEquals("", RepoActivity.excerpt("<!-- never closed", 50));
        assertEquals("", RepoActivity.excerpt(null, 50));
        assertEquals("a…", RepoActivity.excerpt("a\uD83D\uDE00b", 2));
    }
}
