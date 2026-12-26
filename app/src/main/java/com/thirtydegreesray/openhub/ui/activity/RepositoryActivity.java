package com.thirtydegreesray.openhub.ui.activity;

import android.Manifest;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.Bookmark;
import com.thirtydegreesray.openhub.dao.Trace;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Branch;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.ui.activity.base.PagerActivity;
import com.thirtydegreesray.openhub.ui.adapter.BranchesAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.adapter.base.FragmentPagerModel;
import com.thirtydegreesray.openhub.ui.adapter.base.FragmentViewPagerAdapter;
import com.thirtydegreesray.openhub.ui.fragment.ActivityFragment;
import com.thirtydegreesray.openhub.ui.fragment.CommitsFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepoFilesFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepoInfoFragment;
import com.thirtydegreesray.openhub.ui.widget.HeaderBelowToolbar;
import com.thirtydegreesray.openhub.ui.widget.LoadFailed;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AccountChanges;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GitHubLinks;
import com.thirtydegreesray.openhub.util.LocalChanges;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.ReleaseWatcher;
import com.thirtydegreesray.openhub.util.RepoChanges;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;
import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Created by ThirtyDegreesRay on 2017/8/9 21:39:20
 */
public class RepositoryActivity extends PagerActivity {

    public static void show(@NonNull Context activity, @NonNull String owner,
                            @NonNull String repoName) {
        Intent intent = createIntent(activity, owner, repoName);
        activity.startActivity(intent);
    }

    public static void show(@NonNull Context activity, @NonNull Repository repository) {
        Intent intent = new Intent(activity, RepositoryActivity.class);
        intent.putExtra("repository", repository);
        activity.startActivity(intent);
    }

    public static Intent createIntent(@NonNull Context activity, @NonNull String owner,
                            @NonNull String repoName) {
        return new Intent(activity, RepositoryActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("owner", owner)
                        .put("repoName", GitHubLinks.stripGit(repoName))
                        .build());
    }

    private static final String EXTRA_FILES_BRANCH = "filesBranch";
    private static final String EXTRA_FILES_PATH = "filesPath";

    /** Opens the Files tab at a folder of a branch (github.com/owner/repo/tree/branch/folder). */
    public static Intent createFilesIntent(@NonNull Context context, @NonNull String owner,
                                           @NonNull String repoName, @Nullable String branch,
                                           @Nullable String path) {
        return createIntent(context, owner, repoName)
                .putExtra(EXTRA_FILES_BRANCH, branch == null ? "" : branch)
                .putExtra(EXTRA_FILES_PATH, path == null ? "" : path);
    }

    @AutoAccess Repository repository;
    @AutoAccess String owner;
    @AutoAccess(dataName = "repoName") String name;
    /** The branch or tag on the screen. */
    @AutoAccess Branch curBranch;
    /** This visit is in the history already. */
    @AutoAccess boolean isTraceSaved;

    /** Null until GitHub said it: then the menu does not offer them. */
    @Nullable private Boolean starred;
    @Nullable private Boolean watched;
    /** GitHub was not reached when it was asked for them: asked again when the network is back. */
    private boolean starUnknown;
    private boolean watchUnknown;
    private final Runnable whenOnline = () -> {
        if (starUnknown) checkStar();
        if (watchUnknown) checkWatch();
    };
    private boolean bookmarked;
    @Nullable private Disposable loading;
    private final CompositeDisposable actions = new CompositeDisposable();

    ImageView userImageViewBg;
    ProgressBar loader;
    TextView repoName;
    TextView desc;
    TextView info;

    @Nullable
    @Override
    protected int getContentView() {
        return R.layout.activity_repository;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if(repository != null){
            getMenuInflater().inflate(R.menu.menu_repository, menu);
            MenuItem starItem = menu.findItem(R.id.action_star);
            MenuItem bookmark = menu.findItem(R.id.action_bookmark);
            starItem.setVisible(starred != null);
            starItem.setTitle(Boolean.TRUE.equals(starred) ? R.string.unstar : R.string.star);
            starItem.setIcon(Boolean.TRUE.equals(starred) ?
                    R.drawable.ic_star_title : R.drawable.ic_un_star_title);
            menu.findItem(R.id.action_watch).setVisible(watched != null);
            menu.findItem(R.id.action_watch).setTitle(Boolean.TRUE.equals(watched) ?
                    R.string.unwatch : R.string.watch);
            // GitHub also forks a fork, only not into the account that has it
            menu.findItem(R.id.action_fork).setVisible(!repository.getOwner().getLogin()
                    .equalsIgnoreCase(AppData.INSTANCE.getLoggedUser().getLogin()));
            menu.findItem(R.id.action_watch_releases).setChecked(ReleaseWatcher.isWatched(this,
                    getRepoFullName()));
            bookmark.setTitle(bookmarked ?
                    getString(R.string.remove_bookmark) : getString(R.string.bookmark));
            menu.findItem(R.id.action_wiki).setVisible(repository.isHasWiki());
            menu.findItem(R.id.action_discussions).setVisible(repository.isHasDiscussions());
            menu.findItem(R.id.action_pulls).setVisible(repository.isHasPullRequests());
            menu.findItem(R.id.action_repo_settings).setVisible(repository.getPermissions() != null
                    && repository.getPermissions().isAdmin());
            // alerts are for people who can push; secrets for admins
            menu.findItem(R.id.action_security).setVisible(repository.getPermissions() != null
                    && (repository.getPermissions().isPush() || repository.getPermissions().isAdmin()));
        }
        return true;
    }

    /** Reopens the repository after its settings changed; closes it when it is gone. */
    private final androidx.activity.result.ActivityResultLauncher<Intent> settingsLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts
                    .StartActivityForResult(), result -> {
                int code = result.getResultCode();
                if (code == RepoSettingsActivity.RESULT_GONE) {
                    finish();
                } else if (code == RepoSettingsActivity.RESULT_MOVED && result.getData() != null) {
                    RepositoryActivity.show(this, result.getData().getStringExtra("owner"),
                            result.getData().getStringExtra("repo"));
                    finish();
                } else if (code == RESULT_OK) {
                    RepositoryActivity.show(this, repository.getOwner().getLogin(),
                            repository.getName());
                    finish();
                }
            });

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        toolbar.setTitleTextAppearance(getActivity(), R.style.Toolbar_TitleText);
        toolbar.setSubtitleTextAppearance(getActivity(), R.style.Toolbar_Subtitle);
        setToolbarBackEnable();
        // the name is a text view in the header, so it can take several lines
        if (toolbarLayout != null) toolbarLayout.setTitleEnabled(false);
        setToolbarTitle(repository != null ? repository.getName() : name);
        // ...and not a second time in the toolbar above it
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayShowTitleEnabled(false);
        repoName.setText(repository != null ? repository.getName() : name);
        HeaderBelowToolbar.keep(toolbarLayout, toolbar, findViewById(R.id.repo_header_info));
        if (repository != null) {
            owner = repository.getOwner().getLogin();
            name = repository.getName();
            // rebuilt after a rotation: the chosen branch stays
            if (curBranch == null) curBranch = new Branch(repository.getDefaultBranch());
            showRepo(repository);
        }
        load(true);
    }

    @Override
    protected void initActivity() {
        super.initActivity();
        pagerAdapter = new FragmentViewPagerAdapter(this);
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.dispose();
        actions.clear();
        super.onDestroy();
    }

    // ---- GitHub

    @NonNull
    private static RepoService service() {
        return GitHubApi.service(RepoService.class);
    }

    private void load(boolean keptFirst) {
        if (loading != null) loading.dispose();
        // only an empty screen shows that it is waiting; the Info tab has its own sign
        if (repository == null) loader.setVisibility(View.VISIBLE);
        loading = Loads.of(force -> service().getRepoInfo(force, owner, name), keptFirst).subscribe(answer -> {
            loader.setVisibility(View.GONE);
            repositoryLoaded(answer.body());
        }, error -> {
            loader.setVisibility(View.GONE);
            if (repository != null) showErrorToast(ErrorTexts.of(error));
            else if (error instanceof HttpPageNoFoundError) showRepoNotFound();
            else LoadFailed.show(this, ErrorTexts.of(error), () -> load(true));
        });
        checkStarAndWatch();
    }

    private void repositoryLoaded(@NonNull Repository loaded) {
        String oldDefault = repository == null ? null : repository.getDefaultBranch();
        repository = loaded;
        String branch = repository.getDefaultBranch();
        // the default branch became another one while it was on the screen
        boolean moved = curBranch != null && curBranch.getName().equals(oldDefault) && !branch.equals(oldDefault);
        if (curBranch == null || moved) curBranch = new Branch(branch);
        showRepo(repository);
        if (moved) noticeBranchChanged(curBranch);
        saveTrace();
    }

    /** 204: yes, 404: no. On any other answer the menu keeps silent about it. */
    private static boolean yes(@NonNull Observable<Response<ResponseBody>> question) throws IOException {
        try {
            GitHubApi.call(question);
            return true;
        } catch (GitHubApi.ApiException e) {
            if (e.code == 404) return false;
            throw e;
        }
    }

    /** Null until GitHub answered, and while it is being changed. */
    @Nullable
    public Boolean isStarred() {
        return starred;
    }

    @Nullable
    public Boolean isWatched() {
        return watched;
    }

    public void toggleStar() {
        if (starred != null) star(!starred);
    }

    public void toggleWatch() {
        if (watched != null) watch(!watched);
    }

    private void starWatchChanged() {
        invalidateOptionsMenu();
        for (FragmentPagerModel model : pagerAdapter.getPagerList()) {
            if (model.getFragment() instanceof RepositoryListener) {
                ((RepositoryListener) model.getFragment()).onStarWatchChanged();
            }
        }
    }

    private void checkStarAndWatch() {
        if (starred == null) checkStar();
        if (watched == null) checkWatch();
    }

    private void checkStar() {
        starUnknown = false;
        actions.add(inBackground(() -> yes(service().checkRepoStarred(owner, name))).subscribe(answer -> {
            starred = answer;
            starWatchChanged();
        }, error -> starUnknown = !(error instanceof GitHubApi.ApiException)));
    }

    private void checkWatch() {
        watchUnknown = false;
        actions.add(inBackground(() -> yes(service().checkRepoWatched(owner, name))).subscribe(answer -> {
            watched = answer;
            starWatchChanged();
        }, error -> watchUnknown = !(error instanceof GitHubApi.ApiException)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        NetHelper.INSTANCE.addOnline(whenOnline);
        whenOnline.run(); // the network may have come back while another screen was in front
    }

    @Override
    protected void onStop() {
        NetHelper.INSTANCE.removeOnline(whenOnline);
        super.onStop();
    }

    @NonNull
    private static <T> Single<T> inBackground(@NonNull Callable<T> work) {
        return Single.fromCallable(work).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread());
    }

    /** The star changes only when GitHub has answered (no state the server did not confirm). */
    private void star(boolean star) {
        starred = null;
        starWatchChanged();
        actions.add(inBackground(() -> {
            GitHubApi.call(star ? service().starRepo(owner, name) : service().unstarRepo(owner, name));
            return true;
        }).subscribe(done -> {
            starred = star;
            AccountChanges.markStars(); // the Starred list reloads when it is shown again
            starWatchChanged();
            showSuccessToast(getString(star ? R.string.starred : R.string.unstarred));
            countStars();
        }, error -> {
            showErrorToast(ErrorTexts.of(error));
            checkStarAndWatch();
        }));
    }

    /** The new number of stars, as GitHub counts it. */
    private void countStars() {
        if (repository == null) return;
        PullRefresh.freshFromNow();
        actions.add(inBackground(() -> GitHubApi.call(service().getRepoInfo(true, owner, name)))
                .subscribe(this::repositoryLoaded, error -> { })); // the old number stays until a reload
    }

    private void watch(boolean watch) {
        watched = null;
        starWatchChanged();
        actions.add(inBackground(() -> {
            GitHubApi.call(watch ? service().watchRepo(owner, name) : service().unwatchRepo(owner, name));
            return true;
        }).subscribe(done -> {
            watched = watch;
            starWatchChanged();
            showSuccessToast(getString(watch ? R.string.watched : R.string.unwatched));
        }, error -> {
            showErrorToast(ErrorTexts.of(error));
            checkStarAndWatch();
        }));
    }

    /** Something behind the progress dialog. */
    private <T> void work(@NonNull Callable<T> work, @NonNull Consumer<T> done) {
        showProgressDialog(getString(R.string.please_wait));
        actions.add(inBackground(work).subscribe(answer -> {
            dismissProgressDialog();
            done.accept(answer);
        }, error -> {
            dismissProgressDialog();
            showErrorToast(ErrorTexts.of(error));
        }));
    }

    private void createFork() {
        work(() -> GitHubApi.call(service().createFork(owner, name)), fork -> {
            AccountChanges.markRepos();
            showSuccessToast(getString(R.string.forked));
            RepositoryActivity.show(this, fork);
        });
    }

    // ---- branches

    private static final int BRANCH_PAGES = 10;
    @Nullable private ArrayList<Branch> branches;
    private long branchesStamp;

    private void chooseBranch() {
        // a branch was created, renamed or deleted elsewhere in the app: load the list again
        if (branches != null && !RepoChanges.changedSince(branchesStamp)) {
            showBranchesAndTags(branches);
            return;
        }
        branchesStamp = RepoChanges.stamp();
        work(() -> {
            ArrayList<Branch> all = allPages(page -> service().getBranches(owner, name, page));
            ArrayList<Branch> tags = allPages(page -> service().getTags(owner, name, page));
            for (Branch tag : tags) tag.setBranch(false);
            all.addAll(tags);
            return all;
        }, all -> {
            branches = all;
            showBranchesAndTags(all);
        });
    }

    private interface Page {
        @NonNull
        Observable<Response<ArrayList<Branch>>> get(int page);
    }

    @NonNull
    private static ArrayList<Branch> allPages(@NonNull Page pages) throws IOException {
        ArrayList<Branch> all = new ArrayList<>();
        for (int page = 1; page <= BRANCH_PAGES; page++) {
            Response<ArrayList<Branch>> answer = GitHubApi.response(pages.get(page));
            if (answer.body() != null) all.addAll(answer.body());
            if (!Loads.hasNextPage(answer)) break;
        }
        return all;
    }

    @NonNull
    private String sourceUrl(@NonNull String ending) {
        return "https://github.com/" + owner + "/" + name + "/archive/refs/"
                + (curBranch.isBranch() ? "heads/" : "tags/") + GitHubLinks.encodePath(curBranch.getName()) + ending;
    }

    @NonNull
    private String sourceName(@NonNull String ending) {
        return name + "-" + curBranch.getName() + ending;
    }

    // ---- this phone

    @NonNull
    private AppDatabase database() {
        return AppApplication.get().getDatabase();
    }

    private void bookmark(boolean bookmark) {
        Bookmark kept = database().bookmarkDao().findByRepo(repository.getId());
        if (bookmark && kept == null) {
            kept = new Bookmark(UUID.randomUUID().toString());
            kept.setType("repo");
            kept.setRepoId((long) repository.getId());
            kept.setMarkTime(new Date());
            database().bookmarkDao().insert(kept);
        } else if (!bookmark && kept != null) {
            database().bookmarkDao().delete(kept);
        }
        bookmarked = bookmark;
        LocalChanges.markBookmarks();
    }

    /** One visit in the history, and the newest data for the lists of this phone. */
    private void saveTrace() {
        AppDatabase db = database();
        db.runInTransaction(() -> {
            if (!isTraceSaved) {
                Date now = new Date();
                Trace trace = db.traceDao().findByRepo(repository.getId());
                if (trace == null) {
                    trace = new Trace(UUID.randomUUID().toString());
                    trace.setType("repo");
                    trace.setRepoId((long) repository.getId());
                    trace.setStartTime(now);
                    trace.setLatestTime(now);
                    trace.setTraceNum(1);
                    db.traceDao().insert(trace);
                } else {
                    trace.setTraceNum((trace.getTraceNum() == null ? 0 : trace.getTraceNum()) + 1);
                    trace.setLatestTime(now);
                    db.traceDao().update(trace);
                }
            }
            db.localRepoDao().save(repository.toLocalRepo());
        });
        isTraceSaved = true;
        LocalChanges.markHistory();
    }

    // ---- menu

    /** In the Matrix bar: the repository name (the header's title is turned off). */
    @Override
    protected String matrixBarTitle() {
        return repository != null ? repository.getName() : name;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_star) {
            toggleStar();
            return true;
        } else if (itemId == R.id.action_branch) {
            chooseBranch();
            return true;
        } else if (itemId == R.id.action_share) {
            AppOpener.shareText(getActivity(), repository.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_open_in_browser) {
            AppOpener.openInCustomTabsOrBrowser(getActivity(), repository.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_copy_url) {
            AppUtils.copyToClipboard(getActivity(), repository.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_copy_clone_url) {
            AppUtils.copyToClipboard(getActivity(), repository.getCloneUrl());
            return true;
        } else if (itemId == R.id.action_watch) {
            toggleWatch();
            return true;
        } else if (itemId == R.id.action_fork) {
            forkRepo();
            return true;
        } else if (itemId == R.id.action_watch_releases) {
            toggleReleaseNotifications(item);
            return true;
        } else if (itemId == R.id.action_latest_release) {
            ReleaseInfoActivity.showLatest(getActivity(),
                    repository.getOwner().getLogin(),
                    repository.getName());
            return true;
        } else if (itemId == R.id.action_releases) {
            showReleases();
            return true;
        } else if (itemId == R.id.action_tags) {
            startActivity(TagsActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName()));
            return true;
        } else if (itemId == R.id.action_actions) {
            boolean canRun = repository.getPermissions() != null
                    && (repository.getPermissions().isPush() || repository.getPermissions().isAdmin());
            ActionsActivity.show(getActivity(), repository.getOwner().getLogin(),
                    repository.getName(), repository.getDefaultBranch(), canRun);
            return true;
        } else if (itemId == R.id.action_insights) {
            boolean canPush = repository.getPermissions() != null
                    && (repository.getPermissions().isPush() || repository.getPermissions().isAdmin());
            startActivity(InsightsActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName(), canPush));
            return true;
        } else if (itemId == R.id.action_security) {
            startActivity(SecurityActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName(), repository.getPermissions() != null
                            && repository.getPermissions().isAdmin()));
            return true;
        } else if (itemId == R.id.action_pulls) {
            startActivity(PullRequestsActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName(), repository.getPermissions() != null
                            && repository.getPermissions().canTriage()));
            return true;
        } else if (itemId == R.id.action_search_code) {
            startActivity(CodeSearchActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName()));
            return true;
        } else if (itemId == R.id.action_milestones) {
            boolean canWrite = repository.getPermissions() != null
                    && (repository.getPermissions().isPush() || repository.getPermissions().isAdmin());
            startActivity(MilestonesActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName(), canWrite));
            return true;
        } else if (itemId == R.id.action_discussions) {
            startActivity(DiscussionsActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName()));
            return true;
        } else if (itemId == R.id.action_compare) {
            startActivity(CompareActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName(), null, null));
            return true;
        } else if (itemId == R.id.action_branches) {
            startActivity(BranchesActivity.createIntent(this, repository.getOwner().getLogin(),
                    repository.getName()));
            return true;
        } else if (itemId == R.id.action_repo_settings) {
            settingsLauncher.launch(RepoSettingsActivity.createIntent(this,
                    repository.getOwner().getLogin(), repository.getName()));
            return true;
        } else if (itemId == R.id.action_wiki) {
            startActivity(WikiPageActivity.createIntent(this,
                    repository.getOwner().getLogin(),
                    repository.getName(), "Home", false));
            return true;
        } else if (itemId == R.id.action_download_source_zip) {
            AppOpener.startDownload(getActivity(), sourceUrl(".zip"),
                    sourceName(".zip"));
            return true;
        } else if (itemId == R.id.action_download_source_tar) {
            AppOpener.startDownload(getActivity(), sourceUrl(".tar.gz"),
                    sourceName(".tar.gz"));
            return true;
        } else if (itemId == R.id.action_bookmark) {
            bookmark(!bookmarked);
            invalidateOptionsMenu();
            showSuccessToast(bookmarked ?
                    getString(R.string.bookmark_saved) : getString(R.string.bookmark_removed));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showRepoNotFound() {
        String fullName = owner + "/" + name;
        new ScreenDialog.Builder(getActivity())
                .setTitle(R.string.repo_not_found_title)
                .setMessage(getString(R.string.repo_not_found_message, fullName))
                .setPositiveButton(R.string.open_in_browser, (dialog, which) -> {
                    AppOpener.openInCustomTabsOrBrowser(getActivity(), "https://github.com/" + fullName);
                    finish();
                })
                .setNegativeButton(R.string.close, (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void showRepo(@NonNull Repository repo) {
        bookmarked = database().bookmarkDao().findByRepo(repo.getId()) != null;
        repoName.setText(repo.getName());
        desc.setText(repo.getDescription());
        String language = StringUtils.isBlank(repo.getLanguage()) ?
                getString(R.string.unknown) : repo.getLanguage();
        // GitHub counts the size of a new repository later (it reports 0 until then)
        String size = repo.getSize() == 0 ? getString(R.string.repo_size_pending)
                : StringUtils.getSizeString(repo.getSize() * 1024L);
        info.setText(getString(R.string.repo_info_line, language, size));

        if (pagerAdapter.getCount() == 0) {
            pagerAdapter.setPagerList(FragmentPagerModel
                    .createRepoPagerList(getActivity(), repo, curBranch.getName(), getFragments()));
            tabLayout.setVisibility(View.VISIBLE);
            setupPager();
            showFirstPager();
            openFilesFromLink(repo);

            GlideApp.with(getActivity())
                    .load(repo.getOwner().getAvatarUrl())
                    .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                    .into(userImageViewBg);
        } else {
            noticeRepositoryUpdated(repo);
        }
        invalidateOptionsMenu();
    }

    /** A tree link: switch to its branch and show its folder in the Files tab (once). */
    private void openFilesFromLink(@NonNull Repository repo) {
        if (!getIntent().hasExtra(EXTRA_FILES_PATH)) return;
        String branch = getIntent().getStringExtra(EXTRA_FILES_BRANCH);
        String path = getIntent().getStringExtra(EXTRA_FILES_PATH);
        getIntent().removeExtra(EXTRA_FILES_BRANCH);
        getIntent().removeExtra(EXTRA_FILES_PATH);
        if (!StringUtils.isBlank(branch) && !branch.equals(repo.getDefaultBranch())) {
            curBranch = new Branch(branch);
            noticeBranchChanged(curBranch);
        }
        Fragment files = pagerAdapter.getPagerList().get(1).getFragment();
        if (files instanceof RepoFilesFragment) {
            ((RepoFilesFragment) files).openFolder(path == null ? "" : path);
        }
        viewPager.setCurrentItem(1, false);
    }

    private void showBranchesAndTags(@NonNull ArrayList<Branch> list) {
        BranchesAdapter branchesAdapter = new BranchesAdapter(getActivity(), curBranch.getName());
        branchesAdapter.setData(list);

        final RecyclerView recyclerView = new RecyclerView(getActivity());
        recyclerView.setLayoutManager(new LinearLayoutManager(getActivity()));
        recyclerView.setAdapter(branchesAdapter);

        final AlertDialog alertDialog = new ScreenDialog.Builder(getActivity())
                .setCancelable(true)
                .setTitle(getString(R.string.select_branch))
                .setView(recyclerView)
                .setNegativeButton(getString(R.string.cancel), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.cancel();
                    }
                })
                .show();

        branchesAdapter.setOnItemClickListener(new BaseViewHolder.OnItemClickListener() {
            @Override
            public void onItemClick(int position, @NonNull View view) {
                Branch branch = list.get(position);
                curBranch = branch;
                noticeBranchChanged(branch);
                alertDialog.dismiss();
            }
        });
    }

    private void forkRepo(){
        new ScreenDialog.Builder(getActivity())
                .setCancelable(true)
                .setTitle(R.string.warning_dialog_tile)
                .setMessage(R.string.fork_warning_msg)
                .setNegativeButton(R.string.cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.cancel();
                    }
                })
                .setPositiveButton(R.string.fork, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        createFork();
                    }
                }).show();
    }

    private String getRepoFullName() {
        return ReleaseWatcher.key(repository.getOwner().getLogin(),
                repository.getName());
    }

    private void toggleReleaseNotifications(MenuItem item) {
        String fullName = getRepoFullName();
        boolean watch = !ReleaseWatcher.isWatched(this, fullName);
        ReleaseWatcher.setWatched(this, fullName, watch);
        item.setChecked(watch);
        if (watch) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
            }
            showSuccessToast(getString(R.string.watch_releases_on, fullName));
        } else {
            showInfoToast(getString(R.string.watch_releases_off, fullName));
        }
    }

    private void showReleases(){
        ReleasesActivity.show(getActivity(), repository.getOwner().getLogin(),
                repository.getName());
    }

    private void noticeBranchChanged(Branch branch){
        for(FragmentPagerModel pagerModel : pagerAdapter.getPagerList()){
            if(pagerModel.getFragment() instanceof RepositoryListener){
                ((RepositoryListener)pagerModel.getFragment()).onBranchChanged(branch);
            }
        }
    }

    private void noticeRepositoryUpdated(Repository repository){
        for(FragmentPagerModel pagerModel : pagerAdapter.getPagerList()){
            if(pagerModel.getFragment() instanceof RepositoryListener){
                ((RepositoryListener)pagerModel.getFragment()).onRepositoryInfoUpdated(repository);
            }
        }
    }

    public interface RepositoryListener{
        void onRepositoryInfoUpdated(Repository repository);
        void onBranchChanged(Branch branch);
        /** GitHub answered whether the repository is starred or watched, or was asked to change it. */
        default void onStarWatchChanged() {
        }
    }

    /** RepoChanges when this screen last showed the repository. */
    private long repoStamp = RepoChanges.stamp();

    @Override
    protected void onResume() {
        super.onResume();
        // a commit on another screen (file edited, uploaded, deleted, PR merged): the header
        // ("Latest commit", size, language) and the Info tab show the new state
        if (RepoChanges.changedSince(repoStamp) && repository != null) {
            repoStamp = RepoChanges.stamp();
            load(false);
        }
    }

    /** Loads the repository again from GitHub (pull down on the Info tab). */
    public void reloadRepository() {
        if (repository == null) return;
        repoStamp = RepoChanges.stamp();
        load(false);
    }

    @Override
    public int getPagerSize() {
        return 4;
    }

    @Override
    protected int getFragmentPosition(Fragment fragment) {
        if(fragment instanceof RepoInfoFragment){
            return 0;
        }else if(fragment instanceof RepoFilesFragment){
            return 1;
        }else if(fragment instanceof CommitsFragment){
            return 2;
        }else if(fragment instanceof ActivityFragment){
            return 3;
        }else
            return -1;
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        userImageViewBg = root.findViewById(R.id.user_avatar_bg);
        loader = root.findViewById(R.id.loader);
        repoName = root.findViewById(R.id.repo_name);
        desc = root.findViewById(R.id.desc);
        info = root.findViewById(R.id.info);
    }
}
