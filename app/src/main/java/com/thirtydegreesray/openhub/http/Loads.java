package com.thirtydegreesray.openhub.http;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.http.error.HttpError;
import com.thirtydegreesray.openhub.http.error.HttpErrorCode;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.http.error.UnauthorizedError;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;

import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.ObservableEmitter;
import io.reactivex.rxjava3.schedulers.Schedulers;
import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * What a screen shows from GitHub: the answer kept on the phone at once (when wanted and there
 * is one), then GitHub's answer of now. Only good answers come out; anything else is an error.
 */
public final class Loads {

    public interface Request<T> {
        /** @param forceNetwork false: an answer kept on the phone is enough */
        @NonNull
        Observable<Response<T>> with(boolean forceNetwork);
    }

    private Loads() {
    }

    /** Works in the background, answers on the main thread, once or twice. */
    @NonNull
    public static <T> Observable<Response<T>> of(@NonNull Request<T> request, boolean keptFirst) {
        boolean first = keptFirst && PrefUtils.isCacheFirstEnable();
        return Observable.<Response<T>>create(emitter -> run(emitter, request, first))
                .subscribeOn(Schedulers.io())
                // true: the kept answer is shown before a failure that comes right behind it
                .observeOn(AndroidSchedulers.mainThread(), true);
    }

    private static <T> void run(@NonNull ObservableEmitter<Response<T>> emitter, @NonNull Request<T> request,
                                boolean keptFirst) {
        try {
            if (keptFirst) {
                Response<T> answer = answer(request, false);
                boolean kept = answer.raw().networkResponse() == null;
                if (!kept || !NetHelper.INSTANCE.getNetEnabled()) {
                    emitter.onNext(good(answer));
                    emitter.onComplete();
                    return;
                }
                if (answer.isSuccessful()) emitter.onNext(answer);
            }
            emitter.onNext(good(answer(request, true)));
            emitter.onComplete();
        } catch (Exception e) {
            emitter.tryOnError(e); // nobody listens any more when the screen is closed
        }
    }

    @NonNull
    private static <T> Response<T> answer(@NonNull Request<T> request, boolean forceNetwork) throws Exception {
        try {
            return request.with(forceNetwork).blockingFirst();
        } catch (RuntimeException e) {
            if (e.getClass() == RuntimeException.class && e.getCause() instanceof Exception) {
                throw (Exception) e.getCause(); // RxJava wrapped it
            }
            throw e;
        }
    }

    @NonNull
    private static <T> Response<T> good(@NonNull Response<T> answer) throws Exception {
        if (answer.isSuccessful()) return answer;
        switch (answer.code()) {
            case 401: throw new UnauthorizedError();
            case 404: throw new HttpPageNoFoundError();
            case 504: throw new HttpError(HttpErrorCode.NO_CACHE_AND_NETWORK);
            default: throw new GitHubApi.ApiException(answer.code(), GitHubApi.errorMessage(answer));
        }
    }

    /** The text of a page or a file, read in the background. */
    @NonNull
    public static Observable<Response<String>> text(@NonNull Observable<Response<ResponseBody>> request) {
        return request.map(answer -> answer.isSuccessful() && answer.body() != null
                ? Response.success(answer.body().string(), answer.raw())
                : Response.<String>error(answer.errorBody(), answer.raw()));
    }

    /** The list some work gives, as an answer: for lists that are no single request. */
    @NonNull
    public static <T> Observable<Response<T>> answer(@NonNull Callable<T> work) {
        return Observable.fromCallable(() -> Response.success(work.call()));
    }

    /** Whether GitHub has a page after this one (its Link header says so). */
    public static boolean hasNextPage(@NonNull Response<?> answer) {
        String link = answer.headers().get("Link");
        return link != null && link.contains("rel=\"next\"");
    }
}
