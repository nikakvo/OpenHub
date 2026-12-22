package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How the Webhooks screen words GitHub's webhook and delivery answers: event lists, the
 * result of the last delivery, delivery titles and durations. Pure Java, unit tested.
 */
public final class Webhooks {

    private Webhooks() {
    }

    /** Recent deliveries asked for at once (GitHub keeps them for a few days). */
    public static final int DELIVERIES = 50;

    /** The events of a repository's webhook, as in GitHub's documentation. */
    private static final String[] EVENTS = {
            "branch_protection_configuration", "branch_protection_rule", "check_run", "check_suite",
            "code_scanning_alert", "commit_comment", "create", "delete", "dependabot_alert", "deploy_key",
            "deployment", "deployment_status", "discussion", "discussion_comment", "fork", "gollum",
            "issue_comment", "issue_dependencies", "issues", "label", "member", "meta", "milestone",
            "package", "page_build", "public", "pull_request", "pull_request_review",
            "pull_request_review_comment", "pull_request_review_thread", "push", "registry_package",
            "release", "repository", "repository_advisory", "repository_import", "repository_ruleset",
            "repository_vulnerability_alert", "secret_scanning_alert", "secret_scanning_alert_location",
            "secret_scanning_scan", "security_and_analysis", "star", "status", "sub_issues", "team_add",
            "watch", "workflow_job", "workflow_run"
    };

    private static final Pattern NEXT_CURSOR = Pattern.compile("[?&]cursor=([^&>]+)[^>]*>\\s*;\\s*rel=\"next\"");

    /** What the user sets on a webhook; a new one starts like on github.com, but with JSON. */
    public static final class Form {
        public String url = "";
        /** Empty: none for a new webhook, the old one stays for an existing one. */
        public String secret = "";
        public boolean json = true;
        /** Check the certificate of the receiver. */
        public boolean verify = true;
        public boolean active = true;
        public final List<String> events = new ArrayList<>(Collections.singletonList("push"));
    }

    /** What a delivery or the last response of a webhook tells. */
    public enum Result { OK, FAILED, NONE }

    /** "*" = every event; otherwise the names joined. Null when GitHub sent none. */
    @Nullable
    public static String events(@Nullable List<String> events) {
        if (events == null || events.isEmpty()) return null;
        if (events.contains("*")) return "*";
        return String.join(", ", events);
    }

    /**
     * last_response of a webhook: {"code": 200, "status": "active"} after a good delivery,
     * {"code": null, "status": "unused"} before the first one, other codes or a message
     * after a failure.
     */
    @NonNull
    public static Result lastResponse(@Nullable Integer code, @Nullable String status) {
        if ("unused".equals(status) || (code == null && (status == null || status.isEmpty()))) {
            return Result.NONE;
        }
        return code != null && code >= 200 && code < 300 ? Result.OK : Result.FAILED;
    }

    /** A delivery: 2xx answered by the receiver is OK; 0 means GitHub could not connect. */
    @NonNull
    public static Result delivery(int statusCode) {
        return statusCode >= 200 && statusCode < 300 ? Result.OK : Result.FAILED;
    }

    /** "pull_request.opened", "push", "ping". */
    @NonNull
    public static String deliveryTitle(@Nullable String event, @Nullable String action) {
        String e = event == null || event.isEmpty() ? "?" : event;
        return action == null || action.isEmpty() ? e : e + "." + action;
    }

    /** GitHub gives the duration in seconds: "0.42 s", "12 s". */
    @NonNull
    public static String duration(double seconds) {
        if (seconds <= 0) return "0 s";
        if (seconds < 10) return String.format(Locale.ROOT, "%.2f s", seconds);
        return Math.round(seconds) + " s";
    }

    /** The host of a webhook URL, for subtitles; the whole text when it is not a URL. */
    @NonNull
    public static String host(@Nullable String url) {
        if (url == null) return "";
        try {
            String host = new URI(url.trim()).getHost();
            return host == null || host.isEmpty() ? url : host;
        } catch (Exception e) {
            return url;
        }
    }

    /** All events to choose from, with the ones a webhook has already. */
    @NonNull
    public static List<String> eventNames(@NonNull List<String> chosen) {
        TreeSet<String> names = new TreeSet<>(Arrays.asList(EVENTS));
        names.addAll(chosen);
        return new ArrayList<>(names);
    }

    /** GitHub never tells the secret, only that there is one (as stars). */
    public static boolean hasSecret(@Nullable JsonObject hook) {
        return !Json.str(hook, "config.secret").isEmpty();
    }

    /** The settings a webhook has now, without its secret. */
    @NonNull
    public static Form form(@NonNull JsonObject hook) {
        Form form = new Form();
        form.url = Json.str(hook, "config.url");
        form.json = "json".equals(Json.str(hook, "config.content_type"));
        form.verify = !"1".equals(Json.str(hook, "config.insecure_ssl"));
        form.active = Json.bool(hook, "active");
        form.events.clear();
        JsonElement events = Json.get(hook, "events");
        if (events != null && events.isJsonArray()) {
            for (JsonElement event : events.getAsJsonArray()) form.events.add(event.getAsString());
        }
        return form;
    }

    /** Body for a new webhook. */
    @NonNull
    public static Map<String, Object> create(@NonNull Form form) {
        Map<String, Object> config = new HashMap<>();
        config.put("url", form.url);
        config.put("content_type", form.json ? "json" : "form");
        config.put("insecure_ssl", form.verify ? "0" : "1");
        if (!form.secret.isEmpty()) config.put("secret", form.secret);
        Map<String, Object> body = new HashMap<>();
        body.put("name", "web");
        body.put("active", form.active);
        body.put("events", form.events);
        body.put("config", config);
        return body;
    }

    /** Only what changed of the events and active; empty when nothing did. */
    @NonNull
    public static Map<String, Object> changes(@NonNull Form old, @NonNull Form form) {
        Map<String, Object> body = new HashMap<>();
        if (old.active != form.active) body.put("active", form.active);
        if (!new HashSet<>(old.events).equals(new HashSet<>(form.events))) body.put("events", form.events);
        return body;
    }

    /**
     * Only what changed of the address, secret and form. It has an address of its own at
     * GitHub: sent with the rest, a secret that is not repeated would be removed.
     */
    @NonNull
    public static Map<String, Object> configChanges(@NonNull Form old, @NonNull Form form) {
        Map<String, Object> body = new HashMap<>();
        if (!old.url.equals(form.url)) body.put("url", form.url);
        if (old.json != form.json) body.put("content_type", form.json ? "json" : "form");
        if (old.verify != form.verify) body.put("insecure_ssl", form.verify ? "0" : "1");
        if (!form.secret.isEmpty()) body.put("secret", form.secret);
        return body;
    }

    public static boolean isUrl(@Nullable String text) {
        if (text == null) return false;
        try {
            URI uri = new URI(text);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && !uri.getHost().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    /** Where the older deliveries start, from the Link header; null when there are none. */
    @Nullable
    public static String nextCursor(@Nullable String link) {
        if (link == null) return null;
        Matcher matcher = NEXT_CURSOR.matcher(link);
        if (!matcher.find()) return null;
        try {
            return URLDecoder.decode(matcher.group(1), "UTF-8");
        } catch (Exception e) {
            return matcher.group(1);
        }
    }

    /** Long payloads are cut for the screen; the cut is marked. */
    @NonNull
    public static String cut(@Nullable String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, max) + "\n… (" + (text.length() - max) + " more characters)";
    }

    /** github.com page of one webhook (its settings and deliveries). */
    @NonNull
    public static String settingsUrl(@NonNull String owner, @NonNull String repo, long hookId) {
        return "https://github.com/" + owner + "/" + repo + "/settings/hooks" + (hookId > 0 ? "/" + hookId : "");
    }
}
