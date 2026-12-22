package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.preference.PreferenceManager;

import com.thirtydegreesray.openhub.R;

/**
 * What is behind the picture and the name on a profile (Settings - Profile header): the Matrix
 * rain or the blurred profile picture. Automatic: the rain when the side menu has it, on dark
 * themes.
 */
public final class ProfileHeader {

    public static final String PREF = "profileHeader";
    public static final String AUTOMATIC = "automatic";
    public static final String PICTURE = "picture";
    public static final String RAIN = "matrix";
    public static final String[] STYLES = {AUTOMATIC, PICTURE, RAIN};

    private ProfileHeader() {
    }

    @NonNull
    public static String choice(@NonNull Context context) {
        String saved = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getString(PREF, AUTOMATIC);
        return saved == null ? AUTOMATIC : saved;
    }

    public static boolean hasRain(@NonNull Context context) {
        return hasRain(choice(context), MatrixScreen.isOn(context), AppUtils.isNightMode());
    }

    static boolean hasRain(@NonNull String choice, boolean matrixMenu, boolean night) {
        return RAIN.equals(choice) || !PICTURE.equals(choice) && matrixMenu && night;
    }

    @StringRes
    public static int label(@NonNull String style) {
        switch (style) {
            case PICTURE:
                return R.string.profile_header_picture;
            case RAIN:
                return R.string.menu_header_matrix;
            default:
                return R.string.list_style_automatic;
        }
    }
}
