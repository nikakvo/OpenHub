

package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.GistsActivity;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.activity.RepoListActivity;
import com.thirtydegreesray.openhub.ui.activity.UserListActivity;
import com.thirtydegreesray.openhub.ui.adapter.UsersAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.ui.widget.ContributionsBox;
import com.thirtydegreesray.openhub.ui.widget.MostStarredBox;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;
import com.thirtydegreesray.openhub.util.state.DataAutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.disposables.Disposable;


/**
 * Created by ThirtyDegreesRay on 2017/8/23 14:39:19
 */

public class ProfileInfoFragment extends BaseFragment {

    @AutoAccess User user;
    /** The organizations were asked for (the tab waits until it is shown). */
    private boolean started;
    @Nullable private Disposable loadingOrgs;


    TextView name;
    TextView bio;
    TextView company;
    TextView email;
    TextView link;

    LinearLayout membersLay;
    LinearLayout followersLay;
    LinearLayout followingLay;
    LinearLayout gistsLay;
    TextView followersNumText;
    TextView followingNumText;
    TextView reposNumText;
    TextView gistsNumText;

    View orgsLay;
    RecyclerView orgsRecyclerView;

    private ContributionsBox contributions;
    /** Not in the classic page. */
    @Nullable private MostStarredBox mostStarred;

    private UsersAdapter orgsAdapter;

    public static ProfileInfoFragment create(User user) {
        ProfileInfoFragment fragment = new ProfileInfoFragment();
        fragment.setArguments(BundleHelper.builder().put("user", user).build());
        return fragment;
    }

    @Override
    protected int getLayoutId() {
        return Look.layout(requireContext(), R.layout.fragment_profile_info, R.layout.fragment_profile_info_classic);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        ViewUtils.setLongClickCopy(email);
        ViewUtils.setLongClickCopy(link);
        orgsLay.setVisibility(View.GONE);
        orgsAdapter = new UsersAdapter(requireContext(), this);
        orgsAdapter.setCardEnable(false);
        orgsAdapter.setOnItemClickListener((position, view) -> {
            User org = orgsAdapter.getData().get(position);
            ProfileActivity.show(requireActivity(), view.findViewById(R.id.avatar), org.getLogin(), org.getAvatarUrl());
        });
        orgsRecyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        orgsRecyclerView.setAdapter(orgsAdapter);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // the arguments were read last: the newer profile this page had wins over them
        DataAutoAccess.getData(this, savedInstanceState);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        started = false;
        showWhenShown();
    }

    private void showWhenShown() {
        if (started || getView() == null || isPagerFragment() && !isFragmentShowed()) return;
        started = true;
        showProfile();
        loadOrgs(true);
    }

    public void onViewClicked(View view) {
        int viewId = view.getId();
        if (viewId == R.id.followers_lay) {
            if(user.getFollowers() == 0) return;
            UserListActivity.show(getActivity(), UserListFragment.UserListType.FOLLOWERS,
                    user.getLogin());
        } else if (viewId == R.id.following_lay) {
            if(user.getFollowing() == 0) return;
            UserListActivity.show(getActivity(), UserListFragment.UserListType.FOLLOWING,
                    user.getLogin());
        } else if (viewId == R.id.repos_lay) {
            if(user.getPublicRepos() == 0) return;
            RepositoriesFragment.RepositoriesType type =
                    AppData.INSTANCE.getLoggedUser().getLogin().equals(user.getLogin()) ?
                    RepositoriesFragment.RepositoriesType.OWNED : RepositoriesFragment.RepositoriesType.PUBLIC;
            RepoListActivity.show(getContext(), type, user.getLogin());
        } else if (viewId == R.id.gists_lay) {
            GistsActivity.show(getActivity(), user.getLogin());
        } else if (viewId == R.id.email) {
            AppOpener.launchEmail(getActivity(), user.getEmail());
        } else if (viewId == R.id.link) {
            AppOpener.openInCustomTabsOrBrowser(getActivity(), user.getBlog());
        } else if (viewId == R.id.members_lay) {
            UserListActivity.show(getActivity(), UserListFragment.UserListType.ORG_MEMBERS,
                    user.getLogin());
        }
    }

    private void showProfile() {

        String nameStr = StringUtils.isBlank(user.getName()) ? user.getLogin() : user.getName();
        nameStr = user.isUser() ? nameStr : nameStr.concat("(ORG)");
        name.setText(nameStr);

        bio.setText(user.getBio());
        bio.setVisibility(StringUtils.isBlank(user.getBio()) ? View.GONE :View.VISIBLE);

        followersNumText.setText(String.valueOf(user.getFollowers()));
        followingNumText.setText(String.valueOf(user.getFollowing()));
        reposNumText.setText(String.valueOf(user.getPublicRepos()));
        gistsNumText.setText(String.valueOf(user.getPublicGists()));
        if(!user.isUser()){
            membersLay.setVisibility(View.VISIBLE);
            followersLay.setVisibility(View.GONE);
            followingLay.setVisibility(View.GONE);
            gistsLay.setVisibility(View.GONE);
        }else {
            membersLay.setVisibility(View.GONE);
            contributions.show(user.getLogin());
        }

        if (mostStarred != null) mostStarred.show(user.getLogin());

        ViewUtils.setTextView(company, user.getCompany());
        ViewUtils.setTextView(email, user.getEmail());
        ViewUtils.setTextView(link, user.getBlog());
    }

    private void loadOrgs(boolean keptFirst) {
        if (!user.isUser()) return;
        if (loadingOrgs != null) loadingOrgs.dispose();
        loadingOrgs = Loads.of(force -> GitHubApi.service(UserService.class).getUserOrgs(force, user.getLogin()),
                keptFirst).subscribe(answer -> {
            ArrayList<User> orgs = answer.body();
            boolean any = orgs != null && !orgs.isEmpty();
            orgsLay.setVisibility(any ? View.VISIBLE : View.GONE);
            orgsAdapter.setData(orgs);
            orgsAdapter.notifyDataSetChanged();
        }, error -> showErrorToast(ErrorTexts.of(error)));
    }

    @Override
    public void onFragmentShowed() {
        super.onFragmentShowed();
        showWhenShown();
    }

    public void updateProfileInfo(User user){
        this.user = user;
        if (started && getView() != null) showProfile();
    }


    /** Pull down: the profile and the organizations from GitHub. */
    @Override
    protected PullRefresh createPullRefresh(@NonNull View root) {
        View loader = getActivity() == null ? null : getActivity().findViewById(R.id.loader);
        return PullRefresh.wrap(root, this::reloadFromPull).follow(loader);
    }

    private void reloadFromPull() {
        if (getActivity() instanceof ProfileActivity) ((ProfileActivity) getActivity()).reloadProfile();
        loadOrgs(false);
        if (contributions != null) contributions.reload();
        if (mostStarred != null) mostStarred.reload();
    }

    @Override
    public void onDestroyView() {
        if (contributions != null) contributions.dispose();
        if (mostStarred != null) mostStarred.dispose();
        if (loadingOrgs != null) loadingOrgs.dispose();
        super.onDestroyView();
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        name = root.findViewById(R.id.name);
        bio = root.findViewById(R.id.bio);
        company = root.findViewById(R.id.company);
        email = root.findViewById(R.id.email);
        link = root.findViewById(R.id.link);
        membersLay = root.findViewById(R.id.members_lay);
        followersLay = root.findViewById(R.id.followers_lay);
        followingLay = root.findViewById(R.id.following_lay);
        gistsLay = root.findViewById(R.id.gists_lay);
        followersNumText = root.findViewById(R.id.followers_num_text);
        followingNumText = root.findViewById(R.id.following_num_text);
        reposNumText = root.findViewById(R.id.repos_num_text);
        gistsNumText = root.findViewById(R.id.gists_num_text);
        contributions = new ContributionsBox(root.findViewById(R.id.contributions_lay));
        View starred = root.findViewById(R.id.most_starred);
        mostStarred = starred == null ? null : new MostStarredBox(starred);
        orgsLay = root.findViewById(R.id.orgs_lay);
        orgsRecyclerView = root.findViewById(R.id.orgs_recycler_view);
        ViewUtils.setOnClick(root, R.id.followers_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.following_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.repos_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.gists_lay, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.email, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.link, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.members_lay, v -> onViewClicked(v));
    }
}
