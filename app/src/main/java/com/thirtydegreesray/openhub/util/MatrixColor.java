package com.thirtydegreesray.openhub.util;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.StyleRes;
import androidx.preference.PreferenceManager;

import com.thirtydegreesray.openhub.R;

import java.util.Arrays;

/**
 * The color of the Matrix rain and of the Matrix list style (Settings - Matrix color), green
 * unless the user chose another one. It lies over the theme (values/matrix_colors.xml), so
 * layouts and code name only the parts, e.g. {@code ?mx_bright}.
 */
public final class MatrixColor {

    public static final String PREF = "matrixColor";
    static final String GREEN = "green";
    /** In the order of R.array.matrix_color_array. */
    static final String[] COLORS = {GREEN, "teal", "cyan", "light_blue", "blue", "indigo", "purple",
            "magenta", "pink", "red", "orange", "yellow", "white"};
    private static final int[] STYLES = {R.style.MatrixColor_Green, R.style.MatrixColor_Teal,
            R.style.MatrixColor_Cyan, R.style.MatrixColor_LightBlue, R.style.MatrixColor_Blue,
            R.style.MatrixColor_Indigo, R.style.MatrixColor_Purple, R.style.MatrixColor_Magenta,
            R.style.MatrixColor_Pink, R.style.MatrixColor_Red, R.style.MatrixColor_Orange,
            R.style.MatrixColor_Yellow, R.style.MatrixColor_White};

    private MatrixColor() {
    }

    @NonNull
    public static String choice(@NonNull Context context) {
        return COLORS[index(context)];
    }

    /** The chosen color in {@link #COLORS}. */
    public static int index(@NonNull Context context) {
        return indexOf(PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getString(PREF, GREEN));
    }

    /** Green for a color this version does not know. */
    static int indexOf(String saved) {
        return Math.max(0, Arrays.asList(COLORS).indexOf(saved));
    }

    public static void save(@NonNull Context context, int index) {
        PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext()).edit()
                .putString(PREF, COLORS[index]).apply();
    }

    @StyleRes
    static int style(@NonNull Context context) {
        return STYLES[index(context)];
    }

    /** Whether anything on the screen is in this color: the rain or the Matrix list style. */
    public static boolean isUsed(@NonNull Context context) {
        return MatrixScreen.isOn(context) || Look.hasOwnAccent(context) || ProfileHeader.hasRain(context);
    }

    /**
     * One of the parts (R.attr.mx_...) from the theme of the screen, also for a view in a dialog
     * or in the side menu, which have themes of their own.
     */
    @ColorInt
    public static int get(@NonNull Context context, @AttrRes int part) {
        Context screen = context;
        while (!(screen instanceof Activity) && screen instanceof ContextWrapper) {
            screen = ((ContextWrapper) screen).getBaseContext();
        }
        return ViewUtils.getColorAttr(screen instanceof Activity ? screen : context, part);
    }

    /** A color without its alpha, to be drawn fading. */
    @ColorInt
    public static int rgb(@ColorInt int color) {
        return color & 0x00FFFFFF;
    }
}
