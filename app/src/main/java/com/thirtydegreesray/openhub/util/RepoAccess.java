package com.thirtydegreesray.openhub.util;

import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.RepositoryPermissions;

/** What the signed-in user may do in a repository, as GitHub's answer about it says. */
public final class RepoAccess {

    private RepoAccess() {
    }

    /** Push access: change files, releases and workflows. False without an answer. */
    public static boolean canPush(@Nullable Repository repository) {
        RepositoryPermissions may = repository == null ? null : repository.getPermissions();
        return may != null && (may.isPush() || may.isAdmin());
    }

    /**
     * Known, but not to be written to: files are edited through a fork. Whether GitHub takes the
     * pull request (archived, turned off...) is asked and explained by the editor.
     */
    public static boolean canPropose(@Nullable Repository repository) {
        return repository != null && repository.getPermissions() != null && !canPush(repository);
    }
}
