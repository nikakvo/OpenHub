package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.navigation.NavigationView;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;

/**
 * The numbers beside Notifications (unread) and Releases (new since the last visit) in the side
 * menu. They show what the phone knows and change while the menu is open; GitHub is asked only
 * when that is old, never for every opening of the menu. Settings: Counts in the side menu.
 */
public final class MenuCounts implements LifecycleEventObserver {

    public static final String PREF = "menuCounts";

    private static final long INBOX_MAX_AGE_MS = 10 * 60 * 1000L;
    private static final long RELEASES_MAX_AGE_MS = 60 * 60 * 1000L;
    /** After a question that did not reach GitHub; longer than such a question takes. */
    static final long UNREACHED_PAUSE_MS = 20 * 1000L;

    private final AppCompatActivity activity;
    private final NavigationView nav;
    /** A field: preferences keep only a weak reference to their listeners. */
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (prefs, key) -> show();
    private final Runnable whenOnline = this::ask;
    private boolean listening;

    private MenuCounts(@NonNull AppCompatActivity activity, @NonNull NavigationView nav) {
        this.activity = activity;
        this.nav = nav;
    }

    public static boolean isOn(@NonNull Context context) {
        return androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(PREF, true);
    }

    /** Keeps the numbers of this menu right while the screen is in front, until {@link #detach}. */
    @NonNull
    public static MenuCounts attach(@NonNull AppCompatActivity activity, @NonNull NavigationView nav) {
        MenuCounts counts = new MenuCounts(activity, nav);
        activity.getLifecycle().addObserver(counts);
        return counts;
    }

    public void detach() {
        activity.getLifecycle().removeObserver(this);
        stop();
    }

    @Override
    public void onStateChanged(@NonNull LifecycleOwner source, @NonNull Lifecycle.Event event) {
        if (event == Lifecycle.Event.ON_START) start();
        else if (event == Lifecycle.Event.ON_STOP) stop();
    }

    private void start() {
        show();
        if (!isOn(activity) || AppData.INSTANCE.getLoggedUser() == null) return;
        if (!listening) {
            listening = true;
            InboxStore.listen(activity, changed);
            ReleaseFeed.listen(activity, changed);
            NetHelper.INSTANCE.addOnline(whenOnline);
        }
        ask();
    }

    private void ask() {
        InboxSurfaces.refreshIfOlder(activity,
                InboxStore.unreached(activity) ? UNREACHED_PAUSE_MS : INBOX_MAX_AGE_MS);
        ReleaseFeed.countIfOlder(activity, RELEASES_MAX_AGE_MS);
    }

    private void stop() {
        if (!listening) return;
        listening = false;
        NetHelper.INSTANCE.removeOnline(whenOnline);
        InboxStore.stopListening(activity, changed);
        ReleaseFeed.stopListening(activity, changed);
    }

    private void show() {
        boolean on = isOn(activity);
        InboxStore.Snapshot inbox = on ? InboxStore.load(activity) : null;
        boolean unread = inbox != null && inbox.state == InboxStore.State.OK && inbox.unread > 0;
        show(R.id.nav_notifications, unread ? inbox.count() : null,
                unread ? activity.getString(R.string.menu_count_unread, inbox.count()) : null);
        int releases = on ? ReleaseFeed.newCount(activity) : 0;
        show(R.id.nav_releases, releases > 0 ? String.valueOf(releases) : null, releases > 0
                ? activity.getResources().getQuantityString(R.plurals.release_feed_new_count, releases, releases) : null);
    }

    private void show(@IdRes int id, @Nullable String count, @Nullable String spoken) {
        MenuItem item = nav.getMenu().findItem(id);
        if (item == null) return;
        View box = item.getActionView();
        if (count == null) {
            if (box != null) box.setVisibility(View.GONE);
            return;
        }
        if (box == null) {
            item.setActionView(R.layout.layout_menu_count);
            box = item.getActionView();
            if (box == null) return;
        }
        TextView text = box.findViewById(R.id.menu_count);
        text.setText(count);
        text.setContentDescription(spoken);
        box.setVisibility(View.VISIBLE);
    }
}
