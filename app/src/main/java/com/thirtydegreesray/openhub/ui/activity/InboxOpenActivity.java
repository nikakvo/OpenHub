package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.service.NotificationActionReceiver;
import com.thirtydegreesray.openhub.util.StringUtils;

/**
 * A row of the home screen widget: marks the thread read on GitHub, like a tap in the inbox,
 * and opens it. Shows nothing itself and is not exported.
 */
public class InboxOpenActivity extends Activity {

    private static final String EXTRA_THREAD = "thread";

    @NonNull
    public static Intent intent(@NonNull Context context, @NonNull String threadId, @NonNull String url) {
        return new Intent(context, InboxOpenActivity.class)
                .setData(Uri.parse(url))
                .putExtra(EXTRA_THREAD, threadId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri target = getIntent().getData();
        String thread = getIntent().getStringExtra(EXTRA_THREAD);
        if (target != null) {
            startActivity(new Intent(this, BrowserFilterActivity.class).setData(target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if (!StringUtils.isBlank(thread)) NotificationActionReceiver.markRead(this, thread);
        }
        finish();
    }
}
