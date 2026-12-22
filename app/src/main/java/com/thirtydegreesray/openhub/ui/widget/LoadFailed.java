package com.thirtydegreesray.openhub.ui.widget;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PullRefresh;

/**
 * Why a screen is empty, with a button to try again, below the header of the screen. It tries
 * again by itself when the phone has a network again.
 */
public final class LoadFailed {

    private LoadFailed() {
    }

    public static void show(@NonNull Activity activity, @NonNull String reason, @NonNull Runnable retry) {
        hide(activity);
        ViewGroup screen = (ViewGroup) activity.findViewById(R.id.app_bar).getParent();
        View view = activity.getLayoutInflater().inflate(R.layout.layout_load_failed, screen, false);
        ((TextView) view.findViewById(R.id.load_failed_text)).setText(reason);
        view.findViewById(R.id.load_failed_retry).setOnClickListener(v -> {
            hide(activity);
            retry.run();
        });
        Runnable whenOnline = () -> {
            hide(activity);
            retry.run();
        };
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                NetHelper.INSTANCE.addOnline(whenOnline);
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                NetHelper.INSTANCE.removeOnline(whenOnline);
            }
        });
        // pulled down like a list
        PullRefresh pull = PullRefresh.wrap(view, whenOnline);
        screen.addView(pull.layout());
    }

    public static void hide(@NonNull Activity activity) {
        View view = activity.findViewById(R.id.load_failed);
        if (view == null) return;
        View pull = (View) view.getParent();
        ((ViewGroup) pull.getParent()).removeView(pull);
    }
}
