

package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.base.SingleFragmentActivity;
import com.thirtydegreesray.openhub.ui.fragment.CommitsFragment;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.GitHubLinks;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

/**
 * Created by ThirtyDegreesRay on 2017/10/20 11:30:58
 */

public class CommitsListActivity extends SingleFragmentActivity<CommitsFragment> {

    public static void showForRepo(@NonNull Activity activity, @NonNull String user,
                                   @NonNull String repo, @Nullable String branch) {
        Intent intent = createIntentForRepo(activity, user, repo, branch);
        activity.startActivity(intent);
    }

    public static void showForCompare(@NonNull Activity activity, @NonNull String user,
                                      @NonNull String repo, @NonNull String before, @NonNull String head) {
        Intent intent = createIntentForCompare(activity, user, repo, before, head);
        activity.startActivity(intent);
    }

    public static Intent createIntentForCompare(@NonNull Activity activity, @NonNull String user,
                                                @NonNull String repo, @NonNull String before, @NonNull String head) {
        return new Intent(activity, CommitsListActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("type", CommitsListActivity.CommitsListType.Compare)
                        .put("user", user)
                        .put("repo", repo)
                        .put("before", before)
                        .put("head", head).build());
    }

    public static Intent createIntentForRepo(@NonNull Activity activity, @NonNull String user,
                                                @NonNull String repo, @Nullable String branch) {
        return new Intent(activity, CommitsListActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("type", CommitsListType.Repo)
                        .put("user", user)
                        .put("repo", repo)
                        .put("branch", branch)
                        .build());
    }

    /** A github.com link: which part of it is the branch is asked first ({@code linked}). */
    public static Intent createLinkIntent(@NonNull Context context, @NonNull GitHubLinks.Tree link) {
        return new Intent(context, CommitsListActivity.class).putExtras(BundleHelper.builder()
                .put("type", CommitsListType.Repo).put("user", link.owner).put("repo", link.repo)
                .put("branch", link.ref.isEmpty() ? null : link.ref)
                .put("path", link.path.isEmpty() ? null : link.path)
                .put("linked", !link.path.isEmpty()).build());
    }

    /** The page has found out branch and path of the link. */
    public void linkRead(@NonNull String branch, @Nullable String path) {
        this.branch = branch;
        this.path = path;
        showTitle();
    }

    /** History of one file (commits that changed it), newest first. */
    public static Intent createIntentForFile(@NonNull Activity activity, @NonNull String user,
                                             @NonNull String repo, @Nullable String branch,
                                             @NonNull String path) {
        return createIntentForRepo(activity, user, repo, branch).putExtra("path", path);
    }

    public enum CommitsListType {
        Compare, Repo
    }

    @AutoAccess CommitsListActivity.CommitsListType type;
    @AutoAccess String user;
    @AutoAccess String repo;

    @AutoAccess String branch;
    @AutoAccess String path;
    @AutoAccess boolean linked;

    @AutoAccess String before;
    @AutoAccess String head;

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        showTitle();
    }

    private void showTitle() {
        String repoFullName = user.concat("/").concat(repo);
        if (path != null) {
            // file history: "History of build.sh", "owner/repo · main"
            String name = path.substring(path.lastIndexOf('/') + 1);
            setToolbarTitle(getString(R.string.file_history_title, name),
                    branch == null ? repoFullName : repoFullName + " · " + branch);
            setToolbarScrollAble(true);
            return;
        }
        setToolbarTitle(getToolbarTitle(), repoFullName);
        setToolbarScrollAble(true);
    }

    private String getToolbarTitle(){
        if (CommitsListType.Compare.equals(type)) {
            return getString(R.string.compare);
        } else if (CommitsListType.Repo.equals(type)) {
            return branch == null ? getString(R.string.commits)
                    : getString(R.string.commits).concat(" ").concat(branch);
        } else {
            return getString(R.string.commits);
        }
    }

    @Override
    protected CommitsFragment createFragment() {
        if (CommitsListType.Compare.equals(type)) {
            return CommitsFragment.createForCompare(user, repo, before, head);
        } else if (CommitsListType.Repo.equals(type)) {
            CommitsFragment fragment = CommitsFragment.createForRepo(user, repo, branch, path);
            fragment.requireArguments().putBoolean("linked", linked);
            return fragment;
        } else {
            return null;
        }
    }


}
