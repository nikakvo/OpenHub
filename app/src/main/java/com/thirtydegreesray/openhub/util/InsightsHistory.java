package com.thirtydegreesray.openhub.util;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.thirtydegreesray.openhub.service.InsightsWorker;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * What GitHub forgets: visitors and clones older than two weeks and the downloads of deleted
 * releases. Kept on the phone for the repositories whose Insights the user opened, per account.
 *
 * A database of its own, so nothing here can ever touch the accounts. Not in backups (no
 * database is). All methods are for background threads, except the settings at the end.
 */
public final class InsightsHistory extends SQLiteOpenHelper {

    public static final int VIEWS = 0;
    public static final int CLONES = 1;

    private static final String NAME = "insights_history.db";
    private static final int VERSION = 1;

    @Nullable private static InsightsHistory instance;

    private InsightsHistory(@NonNull Context context) {
        super(context, NAME, null, VERSION);
    }

    @NonNull
    public static synchronized InsightsHistory get(@NonNull Context context) {
        if (instance == null) instance = new InsightsHistory(context.getApplicationContext());
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE repo (login TEXT NOT NULL, repo TEXT NOT NULL, since TEXT NOT NULL, "
                + "PRIMARY KEY (login, repo))");
        db.execSQL("CREATE TABLE day (login TEXT NOT NULL, repo TEXT NOT NULL, kind INTEGER NOT NULL, "
                + "day TEXT NOT NULL, count INTEGER NOT NULL, uniques INTEGER NOT NULL, "
                + "PRIMARY KEY (login, repo, kind, day))");
        db.execSQL("CREATE TABLE download (login TEXT NOT NULL, repo TEXT NOT NULL, asset INTEGER NOT NULL, "
                + "release TEXT NOT NULL, name TEXT NOT NULL, count INTEGER NOT NULL, "
                + "PRIMARY KEY (login, repo, asset))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // the first version
    }

    @NonNull
    private static String key(@NonNull String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    @NonNull
    private static ContentValues row(@NonNull String login, @NonNull String repo) {
        ContentValues values = new ContentValues();
        values.put("login", key(login));
        values.put("repo", key(repo));
        return values;
    }

    private static void remember(@NonNull SQLiteDatabase db, @NonNull String login, @NonNull String repo) {
        ContentValues values = row(login, repo);
        values.put("since", Insights.today().toString());
        db.insertWithOnConflict("repo", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    /** GitHub's newest numbers replace the kept ones of the same days; older days stay. */
    public void saveDays(@NonNull String login, @NonNull String repo, int kind,
                         @NonNull Map<LocalDate, Insights.Day> answer, @NonNull LocalDate today) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            remember(db, login, repo);
            for (Map.Entry<LocalDate, Insights.Day> day : answer.entrySet()) {
                db.insertWithOnConflict("day", null, day(login, repo, kind, day.getKey(), day.getValue()),
                        SQLiteDatabase.CONFLICT_REPLACE);
            }
            Insights.Day nobody = new Insights.Day(0, 0);
            for (LocalDate quiet : Insights.quietDays(answer, today)) {
                db.insertWithOnConflict("day", null, day(login, repo, kind, quiet, nobody),
                        SQLiteDatabase.CONFLICT_IGNORE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @NonNull
    private static ContentValues day(@NonNull String login, @NonNull String repo, int kind,
                                     @NonNull LocalDate date, @NonNull Insights.Day day) {
        ContentValues values = row(login, repo);
        values.put("kind", kind);
        values.put("day", date.toString());
        values.put("count", day.count);
        values.put("uniques", day.uniques);
        return values;
    }

    @NonNull
    public TreeMap<LocalDate, Insights.Day> loadDays(@NonNull String login, @NonNull String repo, int kind) {
        TreeMap<LocalDate, Insights.Day> days = new TreeMap<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT day, count, uniques FROM day WHERE login = ? AND repo = ? AND kind = " + kind,
                new String[]{key(login), key(repo)})) {
            while (cursor.moveToNext()) {
                days.put(LocalDate.parse(cursor.getString(0)),
                        new Insights.Day(cursor.getInt(1), cursor.getInt(2)));
            }
        }
        return days;
    }

    /** The files GitHub has now; the ones of deleted releases stay with their last number. */
    public void saveDownloads(@NonNull String login, @NonNull String repo,
                              @NonNull List<Insights.Download> downloads) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            remember(db, login, repo);
            for (Insights.Download download : downloads) {
                ContentValues values = row(login, repo);
                values.put("asset", download.id);
                values.put("release", download.release);
                values.put("name", download.name);
                values.put("count", download.count);
                db.insertWithOnConflict("download", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @NonNull
    public List<Insights.Download> loadDownloads(@NonNull String login, @NonNull String repo) {
        List<Insights.Download> downloads = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT asset, release, name, count FROM download WHERE login = ? AND repo = ? ORDER BY asset DESC",
                new String[]{key(login), key(repo)})) {
            while (cursor.moveToNext()) {
                downloads.add(new Insights.Download(cursor.getLong(0), cursor.getString(1),
                        cursor.getString(2), cursor.getInt(3)));
            }
        }
        return downloads;
    }

    /** The day this repository's history began, null without one. */
    @Nullable
    public LocalDate since(@NonNull String login, @NonNull String repo) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT since FROM repo WHERE login = ? AND repo = ?", new String[]{key(login), key(repo)})) {
            return cursor.moveToFirst() ? LocalDate.parse(cursor.getString(0)) : null;
        }
    }

    /** Repositories with a history ("owner/repo" in small letters). */
    @NonNull
    public List<String> repositories(@NonNull String login) {
        List<String> repositories = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT repo FROM repo WHERE login = ? ORDER BY repo", new String[]{key(login)})) {
            while (cursor.moveToNext()) repositories.add(cursor.getString(0));
        }
        return repositories;
    }

    public void delete(@NonNull String login, @NonNull String repo) {
        deleteWhere("login = ? AND repo = ?", key(login), key(repo));
    }

    /** Everything of an account: it signs out, or the user deletes it in Settings. */
    public void delete(@NonNull String login) {
        deleteWhere("login = ?", key(login));
    }

    /** Not another "delete": with two texts Java would take the one for a login and a repository. */
    private void deleteWhere(@NonNull String where, @NonNull String... args) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String table : new String[]{"day", "download", "repo"}) db.delete(table, where, args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ---- settings

    public static final String PREF_KEEP = "insightsHistory";
    public static final String PREF_DAILY = "insightsDaily";
    public static final String PREF_DELETE = "insightsDelete";
    private static final String WORK = "insights_daily";

    public static boolean isKept(@NonNull Context context) {
        return PrefUtils.getDefaultSp(context.getApplicationContext()).getBoolean(PREF_KEEP, true);
    }

    public static boolean isDaily(@NonNull Context context) {
        return isKept(context)
                && PrefUtils.getDefaultSp(context.getApplicationContext()).getBoolean(PREF_DAILY, false);
    }

    /** The daily check, so that no day is missed when Insights is not opened for two weeks. */
    public static void schedule(@NonNull Context context) {
        WorkManager workManager = WorkManager.getInstance(context.getApplicationContext());
        if (!isDaily(context)) {
            workManager.cancelUniqueWork(WORK);
            return;
        }
        workManager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(InsightsWorker.class, 1, TimeUnit.DAYS)
                        .setConstraints(new Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build());
    }
}
