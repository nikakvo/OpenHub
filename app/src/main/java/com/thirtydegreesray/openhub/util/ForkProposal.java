package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitDataService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.RepoSettingsService;
import com.thirtydegreesray.openhub.mvp.model.Repository;

import java.io.IOException;
import java.util.List;

/**
 * A change to a file of a repository the user cannot write to, like "Propose changes" on
 * github.com: a commit on a new branch of his fork (made when there is none), from the state
 * of the original he was looking at. The pull request itself is opened by the user.
 */
public final class ForkProposal {

    /** A fork is made in the background at GitHub: most are ready in seconds. */
    private static final int WAIT_TRIES = 20;
    private static final long WAIT_MS = 3000;

    /** Whether a change can be proposed, and where it would go. */
    public static final class Plan {
        /** Why GitHub takes no pull request there; 0 when it does. */
        @StringRes public final int refusal;
        /** "owner/name" of the user's fork, null when one will be made. */
        @Nullable public final String fork;

        Plan(int refusal, @Nullable String fork) {
            this.refusal = refusal;
            this.fork = fork;
        }
    }

    private ForkProposal() {
    }

    @WorkerThread
    @NonNull
    public static Plan plan(@NonNull String owner, @NonNull String repo, @NonNull String login) throws IOException {
        JsonObject there = GitHubApi.call(GitHubApi.service(RepoSettingsService.class).getRepo(owner, repo));
        int refusal = refusal(there);
        return new Plan(refusal, refusal != 0 ? null : own(MyForks.of(owner, repo, login), login));
    }

    /**
     * Commits to {@code newBranch} of the fork and returns the fork's full name.
     *
     * @param from the commit of the original the files were read at
     */
    @WorkerThread
    @NonNull
    public static String commit(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                @NonNull String branch, @NonNull String from, @Nullable String fork,
                                @NonNull List<RepoCommitter.Change> changes,
                                @NonNull RepoCommitter.Options options) throws IOException {
        String full = fork;
        if (full == null) {
            Repository made = GitHubApi.call(GitHubApi.service(RepoService.class).createFork(owner, repo));
            if (made == null) throw new IOException("GitHub made no fork");
            full = made.getFullName();
            AccountChanges.markRepos();
        }
        String[] name = full.split("/", 2);
        waitFor(name[0], name[1], from, fork == null ? WAIT_TRIES : 2);
        options.startFrom = from;
        RepoCommitter.commit(context, name[0], name[1], branch, changes, options, null);
        return full;
    }

    /** Until the fork knows the commit of the original the change starts from. */
    private static void waitFor(@NonNull String owner, @NonNull String repo, @NonNull String sha, int tries)
            throws IOException {
        for (int i = 1; ; i++) {
            try {
                GitHubApi.call(GitHubApi.service(GitDataService.class).getCommit(owner, repo, sha));
                return;
            } catch (GitHubApi.ApiException e) {
                if (e.code != 404 && e.code != 409 && e.code != 422) throw e;
                if (i >= tries) {
                    throw new GitHubApi.ApiException(e.code, "GitHub does not have the newest state in "
                            + owner + "/" + repo + " yet. Sync the fork or wait a minute, then try again.");
                }
            }
            try {
                Thread.sleep(WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted");
            }
        }
    }

    // ---- pure (tested)

    /** Why this repository takes no pull request from a fork; 0 when it does. */
    @StringRes
    static int refusal(@NonNull JsonObject repository) {
        if (Json.bool(repository, "archived")) return R.string.new_pull_archived;
        if (repository.has("has_pull_requests") && !Json.bool(repository, "has_pull_requests")) {
            return R.string.new_pull_off;
        }
        if ("collaborators_only".equals(Json.str(repository, "pull_request_creation_policy"))) {
            return R.string.new_pull_collaborators;
        }
        if (Json.bool(repository, "private") && repository.has("allow_forking")
                && !Json.bool(repository, "allow_forking")) {
            return R.string.propose_no_forks;
        }
        return 0;
    }

    /** The user's own fork; forks of others he may write to are not used without asking. */
    @Nullable
    static String own(@NonNull List<String> forks, @NonNull String login) {
        for (String fork : forks) {
            if (fork.regionMatches(true, 0, login + "/", 0, login.length() + 1)) return fork;
        }
        return null;
    }
}
