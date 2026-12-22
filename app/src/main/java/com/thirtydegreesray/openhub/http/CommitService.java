

package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.mvp.model.CommitsComparison;
import com.thirtydegreesray.openhub.mvp.model.RepoCommit;
import com.thirtydegreesray.openhub.mvp.model.RepoCommitExt;

import java.util.ArrayList;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * Created by ThirtyDegreesRay on 2017/10/17 13:13:33
 */

public interface CommitService {

    @NonNull @GET("repos/{owner}/{repo}/commits")
    Observable<Response<ArrayList<RepoCommit>>> getRepoCommits(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            //SHA or branch to start listing commits from. Default: the repository’s default branch (usually master).
            @Query("sha") String branch,
            // only commits that changed this file or folder (null: all)
            @Query("path") String path,
            @Query("page") int page
    );

    /** A page has up to 300 files; the rest of the commit is the same on every page. */
    @NonNull @GET("repos/{owner}/{repo}/commits/{sha}")
    Observable<Response<RepoCommitExt>> getCommitInfo(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("sha") String sha,
            @Query("page") Integer page
    );

    @NonNull @GET("repos/{owner}/{repo}/commits/{ref}/comments")
    Observable<Response<ArrayList<RepoCommit>>> getCommitComments(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("ref") String ref,
            @Query("page") int page
    );

    @NonNull @GET("repos/{owner}/{repo}/compare/{before}...{head}")
    Observable<Response<CommitsComparison>> compareTwoCommits(
            @Header("forceNetWork") boolean forceNetWork,
            @Path("owner") String owner,
            @Path("repo") String repo,
            @Path("before") String before,
            @Path("head") String head
    );

}
