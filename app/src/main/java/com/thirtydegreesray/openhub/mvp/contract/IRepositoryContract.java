package com.thirtydegreesray.openhub.mvp.contract;

import androidx.annotation.NonNull;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.Branch;
import com.thirtydegreesray.openhub.mvp.model.Repository;

import java.util.ArrayList;

/**
 * Created by ThirtyDegreesRay on 2017/8/9 21:40:25
 */

public interface IRepositoryContract {

    interface View extends IBaseContract.View{
        void showRepo(Repository repo);
        /** The first load failed: the reason and a button to try again instead of an empty screen. */
        void showLoadFailed(@NonNull String reason);
        /** The tabs show this branch from now on. */
        void showBranch(@NonNull Branch branch);
        void showBranchesAndTags(ArrayList<Branch> list, Branch curBranch);
        void invalidateOptionsMenu();

        /** GitHub confirmed the new star or watch state ({@code star}: the star, else watching). */
        void showStarOrWatchChanged(boolean star, boolean on);

        /** GitHub answered 404: no such repository, or a private one without access. */
        void showRepoNotFound();
    }

    interface Presenter extends IBaseContract.Presenter<IRepositoryContract.View>{
        void loadBranchesAndTags();
        void starRepo(boolean star);
        void watchRepo(boolean watch);
        void createFork();
        boolean isForkEnable();
        boolean isBookmarked();
        void bookmark(boolean bookmark);

        /** Loads the repository again from GitHub (after a commit on another screen). */
        void refreshRepository();
        void retry();
    }
}
