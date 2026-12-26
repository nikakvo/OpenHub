package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatButton;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.LoginService;
import com.thirtydegreesray.openhub.http.UserService;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;
import com.thirtydegreesray.openhub.mvp.model.BasicToken;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.KeptProfile;
import com.thirtydegreesray.openhub.util.OAuthSession;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.Toasts;
import com.thirtydegreesray.openhub.util.TokenLifetime;
import com.thirtydegreesray.openhub.util.TokenRefresher;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Created on 2017/7/12.
 *
 * @author ThirtyDegreesRay
 */

public class LoginActivity extends BaseActivity {

    AppCompatButton loginBn;
    AppCompatButton tokenLoginBn;

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleOauth(intent);
        setIntent(null);
    }

    private void signInFailed(@NonNull String errorMsg) {
        loginBn.setEnabled(true);
        if (tokenLoginBn != null) tokenLoginBn.setEnabled(true);

        Toasts.error(getApplicationContext(), errorMsg).show();
    }

    private static final String EXTRA_LOGIN_HINT = "loginHint";

    /** The sign-in screen; {@code loginHint} is the account to sign in again, or null. */
    @NonNull
    public static Intent createIntent(@NonNull Context context, @Nullable String loginHint) {
        Intent intent = new Intent(context, LoginActivity.class);
        if (!StringUtils.isBlank(loginHint)) intent.putExtra(EXTRA_LOGIN_HINT, loginHint);
        return intent;
    }

    private void openApp() {
        Intent intent = new Intent(getActivity(), MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_login_new;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        // Builds without an OAuth App (public.properties is empty by default) can only
        // log in with a personal access token.
        if (StringUtils.isBlank(AppConfig.OPENHUB_CLIENT_ID)) {
            loginBn.setVisibility(View.GONE);
        }
        if (getIntent() != null) loginHint = getIntent().getStringExtra(EXTRA_LOGIN_HINT);
        // the browser answered after Android had closed OpenHub: the sign-in it belongs to
        // was saved (OAuthSession), so it can still be finished here
        if (savedInstanceState == null && getIntent() != null && getIntent().getData() != null
                && "openhub".equals(getIntent().getData().getScheme())) {
            handleOauth(getIntent());
        }
    }

    /** The account to suggest on GitHub's sign-in page ("Sign in again"), or null. */
    @Nullable private String loginHint;
    private final CompositeDisposable work = new CompositeDisposable();

    @NonNull
    private String signInUrl() {
        // a new random state and PKCE pair for every sign-in (checked in handleOauth)
        OAuthSession.Start start = OAuthSession.begin(this);
        return AppConfig.OAUTH2_URL
                + "?client_id=" + AppConfig.OPENHUB_CLIENT_ID
                + "&scope=" + Uri.encode(AppConfig.OAUTH2_SCOPE + "," + AppConfig.OAUTH2_EXPIRING_SCOPE)
                + "&state=" + start.state
                + "&code_challenge=" + start.codeChallenge
                + "&code_challenge_method=S256"
                + (StringUtils.isBlank(loginHint) ? "" : "&login=" + Uri.encode(loginHint.trim()));
    }

    /** The browser came back from GitHub. */
    private void handleOauth(@NonNull Intent intent) {
        Uri uri = intent.getData();
        if (uri == null) return;
        String error = uri.getQueryParameter("error");
        if (!StringUtils.isBlank(error)) {
            // e.g. access_denied when "Cancel" was tapped on GitHub
            OAuthSession.finish(this, null);
            String description = uri.getQueryParameter("error_description");
            signInFailed(StringUtils.isBlank(description) ? error : description);
            return;
        }
        String code = uri.getQueryParameter("code");
        // only a sign-in started in OpenHub, with the same state, is accepted
        String verifier = OAuthSession.finish(this, uri.getQueryParameter("state"));
        if (StringUtils.isBlank(code) || verifier == null) {
            signInFailed(getString(R.string.oauth_state_mismatch));
            return;
        }
        exchange(code, verifier);
    }

    /** The code of the browser sign-in for the token it stands for. */
    private void exchange(@NonNull String code, @NonNull String verifier) {
        loginBn.setEnabled(false);
        run(() -> GitHubApi.call(AppRetrofit.INSTANCE.getRetrofit(AppConfig.GITHUB_BASE_URL, null)
                .create(LoginService.class).getAccessToken(AppConfig.OPENHUB_CLIENT_ID,
                        AppConfig.OPENHUB_CLIENT_SECRET, code, verifier)), token -> {
            if (!StringUtils.isBlank(token.getAccessToken())) {
                signIn(BasicToken.generateFromOauthToken(token));
            } else { // e.g. bad_verification_code, answered with HTTP 200
                signInFailed(!StringUtils.isBlank(token.getErrorDescription()) ? token.getErrorDescription()
                        : !StringUtils.isBlank(token.getError()) ? token.getError()
                        : getString(R.string.token_rejected));
            }
        });
    }

    /** Asks GitHub whose token it is; only then the account is saved. */
    private void signIn(@NonNull BasicToken token) {
        run(() -> {
            User user = GitHubApi.call(AppRetrofit.INSTANCE.getRetrofit(AppConfig.GITHUB_API_BASE_URL,
                    token.getToken()).create(UserService.class).getPersonInfo(true));
            save(AppApplication.get().getDatabase(), token, user);
            return user;
        }, user -> openApp());
    }

    private <T> void run(@NonNull Callable<T> request, @NonNull Consumer<T> done) {
        showProgressDialog(getString(R.string.loading).concat("..."));
        work.add(Single.fromCallable(request)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    dismissProgressDialog();
                    done.accept(answer);
                }, error -> {
                    dismissProgressDialog();
                    int code = error instanceof GitHubApi.ApiException ? ((GitHubApi.ApiException) error).code : 0;
                    signInFailed(code == 401 || code == 403 ? getString(R.string.token_rejected)
                            : ErrorTexts.of(error));
                }));
    }

    @Override
    protected void onDestroy() {
        work.clear();
        super.onDestroy();
    }

    /** The new account becomes the selected one; an older row of this login is replaced. */
    private static void save(@NonNull AppDatabase database, @NonNull BasicToken token, @NonNull User user) {
        Date now = new Date();
        AuthUser account = new AuthUser();
        account.setAccessToken(token.getToken());
        String scope = StringUtils.listToString(token.getScopes(), ",");
        account.setScope(scope == null ? "" : scope);
        account.setAuthTime(now);
        // seconds the access token lives; 0 = it does not expire (tokens, older sign-ins)
        Long expiresIn = token.getExpiresIn();
        account.setExpireIn(expiresIn == null || expiresIn < 0 ? 0 : expiresIn);
        if (!StringUtils.isBlank(token.getRefreshToken())) {
            // an expiring browser sign-in: keep the refresh token and when both end
            account.setRefreshToken(token.getRefreshToken());
            account.setAccessExpiresAt(TokenLifetime.endsAt(now.getTime(), expiresIn));
            account.setRefreshExpiresAt(TokenLifetime.endsAt(now.getTime(), token.getRefreshTokenExpiresIn()));
        }
        account.setSelected(true);
        account.setLoginId(user.getLogin());
        account.setName(user.getName());
        account.setAvatar(user.getAvatarUrl());
        database.runInTransaction(() -> {
            database.authUserDao().unselectAll();
            database.authUserDao().deleteByLogin(user.getLogin());
            database.authUserDao().insert(account);
        });
        KeptProfile.save(AppApplication.get(), user.getLogin(), user);
        AppRetrofit.INSTANCE.clearClients();
        TokenRefresher.accountsChanged(account.getLoginId());
        AppData.INSTANCE.setAuthUser(account);
        AppData.INSTANCE.setLoggedUser(user);
    }

    public void onOauthLoginClick(){
        AppOpener.openInCustomTabsOrBrowser(getActivity(), signInUrl());
    }

    public void onTokenLoginClick() {
        final EditText tokenEt = new com.thirtydegreesray.openhub.ui.widget.OhEditText(getActivity());
        tokenEt.setSingleLine(true);
        tokenEt.setHint(R.string.token_hint);
        tokenEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        FrameLayout container = new FrameLayout(getActivity());
        int padding = getResources().getDimensionPixelSize(R.dimen.spacing_large);
        container.setPadding(padding, 0, padding, 0);
        container.addView(tokenEt);

        AlertDialog dialog = new ScreenDialog.Builder(getActivity())
                .setTitle(R.string.token_login_title)
                .setMessage(R.string.token_login_message)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.create_token, null)
                .setPositiveButton(R.string.login, null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    AppOpener.openInCustomTabsOrBrowser(getActivity(), AppConfig.GITHUB_BASE_URL
                            + "settings/tokens/new?description=OpenHub&scopes=" + AppConfig.OAUTH2_SCOPE));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String token = tokenEt.getText().toString().trim();
                if (token.isEmpty()) {
                    tokenEt.setError(getString(R.string.token_empty));
                    return;
                }
                dialog.dismiss();
                loginBn.setEnabled(false);
                if (tokenLoginBn != null) tokenLoginBn.setEnabled(false);
                BasicToken own = new BasicToken();
                own.setToken(token);
                own.setScopes(new ArrayList<>());
                signIn(own);
            });
        });
        dialog.show();
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        // the logo ends where the rounded corners of the card are
        root.findViewById(R.id.login_card).setClipToOutline(true);
        loginBn = root.findViewById(R.id.login_bn);
        tokenLoginBn = root.findViewById(R.id.token_login_bn);
        ViewUtils.setOnClick(root, R.id.login_bn, v -> onOauthLoginClick());
        ViewUtils.setOnClick(root, R.id.token_login_bn, v -> onTokenLoginClick());
    }
}
