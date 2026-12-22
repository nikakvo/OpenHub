package com.thirtydegreesray.openhub.util;

import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.ViewCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.widget.MatrixRainView;
import com.thirtydegreesray.openhub.ui.widget.MatrixTitleDrawable;

/**
 * The Matrix look of the toolbar on every screen (Settings - Menu header = Matrix rain):
 * a black bar with the rain behind the toolbar (and its tabs), a decoding title
 * ({@link MatrixTitleDrawable}) and a black status bar. Screens with a collapsing header
 * (profile, repository, issue, commit) keep their header; only the bar with the menu,
 * Back and ⋮ buttons and the status bar above it become black with the rain. A profile may
 * have the rain in its whole header ({@link ProfileHeader}).
 *
 * Settings, About and Help have the larger look of {@link MatrixScreen} and are skipped.
 * With "Theme color" nothing changes.
 */
public final class MatrixBar {

    private MatrixBar() {
    }

    public static void install(@NonNull AppCompatActivity activity, @NonNull Toolbar toolbar) {
        install(activity, toolbar, null, null);
    }

    /**
     * @param barTitle for a screen with a collapsing header: the text decoded in the black
     *                 bar instead of the header's name (e.g. "My Profile"); null = that name
     * @param block    for a screen with a collapsing header that is black with the rain as a
     *                 whole: its picture and name, which fade out as the header collapses;
     *                 null = only the bar
     */
    public static void install(@NonNull AppCompatActivity activity, @NonNull Toolbar toolbar,
                               @Nullable String barTitle, @Nullable View block) {
        if (!MatrixScreen.isOn(activity) && block == null) return;
        AppBarLayout appBar = findAppBar(toolbar);
        if (appBar == null || appBar.getTag(R.id.matrix_screen_tag) != null) return;
        appBar.setTag(R.id.matrix_screen_tag, Boolean.TRUE);

        EdgeToEdge.setBarColors(activity, Color.BLACK, EdgeToEdge.navigationBarColor(activity));
        MatrixRainView rain = new MatrixRainView(activity);
        rain.setEdgeColumns(0, 0, 0);
        rain.setShade(false);
        toolbar.setBackgroundColor(Color.TRANSPARENT);

        ViewParent parent = toolbar.getParent();
        if (parent instanceof CollapsingToolbarLayout) {
            CollapsingToolbarLayout header = (CollapsingToolbarLayout) parent;
            // over the header image, under the toolbar; from the top of the window, so the
            // status bar is black too; pinned, so it stays with the toolbar
            rain.setFitsSystemWindows(true);
            rain.setFromTop(true);
            rain.setHeader(block == null ? toolbar : header);
            CollapsingToolbarLayout.LayoutParams lp = new CollapsingToolbarLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.setCollapseMode(CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PIN);
            header.addView(rain, header.indexOfChild(block == null ? toolbar : block), lp);
            if (block != null) {
                rain.setShade(true);
                appBar.addOnOffsetChangedListener((bar, offset) -> {
                    int range = bar.getTotalScrollRange();
                    block.setAlpha(range == 0 ? 1f : Math.max(0f, 1f + 1.6f * offset / range));
                });
            }
            // the scrims would cover the rain when the header collapses
            header.setContentScrim(null);
            header.setStatusBarScrim(null);
            // the bar has its own decoding title: the header's name fades out as it
            // moves up instead of landing on top of it
            header.setCollapsedTitleTextColor(Color.TRANSPARENT);
            // the header collapses down to the bar and stops there (it used to scroll
            // away completely, which left the bar half under the status bar)
            if (header.getLayoutParams() instanceof AppBarLayout.LayoutParams) {
                AppBarLayout.LayoutParams scroll = (AppBarLayout.LayoutParams) header.getLayoutParams();
                scroll.setScrollFlags(AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL
                        | AppBarLayout.LayoutParams.SCROLL_FLAG_EXIT_UNTIL_COLLAPSED);
                header.setLayoutParams(scroll);
            }
            MatrixTitleDrawable.attach(toolbar,
                    () -> barTitle != null ? barTitle : header.getTitle());
            return;
        }

        // behind the whole screen, it paints only behind the app bar
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View root = content.getChildCount() > 0 ? content.getChildAt(0) : null;
        content.addView(rain, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rain.setHeader(appBar);
        appBar.setBackgroundColor(Color.TRANSPARENT);
        appBar.setStateListAnimator(null);
        ViewCompat.setElevation(appBar, 0f);
        if (root instanceof DrawerLayout) {
            // the start screen draws its own status bar
            ((DrawerLayout) root).setStatusBarBackgroundColor(Color.BLACK);
        }
        MatrixTitleDrawable.attach(toolbar);
    }

    /** Decodes the toolbar title again (the screen came back to the front). */
    public static void restart(@Nullable Toolbar toolbar) {
        MatrixTitleDrawable.restart(toolbar);
    }

    @Nullable
    private static AppBarLayout findAppBar(@NonNull View view) {
        ViewParent p = view.getParent();
        while (p instanceof View) {
            if (p instanceof AppBarLayout) return (AppBarLayout) p;
            p = p.getParent();
        }
        return null;
    }
}
