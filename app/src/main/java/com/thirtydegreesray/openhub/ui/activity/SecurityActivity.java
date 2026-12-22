package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.ActionsSettingsService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.SecurityService;
import com.thirtydegreesray.openhub.http.SecuritySettingsService;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenPopupMenu;
import com.thirtydegreesray.openhub.ui.widget.TextInputDialog;
import com.thirtydegreesray.openhub.util.ActionsScopes;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.DependabotDetails;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.SealedBox;
import com.thirtydegreesray.openhub.util.SecretNames;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * The Security tab of a repository, like on github.com: Dependabot, code scanning and
 * secret scanning alerts (dismiss, close, reopen; admins can turn the scanners on), and
 * for admins the secrets (Actions, Dependabot, environments) and the variables of GitHub
 * Actions (secret values are sealed on the phone
 * with the repository's public key, as GitHub requires).
 */
public class SecurityActivity extends BaseActivity {

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner,
                                      @NonNull String repo, boolean admin) {
        return new Intent(context, SecurityActivity.class)
                .putExtras(BundleHelper.builder().put("owner", owner).put("repo", repo)
                        .put("admin", admin).build());
    }

    private static final int TAB_DEPENDABOT = 0;
    private static final int TAB_CODE_SCANNING = 1;
    private static final int TAB_SECRET_SCANNING = 2;
    private static final int TAB_SECRETS = 3;
    private static final int TAB_VARIABLES = 4;

    private static final int PER_PAGE = 100;
    private static final int MAX_SECRET_PAGES = 3;
    /** GitHub lists at most 30 variables per page. */
    private static final int VARIABLES_PER_PAGE = 30;
    private static final int MAX_VARIABLE_PAGES = 10;

    private static final int COLOR_CRITICAL = Color.parseColor("#E5534B");
    private static final int COLOR_HIGH = Color.parseColor("#DB6D28");
    private static final int COLOR_MEDIUM = Color.parseColor("#C69026");

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess boolean admin;
    @AutoAccess int tab;
    @AutoAccess boolean showClosed;
    /** Which secrets / variables are shown: see ActionsScopes */
    @AutoAccess String secretScope = ActionsScopes.ACTIONS;
    @AutoAccess String variableScope = ActionsScopes.ACTIONS;

    private TabLayout tabLayout;
    private SwipeRefreshLayout refreshLayout;
    private boolean refreshing;
    private LinearLayout emptyBox;
    private TextView emptyText;
    private Button turnOnBn;
    private LinearLayout itemList;
    private TextView footerText;
    private FloatingActionButton addSecretBn;
    private TextView scopeText;
    @Nullable private TabLayout settingsTabLayout;
    @Nullable private android.content.res.ColorStateList tabTextColors;

    private final CompositeDisposable disposables = new CompositeDisposable();
    @Nullable private Disposable loading;
    private final List<String> secretNames = new ArrayList<>();
    private final List<String> variableNames = new ArrayList<>();

    @Override
    protected int getContentView() {
        return R.layout.activity_security;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.security), owner + "/" + repo);

        // all tabs visible at once: the alerts in the first row, Secrets and Variables
        // (admins) in a second row below it
        tabLayout.setVisibility(View.VISIBLE);
        // with a big font they scroll instead of breaking in the middle of a word
        tabLayout.setTabMode(Look.hasBigText(this) ? TabLayout.MODE_SCROLLABLE : TabLayout.MODE_FIXED);
        tabLayout.addTab(tabLayout.newTab().setText(R.string.security_dependabot), false);
        tabLayout.addTab(tabLayout.newTab().setText(R.string.security_code_scanning), false);
        tabLayout.addTab(tabLayout.newTab().setText(R.string.security_secret_scanning), false);
        tabTextColors = tabLayout.getTabTextColors();
        if (admin) {
            ViewGroup appBar = findViewById(R.id.app_bar);
            settingsTabLayout = (TabLayout) LayoutInflater.from(appBar.getContext())
                    .inflate(R.layout.layout_security_settings_tabs, appBar, false);
            appBar.addView(settingsTabLayout);
            settingsTabLayout.addTab(settingsTabLayout.newTab().setText(R.string.security_secrets), false);
            settingsTabLayout.addTab(settingsTabLayout.newTab().setText(R.string.security_variables), false);
        }
        if (tab < 0 || tab > TAB_VARIABLES || (!admin && isSettingsTab(tab))) tab = TAB_DEPENDABOT;
        showSelectedTab();
        tabLayout.addOnTabSelectedListener(rowListener(0));
        if (settingsTabLayout != null) settingsTabLayout.addOnTabSelectedListener(rowListener(TAB_SECRETS));

        refreshLayout.setColorSchemeColors(ViewUtils.getRefreshLayoutColors(this));
        refreshLayout.setOnRefreshListener(() -> { PullRefresh.freshFromNow(); load(); });
        addSecretBn.setOnClickListener(v -> {
            if (tab == TAB_VARIABLES) editVariable(null);
            else editSecret(null);
        });
        scopeText.setOnClickListener(v -> chooseScope());
        load();
    }

    /** Tabs of one row; {@code first} is the screen tab of its first tab. */
    @NonNull
    private TabLayout.OnTabSelectedListener rowListener(int first) {
        return new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                selectTab(first + t.getPosition());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab t) {
                // the tab still marked in the row that is not active
                if (tab != first + t.getPosition()) selectTab(first + t.getPosition());
            }
        };
    }

    private void selectTab(int newTab) {
        if (newTab == tab) return;
        tab = newTab;
        showSelectedTab();
        invalidateOptionsMenu();
        load();
    }

    /** Marks the shown tab; the other row shows no tab as selected. */
    private void showSelectedTab() {
        boolean settings = isSettingsTab(tab);
        markRow(tabLayout, settings ? -1 : tab);
        if (settingsTabLayout != null) markRow(settingsTabLayout, settings ? tab - TAB_SECRETS : -1);
    }

    private void markRow(@NonNull TabLayout row, int position) {
        if (position >= 0) {
            TabLayout.Tab selected = row.getTabAt(position);
            if (selected != null && row.getSelectedTabPosition() != position) selected.select();
            row.setSelectedTabIndicatorColor(ViewUtils.getAccentColor(this));
            row.setSelectedTabIndicatorHeight(Math.round(2 * getResources().getDisplayMetrics().density));
            if (tabTextColors != null) row.setTabTextColors(tabTextColors);
        } else {
            // Material keeps the color of the line when it is transparent: no line instead
            row.setSelectedTabIndicatorHeight(0);
            if (tabTextColors != null) row.setTabTextColors(tabTextColors.getDefaultColor(),
                    tabTextColors.getDefaultColor());
        }
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        if (loading != null) loading.dispose();
        super.onDestroy();
    }

    private SecurityService service() {
        return GitHubApi.service(SecurityService.class);
    }

    private ActionsSettingsService settings() {
        return GitHubApi.service(ActionsSettingsService.class);
    }

    private boolean isSettingsTab(int forTab) {
        return forTab == TAB_SECRETS || forTab == TAB_VARIABLES;
    }

    // ---------------------------------------------------------------------------------
    // Menu
    // ---------------------------------------------------------------------------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, R.string.security_show_closed).setCheckable(true);
        menu.add(0, 2, 1, R.string.open_in_browser);
        if (admin) menu.add(0, 3, 2, R.string.security_settings);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem closed = menu.findItem(1);
        closed.setVisible(!isSettingsTab(tab));
        closed.setChecked(showClosed);
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        switch (item.getItemId()) {
            case 1:
                showClosed = !showClosed;
                item.setChecked(showClosed);
                load();
                return true;
            case 2:
                AppOpener.openInCustomTabsOrBrowser(this, pageUrl());
                return true;
            case 3:
                showSettings();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @NonNull
    private String pageUrl() {
        String base = "https://github.com/" + owner + "/" + repo;
        switch (tab) {
            case TAB_DEPENDABOT:
                return base + "/security/dependabot";
            case TAB_CODE_SCANNING:
                return base + "/security/code-scanning";
            case TAB_SECRET_SCANNING:
                return base + "/security/secret-scanning";
            case TAB_VARIABLES:
                return ActionsScopes.settingsPage(owner, repo, variableScope, true);
            default:
                return ActionsScopes.settingsPage(owner, repo, secretScope, false);
        }
    }

    // ---------------------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------------------

    /** Posted: a SwipeRefreshLayout told before its first layout keeps a stuck circle. */
    private void showRefreshing(boolean on) {
        refreshing = on;
        refreshLayout.post(() -> refreshLayout.setRefreshing(refreshing));
    }

    private void load() {
        if (loading != null) loading.dispose();
        final int shownTab = tab;
        showRefreshing(true);
        if (isSettingsTab(shownTab)) addSecretBn.show();
        else addSecretBn.hide();
        addSecretBn.setContentDescription(getString(shownTab == TAB_VARIABLES
                ? R.string.variables_add : R.string.secrets_add));
        updateScopeText();
        final String shownScope = shownTab == TAB_VARIABLES ? variableScope : secretScope;
        loading = Single.fromCallable(() -> fetch(shownTab, shownScope))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    showRefreshing(false);
                    if (shownTab == tab) render(items);
                }, error -> {
                    showRefreshing(false);
                    if (shownTab == tab) showError(error);
                });
    }

    @NonNull
    private List<JsonObject> fetch(int forTab, @NonNull String scope) throws Exception {
        List<JsonObject> items = new ArrayList<>();
        JsonArray array;
        switch (forTab) {
            case TAB_DEPENDABOT:
                array = GitHubApi.call(service().getDependabotAlerts(owner, repo,
                        showClosed ? "dismissed,fixed,auto_dismissed" : "open", PER_PAGE));
                break;
            case TAB_CODE_SCANNING:
                array = GitHubApi.call(service().getCodeScanningAlerts(owner, repo,
                        showClosed ? "closed" : "open", PER_PAGE));
                break;
            case TAB_SECRET_SCANNING:
                array = GitHubApi.call(service().getSecretScanningAlerts(owner, repo,
                        showClosed ? "resolved" : "open", PER_PAGE));
                break;
            case TAB_VARIABLES:
                return listAll(ActionsScopes.variables(ActionsScopes.base(owner, repo, scope)),
                        "variables", VARIABLES_PER_PAGE, MAX_VARIABLE_PAGES);
            default:
                return listAll(ActionsScopes.secrets(ActionsScopes.base(owner, repo, scope)),
                        "secrets", PER_PAGE, MAX_SECRET_PAGES);
        }
        if (array != null) {
            for (JsonElement element : array) {
                if (element.isJsonObject()) items.add(element.getAsJsonObject());
            }
        }
        return items;
    }

    /** Every page of a list answer {"total_count":n, key:[...]} (up to maxPages). */
    @NonNull
    private List<JsonObject> listAll(@NonNull String url, @NonNull String key, int perPage,
                                     int maxPages) throws Exception {
        List<JsonObject> items = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            JsonObject result = GitHubApi.call(settings().list(url, perPage, page));
            JsonElement list = result == null ? null : result.get(key);
            if (list == null || !list.isJsonArray() || list.getAsJsonArray().size() == 0) break;
            for (JsonElement element : list.getAsJsonArray()) {
                if (element.isJsonObject()) items.add(element.getAsJsonObject());
            }
            if (list.getAsJsonArray().size() < perPage) break;
        }
        return items;
    }

    private void render(@NonNull List<JsonObject> items) {
        itemList.removeAllViews();
        turnOnBn.setVisibility(View.GONE);
        footerText.setVisibility(!isSettingsTab(tab) && items.size() >= PER_PAGE ? View.VISIBLE : View.GONE);
        footerText.setText(R.string.security_first_100);
        if (items.isEmpty()) {
            emptyBox.setVisibility(View.VISIBLE);
            emptyText.setText(isSettingsTab(tab) ? emptySettingsText()
                    : getString(showClosed ? R.string.security_no_closed_alerts : R.string.security_no_open_alerts));
        } else {
            emptyBox.setVisibility(View.GONE);
        }
        if (tab == TAB_VARIABLES) {
            variableNames.clear();
            for (JsonObject variable : items) {
                variableNames.add(Json.str(variable, "name"));
                itemList.addView(variableRow(variable));
            }
            return;
        }
        if (tab == TAB_SECRETS) {
            secretNames.clear();
            for (JsonObject secret : items) {
                secretNames.add(Json.str(secret, "name"));
                itemList.addView(secretRow(secret));
            }
            return;
        }
        for (JsonObject alert : items) itemList.addView(alertRow(alert));
    }

    /** Scanner off, no access or another problem: say which, and offer to turn it on. */
    private void showError(@NonNull Throwable error) {
        itemList.removeAllViews();
        footerText.setVisibility(View.GONE);
        emptyBox.setVisibility(View.VISIBLE);
        turnOnBn.setVisibility(View.GONE);
        String message = ErrorTexts.of(error);
        int code = error instanceof GitHubApi.ApiException ? ((GitHubApi.ApiException) error).code : 0;
        String lower = message.toLowerCase(Locale.ROOT);
        boolean off = (code == 403 || code == 404) && (lower.contains("disabled")
                || lower.contains("not enabled") || lower.contains("no analysis"));
        @StringRes int intro = 0;
        if (off) {
            switch (tab) {
                case TAB_DEPENDABOT:
                    intro = R.string.security_dependabot_off;
                    break;
                case TAB_CODE_SCANNING:
                    // private repositories without Advanced Security cannot turn it on here
                    if (!lower.contains("advanced security")) intro = R.string.security_code_scanning_off;
                    break;
                case TAB_SECRET_SCANNING:
                    intro = R.string.security_secret_scanning_off;
                    break;
            }
        } else if ((code == 403 || code == 404) && isSettingsTab(tab)) {
            intro = R.string.scope_settings_no_access;
        } else if (code == 403 || code == 404) {
            intro = R.string.security_no_access;
        }
        StringBuilder text = new StringBuilder();
        if (intro != 0) {
            text.append(getString(intro));
            if (off && !admin) text.append('\n').append(getString(R.string.security_admin_turns_on));
            text.append("\n\n");
        }
        text.append('(').append(message).append(')');
        emptyText.setText(text);
        if (off && admin && intro != 0) {
            turnOnBn.setText(tab == TAB_CODE_SCANNING ? R.string.security_set_up_codeql : R.string.security_turn_on);
            turnOnBn.setVisibility(View.VISIBLE);
        }
    }

    private void turnOn() {
        final int forTab = tab;
        run(() -> {
            switch (forTab) {
                case TAB_DEPENDABOT:
                    GitHubApi.call(service().enableVulnerabilityAlerts(owner, repo));
                    break;
                case TAB_CODE_SCANNING: {
                    JsonObject body = new JsonObject();
                    body.addProperty("state", "configured");
                    GitHubApi.call(service().updateCodeScanningSetup(owner, repo, GistActivity.json(body)));
                    break;
                }
                default: {
                    JsonObject status = new JsonObject();
                    status.addProperty("status", "enabled");
                    JsonObject analysis = new JsonObject();
                    analysis.add("secret_scanning", status);
                    JsonObject body = new JsonObject();
                    body.add("security_and_analysis", analysis);
                    GitHubApi.call(service().updateRepo(owner, repo, GistActivity.json(body)));
                    break;
                }
            }
            return true;
        }, getString(forTab == TAB_CODE_SCANNING ? R.string.security_codeql_started : R.string.security_turned_on));
    }

    // ---------------------------------------------------------------------------------
    // Alerts
    // ---------------------------------------------------------------------------------

    @NonNull
    private View alertRow(@NonNull JsonObject alert) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_item_alert, itemList, false);
        TextView severityView = row.findViewById(R.id.alert_severity);
        String severity = severity(alert);
        if (severity.isEmpty()) {
            severityView.setVisibility(View.GONE);
        } else {
            severityView.setText(severity);
            severityView.setTextColor(severityColor(severity));
        }
        ((TextView) row.findViewById(R.id.alert_title)).setText(title(alert));

        List<String> meta = new ArrayList<>();
        meta.add("#" + Json.integer(alert, "number"));
        switch (tab) {
            case TAB_DEPENDABOT:
                meta.add(Json.str(alert, "dependency.package.name")
                        + " (" + Json.str(alert, "dependency.package.ecosystem") + ")");
                addIfSet(meta, Json.str(alert, "dependency.manifest_path"));
                break;
            case TAB_CODE_SCANNING:
                addIfSet(meta, location(alert));
                addIfSet(meta, Json.str(alert, "tool.name"));
                break;
        }
        Date created = Json.date(alert, "created_at");
        if (created != null) meta.add(StringUtils.getNewsTimeStr(this, created));
        String state = stateLabel(alert);
        if (state != null) meta.add(state);
        ((TextView) row.findViewById(R.id.alert_meta)).setText(String.join(" · ", meta));
        row.setOnClickListener(v -> showAlert(alert));
        return row;
    }

    private static void addIfSet(@NonNull List<String> list, @Nullable String value) {
        if (!StringUtils.isBlank(value)) list.add(value);
    }

    @NonNull
    private String severity(@NonNull JsonObject alert) {
        switch (tab) {
            case TAB_DEPENDABOT: {
                String value = Json.str(alert, "security_advisory.severity");
                return value.isEmpty() ? Json.str(alert, "security_vulnerability.severity") : value;
            }
            case TAB_CODE_SCANNING: {
                String value = Json.str(alert, "rule.security_severity_level");
                return value.isEmpty() ? Json.str(alert, "rule.severity") : value;
            }
            default:
                // secret scanning: whether the secret still works, when GitHub could check
                String validity = Json.str(alert, "validity");
                return "active".equals(validity) ? "active" : "";
        }
    }

    private int severityColor(@NonNull String severity) {
        switch (severity.toLowerCase(Locale.ROOT)) {
            case "critical":
            case "active":
                return COLOR_CRITICAL;
            case "high":
            case "error":
                return COLOR_HIGH;
            case "medium":
            case "moderate":
            case "warning":
                return COLOR_MEDIUM;
            default:
                return ViewUtils.getSecondaryTextColor(this);
        }
    }

    @NonNull
    private String title(@NonNull JsonObject alert) {
        switch (tab) {
            case TAB_DEPENDABOT:
                return Json.str(alert, "security_advisory.summary");
            case TAB_CODE_SCANNING: {
                String value = Json.str(alert, "rule.description");
                if (value.isEmpty()) value = Json.str(alert, "rule.name");
                return value.isEmpty() ? Json.str(alert, "most_recent_instance.message.text") : value;
            }
            default: {
                String value = Json.str(alert, "secret_type_display_name");
                return value.isEmpty() ? Json.str(alert, "secret_type") : value;
            }
        }
    }

    @Nullable
    private static String location(@NonNull JsonObject alert) {
        String path = Json.str(alert, "most_recent_instance.location.path");
        if (path.isEmpty()) return null;
        int line = Json.integer(alert, "most_recent_instance.location.start_line");
        return line > 0 ? path + ":" + line : path;
    }

    /** Null for open alerts. */
    @Nullable
    private String stateLabel(@NonNull JsonObject alert) {
        switch (Json.str(alert, "state")) {
            case "open":
                return null;
            case "fixed":
                return getString(R.string.security_state_fixed);
            case "resolved":
                return getString(R.string.security_state_resolved);
            default:
                return getString(R.string.security_state_dismissed);
        }
    }

    private void showAlert(@NonNull JsonObject alert) {
        if (tab == TAB_SECRET_SCANNING) {
            int number = Json.integer(alert, "number");
            showProgressDialog(getString(R.string.please_wait));
            background(() -> {
                JsonArray locations = GitHubApi.call(service().getSecretScanningLocations(owner, repo, number));
                return locations == null ? new JsonArray() : locations;
            }, locations -> {
                dismissProgressDialog();
                showAlertDialog(alert, locations);
            }, error -> {
                dismissProgressDialog();
                showAlertDialog(alert, null);
            });
        } else {
            showAlertDialog(alert, null);
        }
    }

    private void showAlertDialog(@NonNull JsonObject alert, @Nullable JsonArray locations) {
        final int forTab = tab;
        List<String> lines = new ArrayList<>();
        String severity = severity(alert);
        switch (forTab) {
            case TAB_DEPENDABOT: {
                if (!severity.isEmpty()) lines.add(getString(R.string.security_severity, severity));
                lines.add(getString(R.string.security_package, Json.str(alert, "dependency.package.ecosystem")
                        + " / " + Json.str(alert, "dependency.package.name")));
                String manifest = Json.str(alert, "dependency.manifest_path");
                if (!manifest.isEmpty()) lines.add(getString(R.string.security_manifest, manifest));
                String used = DependabotDetails.versionRequirement(alert);
                if (used != null) {
                    lines.add(used.isEmpty() ? getString(R.string.security_your_version_any)
                            : getString(R.string.security_your_version, used));
                }
                String relationship = DependabotDetails.relationship(alert);
                String depScope = DependabotDetails.scope(alert);
                if (relationship != null || depScope != null) {
                    List<String> kind = new ArrayList<>();
                    if (relationship != null) kind.add(getString("direct".equals(relationship)
                            ? R.string.security_dep_direct : R.string.security_dep_transitive));
                    if (depScope != null) kind.add(getString("runtime".equals(depScope)
                            ? R.string.security_dep_runtime : R.string.security_dep_development));
                    lines.add(getString(R.string.security_dependency, String.join(", ", kind)));
                }
                String range = Json.str(alert, "security_vulnerability.vulnerable_version_range");
                if (!range.isEmpty()) lines.add(getString(R.string.security_vulnerable, range));
                String patched = Json.str(alert, "security_vulnerability.first_patched_version.identifier");
                lines.add(patched.isEmpty() ? getString(R.string.security_no_patch)
                        : getString(R.string.security_patched, patched));
                List<String> ids = new ArrayList<>();
                addIfSet(ids, Json.str(alert, "security_advisory.cve_id"));
                addIfSet(ids, Json.str(alert, "security_advisory.ghsa_id"));
                if (!ids.isEmpty()) lines.add(String.join(" · ", ids));
                for (String version : new String[]{"cvss_v4", "cvss_v3"}) {
                    String score = DependabotDetails.cvss(alert, version);
                    if (score == null) continue;
                    String vector = DependabotDetails.cvssVector(alert, version);
                    lines.add(getString("cvss_v4".equals(version) ? R.string.security_cvss4 : R.string.security_cvss3,
                            score) + (vector.isEmpty() ? "" : "\n" + vector));
                }
                String[] epss = DependabotDetails.epss(alert);
                if (epss != null) {
                    lines.add(epss[1] == null ? getString(R.string.security_epss, epss[0])
                            : getString(R.string.security_epss_rank, epss[0], epss[1]));
                }
                String reach = DependabotDetails.reachability(alert);
                if (reach != null) {
                    lines.add(getString("reachable".equals(reach) ? R.string.security_reach_yes
                            : "unreachable".equals(reach) ? R.string.security_reach_no : R.string.security_reach_maybe));
                }
                break;
            }
            case TAB_CODE_SCANNING: {
                if (!severity.isEmpty()) lines.add(getString(R.string.security_severity, severity));
                String rule = Json.str(alert, "rule.id");
                if (!rule.isEmpty()) lines.add(getString(R.string.security_rule, rule));
                String tool = Json.str(alert, "tool.name");
                if (!tool.isEmpty()) lines.add(getString(R.string.security_tool, tool));
                String location = location(alert);
                if (location != null) lines.add(getString(R.string.security_location, location));
                String ref = Json.str(alert, "most_recent_instance.ref").replaceFirst("^refs/heads/", "");
                if (!ref.isEmpty()) lines.add(getString(R.string.security_branch, ref));
                break;
            }
            default: {
                lines.add(getString(R.string.security_secret_type, title(alert)));
                String validity = Json.str(alert, "validity");
                if (!validity.isEmpty()) lines.add(getString(R.string.security_validity, validity));
                if (Json.bool(alert, "push_protection_bypassed")) lines.add(getString(R.string.security_push_bypassed));
                if (locations != null && locations.size() > 0) {
                    lines.add(getString(R.string.security_found_in));
                    for (JsonElement element : locations) {
                        if (!element.isJsonObject()) continue;
                        JsonObject place = element.getAsJsonObject();
                        String path = Json.str(place, "details.path");
                        if (path.isEmpty()) {
                            lines.add("• " + Json.str(place, "type"));
                        } else {
                            int line = Json.integer(place, "details.start_line");
                            String sha = Json.str(place, "details.commit_sha");
                            lines.add("• " + path + (line > 0 ? ":" + line : "")
                                    + (sha.length() >= 7 ? " (" + sha.substring(0, 7) + ")" : ""));
                        }
                    }
                }
                lines.add(getString(R.string.security_value_hidden));
                break;
            }
        }
        Date created = Json.date(alert, "created_at");
        if (created != null) lines.add(getString(R.string.security_opened, StringUtils.getNewsTimeStr(this, created)));
        String state = stateLabel(alert);
        if (state != null) lines.add(state);
        String reason = forTab == TAB_SECRET_SCANNING ? Json.str(alert, "resolution") : Json.str(alert, "dismissed_reason");
        if (!reason.isEmpty()) lines.add(getString(R.string.security_reason, reason.replace('_', ' ')));
        String comment = forTab == TAB_SECRET_SCANNING ? Json.str(alert, "resolution_comment") : Json.str(alert, "dismissed_comment");
        if (!comment.isEmpty()) lines.add("\"" + comment + "\"");

        StringBuilder message = new StringBuilder(String.join("\n", lines));
        if (forTab == TAB_DEPENDABOT) {
            String description = Json.str(alert, "security_advisory.description").trim();
            if (description.length() > 1500) description = description.substring(0, 1500) + "…";
            if (!description.isEmpty()) message.append("\n\n").append(description);
        } else if (forTab == TAB_CODE_SCANNING) {
            String text = Json.str(alert, "most_recent_instance.message.text").trim();
            if (!text.isEmpty()) message.append("\n\n").append(text);
        }

        String alertState = Json.str(alert, "state");
        AlertDialog.Builder builder = new ScreenDialog.Builder(this)
                .setTitle(title(alert))
                .setMessage(message)
                .setPositiveButton(R.string.open_in_browser, (d, w) ->
                        AppOpener.openInCustomTabsOrBrowser(this, Json.str(alert, "html_url")))
                .setNegativeButton(R.string.close, null);
        int number = Json.integer(alert, "number");
        if ("open".equals(alertState)) {
            builder.setNeutralButton(forTab == TAB_SECRET_SCANNING ? R.string.security_resolve : R.string.security_dismiss,
                    (d, w) -> chooseReason(forTab, number));
        } else if ("dismissed".equals(alertState) || "resolved".equals(alertState)) {
            builder.setNeutralButton(R.string.security_reopen, (d, w) -> reopen(forTab, number));
        }
        builder.show();
    }

    private void chooseReason(int forTab, int number) {
        final String[] values;
        final int[] labels;
        switch (forTab) {
            case TAB_DEPENDABOT:
                values = new String[]{"fix_started", "no_bandwidth", "tolerable_risk", "inaccurate", "not_used"};
                labels = new int[]{R.string.security_reason_fix_started, R.string.security_reason_no_bandwidth,
                        R.string.security_reason_tolerable_risk, R.string.security_reason_inaccurate,
                        R.string.security_reason_not_used};
                break;
            case TAB_CODE_SCANNING:
                values = new String[]{"false positive", "won't fix", "used in tests"};
                labels = new int[]{R.string.security_reason_false_positive, R.string.security_reason_wont_fix,
                        R.string.security_reason_used_in_tests};
                break;
            default:
                values = new String[]{"revoked", "false_positive", "wont_fix", "used_in_tests"};
                labels = new int[]{R.string.security_reason_revoked, R.string.security_reason_false_positive,
                        R.string.security_reason_wont_fix, R.string.security_reason_used_in_tests};
                break;
        }
        String[] texts = new String[labels.length];
        for (int i = 0; i < labels.length; i++) texts[i] = getString(labels[i]);
        new ScreenDialog.Builder(this)
                .setTitle(forTab == TAB_SECRET_SCANNING ? R.string.security_resolve : R.string.security_dismiss)
                .setItems(texts, (d, which) -> TextInputDialog.show(this, R.string.security_comment,
                        R.string.security_comment, "", false, true,
                        comment -> close(forTab, number, values[which], comment.trim())))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void close(int forTab, int number, @NonNull String reason, @NonNull String comment) {
        JsonObject body = new JsonObject();
        if (forTab == TAB_SECRET_SCANNING) {
            body.addProperty("state", "resolved");
            body.addProperty("resolution", reason);
            if (!comment.isEmpty()) body.addProperty("resolution_comment", comment);
        } else {
            body.addProperty("state", "dismissed");
            body.addProperty("dismissed_reason", reason);
            if (!comment.isEmpty()) body.addProperty("dismissed_comment", comment);
        }
        updateAlert(forTab, number, body, getString(forTab == TAB_SECRET_SCANNING
                ? R.string.security_resolved : R.string.security_dismissed));
    }

    private void reopen(int forTab, int number) {
        JsonObject body = new JsonObject();
        body.addProperty("state", "open");
        updateAlert(forTab, number, body, getString(R.string.security_reopened));
    }

    private void updateAlert(int forTab, int number, @NonNull JsonObject body, @NonNull String done) {
        run(() -> {
            switch (forTab) {
                case TAB_DEPENDABOT:
                    GitHubApi.call(service().updateDependabotAlert(owner, repo, number, GistActivity.json(body)));
                    break;
                case TAB_CODE_SCANNING:
                    GitHubApi.call(service().updateCodeScanningAlert(owner, repo, number, GistActivity.json(body)));
                    break;
                default:
                    GitHubApi.call(service().updateSecretScanningAlert(owner, repo, number, GistActivity.json(body)));
                    break;
            }
            return true;
        }, done);
    }

    // ---------------------------------------------------------------------------------
    // Actions secrets
    // ---------------------------------------------------------------------------------

    @NonNull
    private View secretRow(@NonNull JsonObject secret) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_setting_row, itemList, false);
        String name = Json.str(secret, "name");
        TextView title = row.findViewById(R.id.setting_title);
        title.setText(name);
        title.setTypeface(android.graphics.Typeface.MONOSPACE);
        Date updated = Json.date(secret, "updated_at");
        ((TextView) row.findViewById(R.id.setting_summary)).setText(updated == null ? ""
                : getString(R.string.secrets_updated, StringUtils.getNewsTimeStr(this, updated)));
        row.setOnClickListener(v -> {
            PopupMenu popup = new ScreenPopupMenu(this, v, Gravity.NO_GRAVITY, R.attr.popup_menu_theme, 0);
            popup.getMenu().add(0, 1, 0, R.string.secrets_update);
            popup.getMenu().add(0, 2, 1, R.string.delete);
            popup.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) editSecret(name);
                else deleteSecret(name);
                return true;
            });
            popup.show();
        });
        return row;
    }

    /** @param existing null: a new secret; else a new value for this one */
    private void editSecret(@Nullable String existing) {
        View view = LayoutInflater.from(new ScreenDialog.Builder(this).getContext())
                .inflate(R.layout.dialog_secret, null);
        TextInputLayout nameLayout = view.findViewById(R.id.secret_name_layout);
        TextInputEditText nameEdit = view.findViewById(R.id.secret_name);
        TextInputLayout valueLayout = view.findViewById(R.id.secret_value_layout);
        TextInputEditText valueEdit = view.findViewById(R.id.secret_value);
        ((TextView) view.findViewById(R.id.secret_hint)).setText(R.string.secrets_hint);
        if (existing != null) {
            nameEdit.setText(existing);
            nameEdit.setEnabled(false);
            valueEdit.requestFocus();
        }
        AlertDialog dialog = new ScreenDialog.Builder(this)
                .setTitle(existing == null ? R.string.secrets_add : R.string.secrets_update)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = SecretNames.normalize(nameEdit.getText() == null ? "" : nameEdit.getText().toString());
            String value = valueEdit.getText() == null ? "" : valueEdit.getText().toString();
            nameLayout.setError(null);
            valueLayout.setError(null);
            if (existing == null) {
                int check = SecretNames.check(name);
                if (check != SecretNames.OK) {
                    nameLayout.setError(getString(check == SecretNames.EMPTY ? R.string.field_required
                            : check == SecretNames.STARTS_WITH_DIGIT ? R.string.secrets_name_digit
                            : check == SecretNames.GITHUB_PREFIX ? R.string.secrets_name_github
                            : R.string.secrets_name_bad));
                    return;
                }
                if (secretNames.contains(name)) {
                    nameLayout.setError(getString(R.string.secrets_exists, name));
                    return;
                }
            }
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length == 0) {
                valueLayout.setError(getString(R.string.secrets_value_empty));
                return;
            }
            if (bytes.length > SecretNames.MAX_VALUE_BYTES) {
                valueLayout.setError(getString(R.string.secrets_value_too_big));
                return;
            }
            dialog.dismiss();
            saveSecret(existing != null ? existing : name, bytes);
        }));
        dialog.show();
    }

    private void saveSecret(@NonNull String name, @NonNull byte[] value) {
        run(() -> {
            String base = ActionsScopes.base(owner, repo, secretScope);
            JsonObject key = GitHubApi.call(settings().get(ActionsScopes.publicKey(base)));
            byte[] publicKey = Base64.getDecoder().decode(Json.str(key, "key"));
            byte[] sealed = SealedBox.seal(value, publicKey);
            java.util.Arrays.fill(value, (byte) 0);
            JsonObject body = new JsonObject();
            body.addProperty("encrypted_value", Base64.getEncoder().encodeToString(sealed));
            body.addProperty("key_id", Json.str(key, "key_id"));
            GitHubApi.call(settings().put(ActionsScopes.secret(base, name), GistActivity.json(body)));
            return true;
        }, getString(R.string.secrets_saved, name));
    }

    private void deleteSecret(@NonNull String name) {
        new ScreenDialog.Builder(this)
                .setTitle(R.string.delete)
                .setMessage(getString(R.string.secrets_delete_message, name))
                .setPositiveButton(R.string.delete, (d, w) -> run(() -> {
                    GitHubApi.call(settings().delete(ActionsScopes.secret(
                            ActionsScopes.base(owner, repo, secretScope), name)));
                    return true;
                }, getString(R.string.secrets_deleted, name)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------------------------
    // Where: repository, Dependabot or an environment
    // ---------------------------------------------------------------------------------

    private void updateScopeText() {
        if (!isSettingsTab(tab)) {
            scopeText.setVisibility(View.GONE);
            return;
        }
        String scope = tab == TAB_VARIABLES ? variableScope : secretScope;
        scopeText.setVisibility(View.VISIBLE);
        if (ActionsScopes.isEnvironment(scope)) {
            scopeText.setText(getString(R.string.scope_environment, ActionsScopes.environmentName(scope)));
        } else if (ActionsScopes.DEPENDABOT.equals(scope)) {
            scopeText.setText(R.string.scope_dependabot_secrets);
        } else {
            scopeText.setText(tab == TAB_VARIABLES ? R.string.scope_actions_variables
                    : R.string.scope_actions_secrets);
        }
    }

    @NonNull
    private String emptySettingsText() {
        String scope = tab == TAB_VARIABLES ? variableScope : secretScope;
        String environment = ActionsScopes.environmentName(scope);
        if (tab == TAB_VARIABLES) {
            return environment != null ? getString(R.string.variables_none_environment, environment)
                    : getString(R.string.variables_none);
        }
        if (environment != null) return getString(R.string.secrets_none_environment, environment);
        return getString(ActionsScopes.DEPENDABOT.equals(scope)
                ? R.string.secrets_none_dependabot : R.string.secrets_none);
    }

    /** Lists the environments, then lets the user pick what the tab shows. */
    private void chooseScope() {
        final int forTab = tab;
        showProgressDialog(getString(R.string.please_wait));
        background(() -> {
            List<String> names = new ArrayList<>();
            for (JsonObject environment : listAll(ActionsScopes.environmentsUrl(owner, repo),
                    "environments", PER_PAGE, 2)) {
                String name = Json.str(environment, "name");
                if (!StringUtils.isBlank(name)) names.add(name);
            }
            return names;
        }, (List<String> names) -> {
            dismissProgressDialog();
            if (forTab == tab) showScopeChoice(names);
        }, error -> dismissProgressDialog());
    }

    private void showScopeChoice(@NonNull List<String> environments) {
        boolean variables = tab == TAB_VARIABLES;
        List<String> scopes = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        scopes.add(ActionsScopes.ACTIONS);
        labels.add(getString(variables ? R.string.scope_repository_variables : R.string.scope_repository_secrets));
        if (!variables) {
            scopes.add(ActionsScopes.DEPENDABOT);
            labels.add(getString(R.string.scope_dependabot));
        }
        for (String name : environments) {
            scopes.add(ActionsScopes.environment(name));
            labels.add(getString(R.string.scope_environment_item, name));
        }
        String current = variables ? variableScope : secretScope;
        int checked = Math.max(0, scopes.indexOf(current));

        // radio buttons and, when there are no environments, a note below them (an
        // AlertDialog shows either a message or a list, never both)
        android.content.Context dialogContext = new ScreenDialog.Builder(this).getContext();
        int pad = Math.round(getResources().getDisplayMetrics().density * 20);
        LinearLayout box = new LinearLayout(dialogContext);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        android.widget.RadioGroup group = new android.widget.RadioGroup(dialogContext);
        for (int i = 0; i < labels.size(); i++) {
            android.widget.RadioButton button = new android.widget.RadioButton(dialogContext);
            button.setId(View.generateViewId());
            button.setText(labels.get(i));
            button.setPadding(button.getPaddingLeft(), pad / 2, button.getPaddingRight(), pad / 2);
            button.setTag(i);
            group.addView(button);
            if (i == checked) button.setChecked(true);
        }
        box.addView(group);
        if (environments.isEmpty()) {
            TextView note = new TextView(dialogContext);
            note.setText(R.string.scope_no_environments);
            note.setTextColor(emptyText.getCurrentTextColor());
            note.setPadding(0, pad / 2, 0, 0);
            box.addView(note);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(dialogContext);
        scroll.addView(box);

        AlertDialog dialog = new ScreenDialog.Builder(this)
                .setTitle(R.string.scope_choose)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .create();
        group.setOnCheckedChangeListener((radioGroup, id) -> {
            View button = radioGroup.findViewById(id);
            if (button == null || !(button.getTag() instanceof Integer)) return;
            String scope = scopes.get((Integer) button.getTag());
            dialog.dismiss();
            if (scope.equals(variables ? variableScope : secretScope)) return;
            if (variables) variableScope = scope;
            else secretScope = scope;
            load();
        });
        dialog.show();
    }

    // ---------------------------------------------------------------------------------
    // Actions variables (readable values)
    // ---------------------------------------------------------------------------------

    @NonNull
    private View variableRow(@NonNull JsonObject variable) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_setting_row, itemList, false);
        String name = Json.str(variable, "name");
        String value = Json.str(variable, "value");
        TextView title = row.findViewById(R.id.setting_title);
        title.setText(name);
        title.setTypeface(android.graphics.Typeface.MONOSPACE);
        TextView summary = row.findViewById(R.id.setting_summary);
        Date updated = Json.date(variable, "updated_at");
        String shown = value.length() > 200 ? value.substring(0, 200) + "…" : value;
        summary.setText(updated == null ? shown : shown + "\n"
                + getString(R.string.secrets_updated, StringUtils.getNewsTimeStr(this, updated)));
        summary.setMaxLines(4);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.setOnClickListener(v -> {
            PopupMenu popup = new ScreenPopupMenu(this, v, Gravity.NO_GRAVITY, R.attr.popup_menu_theme, 0);
            popup.getMenu().add(0, 1, 0, R.string.variables_edit);
            popup.getMenu().add(0, 2, 1, R.string.variables_copy_value);
            popup.getMenu().add(0, 3, 2, R.string.delete);
            popup.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) {
                    editVariable(variable);
                } else if (item.getItemId() == 2) {
                    AppUtils.copyToClipboard(this, value);
                } else {
                    deleteVariable(name);
                }
                return true;
            });
            popup.show();
        });
        return row;
    }

    /** @param existing null: a new variable; else this one (its name can change too) */
    private void editVariable(@Nullable JsonObject existing) {
        View view = LayoutInflater.from(new ScreenDialog.Builder(this).getContext())
                .inflate(R.layout.dialog_secret, null);
        TextInputLayout nameLayout = view.findViewById(R.id.secret_name_layout);
        TextInputEditText nameEdit = view.findViewById(R.id.secret_name);
        TextInputLayout valueLayout = view.findViewById(R.id.secret_value_layout);
        TextInputEditText valueEdit = view.findViewById(R.id.secret_value);
        ((TextView) view.findViewById(R.id.secret_hint)).setText(R.string.variables_hint);
        String oldName = existing == null ? null : Json.str(existing, "name");
        if (existing != null) {
            nameEdit.setText(oldName);
            valueEdit.setText(Json.str(existing, "value"));
        }
        AlertDialog dialog = new ScreenDialog.Builder(this)
                .setTitle(existing == null ? R.string.variables_add : R.string.variables_edit)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = SecretNames.normalize(nameEdit.getText() == null ? "" : nameEdit.getText().toString());
            String value = valueEdit.getText() == null ? "" : valueEdit.getText().toString();
            nameLayout.setError(null);
            valueLayout.setError(null);
            int check = SecretNames.check(name);
            if (check != SecretNames.OK) {
                nameLayout.setError(getString(check == SecretNames.EMPTY ? R.string.field_required
                        : check == SecretNames.STARTS_WITH_DIGIT ? R.string.secrets_name_digit
                        : check == SecretNames.GITHUB_PREFIX ? R.string.secrets_name_github
                        : R.string.secrets_name_bad));
                return;
            }
            if (!name.equals(oldName) && variableNames.contains(name)) {
                nameLayout.setError(getString(R.string.variables_exists, name));
                return;
            }
            int size = value.getBytes(StandardCharsets.UTF_8).length;
            if (size == 0) {
                valueLayout.setError(getString(R.string.secrets_value_empty));
                return;
            }
            if (size > SecretNames.MAX_VALUE_BYTES) {
                valueLayout.setError(getString(R.string.secrets_value_too_big));
                return;
            }
            dialog.dismiss();
            saveVariable(oldName, name, value);
        }));
        dialog.show();
    }

    private void saveVariable(@Nullable String oldName, @NonNull String name, @NonNull String value) {
        String base = ActionsScopes.base(owner, repo, variableScope);
        run(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("name", name);
            body.addProperty("value", value);
            if (oldName == null) {
                GitHubApi.call(settings().post(ActionsScopes.variables(base), GistActivity.json(body)));
            } else {
                GitHubApi.call(settings().patch(ActionsScopes.variable(base, oldName), GistActivity.json(body)));
            }
            return true;
        }, getString(R.string.variables_saved, name));
    }

    private void deleteVariable(@NonNull String name) {
        new ScreenDialog.Builder(this)
                .setTitle(R.string.delete)
                .setMessage(getString(R.string.variables_delete_message, name))
                .setPositiveButton(R.string.delete, (d, w) -> run(() -> {
                    GitHubApi.call(settings().delete(ActionsScopes.variable(
                            ActionsScopes.base(owner, repo, variableScope), name)));
                    return true;
                }, getString(R.string.variables_deleted, name)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------------------------
    // Security settings: features on or off (admins)
    // ---------------------------------------------------------------------------------

    private static final int F_ALERTS = 0;
    private static final int F_UPDATES = 1;
    private static final int F_SECRET_SCANNING = 2;
    private static final int F_PUSH_PROTECTION = 3;
    private static final int F_PRIVATE_REPORTING = 4;

    private SecuritySettingsService switches() {
        return GitHubApi.service(SecuritySettingsService.class);
    }

    private String repoPath() {
        return "repos/" + owner + "/" + repo;
    }

    private void showSettings() {
        showProgressDialog(getString(R.string.please_wait));
        background(this::loadSettings, (Boolean[] states) -> {
            dismissProgressDialog();
            showSettingsDialog(states);
        }, error -> dismissProgressDialog());
    }

    /** On, off, or null when GitHub does not offer it here (or did not say). */
    @NonNull
    private Boolean[] loadSettings() {
        Boolean[] states = new Boolean[5];
        String base = repoPath();
        states[F_ALERTS] = answerState(base + "/vulnerability-alerts");
        states[F_UPDATES] = enabledState(base + "/automated-security-fixes");
        states[F_PRIVATE_REPORTING] = enabledState(base + "/private-vulnerability-reporting");
        JsonObject repository = jsonOf(base);
        states[F_SECRET_SCANNING] = statusState(repository, "security_and_analysis.secret_scanning.status");
        states[F_PUSH_PROTECTION] = statusState(repository,
                "security_and_analysis.secret_scanning_push_protection.status");
        return states;
    }

    /** 204: on, 404: off */
    @Nullable
    private Boolean answerState(@NonNull String url) {
        try {
            retrofit2.Response<okhttp3.ResponseBody> response = switches().get(url).blockingFirst();
            closeQuietly(response);
            if (response.code() == 204 || response.code() == 200) return true;
            if (response.code() == 404) return false;
        } catch (Exception ignored) {
        }
        return null;
    }

    /** {"enabled": true} or 404: off */
    @Nullable
    private Boolean enabledState(@NonNull String url) {
        try {
            retrofit2.Response<okhttp3.ResponseBody> response = switches().get(url).blockingFirst();
            if (response.code() == 404) {
                closeQuietly(response);
                return false;
            }
            if (response.isSuccessful() && response.body() != null) {
                JsonElement json = com.google.gson.JsonParser.parseString(response.body().string());
                if (json.isJsonObject() && json.getAsJsonObject().has("enabled")) {
                    return Json.bool(json.getAsJsonObject(), "enabled");
                }
            }
            closeQuietly(response);
        } catch (Exception ignored) {
        }
        return null;
    }

    @Nullable
    private JsonObject jsonOf(@NonNull String url) {
        try {
            retrofit2.Response<okhttp3.ResponseBody> response = switches().get(url).blockingFirst();
            if (response.isSuccessful() && response.body() != null) {
                JsonElement json = com.google.gson.JsonParser.parseString(response.body().string());
                return json.isJsonObject() ? json.getAsJsonObject() : null;
            }
            closeQuietly(response);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** "enabled" / "disabled"; missing: the feature is not offered for this repository */
    @Nullable
    private static Boolean statusState(@Nullable JsonObject repository, @NonNull String path) {
        if (repository == null) return null;
        String status = Json.str(repository, path);
        if ("enabled".equals(status)) return true;
        if ("disabled".equals(status)) return false;
        return null;
    }

    private static void closeQuietly(@NonNull retrofit2.Response<okhttp3.ResponseBody> response) {
        try {
            if (response.body() != null) response.body().close();
            if (response.errorBody() != null) response.errorBody().close();
        } catch (Exception ignored) {
        }
    }

    private void showSettingsDialog(@NonNull Boolean[] states) {
        android.content.Context dialogContext = new ScreenDialog.Builder(this).getContext();
        int pad = Math.round(getResources().getDisplayMetrics().density * 24);
        LinearLayout box = new LinearLayout(dialogContext);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 3, pad, 0);
        int[] titles = {R.string.security_setting_alerts, R.string.security_setting_updates,
                R.string.security_setting_secret_scanning, R.string.security_setting_push_protection,
                R.string.security_setting_private_reporting};
        int[] summaries = {R.string.security_setting_alerts_summary, R.string.security_setting_updates_summary,
                R.string.security_setting_secret_scanning_summary,
                R.string.security_setting_push_protection_summary,
                R.string.security_setting_private_reporting_summary};
        for (int i = 0; i < titles.length; i++) {
            final int feature = i;
            View row = LayoutInflater.from(dialogContext).inflate(R.layout.layout_security_switch, box, false);
            androidx.appcompat.widget.SwitchCompat toggle = row.findViewById(R.id.security_switch);
            TextView summary = row.findViewById(R.id.security_switch_summary);
            String title = getString(titles[i]);
            toggle.setText(title);
            Boolean state = states[i];
            if (state == null) {
                toggle.setEnabled(false);
                summary.setText(getString(summaries[i]) + "\n" + getString(R.string.security_setting_unavailable));
            } else {
                summary.setText(summaries[i]);
                toggle.setChecked(state);
                toggle.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(android.widget.CompoundButton button, boolean on) {
                        applySetting(feature, on, toggle, this, title);
                    }
                });
            }
            box.addView(row);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(dialogContext);
        scroll.addView(box);
        new ScreenDialog.Builder(this)
                .setTitle(R.string.security_settings)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                // not when the dialog only closes because the screen goes away (rotation)
                .setOnDismissListener(d -> {
                    if (!isFinishing() && !isDestroyed() && !isChangingConfigurations()) load();
                })
                .show();
    }

    private void applySetting(int feature, boolean on, @NonNull androidx.appcompat.widget.SwitchCompat toggle,
                              @NonNull android.widget.CompoundButton.OnCheckedChangeListener listener,
                              @NonNull String title) {
        toggle.setEnabled(false);
        String base = repoPath();
        background(() -> {
            switch (feature) {
                case F_ALERTS:
                    GitHubApi.call(on ? switches().put(base + "/vulnerability-alerts")
                            : switches().delete(base + "/vulnerability-alerts"));
                    break;
                case F_UPDATES:
                    GitHubApi.call(on ? switches().put(base + "/automated-security-fixes")
                            : switches().delete(base + "/automated-security-fixes"));
                    break;
                case F_PRIVATE_REPORTING:
                    GitHubApi.call(on ? switches().put(base + "/private-vulnerability-reporting")
                            : switches().delete(base + "/private-vulnerability-reporting"));
                    break;
                default: {
                    JsonObject status = new JsonObject();
                    status.addProperty("status", on ? "enabled" : "disabled");
                    JsonObject analysis = new JsonObject();
                    analysis.add(feature == F_SECRET_SCANNING ? "secret_scanning"
                            : "secret_scanning_push_protection", status);
                    JsonObject body = new JsonObject();
                    body.add("security_and_analysis", analysis);
                    GitHubApi.call(service().updateRepo(owner, repo, GistActivity.json(body)));
                }
            }
            return true;
        }, done -> {
            toggle.setEnabled(true);
            showSuccessToast(getString(on ? R.string.security_setting_on : R.string.security_setting_off, title));
        }, error -> {
            // GitHub said no (e.g. updates need alerts first): show the switch as it is
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(!on);
            toggle.setOnCheckedChangeListener(listener);
            toggle.setEnabled(true);
        });
    }

    // ---------------------------------------------------------------------------------

    /** Runs a change, then reloads the tab. */
    private void run(@NonNull Callable<Boolean> work, @NonNull String successMessage) {
        showProgressDialog(getString(R.string.please_wait));
        background(work, done -> {
            dismissProgressDialog();
            showSuccessToast(successMessage);
            load();
        }, error -> dismissProgressDialog());
    }

    private <T> void background(@NonNull Callable<T> work, @NonNull Consumer<T> onSuccess,
                                @Nullable Consumer<Throwable> onError) {
        disposables.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(onSuccess::accept, error -> {
                    showErrorToast(ErrorTexts.of(error));
                    if (onError != null) onError.accept(error);
                }));
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        tabLayout = root.findViewById(R.id.tab_layout);
        refreshLayout = root.findViewById(R.id.refresh_layout);
        emptyBox = root.findViewById(R.id.empty_box);
        emptyText = root.findViewById(R.id.empty_text);
        turnOnBn = root.findViewById(R.id.turn_on_bn);
        turnOnBn.setOnClickListener(v -> turnOn());
        itemList = root.findViewById(R.id.item_list);
        footerText = root.findViewById(R.id.footer_text);
        addSecretBn = root.findViewById(R.id.add_secret_bn);
        scopeText = root.findViewById(R.id.scope_text);
    }
}
