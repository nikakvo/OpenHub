package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * The unread GitHub notifications as GitHub last sent them, for the home screen widget and the
 * Quick Settings tile (both are drawn without the app running). Emptied when the account
 * changes. {@link InboxSurfaces} draws and refreshes it.
 */
public final class InboxStore {

    /** Excluded from backups (backup_rules.xml, data_extraction_rules.xml). */
    static final String PREFS = "inbox_snapshot";
    private static final String KEY_DATA = "data";
    private static final String KEY_TRIED = "tried";
    /** The last try got no answer at all (no network), unlike an error of GitHub. */
    private static final String KEY_UNREACHED = "unreached";

    /** Threads kept for the widget; GitHub is asked for {@link #PAGE}. */
    static final int MAX_ITEMS = 12;
    public static final int PAGE = 50;

    public enum State {
        /** Nothing asked yet. */
        EMPTY,
        /** {@link Snapshot#items} are GitHub's answer. */
        OK,
        SIGNED_OUT,
        /** The token may not read notifications. */
        NO_ACCESS
    }

    public static final class Item {
        public final String id;
        /** GitHub's name of the subject: Issue, PullRequest, Release... */
        public final String type;
        public final String title;
        public final String repo;
        public final String reason;
        public final String url;
        public final String updated;

        Item(String id, String type, String title, String repo, String reason, String url, String updated) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.repo = repo;
            this.reason = reason;
            this.url = url;
            this.updated = updated;
        }
    }

    public static final class Snapshot {
        public State state = State.EMPTY;
        /** Unread threads GitHub sent; {@link #PAGE} means there may be more. */
        public int unread;
        /** When GitHub answered (ms). */
        public long time;
        /** The last try after {@link #time} did not reach GitHub. */
        public boolean failed;
        public final List<Item> items = new ArrayList<>();

        /** "3", or "50+" when there may be more. */
        @NonNull
        public String count() {
            return unread >= PAGE ? PAGE + "+" : String.valueOf(unread);
        }
    }

    private InboxStore() {
    }

    public static void listen(@NonNull Context context,
                              @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener);
    }

    public static void stopListening(@NonNull Context context,
                                     @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener);
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    public static Snapshot load(@NonNull Context context) {
        return read(prefs(context).getString(KEY_DATA, null));
    }

    /** GitHub's answer to GET /notifications (unread threads, newest first). */
    public static void saveThreads(@NonNull Context context, @NonNull JsonArray threads) {
        prefs(context).edit().putString(KEY_DATA, write(threads, System.currentTimeMillis()))
                .remove(KEY_UNREACHED).apply();
    }

    /** SIGNED_OUT, NO_ACCESS or EMPTY: nothing of an earlier answer stays. */
    public static void saveState(@NonNull Context context, @NonNull State state) {
        JsonObject json = new JsonObject();
        json.addProperty("state", state.name());
        json.addProperty("time", System.currentTimeMillis());
        prefs(context).edit().putString(KEY_DATA, json.toString()).remove(KEY_UNREACHED).apply();
    }

    /**
     * No list from GitHub: the earlier answer stays and is shown with its time.
     *
     * @param unreached no answer at all, so it is worth asking again when the network is back
     */
    public static void saveFailed(@NonNull Context context, boolean unreached) {
        JsonObject json = parse(prefs(context).getString(KEY_DATA, null));
        json.addProperty("failed", true);
        prefs(context).edit().putString(KEY_DATA, json.toString()).putBoolean(KEY_UNREACHED, unreached).apply();
    }

    static boolean unreached(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_UNREACHED, false);
    }

    static long lastTry(@NonNull Context context) {
        return prefs(context).getLong(KEY_TRIED, 0);
    }

    static void setLastTry(@NonNull Context context, long time) {
        prefs(context).edit().putLong(KEY_TRIED, time).apply();
    }

    // ---- pure (tested)

    @NonNull
    static String write(@NonNull JsonArray threads, long now) {
        JsonArray items = new JsonArray();
        for (JsonElement element : threads) {
            if (items.size() >= MAX_ITEMS) break;
            JsonObject thread = element.getAsJsonObject();
            String repo = Json.str(thread, "repository.full_name");
            JsonObject item = new JsonObject();
            item.addProperty("id", Json.str(thread, "id"));
            item.addProperty("type", Json.str(thread, "subject.type"));
            item.addProperty("title", Json.str(thread, "subject.title"));
            item.addProperty("repo", repo);
            item.addProperty("reason", Json.str(thread, "reason"));
            item.addProperty("url", NotificationLinks.htmlUrl(Json.str(thread, "subject.type"),
                    Json.str(thread, "subject.url"), repo));
            item.addProperty("updated", Json.str(thread, "updated_at"));
            items.add(item);
        }
        JsonObject json = new JsonObject();
        json.addProperty("state", State.OK.name());
        json.addProperty("unread", threads.size());
        json.addProperty("time", now);
        json.add("items", items);
        return json.toString();
    }

    @NonNull
    static Snapshot read(@Nullable String text) {
        JsonObject json = parse(text);
        Snapshot snapshot = new Snapshot();
        try {
            snapshot.state = State.valueOf(Json.str(json, "state"));
        } catch (IllegalArgumentException e) {
            snapshot.state = State.EMPTY;
        }
        snapshot.unread = Json.integer(json, "unread");
        snapshot.time = Json.lng(json, "time");
        snapshot.failed = Json.bool(json, "failed");
        JsonElement items = json.get("items");
        if (items != null && items.isJsonArray()) {
            for (JsonElement element : items.getAsJsonArray()) {
                JsonObject item = element.getAsJsonObject();
                snapshot.items.add(new Item(Json.str(item, "id"), Json.str(item, "type"), Json.str(item, "title"),
                        Json.str(item, "repo"), Json.str(item, "reason"), Json.str(item, "url"),
                        Json.str(item, "updated")));
            }
        }
        return snapshot;
    }

    @NonNull
    private static JsonObject parse(@Nullable String text) {
        try {
            if (text != null) return JsonParser.parseString(text).getAsJsonObject();
        } catch (Exception ignored) {
            // unreadable: as if nothing was saved
        }
        return new JsonObject();
    }
}
