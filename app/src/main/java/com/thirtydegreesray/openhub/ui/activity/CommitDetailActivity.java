

package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.CommitService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.CommitFile;
import com.thirtydegreesray.openhub.mvp.model.GitHubName;
import com.thirtydegreesray.openhub.mvp.model.RepoCommit;
import com.thirtydegreesray.openhub.mvp.model.RepoCommitExt;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.fragment.CommitFilesFragment;
import com.thirtydegreesray.openhub.ui.widget.CircleImageView;
import com.thirtydegreesray.openhub.ui.widget.HeaderBelowToolbar;
import com.thirtydegreesray.openhub.ui.widget.LoadFailed;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GitHubHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import retrofit2.Response;

/**
 * Created by ThirtyDegreesRay on 2017/10/18 11:50:11
 */

public class CommitDetailActivity extends BaseActivity<IBaseContract.Presenter> {

    public static void show(@NonNull Activity activity, @NonNull String commitUrl) {
        Intent intent = new Intent(activity, CommitDetailActivity.class);
        intent.putExtras(BundleHelper.builder().put("commitUrl", commitUrl).build());
        activity.startActivity(intent);
    }

    public static void show(@NonNull Activity activity, @NonNull String user, @NonNull String repo,
                            @NonNull RepoCommit commit, @NonNull View userAvatar) {
        Intent intent = new Intent(activity, CommitDetailActivity.class);
        intent.putExtras(BundleHelper.builder().put("user", user).put("repo", repo)
                .put("commit", commit).build());
        ActivityOptionsCompat optionsCompat = ActivityOptionsCompat
                .makeSceneTransitionAnimation(activity, userAvatar, "userAvatar");
        activity.startActivity(intent, optionsCompat.toBundle());
    }

    public static void show(@NonNull Activity activity, @NonNull String user, @NonNull String repo,
                            @NonNull String commitSha, @NonNull View userAvatar, @NonNull String userAvatarUrl) {
        Intent intent = createIntent(activity, user, repo, commitSha, userAvatarUrl);
        ActivityOptionsCompat optionsCompat = ActivityOptionsCompat
                .makeSceneTransitionAnimation(activity, userAvatar, "userAvatar");
        activity.startActivity(intent, optionsCompat.toBundle());
    }

    public static Intent createIntent(@NonNull Activity activity, @NonNull String user, @NonNull String repo,
                                      @NonNull String commitSha) {
        return createIntent(activity, user, repo, commitSha, null);

    }

    public static Intent createIntent(@NonNull Activity activity, @NonNull String user, @NonNull String repo,
                                      @NonNull String commitSha, @NonNull String userAvatarUrl) {
        return new Intent(activity, CommitDetailActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("user", user)
                        .put("repo", repo)
                        .put("commitSha", commitSha)
                        .put("userAvatarUrl", userAvatarUrl).build());

    }

    @AutoAccess String user;
    @AutoAccess String repo;
    /** The commit as a list had it, without its files. */
    @AutoAccess RepoCommit commit;
    @AutoAccess String commitSha;
    @AutoAccess String userAvatarUrl;
    /** An address of the commit instead of the names above. */
    @AutoAccess String commitUrl;

    /** GitHub's answer; not kept over a rotation, its files can be too big for that. */
    @Nullable private RepoCommitExt loaded;
    @Nullable private Disposable loading;

    CircleImageView userAvatar;
    TextView commitMessage;
    TextView changedFileCount;
    TextView addtionsCount;
    TextView deletionsCount;

    ProgressBar loader;
    FloatingActionButton commentBn;

    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.commit));
        HeaderBelowToolbar.keep(toolbarLayout, toolbar, findViewById(R.id.commit_header_info));
        commentBn.setVisibility(View.GONE);
        if (user == null && !readUrl()) return;
        if (commit != null) {
            commitSha = commit.getSha();
            showCommit(commit);
        } else if (userAvatarUrl != null) {
            showAvatar(userAvatarUrl);
        }
        // after the picture has flown in
        userAvatar.postDelayed(() -> {
            if (!isDestroyed()) load(true);
        }, savedInstanceState == null ? 400 : 0);
    }

    /** https://github.com/owner/repo/commit/sha, or the same commit at api.github.com. */
    private boolean readUrl() {
        String url = commitUrl == null ? "" : commitUrl.replace("api.github.com/repos", "github.com");
        GitHubName name = GitHubName.fromUrl(url);
        if (name == null || !GitHubHelper.isCommitUrl(url)) {
            showErrorToast(getString(R.string.invalid_url));
            finish();
            return false;
        }
        user = name.getUserName();
        repo = name.getRepoName();
        commitSha = name.getCommitShaName();
        return true;
    }

    private void load(boolean keptFirst) {
        LoadFailed.hide(this);
        showLoading();
        if (loading != null) loading.dispose();
        loading = Loads.of(force -> request(force, null), keptFirst)
                .concatMap(first -> Loads.hasNextPage(first)
                        ? Observable.concat(Observable.just(first), otherFiles(first)) : Observable.just(first))
                .subscribe(answer -> {
                    loaded = answer.body();
                    showFiles(loaded);
                }, error -> {
                    hideLoading();
                    if (loaded != null) showErrorToast(ErrorTexts.of(error));
                    else LoadFailed.show(this, ErrorTexts.of(error), () -> load(false));
                }, this::hideLoading);
    }

    @NonNull
    private Observable<Response<RepoCommitExt>> request(boolean forceNetwork, @Nullable Integer page) {
        return GitHubApi.service(CommitService.class).getCommitInfo(forceNetwork, user, repo, commitSha, page);
    }

    /** A commit with more than 300 files comes in parts, 3000 at most: the first answer grows with each. */
    @NonNull
    private Observable<Response<RepoCommitExt>> otherFiles(@NonNull Response<RepoCommitExt> first) {
        return Observable.range(2, 9)
                .concatMap(page -> Loads.of(force -> request(force, page), false), 1)
                .takeUntil(part -> !Loads.hasNextPage(part))
                .map(part -> {
                    files(first.body()).addAll(files(part.body()));
                    return first;
                });
    }

    @NonNull
    private static ArrayList<CommitFile> files(@NonNull RepoCommitExt commit) {
        return commit.getFiles() == null ? new ArrayList<>() : commit.getFiles();
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.dispose();
        super.onDestroy();
    }

    /** What is known of the commit, null before the first answer to a link. */
    @Nullable
    private RepoCommit shown() {
        return commit != null ? commit : loaded;
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_commit_detail;
    }

    private void showCommit(@NonNull RepoCommit commit) {
        setToolbarTitle(getString(R.string.commit).concat(" ").concat(commit.getShortSha()));
        if (commit.getAuthor() != null) {
            showAvatar(commit.getAuthor().getAvatarUrl());
        } else {
            userAvatar.setImageDrawable(null); // no GitHub account: the neutral person
        }
        String commitDateStr = getString(R.string.committed).concat(" ").concat(
                StringUtils.getNewsTimeStr(getActivity(), commit.getCommit().getAuthor().getDate()));
        commitMessage.setText(commitDateStr.concat("\n").concat(commit.getCommit().getMessage()));
        invalidateOptionsMenu();
    }

    private CommitFilesFragment commitFilesFragment;

    private void showFiles(@NonNull RepoCommitExt commitExt) {
        showCommit(commitExt);
        ArrayList<CommitFile> files = files(commitExt);
        changedFileCount.setText(String.valueOf(files.size()));
        addtionsCount.setText(String.valueOf(commitExt.getStats().getAdditions()));
        deletionsCount.setText(String.valueOf(commitExt.getStats().getDeletions()));

        if (commitFilesFragment == null) {
            commitFilesFragment = CommitFilesFragment.create(files);
            getSupportFragmentManager()
                    .beginTransaction()
                    .add(R.id.container, commitFilesFragment)
                    .commitAllowingStateLoss();
        } else {
            commitFilesFragment.showCommitFiles(files);
        }

    }

    @Override
    protected void onFragmentAttached(@NonNull Fragment fragment) {
        super.onFragmentAttached(fragment);
        if (fragment instanceof CommitFilesFragment) {
            commitFilesFragment = (CommitFilesFragment) fragment;
        }
    }

    private void showAvatar(@NonNull String url) {
        GlideApp.with(getActivity())
                .load(url)
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(userAvatar);
    }

    @Override
    public void finishActivity() {
        supportFinishAfterTransition();
    }

    @Override
    public void showLoading() {
        super.showLoading();
        loader.setVisibility(View.VISIBLE);
    }

    @Override
    public void hideLoading() {
        super.hideLoading();
        loader.setVisibility(View.GONE);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_open_in_browser) {
            AppOpener.openInCustomTabsOrBrowser(getActivity(), shown().getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_share) {
            AppOpener.shareText(getActivity(), shown().getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_copy_url) {
            AppUtils.copyToClipboard(getActivity(), shown().getHtmlUrl());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (shown() != null)
            getMenuInflater().inflate(R.menu.menu_commit_detail, menu);
        return true;
    }

    public void onCommitMessageClick() {
        commitMessage.setMaxLines(commitMessage.getMaxLines() == 6 ? 20 : 6);
    }

    public void onUserAvatarClick() {
        if (shown() != null && shown().getAuthor() != null) {
            RepoCommit commit = shown();
            ProfileActivity.show(getActivity(), userAvatar,
                    commit.getAuthor().getLogin(), commit.getAuthor().getAvatarUrl());
        }
    }

    @Override
    protected void onToolbarDoubleClick() {
        super.onToolbarDoubleClick();
        if (commitFilesFragment != null) commitFilesFragment.scrollToTop();
    }


    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        userAvatar = root.findViewById(R.id.user_avatar);
        commitMessage = root.findViewById(R.id.commit_message);
        changedFileCount = root.findViewById(R.id.changed_files_count);
        addtionsCount = root.findViewById(R.id.additions_count);
        deletionsCount = root.findViewById(R.id.deletions_count);
        loader = root.findViewById(R.id.loader);
        commentBn = root.findViewById(R.id.comment_bn);
        ViewUtils.setOnClick(root, R.id.commit_message, v -> onCommitMessageClick());
        ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserAvatarClick());
    }
}
