package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.thirtydegreesray.openhub.mvp.model.FileModel;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.util.BlobRefs;
import com.thirtydegreesray.openhub.util.GitHubLinks;
import com.thirtydegreesray.openhub.util.Json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Why a link to a file of a repository leads nowhere: the repository, the branch or only the
 * file is missing, or the name of the branch has a "/" in it and was read wrongly.
 */
public final class BlobLookup {

    private BlobLookup() {
    }

    /** What GitHub says about the repository and the refs of a blob link that answered 404. */
    public static final class Answer {
        public boolean noRepo;
        @Nullable public String defaultBranch;
        /** leading segments that form an existing ref, 0 = none */
        public int refLength;
        public List<String> segments;
    }

    @NonNull
    public static Answer resolve(@NonNull GitHubLinks.Blob blob) throws IOException {
        Answer answer = new Answer();
        answer.segments = BlobRefs.segments(blob.ref, blob.path);
        Repository repository;
        try {
            repository = GitHubApi.call(GitHubApi.service(RepoService.class)
                    .getRepoInfo(true, blob.owner, blob.repo));
        } catch (GitHubApi.ApiException e) {
            if (e.code == 404) {
                answer.noRepo = true;
                return answer;
            }
            throw e;
        }
        answer.defaultBranch = repository == null ? null : repository.getDefaultBranch();
        String first = GitHubLinks.encodeSegment(answer.segments.get(0));
        List<String> refs = new ArrayList<>();
        for (String kind : new String[]{"heads/", "tags/"}) {
            JsonArray list = GitHubApi.call(GitHubApi.service(GitDataService.class)
                    .getMatchingRefs(blob.owner, blob.repo, kind + first));
            if (list == null) continue;
            for (JsonElement element : list) {
                if (element.isJsonObject()) refs.add(Json.str(element.getAsJsonObject(), "ref"));
            }
        }
        answer.refLength = BlobRefs.longestRef(answer.segments, BlobRefs.shortNames(refs));
        return answer;
    }

    /**
     * Branch and path of a link whose parts may both have a "/" in them: {ref, path}. As they
     * are when no branch or tag fits (a commit id, or nothing GitHub knows).
     */
    @NonNull
    public static String[] split(@NonNull String owner, @NonNull String repo, @NonNull String ref,
                                 @NonNull String path) throws IOException {
        if (path.isEmpty() || BlobRefs.looksLikeSha(ref)) return new String[]{ref, path};
        // the added part stands for a file: here the whole link may be the branch
        Answer answer = resolve(new GitHubLinks.Blob(owner, repo, ref, path + "/*"));
        if (answer.refLength == 0) return new String[]{ref, path};
        return new String[]{BlobRefs.join(answer.segments, 0, answer.refLength),
                BlobRefs.join(answer.segments, answer.refLength, answer.segments.size() - 1)};
    }

    @NonNull
    public static FileModel fileAt(@NonNull GitHubLinks.Blob blob, @NonNull String ref, @NonNull String path) {
        String url = "https://github.com/" + blob.owner + "/" + blob.repo + "/blob/"
                + GitHubLinks.encodePath(ref) + "/" + GitHubLinks.encodePath(path);
        // GitHubLinks.blob() would take the first segment as the branch: built by hand
        FileModel file = new FileModel();
        String name = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
        file.setName(name);
        file.setPath(path);
        file.setUrl("https://api.github.com/repos/" + blob.owner + "/" + blob.repo + "/contents/"
                + GitHubLinks.encodePath(path) + "?ref=" + GitHubLinks.encodeSegment(ref));
        file.setHtmlUrl(url);
        file.setDownloadUrl("https://raw.githubusercontent.com/" + blob.owner + "/" + blob.repo + "/"
                + GitHubLinks.encodePath(ref) + "/" + GitHubLinks.encodePath(path));
        return file;
    }
}
