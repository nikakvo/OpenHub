package com.thirtydegreesray.openhub.ui.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.CommitService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.mvp.model.Event;
import com.thirtydegreesray.openhub.mvp.model.EventPayload;
import com.thirtydegreesray.openhub.mvp.model.PushEventCommit;
import com.thirtydegreesray.openhub.mvp.model.RepoCommit;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.CommitDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.CommitsListActivity;
import com.thirtydegreesray.openhub.ui.activity.IssueDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.IssuesActivity;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.activity.PullRequestActivity;
import com.thirtydegreesray.openhub.ui.activity.ReleaseInfoActivity;
import com.thirtydegreesray.openhub.ui.activity.ReleasesActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.adapter.ActivitiesAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.ContextMenuRecyclerView;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import retrofit2.Response;

/** What happened: the news of the signed-in user, of a user, of a repository or of all of GitHub. */
public class ActivityFragment extends PagedListFragment<Event, ActivitiesAdapter> {

    public enum ActivityType {
        News, User, Repository, PublicNews
    }

    @AutoAccess ActivityType type;
    @AutoAccess String user;
    @AutoAccess String repo;

    /** Pushes whose commits were asked for. */
    private final Set<Event> asked = Collections.newSetFromMap(new IdentityHashMap<>());
    private final CompositeDisposable commits = new CompositeDisposable();

    public static ActivityFragment create(@NonNull ActivityType type, @NonNull String user) {
        return create(type, user, null);
    }

    public static ActivityFragment create(@NonNull ActivityType type, @NonNull String user,
                                          @Nullable String repo) {
        ActivityFragment fragment = new ActivityFragment();
        fragment.setArguments(BundleHelper.builder().put("type", type)
                .put("user", user).put("repo", repo).build());
        return fragment;
    }

    @NonNull
    @Override
    protected ActivitiesAdapter createAdapter() {
        return new ActivitiesAdapter(requireContext(), this, this::loadCommits);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        registerForContextMenu(recyclerView);
    }

    // ---- list

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Event>>> request(boolean forceNetwork, int page) {
        UserService users = GitHubApi.service(UserService.class);
        switch (type) {
            case News: return users.getNewsEvent(forceNetwork, user, page);
            case User: return users.getUserEvents(forceNetwork, user, page);
            case Repository:
                return GitHubApi.service(RepoService.class).getRepoEvent(forceNetwork, user, repo, page);
            default: return users.getPublicEvent(forceNetwork, page);
        }
    }

    @NonNull
    @Override
    protected ArrayList<Event> prepare(int page, @NonNull ArrayList<Event> rows) {
        ArrayList<Event> events = new ArrayList<>();
        for (Event event : rows) {
            if (event.getActor() == null) continue;
            if (event.getPayload() == null) event.setPayload(new EventPayload());
            event.getActor().setType(User.UserType.User);
            if (event.getOrg() != null) event.getOrg().setType(User.UserType.Organization);
            Repository about = event.getRepo();
            if (about != null) { // GitHub's "name" is owner/repo here
                String fullName = about.getName();
                if (fullName == null || fullName.indexOf('/') <= 0) {
                    event.setRepo(null);
                } else {
                    about.setFullName(fullName);
                    about.setName(fullName.substring(fullName.indexOf('/') + 1));
                }
            }
            // without a repository only the kind and the person are left to show
            if (event.getRepo() == null) event.setType(null);
            events.add(event);
        }
        return events;
    }

    @Override
    protected long autoRefreshAfterMs() {
        // the News and Public news feeds of the side menu go stale quickly
        return type == ActivityType.News || type == ActivityType.PublicNews ? AUTO_REFRESH_FEED_MS : 0;
    }

    @Override
    protected void rowsShown() {
        if (getCurPage() != 2 || !PrefUtils.isActivityLongClickTipAble()) return;
        showOperationTip(R.string.activity_click_tip);
        PrefUtils.set(PrefUtils.ACTIVITY_LONG_CLICK_TIP_ABLE, false);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_activity);
    }

    /** The commits of a push that came on the screen; without an answer the row stays as it is. */
    private void loadCommits(@NonNull Event push) {
        EventPayload payload = push.getPayload();
        if (payload.getCommits() != null || !payload.isComparable() || !asked.add(push)) return;
        // two commits always compare the same: an answer kept on the phone is enough
        commits.add(Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(CommitService.class)
                        .compareTwoCommits(false, owner(push), push.getRepo().getName(),
                                payload.getBefore(), payload.getHead())))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(comparison -> {
                    ArrayList<PushEventCommit> pushed = new ArrayList<>();
                    for (RepoCommit commit : comparison.getCommits()) {
                        PushEventCommit row = new PushEventCommit();
                        row.setAuthor(commit.getAuthor());
                        row.setSha(commit.getSha());
                        row.setUrl(commit.getCommit().getUrl());
                        row.setMessage(commit.getCommit().getMessage());
                        pushed.add(row);
                    }
                    payload.setCommits(pushed);
                    int position = adapter.getData() == null ? -1 : adapter.getData().indexOf(push);
                    if (position >= 0) adapter.notifyItemChanged(position);
                }, error -> { }));
    }

    @Override
    protected void beforeFirstPage() {
        asked.clear();
    }

    @Override
    public void onDestroy() {
        commits.clear();
        super.onDestroy();
    }

    // ---- what a row opens

    @NonNull
    private static String owner(@NonNull Event event) {
        String fullName = event.getRepo().getFullName();
        return fullName.substring(0, fullName.indexOf('/'));
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        Event event = adapter.getData().get(position);
        if (event.getRepo() == null) {
            ProfileActivity.show(getActivity(), null, event.getActor().getLogin(),
                    event.getActor().getAvatarUrl());
            return;
        }
        String owner = owner(event);
        String repoName = event.getRepo().getName();
        ArrayList<PushEventCommit> pushed = event.getPayload().getCommits();
        if (event.getType() == Event.EventType.PushEvent && pushed != null && pushed.size() == 1) {
            CommitDetailActivity.show(getActivity(), owner, repoName, pushed.get(0).getSha(),
                    view.findViewById(R.id.user_avatar), event.getActor().getAvatarUrl());
            return;
        }
        Intent target = target(event);
        startActivity(target != null ? target : RepositoryActivity.createIntent(getActivity(), owner, repoName));
    }

    /** What the event is about, more precisely than its repository; null = nothing more. */
    @Nullable
    private Intent target(@NonNull Event event) {
        if (event.getType() == null) return null;
        EventPayload payload = event.getPayload();
        String owner = owner(event);
        String repoName = event.getRepo().getName();
        switch (event.getType()) {
            case ForkEvent:
                String[] fork = payload.getForkName() == null ? null : payload.getForkName().split("/");
                return fork != null && fork.length == 2
                        ? RepositoryActivity.createIntent(getActivity(), fork[0], fork[1])
                        : RepositoryActivity.createIntent(getActivity(), event.getActor().getLogin(), repoName);
            case ReleaseEvent:
                return payload.getRelease() == null ? null : ReleaseInfoActivity.createIntent(getActivity(),
                        owner, repoName, payload.getRelease().getTagName());
            case IssueCommentEvent:
            case IssuesEvent:
                return payload.getIssue() == null ? null : IssueDetailActivity.createIntent(getActivity(),
                        owner, repoName, payload.getIssue().getNumber());
            case PullRequestEvent:
            case PullRequestReviewEvent:
            case PullRequestReviewCommentEvent:
                return payload.getPullNumber() == 0 ? null : PullRequestActivity.createIntent(requireContext(),
                        owner, repoName, payload.getPullNumber());
            case PushEvent:
                return payload.isComparable()
                        ? CommitsListActivity.createIntentForCompare(getActivity(), owner, repoName,
                                payload.getBefore(), payload.getHead())
                        : payload.getBranch() == null ? null
                        : CommitsListActivity.createIntentForRepo(getActivity(), owner, repoName, payload.getBranch());
            default:
                return null;
        }
    }

    // ---- long press: everything the event leads to

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        PrefUtils.set(PrefUtils.ACTIVITY_LONG_CLICK_TIP_ABLE, false);
        return super.onItemLongClick(position, view);
    }

    @Override
    public void onCreateContextMenu(@NonNull ContextMenu menu, @NonNull View v,
                                    @Nullable ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        if (menuInfo == null) return;
        menu.setHeaderTitle(R.string.go_to);
        Event event = adapter.getData().get(
                ((ContextMenuRecyclerView.RecyclerViewContextMenuInfo) menuInfo).getPosition());
        String actor = event.getActor().getLogin();
        add(menu, getString(R.string.user) + " " + actor, ProfileActivity.createIntent(getActivity(), actor));
        if (event.getRepo() == null) return;
        String owner = owner(event);
        String repoName = event.getRepo().getName();
        add(menu, getString(R.string.repo) + " " + repoName,
                RepositoryActivity.createIntent(getActivity(), owner, repoName));
        if (event.getType() == null) return;
        EventPayload payload = event.getPayload();
        Intent target = target(event);
        switch (event.getType()) {
            case ForkEvent:
                add(menu, getString(R.string.forks) + " " + repoName, target);
                break;
            case ReleaseEvent:
                add(menu, getString(R.string.releases_list),
                        ReleasesActivity.createIntent(getActivity(), owner, repoName));
                if (target != null) {
                    add(menu, getString(R.string.release) + " " + payload.getRelease().getTagName(), target);
                }
                break;
            case IssueCommentEvent:
            case IssuesEvent:
                add(menu, getString(R.string.issues_list),
                        IssuesActivity.createIntentForRepo(getActivity(), owner, repoName));
                if (target != null) {
                    add(menu, getString(R.string.issue) + " " + payload.getIssue().getNumber(), target);
                }
                break;
            case PullRequestEvent:
            case PullRequestReviewEvent:
            case PullRequestReviewCommentEvent:
                add(menu, getString(R.string.pull_request) + " " + payload.getPullNumber(), target);
                break;
            case PushEvent:
                if (payload.getBranch() != null) {
                    add(menu, getString(R.string.commits_list), CommitsListActivity.createIntentForRepo(
                            getActivity(), owner, repoName, payload.getBranch()));
                }
                ArrayList<PushEventCommit> pushed = payload.getCommits();
                if (payload.isComparable() && (pushed == null || pushed.size() != 1)) {
                    add(menu, getString(R.string.compare), target);
                }
                if (pushed == null) break;
                for (PushEventCommit commit : pushed) {
                    add(menu, getString(R.string.commit) + " " + commit.getSha().substring(0, 7),
                            CommitDetailActivity.createIntent(getActivity(), owner, repoName, commit.getSha()));
                }
                break;
            default:
                break;
        }
    }

    private void add(@NonNull Menu menu, @NonNull String text, @Nullable Intent target) {
        if (target != null) menu.add(text).setIntent(target);
    }

    @Override
    public boolean onContextItemSelected(@NonNull MenuItem item) {
        if (item.getIntent() == null) return super.onContextItemSelected(item);
        startActivity(item.getIntent());
        return true;
    }
}
