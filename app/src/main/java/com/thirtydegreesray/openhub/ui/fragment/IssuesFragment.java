package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.http.SearchService;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.SearchResult;
import com.thirtydegreesray.openhub.mvp.model.filter.IssuesFilter;
import com.thirtydegreesray.openhub.ui.activity.IssueDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.IssuesActivity;
import com.thirtydegreesray.openhub.ui.adapter.IssuesAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Locale;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** Open or closed issues of a repository, of one of its milestones, or of the user. */
public class IssuesFragment extends PagedListFragment<Issue, IssuesAdapter>
        implements IssuesActivity.IssuesListListener {

    @AutoAccess IssuesFilter issuesFilter;
    @AutoAccess String userId;
    @AutoAccess String repoName;

    /** @param milestone number of a milestone whose issues are listed, or null for all */
    public static IssuesFragment createForRepo(@NonNull Issue.IssueState issueState, @NonNull String userId,
                                               @NonNull String repoName, @Nullable String milestone) {
        IssuesFragment fragment = new IssuesFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("issuesFilter", new IssuesFilter(IssuesFilter.Type.Repo, issueState).setMilestone(milestone))
                .put("userId", userId).put("repoName", repoName).build());
        return fragment;
    }

    public static IssuesFragment createForUser(@NonNull Issue.IssueState issueState) {
        IssuesFragment fragment = new IssuesFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("issuesFilter", new IssuesFilter(IssuesFilter.Type.User, issueState)).build());
        return fragment;
    }

    private boolean ofUser() {
        return issuesFilter.getType() == IssuesFilter.Type.User;
    }

    @NonNull
    @Override
    protected IssuesAdapter createAdapter() {
        return new IssuesAdapter(requireContext(), this);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        adapter.setUserIssues(ofUser());
    }

    @NonNull
    private static String lower(@NonNull Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Issue>>> request(boolean forceNetwork, int page) {
        String sort = lower(issuesFilter.getSortType());
        String direction = lower(issuesFilter.getSortDirection());
        return ofUser() ? listIn(GitHubApi.service(SearchService.class)
                .searchIssues(forceNetwork, userQuery(), sort, direction, page), SearchResult::getItems)
                : GitHubApi.service(IssueService.class).getRepoIssues(forceNetwork, userId, repoName,
                lower(issuesFilter.getIssueState()), sort, direction, page, issuesFilter.getMilestone());
    }

    /**
     * GitHub lists the pull requests of a repository among its issues. They have a screen of
     * their own; only a milestone shows both.
     */
    @NonNull
    @Override
    protected ArrayList<Issue> prepare(int page, @NonNull ArrayList<Issue> rows) {
        if (!ofUser() && issuesFilter.getMilestone() == null) rows.removeIf(Issue::isPullRequest);
        return rows;
    }

    @NonNull
    private String userQuery() {
        String who;
        switch (issuesFilter.getUserIssuesFilterType()) {
            case Created:
                who = "author";
                break;
            case Assigned:
                who = "assignee";
                break;
            case Mentioned:
                who = "mentions";
                break;
            default:
                who = "involves";
        }
        // without is:issue the issue search returns pull requests too
        return who + ":" + AppData.INSTANCE.getLoggedUser().getLogin()
                + "+state:" + lower(issuesFilter.getIssueState()) + "+is:issue";
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_issues);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        IssueDetailActivity.show(requireActivity(), view.findViewById(R.id.user_avatar),
                view.findViewById(R.id.issue_title), rows().get(position));
    }

    @Override
    public void onIssuesFilterChanged(@NonNull IssuesFilter issuesFilter) {
        this.issuesFilter = issuesFilter;
        restart();
    }

    @Override
    public void onCreateIssue(@NonNull Issue issue) {
        rows().add(0, issue);
        adapter.notifyItemInserted(0);
    }
}
