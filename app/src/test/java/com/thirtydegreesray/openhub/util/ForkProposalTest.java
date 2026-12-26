package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.R;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ForkProposalTest {

    private static int refusal(String json) {
        return ForkProposal.refusal(JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    public void mostRepositoriesTakePullRequests() {
        assertEquals(0, refusal("{}"));
        assertEquals(0, refusal("{\"archived\":false,\"has_pull_requests\":true,\"pull_request_creation_policy\":\"all\"}"));
        // public repositories can always be forked
        assertEquals(0, refusal("{\"private\":false,\"allow_forking\":false}"));
    }

    @Test
    public void theReasonWhenNot() {
        assertEquals(R.string.new_pull_archived, refusal("{\"archived\":true}"));
        assertEquals(R.string.new_pull_off, refusal("{\"has_pull_requests\":false}"));
        assertEquals(R.string.new_pull_collaborators,
                refusal("{\"pull_request_creation_policy\":\"collaborators_only\"}"));
        assertEquals(R.string.propose_no_forks, refusal("{\"private\":true,\"allow_forking\":false}"));
    }

    @Test
    public void onlyTheUsersOwnFork() {
        assertEquals("Octocat/app", ForkProposal.own(Arrays.asList("team/app", "Octocat/app"), "octocat"));
        assertNull(ForkProposal.own(Arrays.asList("team/app", "octocat2/app"), "octocat"));
        assertNull(ForkProposal.own(Collections.emptyList(), "octocat"));
    }
}
