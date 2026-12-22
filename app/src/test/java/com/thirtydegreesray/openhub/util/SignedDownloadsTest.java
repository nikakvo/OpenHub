package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

public class SignedDownloadsTest {

    @Test
    public void sourceCode() {
        assertEquals("https://api.github.com/repos/o/r/zipball/refs/heads/feature/x",
                SignedDownloads.archive("https://github.com/o/r/archive/refs/heads/feature/x.zip"));
        assertEquals("https://api.github.com/repos/o/r/tarball/refs/tags/v1.0%2B1",
                SignedDownloads.archive("https://github.com/o/r/archive/refs/tags/v1.0%2B1.tar.gz"));
        assertNull(SignedDownloads.archive("https://example.com/o/r/archive/main.zip"));
        assertNull(SignedDownloads.archive("http://github.com/o/r/archive/main.zip"));
        assertNull(SignedDownloads.archive("https://github.com/o/r/releases/download/v1/a.zip"));
    }

    @Test
    public void releaseFile() {
        String url = "https://github.com/o/r/releases/download/v1/my%20app.apk";
        assertEquals("https://api.github.com/repos/o/r/releases/tags/v1", SignedDownloads.release(url));
        assertEquals("https://api.github.com/repos/o/r/releases/assets/7", SignedDownloads.file(url, release(
                "https://api.github.com/repos/o/r/releases/assets/7")));
        // the sign-in goes only to the API
        assertNull(SignedDownloads.file(url, release("https://example.com/7")));
        assertNull(SignedDownloads.file(url.replace("my", "no"), release("https://api.github.com/repos/o/r/x")));
        assertNull(SignedDownloads.release("https://github.com/o/r/archive/main.zip"));
    }

    @Test
    public void fileOfARepository() {
        String api = "https://api.github.com/repos/o/r/contents/docs/my%20pic.png?ref=";
        assertEquals(api + "abc", SignedDownloads.contents("https://github.com/o/r/raw/abc/docs%2Fmy%20pic.png"));
        assertEquals(api + "main", SignedDownloads.contents("https://raw.githubusercontent.com/o/r/main/docs/my%20pic.png"));
        assertEquals(api + "main",
                SignedDownloads.contents("https://raw.githubusercontent.com/o/r/refs/heads/main/docs/my%20pic.png"));
        assertTrue(SignedDownloads.isContents(api + "main"));
        // GitHub's own temporary address, a page and another host stay as they are
        assertNull(SignedDownloads.contents("https://raw.githubusercontent.com/o/r/main/a.png?token=X"));
        assertNull(SignedDownloads.contents("https://github.com/o/r/blob/main/a.png"));
        assertNull(SignedDownloads.contents("https://example.com/o/r/raw/main/a.png"));
        assertFalse(SignedDownloads.isContents("https://example.com/contents/a"));
    }

    private static JsonObject release(String address) {
        return JsonParser.parseString("{\"assets\":[{\"name\":\"other\",\"url\":\"x\"},{\"name\":\"my app.apk\",\"url\":\""
                + address + "\"}]}").getAsJsonObject();
    }
}
