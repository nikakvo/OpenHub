package com.thirtydegreesray.openhub.ui.widget;

import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;
import com.thirtydegreesray.openhub.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Rows swiped out of a list, with a message to bring them back. Several quick swipes share one
 * message: Undo then brings all of them back, the last one first, so each finds its old place.
 */
public final class SwipeUndo<T> {

    public interface Restore<T> {
        void back(int position, @NonNull T row);
    }

    private static final class Removed<T> {
        final int position;
        final T row;

        Removed(int position, @NonNull T row) {
            this.position = position;
            this.row = row;
        }
    }

    private final List<Removed<T>> removed = new ArrayList<>();

    /** @param one the message for a single row */
    public void removed(@NonNull View list, int position, @NonNull T row, @NonNull String one,
                        @NonNull Restore<T> restore) {
        removed.add(new Removed<>(position, row));
        int count = removed.size();
        String text = count == 1 ? one : list.getResources().getQuantityString(R.plurals.swipe_removed, count, count);
        Snackbar.make(list, text, Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> {
                    List<Removed<T>> back = new ArrayList<>(removed);
                    removed.clear();
                    for (int i = back.size() - 1; i >= 0; i--) restore.back(back.get(i).position, back.get(i).row);
                })
                .addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    @Override
                    public void onDismissed(Snackbar message, int event) {
                        // replaced by the message of the next swipe: that one has them all
                        if (event != DISMISS_EVENT_CONSECUTIVE) removed.clear();
                    }
                })
                .show();
    }
}
