

package com.thirtydegreesray.openhub.ui.fragment.base;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;

import com.bumptech.glide.Glide;
import com.google.android.material.snackbar.Snackbar;
import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.LoginActivity;
import com.thirtydegreesray.openhub.ui.widget.LoadingDialog;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.Toasts;
import com.thirtydegreesray.openhub.util.state.DataAutoAccess;

/**
 * Created on 2017/7/18.
 *
 * @author ThirtyDegreesRay
 */

public abstract class BaseFragment extends Fragment {

    private final String TAG = BaseFragment.class.getSimpleName();

    private LoadingDialog mProgressDialog;

    /**
     * fragment for viewpager
     */
    private boolean isPagerFragment = false;
    private boolean isFragmentShowed = false;

    public BaseFragment() {

    }

    @LayoutRes
    protected abstract int getLayoutId();

    /**
     * Looks up the views this fragment uses. Subclasses override it and call super first.
     * Runs right after the layout is inflated, before initFragment().
     */
    protected void bindViews(@NonNull View root) {
    }

    protected abstract void initFragment(Bundle savedInstanceState);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        //some page contain WebView will make default language changed
        AppUtils.updateAppLanguage(getActivity());
        View fragmentView = inflater.inflate(getLayoutId(), container, false);
        bindViews(fragmentView);
        pullRefresh = createPullRefresh(fragmentView);
        initFragment(savedInstanceState);
        return pullRefresh != null ? pullRefresh.layout() : fragmentView;
    }

    /** Set when {@link #createPullRefresh} wrapped the page for pull to reload. */
    @Nullable protected PullRefresh pullRefresh;

    /**
     * Pages that can be pulled down to reload wrap their root here
     * ({@code PullRefresh.wrap(root, this::reload)}) and return it. Default: no pull.
     */
    @Nullable
    protected PullRefresh createPullRefresh(@NonNull View root) {
        return null;
    }

    /** Stops the pull circle, if a pull is going. */
    protected void pullDone() {
        if (pullRefresh != null) pullRefresh.done();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DataAutoAccess.getData(this, savedInstanceState);
        DataAutoAccess.getData(this, getArguments());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        MenuProvider menu = menuProvider();
        hasPageMenu = menu != null;
        if (menu != null) {
            // only while this page is in front: a pager keeps the other pages STARTED,
            // the start screen keeps its other pages hidden (still RESUMED)
            requireActivity().addMenuProvider(new ShownPageMenu(menu), getViewLifecycleOwner(),
                    Lifecycle.State.RESUMED);
        }
    }

    private boolean hasPageMenu;
    /** Fragment.isMenuVisible is library-internal: the value set through setMenuVisibility. */
    private boolean pageMenuVisible = true;

    /** Like the old fragment menus: nothing while the page is hidden or its menu is off. */
    private final class ShownPageMenu implements MenuProvider {
        private final MenuProvider page;

        ShownPageMenu(@NonNull MenuProvider page) {
            this.page = page;
        }

        private boolean shown() {
            return !isHidden() && pageMenuVisible;
        }

        @Override
        public void onCreateMenu(@NonNull android.view.Menu menu, @NonNull android.view.MenuInflater inflater) {
            if (shown()) page.onCreateMenu(menu, inflater);
        }

        @Override
        public void onPrepareMenu(@NonNull android.view.Menu menu) {
            if (shown()) page.onPrepareMenu(menu);
        }

        @Override
        public boolean onMenuItemSelected(@NonNull android.view.MenuItem item) {
            return shown() && page.onMenuItemSelected(item);
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hasPageMenu && getActivity() != null) getActivity().invalidateMenu();
    }

    @Override
    public void setMenuVisibility(boolean menuVisible) {
        super.setMenuVisibility(menuVisible);
        pageMenuVisible = menuVisible;
        if (hasPageMenu && getActivity() != null) getActivity().invalidateMenu();
    }

    /** Toolbar menu items of this page, or null for none. */
    @Nullable
    protected MenuProvider menuProvider() {
        return null;
    }

    @Override
    public void onViewStateRestored(@Nullable Bundle savedInstanceState) {
        super.onViewStateRestored(savedInstanceState);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        DataAutoAccess.saveData(this, outState);
    }

    @Override
    public void onResume() {
        super.onResume();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
    }

    @Override
    public void onStart() {
        super.onStart();
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void onStop() {
        super.onStop();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }

    @Override
    public void onDetach() {
        super.onDetach();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        Glide.with(this).onLowMemory();
    }

    public void onFragmentShowed() {
        isFragmentShowed = true;
    }

    public void onFragmentHided() {
        isFragmentShowed = false;
    }

    protected AppApplication getAppApplication() {
        return AppApplication.get();
    }

    public void showLoading() {

    }

    public void hideLoading() {

    }

    public void showProgressDialog(String content) {
        getProgressDialog(content);
        mProgressDialog.show();
    }

    public void dismissProgressDialog() {
        if (mProgressDialog != null) {
            mProgressDialog.dismiss();
        } else {
            throw new NullPointerException("dismissProgressDialog: can't dismiss a null dialog, must showForRepo dialog first!");
        }
    }

    public LoadingDialog getProgressDialog(String content) {
        if (mProgressDialog == null) {
            mProgressDialog = new LoadingDialog(getActivity());
            mProgressDialog.setCancelable(false);
        }
        mProgressDialog.setMessage(content);
        return mProgressDialog;
    }

    public void showToast(String message) {
        Toasts.normal(getActivity(), message).show();
    }

    public void showInfoToast(String message) {
        Toasts.info(getActivity(), message).show();
    }

    public void showSuccessToast(String message) {
        Toasts.success(getActivity(), message).show();
    }

    public void showErrorToast(String message) {
        pullDone();
        Toasts.error(getActivity(), message).show();
    }

    public void showWarningToast(String message) {
        Toasts.warning(getActivity(), message).show();
    }

    public boolean isPagerFragment() {
        return isPagerFragment;
    }

    public BaseFragment setPagerFragment(boolean flag) {
        isPagerFragment = flag;
        return this;
    }

    public boolean isFragmentShowed() {
        return isFragmentShowed;
    }

    public void showLoginPage() {
        getActivity().finishAffinity();
        Intent intent = new Intent(getActivity(), LoginActivity.class);
        startActivity(intent);
    }

    public void scrollToTop() {

    }

    protected final void showOperationTip(@StringRes int msgResId) {
        if (getView() != null) {
            Snackbar snackbar = Snackbar.make(getView(), msgResId, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.ok, v -> {

                    });
            snackbar.show();
        }
    }

}
