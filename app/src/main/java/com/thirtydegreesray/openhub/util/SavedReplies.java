package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Ready texts for comments: the ones written in OpenHub (kept on the phone) and the saved
 * replies of the GitHub account, which apps can only read (github.com/settings/replies).
 */
public final class SavedReplies {

    /** Where github.com edits its saved replies. */
    public static final String GITHUB_PAGE = "https://github.com/settings/replies";

    private static final String PREFS = "saved_replies";
    private static final String KEY = "replies";
    private static final String QUERY = "query{viewer{savedReplies(first:100,orderBy:{field:UPDATED_AT,"
            + "direction:DESC}){nodes{id title body}}}}";

    public static final class Reply {
        public final String id;
        public final String title;
        public final String body;
        /** From the GitHub account: read only here. */
        public final boolean gitHub;

        Reply(String id, String title, String body, boolean gitHub) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.gitHub = gitHub;
        }
    }

    private SavedReplies() {
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The replies on this phone, by title. */
    @NonNull
    public static List<Reply> load(@NonNull Context context) {
        return read(prefs(context).getString(KEY, null));
    }

    /** @param id the reply to change, null for a new one */
    public static void save(@NonNull Context context, @Nullable String id, @NonNull String title,
                            @NonNull String body) {
        List<Reply> replies = with(load(context), new Reply(id == null ? UUID.randomUUID().toString() : id,
                title, body, false));
        prefs(context).edit().putString(KEY, write(replies)).apply();
    }

    public static void delete(@NonNull Context context, @NonNull String id) {
        List<Reply> replies = load(context);
        replies.removeIf(reply -> reply.id.equals(id));
        prefs(context).edit().putString(KEY, write(replies)).apply();
    }

    /** The saved replies of the signed-in GitHub account (blocking). */
    @NonNull
    public static List<Reply> fromGitHub() throws IOException {
        return parseGitHub(GraphQl.run(QUERY, GraphQl.vars()));
    }

    // ---- pure (tested)

    @NonNull
    static List<Reply> parseGitHub(@NonNull JsonObject data) {
        List<Reply> replies = new ArrayList<>();
        JsonElement nodes = Json.get(data, "viewer.savedReplies.nodes");
        if (nodes == null || !nodes.isJsonArray()) return replies;
        for (JsonElement node : nodes.getAsJsonArray()) {
            if (!node.isJsonObject()) continue;
            JsonObject reply = node.getAsJsonObject();
            replies.add(new Reply(Json.str(reply, "id"), Json.str(reply, "title"), Json.str(reply, "body"), true));
        }
        return replies;
    }

    /** The list with this reply added or, by its id, replaced; sorted by title. */
    @NonNull
    static List<Reply> with(@NonNull List<Reply> replies, @NonNull Reply changed) {
        List<Reply> result = new ArrayList<>(replies);
        result.removeIf(reply -> reply.id.equals(changed.id));
        result.add(changed);
        result.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        return result;
    }

    @NonNull
    static String write(@NonNull List<Reply> replies) {
        JsonArray array = new JsonArray();
        for (Reply reply : replies) {
            JsonObject json = new JsonObject();
            json.addProperty("id", reply.id);
            json.addProperty("title", reply.title);
            json.addProperty("body", reply.body);
            array.add(json);
        }
        return array.toString();
    }

    @NonNull
    static List<Reply> read(@Nullable String text) {
        List<Reply> replies = new ArrayList<>();
        if (text == null) return replies;
        try {
            for (JsonElement element : JsonParser.parseString(text).getAsJsonArray()) {
                JsonObject json = element.getAsJsonObject();
                replies.add(new Reply(Json.str(json, "id"), Json.str(json, "title"), Json.str(json, "body"), false));
            }
        } catch (Exception ignored) {
            // unreadable: what was read so far
        }
        return replies;
    }

    /**
     * Puts a reply in place of the selection. One line goes into the sentence, with a space
     * before it where needed; a longer reply becomes a paragraph of its own.
     */
    @NonNull
    public static Attachments.Insertion insert(@NonNull String text, int selectionStart, int selectionEnd,
                                               @NonNull String body) {
        // also the wide and no-break spaces that trim() leaves
        String reply = body.replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
        if (reply.contains("\n")) return Attachments.insert(text, selectionStart, selectionEnd, reply);
        int start = Math.min(selectionStart, selectionEnd);
        int end = Math.max(selectionStart, selectionEnd);
        if (start < 0) start = end = text.length();
        end = Math.min(end, text.length());
        start = Math.min(start, end);
        String before = text.substring(0, start);
        if (!before.isEmpty() && !Character.isWhitespace(before.charAt(before.length() - 1))) reply = " " + reply;
        return new Attachments.Insertion(before + reply + text.substring(end), start + reply.length());
    }
}
