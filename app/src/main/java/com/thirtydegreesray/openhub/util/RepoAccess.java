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
}
