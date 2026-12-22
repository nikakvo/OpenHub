package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Answers about the people of a repository (no Android here, see the tests). */
public final class Collaborators {

    /** The roles of an organization's repository, weakest first, by the names GitHub shows. */
    public static final String[] ROLES = {"read", "triage", "write", "maintain", "admin"};
    /** The same as GitHub wants them when a role is set. */
    private static final String[] PERMISSIONS = {"pull", "triage", "push", "maintain", "admin"};

    private static final Pattern LOGIN = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-_]{0,98}[A-Za-z0-9])?");

    /** The second way to the list, for sign-ins the REST list refuses. */
    public static final String QUERY = "query($owner:String!,$repo:String!,$after:String){"
            + "repository(owner:$owner,name:$repo){collaborators(first:100,after:$after){"
            + "pageInfo{hasNextPage endCursor} edges{permission node{login avatarUrl}}}}}";

    public static final class Person {
        public final String login;
        public final String avatarUrl;
        /** One of {@link #ROLES}, or the name of an organization's own role. */
        public final String role;

        Person(String login, String avatarUrl, String role) {
            this.login = login;
            this.avatarUrl = avatarUrl;
            this.role = role;
        }
    }

    private Collaborators() {
    }

    @NonNull
    public static List<Person> parse(@Nullable JsonArray answer) {
        List<Person> people = new ArrayList<>();
        if (answer == null) return people;
        for (JsonElement element : answer) {
            JsonObject person = element.getAsJsonObject();
            people.add(new Person(Json.str(person, "login"), Json.str(person, "avatar_url"),
                    role(Json.str(person, "role_name"))));
        }
        return people;
    }

    /** @param collaborators the "collaborators" of {@link #QUERY} */
    @NonNull
    public static List<Person> parseGraph(@Nullable JsonObject collaborators) {
        List<Person> people = new ArrayList<>();
        JsonElement edges = Json.get(collaborators, "edges");
        if (edges == null || !edges.isJsonArray()) return people;
        for (JsonElement element : edges.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            JsonObject edge = element.getAsJsonObject();
            people.add(new Person(Json.str(edge, "node.login"), Json.str(edge, "node.avatarUrl"),
                    role(Json.str(edge, "permission"))));
        }
        return people;
    }

    /** "push", "WRITE" and "write" are one role. */
    @NonNull
    public static String role(@NonNull String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < ROLES.length; i++) {
            if (lower.equals(ROLES[i]) || lower.equals(PERMISSIONS[i])) return ROLES[i];
        }
        return name;
    }

    /** Index in {@link #ROLES}, -1 for an organization's own role. */
    public static int index(@NonNull String role) {
        for (int i = 0; i < ROLES.length; i++) if (ROLES[i].equals(role)) return i;
        return -1;
    }

    @NonNull
    public static String permission(int index) {
        return PERMISSIONS[index];
    }

    /** The user name in "name", "@name" or "https://github.com/name"; null when it is none. */
    @Nullable
    public static String login(@NonNull String text) {
        String login = text.trim();
        String lower = login.toLowerCase(Locale.ROOT);
        for (String start : new String[]{"https://github.com/", "http://github.com/", "github.com/", "@"}) {
            if (lower.startsWith(start)) {
                login = login.substring(start.length());
                break;
            }
        }
        if (login.endsWith("/")) login = login.substring(0, login.length() - 1);
        return LOGIN.matcher(login).matches() ? login : null;
    }
}
