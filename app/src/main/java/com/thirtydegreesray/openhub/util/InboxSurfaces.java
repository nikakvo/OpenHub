package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.service.InboxRefreshWorker;
import com.thirtydegreesray.openhub.service.InboxWidget;

import java.util.concurrent.TimeUnit;

/**
 * Keeps the home screen widget and the Quick Settings tile up to date with {@link InboxStore}.
 * Without a widget nothing runs in the background; the tile asks GitHub only while the Quick
 * Settings panel is open.
 */
public final class InboxSurfaces {

    private static final String PERIODIC_WORK = "inbox_widget";
    private static final String NOW_WORK = "inbox_refresh_now";
    private static final int PERIODIC_MINUTES = 30;

    private InboxSurfaces() {
    }

    /** Draws the widgets again from what is saved (the tile follows the saved data itself). */
    public static void redraw(@NonNull Context context) {
        InboxWidget.updateAll(context);
    }

    /** Checks every 30 minutes while there is a widget. */
    public static void schedule(@NonNull Context context) {
        WorkManager workManager = WorkManager.getInstance(context.getApplicationContext());
        if (!InboxWidget.exists(context)) {
            workManager.cancelUniqueWork(PERIODIC_WORK);
            return;
        }
        workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(InboxRefreshWorker.class, PERIODIC_MINUTES, TimeUnit.MINUTES)
                        .setConstraints(new Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build());
    }

    /**
     * Asks GitHub now. No network condition: without a connection the widget says so instead of
     * waiting silently.
     */
    public static void refresh(@NonNull Context context) {
        InboxStore.setLastTry(context, System.currentTimeMillis());
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(NOW_WORK,
                ExistingWorkPolicy.REPLACE, new OneTimeWorkRequest.Builder(InboxRefreshWorker.class).build());
    }

    /**
     * Asks GitHub unless it was asked less than {@code maxAgeMs} ago. The widget must use this
     * and never {@link #refresh} when it is drawn: WorkManager makes Android draw the widgets
     * again, which would never end.
     */
    public static void refreshIfOlder(@NonNull Context context, long maxAgeMs) {
        long age = System.currentTimeMillis() - InboxStore.lastTry(context);
        if (age < 0 || age > maxAgeMs) refresh(context);
    }

    /** Threads were read in the app or from a notification: the widget and the side menu show it soon. */
    public static void inboxChanged(@Nullable Context context) {
        if (context != null && (InboxWidget.exists(context) || MenuCounts.isOn(context))) refresh(context);
    }

    /** Signed in, signed out or another account: nothing of the earlier account stays. */
    public static void accountChanged() {
        try {
            Context context = AppApplication.get();
            InboxStore.saveState(context, InboxStore.State.EMPTY);
            ReleaseFeed.forget(context);
            redraw(context);
            InboxStore.setLastTry(context, 0); // the tile asks when it is looked at
            if (InboxWidget.exists(context)) refresh(context);
        } catch (Exception e) {
            AppLog.w("InboxSurfaces", "account change: " + e);
        }
    }
}
