package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Tells release screens that release data changed somewhere else (edited, deleted,
 * published, an upload finished), so they reload when they come back to the front
 * instead of showing a stale copy.
 */
public final class ReleaseChanges {

    private static volatile long stamp = 1;

    private ReleaseChanges() {
    }

    public static void markChanged() {
        stamp++;
        for (Runnable listener : LISTENERS) listener.run();
    }

    private static final Set<Runnable> LISTENERS = new CopyOnWriteArraySet<>();

    /** For a screen in front: runs at every change, on the thread that made it. */
    public static void listen(@NonNull Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(@NonNull Runnable listener) {
        LISTENERS.remove(listener);
    }

    /** Current value; remember it after loading and compare with {@link #changedSince}. */
    public static long stamp() {
        return stamp;
    }

    public static boolean changedSince(long seen) {
        return seen != 0 && seen != stamp;
    }
}
