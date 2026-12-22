package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.mvp.model.ReleaseAsset;

import java.util.List;

/** The files of a release, as shown in lists: how many, their downloads, the download itself. */
public final class ReleaseFiles {

    private ReleaseFiles() {
    }

    /** "3 files, 1204 downloads"; a draft has no downloads yet. */
    @NonNull
    public static String summary(@NonNull Context context, @NonNull Release release) {
        List<ReleaseAsset> files = release.getAssets();
        if (files == null || files.isEmpty()) return "";
        String count = context.getResources().getQuantityString(R.plurals.release_file_count,
                files.size(), files.size());
        return release.isDraft() ? count : count + ", " + downloads(context, total(files));
    }

    /** "6.2 MB · 128 downloads". */
    @NonNull
    public static String meta(@NonNull Context context, @NonNull Release release, @NonNull ReleaseAsset file) {
        String size = StringUtils.getSizeString(file.getSize());
        return release.isDraft() ? size : size + " · " + downloads(context, file.getDownloadCount());
    }

    @NonNull
    private static String downloads(@NonNull Context context, int count) {
        return context.getResources().getQuantityString(R.plurals.release_downloads, count, count);
    }

    static int total(@NonNull List<ReleaseAsset> files) {
        int total = 0;
        for (ReleaseAsset file : files) total += file.getDownloadCount();
        return total;
    }

    /** A draft's files are not public yet; the API address serves them with the token. */
    public static void download(@NonNull Context context, @NonNull Release release, @NonNull ReleaseAsset file) {
        String url = release.isDraft() && !StringUtils.isBlank(file.getApiUrl())
                ? file.getApiUrl() : file.getDownloadUrl();
        AppOpener.startDownload(context, url, file.getName(), file.getDigest());
    }
}
