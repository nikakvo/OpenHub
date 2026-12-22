package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.annotation.StyleRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.ColorUtils;
import androidx.preference.PreferenceManager;

import com.thirtydegreesray.openhub.R;

/**
 * How lists and cards look (Settings - List style). The app theme brings the Classic look, the
 * others are laid over it (values/looks.xml), so layouts and code only name the parts of a look
 * and never ask which one is on; only the rows that show more than the classic ones do
 * ({@link #layout}).
 */
public final class Look {

    public static final String PREF = "listStyle";
    public static final String AUTOMATIC = "automatic";
    public static final String CARDS = "cards";
    public static final String COMPACT = "compact";
    public static final String MATRIX = "matrix";
    public static final String CLASSIC = "classic";
    public static final String[] STYLES = {AUTOMATIC, CARDS, COMPACT, MATRIX, CLASSIC};

    private static final int DARK_TEXT = 0xFF0B1410;

    private Look() {
    }

    /** What the user chose. */
    @NonNull
    public static String choice(@NonNull Context context) {
        String saved = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getString(PREF, AUTOMATIC);
        return saved == null ? AUTOMATIC : saved;
    }

    /** The look on the screen. */
    @NonNull
    public static String current(@NonNull Context context) {
        return resolve(choice(context), MatrixScreen.isOn(context), AppUtils.isNightMode());
    }

    /**
     * Automatic follows the side menu: Matrix with its rain, cards otherwise.
     * The Matrix look needs a dark theme, a light one gets cards instead.
     */
    @NonNull
    static String resolve(@NonNull String choice, boolean matrixMenu, boolean night) {
        switch (choice) {
            case CARDS:
            case COMPACT:
            case CLASSIC:
                return choice;
            case MATRIX:
                return night ? MATRIX : CARDS;
            default:
                return matrixMenu && night ? MATRIX : CARDS;
        }
    }

    /** Lays the look over the theme of a screen; again when the theme was set again. */
    public static void apply(@NonNull Context context) {
        context.getTheme().applyStyle(MatrixColor.style(context), true);
        int style = overlay(current(context), PrefUtils.getTheme());
        if (style != 0) context.getTheme().applyStyle(style, true);
    }

    @StyleRes
    private static int overlay(@NonNull String look, @NonNull String theme) {
        boolean amoled = PrefUtils.AMOLED_DARK.equals(theme);
        boolean dark = amoled || PrefUtils.DARK.equals(theme);
        switch (look) {
            case CARDS:
                return dark ? R.style.Look_Cards_Dark : R.style.Look_Cards_Light;
            case COMPACT:
                return amoled ? R.style.Look_Compact_Amoled
                        : dark ? R.style.Look_Compact_Dark : R.style.Look_Compact_Light;
            case MATRIX:
                return R.style.Look_Matrix;
            default:
                return 0;
        }
    }

    public static boolean isClassic(@NonNull Context context) {
        return CLASSIC.equals(current(context));
    }

    /** The Matrix look has the Matrix color instead of the accent color of the theme. */
    public static boolean hasOwnAccent(@NonNull Context context) {
        return MATRIX.equals(current(context));
    }

    /** The layout of a row or page that shows more than the classic one. */
    public static int layout(@NonNull Context context, int layout, int classic) {
        return isClassic(context) ? classic : layout;
    }

    /** The frame around a box that is built in code. */
    public static void box(@NonNull View view) {
        TypedValue value = new TypedValue();
        view.getContext().getTheme().resolveAttribute(R.attr.look_box, value, true);
        view.setBackgroundResource(value.resourceId);
    }

    /** The phone's font size is so big that texts side by side do not fit any more. */
    public static boolean hasBigText(@NonNull Context context) {
        return context.getResources().getConfiguration().fontScale > 1.3f;
    }

    public static float dimension(@NonNull Context context, @AttrRes int attr) {
        TypedValue value = new TypedValue();
        return context.getTheme().resolveAttribute(attr, value, true)
                ? value.getDimension(context.getResources().getDisplayMetrics()) : 0;
    }

    /** A pill in a color of its own (Open, Latest, ...), its text dark or white, whichever reads better. */
    public static void pill(@NonNull TextView pill, @ColorInt int color, @DrawableRes int icon) {
        int text = textOn(color);
        pill.setBackgroundTintList(ColorStateList.valueOf(color));
        pill.setTextColor(text);
        Drawable drawable = icon == 0 ? null : AppCompatResources.getDrawable(pill.getContext(), icon);
        if (drawable != null) {
            int size = Math.round(pill.getTextSize() * 1.1f);
            drawable = drawable.mutate();
            drawable.setTint(text);
            drawable.setBounds(0, 0, size, size);
            pill.setCompoundDrawablePadding(size / 3);
        }
        pill.setCompoundDrawablesRelative(drawable, null, null, null);
    }

    /** The plain pill of the look (Fork, Draft, ...). */
    public static void pill(@NonNull TextView pill) {
        pill.setBackgroundTintList(null);
        pill.setTextColor(ViewUtils.getPrimaryTextColor(pill.getContext()));
        pill.setCompoundDrawablesRelative(null, null, null, null);
    }

    /** Dark or white, whichever reads better on the color. */
    @ColorInt
    public static int textOn(@ColorInt int color) {
        return ColorUtils.calculateContrast(DARK_TEXT, color) >= ColorUtils.calculateContrast(0xFFFFFFFF, color)
                ? DARK_TEXT : 0xFFFFFFFF;
    }

    @StringRes
    public static int label(@NonNull String style) {
        switch (style) {
            case CARDS:
                return R.string.list_style_cards;
            case COMPACT:
                return R.string.list_style_compact;
            case MATRIX:
                return R.string.list_style_matrix;
            case CLASSIC:
                return R.string.list_style_classic;
            default:
                return R.string.list_style_automatic;
        }
    }

    @StringRes
    public static int description(@NonNull String style) {
        switch (style) {
            case CARDS:
                return R.string.list_style_cards_desc;
            case COMPACT:
                return R.string.list_style_compact_desc;
            case MATRIX:
                return R.string.list_style_matrix_desc;
            case CLASSIC:
                return R.string.list_style_classic_desc;
            default:
                return R.string.list_style_automatic_desc;
        }
    }
}
