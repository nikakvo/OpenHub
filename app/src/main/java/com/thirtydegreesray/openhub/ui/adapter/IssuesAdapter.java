package com.thirtydegreesray.openhub.ui.adapter;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;


/**
 * Created by ThirtyDegreesRay on 2017/9/20 14:58:40
 */

public class IssuesAdapter extends BaseAdapter<IssuesAdapter.ViewHolder, Issue> {

    private boolean isUserIssues = false;

    public IssuesAdapter(Context context, BaseFragment fragment) {
        super(context, fragment);
    }

    public void setUserIssues(boolean userIssues) {
        isUserIssues = userIssues;
    }

    @Override
    protected int getLayoutId(int viewType) {
        return Look.layout(context, R.layout.layout_item_issue, R.layout.layout_item_issue_classic);
    }

    @Override
    protected ViewHolder getViewHolder(View itemView, int viewType) {
        return new ViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        Issue model = data.get(position);
        GlideApp.with(fragment)
                .load(model.getUser().getAvatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(holder.userAvatar);
        if (holder.state != null) showState(holder.state, model);
        if (holder.labels != null) {
            boolean any = model.getLabels() != null && !model.getLabels().isEmpty();
            holder.labels.setText(any ? ViewUtils.getLabelsSpan(context, model.getLabels()) : "");
            holder.labels.setVisibility(any ? View.VISIBLE : View.GONE);
        }
        holder.userName.setText(model.getUser().getLogin());
        holder.issueTitle.setText(model.getTitle());
        holder.commentNum.setText(String.valueOf(model.getCommentNum()));
        holder.time.setText(StringUtils.getNewsTimeStr(context, model.getCreatedAt()));
        if(isUserIssues) {
            holder.repoFullName.setText(model.getRepoFullName().concat(" #").concat(String.valueOf(model.getNumber())));
        } else {
            holder.repoFullName.setText(("#").concat(String.valueOf(model.getNumber())));
        }
        // GitHub's own progress of the sub-issues, like the issue list on github.com
        com.thirtydegreesray.openhub.mvp.model.Issue.SubIssuesSummary summary = model.getSubIssuesSummary();
        if (summary != null && summary.total > 0) {
            holder.repoFullName.append("  ·  " + context.getString(R.string.issue_list_sub_issues,
                    summary.completed, summary.total));
        }
        com.thirtydegreesray.openhub.mvp.model.Issue.DependenciesSummary deps = model.getDependenciesSummary();
        if (deps != null && deps.blockedBy > 0) {
            holder.repoFullName.append("  ·  " + context.getString(R.string.issue_list_blocked_by, deps.blockedBy));
        }
        // the issue type first, with its color, like the issue list on github.com
        com.thirtydegreesray.openhub.mvp.model.Issue.IssueType type = model.getType();
        if (type != null && !com.thirtydegreesray.openhub.util.StringUtils.isBlank(type.name)) {
            android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder(
                    com.thirtydegreesray.openhub.ui.widget.IssueFieldsBox.dotted(type.name, type.color));
            line.append("  ·  ").append(holder.repoFullName.getText());
            holder.repoFullName.setText(line);
        }
    }

    /** Open is green; closed as completed is purple, for any other reason gray, as on github.com. */
    private void showState(@NonNull TextView pill, @NonNull Issue issue) {
        if (issue.getState() == Issue.IssueState.closed) {
            boolean completed = issue.getStateReason() == null || "completed".equals(issue.getStateReason());
            pill.setText(R.string.closed);
            Look.pill(pill, context.getColor(completed ? R.color.pull_merged : R.color.pull_draft),
                    R.drawable.ic_issues_closed);
        } else {
            pill.setText(R.string.open);
            Look.pill(pill, context.getColor(R.color.pull_open), R.drawable.ic_issues);
        }
    }

    class ViewHolder extends BaseViewHolder {

        ImageView userAvatar;
        TextView userName;
        TextView time;
        TextView issueTitle;
        TextView commentNum;
        TextView repoFullName;
        /** Not in the classic row. */
        @Nullable TextView state;
        @Nullable TextView labels;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        public void onUserClick(){
            if(getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                Issue issue = data.get(getBindingAdapterPosition());
                ProfileActivity.show((Activity) context, userAvatar, issue.getUser().getLogin(),
                        issue.getUser().getAvatarUrl());
            }
        }


        @Override
        protected void bindViews(View root) {
            super.bindViews(root);
            userAvatar = root.findViewById(R.id.user_avatar);
            userName = root.findViewById(R.id.user_name);
            time = root.findViewById(R.id.time);
            issueTitle = root.findViewById(R.id.issue_title);
            commentNum = root.findViewById(R.id.comment_num);
            repoFullName = root.findViewById(R.id.repo_full_name);
            state = root.findViewById(R.id.issue_state);
            labels = root.findViewById(R.id.issue_labels);
            ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserClick());
            ViewUtils.setOnClick(root, R.id.user_name, v -> onUserClick());
        }
    }

}
