package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubExplore;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.mvp.model.Collection;
import com.thirtydegreesray.openhub.ui.activity.RepoListActivity;
import com.thirtydegreesray.openhub.ui.adapter.CollectionAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.PrefUtils;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** GitHub's collections of repositories, from github/explore. */
public class CollectionsFragment extends PagedListFragment<Collection, CollectionAdapter> {

    public static Fragment create() {
        return new CollectionsFragment();
    }

    @NonNull
    @Override
    protected CollectionAdapter createAdapter() {
        return new CollectionAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Collection>>> request(boolean forceNetwork, int page) {
        return Loads.answer(() -> GitHubExplore.getCollections(adapter.getItemCount() > 0));
    }

    @Override
    protected boolean paged() {
        return false;
    }

    @Override
    protected boolean keepsAnswers() {
        return false;
    }

    @Override
    protected long autoRefreshAfterMs() {
        return AUTO_REFRESH_STATIC_MS;
    }

    @Override
    protected void rowsShown() {
        if (adapter.getItemCount() == 0 || !PrefUtils.isCollectionsTipAble()) return;
        showOperationTip(R.string.collections_tip);
        PrefUtils.set(PrefUtils.COLLECTIONS_TIP_ABLE, false);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_repo_collections);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        RepoListActivity.showCollection(getActivity(), adapter.getData().get(position));
    }
}
