

package com.thirtydegreesray.openhub.mvp.model;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.util.ArrayList;

/**
 * Created by ThirtyDegreesRay on 2017/8/23 21:33:09
 */

public class EventPayload {

    public enum RefType{
        repository, branch, tag
    }

    public enum IssueEventActionType{
        assigned, unassigned, labeled, unlabeled, opened,
        edited, milestoned, demilestoned, closed, reopened
    }

    public enum MemberEventActionType{
        added, deleted, edited
    }

    public enum OrgBlockEventActionType{
        blocked, unblocked
    }

    public enum PullRequestReviewCommentEventActionType{
        created, edited, deleted
    }

    public enum PullRequestReviewEventActionType{
        created, submitted, edited, dismissed, updated
    }

    //PushEvent
    @SerializedName("push_id") private String pushId;
    private int size;
    @SerializedName("distinct_size") private int distinctSize;
    private String ref; //PushEvent&CreateEvent
    private String head;
    private String before;
    private ArrayList<PushEventCommit> commits;

    //WatchEvent&PullRequestEvent
    private String action;

    //CreateEvent
    @SerializedName("ref_type") private RefType refType;
    @SerializedName("master_branch") private String masterBranch;
    private String description;
    @SerializedName("pusher_type") private String pusherType;

    //ReleaseEvent
    private Release release;
    //IssueCommentEvent
    private Issue issue;
    private IssueEvent comment;

    //MemberEvent
    private User member;

    private User organization;
    @SerializedName("blocked_user") private User blockedUser;

    //PullRequestEvent, PullRequestReviewEvent, PullRequestReviewCommentEvent
    @SerializedName("pull_request") private Target pullRequest;
    //ForkEvent
    private Target forkee;

    /** What GitHub still sends of a pull request or a fork: enough to open it. */
    private static final class Target {
        int number;
        @SerializedName("full_name") String fullName;
    }

    /** Number of the pull request, 0 = none. */
    public int getPullNumber() {
        return pullRequest == null ? 0 : pullRequest.number;
    }

    /** owner/repo of the new fork. */
    @Nullable
    public String getForkName() {
        return forkee == null ? null : forkee.fullName;
    }

    /** Whether the push has two commits that can be compared (a new or deleted branch has not). */
    public boolean isComparable() {
        return !none(before) && !none(head);
    }

    private static boolean none(@Nullable String sha) {
        return StringUtils.isBlank(sha) || sha.matches("0+");
    }


    public String getPushId() {
        return pushId;
    }

    public void setPushId(String pushId) {
        this.pushId = pushId;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }

    public int getDistinctSize() {
        return distinctSize;
    }

    public void setDistinctSize(int distinctSize) {
        this.distinctSize = distinctSize;
    }

    public String getRef() {
        return ref;
    }

    public String getBranch(){
        // refs/heads/feature/login: the name of a branch may have a "/" in it
        return StringUtils.isBlank(ref) ? null : ref.replaceFirst("^refs/(heads|tags)/", "");
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    public String getHead() {
        return head;
    }

    public void setHead(String head) {
        this.head = head;
    }

    public String getBefore() {
        return before;
    }

    public void setBefore(String before) {
        this.before = before;
    }

    public ArrayList<PushEventCommit> getCommits() {
        return commits;
    }

    public void setCommits(ArrayList<PushEventCommit> commits) {
        this.commits = commits;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public RefType getRefType() {
        return refType;
    }

    public void setRefType(RefType refType) {
        this.refType = refType;
    }

    public String getMasterBranch() {
        return masterBranch;
    }

    public void setMasterBranch(String masterBranch) {
        this.masterBranch = masterBranch;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPusherType() {
        return pusherType;
    }

    public void setPusherType(String pusherType) {
        this.pusherType = pusherType;
    }

    public Release getRelease() {
        return release;
    }

    public void setRelease(Release release) {
        this.release = release;
    }

    public Issue getIssue() {
        return issue;
    }

    public void setIssue(Issue issue) {
        this.issue = issue;
    }

    public IssueEvent getComment() {
        return comment;
    }

    public void setComment(IssueEvent comment) {
        this.comment = comment;
    }

    public User getMember() {
        return member;
    }

    public void setMember(User member) {
        this.member = member;
    }

    public User getOrganization() {
        return organization;
    }

    public void setOrganization(User organization) {
        this.organization = organization;
    }

    public User getBlockedUser() {
        return blockedUser;
    }

    public void setBlockedUser(User blockedUser) {
        this.blockedUser = blockedUser;
    }
}
