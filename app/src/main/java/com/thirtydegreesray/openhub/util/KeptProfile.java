package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.thirtydegreesray.openhub.mvp.model.User;

import java.util.Locale;

/**
 * The profile of every signed-in account as GitHub last gave it, so that the app opens at once.
 * It is not part of the page cache: that one can be cleared, runs full, and gets old. Log out
 * deletes it, backups leave it out, and it holds no token.
 */
public final class KeptProfile {

    private static final String PREFS = "kept_profiles";
    private static final Gson GSON = new GsonBuilder().setDateFormat("yyyy-MM-dd'T'HH:mm:ssZ").create();

    private KeptProfile() {
    }

    @Nullable
    public static User load(@NonNull Context context, @Nullable String login) {
        if (login == null) return null;
        try {
            return read(prefs(context).getString(key(login), null));
        } catch (Exception e) {
            return null; // GitHub is asked, as at the first start
        }
    }

    public static void save(@NonNull Context context, @Nullable String login, @NonNull User user) {
        if (login == null) return;
        prefs(context).edit().putString(key(login), write(user)).apply();
    }

    public static void delete(@NonNull Context context, @Nullable String login) {
        if (login == null) return;
        prefs(context).edit().remove(key(login)).apply();
    }

    @NonNull
    static String write(@NonNull User user) {
        return GSON.toJson(user);
    }

    /** Null when there is nothing or nothing useful: a profile without a login opens no app. */
    @Nullable
    static User read(@Nullable String json) {
        if (json == null) return null;
        try {
            User user = GSON.fromJson(json, User.class);
            return user == null || user.getLogin() == null || user.getLogin().isEmpty() ? null : user;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @NonNull
    private static String key(@NonNull String login) {
        return login.toLowerCase(Locale.ROOT);
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
