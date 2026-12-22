package com.thirtydegreesray.openhub.service;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.BrowserFilterActivity;
import com.thirtydegreesray.openhub.ui.activity.InboxOpenActivity;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.InboxStore;
import com.thirtydegreesray.openhub.util.InboxSurfaces;
import com.thirtydegreesray.openhub.util.NotificationLinks;
import com.thirtydegreesray.openhub.util.Toasts;

import java.time.Instant;

/**
 * Home screen widget: the unread GitHub notifications, as many as fit. The title opens the
 * inbox, a row opens its thread (and marks it read), the round arrow asks GitHub again. Light
 * or dark like the theme chosen in the app.
 */
public class InboxWidget extends AppWidgetProvider {

    /** What a notification is about, in the colors of the app. GitHub does not send its state. */
    private enum Kind {
        ISSUE(R.drawable.widget_type_issue, R.string.issue, 0xFF3FB950, 0xFF1A7F37),
        PULL(R.drawable.widget_type_pull, R.string.inbox_type_pull, 0xFFA371F7, 0xFF8250DF),
        RELEASE(R.drawable.widget_type_release, R.string.release, 0xFFE3B341, 0xFF9A6700),
        DISCUSSION(R.drawable.widget_type_discussion, R.string.inbox_type_discussion, 0xFF79C0FF, 0xFF0969DA),
        ACTIONS(R.drawable.widget_type_actions, R.string.inbox_type_actions, 0xFF56D4DD, 0xFF1B7C83),
        COMMIT(R.drawable.widget_type_commit, R.string.commit, 0xFF8B949E, 0xFF57606A),
        SECURITY(R.drawable.widget_type_security, R.string.inbox_type_security, 0xFFF85149, 0xFFCF222E),
        OTHER(R.drawable.widget_type_other, R.string.inbox_type_other, 0xFFF0883E, 0xFFBC4C00);

        final int icon;
        final int label;
        final int dark;
        final int light;

        Kind(int icon, int label, int dark, int light) {
            this.icon = icon;
            this.label = label;
            this.dark = dark;
            this.light = light;
        }

        @NonNull
        static Kind of(@NonNull String type) {
            switch (type) {
                case "Issue": return ISSUE;
                case "PullRequest": return PULL;
                case "Release": return RELEASE;
                case "Discussion": return DISCUSSION;
                case "CheckSuite":
                case "WorkflowRun": return ACTIONS;
                case "Commit": return COMMIT;
                case "RepositoryVulnerabilityAlert":
                case "RepositoryDependabotAlertsThread": return SECURITY;
                default: return OTHER;
            }
        }
    }

    private static final String ACTION_REFRESH = "io.github.nikakvo.openhub.REFRESH_WIDGET";
    private static final long STALE_MS = 15 * 60_000L;

    /** Heights in dp of widget_inbox.xml and widget_inbox_row.xml. */
    private static final int HEADER_DP = 60;
    private static final int ROW_DP = 46;
    private static final int DEFAULT_ROWS = 3;
    private static final int MAX_ROWS = 10;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_REFRESH.equals(intent.getAction())) {
            updateAll(context, true);
            InboxSurfaces.refresh(context);
            return;
        }
        if (ACTION_PINNED.equals(intent.getAction())) {
            Toasts.success(context.getApplicationContext(), context.getString(R.string.inbox_widget_added)).show();
            return;
        }
        super.onReceive(context, intent);
    }

    /** Sent by the launcher after "Home screen widget" in the settings: some add it without a question. */
    @NonNull
    public static PendingIntent pinnedIntent(@NonNull Context context) {
        return PendingIntent.getBroadcast(context, 1, new Intent(context, InboxWidget.class).setAction(ACTION_PINNED),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static final String ACTION_PINNED = "com.thirtydegreesray.openhub.action.WIDGET_PINNED";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(context, manager, id, false);
        InboxSurfaces.schedule(context);
        InboxSurfaces.refreshIfOlder(context, STALE_MS);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        update(context, manager, id, false);
    }

    @Override
    public void onDisabled(Context context) {
        InboxSurfaces.schedule(context);
    }

    private static int[] ids(@NonNull Context context) {
        int[] ids = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, InboxWidget.class));
        return ids == null ? new int[0] : ids;
    }

    public static boolean exists(@NonNull Context context) {
        try {
            return ids(context).length > 0;
        } catch (Exception e) {
            return false; // a phone without widgets
        }
    }

    public static void updateAll(@NonNull Context context) {
        updateAll(context, false);
    }

    /** @param checking GitHub is being asked because the user tapped the round arrow */
    private static void updateAll(@NonNull Context context, boolean checking) {
        if (!exists(context)) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : ids(context)) update(context, manager, id, checking);
    }

    private static void update(@NonNull Context context, @NonNull AppWidgetManager manager, int id,
                               boolean checking) {
        Bundle options = manager.getAppWidgetOptions(id);
        // Android gives the height for the phone upright (max) and on its side (min)
        RemoteViews landscape = build(context, rows(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), checking);
        RemoteViews portrait = build(context, rows(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)), checking);
        manager.updateAppWidget(id, new RemoteViews(landscape, portrait));
    }

    private static int rows(int heightDp) {
        if (heightDp <= 0) return DEFAULT_ROWS;
        return Math.max(1, Math.min(MAX_ROWS, (heightDp - HEADER_DP) / ROW_DP));
    }

    @NonNull
    private static RemoteViews build(@NonNull Context context, int rows, boolean checking) {
        Context texts = AppUtils.withAppLanguage(context);
        InboxStore.Snapshot inbox = InboxStore.load(context);
        boolean night = AppUtils.isNightMode();
        int primary = night ? 0xFFE6EDF3 : 0xFF1F2328;
        int secondary = night ? 0xFF9198A1 : 0xFF59636E;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_inbox);
        views.setInt(android.R.id.background, "setBackgroundResource",
                night ? R.drawable.widget_background_dark : R.drawable.widget_background_light);
        views.setInt(R.id.widget_logo, "setColorFilter", primary);
        views.setInt(R.id.widget_refresh, "setColorFilter", secondary);
        views.setTextColor(R.id.widget_title, primary);
        views.setTextColor(R.id.widget_status, secondary);
        views.setTextColor(R.id.widget_message, secondary);

        boolean ok = inbox.state == InboxStore.State.OK;
        views.setTextViewText(R.id.widget_title, ok && inbox.unread > 0
                ? texts.getString(R.string.inbox_unread_title, inbox.count())
                : texts.getString(R.string.notifications));
        String status = "";
        if (checking) {
            status = texts.getString(R.string.inbox_checking);
        } else if (inbox.failed) {
            status = ok ? texts.getString(R.string.inbox_failed_since, time(context, inbox.time))
                    : texts.getString(R.string.inbox_failed);
        } else if (ok) {
            status = texts.getString(R.string.inbox_updated, time(context, inbox.time));
        }
        views.setTextViewText(R.id.widget_status, status);
        views.setOnClickPendingIntent(R.id.widget_header, inboxIntent(context));
        views.setOnClickPendingIntent(R.id.widget_message, inboxIntent(context));
        views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, 0,
                new Intent(context, InboxWidget.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        views.removeAllViews(R.id.widget_rows);
        boolean list = ok && !inbox.items.isEmpty();
        views.setViewVisibility(R.id.widget_rows, list ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_message, list ? View.GONE : View.VISIBLE);
        if (!list) {
            views.setTextViewText(R.id.widget_message, texts.getString(message(inbox)));
            return views;
        }
        for (InboxStore.Item item : inbox.items.subList(0, Math.min(rows, inbox.items.size()))) {
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_inbox_row);
            Kind kind = Kind.of(item.type);
            int color = night ? kind.dark : kind.light;
            row.setImageViewResource(R.id.widget_row_icon, kind.icon);
            row.setInt(R.id.widget_row_icon, "setColorFilter", color);
            row.setContentDescription(R.id.widget_row_icon, texts.getString(kind.label));
            row.setInt(R.id.widget_row_icon_background, "setColorFilter", color);
            row.setInt(R.id.widget_row_icon_background, "setImageAlpha", night ? 46 : 31);
            row.setTextViewText(R.id.widget_row_title, item.title);
            row.setTextColor(R.id.widget_row_title, primary);
            String reason = NotificationLinks.reason(texts, item.reason);
            StringBuilder about = new StringBuilder(item.repo);
            if (reason != null) about.append(" · ").append(reason);
            try {
                about.append(" · ").append(time(context, Instant.parse(item.updated).toEpochMilli()));
            } catch (Exception ignored) {
                // GitHub sent no time
            }
            row.setTextViewText(R.id.widget_row_about, about);
            row.setTextColor(R.id.widget_row_about, secondary);
            // two threads can have the same address (releases): the id keeps their intents apart
            row.setOnClickPendingIntent(R.id.widget_row, PendingIntent.getActivity(context, item.id.hashCode(),
                    InboxOpenActivity.intent(context, item.id, item.url),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            views.addView(R.id.widget_rows, row);
        }
        return views;
    }

    private static int message(@NonNull InboxStore.Snapshot inbox) {
        switch (inbox.state) {
            case OK: return R.string.inbox_nothing_unread;
            case SIGNED_OUT: return R.string.inbox_signed_out;
            case NO_ACCESS: return R.string.inbox_no_access;
            default: return inbox.failed ? R.string.inbox_not_loaded : R.string.inbox_checking;
        }
    }

    /** "14:05" today, "3 Dec" before. */
    @NonNull
    private static String time(@NonNull Context context, long ms) {
        return DateUtils.isToday(ms) ? DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME)
                : DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE
                | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_NO_YEAR);
    }

    /** The GitHub inbox in the app, through the sign-in check. */
    @NonNull
    static PendingIntent inboxIntent(@NonNull Context context) {
        return PendingIntent.getActivity(context, 0, new Intent(context, BrowserFilterActivity.class)
                        .setData(Uri.parse(BrowserFilterActivity.NOTIFICATIONS))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
