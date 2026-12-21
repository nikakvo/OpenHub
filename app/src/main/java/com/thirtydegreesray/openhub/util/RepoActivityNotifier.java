package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.service.RepoActivityWorker;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Settings, scheduling and memory of the background check for issues and pull requests that
 * other people open in the user's own repositories. Off by default. What was announced is kept
 * per account: another account starts fresh.
 */
public final class RepoActivityNotifier {

    public static final String PREF_ENABLED = "repoActivity";
    public static final String PREF_INTERVAL = "repoActivityInterval";
    private static final int DEFAULT_INTERVAL_MINUTES = 30;

    private static final String PREFS = "repo_activity";
    private static final String KEY_INTERVAL = "interval_minutes";
    private static final String KEY_LOGIN = "login";
    private static final String KEY_START = "start";
    private static final String KEY_LAST_CHECK = "last_check";
    private static final String KEY_SEEN = "seen";
    private static final String PERIODIC_WORK = "repo_activity_check";
    private static final String NOW_WORK = "repo_activity_check_now";

    private RepoActivityNotifier() {
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(@NonNull Context context) {
        return PrefUtils.getDefaultSp(context.getApplicationContext()).getBoolean(PREF_ENABLED, false);
    }

    public static int getIntervalMinutes(@NonNull Context context) {
        return prefs(context).getInt(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES);
    }

    public static void setIntervalMinutes(@NonNull Context context, int minutes) {
        prefs(context).edit().putInt(KEY_INTERVAL, Math.max(15, minutes)).apply();
        schedule(context, true);
    }

    // ---- what was announced

    /** GitHub's time when the check was turned on for this account, null before its first check. */
    @Nullable
    public static String getStart(@NonNull Context context, @NonNull String login) {
        SharedPreferences prefs = prefs(context);
        return login.equalsIgnoreCase(prefs.getString(KEY_LOGIN, "")) ? prefs.getString(KEY_START, null) : null;
    }

    /** The first check of an account: only what is opened from now on is announced. */
    public static void start(@NonNull Context context, @NonNull String login, @NonNull String time) {
        prefs(context).edit().putString(KEY_LOGIN, login).putString(KEY_START, time)
                .remove(KEY_LAST_CHECK).remove(KEY_SEEN).commit();
    }

    @Nullable
    public static String getLastCheck(@NonNull Context context) {
        return prefs(context).getString(KEY_LAST_CHECK, null);
    }

    public static void setLastCheck(@NonNull Context context, @NonNull String time) {
        prefs(context).edit().putString(KEY_LAST_CHECK, time).commit();
    }

    /** Announced issues and pull requests ({@link RepoActivity#key}) with the time of each. */
    @NonNull
    public static Map<String, String> getSeen(@NonNull Context context) {
        Map<String, String> seen = new LinkedHashMap<>();
        try {
            JsonObject json = JsonParser.parseString(prefs(context).getString(KEY_SEEN, "{}")).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                seen.put(entry.getKey(), entry.getValue().getAsString());
            }
        } catch (Exception ignored) {
            // nothing remembered
        }
        return seen;
    }

    public static void setSeen(@NonNull Context context, @NonNull Map<String, String> seen) {
        JsonObject json = new JsonObject();
        for (Map.Entry<String, String> entry : seen.entrySet()) json.addProperty(entry.getKey(), entry.getValue());
        prefs(context).edit().putString(KEY_SEEN, json.toString()).commit();
    }

    // ---- scheduling

    /** Called when the switch changes: a fresh start announces only what comes after it. */
    public static void onEnabledChanged(@NonNull Context context, boolean enabled) {
        prefs(context).edit().remove(KEY_LOGIN).remove(KEY_START).remove(KEY_LAST_CHECK).remove(KEY_SEEN).commit();
        schedule(context, true);
        if (enabled) checkNow(context);
    }

    public static void schedule(@NonNull Context context) {
        schedule(context, false);
    }

    private static void schedule(@NonNull Context context, boolean changed) {
        WorkManager workManager = WorkManager.getInstance(context.getApplicationContext());
        if (!isEnabled(context)) {
            workManager.cancelUniqueWork(PERIODIC_WORK);
            workManager.cancelUniqueWork(NOW_WORK);
            return;
        }
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(RepoActivityWorker.class,
                getIntervalMinutes(context), TimeUnit.MINUTES)
                .setConstraints(networkConstraint())
                .build();
        workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, changed
                ? ExistingPeriodicWorkPolicy.UPDATE : ExistingPeriodicWorkPolicy.KEEP, request);
    }

    private static void checkNow(@NonNull Context context) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(RepoActivityWorker.class)
                .setConstraints(networkConstraint())
                .build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.REPLACE, request);
    }

    private static Constraints networkConstraint() {
        return new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
    }
}
