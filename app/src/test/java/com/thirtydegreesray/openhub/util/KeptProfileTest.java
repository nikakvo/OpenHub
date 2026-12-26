package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.thirtydegreesray.openhub.mvp.model.User;

import org.junit.Test;

public class KeptProfileTest {

    @Test
    public void aProfileComesBackAsItWas() {
        User user = KeptProfile.read("{\"login\":\"octocat\",\"id\":\"583231\",\"name\":\"The Octocat\","
                + "\"avatar_url\":\"https://example.com/a.png\",\"type\":\"User\",\"following\":9,"
                + "\"public_repos\":8,\"created_at\":\"2011-01-25T18:44:36+0000\"}");
        User again = KeptProfile.read(KeptProfile.write(user));
        assertEquals("octocat", again.getLogin());
        assertEquals("583231", again.getId());
        assertEquals("The Octocat", again.getName());
        assertEquals("https://example.com/a.png", again.getAvatarUrl());
        assertEquals(User.UserType.User, again.getType());
        assertEquals(9, again.getFollowing());
        assertEquals(8, again.getPublicRepos());
        assertEquals(1295981076000L, again.getCreatedAt().getTime());
    }

    @Test
    public void nothingUsefulIsNoProfile() {
        assertNull(KeptProfile.read(null));
        assertNull(KeptProfile.read(""));
        assertNull(KeptProfile.read("{}"));
        assertNull(KeptProfile.read("{\"login\":\"\"}"));
        assertNull(KeptProfile.read("{broken"));
    }
}
