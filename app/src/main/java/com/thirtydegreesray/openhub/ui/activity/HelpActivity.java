package com.thirtydegreesray.openhub.ui.activity;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.webview.CodeWebView;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUpdater;
import com.thirtydegreesray.openhub.util.GitHubLinkOwner;
import com.thirtydegreesray.openhub.util.MatrixColor;
import com.thirtydegreesray.openhub.util.MatrixScreen;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The in-app help: assets/help.html in the colors of the chosen theme and accent.
 * Works offline; links to github.com open in the app, other links in the browser.
 */
public class HelpActivity extends BaseActivity {

    public static void show(@NonNull Context context) {
        context.startActivity(new Intent(context, HelpActivity.class));
    }

    private WebView web;

    @Override
    protected int getContentView() {
        return R.layout.activity_help;
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.help));
        ViewGroup root = findViewById(R.id.help_root);
        if (root != null) {
            MatrixScreen.apply(this, root, getString(R.string.matrix_help_title),
                    getString(R.string.matrix_help_subtitle, AppUpdater.currentVersion()));
        }
        String html;
        try {
            html = read("help.html");
        } catch (IOException e) {
            finish();
            return;
        }
        String[] palette = palette();
        html = html.replace("{{THEME_VARS}}", ":root { " + palette[0] + " }")
                .replace("{{VERSION}}", AppUpdater.currentVersion())
                .replace("{{MATRIX}}", MatrixScreen.isDark(this) ? "matrix" : "");
        web.setBackgroundColor(Color.parseColor(palette[1]));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (OPEN_LINKS_ACTION.equals(uri.toString())) {
                    openLinkSettings();
                    return true;
                }
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    AppOpener.launchUrl(HelpActivity.this, uri);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Android closed the page's renderer: close Help instead of the whole app
                CodeWebView.renderGone(view);
                finish();
                return true;
            }
        });
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null);
    }

    /** A link in the help that opens the "Open by default" page that helps now (GitHubLinkOwner). */
    private static final String OPEN_LINKS_ACTION = "openhub-action:open-links";

    private void openLinkSettings() {
        GitHubLinkOwner.openSettings(this);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    @NonNull
    private static String hex(@ColorInt int color) {
        return String.format(Locale.ROOT, "#%06X", MatrixColor.rgb(color));
    }

    @NonNull
    private static String rgba(@ColorInt int color, @NonNull String alpha) {
        return "rgba(" + Color.red(color) + "," + Color.green(color) + "," + Color.blue(color) + "," + alpha + ")";
    }

    /** CSS variables for the current theme, and the page background. */
    @NonNull
    private String[] palette() {
        String accent = hex(ViewUtils.getAccentColor(this));
        String theme = PrefUtils.getTheme();
        String bg;
        String vars;
        if (MatrixScreen.isDark(this)) {
            // the almost black of the side menu, cards with a faint tint of the Matrix color
            int bright = MatrixColor.get(this, R.attr.mx_bright);
            int card = MatrixColor.get(this, R.attr.mx_card);
            bg = hex(MatrixScreen.background(this));
            vars = "--bg:" + bg + "; --surface:" + hex(card)
                    + "; --surface2:" + hex(MatrixColor.get(this, R.attr.mx_primary))
                    + "; --border:" + hex(ColorUtils.blendARGB(card, bright, 0.08f))
                    + "; --border2:" + hex(ColorUtils.blendARGB(card, bright, 0.14f))
                    + "; --text:#D7DCE1; --dim:#8A9690; --hi:#FFFFFF; --matrix:" + hex(bright)
                    + "; --mx-text:" + hex(MatrixColor.get(this, R.attr.mx_text))
                    + "; --mx-second:" + hex(MatrixColor.get(this, R.attr.mx_secondary))
                    + "; --mx-edge:" + rgba(bright, "0.4") + "; --mx-soft:" + rgba(bright, "0.25")
                    + "; --mx-glow:" + rgba(bright, "0.12") + ";";
        } else if (PrefUtils.AMOLED_DARK.equals(theme)) {
            bg = "#000000";
            vars = "--bg:#000000; --surface:#0D0F12; --surface2:#08090B; --border:#22262C; --border2:#30353C;"
                    + " --text:#D7DCE1; --dim:#8B949E; --hi:#FFFFFF;";
        } else if (PrefUtils.DARK.equals(theme)) {
            bg = "#22252A";
            vars = "--bg:#22252A; --surface:#2D3035; --surface2:#26282C; --border:#3A3F46; --border2:#4A5058;"
                    + " --text:#D7DCE1; --dim:#8B949E; --hi:#FFFFFF;";
        } else {
            bg = "#F6F8FA";
            vars = "--bg:#F6F8FA; --surface:#FFFFFF; --surface2:#F3F4F6; --border:#E1E4E8; --border2:#D0D7DE;"
                    + " --text:#24292F; --dim:#57606A; --hi:#000000;"
                    + " --green:#1A7F37; --purple:#8250DF; --red:#CF222E; --amber:#9A6700; --grey:#6E7781;"
                    + " --blue:#0969DA;";
        }
        return new String[]{vars + " --acc:" + accent + ";", bg};
    }

    @NonNull
    private String read(@NonNull String asset) throws IOException {
        try (InputStream in = getAssets().open(asset)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        web = root.findViewById(R.id.help_web);
    }
}
