package com.thirtydegreesray.openhub.service;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.ui.activity.BrowserFilterActivity;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.RepoActivity;
import com.thirtydegreesray.openhub.util.RepoActivityNotifier;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import okhttp3.OkHttpClient;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Announces issues and pull requests that other people opened in the user's own repositories:
 * who, where, the title and the beginning of the text. The first check only remembers GitHub's
 * time, so nothing older is announced.
 */
public class RepoActivityWorker extends Worker {

    private static final String CHANNEL_ID = "repo_activity";
    private static final String GROUP = "repo_activity";
    private static final String TAG = "repo_activity";
    private static final int SUMMARY_ID = 0x7265706f;
    private static final int MAX_POSTED = 10;
    private static final int EXCERPT_LENGTH = 300;

    public RepoActivityWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            check(getApplicationContext());
            return Result.success();
        } catch (IOException e) {
            return Result.retry();
        } catch (Exception e) {
            return Result.success(); // an answer that cannot be read: the next check asks again
        }
    }

    /**
     * One check; does nothing while the switch is off. Also run by {@link NotificationCheckWorker}
     * before it looks at the inbox, so one new issue is not announced by both.
     */
    static synchronized void check(@NonNull Context context) throws IOException {
        if (!RepoActivityNotifier.isEnabled(context)) return;
        AuthUser user = ReleaseCheckWorker.loadUser();
        if (user == null || StringUtils.isBlank(user.getAccessToken())) return;
        String login = user.getLoginId();
        String start = RepoActivityNotifier.getStart(context, login);
        String since = start == null ? Instant.now().toString()
                : RepoActivity.since(start, RepoActivityNotifier.getLastCheck(context));

        OkHttpClient client = BackgroundApi.client();
        String[] time = new String[1];
        List<JsonObject> found = new ArrayList<>();
        // GitHub answers some sign-ins only when issues and pull requests are asked separately
        if (!search(client, user.getAccessToken(), RepoActivity.query(false, login, since), found, time)) return;
        String checkedAt = time[0];
        if (start == null) {
            RepoActivityNotifier.start(context, login, checkedAt);
            return;
        }
        if (!search(client, user.getAccessToken(), RepoActivity.query(true, login, since), found, time)) return;

        Map<String, String> seen = RepoActivityNotifier.getSeen(context);
        List<JsonObject> fresh = new ArrayList<>();
        for (JsonObject item : found) {
            String key = RepoActivity.key(RepoActivity.fullName(Json.str(item, "repository_url")),
                    Json.str(item, "number"));
            if (seen.containsKey(key)) continue;
            seen = RepoActivity.remember(seen, key, Json.str(item, "created_at"));
            fresh.add(item);
        }
        // switched off, or another account chosen, while GitHub was answering
        if (!RepoActivityNotifier.isEnabled(context)
                || RepoActivityNotifier.getStart(context, login) == null) return;
        RepoActivityNotifier.setSeen(context, seen);
        RepoActivityNotifier.setLastCheck(context, checkedAt);
        post(context, fresh);
    }

    /**
     * @param time gets GitHub's time of the answer
     * @return false when GitHub refused the search (asked too often, no permission)
     */
    private static boolean search(@NonNull OkHttpClient client, @NonNull String token, @NonNull String query,
                                  @NonNull List<JsonObject> found, @NonNull String[] time) throws IOException {
        try (Response response = client.newCall(BackgroundApi.get(BackgroundApi.url("search/issues")
                .addQueryParameter("q", query)
                .addQueryParameter("sort", "created")
                .addQueryParameter("order", "desc")
                .addQueryParameter("per_page", "50")
                .build(), token)).execute()) {
            ResponseBody body = response.body();
            if (response.code() >= 500) throw new IOException("HTTP " + response.code());
            if (!response.isSuccessful() || body == null) return false;
            Date date = response.headers().getDate("Date");
            time[0] = (date == null ? Instant.now() : date.toInstant()).toString();
            JsonElement items = JsonParser.parseString(body.string()).getAsJsonObject().get("items");
            if (items != null && items.isJsonArray()) {
                for (JsonElement item : items.getAsJsonArray()) found.add(item.getAsJsonObject());
            }
            return true;
        }
    }

    private static void post(@NonNull Context context, @NonNull List<JsonObject> fresh) {
        if (fresh.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.repo_activity_pref), NotificationManager.IMPORTANCE_DEFAULT));
        // oldest first, so the newest ends on top
        fresh.sort((a, b) -> Json.str(a, "created_at").compareTo(Json.str(b, "created_at")));
        for (JsonObject item : fresh.subList(Math.max(0, fresh.size() - MAX_POSTED), fresh.size())) {
            boolean pull = Json.obj(item, "pull_request") != null;
            String url = Json.str(item, "html_url");
            String repo = RepoActivity.fullName(Json.str(item, "repository_url"));
            String text = context.getString(R.string.repo_activity_text,
                    repo.substring(repo.indexOf('/') + 1), Json.str(item, "number"), Json.str(item, "title"));
            String excerpt = RepoActivity.excerpt(Json.str(item, "body"), EXCERPT_LENGTH);
            Date created = Json.date(item, "created_at");
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_logo)
                    .setContentTitle(context.getString(pull ? R.string.repo_activity_opened_pull
                            : R.string.repo_activity_opened_issue, Json.str(item, "user.login")))
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .bigText(excerpt.isEmpty() ? text : text + "\n" + excerpt))
                    .setSubText(repo)
                    .setGroup(GROUP)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(open(context, url.hashCode(), url));
            if (created != null) builder.setWhen(created.getTime()).setShowWhen(true);
            manager.notify(TAG, url.hashCode(), builder.build());
        }
        manager.notify(TAG, SUMMARY_ID, new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_logo)
                .setContentTitle(context.getString(R.string.repo_activity_pref))
                .setContentText(context.getResources().getQuantityString(R.plurals.repo_activity_new,
                        fresh.size(), fresh.size()))
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(open(context, SUMMARY_ID, BrowserFilterActivity.NOTIFICATIONS))
                .build());
    }

    /** Through BrowserFilterActivity: it loads the account first when the app was closed. */
    @Nullable
    private static PendingIntent open(@NonNull Context context, int requestCode, @NonNull String target) {
        return PendingIntent.getActivity(context, requestCode, new Intent(context, BrowserFilterActivity.class)
                        .setData(Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Whether an inbox entry only repeats an announced new issue or pull request. One that this
     * check has not seen yet (GitHub's search is late) is left to the inbox and remembered.
     */
    static synchronized boolean announced(@NonNull Context context, @NonNull JsonObject thread) {
        if (!RepoActivityNotifier.isEnabled(context)) return false;
        AuthUser user = ReleaseCheckWorker.loadUser();
        if (user == null || RepoActivityNotifier.getStart(context, user.getLoginId()) == null) return false;
        String key = RepoActivity.newThreadKey(user.getLoginId(), Json.str(thread, "subject.type"),
                Json.str(thread, "subject.url"), Json.str(thread, "subject.latest_comment_url"));
        if (key == null) return false;
        Map<String, String> seen = RepoActivityNotifier.getSeen(context);
        String updated = Json.str(thread, "updated_at");
        if (seen.containsKey(key)) return RepoActivity.sameEvent(seen.get(key), updated);
        RepoActivityNotifier.setSeen(context, RepoActivity.remember(seen, key, updated));
        return false;
    }
}
