package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.IssueEvent;
import com.thirtydegreesray.openhub.mvp.model.Label;
import com.thirtydegreesray.openhub.mvp.model.request.CommentRequestModel;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import okhttp3.ResponseBody;
import retrofit2.Response;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * Created by ThirtyDegreesRay on 2017/9/20 14:28:30
 */

public interface IssueService {

    @NonNull @GET("repos/{owner}/{repo}/issues")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw")
    Observable<Response<ArrayList<Issue>>> getRepoIssues(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Query("state") String state,
            @Query("sort") String sort,
            @Query("direction") String direction,
            @Query("page") int page,
            @Query("milestone") String milestone
    );

    @NonNull @GET("repos/{owner}/{repo}/issues/{issueNumber}")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw," +
            "application/vnd.github.squirrel-girl-preview")
    Observable<Response<Issue>> getIssueInfo(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("issueNumber") int issueNumber
    );

    @NonNull @GET("repos/{owner}/{repo}/issues/{issueNumber}/timeline?per_page=60")
    @Headers("Accept: application/vnd.github.mockingbird-preview,application/vnd.github.html," +
            " application/vnd.github.VERSION.raw,application/vnd.github.squirrel-girl-preview")
    Observable<Response<ArrayList<IssueEvent>>> getIssueTimeline(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("issueNumber") int issueNumber,
            @Query("page") int page
    );

    @NonNull @POST("repos/{owner}/{repo}/issues/{issueNumber}/comments")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw," +
            "application/vnd.github.squirrel-girl-preview")
    Observable<Response<IssueEvent>> addComment(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("issueNumber") int issueNumber,
            @Body CommentRequestModel body
    );

    @NonNull @PATCH("repos/{owner}/{repo}/issues/comments/{commentId}")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw," +
            "application/vnd.github.squirrel-girl-preview")
    Observable<Response<IssueEvent>> editComment(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("commentId") String commentId,
            @Body CommentRequestModel body
    );

    @NonNull @DELETE("repos/{owner}/{repo}/issues/comments/{commentId}")
    Observable<Response<ResponseBody>> deleteComment(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("commentId") String commentId
    );

    /**
     * List all labels for this repository
     */
    @NonNull @GET("repos/{owner}/{repo}/labels")
    Observable<Response<ArrayList<Label>>> getRepoLabels(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Query("per_page") int perPage,
            @Query("page") int page
    );

    /** Body: name, color (without #) */
    @NonNull @POST("repos/{owner}/{repo}/labels")
    Observable<Response<Label>> createLabel(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Body java.util.Map<String, Object> body
    );

    /** Body: new_name, color (without #) */
    @NonNull @PATCH("repos/{owner}/{repo}/labels/{labelName}")
    Observable<Response<Label>> updateLabel(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("labelName") String labelName,
            @Body java.util.Map<String, Object> body
    );

    @NonNull @DELETE("repos/{owner}/{repo}/labels/{labelName}")
    Observable<Response<ResponseBody>> deleteLabel(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("labelName") String labelName
    );

    /** Create with a hand-built JSON body (labels and assignees as names, milestone number). */
    @NonNull @POST("repos/{owner}/{repo}/issues")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw," +
            "application/vnd.github.squirrel-girl-preview")
    Observable<Response<Issue>> createIssueJson(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Body okhttp3.RequestBody body
    );

    /** Edit with a hand-built JSON body; "milestone": null removes the milestone. */
    @NonNull @PATCH("repos/{owner}/{repo}/issues/{issueNumber}")
    @Headers("Accept: application/vnd.github.html,application/vnd.github.VERSION.raw," +
            "application/vnd.github.squirrel-girl-preview")
    Observable<Response<Issue>> editIssueJson(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("issueNumber") int issueNumber,
            @Body okhttp3.RequestBody body
    );

    @NonNull @GET("repos/{owner}/{repo}/assignees?per_page=100")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<com.google.gson.JsonArray>> getAssignees(
            @Path("owner") String owner,
            @Path("repo") String repo
    );

    @NonNull @GET("repos/{owner}/{repo}/milestones?state=open&per_page=100")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<com.google.gson.JsonArray>> getOpenMilestones(
            @Path("owner") String owner,
            @Path("repo") String repo
    );

    @NonNull @GET("repos/{owner}/{repo}/labels?per_page=100")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<com.google.gson.JsonArray>> getAllLabels(
            @Path("owner") String owner,
            @Path("repo") String repo
    );

    /** A file (base64 "content") or a folder (array) of the default branch. */
    @NonNull @GET("repos/{owner}/{repo}/contents/{path}")
    Observable<Response<com.google.gson.JsonElement>> getContents(
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path(value = "path", encoded = true) String path
    );

    /** The user's permissions in "permissions" (triage, push, admin...). */
    @NonNull @GET("repos/{owner}/{repo}")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<com.google.gson.JsonObject>> getRepoJson(
            @Path("owner") String owner,
            @Path("repo") String repo
    );

}
