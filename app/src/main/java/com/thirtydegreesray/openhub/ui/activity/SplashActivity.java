

package com.thirtydegreesray.openhub.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewTreeObserver;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.util.AppIcons;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.inject.component.DaggerActivityComponent;
import com.thirtydegreesray.openhub.inject.module.ActivityModule;
import com.thirtydegreesray.openhub.mvp.contract.ISplashContract;
import com.thirtydegreesray.openhub.mvp.presenter.SplashPresenter;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.SignInPrompt;

/**
 * Created on 2017/7/12.
 *
 * @author ThirtyDegreesRay
 */
public class SplashActivity extends BaseActivity<SplashPresenter> implements ISplashContract.View {

    /** Kept shorter than the 3 s after which InterceptionNotice may show its dialog here. */
    private static final long SYSTEM_SPLASH_MAX_MS = 2500;

    /** False when this screen has something to show itself (a dialog). */
    private boolean keepSystemSplash = true;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            keepSystemSplash();
            AppIcons.showOnStartScreen(this);
        }
    }

    /**
     * Android 12 and newer show their own start screen until this one draws. It draws only when
     * it is needed: normally the next screen opens first and Android's start screen gives way
     * to that. Without an answer for a while the picture of this screen takes over.
     */
    private void keepSystemSplash() {
        View decor = getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (keepSystemSplash) return false;
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                return true;
            }
        });
        decor.postDelayed(this::releaseSystemSplash, SYSTEM_SPLASH_MAX_MS);
    }

    private void releaseSystemSplash() {
        keepSystemSplash = false;
        getWindow().getDecorView().invalidate();
    }

    @Override
    public void showMainPage() {
        delayFinish();
        Uri dataUri = getIntent().getData();
        if (dataUri == null) {
            startActivity(new Intent(getActivity(), MainActivity.class));
        } else {
            BrowserFilterActivity.handleBrowserUri(getActivity(), dataUri);
        }
    }

    @Override
    public void showRetry(String message) {
        releaseSystemSplash();
        new ScreenDialog.Builder(this)
                .setTitle(R.string.splash_offline_title)
                .setMessage(getString(R.string.splash_offline_message, message))
                .setCancelable(false)
                .setPositiveButton(R.string.splash_try_again, (d, w) -> mPresenter.getUser())
                .setNegativeButton(R.string.close, (d, w) -> finish())
                .show();
    }

    @Override
    public void showSignInAgain(@Nullable String login, boolean unreadable) {
        releaseSystemSplash();
        // both buttons leave the start screen; after Close the account stays and is asked
        // about again at the next start
        SignInPrompt.show(this, login, unreadable, this::finish);
    }

    @Override
    public void showLoginPage() {
        delayFinish();
        startActivity(new Intent(getActivity(), LoginActivity.class));
    }

    /**
     * 依赖注入的入口
     *
     * @param appComponent appComponent
     */
    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
        DaggerActivityComponent.builder()
                .appComponent(appComponent)
                .activityModule(new ActivityModule(getActivity()))
                .build()
                .inject(this);
    }

    /**
     * 获取ContentView id
     *
     * @return
     */
    @Override
    protected int getContentView() {
        return 0;
    }

    /**
     * 初始化activity
     */
    @Override
    protected void initActivity() {
        super.initActivity();
        mPresenter.getUser();
    }

    /**
     * 初始化view
     *
     * @param savedInstanceState
     */
    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
    }
}
