package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Files on github.com whose repository is private answer 404 there: github.com knows only its
 * own sign-in. GitHub's API gives the same files to the app's sign-in; these are its addresses.
 */
public final class SignedDownloads {

    private static final String API = "https://api.github.com/repos/";
    public static final String RAW = "application/vnd.github.raw+json";
    private static final Pattern ARCHIVE =
            Pattern.compile("/([^/]+)/([^/]+)/archive/(.+?)(\\.zip|\\.tar\\.gz)");
    private static final Pattern RELEASE_FILE =
            Pattern.compile("/([^/]+)/([^/]+)/releases/download/([^/]+)/([^/]+)");

    private SignedDownloads() {
    }

    /** Source code of a branch or tag at the API, null when the address is something else. */
    @Nullable
    public static String archive(@NonNull String url) {
        Matcher matcher = match(ARCHIVE, url, true);
        if (matcher == null) return null;
        return API + matcher.group(1) + "/" + matcher.group(2)
                + (".zip".equals(matcher.group(4)) ? "/zipball/" : "/tarball/") + matcher.group(3);
    }

    /** A file of a repository at the API; asked for with {@link #RAW} it answers with the file itself. */
    @Nullable
    public static String contents(@NonNull String url) {
        GitHubLinks.Blob file = GitHubLinks.raw(url);
        return file == null ? null : file.apiUrl();
    }

    /** Whether an address needs the Accept header {@link #RAW}. */
    public static boolean isContents(@NonNull String url) {
        return url.startsWith(API) && url.contains("/contents/");
    }

    /** The release a file belongs to at the API; its answer has the file, see {@link #file}. */
    @Nullable
    public static String release(@NonNull String url) {
        Matcher matcher = match(RELEASE_FILE, url, true);
        return matcher == null ? null
                : API + matcher.group(1) + "/" + matcher.group(2) + "/releases/tags/" + matcher.group(3);
    }

    /** The address of the file at the API, from the answer for {@link #release}. */
    @Nullable
    public static String file(@NonNull String url, @NonNull JsonObject release) {
        Matcher matcher = match(RELEASE_FILE, url, false);
        JsonElement assets = release.get("assets");
        if (matcher == null || assets == null || !assets.isJsonArray()) return null;
        for (JsonElement asset : assets.getAsJsonArray()) {
            if (matcher.group(4).equals(Json.str(asset.getAsJsonObject(), "name"))) {
                String address = Json.str(asset.getAsJsonObject(), "url");
                return address.startsWith(API) ? address : null;
            }
        }
        return null;
    }

    @Nullable
    private static Matcher match(@NonNull Pattern pattern, @NonNull String url, boolean raw) {
        try {
            URI uri = new URI(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())) {
                return null;
            }
            Matcher matcher = pattern.matcher(raw ? uri.getRawPath() : uri.getPath());
            return matcher.matches() ? matcher : null;
        } catch (Exception e) {
            return null;
        }
    }
}
