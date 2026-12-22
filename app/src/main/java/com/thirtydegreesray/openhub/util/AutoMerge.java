package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Auto-merge: GitHub merges a pull request by itself once the requirements of the base branch
 * are met. Only GraphQL has it. For a stacked pull request one request can also cover the ones
 * below it. The calls block: background thread.
 */
public final class AutoMerge {

    /** On this pull request itself. */
    public final boolean on;
    /** Covered by the request of a stack, maybe made on a pull request above. */
    public final boolean onForStack;
    /** The pull request the request was made on, 0 = unknown. */
    public final int number;
    @NonNull public final String by;
    /** merge, squash or rebase */
    @NonNull public final String method;
    /** What GitHub lets the signed-in user do; also false when the repository does not allow auto-merge. */
    public final boolean canEnable;
    public final boolean canDisable;
    /** Of a stack: the open pull requests whose auto-merge is the request made on this one. */
    @NonNull public final List<Integer> covers = new ArrayList<>();
    /** Of a stack: the ones GitHub could merge right now. */
    @NonNull private final Set<Integer> mergeable = new HashSet<>();

    private AutoMerge(@NonNull JsonObject pull) {
        JsonObject own = Json.obj(pull, "autoMergeRequest");
        JsonObject covering = Json.obj(pull, "stackRequest");
        JsonObject request = own != null ? own : covering;
        on = own != null;
        onForStack = own == null && covering != null;
        number = Json.integer(request, "pullRequest.number");
        by = Json.str(request, "enabledBy.login");
        method = Json.str(request, "mergeMethod").toLowerCase(java.util.Locale.ROOT);
        canEnable = Json.bool(pull, "viewerCanEnableAutoMerge") || Json.bool(pull, "canEnableStack");
        canDisable = Json.bool(pull, on ? "viewerCanDisableAutoMerge" : "canDisableStack");
        readStack(pull, Json.integer(pull, "number"));
    }

    private void readStack(@NonNull JsonObject pull, int current) {
        JsonElement nodes = Json.get(pull, "stack.entries.nodes");
        if (nodes == null || !nodes.isJsonArray()) return;
        for (JsonElement node : nodes.getAsJsonArray()) {
            JsonObject other = node.isJsonObject() ? Json.obj(node.getAsJsonObject(), "pullRequest") : null;
            if (other == null || !"OPEN".equals(Json.str(other, "state"))) continue;
            int n = Json.integer(other, "number");
            String state = Json.str(other, "mergeStateStatus");
            if (state.equals("CLEAN") || state.equals("UNSTABLE") || state.equals("HAS_HOOKS")) mergeable.add(n);
            if (n != current && Json.integer(other, "autoMergeRequest.pullRequest.number") == current) covers.add(n);
        }
    }

    /** Whether GitHub could merge all of these right now, so there is nothing to wait for. */
    public boolean canMergeNow(@NonNull List<PullStacks.Entry> together) {
        for (PullStacks.Entry entry : together) if (!mergeable.contains(entry.number)) return false;
        return !together.isEmpty();
    }

    public boolean active() {
        return on || onForStack;
    }

    /** @param data the "data" object of GitHub's answer; null when it has no such pull request */
    @Nullable
    static AutoMerge parse(@Nullable JsonObject data) {
        JsonObject pull = Json.obj(data, "repository.pullRequest");
        return pull == null ? null : new AutoMerge(pull);
    }

    @NonNull
    static String query(boolean stacked) {
        String request = "{enabledBy{login} mergeMethod pullRequest{number}}";
        return "query($owner:String!,$repo:String!,$number:Int!){repository(owner:$owner,name:$repo){"
                + "pullRequest(number:$number){number viewerCanEnableAutoMerge viewerCanDisableAutoMerge "
                + "autoMergeRequest" + request
                + (stacked ? " canEnableStack:viewerCanEnableAutoMerge(includeStack:true)"
                + " canDisableStack:viewerCanDisableAutoMerge(includeStack:true)"
                + " stackRequest:autoMergeRequest(includeStack:true)" + request
                + " stack{entries(first:100){nodes{pullRequest{number state mergeStateStatus"
                + " autoMergeRequest(includeStack:true){pullRequest{number}}}}}}" : "") + "}}}";
    }

    @Nullable
    public static AutoMerge read(@NonNull String owner, @NonNull String repo, int number, boolean stacked)
            throws IOException {
        return parse(GraphQl.run(query(stacked), GraphQl.vars("owner", owner, "repo", repo, "number", number)));
    }

    /**
     * @param method merge, squash or rebase
     * @param title  title of the commit, null = GitHub writes title and message
     * @param head   the commit the user saw; GitHub refuses when there is a newer one
     * @param stack  also for the open pull requests below in the stack
     */
    public static void enable(@NonNull String id, @NonNull String method, @Nullable String title,
                              @Nullable String message, @NonNull String head, boolean stack) throws IOException {
        Map<String, Object> input = new HashMap<>();
        input.put("pullRequestId", id);
        input.put("mergeMethod", method.toUpperCase(java.util.Locale.ROOT));
        input.put("expectedHeadOid", head);
        if (title != null) {
            input.put("commitHeadline", title);
            input.put("commitBody", message == null ? "" : message);
        }
        if (stack) input.put("includeStack", true);
        GraphQl.run("mutation($input:EnablePullRequestAutoMergeInput!){enablePullRequestAutoMerge(input:$input)"
                + "{clientMutationId}}", GraphQl.vars("input", input));
    }

    public static void disable(@NonNull String id, boolean stack) throws IOException {
        Map<String, Object> input = new HashMap<>();
        input.put("pullRequestId", id);
        if (stack) input.put("includeStack", true);
        GraphQl.run("mutation($input:DisablePullRequestAutoMergeInput!){disablePullRequestAutoMerge(input:$input)"
                + "{clientMutationId}}", GraphQl.vars("input", input));
    }
}
