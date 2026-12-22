package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.MyTrendingLanguage;
import com.thirtydegreesray.openhub.mvp.model.TrendingLanguage;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** The languages of the Trending screen: the user's own choice, or the ones it comes with. */
public final class TrendingLanguages {

    private static final String ALL = "all";
    private static final String UNKNOWN = "unknown";

    private TrendingLanguages() {
    }

    /** The chosen languages in their order. */
    @NonNull
    public static ArrayList<TrendingLanguage> chosen(@NonNull Context context, @NonNull AppDatabase database) {
        List<MyTrendingLanguage> own = database.myTrendingLanguageDao().loadAll();
        ArrayList<TrendingLanguage> languages;
        if (StringUtils.isBlankList(own)) {
            languages = fixed(context);
            languages.addAll(JSONUtils.jsonToArrayList(context.getString(R.string.trending_languages),
                    TrendingLanguage.class));
        } else {
            languages = TrendingLanguage.generateFromDB(own);
        }
        int order = 0;
        for (TrendingLanguage language : languages) {
            language.setOrder(++order);
            String slug = language.getSlug();
            if (slug.contains("?")) language.setSlug(slug.substring(0, slug.indexOf('?')));
            if (ALL.equals(slug)) language.setName(context.getString(R.string.all_languages));
            if (UNKNOWN.equals(slug)) language.setName(context.getString(R.string.unknown_languages));
        }
        return languages;
    }

    /** The same for the menu of Trending: GitHub's address for all languages has no name. */
    @NonNull
    public static ArrayList<TrendingLanguage> forMenu(@NonNull Context context, @NonNull AppDatabase database) {
        ArrayList<TrendingLanguage> languages = chosen(context, database);
        for (TrendingLanguage language : languages) if (ALL.equals(language.getSlug())) language.setSlug("");
        return languages;
    }

    /** Every language GitHub offers on github.com/trending; fails when the page looks different. */
    @NonNull
    public static ArrayList<TrendingLanguage> read(@NonNull Context context, @NonNull String page) {
        ArrayList<TrendingLanguage> languages = fixed(context);
        int before = languages.size();
        Element menu = Jsoup.parse(page, AppConfig.GITHUB_BASE_URL).getElementById("select-menu-language");
        if (menu != null) {
            for (Element item : menu.select("a.select-menu-item")) {
                String slug = item.attr("href");
                slug = slug.substring(slug.lastIndexOf('/') + 1);
                if (slug.contains("?")) slug = slug.substring(0, slug.indexOf('?'));
                Element name = item.select("span").first();
                String text = name == null ? "" : name.text().trim();
                if (!slug.isEmpty() && !text.isEmpty() && !UNKNOWN.equals(slug)) {
                    languages.add(new TrendingLanguage(text, slug));
                }
            }
        }
        if (languages.size() == before) {
            throw new IllegalStateException(context.getString(R.string.github_page_parse_error,
                    context.getString(R.string.trending)));
        }
        return languages;
    }

    public static void save(@NonNull AppDatabase database, @NonNull List<TrendingLanguage> languages) {
        ArrayList<MyTrendingLanguage> own = new ArrayList<>();
        for (TrendingLanguage language : languages) {
            own.add(TrendingLanguage.generateDB(language, own.size() + 1));
        }
        database.myTrendingLanguageDao().replaceAll(own);
    }

    @NonNull
    private static ArrayList<TrendingLanguage> fixed(@NonNull Context context) {
        ArrayList<TrendingLanguage> languages = new ArrayList<>();
        languages.add(new TrendingLanguage(context.getString(R.string.all_languages), ALL));
        languages.add(new TrendingLanguage(context.getString(R.string.unknown_languages), UNKNOWN));
        return languages;
    }
}
