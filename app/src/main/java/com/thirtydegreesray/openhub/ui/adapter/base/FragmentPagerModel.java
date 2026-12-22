package com.thirtydegreesray.openhub.ui.adapter.base;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.SearchModel;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.mvp.model.filter.TrendingSince;
import com.thirtydegreesray.openhub.ui.fragment.ActivityFragment;
import com.thirtydegreesray.openhub.ui.fragment.CommitsFragment;
import com.thirtydegreesray.openhub.ui.fragment.IssuesFragment;
import com.thirtydegreesray.openhub.ui.fragment.MarkdownEditorFragment;
import com.thirtydegreesray.openhub.ui.fragment.MarkdownPreviewFragment;
import com.thirtydegreesray.openhub.ui.fragment.NotificationsFragment;
import com.thirtydegreesray.openhub.ui.fragment.ProfileInfoFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepoFilesFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepoInfoFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepositoriesFragment;
import com.thirtydegreesray.openhub.ui.fragment.UserListFragment;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Created by ThirtyDegreesRay on 2017/8/15 21:10:14
 */

public class FragmentPagerModel {

    private String title;
    private BaseFragment fragment;

    public FragmentPagerModel(String title, BaseFragment fragment) {
        this.title = title;
        this.fragment = fragment;
    }

    public String getTitle() {
        return title;
    }

    public BaseFragment getFragment() {
        return fragment;
    }

    public static List<FragmentPagerModel> createRepoPagerList(@NonNull Context context
            , @NonNull final Repository repository, @NonNull String branch
            , @NonNull ArrayList<Fragment> fragments) {

        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.info),
                        getFragment(fragments, 0, () -> atBranch(RepoInfoFragment.create(repository), branch))),
                new FragmentPagerModel(context.getString(R.string.files),
                        getFragment(fragments, 1, () -> atBranch(RepoFilesFragment.create(repository), branch))),
                new FragmentPagerModel(context.getString(R.string.commits),
                        getFragment(fragments, 2,
                                () -> CommitsFragment.createForRepo(repository.getOwner().getLogin(),
                                repository.getName(), branch))),
                new FragmentPagerModel(context.getString(R.string.activity),
                        getFragment(fragments, 3,
                                () -> ActivityFragment.create(ActivityFragment.ActivityType.Repository,
                                repository.getOwner().getLogin(), repository.getName())))
        ));
    }

    @NonNull
    private static Fragment atBranch(@NonNull Fragment page, @NonNull String branch) {
        page.requireArguments().putString("curBranch", branch);
        return page;
    }

    public static List<FragmentPagerModel> createProfilePagerList(Context context, final User user
            , @NonNull ArrayList<Fragment> fragments) {
        List<FragmentPagerModel> list = new ArrayList<>();
        list.add(new FragmentPagerModel(context.getString(R.string.info),
                getFragment(fragments, 0, () -> ProfileInfoFragment.create(user))));
        list.add(new FragmentPagerModel(context.getString(R.string.activity),
                getFragment(fragments, 1, () -> ActivityFragment.create(ActivityFragment.ActivityType.User, user.getLogin(), null))));
        if (user.isUser()) {
            list.add(new FragmentPagerModel(context.getString(R.string.starred),
                    getFragment(fragments, 2, () -> RepositoriesFragment.create(RepositoriesFragment.RepositoriesType.STARRED, user.getLogin()))));
        }
        return setPagerFragmentFlag(list);
    }

    public static List<FragmentPagerModel> createSearchPagerList(@NonNull Context context
            , @NonNull final ArrayList<SearchModel> searchModels, @NonNull ArrayList<Fragment> fragments) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.repositories),
                        getFragment(fragments, 0, () -> RepositoriesFragment.createForSearch(searchModels.get(0)))),
                new FragmentPagerModel(context.getString(R.string.users),
                        getFragment(fragments, 1, () -> UserListFragment.createForSearch(searchModels.get(1))))
        ));
    }

    public static List<FragmentPagerModel> createTrendingPagerList(
            @NonNull Context context, @NonNull ArrayList<Fragment> fragments) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.daily),
                        getFragment(fragments, 0, () -> RepositoriesFragment.createForTrending(TrendingSince.Daily))),
                new FragmentPagerModel(context.getString(R.string.weekly),
                        getFragment(fragments, 1, () -> RepositoriesFragment.createForTrending(TrendingSince.Weekly))),
                new FragmentPagerModel(context.getString(R.string.monthly),
                        getFragment(fragments, 2, () -> RepositoriesFragment.createForTrending(TrendingSince.Monthly)))
        ));
    }

    public static List<FragmentPagerModel> createRepoIssuesPagerList(@NonNull Context context
            , @NonNull final String userId, @NonNull final String repoName, @NonNull ArrayList<Fragment> fragments) {
        return createRepoIssuesPagerList(context, userId, repoName, null, fragments);
    }

    /** @param milestone number of a milestone whose issues are listed, or null for all */
    public static List<FragmentPagerModel> createRepoIssuesPagerList(@NonNull Context context
            , @NonNull final String userId, @NonNull final String repoName,
            @androidx.annotation.Nullable final String milestone, @NonNull ArrayList<Fragment> fragments) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.open),
                        getFragment(fragments, 0, () -> IssuesFragment.createForRepo(Issue.IssueState.open, userId, repoName, milestone))),
                new FragmentPagerModel(context.getString(R.string.closed),
                        getFragment(fragments, 1, () -> IssuesFragment.createForRepo(Issue.IssueState.closed, userId, repoName, milestone)))
        ));
    }

    public static List<FragmentPagerModel> createUserIssuesPagerList(@NonNull Context context
            , @NonNull ArrayList<Fragment> fragments) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.open),
                        getFragment(fragments, 0, () -> IssuesFragment.createForUser(Issue.IssueState.open))),
                new FragmentPagerModel(context.getString(R.string.closed),
                        getFragment(fragments, 1, () -> IssuesFragment.createForUser(Issue.IssueState.closed)))
        ));
    }

    public static List<FragmentPagerModel> createMarkdownEditorPagerList(@NonNull Context context
            , final String text, @NonNull ArrayList<Fragment> fragments, final ArrayList<String> mentionUsers) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.write),
                        getFragment(fragments, 0, () -> MarkdownEditorFragment.create(text, mentionUsers))),
                new FragmentPagerModel(context.getString(R.string.preview),
                        getFragment(fragments, 1, () -> MarkdownPreviewFragment.create()))
        ));
    }

    public static List<FragmentPagerModel> createNotificationsPagerList(
            @NonNull Context context, @NonNull ArrayList<Fragment> fragments) {
        return setPagerFragmentFlag(Arrays.asList(
                new FragmentPagerModel(context.getString(R.string.unread),
                        getFragment(fragments, 0, () -> NotificationsFragment.create(NotificationsFragment.NotificationsType.Unread))),
                new FragmentPagerModel(context.getString(R.string.participating),
                        getFragment(fragments, 1, () -> NotificationsFragment.create(NotificationsFragment.NotificationsType.Participating))),
                new FragmentPagerModel(context.getString(R.string.all),
                        getFragment(fragments, 2, () -> NotificationsFragment.create(NotificationsFragment.NotificationsType.All)))
        ));
    }

    private static List<FragmentPagerModel> setPagerFragmentFlag(List<FragmentPagerModel> list) {
        for (FragmentPagerModel model : list) {
            model.getFragment().setPagerFragment(true);
        }
        return list;
    }

    private static BaseFragment getFragment(ArrayList<Fragment> fragments
            , int position, FragmentCreator fragmentCreator){
        Fragment fragment  = fragments.get(position);
        if(fragment == null){
            fragment = fragmentCreator.createFragment();
        }
        return (BaseFragment) fragment;
    }

    interface FragmentCreator<F extends Fragment>{
        F createFragment();
    }
}
