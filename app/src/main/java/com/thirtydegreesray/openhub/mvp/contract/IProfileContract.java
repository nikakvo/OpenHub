

package com.thirtydegreesray.openhub.mvp.contract;

import androidx.annotation.NonNull;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.User;

/**
 * Created on 2017/7/18.
 *
 * @author ThirtyDegreesRay
 */

public interface IProfileContract {

    interface View extends IBaseContract.View{
        void showProfileInfo(User user);
        /** The first load failed: the reason and a button to try again instead of an empty screen. */
        void showLoadFailed(@NonNull String reason);
        void invalidateOptionsMenu();
        /** GitHub confirmed that the user is followed, or no longer. */
        void showFollowChanged(boolean following);
    }

    interface Presenter extends IBaseContract.Presenter<IProfileContract.View>{
        void followUser(boolean follow);
        boolean isBookmarked();
        void bookmark(boolean bookmark);
        /** Loads the profile again from GitHub (pull down). */
        void reloadProfile();
        void retry();
    }

}
