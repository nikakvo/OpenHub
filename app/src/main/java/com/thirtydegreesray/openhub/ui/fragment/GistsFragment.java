package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.mvp.model.Gist;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.GistActivity;
import com.thirtydegreesray.openhub.ui.adapter.GistsAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.GistChanges;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** The gists of a user (secret ones only of the signed-in user), or the ones the user starred. */
public class GistsFragment extends PagedListFragment<Gist, GistsAdapter> {

    @AutoAccess String user;
    /** The gists the signed-in user starred, instead of the gists of {@link #user}. */
    @AutoAccess boolean starred;

    public static GistsFragment create(@NonNull String user, boolean starred) {
        GistsFragment fragment = new GistsFragment();
        fragment.setArguments(BundleHelper.builder().put("user", user).put("starred", starred).build());
        return fragment;
    }

    @NonNull
    @Override
    protected GistsAdapter createAdapter() {
        return new GistsAdapter(requireContext(), this);
    }

    private boolean mine() {
        User me = AppData.INSTANCE.getLoggedUser();
        return me != null && me.getLogin().equalsIgnoreCase(user);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Gist>>> request(boolean forceNetwork, int page) {
        UserService service = GitHubApi.service(UserService.class);
        if (starred) return service.getStarredGists(forceNetwork, page);
        return mine() ? service.getMyGists(forceNetwork, page) : service.getUserGists(forceNetwork, user, page);
    }

    @Override
    protected long changeStamp() {
        // created, edited, deleted, starred or forked on the gist screens
        return GistChanges.stamp();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_gists);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        startActivity(GistActivity.createIntent(requireContext(), adapter.getData().get(position).getId()));
    }

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        AppOpener.openInCustomTabsOrBrowser(getActivity(), adapter.getData().get(position).getHtmlUrl());
        return true;
    }
}
