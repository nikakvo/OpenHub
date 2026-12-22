package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.Path;
import retrofit2.http.Query;

/** Traffic (push access), commit activity, contributors and release downloads of a repository. */
public interface InsightsService {

    /** Days of the last two weeks (UTC): {count, uniques, views: [{timestamp, count, uniques}]} */
    @NonNull @GET("repos/{owner}/{repo}/traffic/views")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonObject>> getViews(@Path("owner") String owner, @Path("repo") String repo);

    /** The same with "clones". */
    @NonNull @GET("repos/{owner}/{repo}/traffic/clones")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonObject>> getClones(@Path("owner") String owner, @Path("repo") String repo);

    /** Up to ten: [{referrer, count, uniques}] */
    @NonNull @GET("repos/{owner}/{repo}/traffic/popular/referrers")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getReferrers(@Path("owner") String owner, @Path("repo") String repo);

    /** Up to ten: [{path, title, count, uniques}] */
    @NonNull @GET("repos/{owner}/{repo}/traffic/popular/paths")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getPaths(@Path("owner") String owner, @Path("repo") String repo);

    /**
     * A year of weeks: [{week, total, days}]. 202 with {} while GitHub is still counting, 204
     * without a body for an empty repository.
     */
    @NonNull @GET("repos/{owner}/{repo}/stats/commit_activity")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonElement>> getCommitActivity(@Path("owner") String owner, @Path("repo") String repo);

    /** Most commits first: [{login, contributions, avatar_url}]. 204 for an empty repository. */
    @NonNull @GET("repos/{owner}/{repo}/contributors")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getContributors(@Path("owner") String owner, @Path("repo") String repo,
                                                    @Query("per_page") int perPage);

    @NonNull @GET("repos/{owner}/{repo}/releases")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getReleases(@Path("owner") String owner, @Path("repo") String repo,
                                                @Query("per_page") int perPage, @Query("page") int page);
}
