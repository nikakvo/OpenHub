package com.thirtydegreesray.openhub.service;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.http.core.FreshTokenInterceptor;
import com.thirtydegreesray.openhub.util.TlsGuard;

import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** GitHub REST requests of the background checks, which run without a signed-in screen. */
final class BackgroundApi {

    private BackgroundApi() {
    }

    @NonNull
    static OkHttpClient client() {
        return new OkHttpClient.Builder()
                // only GitHub's own certificates carry the sign-in (TlsGuard)
                .addNetworkInterceptor(TlsGuard.INSTANCE)
                .addInterceptor(FreshTokenInterceptor.INSTANCE)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    /** @param path below api.github.com, e.g. "notifications" */
    @NonNull
    static HttpUrl.Builder url(@NonNull String path) {
        return HttpUrl.get(AppConfig.GITHUB_API_BASE_URL).newBuilder().addPathSegments(path);
    }

    /** A GET with the sign-in, never answered from a cache. */
    @NonNull
    static Request get(@NonNull HttpUrl url, @NonNull String token) {
        return new Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header(AppConfig.GITHUB_API_VERSION_HEADER, AppConfig.GITHUB_API_VERSION)
                .header("Cache-Control", "no-cache")
                .header("Authorization", token.startsWith("Basic") ? token : "token " + token)
                .build();
    }
}
