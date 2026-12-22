package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.AppEventBus;
import com.thirtydegreesray.openhub.common.Event;
import com.thirtydegreesray.openhub.common.Subscribe;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.SearchService;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.SearchModel;
import com.thirtydegreesray.openhub.mvp.model.SearchResult;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.adapter.UsersAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** People: stargazers, watchers, followers, following, members, or found by a search. */
public class UserListFragment extends PagedListFragment<User, UsersAdapter> {

    public enum UserListType {
        STARGAZERS, WATCHERS, FOLLOWERS, FOLLOWING, SEARCH, ORG_MEMBERS
    }

    @AutoAccess UserListType type;
    @AutoAccess String user;
    @AutoAccess String repo;
    @AutoAccess SearchModel searchModel;

    public static UserListFragment create(@NonNull UserListType type, @NonNull String user,
                                          @Nullable String repo) {
        UserListFragment fragment = new UserListFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("type", type).put("user", user).put("repo", repo).build());
        return fragment;
    }

    public static UserListFragment createForSearch(@NonNull SearchModel searchModel) {
        UserListFragment fragment = new UserListFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("type", UserListType.SEARCH).put("searchModel", searchModel).build());
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (type == UserListType.SEARCH) AppEventBus.INSTANCE.getEventBus().register(this);
    }

    @Override
    public void onDestroy() {
        AppEventBus.INSTANCE.getEventBus().unregister(this);
        super.onDestroy();
    }

    /** Another text or another order in the search screen. */
    @Subscribe
    public void onSearchEvent(@NonNull Event.SearchEvent event) {
        if (event.searchModel.getType() != SearchModel.SearchType.User) return;
        searchModel = event.searchModel;
        restart();
    }

    @NonNull
    @Override
    protected UsersAdapter createAdapter() {
        return new UsersAdapter(requireContext(), this);
    }

    @Override
    protected boolean ready() {
        return type != UserListType.SEARCH || searchModel != null;
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<User>>> request(boolean forceNetwork, int page) {
        switch (type) {
            case STARGAZERS:
                return GitHubApi.service(RepoService.class).getStargazers(forceNetwork, user, repo, page);
            case WATCHERS:
                return GitHubApi.service(RepoService.class).getWatchers(forceNetwork, user, repo, page);
            case FOLLOWERS:
                return GitHubApi.service(UserService.class).getFollowers(forceNetwork, user, page);
            case FOLLOWING:
                return GitHubApi.service(UserService.class).getFollowing(forceNetwork, user, page);
            case ORG_MEMBERS:
                return GitHubApi.service(UserService.class).getOrgMembers(forceNetwork, user, page);
            default:
                return listIn(GitHubApi.service(SearchService.class).searchUsers(searchModel.getQuery(),
                        searchModel.getSort(), searchModel.getOrder(), page), SearchResult::getItems);
        }
    }

    @Override
    protected void showFailure(@NonNull Throwable error) {
        if (error instanceof HttpPageNoFoundError
                && (type == UserListType.STARGAZERS || type == UserListType.WATCHERS)) {
            // since July 2026 GitHub shows these lists only to the repository's admins and
            // collaborators, everyone else gets 404
            showLoadError(getString(R.string.list_restricted_tip));
        } else {
            super.showFailure(error);
        }
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_user);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        User clicked = rows().get(position);
        ProfileActivity.show(getActivity(), view.findViewById(R.id.avatar), clicked.getLogin(),
                clicked.getAvatarUrl());
    }
}
