package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.PullService;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.RepoSettingsService;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AccountChanges;
import com.thirtydegreesray.openhub.util.ArchivedPulls;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.MyForks;
import com.thirtydegreesray.openhub.util.PullChanges;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Pull requests of a repository, Open or Closed (merged ones included), newest first.
 * People with triage access or higher also get Archived (found with GitHub's search).
 */
public class PullRequestsActivity extends BaseActivity {

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo) {
        return createIntent(context, owner, repo, false);
    }

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                      boolean canTriage) {
        return new Intent(context, PullRequestsActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo)
                .put("canTriage", canTriage).build());
    }

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess boolean showClosed;
    @AutoAccess boolean canTriage;
    @AutoAccess boolean showArchived;

    private TextView tabOpen;
    private TextView tabClosed;
    private TextView tabArchived;
    private LinearLayout list;
    private Button loadMoreBn;
    private TextView emptyText;
    private ProgressBar loader;
    private FloatingActionButton newPullBn;

    private final CompositeDisposable disposables = new CompositeDisposable();
    /** Runs on while the list is loaded again. */
    private final CompositeDisposable actions = new CompositeDisposable();
    private ColorStateList tabNormalColor;
    private int page;
    private long loadedStamp;
    /** Archived pull requests, to mark them in Closed; empty without triage access. */
    private Set<Integer> archived = new HashSet<>();

    @Override
    protected int getContentView() {
        return R.layout.activity_pull_requests;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.pulls_title), owner + "/" + repo);
        tabNormalColor = tabOpen.getTextColors();
        newPullBn.show();
        tabArchived.setVisibility(canTriage ? View.VISIBLE : View.GONE);
        updateTabs();
        PullRefresh.wrap(findViewById(R.id.pulls_scroll), this::reload).follow(loader);
        reload();
        if (!canTriage) askRights();
    }

    /** Opened from a link nobody has told what GitHub allows here. */
    private void askRights() {
        actions.add(Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(RepoService.class)
                        .getRepoInfo(false, owner, repo)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(repository -> {
                    canTriage = repository.getPermissions() != null && repository.getPermissions().canTriage();
                    if (!canTriage) return;
                    tabArchived.setVisibility(View.VISIBLE);
                    if (showClosed) reload(); // with the marks of the archived ones
                }, error -> { })); // the list says what is wrong
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (PullChanges.changedSince(loadedStamp)) reload();
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        actions.clear();
        super.onDestroy();
    }

    private void updateTabs() {
        styleTab(tabOpen, !showClosed && !showArchived);
        styleTab(tabClosed, showClosed && !showArchived);
        styleTab(tabArchived, showArchived);
    }

    private void styleTab(@NonNull TextView tab, boolean selected) {
        tab.setTextColor(selected ? ColorStateList.valueOf(ViewUtils.getAccentColor(this)) : tabNormalColor);
        tab.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_tab_selected);
        } else {
            TypedValue ripple = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            tab.setBackgroundResource(ripple.resourceId);
        }
    }

    private void selectTab(boolean closed, boolean archivedTab) {
        if (showClosed == closed && showArchived == archivedTab) return;
        showClosed = closed;
        showArchived = archivedTab;
        updateTabs();
        reload();
    }

    private void reload() {
        disposables.clear();
        list.removeAllViews();
        page = 0;
        loadedStamp = PullChanges.stamp();
        loadNext();
    }

    private void loadNext() {
        final int next = page + 1;
        loader.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);
        loadMoreBn.setVisibility(View.GONE);
        final boolean archivedTab = showArchived;
        final boolean closedTab = showClosed;
        disposables.add(Single.fromCallable(() -> {
                    PullService pulls = GitHubApi.service(PullService.class);
                    if (archivedTab) {
                        JsonObject answer = GitHubApi.call(pulls.searchIssues(ArchivedPulls.query(owner, repo), next));
                        JsonElement items = Json.get(answer, "items");
                        return new Object[]{items != null && items.isJsonArray() ? items.getAsJsonArray()
                                : new JsonArray(), null};
                    }
                    JsonArray array = GitHubApi.call(pulls.getPulls(owner, repo, closedTab ? "closed" : "open", next));
                    Set<Integer> marks = null;
                    if (closedTab && canTriage && next == 1) {
                        try {
                            marks = ArchivedPulls.numbers(owner, repo);
                        } catch (Exception ignored) {
                            // no marks then; the pull request screen still says it
                        }
                    }
                    return new Object[]{array, marks};
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    loader.setVisibility(View.GONE);
                    page = next;
                    JsonArray array = (JsonArray) result[0];
                    //noinspection unchecked
                    if (result[1] != null) archived = (Set<Integer>) result[1];
                    for (JsonElement element : array) list.addView(row(element.getAsJsonObject()));
                    loadMoreBn.setVisibility(array.size() >= (archivedTab ? 50 : 30) ? View.VISIBLE : View.GONE);
                    if (list.getChildCount() == 0) {
                        emptyText.setText(archivedTab ? R.string.pulls_none_archived
                                : showClosed ? R.string.pulls_none_closed : R.string.pulls_none_open);
                        emptyText.setVisibility(View.VISIBLE);
                    }
                }, error -> {
                    loader.setVisibility(View.GONE);
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    // ---- new pull request

    /**
     * Who can push starts from a branch of this repository, everybody else from his fork of it,
     * like on github.com. GitHub is asked at the tap, so the answer is the one of now.
     */
    private void newPull() {
        User me = AppData.INSTANCE.getLoggedUser();
        if (me == null) return;
        newPullBn.setEnabled(false);
        loader.setVisibility(View.VISIBLE);
        actions.add(Single.fromCallable(() -> {
                    JsonObject here = GitHubApi.call(GitHubApi.service(RepoSettingsService.class).getRepo(owner, repo));
                    boolean push = Json.bool(here, "permissions.push") || Json.bool(here, "permissions.admin");
                    int no = Json.bool(here, "archived") ? R.string.new_pull_archived
                            : here.has("has_pull_requests") && !Json.bool(here, "has_pull_requests")
                            ? R.string.new_pull_off
                            : !push && "collaborators_only".equals(Json.str(here, "pull_request_creation_policy"))
                            ? R.string.new_pull_collaborators : 0;
                    return new Object[]{no, push || no != 0 ? Collections.singletonList(owner + "/" + repo)
                            : MyForks.of(owner, repo, me.getLogin())};
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    newPullDone();
                    //noinspection unchecked
                    List<String> from = (List<String>) result[1];
                    if ((int) result[0] != 0) showInfoToast(getString((int) result[0], owner + "/" + repo));
                    else if (from.isEmpty()) offerFork();
                    else if (from.size() == 1) openNewPull(from.get(0));
                    else chooseFork(from);
                }, error -> {
                    newPullDone();
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    private void newPullDone() {
        newPullBn.setEnabled(true);
        loader.setVisibility(View.GONE);
    }

    private void openNewPull(@NonNull String fullName) {
        String[] from = fullName.split("/", 2);
        startActivity(NewPullRequestActivity.createIntent(this, from[0], from[1]));
    }

    private void chooseFork(@NonNull List<String> forks) {
        new ScreenDialog.Builder(this)
                .setTitle(R.string.new_pull_which_fork)
                .setItems(forks.toArray(new String[0]), (dialog, which) -> openNewPull(forks.get(which)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void offerFork() {
        new ScreenDialog.Builder(this)
                .setTitle(R.string.new_pull_need_fork)
                .setMessage(getString(R.string.new_pull_need_fork_text, owner + "/" + repo))
                .setPositiveButton(R.string.fork, (dialog, which) -> fork())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void fork() {
        showProgressDialog(getString(R.string.please_wait));
        actions.add(Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(RepoService.class)
                        .createFork(owner, repo)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(fork -> {
                    dismissProgressDialog();
                    AccountChanges.markRepos();
                    showSuccessToast(getString(R.string.forked));
                    RepositoryActivity.show(this, fork);
                }, error -> {
                    dismissProgressDialog();
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    @NonNull
    private View row(@NonNull JsonObject pull) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_item_pull, list, false);
        int number = Json.integer(pull, "number");
        ((TextView) row.findViewById(R.id.pull_title)).setText(Json.str(pull, "title"));
        Date created = Json.date(pull, "created_at");
        String when = created == null ? "" : StringUtils.getNewsTimeStr(this, created);
        // search results (Archived) are issues: no branches, merged_at under pull_request
        String meta = Json.str(pull, "head.ref").isEmpty()
                ? getString(R.string.pulls_meta_short, number, when, Json.str(pull, "user.login"))
                : getString(R.string.pulls_meta, number, when, Json.str(pull, "user.login"),
                Json.str(pull, "head.ref"), Json.str(pull, "base.ref"));
        ((TextView) row.findViewById(R.id.pull_meta)).setText(meta);

        TextView badge = row.findViewById(R.id.pull_badge);
        ImageView icon = row.findViewById(R.id.pull_icon);
        int stateColor;
        if (!Json.str(pull, "merged_at").isEmpty() || !Json.str(pull, "pull_request.merged_at").isEmpty()) {
            badge.setText(R.string.pull_state_merged);
            stateColor = R.color.pull_merged;
        } else if ("closed".equals(Json.str(pull, "state"))) {
            badge.setText(R.string.pull_state_closed);
            stateColor = R.color.pull_closed;
        } else if (Json.bool(pull, "draft")) {
            badge.setText(R.string.pull_state_draft);
            stateColor = R.color.pull_draft;
        } else {
            badge.setText("");
            stateColor = R.color.pull_open;
        }
        if (showArchived || archived.contains(number)) {
            badge.setText(badge.getText().length() == 0 ? getString(R.string.pull_state_archived)
                    : badge.getText() + " · " + getString(R.string.pull_state_archived));
        }
        badge.setVisibility(badge.getText().length() == 0 ? View.GONE : View.VISIBLE);
        // stacked pull request: "Stack 2/4" (position 1 = the bottom, next to the base branch)
        TextView stackBadge = row.findViewById(R.id.pull_stack_badge);
        int stackSize = Json.integer(pull, "stack.size");
        int stackPosition = Json.integer(pull, "stack.position");
        if (stackSize > 1 && stackPosition > 0) {
            stackBadge.setText(getString(R.string.pulls_stack_badge, stackPosition, stackSize));
            stackBadge.setVisibility(View.VISIBLE);
        } else {
            stackBadge.setVisibility(View.GONE);
        }
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(getResources().getColor(stateColor, getTheme())));
        row.setOnClickListener(v -> startActivity(PullRequestActivity.createIntent(this, owner, repo, number)));
        return row;
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        tabOpen = root.findViewById(R.id.tab_open);
        tabClosed = root.findViewById(R.id.tab_closed);
        tabArchived = root.findViewById(R.id.tab_archived);
        list = root.findViewById(R.id.pull_list);
        loadMoreBn = root.findViewById(R.id.load_more_bn);
        emptyText = root.findViewById(R.id.empty_text);
        loader = root.findViewById(R.id.loader);
        newPullBn = root.findViewById(R.id.new_pull_bn);
        tabOpen.setOnClickListener(v -> selectTab(false, false));
        tabClosed.setOnClickListener(v -> selectTab(true, false));
        tabArchived.setOnClickListener(v -> selectTab(false, true));
        loadMoreBn.setOnClickListener(v -> loadNext());
        newPullBn.setOnClickListener(v -> newPull());
    }
}
