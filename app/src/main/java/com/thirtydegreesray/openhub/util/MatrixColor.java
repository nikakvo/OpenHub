package com.thirtydegreesray.openhub.util;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

import com.thirtydegreesray.openhub.R;

import java.util.Arrays;

/**
 * The colors of the Matrix, both green unless the user chose others: the rain with the titles on
 * it (Settings - Rain color), and the frames, buttons and texts of the Matrix list style and of
 * Settings, About and Help (Settings - Matrix color). They lie over the theme
 * (values/matrix_colors.xml), so layouts and code name only the parts, e.g. {@code ?mx_bright}.
 */
public final class MatrixColor {

    public static final String PREF = "matrixColor";
    public static final String RAIN = "rainColor";
    static final String GREEN = "green";
    /** In the order of R.array.matrix_color_array and rain_color_array. */
    static final String[] COLORS = {GREEN, "teal", "cyan", "light_blue", "blue", "indigo", "purple",
            "magenta", "pink", "red", "orange", "yellow", "white"};
    private static final int[] STYLES = {R.style.MatrixColor_Green, R.style.MatrixColor_Teal,
            R.style.MatrixColor_Cyan, R.style.MatrixColor_LightBlue, R.style.MatrixColor_Blue,
            R.style.MatrixColor_Indigo, R.style.MatrixColor_Purple, R.style.MatrixColor_Magenta,
            R.style.MatrixColor_Pink, R.style.MatrixColor_Red, R.style.MatrixColor_Orange,
            R.style.MatrixColor_Yellow, R.style.MatrixColor_White};
    private static final int[] RAIN_STYLES = {R.style.RainColor_Green, R.style.RainColor_Teal,
            R.style.RainColor_Cyan, R.style.RainColor_LightBlue, R.style.RainColor_Blue,
            R.style.RainColor_Indigo, R.style.RainColor_Purple, R.style.RainColor_Magenta,
            R.style.RainColor_Pink, R.style.RainColor_Red, R.style.RainColor_Orange,
            R.style.RainColor_Yellow, R.style.RainColor_White};

    private MatrixColor() {
    }

    /** Both choices, to see whether one has changed. */
    @NonNull
    public static String choices(@NonNull Context context) {
        return COLORS[index(context, PREF)] + "|" + COLORS[index(context, RAIN)];
    }

    /** The chosen color in {@link #COLORS}, for {@link #PREF} or {@link #RAIN}. */
    public static int index(@NonNull Context context, @NonNull String key) {
        return indexOf(PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getString(key, GREEN));
    }

    /** Green for a color this version does not know. */
    static int indexOf(String saved) {
        return Math.max(0, Arrays.asList(COLORS).indexOf(saved));
    }

    public static void save(@NonNull Context context, @NonNull String key, int index) {
        PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext()).edit()
                .putString(key, COLORS[index]).apply();
    }

    static void apply(@NonNull Context context) {
        context.getTheme().applyStyle(STYLES[index(context, PREF)], true);
        context.getTheme().applyStyle(RAIN_STYLES[index(context, RAIN)], true);
    }

    /** Whether a frame, button or text is in the Matrix color. */
    public static boolean isUsed(@NonNull Context context) {
        return Look.hasOwnAccent(context) || MatrixScreen.isDark(context);
    }

    /** Whether it rains anywhere. */
    public static boolean hasRain(@NonNull Context context) {
        return MatrixScreen.isOn(context) || ProfileHeader.hasRain(context);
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
