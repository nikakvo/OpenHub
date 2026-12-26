

package com.thirtydegreesray.openhub.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.http.error.UnauthorizedError;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.SignInPrompt;
import com.thirtydegreesray.openhub.util.AccountRestore;
import com.thirtydegreesray.openhub.util.AppIcons;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.KeptProfile;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.TokenCrypto;
import com.thirtydegreesray.openhub.util.TokenRefresher;

import io.reactivex.rxjava3.disposables.Disposable;

/**
 * Created on 2017/7/12.
 *
 * @author ThirtyDegreesRay
 */
public class SplashActivity extends BaseActivity {

    /** Kept shorter than the 3 s after which InterceptionNotice may show its dialog here. */
    private static final long SYSTEM_SPLASH_MAX_MS = 2500;

    /** False when this screen has something to show itself (a dialog). */
    private boolean keepSystemSplash = true;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // seen before Android 12, and behind a dialog of this screen
        getWindow().setBackgroundDrawableResource(AppIcons.startPicture(this));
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

    /** The account of the last time, or the sign-in screen when there is none. */
    private void start() {
        AppDatabase database = AppApplication.get().getDatabase();
        // accounts saved by older versions: encrypt their tokens now (once)
        TokenCrypto.migrate(database);
        AuthUser account = database.authUserDao().loadSelectedOrFirst();
        if (account == null) {
            showLoginPage();
        } else if (StringUtils.isBlank(account.getAccessToken())) {
            // the token cannot be decrypted any more (Keystore keys gone): sign in again.
            // The account stays; the new sign-in of this login replaces it.
            showSignInAgain(account.getLoginId(), true);
        } else if (TokenRefresher.isRefused(account.getLoginId())) {
            // GitHub already refused this sign-in (kept on the phone): ask at once, also
            // without a connection. The account stays.
            showSignInAgain(account.getLoginId(), false);
        } else {
            // Saved sign-ins do not expire on the phone: only GitHub decides whether a token
            // is still good.
            AppData.INSTANCE.setAuthUser(account);
            loadProfile(account);
        }
    }

    /** The main screen is open; what GitHub says later only brings the profile up to date. */
    private boolean opened;

    /**
     * The profile kept on the phone opens the app at once, whatever the network does; GitHub's
     * answer comes behind it. That may be after this screen is gone, so the request is not
     * stopped with it.
     */
    private void loadProfile(@NonNull AuthUser account) {
        String token = account.getAccessToken();
        String login = account.getLoginId();
        User kept = KeptProfile.load(this, login);
        if (kept != null) {
            AppData.INSTANCE.setLoggedUser(kept);
            opened = true;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (!isFinishing() && !isDestroyed()) showMainPage();
            });
        }
        Disposable ignored = Loads.of(force -> GitHubApi.service(UserService.class).getPersonInfo(force), kept == null)
                .subscribe(answer -> {
                    if (!isInUse(login) || answer.body() == null) return;
                    AppData.INSTANCE.setLoggedUser(answer.body());
                    KeptProfile.save(AppApplication.get(), login, answer.body());
                    if (opened || isFinishing() || isDestroyed()) return;
                    opened = true;
                    showMainPage();
                }, error -> {
                    // The check behind an opened app must not touch the account: a 401 is shown
                    // by SignInWatch on the screen in front, anything else is a failed refresh.
                    if (opened || !isInUse(login)) return;
                    AppData.INSTANCE.setAuthUser(null);
                    if (isFinishing() || isDestroyed()) return;
                    if (error instanceof UnauthorizedError && TokenRefresher.needsSignIn(token)) {
                        // GitHub rejected the token and it cannot be refreshed. The account is
                        // kept; it is never removed without the user.
                        showSignInAgain(account.getLoginId(), false);
                    } else {
                        showRetry(ErrorTexts.of(error)); // no network, GitHub down
                    }
                });
    }

    /**
     * Another account may be in use when an answer comes. Compared by login: a refresh of the
     * token puts a new object with the same login there, and that is still the same account.
     */
    private static boolean isInUse(@Nullable String login) {
        AuthUser now = AppData.INSTANCE.getAuthUser();
        return now != null && AccountRestore.sameLogin(now.getLoginId(), login);
    }

    private void showMainPage() {
        delayFinish();
        Uri dataUri = getIntent().getData();
        if (dataUri == null) {
            startActivity(new Intent(getActivity(), MainActivity.class));
        } else {
            BrowserFilterActivity.handleBrowserUri(getActivity(), dataUri);
        }
    }

    private void showRetry(@NonNull String message) {
        releaseSystemSplash();
        new ScreenDialog.Builder(this)
                .setTitle(R.string.splash_offline_title)
                .setMessage(getString(R.string.splash_offline_message, message))
                .setCancelable(false)
                .setPositiveButton(R.string.splash_try_again, (d, w) -> start())
                .setNegativeButton(R.string.close, (d, w) -> finish())
                .show();
    }

    private void showSignInAgain(@Nullable String login, boolean unreadable) {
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

    @Override
    protected int getContentView() {
        return 0;
    }

    @Override
    protected void initActivity() {
        super.initActivity();
        start();
    }
}
