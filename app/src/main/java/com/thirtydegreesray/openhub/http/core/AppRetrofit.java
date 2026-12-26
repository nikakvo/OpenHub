package com.thirtydegreesray.openhub.http.core;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.BuildConfig;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.util.FileUtil;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.SignInWatch;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.TokenRefreshRules;
import com.thirtydegreesray.openhub.util.TokenRefresher;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.Cache;
import okhttp3.CacheControl;
import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava3.RxJava3CallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Retrofit 网络请求
 * Created by ThirtyDegreesRay on 2016/7/15 11:39
 */
public enum  AppRetrofit {
    INSTANCE;

    private final String TAG = "AppRetrofit";

    private static final String LOGIN_PARAMETER = "uniqueLoginId";

    /**
     * One Retrofit per base URL, response type and account token. Each one owns its token:
     * the old shared, changing token field could send a request without the token, or with
     * another account's token, when two requests ran at the same time.
     */
    private final HashMap<String, Retrofit> retrofitMap = new HashMap<>();
    /** One connection pool and one disk cache for all of them. */
    @Nullable private OkHttpClient baseClient;

    @NonNull
    private synchronized OkHttpClient baseClient() {
        if (baseClient == null) {
            int timeOut = AppConfig.HTTP_TIME_OUT;
            Cache cache = new Cache(FileUtil.getHttpImageCacheDir(AppApplication.get()),
                    AppConfig.HTTP_MAX_CACHE_SIZE);
            baseClient = new OkHttpClient.Builder()
                    // only GitHub's own certificates carry the sign-in (TlsGuard)
                    .addNetworkInterceptor(com.thirtydegreesray.openhub.util.TlsGuard.INSTANCE)
                    .connectTimeout(timeOut, TimeUnit.MILLISECONDS)
                    .addNetworkInterceptor(new NetworkBaseInterceptor())
                    .cache(cache)
                    .build();
        }
        return baseClient;
    }

    @NonNull
    private Retrofit createRetrofit(@NonNull String baseUrl, @Nullable String token, boolean isJson) {
        OkHttpClient client = baseClient().newBuilder()
                // first, so the network interceptor and the cache see the final request
                .addInterceptor(new BaseInterceptor(token))
                // then the newest token of the account, refreshed when it expires
                .addInterceptor(FreshTokenInterceptor.INSTANCE)
                .build();
        Retrofit.Builder builder = new Retrofit.Builder()
                .baseUrl(baseUrl)
                .addCallAdapterFactory(RxJava3CallAdapterFactory.create())
                .client(client);
        if (isJson) {
            builder.addConverterFactory(GsonConverterFactory.create());
        } else {
            // github.com pages: the wiki Atom feed; HTML pages are read as ResponseBody
            builder.addConverterFactory(new WikiFeedConverterFactory());
        }
        return builder.build();
    }

    public synchronized Retrofit getRetrofit(@NonNull String baseUrl, @Nullable String token, boolean isJson) {
        // the token itself is part of the key (in memory only): no two accounts share a client
        String key = baseUrl + "-" + isJson + "-" + (StringUtils.isBlank(token) ? "" : token);
        Retrofit retrofit = retrofitMap.get(key);
        if (retrofit == null) {
            retrofit = createRetrofit(baseUrl, token, isJson);
            retrofitMap.put(key, retrofit);
        }
        return retrofit;
    }

    public Retrofit getRetrofit(@NonNull String baseUrl, @Nullable String token) {
        return getRetrofit(baseUrl, token, true);
    }

    /** After logout or an account switch: no client keeps an old token. */
    public synchronized void clearClients() {
        retrofitMap.clear();
    }

    /** Deletes the cached GitHub pages (private ones too), e.g. after logout. */
    public synchronized void clearCache() {
        try {
            Cache cache = baseClient().cache();
            if (cache != null) cache.evictAll();
        } catch (IOException ignored) {
        }
    }

    /**
     * Whether a request to this host may carry the GitHub token. Only the API gets it:
     * file and image addresses can point anywhere, and github.com pages do not need it.
     */
    public static boolean isTokenHost(@Nullable String host) {
        return host != null && host.equalsIgnoreCase("api.github.com");
    }

    /** True when a request to {@code url} gets the token: HTTPS to api.github.com only. */
    public static boolean sendsTokenTo(@Nullable okhttp3.HttpUrl url) {
        return url != null && url.isHttps() && isTokenHost(url.host());
    }

    /** github.com and its API, where the login name may be added to keep accounts' caches apart. */
    static boolean isGitHubHost(@Nullable String host) {
        return host != null && (host.equalsIgnoreCase("api.github.com") || host.equalsIgnoreCase("github.com"));
    }

    /**
     * Whether a request gets the login name as ?uniqueLoginId=: only cached reads need
     * it (it keeps the caches of several accounts apart). Requests that are never cached
     * (POST, PATCH, PUT, DELETE, or "Cache-Control: no-store") go without it, because some
     * GitHub endpoints refuse unknown parameters (webhook deliveries answer 422).
     */
    static boolean tagsAccount(@NonNull String method, @Nullable String cacheControl) {
        if (!"GET".equalsIgnoreCase(method)) return false;
        return cacheControl == null || !cacheControl.toLowerCase(Locale.ROOT).contains("no-store");
    }

    /**
     * Adds the token of its own client (only for the GitHub API) and the cache rules.
     */
    private static class BaseInterceptor implements Interceptor {
        @Nullable private final String token;

        BaseInterceptor(@Nullable String token) {
            this.token = token;
        }

        @Override
        public Response intercept(@NonNull Chain chain) throws IOException {
            Request request = chain.request();
            String host = request.url().host();

            // the login name in the URL keeps the caches of several accounts apart
            String login = login();
            if (isGitHubHost(host) && login != null
                    && tagsAccount(request.method(), request.header("Cache-Control"))
                    && !AppConfig.isCommonPageUrl(request.url().toString())) {
                HttpUrl url = request.url().newBuilder()
                        .addQueryParameter(LOGIN_PARAMETER, login)
                        .build();
                request = request.newBuilder()
                        .url(url)
                        .build();
            }

            // the REST API version, for every request to the GitHub API
            if (sendsTokenTo(request.url()) && request.header(AppConfig.GITHUB_API_VERSION_HEADER) == null) {
                request = request.newBuilder()
                        .header(AppConfig.GITHUB_API_VERSION_HEADER, AppConfig.GITHUB_API_VERSION)
                        .build();
            }

            // only to the GitHub API and only encrypted (an http:// address never gets it)
            if (!StringUtils.isBlank(token) && sendsTokenTo(request.url())) {
                String auth = token.startsWith("Basic") ? token : "token " + token;
                request = request.newBuilder()
                        .header("Authorization", auth)
                        .build();
            }
            if (BuildConfig.DEBUG) Log.d("AppRetrofit", request.url().toString());

            // second request: force the network
            String forceNetWork = request.header("forceNetWork");
            // with forceNetWork and no network: read from the cache
            if (!StringUtils.isBlank(forceNetWork) &&
                    !NetHelper.INSTANCE.getNetEnabled()) {
                request = request.newBuilder()
                        .cacheControl(CacheControl.FORCE_CACHE)
                        .build();
            } else if("true".equals(forceNetWork)){
                request = request.newBuilder()
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .build();
            } else if (PullRefresh.wantsFreshData() && "GET".equals(request.method())
                    && NetHelper.INSTANCE.getNetEnabled()
                    && request.cacheControl().toString().isEmpty()) {
                // the user pulled a screen down: ask GitHub again, not the cache
                request = request.newBuilder()
                        .cacheControl(new CacheControl.Builder().noCache().build())
                        .build();
            }

            Response response = chain.proceed(request);
            // GitHub no longer accepts this sign-in (even after a refresh): the screen in
            // front asks to sign in again. The token that was really sent counts.
            if (response.code() == 401 && !StringUtils.isBlank(token)
                    && !token.startsWith("Basic") && sendsTokenTo(request.url())) {
                String sent = TokenRefreshRules.tokenOf(response.request().header("Authorization"));
                SignInWatch.report(sent != null ? sent : token);
            }
            return response;
        }

        /** The account of this client's token; without one the account in use. */
        @Nullable
        private String login() {
            String login = StringUtils.isBlank(token) ? null : TokenRefresher.loginOf(token);
            if (login != null) return login;
            User user = AppData.INSTANCE.getLoggedUser();
            return user == null ? null : user.getLogin();
        }
    }

    /**
     * 网络请求拦截器
     */
    private class NetworkBaseInterceptor implements Interceptor {
        @Override
        public Response intercept(@NonNull Chain chain) throws IOException {

            Request request = chain.request();
            Response originalResponse = keepForAccount(request, chain.proceed(request));

            // Never keep an error: a cached 404 ("not found yet") would hide a repository,
            // file or release that exists a moment later.
            if (!CacheRules.maybeKept(originalResponse.code())) {
                return originalResponse.newBuilder()
                        .header("Cache-Control", "no-store")
                        .removeHeader("Pragma")
                        .build();
            }

            String requestCacheControl = request.cacheControl().toString();

            //有forceNetWork时，强制更改缓存策略
            String forceNetWork = request.header("forceNetWork");
            // a pull asked GitHub again (no-cache only): keep the answer under GitHub's own
            // rules, so it can still be read offline later
            if (StringUtils.isBlank(forceNetWork) && request.cacheControl().noCache()
                    && !request.cacheControl().noStore()) {
                return originalResponse.newBuilder().removeHeader("Pragma").build();
            }
            if(!StringUtils.isBlank(forceNetWork)){
                requestCacheControl = getCacheString();
            }

            if (StringUtils.isBlank(requestCacheControl)) {
                return originalResponse;
            }
            //设置缓存策略
            else {
                Response res = originalResponse.newBuilder()
                        .header("Cache-Control", requestCacheControl)
                        .removeHeader("Pragma")
                        .build();
                return res;
            }
        }
    }

    /** Lets the answer be read again after the token of its account was refreshed. */
    @NonNull
    private static Response keepForAccount(@NonNull Request request, @NonNull Response response) {
        String token = TokenRefreshRules.tokenOf(request.header("Authorization"));
        if (token == null || !CacheRules.outlivesToken(request.url().queryParameter(LOGIN_PARAMETER),
                TokenRefresher.loginOf(token))) {
            return response;
        }
        String vary = CacheRules.varyWithoutToken(response.headers("Vary"));
        Response.Builder builder = response.newBuilder().removeHeader("Vary");
        if (vary != null) builder.header("Vary", vary);
        return builder.build();
    }

    public static String getCacheString(){
        return "public, max-age=" + AppConfig.CACHE_MAX_AGE;
    }
}
