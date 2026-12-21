package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Map;

public class ContributionsTest {

    /** Weeks like GitHub's: the first and the last may be shorter than seven days. */
    private static Contributions calendar(LocalDate from, LocalDate to) {
        JsonArray weeks = new JsonArray();
        JsonArray days = new JsonArray();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            int weekday = date.getDayOfWeek().getValue() % 7;
            if (weekday == 0 && days.size() > 0) {
                weeks.add(week(days));
                days = new JsonArray();
            }
            JsonObject day = new JsonObject();
            day.addProperty("date", date.toString());
            day.addProperty("contributionCount", date.getDayOfMonth());
            day.addProperty("contributionLevel", "SECOND_QUARTILE");
            day.addProperty("weekday", weekday);
            days.add(day);
        }
        weeks.add(week(days));
        JsonObject data = JsonParser.parseString("{\"user\":{\"contributionsCollection\":{\"contributionYears\":"
                + "[2026,2025],\"contributionCalendar\":{\"totalContributions\":1234}}}}").getAsJsonObject();
        data.getAsJsonObject("user").getAsJsonObject("contributionsCollection")
                .getAsJsonObject("contributionCalendar").add("weeks", weeks);
        return Contributions.parse(data);
    }

    private static JsonObject week(JsonArray days) {
        JsonObject week = new JsonObject();
        week.add("contributionDays", days);
        return week;
    }

    @Test
    public void readsGitHubsCalendar() {
        Contributions result = calendar(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        assertEquals(1234, result.total);
        assertEquals(Integer.valueOf(2026), result.years.get(0));
        assertEquals(53, result.weeks.size());
        Contributions.Day first = result.weeks.get(0).get(0);
        assertEquals(4, first.weekday); // a Thursday
        assertEquals(1, first.count);
        assertEquals(2, first.level);
        Map<Integer, String> months = result.months();
        assertEquals(12, months.size());
        assertEquals("Jan", months.get(0));
        assertEquals("Feb", months.get(5));
    }

    @Test
    public void theFirstMonthNeedsRoom() {
        // Dec 27 starts the first week, Jan 1 is in it
        assertEquals("Jan", calendar(LocalDate.of(2026, 12, 27), LocalDate.of(2027, 3, 1)).months().get(0));
        // Jan 24 - the February name comes one column later
        assertFalse(calendar(LocalDate.of(2027, 1, 24), LocalDate.of(2027, 3, 1)).months().containsKey(0));
        assertEquals("Jan", calendar(LocalDate.of(2027, 1, 3), LocalDate.of(2027, 3, 1)).months().get(0));
    }

    @Test
    public void levels() {
        assertEquals(0, Contributions.level("NONE"));
        assertEquals(1, Contributions.level("FIRST_QUARTILE"));
        assertEquals(4, Contributions.level("FOURTH_QUARTILE"));
        assertEquals(0, Contributions.level("SOMETHING_NEW"));
    }

    @Test
    public void noUserNoCalendar() {
        assertNull(Contributions.parse(JsonParser.parseString("{\"user\":null}").getAsJsonObject()));
    }

    @Test
    public void asksForAYear() {
        assertEquals(1, Contributions.variables("me", null).size());
        assertEquals("2025-01-01T00:00:00Z", Contributions.variables("me", 2025).get("from"));
        assertEquals("2025-12-31T23:59:59Z", Contributions.variables("me", 2025).get("to"));
    }
}
