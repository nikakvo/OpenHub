package com.thirtydegreesray.openhub.util;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;

import java.io.File;

/**
 * Everything of GitHub that is kept only to be faster or to be read offline: pages, pictures,
 * web pages and unpacked artifacts. Emptied by Settings (Clear cache) and by a log out, because
 * it holds private repositories too. The database and the settings are not part of it.
 */
public final class PageCaches {

    private PageCaches() {
    }

    /** Pictures in memory and the web views' own cache (cacheDir/WebView). Main thread only. */
    public static void clearInMemory(@NonNull Context context) {
        Glide.get(context).clearMemory();
        WebViewCache.clear(context);
    }

    /** The files: never on the main thread. */
    public static void clearFiles(@NonNull Context context) {
        AppRetrofit.INSTANCE.clearCache();
        Glide.get(context).clearDiskCache();
        ArtifactFiles.deleteTree(new File(context.getCacheDir(), "artifacts"));
    }
}
