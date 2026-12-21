package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.Contributions;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GraphQl;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * The contribution graph on a profile (layout_contributions.xml): the last 12 months or a year,
 * with GitHub's total; a tap on a square tells its day. Hidden until GitHub answers.
 */
public final class ContributionsBox {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.ENGLISH);

    private final View box;
    private final TextView title;
    private final TextView period;
    private final View content;
    private final InnerHorizontalScrollView scroll;
    private final ContributionGraphView graph;
    private final TextView day;
    private final List<Integer> years = new ArrayList<>();
    @Nullable private String login;
    @Nullable private Integer year;
    @Nullable private Disposable loading;

    public ContributionsBox(@NonNull View box) {
        this.box = box;
        title = box.findViewById(R.id.contributions_title);
        period = box.findViewById(R.id.contributions_period);
        content = box.findViewById(R.id.contributions_content);
        scroll = box.findViewById(R.id.contributions_scroll);
        graph = box.findViewById(R.id.contributions_graph);
        day = box.findViewById(R.id.contributions_day);
        TextView legend = box.findViewById(R.id.contributions_legend);
        legend.setText(legend(box.getContext()));
        period.setOnClickListener(v -> choosePeriod());
        title.setOnClickListener(v -> {
            if (content.getVisibility() != View.VISIBLE) load(); // the error text: try again
        });
    }

    /** Loads the graph of a user once; {@link #reload()} asks again. */
    public void show(@NonNull String login) {
        if (login.equals(this.login)) return;
        this.login = login;
        load();
    }

    public void reload() {
        if (login != null) load();
    }

    public void dispose() {
        if (loading != null) loading.dispose();
    }

    private void load() {
        dispose();
        final String user = login;
        final Integer asked = year;
        loading = Single.fromCallable(() -> java.util.Optional.ofNullable(
                        Contributions.parse(GraphQl.run(Contributions.QUERY, Contributions.variables(user, asked)))))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    if (answer.isPresent()) show(answer.get());
                    else box.setVisibility(View.GONE);
                }, this::showError);
    }

    private void show(@NonNull Contributions contributions) {
        Context context = box.getContext();
        years.clear();
        years.addAll(contributions.years);
        title.setText(context.getResources().getQuantityString(R.plurals.contributions_total,
                contributions.total, contributions.total));
        period.setText(period(year));
        period.setVisibility(View.VISIBLE);
        day.setText(R.string.contributions_tap);
        content.setVisibility(View.VISIBLE);
        box.setVisibility(View.VISIBLE);
        graph.setContentDescription(title.getText() + ", " + period.getText());
        graph.show(contributions, selected -> day.setText(selected.count == 0
                ? context.getString(R.string.contributions_day_none, DAY.format(selected.date))
                : context.getResources().getQuantityString(R.plurals.contributions_day,
                selected.count, selected.count, DAY.format(selected.date))));
        // the newest weeks first; a chosen year from its beginning
        final boolean end = year == null;
        scroll.post(() -> scroll.scrollTo(end ? graph.getWidth() : 0, 0));
    }

    private void showError(@NonNull Throwable error) {
        title.setText(box.getContext().getString(R.string.contributions_failed, ErrorTexts.of(error)));
        content.setVisibility(View.GONE);
        // another year was asked: the way back stays
        period.setVisibility(years.isEmpty() ? View.GONE : View.VISIBLE);
        period.setText(period(year));
        box.setVisibility(View.VISIBLE);
    }

    @NonNull
    private String period(@Nullable Integer year) {
        return year == null ? box.getContext().getString(R.string.contributions_last_year) : String.valueOf(year);
    }

    private void choosePeriod() {
        PopupMenu popup = new ScreenPopupMenu(box.getContext(), period, Gravity.END, R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 0, 0, period(null));
        for (Integer item : years) popup.getMenu().add(0, item, 0, period(item));
        popup.setOnMenuItemClickListener(item -> {
            year = item.getItemId() == 0 ? null : Integer.valueOf(item.getItemId());
            load();
            return true;
        });
        popup.show();
    }

    /** "Less ■■■■■ More" in the colors of the squares. */
    @NonNull
    private static CharSequence legend(@NonNull Context context) {
        SpannableStringBuilder text = new SpannableStringBuilder(context.getString(R.string.contributions_less));
        text.append(' ');
        for (int color : ContributionGraphView.colors()) {
            int start = text.length();
            text.append('\u25A0');
            text.setSpan(new ForegroundColorSpan(color), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text.append(' ').append(context.getString(R.string.contributions_more));
    }
}
