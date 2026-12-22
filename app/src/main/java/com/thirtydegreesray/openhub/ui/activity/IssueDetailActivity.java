package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.IntentCompat;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.IssueEvent;
import com.thirtydegreesray.openhub.mvp.model.request.CommentRequestModel;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.fragment.IssueTimelineFragment;
import com.thirtydegreesray.openhub.ui.fragment.base.ListFragment;
import com.thirtydegreesray.openhub.ui.widget.HeaderBelowToolbar;
import com.thirtydegreesray.openhub.ui.widget.LoadFailed;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.SubIssuesBox;
import com.thirtydegreesray.openhub.ui.widget.ZoomAbleFloatingActionButton;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.CommentDrafts;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;
import okhttp3.MediaType;
import okhttp3.RequestBody;


/**
 * Created by ThirtyDegreesRay on 2017/9/26 19:27:11
 */

public class IssueDetailActivity extends BaseActivity
        implements ListFragment.ListScrollListener, SubIssuesBox.Host,
        com.thirtydegreesray.openhub.ui.widget.IssueFieldsBox.Host {

    public static void show(@NonNull Activity activity, @NonNull View avatarView,
                            @NonNull View titleView, @NonNull Issue issue) {
        Intent intent = new Intent(activity, IssueDetailActivity.class);
        Pair<View, String> avatarPair = Pair.create(avatarView, "userAvatar");
        Pair<View, String> titlePair = Pair.create(titleView, "issueTitle");
        ActivityOptionsCompat optionsCompat = ActivityOptionsCompat
                .makeSceneTransitionAnimation(activity, avatarPair, titlePair);
        intent.putExtras(BundleHelper.builder().put("issue", issue).build());
        activity.startActivity(intent, optionsCompat.toBundle());
    }

    public static void show(@NonNull Activity activity, @NonNull Issue issue) {
        Intent intent = new Intent(activity, IssueDetailActivity.class);
        intent.putExtras(BundleHelper.builder().put("issue", issue).build());
        activity.startActivity(intent);
    }

    public static void show(@NonNull Activity activity, @NonNull String issueUrl) {
        Intent intent = new Intent(activity, IssueDetailActivity.class);
        intent.putExtras(BundleHelper.builder().put("issueUrl", issueUrl).build());
        activity.startActivity(intent);
    }

    public static void show(@NonNull Activity activity, @NonNull String owner,
                            @NonNull String repoName, int issueNumber) {
        Intent intent = createIntent(activity, owner, repoName, issueNumber);
        activity.startActivity(intent);
    }

    public static Intent createIntent(@NonNull Activity activity, @NonNull String owner,
                                      @NonNull String repoName, int issueNumber) {
        return new Intent(activity, IssueDetailActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("owner", owner)
                        .put("repoName", repoName)
                        .put("issueNumber", issueNumber).build());
    }

    ImageView userImageView;
    TextView issueTitle;
    TextView issueRepo;
    ImageView issueStateImg;
    TextView issueStateText;
    ZoomAbleFloatingActionButton commentBn;
    FloatingActionButton editBn;
    ProgressBar loader;

    private static final Pattern ISSUE_IN_URL = Pattern.compile("github\\.com/([^/]+)/([^/]+)/issues/(\\d+)");

    @AutoAccess Issue issue;
    @AutoAccess String issueUrl;
    @AutoAccess String owner;
    @AutoAccess String repoName;
    @AutoAccess int issueNumber;
    /** What GitHub allows the signed-in user in this repository; false until it answered. */
    @AutoAccess boolean mayTriage;
    @AutoAccess boolean mayPush;
    private boolean askedRights;
    @Nullable private Disposable loading;
    private final CompositeDisposable actions = new CompositeDisposable();

    private IssueTimelineFragment issueTimelineFragment;
    private SubIssuesBox subIssuesBox;
    private com.thirtydegreesray.openhub.ui.widget.IssueFieldsBox issueFieldsBox;

    private final int ADD_COMMENT_REQUEST_CODE = 100;
    public static final int EDIT_COMMENT_REQUEST_CODE = 101;
    public static final int EDIT_ISSUE_REQUEST_CODE = 102;
    private static final int NEW_SUB_ISSUE_REQUEST_CODE = 103;

    @Override
    protected int getContentView() {
        return R.layout.activity_issue_detail;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        if (subIssuesBox == null) subIssuesBox = new SubIssuesBox(this, this);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.issue));
        HeaderBelowToolbar.keep(toolbarLayout, toolbar, findViewById(R.id.issue_header_info));
        commentBn.setVisibility(View.GONE);
        findIssue();
        if (issue != null && issue.getBodyHtml() != null) showIssue(issue);
        else load(true);
    }

    /** Which issue this is, from what the screen was opened with. */
    private void findIssue() {
        if (issue != null) {
            owner = issue.getRepoAuthorName();
            repoName = issue.getRepoName();
            issueNumber = issue.getNumber();
        } else if (issueUrl != null) {
            Matcher matcher = ISSUE_IN_URL.matcher(issueUrl.replace("api.github.com/repos", "github.com"));
            if (!matcher.find()) return;
            owner = matcher.group(1);
            repoName = matcher.group(2);
            issueNumber = Integer.parseInt(matcher.group(3));
        }
    }

    @NonNull
    private static IssueService service() {
        return GitHubApi.service(IssueService.class);
    }

    private void load(boolean keptFirst) {
        if (StringUtils.isBlank(owner) || StringUtils.isBlank(repoName)) {
            showErrorToast(getString(R.string.invalid_url));
            finish();
            return;
        }
        if (loading != null) loading.dispose();
        loader.setVisibility(View.VISIBLE);
        loading = Loads.of(force -> service().getIssueInfo(force, owner, repoName, issueNumber), keptFirst)
                .subscribe(answer -> {
                    loader.setVisibility(View.GONE);
                    issue = answer.body();
                    showIssue(issue);
                }, error -> {
                    loader.setVisibility(View.GONE);
                    if (issue != null) {
                        showErrorToast(ErrorTexts.of(error));
                    } else if (error instanceof HttpPageNoFoundError) {
                        // issues and discussions share their numbers: github.com/o/r/issues/12 of a
                        // discussion redirects to it (links like #12 written in a comment can be one)
                        startActivity(DiscussionActivity.createIntent(this, owner, repoName, issueNumber));
                        finish();
                    } else {
                        LoadFailed.show(this, ErrorTexts.of(error), () -> load(true));
                    }
                });
    }

    /** A change behind the progress dialog; the screen changes only in {@code done}. */
    private <T> void send(@NonNull Callable<T> work, @NonNull Consumer<T> done, @NonNull Runnable refused) {
        showProgressDialog(getString(R.string.please_wait));
        actions.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    dismissProgressDialog();
                    done.accept(answer);
                }, error -> {
                    dismissProgressDialog();
                    showErrorToast(ErrorTexts.of(error));
                    refused.run();
                }));
    }

    private void addComment(@NonNull String text) {
        send(() -> GitHubApi.call(service().addComment(owner, repoName, issueNumber, new CommentRequestModel(text))),
                comment -> {
                    showSuccessToast(getString(R.string.comment_success));
                    comment.setType(IssueEvent.Type.commented);
                    commentsChanged(1);
                    // the open header would leave no room for the new comment
                    AppBarLayout header = findViewById(R.id.app_bar);
                    header.setExpanded(false, true);
                    if (issueTimelineFragment != null) issueTimelineFragment.addComment(comment);
                }, () -> showAddCommentPage(text));
    }

    /** GitHub accepted a new comment or removed one: the number in the header follows. */
    public void commentsChanged(int by) {
        if (issue == null) return;
        issue.setCommentNum(Math.max(0, issue.getCommentNum() + by));
        showState(issue);
    }

    /** Only the state is sent, so nothing somebody else changed meanwhile is overwritten. */
    private void toggleState() {
        boolean close = issue.getState() == Issue.IssueState.open;
        JsonObject json = new JsonObject();
        json.addProperty("state", close ? "closed" : "open");
        RequestBody body = RequestBody.create(json.toString(), MediaType.get("application/json; charset=utf-8"));
        send(() -> GitHubApi.call(service().editIssueJson(owner, repoName, issueNumber, body)), changed -> {
            issue = changed;
            SubIssuesBox.markChanged(); // the parent's progress counts this issue
            showIssue(issue);
            if (issueTimelineFragment != null) issueTimelineFragment.issueChanged(issue);
            showSuccessToast(getString(issue.getState() == Issue.IssueState.open
                    ? R.string.reopen_success : R.string.close_success));
        }, () -> { });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (issue != null) {
            getMenuInflater().inflate(R.menu.menu_issue_detail, menu);
            boolean isCanToggle = isAuthor() || mayTriage || mayWrite();
            boolean isOpen = issue.getState().equals(Issue.IssueState.open);
            if (isCanToggle) {
                MenuItem item = menu.findItem(R.id.action_issue_toggle);
                item.setTitle(isOpen ? R.string.close : R.string.reopen);
            } else {
                menu.removeItem(R.id.action_issue_toggle);
            }
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            supportFinishAfterTransition();
            return true;
        } else if (itemId == R.id.action_open_in_browser) {
            AppOpener.openInCustomTabsOrBrowser(getActivity(), issue.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_share) {
            AppOpener.shareText(getActivity(), issue.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_copy_url) {
            AppUtils.copyToClipboard(getActivity(), issue.getHtmlUrl());
            return true;
        } else if (itemId == R.id.action_issue_toggle) {
            showToggleIssueWarning();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void showIssue(final Issue issue) {
        setToolbarTitle(getString(R.string.issue).concat(" #").concat(String.valueOf(issue.getNumber())));
        GlideApp.with(getActivity())
                .load(issue.getUser().getAvatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(userImageView);
        issueTitle.setText(issue.getTitle());
        showRepository(issue);
        showState(issue);
        invalidateOptionsMenu();

        if (issueTimelineFragment == null) {
            issueTimelineFragment = IssueTimelineFragment.create(issue);
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isAlive) return;
                    getSupportFragmentManager()
                            .beginTransaction()
                            .add(R.id.container, issueTimelineFragment)
                            .commitAllowingStateLoss();
                }
            }, 500);
        } else {
            issueTimelineFragment.issueReloaded(issue);
        }

        showButtons();
        askRights();
        subIssuesBox().load(issue);
        issueFieldsBox().load(issue);
    }

    private void showButtons() {
        boolean edit = isAuthor() || mayWrite();
        editBn.setVisibility(edit ? View.VISIBLE : View.GONE);
        makeRoom(edit);
        commentBn.setVisibility(canComment() ? View.VISIBLE : View.GONE);
    }

    private boolean isAuthor() {
        return issue.getUser() != null
                && AppData.INSTANCE.getLoggedUser().getLogin().equalsIgnoreCase(issue.getUser().getLogin());
    }

    /** The owner of the repository and everybody with write access, like in an organization. */
    public boolean mayWrite() {
        return mayPush || AppData.INSTANCE.getLoggedUser().getLogin().equalsIgnoreCase(issue.getRepoAuthorName());
    }

    /** Asked once; without an answer the author and the owner keep their buttons. */
    private void askRights() {
        if (askedRights) return;
        askedRights = true;
        actions.add(Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(RepoService.class)
                        .getRepoInfo(true, owner, repoName)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(repository -> {
                    mayPush = RepoAccess.canPush(repository);
                    mayTriage = repository.getPermissions() != null && repository.getPermissions().canTriage();
                    showButtons();
                    invalidateOptionsMenu();
                }, error -> askedRights = false));
    }

    /** Open or closed, and how many comments. */
    private void showState(@NonNull Issue issue) {
        String commentStr = getResources().getQuantityString(R.plurals.discussion_comments,
                issue.getCommentNum(), issue.getCommentNum());
        if (Issue.IssueState.open.equals(issue.getState())) {
            issueStateImg.setImageResource(R.drawable.ic_issues);
            issueStateText.setText(getString(R.string.open).concat("    ").concat(commentStr));
        } else {
            issueStateImg.setImageResource(R.drawable.ic_issues_closed);
            issueStateText.setText(getString(R.string.closed).concat("    ").concat(commentStr));
        }
    }

    /** "owner/repo" above the issue state: a tap opens the repository (issue #19). */
    private void showRepository(@NonNull Issue issue) {
        final String owner = issue.getRepoAuthorName();
        final String repo = issue.getRepoName();
        if (owner == null || repo == null || owner.isEmpty() || repo.isEmpty()) {
            issueRepo.setVisibility(View.GONE);
            return;
        }
        issueRepo.setText(owner.concat("/").concat(repo));
        issueRepo.setContentDescription(getString(R.string.open_repository)
                .concat(" ").concat(owner).concat("/").concat(repo));
        issueRepo.setPaintFlags(issueRepo.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat
                .getDrawable(this, R.drawable.ic_menu_repo);
        if (icon != null) {
            icon = androidx.core.graphics.drawable.DrawableCompat.wrap(icon.mutate());
            androidx.core.graphics.drawable.DrawableCompat.setTint(icon, issueRepo.getCurrentTextColor());
            int size = Math.round(16 * getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            issueRepo.setCompoundDrawablesRelative(icon, null, null, null);
        }
        issueRepo.setVisibility(View.VISIBLE);
        issueRepo.setOnClickListener(v -> RepositoryActivity.show(getActivity(), owner, repo));
    }

    /** The issue type and the issue field values shown in the first timeline item. */
    @NonNull
    public com.thirtydegreesray.openhub.ui.widget.IssueFieldsBox issueFieldsBox() {
        if (issueFieldsBox == null) {
            issueFieldsBox = new com.thirtydegreesray.openhub.ui.widget.IssueFieldsBox(this, this);
        }
        return issueFieldsBox;
    }

    @Override
    public void issueFieldsChanged() {
        if (issueTimelineFragment != null) issueTimelineFragment.subIssuesChanged();
    }

    /** The parent and the sub-issues shown in the first timeline item. */
    @NonNull
    public SubIssuesBox subIssuesBox() {
        if (subIssuesBox == null) subIssuesBox = new SubIssuesBox(this, this);
        return subIssuesBox;
    }

    @Override
    public void subIssuesChanged() {
        if (issueTimelineFragment != null) issueTimelineFragment.subIssuesChanged();
    }

    @Override
    public void createSubIssue() {
        if (owner == null || repoName == null) return;
        EditIssueActivity.showForAdd(getActivity(), owner, repoName,
                NEW_SUB_ISSUE_REQUEST_CODE);
    }

    @Override
    public void reloadIssueFromNetwork() {
        reloadIssue();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a sub-issue was closed, added or removed on another screen: GitHub's new progress
        if (subIssuesBox != null && subIssuesBox.isStale() && issue != null) {
            com.thirtydegreesray.openhub.util.PullRefresh.freshFromNow();
            reloadIssue();
        }
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.dispose();
        actions.clear();
        if (subIssuesBox != null) subIssuesBox.destroy();
        if (issueFieldsBox != null) issueFieldsBox.destroy();
        super.onDestroy();
    }

    /** Pull down on the timeline: the title, state and text of the issue too. */
    public void reloadIssue() {
        load(false);
    }

    @Override
    protected void onFragmentAttached(@NonNull Fragment fragment) {
        super.onFragmentAttached(fragment);
        if (fragment instanceof IssueTimelineFragment) {
            issueTimelineFragment = (IssueTimelineFragment) fragment;
            issueTimelineFragment.setListScrollListener(this);
        }
    }

    public void showAddCommentPage(@Nullable String text) {
        MarkdownEditorActivity.show(getActivity(), R.string.comment, ADD_COMMENT_REQUEST_CODE,
                text, issueTimelineFragment == null ? null : issueTimelineFragment.getIssueUsersExceptMe(),
                issue == null ? null : issue.getRepoAuthorName(), issue == null ? null : issue.getRepoName(),
                issue == null ? null : issue.getHtmlUrl(), commentDraftKey());
    }

    /** Where the unsent new comment of this issue is kept; null before the issue is loaded. */
    @Nullable
    private String commentDraftKey() {
        if (issue == null || issue.getRepoAuthorName() == null || issue.getRepoName() == null) return null;
        return CommentDrafts.issue(issue.getRepoAuthorName(), issue.getRepoName(), issue.getNumber());
    }

    /** The unsent new comment of this issue, null when there is none. */
    @Nullable
    public String commentDraft() {
        return CommentDrafts.get(this, commentDraftKey());
    }

    /** The edit button hangs over the start of the list: the first post begins below it. */
    private void makeRoom(boolean button) {
        View list = findViewById(R.id.recycler_view);
        if (list == null) return;
        int top = button ? Math.round(32 * getResources().getDisplayMetrics().density)
                : Math.round(Look.dimension(this, R.attr.look_list_gap));
        list.setPadding(list.getPaddingLeft(), top, list.getPaddingRight(), list.getPaddingBottom());
    }

    /** Whether a new comment can be written here: on a locked issue only with write access. */
    public boolean canComment() {
        return issue != null && (!issue.isLocked() || mayWrite());
    }

    public void onCommentBnClicked() {
        showAddCommentPage(null);
    }

    public void onEditBnClicked() {
        EditIssueActivity.showForEdit(getActivity(), issue, EDIT_ISSUE_REQUEST_CODE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (resultCode != RESULT_OK) return;
        if (requestCode == ADD_COMMENT_REQUEST_CODE) {
            String text = data.getExtras().getString("text");
            addComment(text);
            return;
        } else if (requestCode == EDIT_COMMENT_REQUEST_CODE) {
            String text = data.getExtras().getString("text");
            if (issueTimelineFragment != null) issueTimelineFragment.onEditComment(text);
            return;
        } else if (requestCode == EDIT_ISSUE_REQUEST_CODE) {
            issue = IntentCompat.getParcelableExtra(data, "issue", Issue.class);
            showIssue(issue);
            if (issueTimelineFragment != null) issueTimelineFragment.issueChanged(issue);
        } else if (requestCode == NEW_SUB_ISSUE_REQUEST_CODE) {
            Issue created = data == null ? null : IntentCompat.getParcelableExtra(data, "issue", Issue.class);
            if (created != null) subIssuesBox().addCreated(created);
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void finishAfterTransition() {
        // hide the FAB before the shared element transition back, on Back and on Up
        editBn.setVisibility(View.GONE);
        makeRoom(false);
        super.finishAfterTransition();
    }

    public void onUserAvatarClick() {
        if (issue != null) {
                ProfileActivity.show(getActivity(), userImageView,
                    issue.getUser().getLogin(), issue.getUser().getAvatarUrl());
        }
    }

    @Override
    protected void onToolbarDoubleClick() {
        super.onToolbarDoubleClick();
        if (issueTimelineFragment != null) issueTimelineFragment.scrollToTop();
    }

    @Override
    public void onScrollUp() {
        commentBn.zoomIn();
    }

    @Override
    public void onScrollDown() {
        commentBn.zoomOut();
    }

    private void showToggleIssueWarning(){
        String msg = String.format(getString(R.string.toggle_issue_warning),
                issue.getState().equals(Issue.IssueState.open) ?
                getString(R.string.close) : getString(R.string.reopen));
        new ScreenDialog.Builder(getActivity())
                .setTitle(R.string.warning_dialog_tile)
                .setMessage(msg)
                .setPositiveButton(R.string.confirm, (dialog, which) -> toggleState())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }


    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        userImageView = root.findViewById(R.id.user_avatar);
        issueTitle = root.findViewById(R.id.issue_title);
        issueRepo = root.findViewById(R.id.issue_repo);
        issueStateImg = root.findViewById(R.id.issue_state_img);
        issueStateText = root.findViewById(R.id.issue_state_text);
        commentBn = root.findViewById(R.id.comment_bn);
        editBn = root.findViewById(R.id.edit_bn);
        loader = root.findViewById(R.id.loader);
        ViewUtils.setOnClick(root, R.id.comment_bn, v -> onCommentBnClicked());
        ViewUtils.setOnClick(root, R.id.edit_bn, v -> onEditBnClicked());
        ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserAvatarClick());
    }
}
