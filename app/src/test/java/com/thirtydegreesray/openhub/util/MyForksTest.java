package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class MyForksTest {

    private static List<String> parse(String json) {
        return MyForks.parse(JsonParser.parseString(json).getAsJsonObject(), "Me");
    }

    private static String fork(String owner, String permission, boolean archived) {
        return "{\"nameWithOwner\":\"" + owner + "/app\",\"isArchived\":" + archived + ",\"viewerPermission\":\""
                + permission + "\",\"owner\":{\"login\":\"" + owner + "\"}}";
    }

    @Test
    public void onlyForksTheUserCanPushToHisOwnFirst() {
        assertEquals(Arrays.asList("me/app", "team/app"), parse("{\"repository\":{\"forks\":{\"nodes\":["
                + fork("team", "WRITE", false) + "," + fork("other", "READ", false) + ","
                + fork("old", "ADMIN", true) + ",null," + fork("me", "ADMIN", false) + "]}}}"));
    }

    @Test
    public void noForks() {
        assertTrue(parse("{\"repository\":{\"forks\":{\"nodes\":[]}}}").isEmpty());
        assertTrue(parse("{\"repository\":null}").isEmpty());
    }
}
