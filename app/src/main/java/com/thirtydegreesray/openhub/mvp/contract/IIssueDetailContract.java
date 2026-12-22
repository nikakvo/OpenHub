package com.thirtydegreesray.openhub.mvp.contract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.IssueEvent;

/**
 * Created by ThirtyDegreesRay on 2017/9/26 16:18:18
 */

public interface IIssueDetailContract {

    interface View extends IBaseContract.View{
        void showIssue(@NonNull Issue issue);
        void showAddedComment(@NonNull IssueEvent event);
        /** The first load failed: the reason and a button to try again instead of an empty screen. */
        void showLoadFailed(@NonNull String reason);
        void showAddCommentPage(@Nullable String text);
        /** GitHub has no issue with this number: like github.com, open the discussion with it. */
        void openAsDiscussion(@NonNull String owner, @NonNull String repo, int number);
    }

    interface Presenter extends IBaseContract.Presenter<IIssueDetailContract.View> {
        void addComment(@NonNull String text);
        void toggleIssueState();
        /** Loads the issue again from GitHub (pull down on the timeline). */
        void reloadIssue();
        void retry();
    }

}
