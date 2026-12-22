package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.InsightsService;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.BarChartView;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ButtonStyles;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Insights;
import com.thirtydegreesray.openhub.util.InsightsHistory;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Insights of a repository: visitors, clones, referrers and popular pages (only for people who
 * can push, that is GitHub's rule), downloads, commits and contributors. Every card loads by
 * itself, so one refusal does not hide the rest. GitHub keeps two weeks of visitors and
 * clones; older days come from {@link InsightsHistory}.
 */
public class InsightsActivity extends BaseActivity<IBaseContract.Presenter> {

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                      boolean canPush) {
        return new Intent(context, InsightsActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo).put("canPush", canPush).build());
    }

    private static final int MENU_REFRESH = 1;
    private static final int MENU_BROWSER = 2;

    private static final int DAYS = 0;
    private static final int MONTHS = 1;
    private static final int YEAR = 2;

    private static final int RELEASES_PER_PAGE = 100;
    private static final int RELEASE_PAGES = 5;
    private static final int CONTRIBUTORS = 10;
    private static final int SHORT_LIST = 5;
    /** GitHub counts the commits of a repository only when somebody asks (202 meanwhile). */
    private static final int COMMIT_TRIES = 5;
    private static final int COMMIT_WAIT_SECONDS = 3;

    private static final DateTimeFormatter SINCE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess boolean canPush;
    @AutoAccess int period = DAYS;

    private LinearLayout periods;
    private LinearLayout cards;
    private View historyBox;
    private TextView historyText;
    private Button deleteBn;
    private ProgressBar loader;

    private Card visitors;
    private Card clones;
    private Card downloads;
    private Card referrers;
    private Card pages;
    private Card commits;
    private Card contributors;

    private final CompositeDisposable disposables = new CompositeDisposable();
    private int running;

    /** Visitors or clones: the last answer of GitHub and all days known. */
    private static final class Traffic {
        final int count;
        final int uniques;
        final TreeMap<LocalDate, Insights.Day> days;

        Traffic(int count, int uniques, TreeMap<LocalDate, Insights.Day> days) {
            this.count = count;
            this.uniques = uniques;
            this.days = days;
        }
    }

    private static final class Downloads {
        List<Insights.Download> current = new ArrayList<>();
        final List<Insights.Download> deleted = new ArrayList<>();
    }

    private static final class Card {
        final View root;
        final TextView sum;
        final BarChartView chart;
        final TextView selected;
        final LinearLayout rows;
        @Nullable Traffic traffic;

        Card(@NonNull View root) {
            this.root = root;
            sum = root.findViewById(R.id.card_sum);
            chart = root.findViewById(R.id.card_chart);
            selected = root.findViewById(R.id.card_selected);
            rows = root.findViewById(R.id.card_rows);
        }

        /** Only a line of text, tappable when there is something to do. */
        void message(@NonNull CharSequence text, @Nullable Runnable onTap) {
            chart.setVisibility(View.GONE);
            selected.setVisibility(View.GONE);
            rows.removeAllViews();
            sum(text);
            if (onTap != null) root.setOnClickListener(v -> onTap.run());
        }

        void sum(@NonNull CharSequence text) {
            sum.setText(text);
            root.setOnClickListener(null);
            root.setClickable(false);
        }
    }

    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_insights;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.insights), owner + "/" + repo);
        if (canPush) {
            addPeriods();
            visitors = card(R.string.insights_visitors);
            clones = card(R.string.insights_clones);
            clones.chart.setColor(ContextCompat.getColor(this, R.color.pull_open));
        } else {
            periods.setVisibility(View.GONE);
        }
        downloads = card(R.string.insights_downloads);
        if (canPush) {
            referrers = card(R.string.insights_referrers);
            pages = card(R.string.insights_pages);
        }
        commits = card(R.string.insights_commits);
        contributors = card(R.string.insights_contributors);
        PullRefresh.wrap(findViewById(R.id.insights_scroll), this::reload).follow(loader);
        reload();
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        super.onDestroy();
    }

    @NonNull
    private Card card(@StringRes int title) {
        View root = LayoutInflater.from(this).inflate(R.layout.layout_insights_card, cards, false);
        ((TextView) root.findViewById(R.id.card_title)).setText(title);
        cards.addView(root);
        Card card = new Card(root);
        card.sum(getString(R.string.insights_loading));
        return card;
    }

    private void addPeriods() {
        int[] names = {R.string.insights_period_days, R.string.insights_period_months, R.string.insights_period_year};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView button = new TextView(this);
            button.setText(names[i]);
            periods.addView(button);
            ButtonStyles.spaceInRow(button);
            button.setOnClickListener(v -> {
                period = index;
                stylePeriods();
                showTraffic(visitors, true);
                showTraffic(clones, false);
            });
        }
        stylePeriods();
    }

    private void stylePeriods() {
        for (int i = 0; i < periods.getChildCount(); i++) {
            TextView button = (TextView) periods.getChildAt(i);
            if (i == period) ButtonStyles.filled(button);
            else ButtonStyles.tonal(button);
            button.setSelected(i == period);
        }
    }

    // ---------------------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------------------

    @NonNull
    private InsightsService service() {
        return GitHubApi.service(InsightsService.class);
    }

    private void reload() {
        disposables.clear();
        running = 0;
        if (canPush) {
            loadTraffic(visitors, true);
            loadTraffic(clones, false);
            loadReferrers();
            loadPages();
        }
        loadDownloads();
        loadCommits(1);
        loadContributors();
    }

    /** The answer in this card; a failure is written there, and a tap on it asks again. */
    private <T> void load(@NonNull Card card, @NonNull Callable<T> work, @NonNull Consumer<T> show,
                          @NonNull Runnable again) {
        running++;
        loader.setVisibility(View.VISIBLE);
        disposables.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    finished();
                    show.accept(answer);
                }, error -> {
                    finished();
                    card.traffic = null;
                    card.message(getString(R.string.insights_try_again, ErrorTexts.of(error)), again);
                }));
    }

    private void finished() {
        running--;
        if (running <= 0) loader.setVisibility(View.GONE);
    }

    @Nullable
    private static String login() {
        AuthUser user = AppData.INSTANCE.getAuthUser();
        return user == null ? null : user.getLoginId();
    }

    /** Only repositories of the user's own work are kept, and only for the account that asked. */
    private boolean keeps(@Nullable String login) {
        return canPush && login != null && login.equals(login()) && InsightsHistory.isKept(this);
    }

    private void loadTraffic(@NonNull Card card, boolean views) {
        final String login = login();
        load(card, () -> {
            JsonObject answer = GitHubApi.call(views ? service().getViews(owner, repo)
                    : service().getClones(owner, repo));
            int kind = views ? InsightsHistory.VIEWS : InsightsHistory.CLONES;
            LocalDate today = Insights.today();
            TreeMap<LocalDate, Insights.Day> fresh = Insights.days(answer, views ? "views" : "clones");
            InsightsHistory history = InsightsHistory.get(this);
            if (keeps(login)) history.saveDays(login, repoName(), kind, fresh, today);
            TreeMap<LocalDate, Insights.Day> days = login == null ? new TreeMap<>()
                    : history.loadDays(login, repoName(), kind);
            for (LocalDate quiet : Insights.quietDays(fresh, today)) {
                days.putIfAbsent(quiet, new Insights.Day(0, 0));
            }
            days.putAll(fresh);
            return new Traffic(Json.integer(answer, "count"), Json.integer(answer, "uniques"), days);
        }, traffic -> {
            card.traffic = traffic;
            showTraffic(card, views);
            showHistory();
        }, () -> loadTraffic(card, views));
    }

    @NonNull
    private String repoName() {
        return owner + "/" + repo;
    }

    private void loadReferrers() {
        load(referrers, () -> list(service().getReferrers(owner, repo)), items -> {
            if (items.size() == 0) {
                referrers.message(getString(R.string.insights_none_14), null);
                return;
            }
            referrers.sum(getString(R.string.insights_period_days));
            referrers.rows.removeAllViews();
            int max = Json.integer(items.get(0).getAsJsonObject(), "count");
            for (JsonElement item : items) {
                JsonObject referrer = item.getAsJsonObject();
                addRow(referrers, Json.str(referrer, "referrer"), people(referrer),
                        Json.integer(referrer, "count"), max, null);
            }
        }, this::loadReferrers);
    }

    private void loadPages() {
        load(pages, () -> list(service().getPaths(owner, repo)), items -> {
            if (items.size() == 0) {
                pages.message(getString(R.string.insights_none_14), null);
                return;
            }
            pages.sum(getString(R.string.insights_period_days));
            pages.rows.removeAllViews();
            int max = Json.integer(items.get(0).getAsJsonObject(), "count");
            for (JsonElement item : items) {
                JsonObject page = item.getAsJsonObject();
                String path = Json.str(page, "path");
                String name = Insights.pageName(path);
                addRow(pages, name.isEmpty() ? getString(R.string.insights_repo_page) : name, people(page),
                        Json.integer(page, "count"), max,
                        () -> AppOpener.launchUrl(this, Uri.parse("https://github.com" + path)));
            }
        }, this::loadPages);
    }

    private void loadCommits(int attempt) {
        load(commits, () -> Optional.ofNullable(GitHubApi.call(service().getCommitActivity(owner, repo))), answer -> {
            if (answer.isPresent() && answer.get().isJsonObject()) {
                if (attempt >= COMMIT_TRIES) {
                    commits.message(getString(R.string.insights_computing_later), () -> loadCommits(1));
                    return;
                }
                commits.message(getString(R.string.insights_computing), null);
                disposables.add(Single.timer(COMMIT_WAIT_SECONDS, TimeUnit.SECONDS, AndroidSchedulers.mainThread())
                        .subscribe(time -> loadCommits(attempt + 1)));
                return;
            }
            List<Insights.Bar> weeks = Insights.commits(answer.orElse(null));
            int total = Insights.total(weeks);
            if (total == 0) {
                commits.message(getString(R.string.insights_no_commits), null);
                return;
            }
            commits.sum(getResources().getQuantityString(R.plurals.insights_commits_sum, total, number(total)));
            showChart(commits, weeks);
        }, () -> loadCommits(1));
    }

    private void loadContributors() {
        load(contributors, () -> list(service().getContributors(owner, repo, CONTRIBUTORS)), items -> {
            if (items.size() == 0) {
                contributors.message(getString(R.string.insights_no_contributors), null);
                return;
            }
            contributors.sum(getString(R.string.commits));
            contributors.rows.removeAllViews();
            int max = Json.integer(items.get(0).getAsJsonObject(), "contributions");
            for (JsonElement item : items) {
                JsonObject person = item.getAsJsonObject();
                String login = Json.str(person, "login");
                int count = Json.integer(person, "contributions");
                addRow(contributors, login, number(count), count, max, () -> ProfileActivity.show(this, login));
            }
        }, this::loadContributors);
    }

    private void loadDownloads() {
        final String login = login();
        load(downloads, () -> {
            Downloads result = new Downloads();
            boolean all = false;
            for (int page = 1; page <= RELEASE_PAGES && !all; page++) {
                JsonArray releases = list(service().getReleases(owner, repo, RELEASES_PER_PAGE, page));
                result.current.addAll(Insights.downloads(releases));
                all = releases.size() < RELEASES_PER_PAGE;
            }
            if (canPush && login != null) {
                InsightsHistory history = InsightsHistory.get(this);
                if (keeps(login)) history.saveDownloads(login, repoName(), result.current);
                // with releases left unread, a missing file may just be further back
                if (all) {
                    Set<Long> there = new HashSet<>();
                    for (Insights.Download download : result.current) there.add(download.id);
                    for (Insights.Download download : history.loadDownloads(login, repoName())) {
                        if (!there.contains(download.id)) result.deleted.add(download);
                    }
                }
            }
            return result;
        }, result -> {
            showDownloads(result, false);
            showHistory();
        }, this::loadDownloads);
    }

    @NonNull
    private static JsonArray list(@NonNull io.reactivex.rxjava3.core.Observable<retrofit2.Response<JsonArray>> call)
            throws java.io.IOException {
        JsonArray items = GitHubApi.call(call);
        return items == null ? new JsonArray() : items; // 204: an empty repository
    }

    // ---------------------------------------------------------------------------------
    // Cards
    // ---------------------------------------------------------------------------------

    @NonNull
    private static String number(long value) {
        return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value);
    }

    @NonNull
    private String people(@NonNull JsonObject item) {
        return getString(R.string.insights_count_uniques, number(Json.integer(item, "count")),
                counted(R.plurals.insights_people, Json.integer(item, "uniques")));
    }

    /** "1 view", "1,376 views" */
    @NonNull
    private String counted(@PluralsRes int name, int count) {
        return getResources().getQuantityString(name, count, number(count));
    }

    private void showTraffic(@NonNull Card card, boolean views) {
        Traffic traffic = card.traffic;
        if (traffic == null) return;
        int name = views ? R.plurals.insights_views : R.plurals.insights_clone_count;
        LocalDate today = Insights.today();
        if (period == DAYS) {
            card.sum(getString(R.string.insights_sum, counted(name, traffic.count),
                    counted(R.plurals.insights_people, traffic.uniques)));
            showChart(card, Insights.daily(traffic.days, today, Insights.GITHUB_DAYS));
            return;
        }
        List<Insights.Bar> bars = period == MONTHS ? Insights.weekly(traffic.days, today, 13)
                : Insights.monthly(traffic.days, today, 12);
        card.sum(getString(R.string.insights_average, counted(name, Insights.total(bars)),
                number(Insights.average(bars))));
        showChart(card, bars);
    }

    private void showChart(@NonNull Card card, @NonNull List<Insights.Bar> bars) {
        boolean gaps = false;
        for (Insights.Bar bar : bars) gaps |= bar.known == 0;
        card.selected.setText(gaps ? R.string.insights_tap_gaps : R.string.insights_tap);
        card.selected.setVisibility(View.VISIBLE);
        card.chart.setVisibility(View.VISIBLE);
        card.chart.setContentDescription(card.sum.getText());
        card.chart.show(bars, bar -> card.selected.setText(describe(bar)));
    }

    @NonNull
    private String describe(@NonNull Insights.Bar bar) {
        if (bar.known == 0) return getString(R.string.insights_bar_gap, bar.label);
        if (bar.uniques >= 0) {
            return getString(R.string.insights_bar_uniques, bar.label, number(bar.count),
                    counted(R.plurals.insights_people, bar.uniques));
        }
        return bar.known >= bar.days ? getString(R.string.insights_bar, bar.label, number(bar.count))
                : getString(R.string.insights_bar_partly, bar.label, number(bar.count), number(bar.known));
    }

    private void addRow(@NonNull Card card, @NonNull String name, @NonNull String value, long count, long max,
                        @Nullable Runnable onTap) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_insights_row, card.rows, false);
        ((TextView) row.findViewById(R.id.row_name)).setText(name);
        ((TextView) row.findViewById(R.id.row_value)).setText(value);
        ((ProgressBar) row.findViewById(R.id.row_bar)).setProgress(max <= 0 ? 0 : (int) (1000 * count / max));
        if (onTap != null) row.setOnClickListener(v -> onTap.run());
        card.rows.addView(row);
    }

    private void showDownloads(@NonNull Downloads result, boolean all) {
        downloads.rows.removeAllViews();
        long total = 0;
        for (Insights.Download download : result.current) total += download.count;
        downloads.sum(result.current.isEmpty() ? getString(R.string.insights_no_downloads)
                : getResources().getQuantityString(R.plurals.insights_downloads_sum,
                (int) Math.min(total, Integer.MAX_VALUE), number(total)));
        Map<String, List<Insights.Download>> now = byRelease(result.current);
        Map<String, List<Insights.Download>> gone = byRelease(result.deleted);
        long max = 0;
        for (List<Insights.Download> files : now.values()) max = Math.max(max, sum(files));
        for (List<Insights.Download> files : gone.values()) max = Math.max(max, sum(files));

        addReleases(now, max, all);
        if (!gone.isEmpty()) {
            TextView title = new TextView(this);
            title.setText(R.string.insights_downloads_deleted);
            title.setTextColor(downloads.sum.getTextColors());
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_small));
            title.setPadding(0, getResources().getDimensionPixelSize(R.dimen.spacing_normal), 0, 0);
            downloads.rows.addView(title);
            addReleases(gone, max, all);
        }
        if (!all && (now.size() > SHORT_LIST || gone.size() > SHORT_LIST)) {
            Button more = new Button(this);
            more.setText(R.string.insights_show_all);
            more.setAllCaps(false);
            ButtonStyles.tonal(more);
            more.setOnClickListener(v -> showDownloads(result, true));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = getResources().getDimensionPixelSize(R.dimen.spacing_small);
            downloads.rows.addView(more, params);
        }
    }

    private void addReleases(@NonNull Map<String, List<Insights.Download>> releases, long max, boolean all) {
        int shown = 0;
        for (Map.Entry<String, List<Insights.Download>> release : releases.entrySet()) {
            if (!all && shown++ >= SHORT_LIST) return;
            long count = sum(release.getValue());
            addRow(downloads, release.getKey(), number(count), count, max,
                    () -> showFiles(release.getKey(), release.getValue()));
        }
    }

    /** The files of one release with their numbers. */
    private void showFiles(@NonNull String release, @NonNull List<Insights.Download> files) {
        StringBuilder text = new StringBuilder();
        for (Insights.Download file : files) {
            if (text.length() > 0) text.append("\n\n");
            text.append(file.name).append("\n").append(number(file.count));
        }
        new ScreenDialog.Builder(this).setTitle(release).setMessage(text)
                .setPositiveButton(R.string.ok, null).show();
    }

    @NonNull
    private static Map<String, List<Insights.Download>> byRelease(@NonNull List<Insights.Download> files) {
        Map<String, List<Insights.Download>> releases = new LinkedHashMap<>();
        for (Insights.Download file : files) {
            releases.computeIfAbsent(file.release, name -> new ArrayList<>()).add(file);
        }
        return releases;
    }

    private static long sum(@NonNull List<Insights.Download> files) {
        long sum = 0;
        for (Insights.Download file : files) sum += file.count;
        return sum;
    }

    // ---------------------------------------------------------------------------------
    // History
    // ---------------------------------------------------------------------------------

    private void showHistory() {
        final String login = login();
        if (!canPush || login == null) return;
        disposables.add(Single.fromCallable(() -> Optional.ofNullable(
                        InsightsHistory.get(this).since(login, repoName())))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(since -> {
                    boolean kept = InsightsHistory.isKept(this);
                    String text = since.map(day -> getString(R.string.insights_history_since, SINCE.format(day)))
                            .orElse("");
                    if (!kept) {
                        text += (text.isEmpty() ? "" : "\n") + getString(R.string.insights_history_off);
                    }
                    historyText.setText(text);
                    deleteBn.setVisibility(since.isPresent() ? View.VISIBLE : View.GONE);
                    historyBox.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
                }, error -> historyBox.setVisibility(View.GONE)));
    }

    private void confirmDelete() {
        final String login = login();
        if (login == null) return;
        new ScreenDialog.Builder(this)
                .setTitle(R.string.insights_delete_repo)
                .setMessage(getString(R.string.insights_delete_repo_message, repoName()))
                .setPositiveButton(R.string.delete, (d, w) -> {
                    // nothing that is still loading may write it back
                    disposables.clear();
                    running = 0;
                    loader.setVisibility(View.GONE);
                    disposables.add(Single.fromCallable(() -> {
                                InsightsHistory.get(this).delete(login, repoName());
                                return true;
                            })
                            .subscribeOn(Schedulers.io())
                            .observeOn(AndroidSchedulers.mainThread())
                            .subscribe(done -> {
                                showSuccessToast(getString(R.string.insights_deleted));
                                finish();
                            }, error -> showErrorToast(ErrorTexts.of(error))));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------------------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_REFRESH, 0, R.string.refresh);
        menu.add(0, MENU_BROWSER, 1, R.string.open_in_browser);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            reload();
            return true;
        } else if (item.getItemId() == MENU_BROWSER) {
            AppOpener.openInCustomTabsOrBrowser(this, "https://github.com/" + owner + "/" + repo
                    + (canPush ? "/graphs/traffic" : "/pulse"));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        periods = root.findViewById(R.id.insights_periods);
        cards = root.findViewById(R.id.insights_cards);
        historyBox = root.findViewById(R.id.insights_history);
        historyText = root.findViewById(R.id.insights_history_text);
        deleteBn = root.findViewById(R.id.insights_delete_bn);
        ButtonStyles.tonal(deleteBn);
        deleteBn.setOnClickListener(v -> confirmDelete());
        loader = root.findViewById(R.id.loader);
    }
}
