package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.ui.activity.ReleaseInfoActivity;
import com.thirtydegreesray.openhub.ui.activity.ReleasesActivity;
import com.thirtydegreesray.openhub.ui.adapter.ReleasesAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.DownloadSourceDialog;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.ReleaseChanges;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import retrofit2.Response;

/** The releases of a repository, drafts too for people who may push. */
public class ReleasesFragment extends PagedListFragment<Release, ReleasesAdapter> {

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess boolean canEdit;
    @Nullable private Disposable access;
    @Nullable private Disposable latest;
    /** The release with the Latest badge. */
    @AutoAccess String latestId;

    public static ReleasesFragment create(String owner, String repo) {
        ReleasesFragment fragment = new ReleasesFragment();
        fragment.setArguments(BundleHelper.builder().put("owner", owner).put("repo", repo).build());
        return fragment;
    }

    @NonNull
    @Override
    protected ReleasesAdapter createAdapter() {
        return new ReleasesAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Release>>> request(boolean forceNetwork, int page) {
        return GitHubApi.service(RepoService.class).getReleases(forceNetwork, owner, repo, page);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (canEdit) showAccess();
        adapter.setLatestId(latestId);
        access = Loads.of(force -> GitHubApi.service(RepoService.class).getRepoInfo(force, owner, repo), true)
                .subscribe(answer -> {
                    boolean edit = RepoAccess.canPush(answer.body());
                    if (edit == canEdit) return;
                    canEdit = edit;
                    showAccess();
                }, error -> { }); // without an answer nothing is offered
    }

    /** The newest release is not always the one GitHub calls Latest. */
    @Override
    protected void beforeFirstPage() {
        if (latest != null) latest.dispose();
        latest = Loads.of(force -> GitHubApi.service(RepoService.class).getLatestRelease(force, owner, repo), true)
                .subscribe(answer -> showLatest(answer.body().getId()), error -> {
                    if (error instanceof HttpPageNoFoundError) showLatest(null);
                });
    }

    private void showLatest(@Nullable String id) {
        latestId = id;
        adapter.setLatestId(id);
    }

    private void showAccess() {
        if (getActivity() instanceof ReleasesActivity) ((ReleasesActivity) getActivity()).setCanCreate(canEdit);
    }

    @Override
    public void onDestroyView() {
        if (access != null) access.dispose();
        if (latest != null) latest.dispose();
        super.onDestroyView();
    }

    /** Created, edited or deleted on this or another screen. */
    @Override
    protected long changeStamp() {
        return ReleaseChanges.stamp();
    }

    /** The screen around the list changed releases. */
    public void releasesChanged() {
        if (started()) reload();
    }

    @Override
    protected void rowsShown() {
        if (adapter.getItemCount() == 0 || !PrefUtils.isReleasesLongClickTipAble()) return;
        showOperationTip(R.string.releases_click_tip);
        PrefUtils.set(PrefUtils.RELEASES_LONG_CLICK_TIP_ABLE, false);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_releases);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        ReleaseInfoActivity.show(getActivity(), owner, repo, adapter.getData().get(position));
    }

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        Release release = adapter.getData().get(position);
        DownloadSourceDialog.show(getActivity(), repo, release.getTagName(), release);
        return true;
    }
}
