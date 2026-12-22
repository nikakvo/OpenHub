package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class WebhooksTest {

    @Test
    public void events() {
        assertNull(Webhooks.events(null));
        assertNull(Webhooks.events(Collections.emptyList()));
        assertEquals("*", Webhooks.events(Arrays.asList("push", "*")));
        assertEquals("push, pull_request", Webhooks.events(Arrays.asList("push", "pull_request")));
    }

    @Test
    public void lastResponse() {
        assertEquals(Webhooks.Result.NONE, Webhooks.lastResponse(null, "unused"));
        assertEquals(Webhooks.Result.NONE, Webhooks.lastResponse(null, null));
        assertEquals(Webhooks.Result.OK, Webhooks.lastResponse(200, "active"));
        assertEquals(Webhooks.Result.OK, Webhooks.lastResponse(204, "active"));
        assertEquals(Webhooks.Result.FAILED, Webhooks.lastResponse(404, "active"));
        assertEquals(Webhooks.Result.FAILED, Webhooks.lastResponse(null, "timeout"));
        assertEquals(Webhooks.Result.FAILED, Webhooks.lastResponse(502, "failed"));
    }

    @Test
    public void deliveries() {
        assertEquals(Webhooks.Result.OK, Webhooks.delivery(200));
        assertEquals(Webhooks.Result.FAILED, Webhooks.delivery(0));
        assertEquals(Webhooks.Result.FAILED, Webhooks.delivery(500));
        assertEquals("pull_request.opened", Webhooks.deliveryTitle("pull_request", "opened"));
        assertEquals("push", Webhooks.deliveryTitle("push", null));
        assertEquals("ping", Webhooks.deliveryTitle("ping", ""));
        assertEquals("?", Webhooks.deliveryTitle(null, null));
    }

    @Test
    public void durations() {
        assertEquals("0 s", Webhooks.duration(0));
        assertEquals("0.42 s", Webhooks.duration(0.4213));
        assertEquals("9.99 s", Webhooks.duration(9.99));
        assertEquals("12 s", Webhooks.duration(12.4));
    }

    @Test
    public void hostAndCut() {
        assertEquals("example.com", Webhooks.host("https://example.com/hook?x=1"));
        assertEquals("not a url", Webhooks.host("not a url"));
        assertEquals("", Webhooks.host(null));
        assertEquals("abc", Webhooks.cut("abc", 5));
        String cut = Webhooks.cut("abcdefgh", 3);
        assertTrue(cut.startsWith("abc\n"));
        assertTrue(cut.contains("5 more characters"));
        assertEquals("https://github.com/o/r/settings/hooks/7", Webhooks.settingsUrl("o", "r", 7));
        assertEquals("https://github.com/o/r/settings/hooks", Webhooks.settingsUrl("o", "r", 0));
    }

    @Test
    public void olderDeliveries() {
        assertEquals("v1_12077215967", Webhooks.nextCursor("<https://api.github.com/repositories/1/hooks/2/"
                + "deliveries?per_page=50&cursor=v1_12077215967>; rel=\"next\""));
        assertEquals("b=", Webhooks.nextCursor("<https://a?cursor=a>; rel=\"prev\", <https://a?cursor=b%3D&per_page=5>;"
                + " rel=\"next\""));
        assertNull(Webhooks.nextCursor("<https://a?cursor=a>; rel=\"prev\""));
        assertNull(Webhooks.nextCursor(null));
    }

    @Test
    public void onlyChangesAreSent() {
        com.google.gson.JsonObject hook = com.google.gson.JsonParser.parseString("{\"active\":true,"
                + "\"events\":[\"push\",\"issues\"],\"config\":{\"url\":\"https://a.example/x\","
                + "\"content_type\":\"form\",\"insecure_ssl\":\"0\",\"secret\":\"********\"}}").getAsJsonObject();
        assertTrue(Webhooks.hasSecret(hook));
        Webhooks.Form old = Webhooks.form(hook);
        Webhooks.Form form = Webhooks.form(hook);
        Collections.reverse(form.events);
        assertTrue(Webhooks.changes(old, form).isEmpty());
        assertTrue(Webhooks.configChanges(old, form).isEmpty());
        form.url = "https://b.example/";
        form.active = false;
        assertEquals(Collections.singletonMap("active", false), Webhooks.changes(old, form));
        // the secret is not among them, so GitHub keeps it
        assertEquals(Collections.singletonMap("url", "https://b.example/"), Webhooks.configChanges(old, form));
        form.secret = "new";
        assertEquals("new", Webhooks.configChanges(old, form).get("secret"));
    }

    @Test
    public void urlsAndEvents() {
        assertTrue(Webhooks.isUrl("https://example.com/hook"));
        assertTrue(!Webhooks.isUrl("example.com/hook"));
        assertTrue(!Webhooks.isUrl("ftp://example.com"));
        assertTrue(!Webhooks.isUrl(""));
        assertTrue(Webhooks.eventNames(Collections.singletonList("brand_new")).contains("brand_new"));
        assertTrue(Webhooks.eventNames(Collections.emptyList()).contains("push"));
    }
}
