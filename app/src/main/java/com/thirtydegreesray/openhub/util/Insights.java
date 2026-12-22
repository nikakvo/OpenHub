package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URLDecoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The numbers of the Insights screen (no Android here, see the tests). Days are GitHub's, in UTC. */
public final class Insights {

    /** GitHub keeps this many days, today included. */
    public static final int GITHUB_DAYS = 14;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    public static final class Day {
        public final int count;
        public final int uniques;

        public Day(int count, int uniques) {
            this.count = count;
            this.uniques = uniques;
        }
    }

    /** One bar of a chart: a day, a week or a month. */
    public static final class Bar {
        public final String label;
        public final int count;
        /** Different people; -1 where it cannot be said (a person of two days counts once). */
        public final int uniques;
        /** Days of the bar with a number; 0 = nobody asked GitHub in time, a gap. */
        public final int known;
        /** Days of the bar up to today. */
        public final int days;

        public Bar(String label, int count, int uniques, int known, int days) {
            this.label = label;
            this.count = count;
            this.uniques = uniques;
            this.known = known;
            this.days = days;
        }
    }

    /** A file of a release. */
    public static final class Download {
        public final long id;
        public final String release;
        public final String name;
        public final int count;

        public Download(long id, String release, String name, int count) {
            this.id = id;
            this.release = release;
            this.name = name;
            this.count = count;
        }
    }

    private Insights() {
    }

    @NonNull
    public static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    /** @param key "views" or "clones" */
    @NonNull
    public static TreeMap<LocalDate, Day> days(@Nullable JsonObject traffic, @NonNull String key) {
        TreeMap<LocalDate, Day> days = new TreeMap<>();
        for (JsonElement element : array(traffic == null ? null : traffic.get(key))) {
            JsonObject day = element.getAsJsonObject();
            days.put(Instant.parse(Json.str(day, "timestamp")).atOffset(ZoneOffset.UTC).toLocalDate(),
                    new Day(Json.integer(day, "count"), Json.integer(day, "uniques")));
        }
        return days;
    }

    /**
     * The past days GitHub's answer covers but does not list: nobody came on them. Today is
     * not among them, GitHub may not have counted it yet.
     */
    @NonNull
    public static List<LocalDate> quietDays(@NonNull Map<LocalDate, Day> answer, @NonNull LocalDate today) {
        List<LocalDate> quiet = new ArrayList<>();
        for (int i = GITHUB_DAYS - 1; i >= 1; i--) {
            if (!answer.containsKey(today.minusDays(i))) quiet.add(today.minusDays(i));
        }
        return quiet;
    }

    /** A bar per day, the last {@code count} days. */
    @NonNull
    public static List<Bar> daily(@NonNull Map<LocalDate, Day> days, @NonNull LocalDate today, int count) {
        List<Bar> bars = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            Day day = days.get(date);
            bars.add(day == null ? new Bar(DAY.format(date), 0, -1, 0, 1)
                    : new Bar(DAY.format(date), day.count, day.uniques, 1, 1));
        }
        return bars;
    }

    /** A bar per seven days, the last one ends today. */
    @NonNull
    public static List<Bar> weekly(@NonNull Map<LocalDate, Day> days, @NonNull LocalDate today, int weeks) {
        List<Bar> bars = new ArrayList<>();
        for (int i = weeks - 1; i >= 0; i--) {
            LocalDate end = today.minusDays(7L * i);
            bars.add(sum(days, end.minusDays(6), end, DAY.format(end.minusDays(6)) + " - " + DAY.format(end)));
        }
        return bars;
    }

    /** A bar per calendar month, the last one is this month. */
    @NonNull
    public static List<Bar> monthly(@NonNull Map<LocalDate, Day> days, @NonNull LocalDate today, int months) {
        List<Bar> bars = new ArrayList<>();
        for (int i = months - 1; i >= 0; i--) {
            YearMonth month = YearMonth.from(today).minusMonths(i);
            LocalDate end = i == 0 ? today : month.atEndOfMonth();
            bars.add(sum(days, month.atDay(1), end, MONTH.format(month)));
        }
        return bars;
    }

    @NonNull
    private static Bar sum(@NonNull Map<LocalDate, Day> days, @NonNull LocalDate from, @NonNull LocalDate to,
                           @NonNull String label) {
        int count = 0;
        int known = 0;
        int length = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            length++;
            Day day = days.get(date);
            if (day == null) continue;
            count += day.count;
            known++;
        }
        return new Bar(label, count, -1, known, length);
    }

    public static int total(@NonNull List<Bar> bars) {
        int total = 0;
        for (Bar bar : bars) total += bar.count;
        return total;
    }

    /** A day's average over the days that have a number. */
    public static int average(@NonNull List<Bar> bars) {
        int known = 0;
        for (Bar bar : bars) known += bar.known;
        return known == 0 ? 0 : Math.round(total(bars) / (float) known);
    }

    /** Weeks of stats/commit_activity. */
    @NonNull
    public static List<Bar> commits(@Nullable JsonElement activity) {
        List<Bar> bars = new ArrayList<>();
        for (JsonElement element : array(activity)) {
            JsonObject week = element.getAsJsonObject();
            LocalDate start = Instant.ofEpochSecond(Json.lng(week, "week")).atOffset(ZoneOffset.UTC).toLocalDate();
            bars.add(new Bar(DAY.format(start) + " - " + DAY.format(start.plusDays(6)),
                    Json.integer(week, "total"), -1, 7, 7));
        }
        return bars;
    }

    /** The files of one page of releases, drafts left out. */
    @NonNull
    public static List<Download> downloads(@Nullable JsonElement releases) {
        List<Download> downloads = new ArrayList<>();
        for (JsonElement element : array(releases)) {
            JsonObject release = element.getAsJsonObject();
            if (Json.bool(release, "draft")) continue;
            for (JsonElement asset : array(release.get("assets"))) {
                JsonObject file = asset.getAsJsonObject();
                downloads.add(new Download(Json.lng(file, "id"), Json.str(release, "tag_name"),
                        Json.str(file, "name"), Json.integer(file, "download_count")));
            }
        }
        return downloads;
    }

    /** What a popular path is about: "" for the repository's own page, "issues/18", "README.md". */
    @NonNull
    public static String pageName(@NonNull String path) {
        String[] parts = path.split("/", 4); // "", owner, repo, rest
        String rest = parts.length < 4 ? "" : parts[3];
        if (rest.startsWith("blob/") || rest.startsWith("tree/")) {
            String[] inner = rest.split("/", 3); // blob, branch, file
            rest = inner.length < 3 ? rest : inner[2];
        }
        try {
            return URLDecoder.decode(rest.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return rest;
        }
    }

    @NonNull
    private static JsonArray array(@Nullable JsonElement element) {
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
    }
}
