package com.thirtydegreesray.openhub.ui.fragment;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;

import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.ActionsService;
import com.thirtydegreesray.openhub.http.ForkSyncService;
import com.thirtydegreesray.openhub.http.GitDataService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.PullService;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.RepoSettingsService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Branch;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.ui.activity.ActionsActivity;
import com.thirtydegreesray.openhub.ui.activity.CommitsListActivity;
import com.thirtydegreesray.openhub.ui.activity.EditFileActivity;
import com.thirtydegreesray.openhub.ui.activity.IssuesActivity;
import com.thirtydegreesray.openhub.ui.activity.NewPullRequestActivity;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.activity.PullRequestsActivity;
import com.thirtydegreesray.openhub.ui.activity.ReleaseInfoActivity;
import com.thirtydegreesray.openhub.ui.activity.RepoListActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.activity.UserListActivity;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.webview.CodeWebView;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ButtonStyles;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.ForkSync;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PullChanges;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.ReleaseChanges;
import com.thirtydegreesray.openhub.util.ReleaseFiles;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.RepoChanges;
import com.thirtydegreesray.openhub.util.RepoCommitter;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.WorkflowChanges;
import com.thirtydegreesray.openhub.util.WorkflowStates;
import com.thirtydegreesray.openhub.util.state.AutoAccess;
import com.thirtydegreesray.openhub.util.state.DataAutoAccess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Created by ThirtyDegreesRay on 2017/8/11 11:35:39
 */

public class RepoInfoFragment extends BaseFragment
        implements CodeWebView.ContentChangedListener,
        RepositoryActivity.RepositoryListener {

    public static RepoInfoFragment create(Repository repository) {
        RepoInfoFragment fragment = new RepoInfoFragment();
        fragment.setArguments(BundleHelper.builder().put("repository", repository).build());
        return fragment;
    }

    @AutoAccess Repository repository;
    @AutoAccess String curBranch = "";
    /** The page is filled (the tab waits until it is shown). */
    private boolean started;
    @Nullable private Disposable readmeLoad;

    NestedScrollView nestedScrollView;
    TextView repoTitleText;
    TextView forkInfoText;
    TextView repoCreatedInfoText;
    TextView issuesNumText;
    View issueLay;
    TextView pullsNumText;
    private Disposable pullsCount;
    /** GitHub was not reached for these: asked again when the network is back. */
    private boolean pullsUnknown;
    private boolean readmeUnknown;
    private boolean releaseUnknown;
    private final Runnable whenOnline = () -> {
        if (getView() == null) return;
        if (pullsUnknown) countPulls(repository);
        if (readmeUnknown) loadReadme(true);
        if (releaseUnknown) loadLatestRelease(true);
    };
    private long pullsStamp;
    TextView stargazersNumText;
    TextView forksNumText;
    TextView watchersNumText;

    TextView readmeTitle;
    ImageView readmeEdit;
    private Disposable readmeLookup;
    /** RepoChanges when the README was loaded; a commit since then reloads it. */
    private long readmeStamp;
    ProgressBar readmeLoader;
    CodeWebView webView;

    private boolean isReadmeSetted = false;
    /** Where the page was when Android closed the app in the background. */
    @AutoAccess int scrollY;
    private boolean scrollBack;

    /** Star and Watch, and the newest release: not in the classic page. */
    @Nullable private View repoActions;
    private Button starBn;
    private Button watchBn;
    @Nullable private View latestCard;
    @Nullable private Disposable latestLoad;
    /** ReleaseChanges when the newest release was loaded. */
    private long releaseStamp;

    View forkSyncBox;
    TextView forkSyncText;
    View forkSyncButtons;
    Button forkContributeBn;
    Button forkSyncBn;
    TextView forkWorkflowsNote;
    Button forkEnableWorkflowsBn;
    private Disposable forkCheck;
    private Disposable forkAction;
    /** The last comparison of the shown fork branch with upstream (GitHub's numbers). */
    @Nullable private ForkState forkState;

    @Override
    protected int getLayoutId() {
        return Look.layout(requireContext(), R.layout.fragment_repo_info, R.layout.fragment_repo_info_classic);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        webView.setContentChangedListener(this);
        scrollBack = savedInstanceState != null && scrollY > 0;
        if (scrollBack) scrollBackWhenLoaded();
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        if (nestedScrollView != null && !scrollBack) scrollY = nestedScrollView.getScrollY();
        super.onSaveInstanceState(outState);
    }

    /** The page grows while the README loads: back to its place once it is long enough. */
    @SuppressLint("ClickableViewAccessibility")
    private void scrollBackWhenLoaded() {
        View content = nestedScrollView.getChildAt(0);
        nestedScrollView.setOnTouchListener((v, event) -> {
            scrollBack = false; // the user scrolls himself
            return false;
        });
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (scrollBack && b - t < scrollY + nestedScrollView.getHeight()) return;
                v.removeOnLayoutChangeListener(this);
                if (!scrollBack) return;
                scrollBack = false;
                nestedScrollView.post(() -> nestedScrollView.scrollTo(0, scrollY));
            }
        });
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // the arguments were read last: the newer repository this page had wins over them
        DataAutoAccess.getData(this, savedInstanceState);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        started = false;
        showWhenShown();
    }

    private void showWhenShown() {
        if (started || getView() == null || isPagerFragment() && !isFragmentShowed()) return;
        started = true;
        showRepoInfo(repository);
        onStarWatchChanged();
        loadLatestRelease(true);
        loadReadme(true);
    }

    /** The branch the README is shown for. */
    @NonNull
    private String branch() {
        return StringUtils.isBlank(curBranch) ? repository.getDefaultBranch() : curBranch;
    }

    private void loadReadme(boolean keptFirst) {
        if (readmeLoad != null) readmeLoad.dispose();
        String branch = branch();
        String url = AppConfig.GITHUB_API_BASE_URL + "repos/" + repository.getFullName() + "/readme?ref="
                + Uri.encode(branch);
        String base = AppConfig.GITHUB_BASE_URL + repository.getFullName() + "/blob/" + branch + "/README.md";
        isReadmeSetted = false;
        readmeUnknown = false;
        readmeStamp = RepoChanges.stamp();
        readmeTitle.setText(R.string.readme);
        readmeTitle.setOnClickListener(null);
        readmeTitle.setClickable(false);
        readmeLoader.setVisibility(View.VISIBLE);
        readmeLoader.setIndeterminate(true);
        webView.setVisibility(View.GONE);
        readmeLoad = Loads.of(force -> Loads.text(GitHubApi.service(RepoService.class)
                        .getFileAsHtmlStream(force, url)), keptFirst)
                .distinctUntilChanged((kept, now) -> Objects.equals(kept.body(), now.body()))
                .subscribe(answer -> {
                    isReadmeSetted = true;
                    webView.setMdSource(answer.body(), base, true);
                    readmeLoader.setVisibility(View.VISIBLE);
                    readmeLoader.setIndeterminate(false);
                    webView.setVisibility(View.VISIBLE);
                    updateReadmeEdit(true);
                }, error -> {
                    readmeLoader.setVisibility(View.GONE);
                    if (isReadmeSetted) return; // the kept one is shown
                    updateReadmeEdit(false);
                    if (error instanceof HttpPageNoFoundError) {
                        readmeTitle.setText(R.string.no_readme);
                    } else {
                        readmeUnknown = !(error instanceof GitHubApi.ApiException);
                        readmeTitle.setText(getString(R.string.readme_failed, ErrorTexts.of(error)));
                        readmeTitle.setOnClickListener(v -> loadReadme(true));
                    }
                });
    }

    /** Star and Watch say what a tap does, as in the menu; gone until GitHub told the state. */
    @Override
    public void onStarWatchChanged() {
        if (repoActions == null || getView() == null || !(getActivity() instanceof RepositoryActivity)) return;
        RepositoryActivity screen = (RepositoryActivity) getActivity();
        Boolean starred = screen.isStarred();
        Boolean watched = screen.isWatched();
        // while one of them is being changed it keeps its text and waits for GitHub
        if (starred != null || watched != null) repoActions.setVisibility(View.VISIBLE);
        starBn.setEnabled(starred != null);
        watchBn.setEnabled(watched != null);
        if (starred != null) starBn.setText(starred ? R.string.unstar : R.string.star);
        if (watched != null) watchBn.setText(watched ? R.string.unwatch : R.string.watch);
    }

    /** The newest release above the README; no card for a repository without releases. */
    private void loadLatestRelease(boolean keptFirst) {
        if (latestCard == null) return;
        if (latestLoad != null) latestLoad.dispose();
        releaseStamp = ReleaseChanges.stamp();
        releaseUnknown = false;
        String owner = repository.getOwner().getLogin();
        String name = repository.getName();
        latestLoad = Loads.of(force -> GitHubApi.service(RepoService.class).getLatestRelease(force, owner, name),
                keptFirst).subscribe(answer -> showLatestRelease(answer.body()), error -> {
                    if (error instanceof HttpPageNoFoundError) latestCard.setVisibility(View.GONE);
                    else releaseUnknown = !(error instanceof GitHubApi.ApiException);
                });
    }

    private void showLatestRelease(@NonNull Release release) {
        if (latestCard == null) return;
        ((TextView) latestCard.findViewById(R.id.latest_release_tag)).setText(release.getTagName());
        ((TextView) latestCard.findViewById(R.id.latest_release_time)).setText(release.getDisplayDate() == null ? ""
                : StringUtils.getNewsTimeStr(requireContext(), release.getDisplayDate()));
        ((TextView) latestCard.findViewById(R.id.latest_release_meta))
                .setText(ReleaseFiles.summary(requireContext(), release));
        latestCard.setOnClickListener(v -> ReleaseInfoActivity.show(getActivity(),
                repository.getOwner().getLogin(), repository.getName(), release));
        latestCard.setVisibility(View.VISIBLE);
    }

    private void showRepoInfo(@NonNull Repository repository) {

        issueLay.setVisibility(repository.isHasIssues() ? View.VISIBLE :View.GONE);
        // pull requests switched off in the repository settings: no Pulls tile, like github.com
        View pullsTile = getView() == null ? null : getView().findViewById(R.id.pulls_lay);
        if (pullsTile != null) pullsTile.setVisibility(repository.isHasPullRequests() ? View.VISIBLE : View.GONE);
        // open_issues_count includes open pull requests: until they are counted, show the
        // last known split for this repository, or "-" (it used to show 2, then 0)
        int openIssues = repository.getOpenIssuesCount();
        Integer knownPulls = repository.getFullName().equals(pullsRepo) ? pullsKnown : null;
        issuesNumText.setText(openIssues == 0 ? "0" : knownPulls != null
                ? String.valueOf(Math.max(0, openIssues - knownPulls)) : "-");
        countPulls(repository);
        updateReadmeEdit(isReadmeSetted);
        stargazersNumText.setText(String.valueOf(repository.getStargazersCount()));
        forksNumText.setText(String.valueOf(repository.getForksCount()));
        watchersNumText.setText(String.valueOf(repository.getSubscribersCount()));

        String createStr = (repository.isFork() ? getString(R.string.forked_at)
                : getString(R.string.created_at)) + " " + StringUtils.getDateStr(repository.getCreatedAt());
        if(repository.getPushedAt() != null){
            String updateStr = getString(R.string.latest_commit) + " "
                    + StringUtils.getNewsTimeStr(getActivity(), repository.getPushedAt());
            repoCreatedInfoText.setText(String.format("%s, %s", createStr, updateStr));
        } else {
            repoCreatedInfoText.setText(createStr);
        }

        if (repository.isFork() && repository.getParent() != null) {
            forkInfoText.setVisibility(View.VISIBLE);
            forkInfoText.setText(getString(R.string.forked_from)
                    .concat(" ").concat(repository.getParent().getFullName()));
        } else {
            forkInfoText.setVisibility(View.GONE);
        }
        checkFork(repository);

        String fullName = repository.getFullName();
        SpannableStringBuilder spannable = new SpannableStringBuilder(fullName);
        spannable.setSpan(new ForegroundColorSpan(ViewUtils.getAccentColor(getContext())),
                0, fullName.indexOf("/"), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannable.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                ProfileActivity.show(getActivity(), repository.getOwner().getLogin(),
                        repository.getOwner().getAvatarUrl());
            }

            @Override
            public void updateDrawState(TextPaint ds) {
            }
        }, 0, fullName.indexOf("/"), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        repoTitleText.setMovementMethod(LinkMovementMethod.getInstance());
        repoTitleText.setText(spannable);
    }

    /** The pencil next to README; who cannot push to the repository proposes the change. */
    private void updateReadmeEdit(boolean hasReadme) {
        if (readmeEdit == null) return;
        boolean mayEdit = RepoAccess.canPush(repository) || RepoAccess.canPropose(repository);
        readmeEdit.setVisibility(hasReadme && mayEdit ? View.VISIBLE : View.GONE);
    }

    /** Asks GitHub where the README is (README.md, docs/README, ...) and opens the editor. */
    private void editReadme() {
        String owner = repository.getOwner().getLogin();
        String name = repository.getName();
        String branch = branch();
        if (readmeLookup != null) readmeLookup.dispose();
        readmeEdit.setEnabled(false);
        readmeLookup = Single.fromCallable(() -> {
                    String path = Json.str(GitHubApi.call(GitHubApi.service(GitDataService.class)
                            .getReadme(owner, name, branch)), "path");
                    return path == null ? "" : path;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(path -> {
                    if (readmeEdit == null) return;
                    readmeEdit.setEnabled(true);
                    if (StringUtils.isBlank(path)) return;
                    startActivity(RepoAccess.canPush(repository)
                            ? EditFileActivity.editIntent(requireContext(), owner, name, branch, path)
                            : EditFileActivity.proposeIntent(requireContext(), owner, name, branch, path));
                }, error -> {
                    if (readmeEdit == null) return;
                    readmeEdit.setEnabled(true);
                    showErrorToast(ErrorTexts.of(error));
                });
    }

    /**
     * GitHub counts open pull requests as open issues too, so the Issues tile shows
     * open_issues_count minus the open pull requests, like the tabs on github.com.
     */
    /** The last pull request count, and the repository it belongs to. */
    @Nullable private String pullsRepo;
    @Nullable private Integer pullsKnown;

    private void countPulls(@NonNull Repository repository) {
        if (pullsCount != null) pullsCount.dispose();
        pullsStamp = PullChanges.stamp();
        pullsUnknown = false;
        String fullName = repository.getFullName();
        int openIssues = repository.getOpenIssuesCount();
        if (pullsNumText.getText().length() == 0) pullsNumText.setText("-");
        pullsCount = Single.fromCallable(() -> Json.integer(GitHubApi.call(GitHubApi.service(PullService.class)
                        .searchCount("repo:" + fullName + " is:pr is:open")), "total_count"))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(count -> {
                    pullsRepo = fullName;
                    pullsKnown = count;
                    if (pullsNumText == null) return;
                    pullsNumText.setText(String.valueOf(count));
                    issuesNumText.setText(String.valueOf(Math.max(0, openIssues - count)));
                }, error -> {
                    pullsUnknown = !(error instanceof GitHubApi.ApiException);
                    // no count (offline, search limit): the number GitHub gives
                    if (issuesNumText != null && "-".contentEquals(issuesNumText.getText())) {
                        issuesNumText.setText(String.valueOf(openIssues));
                    }
                });
    }

    @Override
    public void onStart() {
        super.onStart();
        NetHelper.INSTANCE.addOnline(whenOnline);
        whenOnline.run(); // the network may have come back while another screen was in front
    }

    @Override
    public void onStop() {
        NetHelper.INSTANCE.removeOnline(whenOnline);
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        // a commit on another screen (e.g. the README edited in Files): show the new README
        if (readmeStamp != 0 && started && RepoChanges.changedSince(readmeStamp)) {
            loadReadme(false);
        }
        if (releaseStamp != 0 && started && ReleaseChanges.changedSince(releaseStamp)) {
            loadLatestRelease(false);
        }
        // back from github.com after turning a fork's workflows on: ask GitHub again
        if (forkState != null && forkState.gatedFiles > 0) {
            checkFork(repository);
        }
        if (pullsStamp != 0 && PullChanges.changedSince(pullsStamp)) {
            countPulls(repository);
        }
    }

    @Override
    public void onDestroyView() {
        if (pullsCount != null) pullsCount.dispose();
        if (readmeLookup != null) readmeLookup.dispose();
        if (readmeLoad != null) readmeLoad.dispose();
        if (latestLoad != null) latestLoad.dispose();
        if (forkCheck != null) forkCheck.dispose();
        if (forkAction != null) forkAction.dispose();
        readmeEdit = null;
        forkSyncBox = null;
        super.onDestroyView();
    }

    private void openPulls() {
        startActivity(PullRequestsActivity.createIntent(requireContext(), repository.getOwner().getLogin(),
                repository.getName(), repository.getPermissions() != null
                        && repository.getPermissions().canTriage()));
    }

    public void onViewClicked(View view) {
        int viewId = view.getId();
        if (viewId == R.id.pulls_lay) {
            openPulls();
        } else if (viewId == R.id.issues_lay) {
            IssuesActivity.showForRepo(getActivity(), repository.getOwner().getLogin(),
                    repository.getName());
        } else if (viewId == R.id.stargazers_lay) {
            if(repository.getStargazersCount() == 0) return;
            UserListActivity.show(getActivity(), UserListFragment.UserListType.STARGAZERS,
                    repository.getOwner().getLogin(),
                    repository.getName());
        } else if (viewId == R.id.froks_lay) {
            if(repository.getForksCount() == 0) return;
            RepoListActivity.showForks(getContext(),
                    repository.getOwner().getLogin(),
                    repository.getName());
        } else if (viewId == R.id.watchers_lay) {
            if(repository.getSubscribersCount() == 0) return;
            UserListActivity.show(getActivity(), UserListFragment.UserListType.WATCHERS,
                    repository.getOwner().getLogin(),
                    repository.getName());
        } else if (viewId == R.id.fork_info_text) {
            RepositoryActivity.show(getActivity(), repository.getParent());
        }
    }

    @Override
    public void onContentChanged(int progress) {
        if (readmeLoader != null) {
            readmeLoader.setProgress(progress);
            if (progress == 100) {
                readmeLoader.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onScrollChanged(boolean reachedTop, int scroll) {
    }

    @Override
    public void onFragmentShowed() {
        super.onFragmentShowed();
        showWhenShown();
    }

    @Override
    public void onRepositoryInfoUpdated(Repository repository) {
        if (getView() == null) requireArguments().putParcelable("repository", repository);
        this.repository = repository;
        if (started && getView() != null) showRepoInfo(repository);
    }

    @Override
    public void onBranchChanged(Branch branch) {
        if (getView() == null) requireArguments().putString("curBranch", branch.getName());
        curBranch = branch.getName();
        started = false;
        showWhenShown();
    }

    @Override
    public void scrollToTop() {
        super.scrollToTop();
        nestedScrollView.scrollTo(0, 0);
    }

    /** Pull down: the repository, its README and the pull request count from GitHub. */
    @Override
    protected PullRefresh createPullRefresh(@NonNull View root) {
        return PullRefresh.wrap(root, this::reloadFromPull).follow(readmeLoader);
    }

    private void reloadFromPull() {
        if (getActivity() instanceof RepositoryActivity) {
            ((RepositoryActivity) getActivity()).reloadRepository();
        }
        loadLatestRelease(false);
        loadReadme(false);
        countPulls(repository);
        checkFork(repository);
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        nestedScrollView = root.findViewById(R.id.scroll_view);
        repoTitleText = root.findViewById(R.id.repo_title_text);
        forkInfoText = root.findViewById(R.id.fork_info_text);
        repoCreatedInfoText = root.findViewById(R.id.repo_created_info_text);
        issuesNumText = root.findViewById(R.id.issues_num_text);
        issueLay = root.findViewById(R.id.issues_lay);
        pullsNumText = root.findViewById(R.id.pulls_num_text);
        stargazersNumText = root.findViewById(R.id.stargazers_num_text);
        forksNumText = root.findViewById(R.id.forks_num_text);
        watchersNumText = root.findViewById(R.id.watchers_num_text);
        readmeTitle = root.findViewById(R.id.readme_title);
        readmeEdit = root.findViewById(R.id.readme_edit);
        readmeEdit.setOnClickListener(v -> editReadme());
        readmeLoader = root.findViewById(R.id.readme_loader);
        webView = root.findViewById(R.id.web_view);
        repoActions = root.findViewById(R.id.repo_actions);
        latestCard = root.findViewById(R.id.latest_release);
        if (repoActions != null) {
            starBn = root.findViewById(R.id.repo_star_bn);
            watchBn = root.findViewById(R.id.repo_watch_bn);
            starBn.setOnClickListener(v -> ((RepositoryActivity) requireActivity()).toggleStar());
            watchBn.setOnClickListener(v -> ((RepositoryActivity) requireActivity()).toggleWatch());
        }
        ViewUtils.setOnClick(root, R.id.issues_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.pulls_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.stargazers_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.froks_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.watchers_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.fork_info_text, v -> onViewClicked(v));
        forkSyncBox = root.findViewById(R.id.fork_sync_box);
        forkSyncText = root.findViewById(R.id.fork_sync_text);
        forkSyncText.setMovementMethod(LinkMovementMethod.getInstance());
        forkSyncButtons = root.findViewById(R.id.fork_sync_buttons);
        forkContributeBn = root.findViewById(R.id.fork_contribute_bn);
        forkSyncBn = root.findViewById(R.id.fork_sync_bn);
        forkContributeBn.setOnClickListener(v -> onContributeClicked());
        forkSyncBn.setOnClickListener(v -> onSyncClicked());
        forkWorkflowsNote = root.findViewById(R.id.fork_workflows_note);
        forkEnableWorkflowsBn = root.findViewById(R.id.fork_enable_workflows_bn);
        forkEnableWorkflowsBn.setOnClickListener(v -> {
            ForkState state = forkState;
            if (state == null) return;
            if (state.gatedFiles > 0) openForkActionsPage(state); else enableForkWorkflows(state, false);
        });
    }

    // ---------------------------------------------------------------------------------
    // Sync fork
    // ---------------------------------------------------------------------------------

    /** A fork branch and its upstream branch, with GitHub's ahead / behind numbers. */
    private static final class ForkState {
        String owner;
        String repo;
        String branch;
        String defaultBranch;
        String parentFullName;
        String upstream;
        int ahead;
        int behind;
        boolean canPush;
        Repository parent;
        /** Workflows GitHub reports as disabled_fork (only read for users who can push). */
        final List<Long> forkDisabled = new ArrayList<>();
        /**
         * A new fork: GitHub lists no workflows at all (total_count 0) although the fork has
         * workflow files, until "I understand my workflows" is pressed on github.com. There is
         * no API for that button (checked in the REST and GraphQL schemas).
         */
        int gatedFiles;

        String label() {
            return ForkSync.label(parentFullName, upstream);
        }

        String upstreamRef() {
            return ForkSync.ownerOf(parentFullName) + ":" + upstream;
        }
    }

    private static boolean canPush(@NonNull Repository repository) {
        return repository.getPermissions() != null
                && (repository.getPermissions().isPush() || repository.getPermissions().isAdmin());
    }

    /**
     * Compares the shown branch of a fork with its upstream branch (always from GitHub).
     * The default branches are read from GitHub too, the kept answer may be older.
     */
    private void checkFork(@Nullable Repository repository) {
        if (forkSyncBox == null) return;
        if (forkCheck != null) forkCheck.dispose();
        Repository parent = repository == null ? null : repository.getParent();
        if (repository == null || !repository.isFork() || parent == null
                || StringUtils.isBlank(parent.getFullName())) {
            forkState = null;
            forkSyncBox.setVisibility(View.GONE);
            return;
        }
        ForkState state = new ForkState();
        state.owner = repository.getOwner().getLogin();
        state.repo = repository.getName();
        state.branch = branch();
        state.parentFullName = parent.getFullName();
        state.parent = parent;
        state.canPush = canPush(repository);
        forkSyncBox.setVisibility(View.VISIBLE);
        forkSyncButtons.setVisibility(View.GONE);
        forkWorkflowsNote.setVisibility(View.GONE);
        forkEnableWorkflowsBn.setVisibility(View.GONE);
        forkSyncText.setText(getString(R.string.fork_checking, state.parentFullName));
        forkCheck = Single.fromCallable(() -> {
                    JsonObject repoJson = GitHubApi.call(GitHubApi.service(RepoSettingsService.class)
                            .getRepo(state.owner, state.repo));
                    String parentFullName = Json.str(repoJson, "parent.full_name");
                    if (StringUtils.isBlank(parentFullName)) throw new NotAForkException();
                    state.parentFullName = parentFullName;
                    state.defaultBranch = Json.str(repoJson, "default_branch");
                    state.upstream = ForkSync.upstreamBranch(state.branch, state.defaultBranch,
                            Json.str(repoJson, "parent.default_branch"));
                    String basehead = ForkSync.basehead(ForkSync.ownerOf(parentFullName), state.upstream, state.branch);
                    JsonObject compare = GitHubApi.call(GitHubApi.service(PullService.class)
                            .compare(state.owner, state.repo, basehead));
                    if (state.canPush) readWorkflows(state);
                    return compare;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    state.ahead = Json.integer(result, "ahead_by");
                    state.behind = Json.integer(result, "behind_by");
                    forkState = state;
                    showForkState(state);
                }, error -> {
                    forkState = null;
                    if (forkSyncBox == null) return;
                    if (state.upstream != null && error instanceof GitHubApi.ApiException
                            && ((GitHubApi.ApiException) error).code == 404) {
                        // no branch with this name upstream: nothing to compare or sync
                        forkSyncText.setText(getString(R.string.fork_no_upstream_branch,
                                state.parentFullName, state.upstream));
                    } else {
                        forkSyncBox.setVisibility(View.GONE);
                    }
                });
    }

    /** GitHub no longer names a parent (the original was deleted or the fork detached). */
    private static final class NotAForkException extends java.io.IOException {
    }

    /** "This branch is 4 commits ahead of and 8 commits behind owner/repo:main.", with links. */
    private void showForkState(@NonNull ForkState state) {
        if (forkSyncBox == null || !isAdded()) return;
        String label = state.label();
        String aheadText = state.ahead > 0 ? getResources().getQuantityString(R.plurals.fork_ahead,
                state.ahead, state.ahead) : null;
        String behindText = state.behind > 0 ? getResources().getQuantityString(R.plurals.fork_behind,
                state.behind, state.behind) : null;
        String text;
        switch (ForkSync.state(state.ahead, state.behind)) {
            case DIVERGED:
                text = getString(R.string.fork_status_both, aheadText, behindText, label);
                break;
            case AHEAD:
                text = getString(R.string.fork_status_one, aheadText, label);
                break;
            case BEHIND:
                text = getString(R.string.fork_status_one, behindText, label);
                break;
            default:
                text = getString(R.string.fork_up_to_date, label);
        }
        SpannableStringBuilder spannable = new SpannableStringBuilder(text);
        if (aheadText != null) {
            // the fork's own commits
            link(spannable, aheadText, () -> CommitsListActivity.showForCompare(requireActivity(),
                    state.owner, state.repo, state.upstreamRef(), state.branch));
        }
        if (behindText != null) {
            // the new commits upstream
            link(spannable, behindText, () -> CommitsListActivity.showForCompare(requireActivity(),
                    state.owner, state.repo, state.branch, state.upstreamRef()));
        }
        link(spannable, label, () -> RepositoryActivity.show(requireContext(), state.parent));
        forkSyncText.setText(spannable);

        forkSyncButtons.setVisibility(state.canPush ? View.VISIBLE : View.GONE);
        String workflowsNote = state.canPush ? workflowsNote(state) : null;
        forkWorkflowsNote.setVisibility(workflowsNote != null ? View.VISIBLE : View.GONE);
        forkEnableWorkflowsBn.setVisibility(workflowsNote != null ? View.VISIBLE : View.GONE);
        if (workflowsNote != null) {
            forkWorkflowsNote.setText(workflowsNote);
            forkEnableWorkflowsBn.setText(state.gatedFiles > 0
                    ? R.string.fork_turn_on_on_github : R.string.fork_enable_workflows);
        }
        if (state.behind > 0) {
            ButtonStyles.filled(forkSyncBn);
        } else {
            ButtonStyles.tonal(forkSyncBn);
        }
    }

    private void link(@NonNull SpannableStringBuilder spannable, @NonNull String part, @NonNull Runnable onClick) {
        int start = spannable.toString().lastIndexOf(part);
        if (start < 0) return;
        int accent = ViewUtils.getAccentColor(requireContext());
        spannable.setSpan(new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                onClick.run();
            }

            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                ds.setColor(accent);
                ds.setUnderlineText(false);
            }
        }, start, start + part.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void onSyncClicked() {
        ForkState state = forkState;
        if (state == null) return;
        String label = state.label();
        if (state.behind == 0) {
            new ScreenDialog.Builder(requireActivity())
                    .setTitle(R.string.fork_sync_title)
                    .setMessage(getString(R.string.fork_not_behind, label))
                    .setPositiveButton(R.string.close, null)
                    .show();
            return;
        }
        String newCommits = getResources().getQuantityString(R.plurals.fork_new_commits,
                state.behind, state.behind);
        AlertDialog.Builder builder = new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.fork_sync_title)
                .setPositiveButton(R.string.fork_update_branch, (d, w) -> syncFork(state))
                .setNegativeButton(R.string.cancel, null);
        if (state.ahead == 0) {
            builder.setMessage(getString(R.string.fork_sync_fast_forward, label, newCommits, state.branch));
        } else {
            String own = getResources().getQuantityString(R.plurals.fork_own_commits, state.ahead, state.ahead);
            builder.setMessage(getString(R.string.fork_sync_diverged, label, newCommits, state.branch, own));
            builder.setNeutralButton(getResources().getQuantityString(R.plurals.fork_discard,
                    state.ahead, state.ahead), (d, w) -> confirmDiscard(state));
        }
        builder.show();
    }

    /** POST merge-upstream: GitHub fast-forwards or merges, or answers 409 for a conflict. */
    private void syncFork(@NonNull ForkState state) {
        if (forkAction != null) forkAction.dispose();
        showProgressDialog(getString(R.string.fork_syncing, state.label()));
        Map<String, Object> body = new HashMap<>();
        body.put("branch", state.branch);
        forkAction = Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(ForkSyncService.class)
                        .mergeUpstream(state.owner, state.repo, body)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    hideProgress();
                    if (!isAdded()) return;
                    String message;
                    // GitHub names the branch it synced from ("owner:branch")
                    String from = Json.str(result, "base_branch");
                    String source = StringUtils.isBlank(from) ? state.label() : from;
                    switch (ForkSync.result(Json.str(result, "merge_type"))) {
                        case FAST_FORWARD:
                            message = getString(R.string.fork_synced_fast_forward, state.branch, source);
                            break;
                        case MERGE:
                            message = getString(R.string.fork_synced_merge, state.branch, source);
                            break;
                        case NONE:
                            message = getString(R.string.fork_synced_none, state.branch, source);
                            break;
                        default:
                            String said = Json.str(result, "message");
                            message = getString(R.string.fork_synced_other,
                                    StringUtils.isBlank(said) ? result.toString() : said);
                    }
                    afterSync(state, message);
                }, error -> {
                    hideProgress();
                    if (!isAdded()) return;
                    if (error instanceof GitHubApi.ApiException && ((GitHubApi.ApiException) error).code == 409) {
                        showConflict(state);
                    } else {
                        showErrorToast(ErrorTexts.of(error));
                    }
                });
    }

    private void showConflict(@NonNull ForkState state) {
        AlertDialog.Builder builder = new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.fork_conflict_title)
                .setMessage(getString(R.string.fork_conflict_message, state.label(), state.branch))
                .setPositiveButton(R.string.fork_open_on_github, (d, w) -> AppOpener.openInCustomTabsOrBrowser(requireContext(),
                        ForkSync.conflictUrl(state.owner + "/" + state.repo, state.branch,
                                state.parentFullName, state.upstream)))
                .setNegativeButton(R.string.close, null);
        if (state.ahead > 0) {
            builder.setNeutralButton(getResources().getQuantityString(R.plurals.fork_discard,
                    state.ahead, state.ahead), (d, w) -> confirmDiscard(state));
        }
        builder.show();
    }

    private void confirmDiscard(@NonNull ForkState state) {
        new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.fork_discard_title)
                .setMessage(getResources().getQuantityString(R.plurals.fork_discard_message,
                        state.ahead, state.ahead, state.branch, state.label()))
                .setPositiveButton(getResources().getQuantityString(R.plurals.fork_discard,
                        state.ahead, state.ahead), (d, w) -> discard(state))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Discard: the branch is set to the upstream branch's newest commit (forks share their
     * objects with upstream), like github.com and "gh repo sync --force". The commit is read
     * again right before, so the branch gets what upstream has NOW.
     */
    private void discard(@NonNull ForkState state) {
        if (forkAction != null) forkAction.dispose();
        showProgressDialog(getString(R.string.fork_syncing, state.label()));
        String basehead = ForkSync.basehead(ForkSync.ownerOf(state.parentFullName), state.upstream, state.branch);
        forkAction = Single.fromCallable(() -> {
                    String sha = Json.str(GitHubApi.call(GitHubApi.service(PullService.class)
                            .compare(state.owner, state.repo, basehead)), "base_commit.sha");
                    if (StringUtils.isBlank(sha)) throw new java.io.IOException("GitHub did not name the upstream commit.");
                    Map<String, Object> body = new HashMap<>();
                    body.put("sha", sha);
                    body.put("force", true);
                    return GitHubApi.call(GitHubApi.service(GitDataService.class)
                            .updateBranchRef(state.owner, state.repo, RepoCommitter.encode(state.branch), body));
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    hideProgress();
                    if (!isAdded()) return;
                    afterSync(state, getString(R.string.fork_synced_discard, state.branch, state.label()));
                }, error -> {
                    hideProgress();
                    if (!isAdded()) return;
                    showErrorToast(ErrorTexts.of(error));
                });
    }

    /** After a sync: everything reloads from GitHub, then Actions is one tap away (builds). */
    private void afterSync(@NonNull ForkState state, @NonNull String message) {
        RepoChanges.markChanged();
        PullRefresh.freshFromNow();
        if (getActivity() instanceof RepositoryActivity) {
            ((RepositoryActivity) getActivity()).reloadRepository();
        }
        if (getView() != null) {
            loadReadme(false);
            checkFork(repository);
        }
        AlertDialog.Builder builder = new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.fork_synced_title)
                .setNegativeButton(R.string.close, null);
        String note = workflowsNote(state);
        if (note != null && state.gatedFiles > 0) {
            // a new fork: only github.com can turn its workflows on
            builder.setMessage(message + "\n\n" + note)
                    .setPositiveButton(R.string.fork_turn_on_on_github, (d, w) -> openForkActionsPage(state))
                    .setNeutralButton(R.string.fork_open_actions, (d, w) -> openActions(state));
        } else if (note != null) {
            // workflows GitHub reports as disabled_fork: the API can turn them on
            builder.setMessage(message + "\n\n" + note)
                    .setPositiveButton(R.string.fork_enable_workflows, (d, w) -> enableForkWorkflows(state, true))
                    .setNeutralButton(R.string.fork_open_actions, (d, w) -> openActions(state));
        } else {
            builder.setMessage(message)
                    .setPositiveButton(R.string.fork_open_actions, (d, w) -> openActions(state));
        }
        builder.show();
    }

    private void openActions(@NonNull ForkState state) {
        if (!isAdded()) return;
        ActionsActivity.show(requireActivity(), state.owner, state.repo, state.defaultBranch, state.canPush);
    }

    /**
     * Reads the fork's workflows: ids of disabled_fork ones (the API can enable them), and when
     * GitHub lists none at all, how many workflow files the fork has (the github.com gate).
     * Errors leave both empty: no note, the sync still works.
     */
    private static void readWorkflows(@NonNull ForkState state) {
        try {
            int total = 0;
            for (int page = 1; page <= 3; page++) {
                JsonObject answer = GitHubApi.call(GitHubApi.service(ActionsService.class)
                        .listWorkflows(state.owner, state.repo, 100, page));
                if (page == 1) total = Json.integer(answer, "total_count");
                com.google.gson.JsonElement items = Json.get(answer, "workflows");
                int count = 0;
                if (items != null && items.isJsonArray()) {
                    for (com.google.gson.JsonElement e : items.getAsJsonArray()) {
                        if (!e.isJsonObject()) continue;
                        count++;
                        if (WorkflowStates.DISABLED_FORK.equals(Json.str(e.getAsJsonObject(), "state"))) {
                            state.forkDisabled.add(Json.lng(e.getAsJsonObject(), "id"));
                        }
                    }
                }
                if (count < 100) break;
            }
            if (total == 0) state.gatedFiles = workflowFiles(state.owner, state.repo);
        } catch (java.io.IOException ignored) {
            // Actions not reachable (turned off, no access)
        }
    }

    /** .yml / .yaml files in .github/workflows of the default branch (404 = none). */
    private static int workflowFiles(@NonNull String owner, @NonNull String repo) {
        try {
            com.google.gson.JsonElement folder = GitHubApi.call(GitHubApi.service(IssueService.class)
                    .getContents(owner, repo, ".github/workflows"));
            if (folder == null || !folder.isJsonArray()) return 0;
            int files = 0;
            for (com.google.gson.JsonElement e : folder.getAsJsonArray()) {
                if (!e.isJsonObject() || !"file".equals(Json.str(e.getAsJsonObject(), "type"))) continue;
                String name = Json.str(e.getAsJsonObject(), "name");
                if (name != null && (name.endsWith(".yml") || name.endsWith(".yaml"))) files++;
            }
            return files;
        } catch (java.io.IOException e) {
            return 0;
        }
    }

    /** The note under the buttons, or null when nothing is off. */
    @Nullable
    private String workflowsNote(@NonNull ForkState state) {
        if (state.gatedFiles > 0) {
            return getResources().getQuantityString(R.plurals.fork_workflows_gated,
                    state.gatedFiles, state.gatedFiles);
        }
        if (!state.forkDisabled.isEmpty()) {
            return getResources().getQuantityString(R.plurals.fork_workflows_off,
                    state.forkDisabled.size(), state.forkDisabled.size());
        }
        return null;
    }

    /** github.com/{fork}/actions in a Custom Tab or the browser (OpenHub may own github.com links). */
    private void openForkActionsPage(@NonNull ForkState state) {
        if (!isAdded()) return;
        AppOpener.openInCustomTabsOrBrowser(requireContext(), "https://github.com/" + state.owner + "/" + state.repo + "/actions");
    }

    /**
     * PUT .../enable for every disabled_fork workflow, then each one is read again: the toast
     * says how many GitHub reports as active (never assumed).
     */
    private void enableForkWorkflows(@NonNull ForkState state, boolean thenOpenActions) {
        if (state.forkDisabled.isEmpty()) return;
        if (forkAction != null) forkAction.dispose();
        showProgressDialog(getString(R.string.fork_enabling_workflows));
        List<Long> ids = new ArrayList<>(state.forkDisabled);
        forkAction = Single.fromCallable(() -> {
                    ActionsService service = GitHubApi.service(ActionsService.class);
                    for (long id : ids) GitHubApi.call(service.enableWorkflow(state.owner, state.repo, id));
                    int active = 0;
                    for (long id : ids) {
                        String now = Json.str(GitHubApi.call(service.getWorkflow(state.owner, state.repo, id)), "state");
                        if ("active".equals(now)) active++;
                    }
                    return active;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(active -> {
                    hideProgress();
                    WorkflowChanges.markChanged();
                    if (!isAdded()) return;
                    String text = getString(R.string.fork_workflows_enabled, active, ids.size());
                    if (active == ids.size()) showSuccessToast(text); else showWarningToast(text);
                    if (getView() != null) checkFork(repository);
                    if (thenOpenActions && active > 0) openActions(state);
                }, error -> {
                    hideProgress();
                    WorkflowChanges.markChanged();
                    if (!isAdded()) return;
                    showErrorToast(ErrorTexts.of(error));
                    if (getView() != null) checkFork(repository);
                });
    }

    private void onContributeClicked() {
        ForkState state = forkState;
        if (state == null) return;
        if (state.ahead == 0) {
            new ScreenDialog.Builder(requireActivity())
                    .setTitle(R.string.fork_contribute)
                    .setMessage(getString(R.string.fork_not_ahead, state.label()))
                    .setPositiveButton(R.string.close, null)
                    .show();
            return;
        }
        String own = getResources().getQuantityString(R.plurals.fork_own_commits, state.ahead, state.ahead);
        new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.fork_contribute)
                .setMessage(getString(R.string.fork_contribute_message, state.branch, own, state.label()))
                .setPositiveButton(R.string.fork_open_pull, (d, w) -> startActivity(
                        NewPullRequestActivity.createIntent(requireContext(), state.owner, state.repo)
                                .putExtra("targetFullName", state.parentFullName)
                                .putExtra("base", state.upstream)
                                .putExtra("head", state.branch)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void hideProgress() {
        try {
            dismissProgressDialog();
        } catch (RuntimeException ignored) {
            // the fragment was rebuilt: no dialog to close
        }
    }
}
