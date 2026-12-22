package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.Map;

import io.reactivex.rxjava3.core.Observable;
import okhttp3.ResponseBody;
import retrofit2.Response;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

/** People with access to a repository, its open invitations, and the ones the user received. */
public interface CollaboratorService {

    @NonNull @GET("repos/{owner}/{repo}/collaborators")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getCollaborators(@Path("owner") String owner, @Path("repo") String repo,
            @Query("per_page") int perPage, @Query("page") int page);

    /**
     * 201 with the invitation, or 204 for somebody who has access already.
     * Body: permission (pull, triage, push, maintain, admin), organization repositories only.
     */
    @NonNull @PUT("repos/{owner}/{repo}/collaborators/{user}")
    Observable<Response<JsonObject>> invite(@Path("owner") String owner, @Path("repo") String repo,
            @Path("user") String user, @Body Map<String, Object> body);

    @NonNull @DELETE("repos/{owner}/{repo}/collaborators/{user}")
    Observable<Response<ResponseBody>> remove(@Path("owner") String owner, @Path("repo") String repo,
            @Path("user") String user);

    @NonNull @GET("repos/{owner}/{repo}/invitations")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getInvitations(@Path("owner") String owner, @Path("repo") String repo,
            @Query("per_page") int perPage, @Query("page") int page);

    @NonNull @DELETE("repos/{owner}/{repo}/invitations/{id}")
    Observable<Response<ResponseBody>> cancelInvitation(@Path("owner") String owner, @Path("repo") String repo,
            @Path("id") long id);

    @NonNull @GET("user/repository_invitations")
    @Headers("Cache-Control: no-cache, no-store")
    Observable<Response<JsonArray>> getMyInvitations(@Query("per_page") int perPage, @Query("page") int page);

    @NonNull @PATCH("user/repository_invitations/{id}")
    Observable<Response<ResponseBody>> accept(@Path("id") long id);

    @NonNull @DELETE("user/repository_invitations/{id}")
    Observable<Response<ResponseBody>> decline(@Path("id") long id);
}
