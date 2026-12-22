package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubExplore;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.mvp.model.Topic;
import com.thirtydegreesray.openhub.ui.activity.RepoListActivity;
import com.thirtydegreesray.openhub.ui.adapter.TopicsAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.PrefUtils;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** The topics GitHub features. */
public class TopicsFragment extends PagedListFragment<Topic, TopicsAdapter> {

    public static Fragment create() {
        return new TopicsFragment();
    }

    @NonNull
    @Override
    protected TopicsAdapter createAdapter() {
        return new TopicsAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Topic>>> request(boolean forceNetwork, int page) {
        return Loads.answer(() -> GitHubExplore.getFeaturedTopics());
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
        if (adapter.getItemCount() == 0 || !PrefUtils.isTopicsTipEnable()) return;
        showOperationTip(R.string.topics_tip);
        PrefUtils.set(PrefUtils.TOPICS_TIP_ABLE, false);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_topics);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        RepoListActivity.showTopic(getActivity(), adapter.getData().get(position));
    }
}
