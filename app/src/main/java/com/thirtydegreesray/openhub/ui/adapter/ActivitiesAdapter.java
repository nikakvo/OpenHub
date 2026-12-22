

package com.thirtydegreesray.openhub.ui.adapter;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.StyleSpan;
import android.text.style.TextAppearanceSpan;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.mvp.model.Event;
import com.thirtydegreesray.openhub.mvp.model.EventPayload;
import com.thirtydegreesray.openhub.mvp.model.PushEventCommit;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.ui.widget.EllipsizeLineSpan;
import com.thirtydegreesray.openhub.util.GitHubHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.util.ArrayList;
import java.util.regex.Matcher;


/**
 * Created by ThirtyDegreesRay on 2017/8/24 11:33:08
 */

public class ActivitiesAdapter extends BaseAdapter<ActivitiesAdapter.ViewHolder, Event> {

    /** GitHub no longer sends the commits of a push with it: asked for when the row is shown. */
    public interface PushListener {
        void onPushShown(@NonNull Event push);
    }

    @NonNull private final PushListener pushes;

    public ActivitiesAdapter(Context context, BaseFragment fragment, @NonNull PushListener pushes) {
        super(context, fragment);
        this.pushes = pushes;
    }

    @Override
    protected int getLayoutId(int viewType) {
        return R.layout.layout_item_activity;
    }

    @Override
    protected ViewHolder getViewHolder(View itemView, int viewType) {
        return new ViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        Event model = data.get(position);
        GlideApp.with(fragment)
                .load(model.getActor().getAvatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(holder.userAvatar);
        holder.userName.setText(model.getActor().getLogin());
        holder.time.setText(StringUtils.getNewsTimeStr(context, model.getCreatedAt()));

        holder.setActionAndDesc(model);
    }

    class ViewHolder extends BaseViewHolder {

        ImageView userAvatar;
        TextView userName;
        TextView time;
        TextView action;
        TextView desc;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        void onUserClick() {
            if(getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                String loginId = data.get(getBindingAdapterPosition()).getActor().getLogin();
                String userAvatar = data.get(getBindingAdapterPosition()).getActor().getAvatarUrl();
                ProfileActivity.show((Activity) context, ViewHolder.this.userAvatar, loginId, userAvatar);
            }
        }

        //TODO to be better event action and desc
        void setActionAndDesc(Event model) {
            String actionStr = null;
            SpannableStringBuilder descSpan = null;
            String fullName = model.getRepo() != null ? model.getRepo().getFullName() : null;
            EventPayload.RefType refType = model.getPayload().getRefType();
            String action = model.getPayload() != null ? model.getPayload().getAction() : null;

            if (model.getType() == null) { // a kind GitHub added later
                showAction(getString(R.string.activity_other), fullName == null ? "GitHub" : fullName);
                desc.setVisibility(View.GONE);
                return;
            }
            switch (model.getType()) {
                case CommitCommentEvent:
                    actionStr = String.format(getString(R.string.created_comment_on_commit), fullName);
                    descSpan = comment(model);
                    break;
                case CreateEvent:
                    if (EventPayload.RefType.repository.equals(refType)) {
                        actionStr = String.format(getString(R.string.created_repo), fullName);
                    } else if (EventPayload.RefType.branch.equals(refType)) {
                        actionStr = String.format(getString(R.string.created_branch_at),
                                model.getPayload().getRef(), fullName);
                    } else if (EventPayload.RefType.tag.equals(refType))  {
                        actionStr = String.format(getString(R.string.created_tag_at),
                                model.getPayload().getRef(), fullName);
                    }
                    break;
                case DeleteEvent:
                    if (EventPayload.RefType.branch.equals(refType)) {
                        actionStr = String.format(getString(R.string.delete_branch_at),
                                model.getPayload().getRef(), fullName);
                    } else if (EventPayload.RefType.tag.equals(refType))  {
                        actionStr = String.format(getString(R.string.delete_tag_at),
                                model.getPayload().getRef(), fullName);
                    }
                    break;
                case ForkEvent:
                    String oriRepo = model.getRepo().getFullName();
                    String newRepo = model.getPayload().getForkName();
                    if (newRepo == null) newRepo = model.getActor().getLogin() + "/" + model.getRepo().getName();
                    actionStr = String.format(getString(R.string.forked_to), oriRepo, newRepo);
                    break;
                case GollumEvent:
                    actionStr = String.format(getString(R.string.edited_wiki_of), fullName);
                    break;

                case InstallationEvent:
                    actionStr = action + " an GitHub App ";
                    break;
                case InstallationRepositoriesEvent:
                    actionStr = action + " repository from an installation ";
                    break;
                case IssueCommentEvent:
                    actionStr = String.format(getString(R.string.created_comment_on_issue),
                            issueNumber(model), model.getRepo().getFullName());
                    descSpan = comment(model);
                    break;
                case IssuesEvent:
                    String issueEventStr = getIssueEventStr(action);
                    actionStr = String.format(issueEventStr,
                            issueNumber(model), model.getRepo().getFullName());
                    descSpan = text(model.getPayload().getIssue() == null ? null
                            : model.getPayload().getIssue().getTitle());
                    break;

                case MarketplacePurchaseEvent:
                    actionStr = action + " marketplace plan ";
                    break;
                case MemberEvent:
                    String memberEventStr = getMemberEventStr(action);
                    actionStr = String.format(memberEventStr,
                            model.getPayload().getMember().getLogin(), fullName);
                    break;
                case OrgBlockEvent:
                    String orgBlockEventStr ;
                    if(EventPayload.OrgBlockEventActionType.blocked.name().equals(action)){
                        orgBlockEventStr = getString(R.string.org_blocked_user);
                    }else{
                        orgBlockEventStr = getString(R.string.org_unblocked_user);
                    }
                    actionStr = String.format(orgBlockEventStr,
                            model.getPayload().getOrganization().getLogin(),
                            model.getPayload().getBlockedUser().getLogin());
                    break;
                case ProjectCardEvent:
                    actionStr = action + " a project ";
                    break;
                case ProjectColumnEvent:
                    actionStr = action + " a project ";
                    break;

                case ProjectEvent:
                    actionStr = action + " a project ";
                    break;
                case PublicEvent:
                    actionStr = String.format(getString(R.string.made_repo_public), fullName);
                    break;
                case PullRequestEvent:
                    actionStr = String.format(getString(R.string.pull_request_event),
                            action == null ? getString(R.string.updated_action) : action.replace('_', ' '),
                            model.getPayload().getPullNumber(), fullName);
                    break;
                case PullRequestReviewEvent:
                    String pullRequestReviewStr = getPullRequestReviewEventStr(action);
                    actionStr = String.format(pullRequestReviewStr, fullName);
                    break;
                case PullRequestReviewCommentEvent:
                    String pullRequestCommentStr = getPullRequestReviewCommentEventStr(action);
                    actionStr = String.format(pullRequestCommentStr, fullName);
                    descSpan = comment(model);
                    break;

                case PushEvent:
                    pushes.onPushShown(model);
                    String branch = model.getPayload().getBranch();
                    actionStr = String.format(getString(R.string.push_to), branch, fullName);

                    descSpan = new SpannableStringBuilder("");
                    ArrayList commits = model.getPayload().getCommits();
                    int count = commits != null ? commits.size() : 0;
                    int maxLines = 4;
                    int max = count > maxLines ? maxLines - 1 : count;

                    for (int i = 0; i < max; i++) {
                        PushEventCommit commit = model.getPayload().getCommits().get(i);
                        if (i != 0) {
                            descSpan.append("\n");
                        }

                        int lastLength = descSpan.length();
                        String sha = commit.getSha().substring(0, 7);
                        descSpan.append(sha);
                        descSpan.setSpan(new TextAppearanceSpan(context, R.style.text_link),
                                lastLength, lastLength + sha.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                        descSpan.append(" ");
                        descSpan.append(getFirstLine(commit.getMessage()));

                        descSpan.setSpan(new EllipsizeLineSpan(i == (count - 1) ? 0 : 0),
                                lastLength, descSpan.length(), 0);
                    }
                    if(count > maxLines){
                        descSpan.append("\n").append("...");
                    }
                    break;
                case ReleaseEvent:
                    actionStr = String.format(getString(R.string.published_release_at),
                            model.getPayload().getRelease().getTagName(), fullName);
                    break;
                case WatchEvent:
                    actionStr = String.format(getString(R.string.starred_repo), fullName);
                    break;
            }

            this.action.setVisibility(View.VISIBLE);
            if(descSpan != null){
                desc.setVisibility(View.VISIBLE);
                desc.setText(descSpan);
            }else{
                desc.setVisibility(View.GONE);
            }
            showAction(actionStr);
        }

        private void showAction(@NonNull String format, @NonNull String name) {
            this.action.setVisibility(View.VISIBLE);
            showAction(String.format(format, name));
        }

        /** The sentence, with the names of repositories in bold. */
        private void showAction(@Nullable String sentence) {
            String str = sentence == null ? "" : StringUtils.upCaseFirstChar(sentence);
            SpannableStringBuilder span = new SpannableStringBuilder(str);
            Matcher matcher = GitHubHelper.REPO_FULL_NAME_PATTERN.matcher(str);
            while (matcher.find()) {
                span.setSpan(new StyleSpan(Typeface.BOLD), matcher.start(), matcher.end(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            this.action.setText(span);
        }

        @Nullable
        private SpannableStringBuilder text(@Nullable String text) {
            return text == null ? null : new SpannableStringBuilder(text);
        }

        @Nullable
        private SpannableStringBuilder comment(@NonNull Event model) {
            return model.getPayload().getComment() == null ? null
                    : text(model.getPayload().getComment().getBody());
        }

        private int issueNumber(@NonNull Event model) {
            return model.getPayload().getIssue() == null ? 0 : model.getPayload().getIssue().getNumber();
        }

        /** GitHub adds actions from time to time; an unknown one is no reason to fail. */
        @NonNull
        private <E extends Enum<E>> E actionOf(@NonNull Class<E> actions, @Nullable String action,
                                               @NonNull E otherwise) {
            if (action == null) return otherwise;
            try {
                return Enum.valueOf(actions, action);
            } catch (IllegalArgumentException e) {
                return otherwise;
            }
        }

        private String getFirstLine(String str){
            if(str == null || !str.contains("\n")) return str;
            return str.substring(0, str.indexOf("\n"));
        }

        private String getPullRequestReviewEventStr(String action){
            EventPayload.PullRequestReviewEventActionType actionType =
                    actionOf(EventPayload.PullRequestReviewEventActionType.class, action,
                            EventPayload.PullRequestReviewEventActionType.submitted);
            switch (actionType){
                case created:
                    return getString(R.string.created_pull_request_review_at);
                case submitted:
                    return getString(R.string.submitted_pull_request_review_at);
                case edited:
                    return getString(R.string.edited_pull_request_review_at);
                case dismissed:
                    return getString(R.string.dismissed_pull_request_review_at);
                case updated:
                    return getString(R.string.updated_pull_request_review_at);
                default:
                    return getString(R.string.submitted_pull_request_review_at);
            }
        }

        private String getPullRequestReviewCommentEventStr(String action){
            EventPayload.PullRequestReviewCommentEventActionType actionType =
                    actionOf(EventPayload.PullRequestReviewCommentEventActionType.class, action,
                            EventPayload.PullRequestReviewCommentEventActionType.created);
            switch (actionType){
                case created:
                    return getString(R.string.created_pull_request_comment_at);
                case edited:
                    return getString(R.string.edited_pull_request_comment_at);
                case deleted:
                    return getString(R.string.deleted_pull_request_comment_at);
                default:
                    return getString(R.string.created_pull_request_comment_at);
            }
        }

        private String getMemberEventStr(String action){
            EventPayload.MemberEventActionType actionType = actionOf(EventPayload.MemberEventActionType.class, action,
                            EventPayload.MemberEventActionType.added);
            switch (actionType){
                case added:
                    return getString(R.string.added_member_to);
                case deleted:
                    return getString(R.string.deleted_member_at);
                case edited:
                    return getString(R.string.edited_member_at);
                default:
                    return getString(R.string.added_member_to);
            }
        }

        private String getIssueEventStr(String action){
            EventPayload.IssueEventActionType actionType = actionOf(EventPayload.IssueEventActionType.class, action,
                            EventPayload.IssueEventActionType.edited);
            switch (actionType){
                case assigned:
                    return getString(R.string.assigned_issue_at);
                case unassigned:
                    return getString(R.string.unassigned_issue_at);
                case labeled:
                    return getString(R.string.labeled_issue_at);
                case unlabeled:
                    return getString(R.string.unlabeled_issue_at);
                case opened:
                    return getString(R.string.opened_issue_at);

                case edited:
                    return getString(R.string.edited_issue_at);
                case milestoned:
                    return getString(R.string.milestoned_issue_at);
                case demilestoned:
                    return getString(R.string.demilestoned_issue_at);
                case closed:
                    return getString(R.string.closed_issue_at);
                case reopened:
                    return getString(R.string.reopened_issue_at);

                default:
                    return getString(R.string.opened_issue_at);
            }
        }


        @Override
        protected void bindViews(View root) {
            super.bindViews(root);
            userAvatar = root.findViewById(R.id.user_avatar);
            userName = root.findViewById(R.id.user_name);
            time = root.findViewById(R.id.time);
            action = root.findViewById(R.id.action);
            desc = root.findViewById(R.id.desc);
            ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserClick());
            ViewUtils.setOnClick(root, R.id.user_name, v -> onUserClick());
        }
    }

}
