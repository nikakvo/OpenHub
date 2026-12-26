package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;

import java.util.concurrent.TimeUnit;

import okhttp3.Credentials;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * What happens on the phone and at GitHub when an account signs out:
 * no HTTP client keeps its token, the cached GitHub pages and pictures (private ones too) are deleted,
 * and a token from the browser sign-in is revoked at GitHub, so it stops working
 * everywhere. A personal access token cannot be revoked by an app: the user deletes it
 * on github.com (Settings, Developer settings, Personal access tokens).
 */
public final class SignOut {

    private SignOut() {
    }

    /** Signs the account in use out; what comes next on the screen is up to the caller. */
    public static void signOut(@NonNull AppDatabase database) {
        AuthUser account = AppData.INSTANCE.getAuthUser();
        String token = AppData.INSTANCE.getAccessToken();
        String login = account == null ? null : account.getLoginId();
        if (account != null) database.authUserDao().delete(account);
        // also by login name, so no row can stay behind whatever form its token has
        if (login != null) database.authUserDao().deleteByLogin(login);
        cleanUp(login, token);
        AppData.INSTANCE.setAuthUser(null);
        AppData.INSTANCE.setLoggedUser(null);
    }

    /**
     * Main thread only (the web views' cache).
     *
     * @param login the account that signs out; its profile and Insights history go with it
     * @param token its token (both may be null)
     */
    public static void cleanUp(@Nullable String login, @Nullable String token) {
        AppRetrofit.INSTANCE.clearClients();
        TokenRefresher.accountsChanged(null);
        KeptProfile.delete(AppApplication.get(), login);
        PageCaches.clearInMemory(AppApplication.get());
        new Thread(() -> {
            if (login != null) InsightsHistory.get(AppApplication.get()).delete(login);
            PageCaches.clearFiles(AppApplication.get());
            revoke(token);
        }, "openhub-sign-out").start();
    }

    /** Only tokens of OpenHub's own OAuth app (gho_...) can be revoked with its client secret. */
    static boolean isRevocable(@Nullable String token) {
        return token != null && token.startsWith("gho_")
                && !StringUtils.isBlank(AppConfig.OPENHUB_CLIENT_ID)
                && !StringUtils.isBlank(AppConfig.OPENHUB_CLIENT_SECRET);
    }

    private static void revoke(@Nullable String token) {
        // a refreshed sign-in: revoke the token it has now
        if (token != null) token = TokenRefresher.current(token);
        if (!isRevocable(token)) return;
        try {
            OkHttpClient client = new OkHttpClient.Builder()
                    // only GitHub's own certificates carry the sign-in (TlsGuard)
                    .addNetworkInterceptor(com.thirtydegreesray.openhub.util.TlsGuard.INSTANCE)
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build();
            String json = "{\"access_token\":\"" + token.replace("\"", "") + "\"}";
            Request request = new Request.Builder()
                    .url(AppConfig.GITHUB_API_BASE_URL + "applications/" + AppConfig.OPENHUB_CLIENT_ID + "/token")
                    .header("Accept", "application/vnd.github+json")
                    .header(AppConfig.GITHUB_API_VERSION_HEADER, AppConfig.GITHUB_API_VERSION)
                    .header("Authorization", Credentials.basic(AppConfig.OPENHUB_CLIENT_ID,
                            AppConfig.OPENHUB_CLIENT_SECRET))
                    .delete(RequestBody.create(json, MediaType.get("application/json")))
                    .build();
            try (Response ignored = client.newCall(request).execute()) {
                // 204 when revoked, 404 when it was already gone; nothing else to do
            }
        } catch (Exception ignored) {
            // offline: the token stays valid until the user revokes it on github.com
        }
    }
}
