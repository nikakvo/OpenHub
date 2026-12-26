package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.PullService;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Newest releases of the starred repositories, read with GraphQL (50 repositories per
 * request instead of one REST request per repository).
 *
 * The result is kept in a file, so the screen shows the last list at once and refreshes
 * it in the background. Format:
 * {"updated": millis, "repos": [{"repo": "owner/name", "owner": login, "avatar": url,
 *   "stable": release or absent, "pre": release or absent}]}
 * A release: {"tag", "name", "published", "url", "pre": bool,
 *   "assets": [{"name", "size", "count", "url"}]}.
 * "pre" is only kept when it is newer than "stable".
 */
public final class ReleaseFeed {

    private static final String FILE = "release_feed.json";
    private static final String PREFS = "release_feed";
    private static final String KEY_SEEN = "seen_at";
    private static final String KEY_PRE = "show_prereleases";
    /** Releases published since the last visit, and when GitHub was last asked for them. */
    private static final String KEY_NEW = "new_count";
    private static final String KEY_COUNTED = "counted_at";
    private static final long COUNT_RETRY_MS = 10 * 60 * 1000L;
    private static final long FIRST_VISIT_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int PAGE_SIZE = 50;
    /** At most 1000 starred repositories. */
    private static final int MAX_PAGES = 20;

    private static final String RELEASE_FIELDS = "tagName name publishedAt isPrerelease isDraft url"
            + " releaseAssets(first:30){nodes{name size downloadCount downloadUrl digest}}";
    /** Enough to count: no names, texts or files. */
    private static final String COUNT_FIELDS = "publishedAt isPrerelease isDraft";

    @NonNull
    private static String query(@NonNull String releaseFields) {
        return "query($after:String){viewer{starredRepositories(first:"
                + PAGE_SIZE + ",after:$after,orderBy:{field:STARRED_AT,direction:DESC}){"
                + "pageInfo{hasNextPage endCursor}"
                + "nodes{nameWithOwner owner{login avatarUrl(size:80)}"
                + " latestRelease{" + releaseFields + "}"
                + " releases(first:3,orderBy:{field:CREATED_AT,direction:DESC}){nodes{" + releaseFields + "}}"
                + "}}}}";
    }

    private ReleaseFeed() {
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Releases published after this time are marked as new. 0 before the first visit. */
    public static long lastSeen(@NonNull Context context) {
        return prefs(context).getLong(KEY_SEEN, 0);
    }

    public static void markSeen(@NonNull Context context, long time) {
        prefs(context).edit().putLong(KEY_SEEN, time).apply();
    }

    /** Releases published after this are new: since the last visit, before the first one the last week. */
    public static long newSince(@NonNull Context context) {
        long seen = lastSeen(context);
        return seen > 0 ? seen : System.currentTimeMillis() - FIRST_VISIT_MS;
    }

    // ---- the number in the side menu

    public static int newCount(@NonNull Context context) {
        return prefs(context).getInt(KEY_NEW, 0);
    }

    /** The user has seen the list as GitHub gives it now. */
    public static void clearNewCount(@NonNull Context context) {
        prefs(context).edit().putInt(KEY_NEW, 0).putLong(KEY_COUNTED, System.currentTimeMillis()).apply();
    }

    public static void listen(@NonNull Context context,
                              @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener);
    }

    public static void stopListening(@NonNull Context context,
                                     @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener);
    }

    /** Counts the new releases in the background, unless that was done less than {@code maxAgeMs} ago. */
    public static void countIfOlder(@NonNull Context context, long maxAgeMs) {
        Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        long age = now - prefs(app).getLong(KEY_COUNTED, 0);
        if (age >= 0 && age < maxAgeMs) return;
        prefs(app).edit().putLong(KEY_COUNTED, now).apply();
        String login = login();
        new Thread(() -> {
            try {
                JsonArray repos = read(query(COUNT_FIELDS));
                if (login == null || !login.equals(login())) return; // another account by now
                prefs(app).edit().putInt(KEY_NEW, countNew(repos, newSince(app), showPreReleases(app))).apply();
            } catch (Exception e) {
                // the old number stays; without an answer (no network) tried again very soon
                long pause = e instanceof GitHubApi.ApiException ? COUNT_RETRY_MS : MenuCounts.UNREACHED_PAUSE_MS;
                if (login != null && login.equals(login())) {
                    prefs(app).edit().putLong(KEY_COUNTED, now - maxAgeMs + pause).apply();
                }
            }
        }, "release-count").start();
    }

    static int countNew(@NonNull JsonArray repos, long since, boolean withPreReleases) {
        int count = 0;
        for (JsonElement repo : repos) {
            if (published(shown(repo.getAsJsonObject(), withPreReleases)) > since) count++;
        }
        return count;
    }

    /** Signed out or another account: its list (private repositories too) does not stay on the phone. */
    static synchronized void forget(@NonNull Context context) {
        prefs(context).edit().remove(KEY_NEW).remove(KEY_COUNTED).apply();
        //noinspection ResultOfMethodCallIgnored
        new File(context.getFilesDir(), FILE).delete();
    }

    @Nullable
    private static String login() {
        AuthUser user = AppData.INSTANCE.getAuthUser();
        return user == null ? null : user.getLoginId();
    }

    public static boolean showPreReleases(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_PRE, true);
    }

    public static void setShowPreReleases(@NonNull Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_PRE, show).apply();
    }

    @Nullable
    public static synchronized JsonObject loadCache(@NonNull Context context) {
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n < 0) break;
                read += n;
            }
            JsonElement element = JsonParser.parseString(new String(data, 0, read, StandardCharsets.UTF_8));
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static synchronized void saveCache(@NonNull Context context, @NonNull JsonObject feed) {
        File file = new File(context.getFilesDir(), FILE);
        File tmp = new File(context.getFilesDir(), FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(feed.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file);
    }

    /** Blocking: reads all pages, saves and returns the feed. */
    @NonNull
    public static JsonObject fetch(@NonNull Context context) throws IOException {
        String login = login();
        JsonObject feed = new JsonObject();
        JsonArray repos = read(query(RELEASE_FIELDS));
        feed.addProperty("updated", System.currentTimeMillis());
        feed.add("repos", repos);
        if (login != null && login.equals(login())) saveCache(context, feed);
        return feed;
    }

    /** All pages of the starred repositories that have a release. */
    @NonNull
    private static JsonArray read(@NonNull String query) throws IOException {
        PullService service = GitHubApi.service(PullService.class);
        JsonArray repos = new JsonArray();
        String after = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            Map<String, Object> variables = new HashMap<>();
            variables.put("after", after);
            Map<String, Object> body = new HashMap<>();
            body.put("query", query);
            body.put("variables", variables);
            JsonObject answer = GitHubApi.call(service.graphql(body));
            if (answer == null) break;
            if (answer.has("errors") && answer.get("errors").isJsonArray()
                    && answer.getAsJsonArray("errors").size() > 0
                    && Json.obj(answer, "data.viewer") == null) {
                throw new GitHubApi.ApiException(422,
                        Json.str(answer.getAsJsonArray("errors").get(0).getAsJsonObject(), "message"));
            }
            JsonObject starred = Json.obj(answer, "data.viewer.starredRepositories");
            if (starred == null) break;
            JsonElement nodes = starred.get("nodes");
            if (nodes != null && nodes.isJsonArray()) {
                for (JsonElement node : nodes.getAsJsonArray()) {
                    if (!node.isJsonObject()) continue;
                    JsonObject item = repoItem(node.getAsJsonObject());
                    if (item != null) repos.add(item);
                }
            }
            if (!Json.bool(starred, "pageInfo.hasNextPage")) break;
            after = Json.str(starred, "pageInfo.endCursor");
            if (after.isEmpty()) break;
        }
        return repos;
    }

    @Nullable
    private static JsonObject repoItem(@NonNull JsonObject node) {
        JsonObject stable = null;
        JsonObject latest = Json.obj(node, "latestRelease");
        if (latest != null && !Json.bool(latest, "isDraft") && !Json.bool(latest, "isPrerelease")) {
            stable = release(latest);
        }
        JsonObject pre = null;
        JsonElement recent = Json.get(node, "releases.nodes");
        if (recent != null && recent.isJsonArray()) {
            for (JsonElement element : recent.getAsJsonArray()) {
                if (!element.isJsonObject()) continue;
                JsonObject candidate = element.getAsJsonObject();
                if (Json.bool(candidate, "isDraft") || Json.str(candidate, "publishedAt").isEmpty()) continue;
                if (Json.bool(candidate, "isPrerelease")) {
                    if (pre == null) pre = release(candidate);
                } else if (stable == null) {
                    stable = release(candidate);
                }
            }
        }
        if (pre != null && stable != null && published(pre) <= published(stable)) pre = null;
        if (stable == null && pre == null) return null;

        JsonObject item = new JsonObject();
        item.addProperty("repo", Json.str(node, "nameWithOwner"));
        item.addProperty("owner", Json.str(node, "owner.login"));
        item.addProperty("avatar", Json.str(node, "owner.avatarUrl"));
        if (stable != null) item.add("stable", stable);
        if (pre != null) item.add("pre", pre);
        return item;
    }

    @NonNull
    private static JsonObject release(@NonNull JsonObject node) {
        JsonObject release = new JsonObject();
        release.addProperty("tag", Json.str(node, "tagName"));
        release.addProperty("name", Json.str(node, "name"));
        release.addProperty("published", Json.str(node, "publishedAt"));
        release.addProperty("url", Json.str(node, "url"));
        release.addProperty("pre", Json.bool(node, "isPrerelease"));
        JsonArray assets = new JsonArray();
        JsonElement nodes = Json.get(node, "releaseAssets.nodes");
        if (nodes != null && nodes.isJsonArray()) {
            for (JsonElement element : nodes.getAsJsonArray()) {
                if (!element.isJsonObject()) continue;
                JsonObject asset = element.getAsJsonObject();
                JsonObject out = new JsonObject();
                out.addProperty("name", Json.str(asset, "name"));
                JsonElement size = Json.get(asset, "size");
                out.addProperty("size", size == null ? 0 : size.getAsLong());
                out.addProperty("count", Json.integer(asset, "downloadCount"));
                out.addProperty("url", Json.str(asset, "downloadUrl"));
                out.addProperty("digest", Json.str(asset, "digest"));
                assets.add(out);
            }
        }
        release.add("assets", assets);
        return release;
    }

    /** Publication time in millis, 0 when unknown. */
    public static long published(@Nullable JsonObject release) {
        java.util.Date date = Json.date(release, "published");
        return date == null ? 0 : date.getTime();
    }

    /** The release to show for a repository item: the pre-release only when wanted. */
    @Nullable
    public static JsonObject shown(@NonNull JsonObject item, boolean withPreReleases) {
        JsonObject pre = Json.obj(item, "pre");
        if (withPreReleases && pre != null) return pre;
        return Json.obj(item, "stable");
    }
}
