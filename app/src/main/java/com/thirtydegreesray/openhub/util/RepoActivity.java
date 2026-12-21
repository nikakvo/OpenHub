package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The rules of the "New issues and pull requests" check (no Android here, see the tests).
 * Times are GitHub's own (ISO 8601 in UTC), so a phone with a wrong clock misses nothing.
 */
public final class RepoActivity {

    /** GitHub's search finds a new issue a little late, so every check looks back this far. */
    static final Duration LOOK_BACK = Duration.ofDays(2);
    /** The inbox entry about a new issue comes within this time after the issue. */
    static final Duration SAME_EVENT = Duration.ofMinutes(5);
    static final int MAX_SEEN = 300;

    private RepoActivity() {
    }

    /** Issues or pull requests that other people opened in the repositories of {@code login}. */
    @NonNull
    public static String query(boolean pulls, @NonNull String login, @NonNull String since) {
        return (pulls ? "is:pull-request" : "is:issue") + " user:" + login + " -author:" + login
                + " created:>=" + since;
    }

    /**
     * Where a check starts looking: {@link #LOOK_BACK} before the last successful check, but
     * never before the moment the check was turned on.
     */
    @NonNull
    public static String since(@NonNull String start, @Nullable String lastCheck) {
        if (lastCheck == null) return start;
        try {
            Instant from = Instant.parse(lastCheck).minus(LOOK_BACK);
            Instant first = Instant.parse(start);
            return (from.isAfter(first) ? from : first).truncatedTo(ChronoUnit.SECONDS).toString();
        } catch (Exception e) {
            return start;
        }
    }

    /** "owner/repo" of ".../repos/owner/repo" (also of an issue's or a pull request's address). */
    @NonNull
    public static String fullName(@Nullable String apiUrl) {
        int at = apiUrl == null ? -1 : apiUrl.indexOf("/repos/");
        if (at < 0) return "";
        String[] parts = apiUrl.substring(at + "/repos/".length()).split("/");
        return parts.length < 2 ? "" : parts[0] + "/" + parts[1];
    }

    /** One key for an issue or a pull request, whatever case its repository is written in. */
    @NonNull
    public static String key(@NonNull String fullName, @NonNull String number) {
        return fullName.toLowerCase(Locale.ROOT) + "#" + number;
    }

    /**
     * The key of an inbox entry that may be about a new issue or pull request in a repository
     * of {@code login}: nobody has commented yet. Null for every other entry.
     */
    @Nullable
    public static String newThreadKey(@NonNull String login, @Nullable String type, @Nullable String url,
                                      @Nullable String latestCommentUrl) {
        if (!"Issue".equals(type) && !"PullRequest".equals(type) || url == null) return null;
        if (latestCommentUrl != null && !latestCommentUrl.isEmpty() && !latestCommentUrl.equals(url)) return null;
        String fullName = fullName(url);
        if (!fullName.toLowerCase(Locale.ROOT).startsWith(login.toLowerCase(Locale.ROOT) + "/")) return null;
        return key(fullName, url.substring(url.lastIndexOf('/') + 1));
    }

    /** Whether an inbox entry of {@code updated} tells the same as the issue opened at {@code created}. */
    public static boolean sameEvent(@Nullable String created, @Nullable String updated) {
        try {
            return Duration.between(Instant.parse(created), Instant.parse(updated)).abs()
                    .compareTo(SAME_EVENT) <= 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Remembers an announced key with its time; the oldest leave when there are too many. */
    @NonNull
    public static Map<String, String> remember(@NonNull Map<String, String> seen, @NonNull String key,
                                               @NonNull String time) {
        LinkedHashMap<String, String> result = new LinkedHashMap<>(seen);
        result.remove(key);
        result.put(key, time);
        while (result.size() > MAX_SEEN) result.remove(result.keySet().iterator().next());
        return result;
    }

    /** The beginning of an issue's text on one line, without the comments of its template. */
    @NonNull
    public static String excerpt(@Nullable String body, int max) {
        if (body == null) return "";
        String text = body.replaceAll("(?s)<!--.*?(-->|$)", " ").replaceAll("\\s+", " ").trim();
        if (text.length() <= max) return text;
        int end = Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max;
        return text.substring(0, end).trim() + "…";
    }
}
