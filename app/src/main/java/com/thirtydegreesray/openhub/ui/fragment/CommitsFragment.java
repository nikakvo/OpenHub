package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.CommitService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.mvp.model.Branch;
import com.thirtydegreesray.openhub.mvp.model.CommitsComparison;
import com.thirtydegreesray.openhub.mvp.model.RepoCommit;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.ui.activity.CommitDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.CommitsListActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.adapter.CommitAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** Commits of a branch, the history of one file, or the commits between two points. */
public class CommitsFragment extends PagedListFragment<RepoCommit, CommitAdapter>
        implements RepositoryActivity.RepositoryListener {

    @AutoAccess CommitsListActivity.CommitsListType type;
    @AutoAccess String user;
    @AutoAccess String repo;
    @AutoAccess String branch;
    /** File history: only commits that changed this path (null: the whole repository). */
    @AutoAccess String path;
    @AutoAccess String before;
    @AutoAccess String head;

    public static CommitsFragment createForRepo(@NonNull String user, @NonNull String repo,
                                                @Nullable String branch) {
        return createForRepo(user, repo, branch, null);
    }

    /** @param path not null: the history of this file */
    public static CommitsFragment createForRepo(@NonNull String user, @NonNull String repo,
                                                @Nullable String branch, @Nullable String path) {
        CommitsFragment fragment = new CommitsFragment();
        fragment.setArguments(BundleHelper.builder().put("type", CommitsListActivity.CommitsListType.Repo)
                .put("user", user).put("repo", repo).put("branch", branch).put("path", path).build());
        return fragment;
    }

    public static CommitsFragment createForCompare(@NonNull String user, @NonNull String repo,
                                                   @NonNull String before, @NonNull String head) {
        CommitsFragment fragment = new CommitsFragment();
        fragment.setArguments(BundleHelper.builder().put("type", CommitsListActivity.CommitsListType.Compare)
                .put("user", user).put("repo", repo).put("before", before).put("head", head).build());
        return fragment;
    }

    @NonNull
    @Override
    protected CommitAdapter createAdapter() {
        return new CommitAdapter(requireContext(), this);
    }

    @Override
    protected boolean paged() {
        return type == CommitsListActivity.CommitsListType.Repo;
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<RepoCommit>>> request(boolean forceNetwork, int page) {
        CommitService service = GitHubApi.service(CommitService.class);
        return paged() ? service.getRepoCommits(forceNetwork, user, repo, branch, path, page)
                : listIn(service.compareTwoCommits(forceNetwork, user, repo, before, head),
                CommitsComparison::getCommits);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_commits);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        CommitDetailActivity.show(getActivity(), user, repo, rows().get(position),
                view.findViewById(R.id.user_avatar));
    }

    @Override
    public void onRepositoryInfoUpdated(Repository repository) {
    }

    @Override
    public void onBranchChanged(Branch branch) {
        // the page may not be made yet: then it reads the branch from its arguments
        if (getArguments() != null) getArguments().putString("branch", branch.getName());
        this.branch = branch.getName();
        restart();
    }
}
