package com.thirtydegreesray.openhub.ui.widget;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.SearchService;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.SearchResult;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.util.LanguageColorsHelper;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.util.List;
import java.util.Locale;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * The repositories of a profile with the most stars. Hidden until GitHub answers and when none
 * has a star.
 */
public final class MostStarredBox {

    private static final int MOST = 4;

    private final View box;
    private final ViewGroup rows;
    @Nullable private String login;
    @Nullable private Disposable loading;

    public MostStarredBox(@NonNull View box) {
        this.box = box;
        rows = box.findViewById(R.id.most_starred_rows);
    }

    /** Loads the repositories of a user once; {@link #reload()} asks again. */
    public void show(@NonNull String login) {
        if (login.equals(this.login)) return;
        this.login = login;
        reload();
    }

    public void reload() {
        if (login == null) return;
        dispose();
        String query = "user:" + login + "+fork:true";
        loading = Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(SearchService.class)
                        .searchRepos(query, "stars", "desc", 1)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                // without an answer the card stays as it is: everything in it is one tap away
                .subscribe(this::show, error -> { });
    }

    public void dispose() {
        if (loading != null) loading.dispose();
    }

    private void show(@NonNull SearchResult<Repository> found) {
        rows.removeAllViews();
        List<Repository> repositories = found.getItems();
        if (repositories != null) {
            for (Repository repository : repositories) {
                if (rows.getChildCount() == MOST || repository.getStargazersCount() == 0) break;
                rows.addView(row(repository));
            }
        }
        box.setVisibility(rows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    @NonNull
    private View row(@NonNull Repository repository) {
        View row = LayoutInflater.from(rows.getContext()).inflate(R.layout.layout_item_starred, rows, false);
        ((TextView) row.findViewById(R.id.tv_repo_name)).setText(repository.getName());
        ((TextView) row.findViewById(R.id.tv_star_num)).setText(
                String.format(Locale.ENGLISH, "%d", repository.getStargazersCount()));
        ImageView dot = row.findViewById(R.id.language_color);
        if (StringUtils.isBlank(repository.getLanguage())) {
            dot.setVisibility(View.INVISIBLE);
        } else {
            dot.setImageTintList(ColorStateList.valueOf(LanguageColorsHelper.INSTANCE
                    .getColor(row.getContext(), repository.getLanguage())));
        }
        row.setOnClickListener(v -> RepositoryActivity.show(v.getContext(),
                repository.getOwner().getLogin(), repository.getName()));
        return row;
    }
}
