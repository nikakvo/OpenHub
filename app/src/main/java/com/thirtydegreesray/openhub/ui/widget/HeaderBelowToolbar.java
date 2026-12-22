package com.thirtydegreesray.openhub.ui.widget;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.thirtydegreesray.openhub.R;

/**
 * The block of a tall header (picture, name, numbers) starts right below the toolbar, whatever
 * the status bar height. The toolbar's own position cannot be used: the header moves it below
 * the status bar only after it has been laid out.
 */
public final class HeaderBelowToolbar {

    private HeaderBelowToolbar() {
    }

    public static void keep(@Nullable CollapsingToolbarLayout header, @Nullable Toolbar toolbar,
                            @NonNull View block) {
        if (header == null || toolbar == null) return;
        int gap = header.getResources().getDimensionPixelSize(R.dimen.spacing_small);
        header.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            WindowInsetsCompat window = ViewCompat.getRootWindowInsets(v);
            Insets bars = window == null ? Insets.NONE : window.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            int top = bars.top + toolbar.getHeight() + gap;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) block.getLayoutParams();
            if (toolbar.getHeight() > 0 && params.topMargin != top) {
                params.topMargin = top;
                block.setLayoutParams(params);
            }
        });
    }
}
