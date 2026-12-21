package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A user's contribution calendar, exactly as GitHub counts it (GraphQL contributionsCollection). */
public final class Contributions {

    public static final String QUERY = "query($login:String!,$from:DateTime,$to:DateTime){user(login:$login){"
            + "contributionsCollection(from:$from,to:$to){contributionYears contributionCalendar{"
            + "totalContributions weeks{contributionDays{date contributionCount contributionLevel weekday}}}}}}";

    public static final class Day {
        public final LocalDate date;
        public final int count;
        /** 0 (none) to 4 (most), GitHub's shade. */
        public final int level;
        /** 0 = Sunday, the top row. */
        public final int weekday;

        Day(LocalDate date, int count, int level, int weekday) {
            this.date = date;
            this.count = count;
            this.level = level;
            this.weekday = weekday;
        }
    }

    public final int total;
    /** Years with contributions, newest first. */
    public final List<Integer> years = new ArrayList<>();
    public final List<List<Day>> weeks = new ArrayList<>();

    private Contributions(int total) {
        this.total = total;
    }

    /** Variables of {@link #QUERY}; without a year GitHub answers with the last 12 months. */
    @NonNull
    public static Map<String, Object> variables(@NonNull String login, @Nullable Integer year) {
        Map<String, Object> variables = GraphQl.vars("login", login);
        if (year != null) {
            variables.put("from", year + "-01-01T00:00:00Z");
            variables.put("to", year + "-12-31T23:59:59Z");
        }
        return variables;
    }

    /** @return null when GitHub has no calendar for this name (not a user) */
    @Nullable
    public static Contributions parse(@NonNull JsonObject data) {
        JsonObject collection = Json.obj(data, "user.contributionsCollection");
        JsonObject calendar = Json.obj(collection, "contributionCalendar");
        if (collection == null || calendar == null) return null;
        Contributions result = new Contributions(Json.integer(calendar, "totalContributions"));
        for (JsonElement year : array(collection, "contributionYears")) result.years.add(year.getAsInt());
        for (JsonElement week : array(calendar, "weeks")) {
            List<Day> days = new ArrayList<>();
            for (JsonElement element : array(week.getAsJsonObject(), "contributionDays")) {
                JsonObject day = element.getAsJsonObject();
                days.add(new Day(LocalDate.parse(Json.str(day, "date")), Json.integer(day, "contributionCount"),
                        level(Json.str(day, "contributionLevel")), Json.integer(day, "weekday")));
            }
            if (!days.isEmpty()) result.weeks.add(days);
        }
        return result;
    }

    @NonNull
    private static JsonArray array(@NonNull JsonObject object, @NonNull String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
    }

    static int level(@NonNull String level) {
        switch (level) {
            case "FIRST_QUARTILE": return 1;
            case "SECOND_QUARTILE": return 2;
            case "THIRD_QUARTILE": return 3;
            case "FOURTH_QUARTILE": return 4;
            default: return 0;
        }
    }

    /**
     * Month names over the week columns: at the week that holds the first day of a month. The
     * first column gets its month too when the next name leaves room for it.
     */
    @NonNull
    public Map<Integer, String> months() {
        Map<Integer, String> months = new LinkedHashMap<>();
        for (int i = 0; i < weeks.size(); i++) {
            for (Day day : weeks.get(i)) {
                if (day.date.getDayOfMonth() == 1) months.put(i, name(day.date));
            }
        }
        if (!weeks.isEmpty() && !months.containsKey(0) && !months.containsKey(1) && !months.containsKey(2)) {
            months.put(0, name(weeks.get(0).get(0).date));
        }
        return months;
    }

    @NonNull
    private static String name(@NonNull LocalDate date) {
        return date.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }
}
