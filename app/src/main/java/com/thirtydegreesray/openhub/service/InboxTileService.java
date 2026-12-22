package com.thirtydegreesray.openhub.service;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.BrowserFilterActivity;
import com.thirtydegreesray.openhub.util.InboxStore;
import com.thirtydegreesray.openhub.util.InboxSurfaces;

/**
 * Quick Settings tile: how many GitHub notifications are unread; a tap opens the inbox. While
 * the panel is open it asks GitHub (at most once a minute) and shows the answer when it comes.
 */
public class InboxTileService extends TileService {

    private static final long STALE_MS = 60_000;

    // a field: SharedPreferences keeps only a weak reference to its listeners
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> show();

    @Override
    public void onStartListening() {
        super.onStartListening();
        InboxStore.listen(this, listener);
        show();
        InboxSurfaces.refreshIfOlder(this, STALE_MS);
    }

    @Override
    public void onStopListening() {
        InboxStore.stopListening(this, listener);
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        // on the lock screen Android itself asks to unlock first. Not unlockAndRun: HyperOS closes
        // the panel meanwhile, and a tile of a closed panel may not open anything any more
        openInbox();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openInbox() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(InboxWidget.inboxIntent(this));
        } else {
            startActivityAndCollapse(new Intent(this, BrowserFilterActivity.class)
                    .setData(Uri.parse(BrowserFilterActivity.NOTIFICATIONS))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void show() {
        Tile tile = getQsTile();
        if (tile == null) return; // not in the panel now
        InboxStore.Snapshot inbox = InboxStore.load(this);
        boolean unread = inbox.state == InboxStore.State.OK && inbox.unread > 0;
        tile.setState(unread ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        String text = text(inbox);
        // some phones (HyperOS) hide the subtitle: the number is in the name too
        String name = getString(R.string.inbox_tile_label);
        String label = unread && !inbox.failed ? getString(R.string.inbox_tile_count, inbox.count()) : name;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setLabel(label);
            tile.setSubtitle(text);
        } else {
            tile.setLabel(text);
        }
        tile.setContentDescription(name + ", " + text);
        tile.updateTile();
    }

    @NonNull
    private String text(@NonNull InboxStore.Snapshot inbox) {
        switch (inbox.state) {
            case OK:
                // an old number is not shown as if it were GitHub's answer of now
                if (inbox.failed) return getString(R.string.inbox_failed);
                return inbox.unread == 0 ? getString(R.string.inbox_none)
                        : getString(R.string.inbox_unread, inbox.count());
            case SIGNED_OUT:
                return getString(R.string.inbox_tile_signed_out);
            case NO_ACCESS:
                return getString(R.string.inbox_tile_no_access);
            default:
                return getString(inbox.failed ? R.string.inbox_failed : R.string.inbox_checking);
        }
    }
}
