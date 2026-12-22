package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;

public class InsightsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static TreeMap<LocalDate, Insights.Day> days(int count) {
        TreeMap<LocalDate, Insights.Day> days = new TreeMap<>();
        for (int i = 0; i < count; i++) days.put(TODAY.minusDays(i), new Insights.Day(10, 4));
        return days;
    }

    @Test
    public void readsTraffic() {
        TreeMap<LocalDate, Insights.Day> days = Insights.days(JsonParser.parseString("{\"count\":12,\"uniques\":5,"
                + "\"views\":[{\"timestamp\":\"2026-12-20T00:00:00Z\",\"count\":12,\"uniques\":5}]}")
                .getAsJsonObject(), "views");
        assertEquals(12, days.get(LocalDate.of(2026, 12, 20)).count);
        assertEquals(5, days.get(LocalDate.of(2026, 12, 20)).uniques);
        assertTrue(Insights.days(null, "views").isEmpty());
    }

    @Test
    public void daysWithoutVisitorsAreQuiet() {
        TreeMap<LocalDate, Insights.Day> answer = days(3);
        List<LocalDate> quiet = Insights.quietDays(answer, TODAY);
        assertEquals(11, quiet.size());
        assertEquals(LocalDate.of(2026, 12, 9), quiet.get(0));
        assertFalse(quiet.contains(TODAY));
        assertEquals(13, Insights.quietDays(new TreeMap<>(), TODAY).size());
    }

    @Test
    public void aDayNobodyAskedForIsAGap() {
        List<Insights.Bar> bars = Insights.daily(days(3), TODAY, 14);
        assertEquals(14, bars.size());
        assertEquals("Dec 9", bars.get(0).label);
        assertEquals(0, bars.get(0).known);
        assertEquals(1, bars.get(13).known);
        assertEquals(4, bars.get(13).uniques);
    }

    @Test
    public void weeksAndMonths() {
        List<Insights.Bar> weeks = Insights.weekly(days(10), TODAY, 13);
        assertEquals(13, weeks.size());
        assertEquals("Dec 16 - Dec 22", weeks.get(12).label);
        assertEquals(70, weeks.get(12).count);
        assertEquals(30, weeks.get(11).count);
        assertEquals(3, weeks.get(11).known);
        // the same person on two days cannot be seen
        assertEquals(-1, weeks.get(12).uniques);
        assertEquals(100, Insights.total(weeks));
        assertEquals(10, Insights.average(weeks));

        List<Insights.Bar> months = Insights.monthly(days(30), TODAY, 12);
        assertEquals("Jan 2026", months.get(0).label);
        assertEquals("Dec 2026", months.get(11).label);
        assertEquals(220, months.get(11).count);
        assertEquals(80, months.get(10).count);
        // this month so far, and 8 of the 30 days of November
        assertEquals(22, months.get(11).days);
        assertEquals(22, months.get(11).known);
        assertEquals(30, months.get(10).days);
        assertEquals(8, months.get(10).known);
        assertEquals(0, Insights.average(Insights.monthly(new TreeMap<>(), TODAY, 12)));
    }

    @Test
    public void commitsPerWeek() {
        List<Insights.Bar> bars = Insights.commits(JsonParser.parseString(
                "[{\"days\":[0,3,0,0,0,0,0],\"total\":3,\"week\":1336280400}]"));
        assertEquals("May 6 - May 12", bars.get(0).label);
        assertEquals(3, bars.get(0).count);
        // 202: still counting
        assertTrue(Insights.commits(JsonParser.parseString("{}")).isEmpty());
        assertTrue(Insights.commits(null).isEmpty());
    }

    @Test
    public void downloadsWithoutDrafts() {
        List<Insights.Download> list = Insights.downloads(JsonParser.parseString("[{\"tag_name\":\"v1\",\"assets\":["
                + "{\"id\":7,\"name\":\"a.apk\",\"download_count\":128}]},"
                + "{\"tag_name\":\"v2\",\"draft\":true,\"assets\":[{\"id\":8,\"name\":\"b.apk\"}]}]"));
        assertEquals(1, list.size());
        assertEquals("v1", list.get(0).release);
        assertEquals(128, list.get(0).count);
    }

    @Test
    public void namesOfPages() {
        assertEquals("", Insights.pageName("/nikakvo/OpenHub"));
        assertEquals("releases", Insights.pageName("/nikakvo/OpenHub/releases"));
        assertEquals("issues/18", Insights.pageName("/nikakvo/OpenHub/issues/18"));
        assertEquals("docs/my file+.md", Insights.pageName("/o/r/blob/main/docs/my%20file+.md"));
        assertEquals("tree/main", Insights.pageName("/o/r/tree/main"));
    }
}
