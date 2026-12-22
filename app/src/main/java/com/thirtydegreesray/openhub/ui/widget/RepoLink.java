package com.thirtydegreesray.openhub.ui.widget;

import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.util.StringUtils;

/** "owner/repo" with the book icon on the page of an issue, pull request, discussion, release or workflow run: a tap opens the repository. */
public final class RepoLink {

    private RepoLink() {
    }

    public static void show(@NonNull TextView link, @Nullable String owner, @Nullable String repo) {
        if (StringUtils.isBlank(owner) || StringUtils.isBlank(repo)) {
            link.setVisibility(View.GONE);
            return;
        }
        String name = owner + "/" + repo;
        link.setText(name);
        link.setContentDescription(link.getContext().getString(R.string.open_repository) + " " + name);
        link.setPaintFlags(link.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        Drawable icon = ContextCompat.getDrawable(link.getContext(), R.drawable.ic_menu_repo);
        if (icon != null) {
            icon = DrawableCompat.wrap(icon.mutate());
            DrawableCompat.setTint(icon, link.getCurrentTextColor());
            int size = Math.round(16 * link.getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            link.setCompoundDrawablesRelative(icon, null, null, null);
        }
        link.setVisibility(View.VISIBLE);
        link.setOnClickListener(v -> RepositoryActivity.show(v.getContext(), owner, repo));
    }
}
