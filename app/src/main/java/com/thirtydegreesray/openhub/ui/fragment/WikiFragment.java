package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubWebPageService;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;
import com.thirtydegreesray.openhub.mvp.model.WikiFeedModel;
import com.thirtydegreesray.openhub.mvp.model.WikiModel;
import com.thirtydegreesray.openhub.ui.activity.ViewerActivity;
import com.thirtydegreesray.openhub.ui.adapter.WikiAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** The latest changes of a repository's wiki; a page opens in the viewer. */
public class WikiFragment extends PagedListFragment<WikiModel, WikiAdapter> {

    @AutoAccess String owner;
    @AutoAccess String repo;

    public static WikiFragment create(@NonNull String owner, @NonNull String repo) {
        WikiFragment fragment = new WikiFragment();
        fragment.setArguments(BundleHelper.builder().put("owner", owner).put("repo", repo).build());
        return fragment;
    }

    @NonNull
    @Override
    protected WikiAdapter createAdapter() {
        return new WikiAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<WikiModel>>> request(boolean forceNetwork, int page) {
        return listIn(AppRetrofit.INSTANCE.getRetrofit(AppConfig.GITHUB_BASE_URL,
                        AppData.INSTANCE.getAccessToken(), false)
                .create(GitHubWebPageService.class).getWiki(forceNetwork, owner, repo), WikiFeedModel::getWikiList);
    }

    @Override
    protected boolean paged() {
        return false;
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_recent_wiki_updates);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        WikiModel page = adapter.getData().get(position);
        ViewerActivity.showMdSource(requireContext(), page.getName(), page.getContentWithTitle());
    }
}
