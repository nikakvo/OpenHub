package com.thirtydegreesray.openhub.http.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class CacheRulesTest {

    @Test
    public void keptPagesDoNotDependOnTheToken() {
        assertEquals("Accept, Cookie, X-GitHub-OTP, Accept-Encoding, Accept, X-Requested-With",
                CacheRules.varyWithoutToken(Collections.singletonList(
                        "Accept, Authorization, Cookie, X-GitHub-OTP,Accept-Encoding, Accept, X-Requested-With")));
        assertEquals("Accept", CacheRules.varyWithoutToken(Arrays.asList("authorization", "Accept")));
        assertNull(CacheRules.varyWithoutToken(Collections.singletonList("Authorization")));
        assertNull(CacheRules.varyWithoutToken(Collections.emptyList()));
    }

    @Test
    public void accountsNeverShareKeptPages() {
        assertTrue(CacheRules.outlivesToken("octocat", "Octocat"));
        assertFalse(CacheRules.outlivesToken("octocat", "hubot"));
        assertFalse(CacheRules.outlivesToken("octocat", null)); // a token that is not saved yet
        assertFalse(CacheRules.outlivesToken(null, "octocat"));
        assertFalse(CacheRules.outlivesToken(null, null));
    }

    @Test
    public void errorsAreNeverKept() {
        assertTrue(CacheRules.maybeKept(200));
        assertTrue(CacheRules.maybeKept(304));
        assertFalse(CacheRules.maybeKept(301));
        assertFalse(CacheRules.maybeKept(401));
        assertFalse(CacheRules.maybeKept(404));
        assertFalse(CacheRules.maybeKept(500));
    }
}
