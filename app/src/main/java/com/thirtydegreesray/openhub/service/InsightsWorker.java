package com.thirtydegreesray.openhub.service;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.util.Insights;
import com.thirtydegreesray.openhub.util.InsightsHistory;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Once a day: visitors, clones and downloads of the repositories that have an Insights
 * history. Shows nothing. Off unless the user turned it on.
 */
public class InsightsWorker extends Worker {

    private static final int PER_PAGE = 100;
    private static final int MAX_PAGES = 5;

    public InsightsWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        AuthUser user = ReleaseCheckWorker.loadUser();
        if (!InsightsHistory.isDaily(context) || user == null || StringUtils.isBlank(user.getAccessToken())) {
            return Result.success();
        }
        InsightsHistory history = InsightsHistory.get(context);
        OkHttpClient client = BackgroundApi.client();
        try {
            for (String repo : history.repositories(user.getLoginId())) {
                check(context, history, client, user, repo);
            }
            return Result.success();
        } catch (IOException e) {
            return Result.retry();
        }
    }

    private void check(@NonNull Context context, @NonNull InsightsHistory history, @NonNull OkHttpClient client,
                       @NonNull AuthUser user, @NonNull String repo) throws IOException {
        String token = user.getAccessToken();
        JsonElement views = get(client, BackgroundApi.url("repos/" + repo + "/traffic/views").build(), token);
        JsonElement clones = get(client, BackgroundApi.url("repos/" + repo + "/traffic/clones").build(), token);
        List<Insights.Download> downloads = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonElement releases = get(client, BackgroundApi.url("repos/" + repo + "/releases")
                    .addQueryParameter("per_page", String.valueOf(PER_PAGE))
                    .addQueryParameter("page", String.valueOf(page)).build(), token);
            downloads.addAll(Insights.downloads(releases));
            if (releases == null || !releases.isJsonArray() || releases.getAsJsonArray().size() < PER_PAGE) break;
        }
        // signed out, turned off or deleted while GitHub was answering: nothing comes back
        AuthUser now = ReleaseCheckWorker.loadUser();
        if (isStopped() || !InsightsHistory.isDaily(context) || !InboxRefreshWorker.sameAccount(user, now)
                || history.since(user.getLoginId(), repo) == null) {
            return;
        }
        if (views != null && views.isJsonObject()) {
            history.saveDays(user.getLoginId(), repo, InsightsHistory.VIEWS,
                    Insights.days(views.getAsJsonObject(), "views"), Insights.today());
        }
        if (clones != null && clones.isJsonObject()) {
            history.saveDays(user.getLoginId(), repo, InsightsHistory.CLONES,
                    Insights.days(clones.getAsJsonObject(), "clones"), Insights.today());
        }
        history.saveDownloads(user.getLoginId(), repo, downloads);
    }

    /** @return null when GitHub refuses (repository gone, no access any more): the next one is asked */
    @Nullable
    private static JsonElement get(@NonNull OkHttpClient client, @NonNull HttpUrl url, @NonNull String token)
            throws IOException {
        try (Response response = client.newCall(BackgroundApi.get(url, token)).execute()) {
            ResponseBody body = response.body();
            if (response.code() >= 500) throw new IOException("HTTP " + response.code());
            if (!response.isSuccessful() || body == null) return null;
            try {
                return JsonParser.parseString(body.string());
            } catch (RuntimeException e) {
                return null;
            }
        }
    }
}
