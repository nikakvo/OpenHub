package com.thirtydegreesray.openhub.ui.fragment;

import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.service.InboxTileService;
import com.thirtydegreesray.openhub.service.InboxWidget;
import com.thirtydegreesray.openhub.ui.widget.LookPreview;
import com.thirtydegreesray.openhub.ui.widget.SavedRepliesDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.SettingsCards;
import com.thirtydegreesray.openhub.ui.widget.colorChooser.ColorChooserPreference;
import com.thirtydegreesray.openhub.util.AppIcons;
import com.thirtydegreesray.openhub.util.AppUpdater;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.DrawerHeader;
import com.thirtydegreesray.openhub.util.DrawerIcons;
import com.thirtydegreesray.openhub.util.GitHubLinkOwner;
import com.thirtydegreesray.openhub.util.GitHubNotifier;
import com.thirtydegreesray.openhub.util.InboxSurfaces;
import com.thirtydegreesray.openhub.util.InsightsHistory;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.MatrixColor;
import com.thirtydegreesray.openhub.util.MatrixScreen;
import com.thirtydegreesray.openhub.util.MenuCounts;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.ProfileHeader;
import com.thirtydegreesray.openhub.util.ReleaseWatcher;
import com.thirtydegreesray.openhub.util.RepoActivityNotifier;
import com.thirtydegreesray.openhub.util.SavedReplies;
import com.thirtydegreesray.openhub.util.Toasts;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Created on 2017/8/3.
 *
 * @author ThirtyDegreesRay
 */

public class SettingsFragment extends PreferenceFragmentCompat
        implements Preference.OnPreferenceChangeListener,
        Preference.OnPreferenceClickListener,
        ColorChooserPreference.ColorChooserCallback {

    @Override
    public void onColorChanged(@ColorInt int oriColor, @ColorInt int selectedColor) {
        recreateMain();
    }

    public interface SettingsCallBack {
        void onLogout();

        void onRecreate();
    }

    private SettingsCallBack callBack;

    private List<String> idList ;
    private List<String> nameList ;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        callBack = (SettingsCallBack) context;
        idList = Arrays.asList(getResources().getStringArray(R.array.start_pages_id));
        nameList = Arrays.asList(getResources().getStringArray(R.array.start_pages_name));
    }

    @Override
    public void onDetach() {
        super.onDetach();
        callBack = null;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.settings);
        styleScreen();
        findPreference(PrefUtils.THEME).setOnPreferenceClickListener(this);
        findPreference(PrefUtils.START_PAGE).setOnPreferenceClickListener(this);
        findPreference(WATCHED_RELEASES).setOnPreferenceClickListener(this);
        findPreference(RELEASE_CHECK_INTERVAL).setOnPreferenceClickListener(this);
        findPreference(AppUpdater.PREF_CHECK_NOW).setOnPreferenceClickListener(this);
        findPreference(OPEN_LINKS).setOnPreferenceClickListener(this);
        findPreference(DrawerIcons.PREF).setOnPreferenceClickListener(this);
        updateMenuIconsSummary();
        findPreference(DrawerHeader.PREF).setOnPreferenceClickListener(this);
        updateMenuHeaderSummary();
        findPreference(Look.PREF).setOnPreferenceClickListener(this);
        findPreference(ProfileHeader.PREF).setOnPreferenceClickListener(this);
        updateLookSummaries();
        findPreference(AppIcons.PREF).setOnPreferenceClickListener(this);
        updateAppIconSummary();
        findPreference(SAVED_REPLIES).setOnPreferenceClickListener(this);
        findPreference(ADD_WIDGET).setOnPreferenceClickListener(this);
        findPreference(ADD_TILE).setOnPreferenceClickListener(this);
        findPreference(CLEAR_CACHE).setOnPreferenceClickListener(this);
        findPreference(GitHubNotifier.PREF_ENABLED).setOnPreferenceChangeListener(this);
        findPreference(GitHubNotifier.PREF_INTERVAL).setOnPreferenceClickListener(this);
        findPreference(RepoActivityNotifier.PREF_ENABLED).setOnPreferenceChangeListener(this);
        findPreference(RepoActivityNotifier.PREF_INTERVAL).setOnPreferenceClickListener(this);
        updateNotificationIntervals();
        findPreference(InsightsHistory.PREF_KEEP).setOnPreferenceChangeListener(this);
        findPreference(InsightsHistory.PREF_DAILY).setOnPreferenceChangeListener(this);
        findPreference(InsightsHistory.PREF_DELETE).setOnPreferenceClickListener(this);
        findPreference(AppUpdater.PREF_CHECK_NOW).setSummary(
                getString(R.string.update_check_now_summary, AppUpdater.currentVersion()));
        updateWatchedReleasesSummary();
        findPreference(PrefUtils.START_PAGE).setSummary(nameList.get(getStartPageIndex()));
        ((ColorChooserPreference) findPreference(PrefUtils.ACCENT_COLOR))
                .setColorChooserCallback(this);
        ((ColorChooserPreference) findPreference(MatrixColor.PREF)).setColorChooserCallback(this);
        ((ColorChooserPreference) findPreference(MatrixColor.RAIN)).setColorChooserCallback(this);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (Look.isClassic(requireContext())) return;
        setDivider(null);
        getListView().addItemDecoration(new SettingsCards(requireContext()));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        boolean inbox = GitHubNotifier.PREF_ENABLED.equals(preference.getKey());
        boolean repoActivity = RepoActivityNotifier.PREF_ENABLED.equals(preference.getKey());
        if ((inbox || repoActivity) && getContext() != null) {
            boolean enabled = Boolean.TRUE.equals(newValue);
            // the switch's value is saved after this returns; schedule once it is
            preference.getPreferenceManager().getSharedPreferences().edit()
                    .putBoolean(preference.getKey(), enabled).apply();
            if (inbox) GitHubNotifier.onEnabledChanged(getContext(), enabled);
            else RepoActivityNotifier.onEnabledChanged(getContext(), enabled);
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && getActivity() != null
                    && androidx.core.content.ContextCompat.checkSelfPermission(getContext(),
                    android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(getActivity(),
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 0);
            }
        } else if (getContext() != null && (InsightsHistory.PREF_KEEP.equals(preference.getKey())
                || InsightsHistory.PREF_DAILY.equals(preference.getKey()))) {
            preference.getPreferenceManager().getSharedPreferences().edit()
                    .putBoolean(preference.getKey(), Boolean.TRUE.equals(newValue)).apply();
            InsightsHistory.schedule(getContext());
        }
        return true;
    }

    private void updateNotificationIntervals() {
        if (getContext() == null) return;
        updateInterval(GitHubNotifier.PREF_INTERVAL, GitHubNotifier.getIntervalMinutes(getContext()));
        updateInterval(RepoActivityNotifier.PREF_INTERVAL, RepoActivityNotifier.getIntervalMinutes(getContext()));
    }

    private void updateInterval(String key, int minutes) {
        Preference interval = findPreference(key);
        if (interval != null) {
            interval.setSummary(getString(R.string.github_notifications_interval_summary,
                    GitHubNotifier.formatInterval(minutes)));
        }
    }

    private void showNotificationIntervalChooser(@androidx.annotation.StringRes int title, int current,
                                                 java.util.function.IntConsumer save) {
        if (getContext() == null) return;
        int[] presets = GitHubNotifier.PRESET_MINUTES;
        String[] items = new String[presets.length];
        int checked = -1;
        for (int i = 0; i < presets.length; i++) {
            items[i] = GitHubNotifier.formatInterval(presets[i]);
            if (presets[i] == current) checked = i;
        }
        new ScreenDialog.Builder(getContext())
                .setTitle(title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    save.accept(presets[which]);
                    updateNotificationIntervals();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        switch (preference.getKey()) {
            case PrefUtils.THEME:
                showThemeChooser();
                return true;
            case PrefUtils.LOGOUT:
                logout();
                return true;
            case PrefUtils.START_PAGE:
                showChooseStartPageDialog();
                return true;
            case WATCHED_RELEASES:
                showWatchedReleases();
                return true;
            case RELEASE_CHECK_INTERVAL:
                showReleaseIntervalChooser();
                return true;
            case AppUpdater.PREF_CHECK_NOW:
                if (getActivity() != null) AppUpdater.check(getActivity(), true);
                return true;
            case OPEN_LINKS:
                openLinkSettings();
                return true;
            case DrawerIcons.PREF:
                showMenuIconsChooser();
                return true;
            case DrawerHeader.PREF:
                showMenuHeaderChooser();
                return true;
            case Look.PREF:
                showLookChooser();
                return true;
            case ProfileHeader.PREF:
                showProfileHeaderChooser();
                return true;
            case AppIcons.PREF:
                showAppIconChooser();
                return true;
            case GitHubNotifier.PREF_INTERVAL:
                showNotificationIntervalChooser(R.string.github_notifications_interval,
                        GitHubNotifier.getIntervalMinutes(getContext()),
                        minutes -> GitHubNotifier.setIntervalMinutes(getContext(), minutes));
                return true;
            case RepoActivityNotifier.PREF_INTERVAL:
                showNotificationIntervalChooser(R.string.repo_activity_interval,
                        RepoActivityNotifier.getIntervalMinutes(getContext()),
                        minutes -> RepoActivityNotifier.setIntervalMinutes(getContext(), minutes));
                return true;
            case SAVED_REPLIES:
                if (getContext() != null) SavedRepliesDialog.manage(getContext(), this::updateSavedRepliesSummary);
                return true;
            case ADD_WIDGET:
                addWidget();
                return true;
            case ADD_TILE:
                addTile();
                return true;
            case CLEAR_CACHE:
                confirmClearCache();
                return true;
            case InsightsHistory.PREF_DELETE:
                confirmDeleteInsights();
                return true;
        }
        return false;
    }

    private static final String SAVED_REPLIES = "savedReplies";

    private void updateSavedRepliesSummary() {
        Preference pref = findPreference(SAVED_REPLIES);
        if (pref == null || getContext() == null) return;
        int count = SavedReplies.load(getContext()).size();
        pref.setSummary(count == 0 ? getString(R.string.saved_replies_summary)
                : getResources().getQuantityString(R.plurals.saved_replies_count, count, count));
    }

    private static final String ADD_WIDGET = "addWidget";
    private static final String ADD_TILE = "addTile";

    /** The launcher asks where the widget goes; one that cannot be asked gets an explanation. */
    private void addWidget() {
        Context context = getContext();
        if (context == null) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        boolean asked = manager != null && manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(new ComponentName(context, InboxWidget.class), null,
                InboxWidget.pinnedIntent(context));
        if (!asked) showHowTo(R.string.inbox_widget_name, R.string.inbox_widget_how);
    }

    /** Android 13 and newer add the tile after a question; before, it is done in the panel. */
    private void addTile() {
        Context context = getContext();
        if (context == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            StatusBarManager manager = context.getSystemService(StatusBarManager.class);
            if (manager != null) {
                manager.requestAddTileService(new ComponentName(context, InboxTileService.class),
                        getString(R.string.inbox_tile_label),
                        Icon.createWithResource(context, R.drawable.ic_notification_logo),
                        context.getMainExecutor(), result -> {
                            if (!isAdded()) return;
                            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                Toasts.info(context, getString(R.string.inbox_tile_already)).show();
                            } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                    && result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                                showHowTo(R.string.inbox_tile_name, R.string.inbox_tile_how);
                            }
                        });
                return;
            }
        }
        showHowTo(R.string.inbox_tile_name, R.string.inbox_tile_how);
    }

    private void showHowTo(@androidx.annotation.StringRes int title, @androidx.annotation.StringRes int text) {
        if (getContext() == null) return;
        new ScreenDialog.Builder(getContext()).setTitle(title).setMessage(text)
                .setPositiveButton(R.string.ok, null).show();
    }

    @Nullable
    private static String accountLogin() {
        AuthUser user = AppData.INSTANCE.getAuthUser();
        return user == null ? null : user.getLoginId();
    }

    /** How many repositories have an Insights history; none, nothing to delete. */
    private void updateInsightsSummary() {
        Preference pref = findPreference(InsightsHistory.PREF_DELETE);
        String login = accountLogin();
        if (pref == null || getContext() == null) return;
        pref.setEnabled(false);
        if (login == null) return;
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            int count = InsightsHistory.get(app).repositories(login).size();
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                pref.setEnabled(count > 0);
                pref.setSummary(count == 0 ? getString(R.string.insights_delete_none)
                        : getResources().getQuantityString(R.plurals.insights_delete_count, count, count));
            });
        }, "insights-count").start();
    }

    private void confirmDeleteInsights() {
        String login = accountLogin();
        if (getContext() == null || login == null) return;
        Context app = getContext().getApplicationContext();
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.insights_delete)
                .setMessage(R.string.insights_delete_all_message)
                .setPositiveButton(R.string.delete, (dialog, which) -> new Thread(() -> {
                    InsightsHistory.get(app).delete(login);
                    if (getActivity() == null) return;
                    getActivity().runOnUiThread(() -> {
                        if (!isAdded()) return;
                        Toasts.success(app, getString(R.string.insights_deleted), Toast.LENGTH_SHORT).show();
                        updateInsightsSummary();
                    });
                }, "insights-delete").start())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static final String CLEAR_CACHE = "clearCache";
    private String cacheSize = "";

    /** Size of the app's cache folder (HTTP responses, images, temporary files), counted off the main thread. */
    private void updateCacheSummary() {
        final Preference pref = findPreference(CLEAR_CACHE);
        final Context context = getContext();
        if (pref == null || context == null) return;
        pref.setSummary(R.string.clear_cache_counting);
        final java.io.File dir = context.getCacheDir();
        new Thread(() -> {
            final long bytes = folderSize(dir);
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                cacheSize = com.thirtydegreesray.openhub.util.StringUtils.getSizeString(bytes);
                pref.setSummary(getString(R.string.clear_cache_summary, cacheSize));
            });
        }, "cache-size").start();
    }

    private static long folderSize(@androidx.annotation.Nullable java.io.File file) {
        if (file == null || !file.exists()) return 0;
        if (file.isFile()) return file.length();
        long total = 0;
        java.io.File[] children = file.listFiles();
        if (children != null) for (java.io.File child : children) total += folderSize(child);
        return total;
    }

    private void confirmClearCache() {
        if (getContext() == null) return;
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.clear_cache)
                .setMessage(getString(R.string.clear_cache_message, cacheSize))
                .setPositiveButton(R.string.clear_cache_bn, (dialog, which) -> clearCache())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * The HTTP cache (through OkHttp, which owns its files), Glide's memory and disk caches
     * and the temporary files (unpacked artifacts). The database and the settings are not
     * in the cache folder.
     */
    private void clearCache() {
        final Context context = getContext();
        if (context == null) return;
        final Context app = context.getApplicationContext();
        com.bumptech.glide.Glide.get(app).clearMemory();
        // the web views keep their own HTTP cache in cacheDir/WebView (shared by all of them)
        com.thirtydegreesray.openhub.util.WebViewCache.clear(context);
        new Thread(() -> {
            com.thirtydegreesray.openhub.http.core.AppRetrofit.INSTANCE.clearCache();
            com.bumptech.glide.Glide.get(app).clearDiskCache();
            com.thirtydegreesray.openhub.util.ArtifactFiles.deleteTree(
                    new java.io.File(app.getCacheDir(), "artifacts"));
            // the web views delete their files in the background: count after they are done
            waitUntilSettled(com.thirtydegreesray.openhub.util.WebViewCache.dir(app));
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                Toasts.success(app, getString(R.string.clear_cache_done), Toast.LENGTH_SHORT).show();
                updateCacheSummary();
            });
        }, "cache-clear").start();
    }

    /** Waits (at most 3 s) until the size of a folder stops changing. */
    private static void waitUntilSettled(java.io.File dir) {
        long last = -1;
        for (int i = 0; i < 30; i++) {
            long now = folderSize(dir);
            if (now == last) return;
            last = now;
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static final String OPEN_LINKS = "openGitHubLinks";

    @Override
    public void onResume() {
        super.onResume();
        updateOpenLinksSummary();
        updateCacheSummary();
        updateInsightsSummary();
        updateSavedRepliesSummary();
    }

    /**
     * Since Android 12 an app only opens web links of sites it owns, unless the user allows it
     * under "Open by default"; an app with github.com verified (the official GitHub app) wins
     * over that. The summary says which app really opens the links ({@link GitHubLinkOwner}).
     */
    private void updateOpenLinksSummary() {
        Preference pref = findPreference(OPEN_LINKS);
        if (pref == null || getContext() == null) return;
        pref.setSummary(GitHubLinkOwner.summary(getContext()));
    }

    private void openLinkSettings() {
        if (getContext() == null) return;
        GitHubLinkOwner.show(getContext());
    }

    private static final String WATCHED_RELEASES = "watchedReleases";
    private static final String RELEASE_CHECK_INTERVAL = "releaseCheckInterval";

    private void updateWatchedReleasesSummary() {
        int count = ReleaseWatcher.getWatched(getContext()).size();
        String interval = ReleaseWatcher.formatInterval(ReleaseWatcher.getIntervalMinutes(getContext()));
        findPreference(WATCHED_RELEASES).setSummary(count == 0
                ? getString(R.string.watched_releases_summary_none)
                : getString(R.string.watched_releases_summary, count, interval));
        findPreference(RELEASE_CHECK_INTERVAL).setSummary(interval);
    }

    /** Presets 1 h ... 1 day plus Custom (minutes, 15 .. 10080). */
    private void showReleaseIntervalChooser() {
        final int[] presets = ReleaseWatcher.PRESET_MINUTES;
        int current = ReleaseWatcher.getIntervalMinutes(getContext());
        String[] items = new String[presets.length + 1];
        int checked = presets.length;
        for (int i = 0; i < presets.length; i++) {
            items[i] = ReleaseWatcher.formatInterval(presets[i]);
            if (presets[i] == current) checked = i;
        }
        items[presets.length] = checked == presets.length
                ? getString(R.string.release_check_custom) + " (" + ReleaseWatcher.formatInterval(current) + ")"
                : getString(R.string.release_check_custom);
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.release_check_interval)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which < presets.length) {
                        applyReleaseInterval(presets[which]);
                    } else {
                        showCustomReleaseInterval();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showCustomReleaseInterval() {
        final EditText input = new com.thirtydegreesray.openhub.ui.widget.OhEditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.release_check_custom_hint);
        input.setText(String.valueOf(ReleaseWatcher.getIntervalMinutes(getContext())));
        input.setSelectAllOnFocus(true);
        FrameLayout container = new FrameLayout(getContext());
        int padding = getResources().getDimensionPixelSize(R.dimen.spacing_x_large);
        container.setPadding(padding, padding / 2, padding, 0);
        container.addView(input);
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.release_check_interval)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.done, (dialog, which) -> {
                    try {
                        applyReleaseInterval(Integer.parseInt(input.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {
                    }
                })
                .show();
    }

    private void applyReleaseInterval(int minutes) {
        ReleaseWatcher.setIntervalMinutes(getContext(), minutes);
        updateWatchedReleasesSummary();
        Toasts.success(getContext(), getString(R.string.release_check_interval_set,
                ReleaseWatcher.formatInterval(ReleaseWatcher.getIntervalMinutes(getContext())))).show();
    }

    /** Watched repositories with checkboxes: unchecking one stops its notifications. */
    private void showWatchedReleases() {
        final List<String> repos = ReleaseWatcher.getWatched(getContext());
        if (repos.isEmpty()) {
            Toasts.info(getContext(), getString(R.string.watched_releases_summary_none)).show();
            return;
        }
        final String[] items = repos.toArray(new String[0]);
        final boolean[] checked = new boolean[items.length];
        java.util.Arrays.fill(checked, true);
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.watched_releases)
                .setMultiChoiceItems(items, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNeutralButton(R.string.check_now, (dialog, which) -> {
                    applyWatched(items, checked);
                    ReleaseWatcher.checkNow(getContext());
                })
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.done, (dialog, which) -> applyWatched(items, checked))
                .show();
    }

    private void applyWatched(String[] items, boolean[] checked) {
        for (int i = 0; i < items.length; i++) {
            if (!checked[i]) ReleaseWatcher.setWatched(getContext(), items[i], false);
        }
        updateWatchedReleasesSummary();
    }

    private void showThemeChooser() {
        final List<String> valueList
                = Arrays.asList(getResources().getStringArray(R.array.theme_array));
        String theme = PrefUtils.getTheme();
        int selectIndex = valueList.indexOf(theme);
        new ScreenDialog.Builder(getContext())
                .setCancelable(true)
                .setTitle(R.string.choose_theme)
                .setSingleChoiceItems(R.array.theme_array, selectIndex, (dialog1, which) -> {
                    dialog1.dismiss();
                    PrefUtils.set(PrefUtils.THEME, valueList.get(which));
                    recreateMain();
                })
                .show();
    }

    private void updateMenuIconsSummary() {
        Preference pref = findPreference(DrawerIcons.PREF);
        if (pref != null && getContext() != null) {
            pref.setSummary(DrawerIcons.label(DrawerIcons.getStyle(getContext())));
        }
    }

    private void showMenuIconsChooser() {
        if (getContext() == null) return;
        String current = DrawerIcons.getStyle(getContext());
        String[] items = new String[DrawerIcons.STYLES.length];
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            items[i] = getString(DrawerIcons.label(DrawerIcons.STYLES[i]));
            if (DrawerIcons.STYLES[i].equals(current)) checked = i;
        }
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.menu_icons_title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                            .putString(DrawerIcons.PREF, DrawerIcons.STYLES[which]).apply();
                    updateMenuIconsSummary();
                    recreateMain();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void updateMenuHeaderSummary() {
        Preference pref = findPreference(DrawerHeader.PREF);
        if (pref != null && getContext() != null) {
            pref.setSummary(DrawerHeader.label(DrawerHeader.getStyle(getContext())));
        }
    }

    private void showMenuHeaderChooser() {
        if (getContext() == null) return;
        String current = DrawerHeader.getStyle(getContext());
        String[] items = new String[DrawerHeader.STYLES.length];
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            items[i] = getString(DrawerHeader.label(DrawerHeader.STYLES[i]));
            if (DrawerHeader.STYLES[i].equals(current)) checked = i;
        }
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.menu_header_title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                            .putString(DrawerHeader.PREF, DrawerHeader.STYLES[which]).apply();
                    updateMenuHeaderSummary();
                    recreateMain();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void updateLookSummaries() {
        Context context = getContext();
        if (context == null) return;
        String look = Look.choice(context);
        findPreference(Look.PREF).setSummary(Look.AUTOMATIC.equals(look)
                ? getString(R.string.list_style_now, getString(Look.label(Look.current(context))))
                : getString(Look.label(look)));
        findPreference(ProfileHeader.PREF).setSummary(ProfileHeader.label(ProfileHeader.choice(context)));
        // only the colors that do something
        findPreference(PrefUtils.ACCENT_COLOR).setVisible(!Look.hasOwnAccent(context));
        findPreference(MatrixColor.PREF).setVisible(MatrixColor.isUsed(context));
        findPreference(MatrixColor.RAIN).setVisible(MatrixColor.hasRain(context));
    }

    /** The list styles with a small picture of each. */
    private void showLookChooser() {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new ScreenDialog.Builder(getContext())
                .setTitle(R.string.list_style_title)
                .setNegativeButton(R.string.cancel, null);
        Context context = builder.getContext(); // the colors of the dialog
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(rows);
        AlertDialog dialog = builder.setView(scroll).create();
        String chosen = Look.choice(getContext());
        for (String look : Look.STYLES) {
            LinearLayout row = (LinearLayout) LayoutInflater.from(context)
                    .inflate(R.layout.layout_item_look, rows, false);
            ((RadioButton) row.findViewById(R.id.look_radio)).setChecked(look.equals(chosen));
            ((TextView) row.findViewById(R.id.look_title)).setText(Look.label(look));
            ((TextView) row.findViewById(R.id.look_description)).setText(Look.description(look));
            row.addView(new LookPreview(context, look));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (!look.equals(chosen)) saveLook(Look.PREF, look);
            });
            rows.addView(row);
        }
        dialog.show();
    }

    private void showProfileHeaderChooser() {
        if (getContext() == null) return;
        String current = ProfileHeader.choice(getContext());
        String[] items = new String[ProfileHeader.STYLES.length];
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            items[i] = getString(ProfileHeader.label(ProfileHeader.STYLES[i]));
            if (ProfileHeader.STYLES[i].equals(current)) checked = i;
        }
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.profile_header_title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    saveLook(ProfileHeader.PREF, ProfileHeader.STYLES[which]);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void saveLook(@NonNull String key, @NonNull String value) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                .putString(key, value).apply();
        updateLookSummaries();
        recreateMain();
    }

    private void updateAppIconSummary() {
        Preference pref = findPreference(AppIcons.PREF);
        if (pref != null && getContext() != null) {
            pref.setSummary(AppIcons.label(AppIcons.current(getContext())));
        }
    }

    private void showAppIconChooser() {
        if (getContext() == null) return;
        String current = AppIcons.current(getContext());
        String[] items = new String[AppIcons.ICONS.length];
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            items[i] = getString(AppIcons.label(AppIcons.ICONS[i]));
            if (AppIcons.ICONS[i].equals(current)) checked = i;
        }
        new ScreenDialog.Builder(getContext())
                .setTitle(R.string.app_icon_title)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (AppIcons.ICONS[which].equals(current)) return;
                    AppIcons.set(getContext(), AppIcons.ICONS[which]);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && getActivity() != null) {
                        AppIcons.showOnStartScreen(getActivity());
                    }
                    updateAppIconSummary();
                    Toast.makeText(getContext(), R.string.app_icon_changed, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Icon colors of the settings: bright on dark themes, deeper on light ones (like the side menu). */
    private static final Map<String, int[]> ICON_COLORS = new HashMap<>();

    static {
        icon(PrefUtils.THEME, 0xFFA371F7, 0xFF8250DF);
        icon(PrefUtils.ACCENT_COLOR, 0xFF58A6FF, 0xFF0969DA);
        icon(MatrixColor.PREF, 0xFF56D4DD, 0xFF1B7C83);
        icon(MatrixColor.RAIN, 0xFF3FB950, 0xFF1A7F37);
        icon(DrawerIcons.PREF, 0xFFE3B341, 0xFF9A6700);
        icon(DrawerHeader.PREF, 0xFF3FB950, 0xFF1A7F37);
        icon(MenuCounts.PREF, 0xFFF0883E, 0xFFBC4C00);
        icon(Look.PREF, 0xFF56D4DD, 0xFF1B7C83);
        icon(ProfileHeader.PREF, 0xFF58A6FF, 0xFF0969DA);
        icon(AppIcons.PREF, 0xFFDB61A2, 0xFFBF3989);
        icon(PrefUtils.START_PAGE, 0xFFE3B341, 0xFF9A6700);
        icon("customTabsEnable", 0xFF79C0FF, 0xFF0969DA);
        icon(OPEN_LINKS, 0xFF79C0FF, 0xFF0969DA);
        icon(SAVED_REPLIES, 0xFFE3B341, 0xFF9A6700);
        icon("systemDownloader", 0xFF79C0FF, 0xFF0969DA);
        icon(WATCHED_RELEASES, 0xFF3FB950, 0xFF1A7F37);
        icon(RELEASE_CHECK_INTERVAL, 0xFF3FB950, 0xFF1A7F37);
        icon(GitHubNotifier.PREF_ENABLED, 0xFFF0883E, 0xFFBC4C00);
        icon(GitHubNotifier.PREF_INTERVAL, 0xFFF0883E, 0xFFBC4C00);
        icon(RepoActivityNotifier.PREF_ENABLED, 0xFFA371F7, 0xFF8250DF);
        icon(RepoActivityNotifier.PREF_INTERVAL, 0xFFA371F7, 0xFF8250DF);
        icon(ADD_WIDGET, 0xFF79C0FF, 0xFF0969DA);
        icon(ADD_TILE, 0xFF79C0FF, 0xFF0969DA);
        icon("cacheFirstEnable", 0xFF56D4DD, 0xFF1B7C83);
        icon("disableLoadingImage", 0xFF56D4DD, 0xFF1B7C83);
        icon(CLEAR_CACHE, 0xFF56D4DD, 0xFF1B7C83);
        icon(InsightsHistory.PREF_KEEP, 0xFF3FB950, 0xFF1A7F37);
        icon(InsightsHistory.PREF_DAILY, 0xFF3FB950, 0xFF1A7F37);
        icon(InsightsHistory.PREF_DELETE, 0xFF3FB950, 0xFF1A7F37);
        icon("checkUpdates", 0xFF58A6FF, 0xFF0969DA);
        icon(AppUpdater.PREF_CHECK_NOW, 0xFF58A6FF, 0xFF0969DA);
    }

    private static void icon(String key, int dark, int light) {
        ICON_COLORS.put(key, new int[]{dark, light});
    }

    /**
     * Colored icons (they follow Settings - Menu icons) and, on a Matrix screen with a dark
     * theme, group titles like "> APPEARANCE" in the Matrix color.
     */
    private void styleScreen() {
        if (getContext() == null) return;
        PreferenceScreen screen = getPreferenceScreen();
        boolean matrix = MatrixScreen.isDark(getContext());
        boolean cards = !Look.isClassic(getContext());
        boolean colored = !DrawerIcons.STYLE_PLAIN.equals(DrawerIcons.getStyle(getContext()));
        boolean night = AppUtils.isNightMode();
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference pref = screen.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                PreferenceCategory group = (PreferenceCategory) pref;
                if (matrix) {
                    group.setLayoutResource(R.layout.preference_category_matrix);
                    group.setTitle("> " + String.valueOf(group.getTitle()).toUpperCase(Locale.ROOT));
                } else if (cards) {
                    group.setLayoutResource(R.layout.preference_category_look);
                }
                for (int j = 0; j < group.getPreferenceCount(); j++) {
                    tintIcon(group.getPreference(j), colored, night);
                }
            } else {
                tintIcon(pref, colored, night);
            }
        }
    }

    private static void tintIcon(Preference pref, boolean colored, boolean night) {
        int[] colors = ICON_COLORS.get(pref.getKey());
        Drawable icon = pref.getIcon();
        if (!colored || colors == null || icon == null) return;
        icon = icon.mutate();
        icon.setTint(night ? colors[0] : colors[1]);
        pref.setIcon(icon);
    }

    private void recreateMain() {
        // the widget is light or dark like the app
        if (getContext() != null) InboxSurfaces.redraw(getContext());
        callBack.onRecreate();
    }

    private void logout() {
        new ScreenDialog.Builder(getContext())
                .setCancelable(true)
                .setTitle(R.string.warning_dialog_tile)
                .setMessage(R.string.logout_warning)
                .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                .setPositiveButton(R.string.logout, (dialog, which) -> {
                    callBack.onLogout();
                    dialog.dismiss();
                })
                .show();
    }

    private void showChooseStartPageDialog(){
        new ScreenDialog.Builder(getContext())
                .setCancelable(true)
                .setTitle(R.string.start_page)
                .setSingleChoiceItems(R.array.start_pages_name, getStartPageIndex(), (dialog, which) -> {
                    dialog.dismiss();
                    PrefUtils.set(PrefUtils.START_PAGE, idList.get(which));
                    findPreference(PrefUtils.START_PAGE).setSummary(nameList.get(which));
                })
                .setNegativeButton(R.string.cancel, (dialog, which) -> {

                })
                .show();
    }

    private int getStartPageIndex(){
        String startPage = PrefUtils.getStartPage();
        return idList.indexOf(startPage);
    }
}
