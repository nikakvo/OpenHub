package com.thirtydegreesray.openhub.util;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.filter.TrendingSince;
import com.thirtydegreesray.openhub.mvp.model.User;

import java.util.ArrayList;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/** The repositories on github.com/trending: there is no API for them, only the page. */
public final class TrendingPage {

    private TrendingPage() {
    }

    /**
     * @throws IllegalStateException when the page has rows but none can be read (GitHub changed it)
     */
    @NonNull
    public static ArrayList<Repository> read(@NonNull String page, @NonNull TrendingSince since) {
        Elements rows = Jsoup.parse(page, AppConfig.GITHUB_BASE_URL).getElementsByClass("Box-row");
        ArrayList<Repository> repositories = new ArrayList<>();
        for (Element row : rows) {
            TrendingParser.Item item = TrendingParser.parse(row);
            if (item != null) repositories.add(repository(item, since));
        }
        if (!rows.isEmpty() && repositories.isEmpty()) throw new IllegalStateException("Trending page not readable");
        return repositories;
    }

    @NonNull
    private static Repository repository(@NonNull TrendingParser.Item item, @NonNull TrendingSince since) {
        Repository repository = new Repository();
        repository.setFullName(item.fullName);
        repository.setName(item.name);
        User owner = new User();
        owner.setLogin(item.owner);
        repository.setOwner(owner);
        repository.setDescription(item.description.replace("\n", ""));
        repository.setStargazersCount(item.stars);
        repository.setForksCount(item.forks);
        repository.setSinceStargazersCount(item.periodStars);
        repository.setLanguage(item.language);
        repository.setSince(since);
        return repository;
    }
}
