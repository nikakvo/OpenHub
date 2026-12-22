package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The forks of a repository that the signed-in user can push to: his own and those of others
 * where he may write. REST lists all forks of a repository page by page; GraphQL knows whose
 * they are.
 */
public final class MyForks {

    private static final String QUERY = "query($owner:String!,$repo:String!){repository(owner:$owner,name:$repo)"
            + "{forks(first:50,affiliations:[OWNER,COLLABORATOR,ORGANIZATION_MEMBER])"
            + "{nodes{nameWithOwner isArchived viewerPermission owner{login}}}}}";

    private MyForks() {
    }

    /** "owner/name" of each, the user's own first. */
    @NonNull
    public static List<String> of(@NonNull String owner, @NonNull String repo, @NonNull String login)
            throws IOException {
        return parse(GraphQl.run(QUERY, GraphQl.vars("owner", owner, "repo", repo)), login);
    }

    // ---- pure (tested)

    @NonNull
    static List<String> parse(@NonNull JsonObject data, @NonNull String login) {
        List<String> forks = new ArrayList<>();
        JsonElement nodes = Json.get(data, "repository.forks.nodes");
        if (nodes == null || !nodes.isJsonArray()) return forks;
        JsonArray array = nodes.getAsJsonArray();
        for (JsonElement node : array) {
            if (!node.isJsonObject()) continue;
            JsonObject fork = node.getAsJsonObject();
            String may = Json.str(fork, "viewerPermission");
            boolean push = may.equals("ADMIN") || may.equals("MAINTAIN") || may.equals("WRITE");
            if (!push || Json.bool(fork, "isArchived")) continue;
            String name = Json.str(fork, "nameWithOwner");
            if (Json.str(fork, "owner.login").equalsIgnoreCase(login)) forks.add(0, name);
            else forks.add(name);
        }
        return forks;
    }
}
