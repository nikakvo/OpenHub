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
import androidx.fragment.app.Fragment;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.Bookmark;
import com.thirtydegreesray.openhub.dao.Trace;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.base.PagerActivity;
import com.thirtydegreesray.openhub.ui.adapter.base.FragmentPagerModel;
import com.thirtydegreesray.openhub.ui.adapter.base.FragmentViewPagerAdapter;
import com.thirtydegreesray.openhub.ui.fragment.ActivityFragment;
import com.thirtydegreesray.openhub.ui.fragment.ProfileInfoFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepositoriesFragment;
import com.thirtydegreesray.openhub.ui.widget.HeaderBelowToolbar;
import com.thirtydegreesray.openhub.ui.widget.LoadFailed;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.LocalChanges;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.ProfileHeader;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Created by ThirtyDegreesRay on 2017/8/23 11:39:13
 */

public class ProfileActivity extends PagerActivity {

    public static void show(@NonNull Activity activity, @NonNull String loginId) {
        show(activity, loginId, null);
    }

    public static void show(@NonNull Activity activity,
                            @NonNull String loginId, @Nullable String userAvatar) {
        show(activity, null, loginId, userAvatar);
    }

    public static void show(@NonNull Activity activity, @Nullable View userAvatarView,
                            @NonNull String loginId, @Nullable String userAvatar) {
        Intent intent = createIntent(activity, loginId, userAvatar);
        if (userAvatarView != null) {
            ActivityOptionsCompat optionsCompat = ActivityOptionsCompat
                    .makeSceneTransitionAnimation(activity, userAvatarView, "userAvatar");
            activity.startActivity(intent, optionsCompat.toBundle());
        } else {
            activity.startActivity(intent);
        }
    }

    public static Intent createIntent(@NonNull Activity activity, @NonNull String loginId) {
        return createIntent(activity, loginId, null);
    }

    public static Intent createIntent(@NonNull Activity activity, @NonNull String loginId,
                                      @Nullable String userAvatar) {
        return new Intent(activity, ProfileActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("loginId", loginId)
                        .put("userAvatar", userAvatar)
                        .build());
    }

    /** The screen slides in first; the header moves less when the profile comes after it. */
    private static final long LOAD_DELAY_MS = 500;

    @AutoAccess String loginId;
    @AutoAccess String userAvatar;
    @AutoAccess User user;
    /** This visit is in the history already. */
    @AutoAccess boolean isTraceSaved;

    private boolean isAvatarSetted = false;
    /** Whether the user follows this one; null before GitHub answered. */
    @Nullable private Boolean following;
    private boolean bookmarked;
    @Nullable private Disposable loading;
    private final CompositeDisposable actions = new CompositeDisposable();

    ImageView userImageViewBg;
    ImageView userImageView;
    ProgressBar loader;
    TextView joinedTime;
    TextView location;
    TextView profileName;

    @Override
    protected void initActivity() {
        super.initActivity();
        pagerAdapter = new FragmentViewPagerAdapter(this);
    }

    @Nullable
    @Override
    protected int getContentView() {
        return R.layout.activity_profile;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (user != null) {
            getMenuInflater().inflate(R.menu.menu_profile, menu);
            MenuItem followItem = menu.findItem(R.id.action_follow);
            MenuItem bookmark = menu.findItem(R.id.action_bookmark);
            followItem.setVisible(user.isUser() && following != null);
            followItem.setTitle(Boolean.TRUE.equals(following) ? R.string.unfollow : R.string.follow);
            bookmark.setTitle(bookmarked ?
                    getString(R.string.remove_bookmark) : getString(R.string.bookmark));
        }
        return true;
    }

    /** "My Profile" in the Matrix bar of the own profile, the login of anyone else. */
    @Override
    protected String matrixBarTitle() {
        return isMe() ? getString(R.string.my_profile) : null;
    }

    @Nullable
    @Override
    protected View matrixHeaderBlock() {
        return ProfileHeader.hasRain(this) ? findViewById(R.id.profile_header_info) : null;
    }

    private boolean isMe() {
        User me = AppData.INSTANCE.getLoggedUser();
        return loginId != null && me != null && loginId.equalsIgnoreCase(me.getLogin());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(loginId);
        // the name is a text view in the header block (even gaps to location and date);
        // the header's own title only shows once it is collapsed into the toolbar
        if (toolbarLayout != null) toolbarLayout.setExpandedTitleColor(android.graphics.Color.TRANSPARENT);
        profileName.setText(loginId);
        HeaderBelowToolbar.keep(toolbarLayout, toolbar, findViewById(R.id.profile_header_info));
        setUserAvatar();
        if (user != null) showProfile();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isDestroyed()) return;
            if (user == null) load(true);
            checkFollowing();
        }, LOAD_DELAY_MS);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_follow) {
            follow(!Boolean.TRUE.equals(following));
        } else if (itemId == R.id.action_bookmark) {
            bookmark(!bookmarked);
            invalidateOptionsMenu();
            showSuccessToast(bookmarked ?
                    getString(R.string.bookmark_saved) : getString(R.string.bookmark_removed));
        } else if (itemId == R.id.action_share) {
            AppOpener.shareText(getActivity(), user.getHtmlUrl());
        } else if (itemId == R.id.action_open_in_browser) {
            AppOpener.openInCustomTabsOrBrowser(getActivity(), user.getHtmlUrl());
        } else if (itemId == R.id.action_copy_url) {
            AppUtils.copyToClipboard(getActivity(), user.getHtmlUrl());
        }
        return super.onOptionsItemSelected(item);
    }

    // ---- GitHub

    private void load(boolean keptFirst) {
        if (loading != null) loading.dispose();
        loader.setVisibility(View.VISIBLE);
        loading = Loads.of(force -> GitHubApi.service(UserService.class).getUser(force, loginId), keptFirst)
                .subscribe(answer -> {
                    loader.setVisibility(View.GONE);
                    user = answer.body();
                    showProfile();
                    saveTrace();
                }, error -> {
                    loader.setVisibility(View.GONE);
                    String reason = ErrorTexts.of(error);
                    if (user != null) {
                        showErrorToast(reason);
                    } else {
                        LoadFailed.show(this, reason, () -> {
                            load(true);
                            checkFollowing();
                        });
                    }
                });
    }

    /** Loads the profile again from GitHub (pull down on the Info tab). */
    public void reloadProfile() {
        load(false);
        checkFollowing();
    }

    /** 204: followed, 404: not. On any other answer the menu keeps silent about it. */
    private void checkFollowing() {
        if (isMe()) return;
        actions.add(inBackground(() -> {
            try {
                GitHubApi.call(GitHubApi.service(UserService.class).checkFollowing(loginId));
                return true;
            } catch (GitHubApi.ApiException e) {
                if (e.code == 404) return false;
                throw e;
            }
        }).subscribe(answer -> {
            following = answer;
            invalidateOptionsMenu();
        }, error -> { }));
    }

    private void follow(boolean follow) {
        // no second tap while GitHub has not answered; the menu comes back with the answer
        following = null;
        invalidateOptionsMenu();
        loader.setVisibility(View.VISIBLE);
        actions.add(inBackground(() -> {
            UserService service = GitHubApi.service(UserService.class);
            GitHubApi.call(follow ? service.followUser(loginId) : service.unfollowUser(loginId));
            return true;
        }).subscribe(done -> {
            loader.setVisibility(View.GONE);
            following = follow;
            invalidateOptionsMenu();
            showSuccessToast(getString(follow ? R.string.followed : R.string.unfollowed));
        }, error -> {
            loader.setVisibility(View.GONE);
            showErrorToast(ErrorTexts.of(error));
            // it may have reached GitHub although no answer came: only GitHub knows
            following = !follow;
            invalidateOptionsMenu();
            checkFollowing();
        }));
    }

    @NonNull
    private static <T> Single<T> inBackground(@NonNull Callable<T> work) {
        return Single.fromCallable(work).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread());
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.dispose();
        actions.clear();
        super.onDestroy();
    }

    // ---- this phone

    @NonNull
    private AppDatabase database() {
        return AppApplication.get().getDatabase();
    }

    private void bookmark(boolean bookmark) {
        Bookmark kept = database().bookmarkDao().findByUser(user.getLogin());
        if (bookmark && kept == null) {
            kept = new Bookmark(UUID.randomUUID().toString());
            kept.setType("user");
            kept.setUserId(user.getLogin());
            kept.setMarkTime(new Date());
            database().bookmarkDao().insert(kept);
        } else if (!bookmark && kept != null) {
            database().bookmarkDao().delete(kept);
        }
        bookmarked = bookmark;
        LocalChanges.markBookmarks();
    }

    /** One visit in the history, and the newest name and picture for the lists of this phone. */
    private void saveTrace() {
        AppDatabase db = database();
        db.runInTransaction(() -> {
            if (!isTraceSaved) {
                Date now = new Date();
                Trace trace = db.traceDao().findByUser(user.getLogin());
                if (trace == null) {
                    trace = new Trace(UUID.randomUUID().toString());
                    trace.setType("user");
                    trace.setUserId(user.getLogin());
                    trace.setStartTime(now);
                    trace.setLatestTime(now);
                    trace.setTraceNum(1);
                    db.traceDao().insert(trace);
                } else {
                    trace.setTraceNum((trace.getTraceNum() == null ? 0 : trace.getTraceNum()) + 1);
                    trace.setLatestTime(now);
                    db.traceDao().update(trace);
                }
            }
            db.localUserDao().save(user.toLocalUser());
        });
        isTraceSaved = true;
        LocalChanges.markHistory();
    }

    // ---- header and pages

    private void showProfile() {
        bookmarked = database().bookmarkDao().findByUser(user.getLogin()) != null;
        invalidateOptionsMenu();
        setUserAvatar();
        joinedTime.setText(getString(R.string.joined_at).concat(" ")
                .concat(StringUtils.getDateStr(user.getCreatedAt())));
        location.setText(user.getLocation());
        location.setVisibility(StringUtils.isBlank(user.getLocation()) ? View.GONE : View.VISIBLE);

        if (pagerAdapter.getCount() == 0) {
            pagerAdapter.setPagerList(FragmentPagerModel.createProfilePagerList(getActivity(), user, getFragments()));
            tabLayout.setVisibility(View.VISIBLE);
            setupPager();
            showFirstPager();
        } else {
            notifyUserInfoUpdated(user);
        }
    }

    private void notifyUserInfoUpdated(User user){
        for(Fragment fragment : getFragments()){
            if(fragment != null && fragment instanceof ProfileInfoFragment){
                ((ProfileInfoFragment)fragment).updateProfileInfo(user);
            }
        }
    }

    /** The picture of the profile, or the one the list before this screen had. */
    @Nullable
    private String avatarUrl() {
        return user != null ? user.getAvatarUrl() : userAvatar;
    }

    private void setUserAvatar() {
        if (isAvatarSetted || StringUtils.isBlank(avatarUrl())) return;
        isAvatarSetted = true;
        GlideApp.with(getActivity())
                .load(avatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(userImageViewBg);
        GlideApp.with(getActivity())
                .load(avatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(userImageView);
    }

    @Override
    public int getPagerSize() {
        return 3;
    }

    @Override
    protected int getFragmentPosition(Fragment fragment) {
        if (fragment instanceof ProfileInfoFragment) {
            return 0;
        } else if (fragment instanceof ActivityFragment) {
            return 1;
        } else if (fragment instanceof RepositoriesFragment) {
            return 2;
        } else
            return -1;
    }

    public void onUserAvatarClick() {
        if (!StringUtils.isBlank(avatarUrl())) {
            ViewerActivity.showImage(getActivity(), loginId,
                    avatarUrl());
        }
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        userImageViewBg = root.findViewById(R.id.user_avatar_bg);
        userImageView = root.findViewById(R.id.user_avatar);
        loader = root.findViewById(R.id.loader);
        joinedTime = root.findViewById(R.id.joined_time);
        location = root.findViewById(R.id.location);
        profileName = root.findViewById(R.id.profile_name);
        ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserAvatarClick());
    }
}
