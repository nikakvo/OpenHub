package com.thirtydegreesray.openhub.ui.fragment;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.IssueEvent;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.mvp.model.request.CommentRequestModel;
import com.thirtydegreesray.openhub.ui.activity.IssueDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.MarkdownEditorActivity;
import com.thirtydegreesray.openhub.ui.activity.ViewerActivity;
import com.thirtydegreesray.openhub.ui.adapter.IssueTimelineAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.CommentQuote;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** An issue: its text as the first row, then the comments and events. */
public class IssueTimelineFragment extends PagedListFragment<IssueEvent, IssueTimelineAdapter> {

    /** GitHub lists the events of a change a moment after it. */
    private static final long EVENTS_DELAY_MS = 1500;

    @AutoAccess Issue issue;
    @AutoAccess String editingCommentId;
    /**
     * The first row on the screen before a rotation, -1 = none, and which part of its height was
     * above the screen: in the other direction the same text has another height.
     */
    @AutoAccess int placeRow = -1;
    @AutoAccess float placePart;

    public static IssueTimelineFragment create(@NonNull Issue issue) {
        IssueTimelineFragment fragment = new IssueTimelineFragment();
        fragment.setArguments(BundleHelper.builder().put("issue", issue).build());
        return fragment;
    }

    @NonNull
    @Override
    protected IssueTimelineAdapter createAdapter() {
        return new IssueTimelineAdapter(requireContext(), this);
    }

    @NonNull
    private static IssueService service() {
        return GitHubApi.service(IssueService.class);
    }

    // ---- list

    @NonNull
    @Override
    protected Observable<Response<ArrayList<IssueEvent>>> request(boolean forceNetwork, int page) {
        return service().getIssueTimeline(forceNetwork, issue.getRepoAuthorName(), issue.getRepoName(),
                issue.getNumber(), page);
    }

    @NonNull
    @Override
    protected ArrayList<IssueEvent> prepare(int page, @NonNull ArrayList<IssueEvent> rows) {
        // events the app has no words for, and events of nobody
        rows.removeIf(event -> event.getType() == null
                || event.getType() != IssueEvent.Type.commented && event.getActor() == null);
        if (page == 1) {
            rows.add(0, firstRow());
            return rows;
        }
        // a comment written here stands at the end until its page comes
        Set<String> ids = new HashSet<>();
        for (IssueEvent event : rows) if (event.getId() != null) ids.add(event.getId());
        rows().removeIf(event -> event.getType() == IssueEvent.Type.commented && event.getParentIssue() == null
                && ids.contains(event.getId()));
        return rows;
    }

    @NonNull
    private IssueEvent firstRow() {
        IssueEvent first = new IssueEvent();
        first.setType(IssueEvent.Type.commented);
        first.setUser(issue.getUser());
        first.setCreatedAt(issue.getCreatedAt());
        first.setHtmlUrl(issue.getHtmlUrl());
        fillFirstRow(first);
        return first;
    }

    private void fillFirstRow(@NonNull IssueEvent first) {
        first.setBody(issue.getBody());
        first.setBodyHtml(issue.getBodyHtml());
        first.setParentIssue(issue);
    }

    private boolean hasFirstRow() {
        return !rows().isEmpty() && rows().get(0).getParentIssue() != null;
    }

    @Override
    protected void onReLoadData() {
        super.onReLoadData();
        if (getActivity() instanceof IssueDetailActivity) ((IssueDetailActivity) getActivity()).reloadIssue();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_comments);
    }

    // ---- the place after a rotation

    /** Rows get their height when their text is drawn, a moment after they are back. */
    private static final long PLACE_MS = 3000;

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        LinearLayoutManager rows = recyclerView == null ? null : (LinearLayoutManager) recyclerView.getLayoutManager();
        placeRow = rows == null ? -1 : rows.findFirstVisibleItemPosition();
        View row = placeRow < 0 ? null : rows.findViewByPosition(placeRow);
        placePart = row == null || row.getHeight() == 0 ? 0
                : (recyclerView.getPaddingTop() - rows.getDecoratedTop(row)) / (float) row.getHeight();
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null && placeRow >= 0 && placePart > 0) keepPlace(placeRow, placePart);
    }

    private void keepPlace(int position, float part) {
        LinearLayoutManager rows = (LinearLayoutManager) recyclerView.getLayoutManager();
        if (rows == null) return;
        int[] height = {0};
        View.OnLayoutChangeListener grown = (v, l, t, r, b, ol, ot, or, ob) -> {
            View row = rows.findViewByPosition(position);
            if (row == null || row.getHeight() == height[0]) return;
            height[0] = row.getHeight();
            v.post(() -> rows.scrollToPositionWithOffset(position, -Math.round(part * height[0])));
        };
        recyclerView.addOnLayoutChangeListener(grown);
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView list, int state) {
                // the user scrolls: from now on the place is his
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) list.removeOnLayoutChangeListener(grown);
            }
        });
        RecyclerView list = recyclerView;
        list.postDelayed(() -> list.removeOnLayoutChangeListener(grown), PLACE_MS);
    }

    // ---- what the screen around it tells

    /** The issue was loaded again or changed: its text at the top of the timeline. */
    public void issueReloaded(@NonNull Issue issue) {
        this.issue = issue;
        if (getView() == null || !hasFirstRow()) return;
        fillFirstRow(rows().get(0));
        adapter.notifyItemChanged(0);
    }

    /** The issue was changed: its text now, and the events GitHub adds for it. */
    public void issueChanged(@NonNull Issue issue) {
        issueReloaded(issue);
        if (getView() == null) return;
        getView().postDelayed(() -> {
            if (isAdded() && getView() != null) reload();
        }, EVENTS_DELAY_MS);
    }

    /** The parent or the sub-issues changed: draw the first item again. */
    public void subIssuesChanged() {
        if (getView() != null && hasFirstRow()) adapter.notifyItemChanged(0);
    }

    public void addComment(@NonNull IssueEvent event) {
        rows().add(event);
        postNotifyDataSetChanged();
        recyclerView.smoothScrollToPosition(adapter.getItemCount() - 1);
    }

    /** Everybody who took part, for the list behind @. */
    @NonNull
    public ArrayList<String> getIssueUsersExceptMe() {
        Set<String> users = new java.util.LinkedHashSet<>();
        for (IssueEvent event : rows()) {
            User user = event.getUser() == null ? event.getActor() : event.getUser();
            if (user != null) users.add(user.getLogin());
        }
        users.remove(AppData.INSTANCE.getLoggedUser().getLogin());
        return new ArrayList<>(users);
    }

    // ---- rows

    @Override
    public void onItemClick(int position, @NonNull View view) {
        IssueEvent event = rows().get(position);
        if (event.getType() == IssueEvent.Type.commented) {
            ViewerActivity.showMdSource(getActivity(), getString(R.string.comment), event.getBodyHtml());
        }
    }

    /** GitHub lets change a comment who wrote it and who may write in the repository. */
    private boolean canChange(@NonNull IssueEvent comment) {
        String me = AppData.INSTANCE.getLoggedUser().getLogin();
        return getActivity() instanceof IssueDetailActivity && ((IssueDetailActivity) getActivity()).mayWrite()
                || comment.getUser() != null && me.equals(comment.getUser().getLogin());
    }

    @Override
    public boolean onItemLongClick(final int position, @NonNull View view) {
        final IssueEvent issueEvent = rows().get(position);
        if(!IssueEvent.Type.commented.equals(issueEvent.getType())){
            return true;
        }

        // Quote reply, Mention @login, Share, then Edit and Delete on your own comments
        final IssueDetailActivity page = getActivity() instanceof IssueDetailActivity
                ? (IssueDetailActivity) getActivity() : null;
        final boolean canWrite = page != null && page.canComment();
        final String login = issueEvent.getUser() == null ? null : issueEvent.getUser().getLogin();
        final String quote = CommentQuote.quote(issueEvent.getBody());
        final List<String> labels = new ArrayList<>();
        final List<Integer> ids = new ArrayList<>();
        if (canWrite && !quote.isEmpty()) {
            labels.add(getString(R.string.comment_quote_reply));
            ids.add(1);
        }
        String me = AppData.INSTANCE.getLoggedUser() == null ? null : AppData.INSTANCE.getLoggedUser().getLogin();
        if (canWrite && CommentQuote.canMention(login, me, false)) {
            labels.add(getString(R.string.comment_mention, login));
            ids.add(2);
        }
        labels.add(getString(R.string.share));
        ids.add(3);
        if (!StringUtils.isBlank(issueEvent.getBody())) {
            labels.add(getString(R.string.copy_text));
            ids.add(6);
        }
        if(position != 0 && canChange(issueEvent)){
            labels.add(getString(R.string.edit));
            ids.add(4);
            labels.add(getString(R.string.delete));
            ids.add(5);
        }
        new ScreenDialog.Builder(getActivity())
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        switch (ids.get(which)){
                            case 1:
                                page.showAddCommentPage(CommentQuote.addQuote(page.commentDraft(), quote));
                                break;
                            case 2:
                                page.showAddCommentPage(CommentQuote.addMention(page.commentDraft(), login));
                                break;
                            case 3:
                                AppOpener.shareText(getActivity(), issueEvent.getHtmlUrl());
                                break;
                            case 4:
                                editComment(issueEvent.getId(), issueEvent.getBody());
                                break;
                            case 5:
                                confirmDelete(issueEvent);
                                break;
                            case 6:
                                AppUtils.copyToClipboard(requireContext(), issueEvent.getBody());
                                break;
                        }
                    }
                })
                .show();
        return true;
    }

    private void confirmDelete(@NonNull IssueEvent comment) {
        new ScreenDialog.Builder(requireActivity())
                .setTitle(R.string.warning_dialog_tile)
                .setMessage(R.string.delete_comment_warning)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> perform(() -> {
                    GitHubApi.call(service().deleteComment(issue.getRepoAuthorName(), issue.getRepoName(),
                            comment.getId()));
                    return true;
                }, done -> {
                    int position = rows().indexOf(comment);
                    if (position < 0) return;
                    rows().remove(position);
                    adapter.notifyItemRemoved(position);
                    if (getActivity() instanceof IssueDetailActivity) {
                        ((IssueDetailActivity) getActivity()).commentsChanged(-1);
                    }
                }))
                .show();
    }

    private void editComment(@NonNull String id, String body) {
        editingCommentId = id;
        MarkdownEditorActivity.show(getActivity(), R.string.comment, IssueDetailActivity.EDIT_COMMENT_REQUEST_CODE,
                body, null, issue.getRepoAuthorName(), issue.getRepoName(), issue.getHtmlUrl());
    }

    /** The editor is done; it opens again with the text when GitHub refuses. */
    public void onEditComment(String body) {
        final String id = editingCommentId;
        perform(() -> GitHubApi.call(service().editComment(issue.getRepoAuthorName(), issue.getRepoName(), id,
                new CommentRequestModel(body))), edited -> {
            for (IssueEvent event : rows()) {
                if (!id.equals(event.getId())) continue;
                event.setBody(edited.getBody());
                event.setBodyHtml(edited.getBodyHtml());
            }
            postNotifyDataSetChanged();
            showSuccessToast(getString(R.string.comment_success));
        }, error -> editComment(id, body));
    }
}
