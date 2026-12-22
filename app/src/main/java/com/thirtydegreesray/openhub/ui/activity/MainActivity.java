

package com.thirtydegreesray.openhub.ui.activity;

import android.content.Intent;
import android.content.res.TypedArray;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;

import com.google.android.material.tabs.TabLayout;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.mvp.model.filter.RepositoriesFilter;
import com.thirtydegreesray.openhub.ui.activity.base.BaseDrawerActivity;
import com.thirtydegreesray.openhub.ui.fragment.ActivityFragment;
import com.thirtydegreesray.openhub.ui.fragment.BookmarksFragment;
import com.thirtydegreesray.openhub.ui.fragment.CollectionsFragment;
import com.thirtydegreesray.openhub.ui.fragment.RepositoriesFragment;
import com.thirtydegreesray.openhub.ui.fragment.TopicsFragment;
import com.thirtydegreesray.openhub.ui.fragment.TraceFragment;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.ui.widget.MainMenuDrawer;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppUpdater;
import com.thirtydegreesray.openhub.util.HelpPage;
import com.thirtydegreesray.openhub.util.InboxSurfaces;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.SignOut;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public class MainActivity extends BaseDrawerActivity<IBaseContract.Presenter> {

    Toolbar toolbar;
    TabLayout tabLayout;
    FrameLayout frameLayoutContent;

    private AppCompatImageView toggleAccountBn;

    private final Map<Integer, String> TAG_MAP = new HashMap<>();

    private final int SETTINGS_REQUEST_CODE = 100;

    @AutoAccess int selectedPage ;
    private int homePage;
    private boolean isAccountsAdded = false;

    private final List<Integer> FRAGMENT_NAV_ID_LIST = Arrays.asList(
            R.id.nav_news, R.id.nav_owned, R.id.nav_starred, R.id.nav_bookmarks,
            R.id.nav_trace, R.id.nav_public_news, R.id.nav_collections, R.id.nav_topics
    );

    private final List<String> FRAGMENT_TAG_LIST = Arrays.asList(
            ActivityFragment.ActivityType.News.name(),
            RepositoriesFragment.RepositoriesType.OWNED.name(),
            RepositoriesFragment.RepositoriesType.STARRED.name(),
            BookmarksFragment.class.getSimpleName(),
            TraceFragment.class.getSimpleName(),
            ActivityFragment.ActivityType.PublicNews.name(),
            CollectionsFragment.class.getSimpleName(),
            TopicsFragment.class.getSimpleName()
    );

    private final List<Integer> FRAGMENT_TITLE_LIST = Arrays.asList(
            R.string.news, R.string.my_repos, R.string.starred_repos, R.string.bookmarks,
            R.string.trace, R.string.public_news, R.string.repo_collections, R.string.topics
    );

    {
        for(int i = 0; i < FRAGMENT_NAV_ID_LIST.size(); i++){
            TAG_MAP.put(FRAGMENT_NAV_ID_LIST.get(i), FRAGMENT_TAG_LIST.get(i));
        }
    }


    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected void initActivity() {
        super.initActivity();
        if (AppData.INSTANCE.getLoggedUser() != null) setStartDrawerEnable(true);
        setEndDrawerEnable(true);
    }

    /**
     * 获取ContentView id
     *
     * @return
     */
    @Override
    protected int getContentView() {
        return R.layout.activity_main;
    }

    /**
     * 初始化view
     *
     * @param savedInstanceState
     */
    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);

        setToolbarScrollAble(true);
        if (savedInstanceState == null) AppUpdater.checkOnStart(this);
        updateStartDrawerContent(R.menu.activity_main_drawer);
        removeEndDrawer();
        if (startsWithoutNews()) {
            selectedPage = R.id.nav_public_news;
            homePage = selectedPage;
            updateFragmentByNavId(selectedPage);
        } else if(selectedPage != 0){
            homePage = getHomePageNavId();
            updateFragmentByNavId(selectedPage);
        } else {
            int startPageNavId = getStartPageNavId();
            homePage = getHomePageNavId();
            if(FRAGMENT_NAV_ID_LIST.contains(startPageNavId)){
                selectedPage = startPageNavId;
                updateFragmentByNavId(selectedPage);
            } else {
                selectedPage = R.id.nav_news;
                updateFragmentByNavId(selectedPage);
                updateFragmentByNavId(startPageNavId);
            }
        }
        navViewStart.setCheckedItem(selectedPage);
        com.thirtydegreesray.openhub.util.DrawerIcons.apply(navViewStart);
        com.thirtydegreesray.openhub.util.DrawerHeader.apply(navViewStart);

        ImageView avatar = navViewStart.getHeaderView(0).findViewById(R.id.avatar);
        TextView name = navViewStart.getHeaderView(0).findViewById(R.id.name);
        TextView mail = navViewStart.getHeaderView(0).findViewById(R.id.mail);

        toggleAccountBn = navViewStart.getHeaderView(0).findViewById(R.id.toggle_account_bn);
        com.thirtydegreesray.openhub.util.AccountToggle.style(toggleAccountBn, name);
        if (drawerLayout != null) {
            // styled again on every opening (the header style may have changed), then a few pulses
            drawerLayout.addDrawerListener(new androidx.drawerlayout.widget.DrawerLayout.SimpleDrawerListener() {
                @Override
                public void onDrawerOpened(@NonNull View drawerView) {
                    if (drawerView != navViewStart) return;
                    com.thirtydegreesray.openhub.util.AccountToggle.style(toggleAccountBn, name);
                    com.thirtydegreesray.openhub.util.AccountToggle.pulse(toggleAccountBn);
                }

                @Override
                public void onDrawerClosed(@NonNull View drawerView) {
                    com.thirtydegreesray.openhub.util.AccountToggle.stop(toggleAccountBn);
                }
            });
        }
        toggleAccountBn.setOnClickListener(v -> {
            com.thirtydegreesray.openhub.util.AccountToggle.stop(toggleAccountBn);
            toggleAccountLay();
        });

        User loginUser = AppData.INSTANCE.getLoggedUser();
        GlideApp.with(getActivity())
                .load(loginUser.getAvatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(avatar);
        name.setText(StringUtils.isBlank(loginUser.getName()) ? loginUser.getLogin() : loginUser.getName());
        String joinTime = getString(R.string.joined_at).concat(" ")
                .concat(StringUtils.getDateStr(loginUser.getCreatedAt()));
        mail.setText(StringUtils.isBlank(loginUser.getBio()) ? joinTime : loginUser.getBio());

        tabLayout.setVisibility(View.GONE);
        if (savedInstanceState == null) openFromMainMenu(getIntent());
    }

    /**
     * Nav id of the start page chosen in Settings (can be a page that opens its own
     * activity, e.g. Trending).
     */
    private int getStartPageNavId() {
        String startPageId = PrefUtils.getStartPage();
        int startPageIndex = Arrays.asList(getResources().getStringArray(R.array.start_pages_id))
                .indexOf(startPageId);
        if (startPageIndex < 0) return R.id.nav_news;
        TypedArray typedArray = getResources().obtainTypedArray(R.array.start_pages_nav_id);
        int startPageNavId = typedArray.getResourceId(startPageIndex, 0);
        typedArray.recycle();
        return startPageNavId;
    }

    /**
     * Page that Back returns to before leaving the app: the start page when it lives in
     * this activity, News otherwise.
     */
    private int getHomePageNavId() {
        int startPageNavId = getStartPageNavId();
        return FRAGMENT_NAV_ID_LIST.contains(startPageNavId) ? startPageNavId : R.id.nav_news;
    }

    private boolean isAwayFromHomePage() {
        return homePage != 0 && selectedPage != homePage
                && FRAGMENT_NAV_ID_LIST.contains(homePage);
    }

    @Override
    protected boolean interceptsBack() {
        return super.interceptsBack() || isAwayFromHomePage();
    }

    @Override
    protected void handleBack() {
        if (super.interceptsBack()) {
            super.handleBack();
        } else {
            updateFragmentByNavId(homePage);
            if (navViewStart != null) navViewStart.setCheckedItem(homePage);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_sort, menu);
        MenuItem menuItem = menu.findItem(R.id.nav_sort);
        menuItem.setVisible(selectedPage == R.id.nav_owned || selectedPage == R.id.nav_starred);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        invalidateMainMenu();
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    protected boolean isEndDrawerMultiSelect() {
        return true;
    }

    @Override
    protected int getEndDrawerToggleMenuItemId() {
        return R.id.nav_sort;
    }

    @Override
    protected boolean showsMainMenu() {
        return false;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromMainMenu(intent);
    }

    /** An item of the main menu of another screen: show that page (or open that screen). */
    private void openFromMainMenu(@Nullable Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra(MainMenuDrawer.EXTRA_ACCOUNTS, false)) {
            // the account arrow in the side menu of another screen: accounts in this menu
            intent.removeExtra(MainMenuDrawer.EXTRA_ACCOUNTS);
            if (!isManageAccount) toggleAccountLay();
            openDrawer(true);
            return;
        }
        int id = intent.getIntExtra(MainMenuDrawer.EXTRA_NAV_ID, 0);
        if (id == 0) return;
        intent.removeExtra(MainMenuDrawer.EXTRA_NAV_ID);
        if (isDrawerOpen()) closeDrawer();
        if (FRAGMENT_NAV_ID_LIST.contains(id) && navViewStart != null) navViewStart.setCheckedItem(id);
        updateFragmentByNavId(id);
        invalidateOptionsMenu();
        invalidateBack();
    }

    protected void onNavItemSelected(@NonNull MenuItem item, boolean isStartDrawer) {
        super.onNavItemSelected(item, isStartDrawer);
        if (!isStartDrawer) {
            handlerEndDrawerClick(item);
            return;
        }
        int id = item.getItemId();
        updateFragmentByNavId(id);
    }

    private void updateFragmentByNavId(int id){
        if(FRAGMENT_NAV_ID_LIST.contains(id)){
            updateTitle(id);
            loadFragment(id);
            updateFilter(id);
            return;
        }
        if (id == R.id.nav_profile) {
            ProfileActivity.show(getActivity(), AppData.INSTANCE.getLoggedUser().getLogin(),
                    AppData.INSTANCE.getLoggedUser().getAvatarUrl());
        } else if (id == R.id.nav_new_repo) {
            CreateRepositoryActivity.show(getActivity());
        } else if (id == R.id.nav_releases) {
            ReleaseFeedActivity.show(getActivity());
        } else if (id == R.id.nav_issues) {
            IssuesActivity.showForUser(getActivity());
        } else if (id == R.id.nav_gists) {
            GistsActivity.show(getActivity(), AppData.INSTANCE.getLoggedUser().getLogin());
        } else if (id == R.id.nav_notifications) {
            NotificationsActivity.show(getActivity());
        } else if (id == R.id.nav_trending) {
            TrendingActivity.show(getActivity());
        } else if (id == R.id.nav_search) {
            SearchActivity.show(getActivity());
        } else if (id == R.id.nav_settings) {
            SettingsActivity.show(getActivity(), SETTINGS_REQUEST_CODE);
        } else if (id == R.id.nav_help) {
            HelpPage.show(getActivity());
        } else if (id == R.id.nav_about) {
            AboutActivity.show(getActivity());
        } else if (id == R.id.nav_logout) {
            logout();
        } else if (id == R.id.nav_add_account) {
            startActivity(new Intent(getActivity(), LoginActivity.class));
        }
    }

    private void updateFilter(int itemId) {
        if (itemId == R.id.nav_owned) {
            updateEndDrawerContent(R.menu.menu_repositories_filter);
            RepositoriesFilter.initDrawer(navViewEnd, RepositoriesFragment.RepositoriesType.OWNED);
        } else if (itemId == R.id.nav_starred) {
            updateEndDrawerContent(R.menu.menu_repositories_filter);
            RepositoriesFilter.initDrawer(navViewEnd, RepositoriesFragment.RepositoriesType.STARRED);
        } else {
            removeEndDrawer();
        }
        invalidateOptionsMenu();
    }

    private void updateTitle(int itemId) {
        int titleId = FRAGMENT_TITLE_LIST.get(FRAGMENT_NAV_ID_LIST.indexOf(itemId));
        setToolbarTitle(getString(titleId));
    }

    private void loadFragment(int itemId) {
        selectedPage = itemId;
        invalidateBack();
        String fragmentTag = TAG_MAP.get(itemId);
        androidx.fragment.app.FragmentManager manager = getSupportFragmentManager();
        // earlier page changes may still be queued (start page + an item of the side menu
        // of another screen): run them first, so the page shown before is really hidden
        manager.executePendingTransactions();
        Fragment showFragment = manager.findFragmentByTag(fragmentTag);
        boolean isExist = showFragment != null;
        if (showFragment == null) {
            showFragment = getFragment(itemId);
        }
        androidx.fragment.app.FragmentTransaction transaction = manager.beginTransaction();
        if (isExist) {
            transaction.show(showFragment);
        } else {
            transaction.add(R.id.frame_layout_content, showFragment, fragmentTag);
        }
        // only one page at a time: every other page of the start screen is hidden
        for (Fragment fragment : manager.getFragments()) {
            if (fragment != null && fragment != showFragment
                    && fragment.getId() == R.id.frame_layout_content && !fragment.isHidden()) {
                transaction.hide(fragment);
            }
        }
        transaction.commit();
    }

    @NonNull
    private Fragment getFragment(int itemId) {
        if (itemId == R.id.nav_news) {
            return ActivityFragment.create(ActivityFragment.ActivityType.News,
                    AppData.INSTANCE.getLoggedUser().getLogin());
        } else if (itemId == R.id.nav_public_news) {
            return ActivityFragment.create(ActivityFragment.ActivityType.PublicNews,
                    AppData.INSTANCE.getLoggedUser().getLogin());
        } else if (itemId == R.id.nav_owned) {
            return RepositoriesFragment.create(RepositoriesFragment.RepositoriesType.OWNED,
                    AppData.INSTANCE.getLoggedUser().getLogin());
        } else if (itemId == R.id.nav_starred) {
            return RepositoriesFragment.create(RepositoriesFragment.RepositoriesType.STARRED,
                    AppData.INSTANCE.getLoggedUser().getLogin());
        } else if (itemId == R.id.nav_bookmarks) {
            return BookmarksFragment.create();
        } else if (itemId == R.id.nav_trace) {
            return TraceFragment.create();
        } else if (itemId == R.id.nav_collections) {
            return CollectionsFragment.create();
        } else if (itemId == R.id.nav_topics) {
            return TopicsFragment.create();
        }
        return null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SETTINGS_REQUEST_CODE && resultCode == RESULT_OK) {
            recreate();
        }
    }

    @Override
    protected void onToolbarDoubleClick() {
        super.onToolbarDoubleClick();
        Fragment fragment = getVisibleFragment();
        if (fragment != null && fragment instanceof BaseFragment) {
            ((BaseFragment) fragment).scrollToTop();
        }
    }

    private void handlerEndDrawerClick(MenuItem item) {
        Fragment fragment = getVisibleFragment();
        if (fragment != null && fragment instanceof RepositoriesFragment
                && (selectedPage == R.id.nav_owned || selectedPage == R.id.nav_starred)) {
            ((RepositoriesFragment) fragment).onDrawerSelected(navViewEnd, item);
        }
    }

    private boolean isManageAccount = false;
    private void toggleAccountLay(){
        isManageAccount = !isManageAccount;
        toggleAccountBn.setImageResource(isManageAccount ? R.drawable.ic_arrow_drop_up : R.drawable.ic_arrow_drop_down);
        invalidateMainMenu();
    }

    private void invalidateMainMenu(){
        if(navViewStart == null){
            return ;
        }
        Menu menu = navViewStart.getMenu();

        if(!isAccountsAdded){
            isAccountsAdded = true;
            List<AuthUser> users = otherAccounts();
            for(AuthUser user : users){
                menu.add(R.id.manage_accounts, Menu.NONE, 1, user.getLoginId())
                        .setIcon(R.drawable.ic_menu_person)
                        .setOnMenuItemClickListener(item -> {
                            switchAccount(item.getTitle().toString());
                            return true;
                        });
            }
        }

        menu.setGroupVisible(R.id.my_account, isManageAccount);
        menu.setGroupVisible(R.id.manage_accounts, isManageAccount);

        menu.setGroupVisible(R.id.my, !isManageAccount);
        menu.setGroupVisible(R.id.repositories, !isManageAccount);
        menu.setGroupVisible(R.id.search, !isManageAccount);
        menu.setGroupVisible(R.id.setting, !isManageAccount);

    }

    /** The first start of someone who follows nobody and has nothing: News would be empty. */
    private boolean startsWithoutNews() {
        User user = AppData.INSTANCE.getLoggedUser();
        if (user.getFollowing() != 0 || user.getPublicRepos() != 0 || user.getPublicGists() != 0
                || !PrefUtils.isFirstUse()) {
            return false;
        }
        PrefUtils.set(PrefUtils.FIRST_USE, false);
        return true;
    }

    /** The accounts on the phone without the one in use. */
    @NonNull
    private List<AuthUser> otherAccounts() {
        List<AuthUser> others = new ArrayList<>();
        String me = AppData.INSTANCE.getLoggedUser().getLogin();
        for (AuthUser account : getAppComponent().getDatabase().authUserDao().loadAll()) {
            if (!me.equalsIgnoreCase(account.getLoginId())) others.add(account);
        }
        return others;
    }

    private void switchAccount(@NonNull String login) {
        getAppComponent().getDatabase().authUserDao().select(login);
        AppRetrofit.INSTANCE.clearClients();
        InboxSurfaces.accountChanged();
        AppData.INSTANCE.setAuthUser(null);
        AppData.INSTANCE.setLoggedUser(null);
        restartApp();
    }

    private void restartApp() {
        getActivity().finishAffinity();
        Intent intent = new Intent(getActivity(), SplashActivity.class);
        startActivity(intent);
    }

    private void logout() {
        new ScreenDialog.Builder(getActivity())
                .setCancelable(true)
                .setTitle(R.string.warning_dialog_tile)
                .setMessage(R.string.logout_warning)
                .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                .setPositiveButton(R.string.logout, (dialog, which) -> {
                    SignOut.signOut(getAppComponent().getDatabase());
                    restartApp();
                })
                .show();
    }


    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        toolbar = root.findViewById(R.id.toolbar);
        tabLayout = root.findViewById(R.id.tab_layout);
        frameLayoutContent = root.findViewById(R.id.frame_layout_content);
    }
}
