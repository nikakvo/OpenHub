package com.thirtydegreesray.openhub.util;

import androidx.core.os.LocaleListCompat;
import androidx.appcompat.app.AppCompatDelegate;
import android.os.LocaleList;
import android.app.LocaleManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import androidx.annotation.NonNull;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.R;

import java.util.IllformedLocaleException;
import java.util.Locale;

/**
 * Created on 2017/10/30 11:23:03
 * Copied from Copyright (C) 2017 Kosh.
 * Modified by Copyright (C) 2017 ThirtyDegreesRay.
 */

public class AppUtils {

    /**
     * The app is English only, for its own texts and the Android texts it shows (menus,
     * dialogs). Only the app's resources get the language: the system and the keyboard keep
     * the phone's languages. Called once when the app starts.
     */
    public static void applyAppLanguage(@NonNull Context context) {
        Locale.setDefault(getLocale(PrefUtils.getLanguage()));
        // 3.16.0 test builds stored "en" as the system app language (the keyboard then
        // offered English only): remove it again
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager != null && !manager.getApplicationLocales().isEmpty()) {
                manager.setApplicationLocales(LocaleList.getEmptyLocaleList());
            }
        } else if (!AppCompatDelegate.getApplicationLocales().isEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
        }
    }

    /** Only the app language, applied over a screen's configuration. */
    @NonNull
    public static Configuration appLanguageConfiguration() {
        Configuration configuration = new Configuration();
        configuration.setLocale(getLocale(PrefUtils.getLanguage()));
        return configuration;
    }

    /**
     * {@code base} with the app language for its resources (attachBaseContext of the
     * application and the screens), the current way to replace updateConfiguration.
     */
    @NonNull
    public static Context withAppLanguage(@NonNull Context base) {
        Locale locale = getLocale(PrefUtils.getLanguage());
        Configuration current = base.getResources().getConfiguration();
        if (locale.equals(current.getLocales().get(0)) && current.getLocales().size() == 1) {
            return base;
        }
        Configuration configuration = new Configuration(current);
        configuration.setLocale(locale);
        return base.createConfigurationContext(configuration);
    }

    /**
     * The default Locale (dates, numbers) follows the app language. A WebView can reset
     * it to the system language, so screens and pages call this again.
     */
    public static void updateAppLanguage(@NonNull Context context) {
        Locale locale = getLocale(PrefUtils.getLanguage());
        if (!locale.equals(Locale.getDefault())) Locale.setDefault(locale);
    }

    @NonNull
    public static Locale getLocale(String language) {
        String[] array = language.split("-");
        try {
            if (array.length > 1) {
                //zh-rCN, zh-rTW", pt-rPT, etc... remove the 'r'
                String country = array[1].replaceFirst("r", "");
                return new Locale.Builder().setLanguage(array[0]).setRegion(country).build();
            }
            return new Locale.Builder().setLanguage(language).build();
        } catch (IllformedLocaleException e) {
            return Locale.getDefault();
        }
    }

    public static boolean isNightMode() {
        String theme = PrefUtils.getTheme();
        return PrefUtils.DARK.equals(theme) || PrefUtils.AMOLED_DARK.equals(theme);
    }

    public static void copyToClipboard(@NonNull Context context, @NonNull String uri) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText(context.getString(R.string.app_name), uri);
        clipboard.setPrimaryClip(clip);
        Toasts.success(AppApplication.get(), context.getString(R.string.success_copied)).show();
    }

    @SuppressWarnings("WeakerAccess")
    public static void showKeyboard(@NonNull View v, @NonNull Context activity) {
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(v, 0);
    }

    public static void showKeyboard(@NonNull View v) {
        showKeyboard(v, v.getContext());
    }

    public static void hideKeyboard(@NonNull View view) {
        InputMethodManager inputManager = (InputMethodManager) view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        inputManager.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }
}
