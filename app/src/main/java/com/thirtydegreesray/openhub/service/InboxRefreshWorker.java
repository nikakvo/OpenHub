package com.thirtydegreesray.openhub.service;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.dao.AuthUser;
import com.thirtydegreesray.openhub.util.InboxStore;
import com.thirtydegreesray.openhub.util.InboxSurfaces;
import com.thirtydegreesray.openhub.util.StringUtils;

import okhttp3.Response;
import okhttp3.ResponseBody;

/** Reads the unread GitHub notifications for the home screen widget and the Quick Settings tile. */
public class InboxRefreshWorker extends Worker {

    public InboxRefreshWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        AuthUser user = ReleaseCheckWorker.loadUser();
        if (user == null || StringUtils.isBlank(user.getAccessToken())) {
            InboxStore.saveState(context, InboxStore.State.SIGNED_OUT);
            InboxSurfaces.redraw(context);
            return Result.success();
        }
        JsonArray threads = null;
        boolean refused = false;
        boolean answered = false;
        try (Response response = BackgroundApi.client().newCall(BackgroundApi.get(
                BackgroundApi.url("notifications")
                        .addQueryParameter("per_page", String.valueOf(InboxStore.PAGE)).build(),
                user.getAccessToken())).execute()) {
            answered = true;
            ResponseBody body = response.body();
            if (response.isSuccessful() && body != null) {
                threads = JsonParser.parseString(body.string()).getAsJsonArray();
            } else {
                // 403 with requests left = the token has no notifications permission
                refused = response.code() == 401 || response.code() == 404 || response.code() == 403
                        && !"0".equals(response.header("x-ratelimit-remaining"))
                        && response.header("retry-after") == null;
            }
        } catch (Exception ignored) {
            // not reached; shown as such below
        }
        // stopped (a newer refresh runs), or another account was chosen meanwhile
        if (isStopped() || !sameAccount(user, ReleaseCheckWorker.loadUser())) return Result.success();
        if (threads != null) InboxStore.saveThreads(context, threads);
        else if (refused) InboxStore.saveState(context, InboxStore.State.NO_ACCESS);
        else InboxStore.saveFailed(context, !answered);
        InboxSurfaces.redraw(context);
        return Result.success();
    }

    static boolean sameAccount(@NonNull AuthUser asked, @Nullable AuthUser now) {
        return now != null && asked.getLoginId().equals(now.getLoginId());
    }
}
