package com.thirtydegreesray.openhub.ui.fragment.base;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.error.HttpError;
import com.thirtydegreesray.openhub.http.error.HttpErrorCode;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.http.error.UnauthorizedError;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.state.DataAutoAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.ObservableEmitter;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.functions.Function;
import io.reactivex.rxjava3.schedulers.Schedulers;
import retrofit2.Response;

/**
 * A list that comes from GitHub page by page. A screen only says which request gives a page
 * ({@link #request}) and which adapter draws it ({@link #createAdapter}); loading, the cached
 * first page, pull to refresh, more pages and errors are done here. No presenter, no Dagger.
 *
 * Fields with {@code @AutoAccess} are filled from the arguments and keep their last value when
 * the screen is rebuilt.
 */
public abstract class PagedListFragment<T, A extends BaseAdapter<?, T>>
        extends ListFragment<IBaseContract.Presenter, A> {

    /** What GitHub has sent so far; null before the first answer. */
    @Nullable private ArrayList<T> items;
    /** The last page that came. */
    private int lastPage = 1;
    /** False while the first page is asked for: its rows are not GitHub's answer of now yet. */
    private boolean settled;
    /** The first load was started (a page of a pager waits until it is shown). */
    private boolean started;
    @Nullable private Disposable loading;
    private final CompositeDisposable actions = new CompositeDisposable();

    /** Rows and pages outlive a rotation, so the list stays where it was. */
    public static final class Kept extends ViewModel {
        @Nullable private ArrayList<?> items;
        private int lastPage;
    }

    @NonNull
    protected abstract A createAdapter();

    /**
     * One page from GitHub.
     *
     * @param forceNetwork false: an answer kept on the phone is enough
     */
    @NonNull
    protected abstract Observable<Response<ArrayList<T>>> request(boolean forceNetwork, int page);

    /** False when GitHub sends everything at once. */
    protected boolean paged() {
        return true;
    }

    /** False while something needed for the request is still missing. */
    protected boolean ready() {
        return true;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.fragment_list;
    }

    @Override
    protected void setupFragmentComponent(AppComponent appComponent) {
        adapter = createAdapter();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // the arguments were read last: what this screen had changed wins over them
        DataAutoAccess.getData(this, savedInstanceState);
        restoreRows();
    }

    @SuppressWarnings("unchecked") // the same screen kept them
    private void restoreRows() {
        Kept kept = new ViewModelProvider(this).get(Kept.class);
        if (kept.items == null) return;
        items = (ArrayList<T>) kept.items;
        lastPage = kept.lastPage;
        kept.items = null;
        settled = true;
        started = true;
        restorePages(lastPage);
        adapter.setData(items);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        Kept kept = new ViewModelProvider(this).get(Kept.class);
        kept.items = settled ? items : null;
        kept.lastPage = lastPage;
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        setLoadMoreEnable(paged());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (items != null) {
            hideLoading();
            postNotifyDataSetChanged();
        }
        loadWhenShown();
    }

    @Override
    public void onFragmentShowed() {
        super.onFragmentShowed();
        loadWhenShown();
    }

    private void loadWhenShown() {
        if (started || getView() == null || !ready() || isPagerFragment() && !isFragmentShowed()) return;
        started = true;
        resetPages();
        load(1, false);
    }

    /** What is listed has changed (another branch, another search): load it from the start. */
    protected void restart() {
        started = false;
        settled = false; // the old rows must not come back after a rotation
        loadWhenShown();
    }

    @Override
    protected void onReLoadData() {
        load(1, true);
    }

    @Override
    protected void onLoadMore(int page) {
        super.onLoadMore(page);
        load(page, false);
    }

    private void load(int page, boolean reload) {
        if (loading != null) loading.dispose();
        showLoading();
        if (page == 1) settled = false;
        boolean cacheFirst = page == 1 && !reload && PrefUtils.isCacheFirstEnable();
        loading = Observable.<ArrayList<T>>create(emitter -> fetch(emitter, page, cacheFirst))
                .subscribeOn(Schedulers.io())
                // true: the kept rows are shown before a failure that comes right behind them
                .observeOn(AndroidSchedulers.mainThread(), true)
                .subscribe(rows -> show(page, rows), error -> failed(page, error), () -> settled = true);
    }

    /** In the background: a kept first page at once, then GitHub's answer of now. */
    private void fetch(@NonNull ObservableEmitter<ArrayList<T>> emitter, int page, boolean cacheFirst) {
        try {
            if (cacheFirst) {
                Response<ArrayList<T>> answer = answer(false, page);
                boolean kept = answer.raw().networkResponse() == null;
                if (!kept || !NetHelper.INSTANCE.getNetEnabled()) {
                    emitter.onNext(body(answer));
                    emitter.onComplete();
                    return;
                }
                if (answer.isSuccessful()) emitter.onNext(body(answer));
            }
            emitter.onNext(body(answer(true, page)));
            emitter.onComplete();
        } catch (Exception e) {
            emitter.tryOnError(e); // nobody listens any more when the screen is closed
        }
    }

    @NonNull
    private Response<ArrayList<T>> answer(boolean forceNetwork, int page) throws IOException {
        try {
            return request(forceNetwork, page).blockingFirst();
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException) throw (IOException) e.getCause();
            throw e;
        }
    }

    @NonNull
    private static <T> ArrayList<T> body(@NonNull Response<ArrayList<T>> answer) throws Exception {
        if (answer.isSuccessful()) {
            ArrayList<T> body = answer.body();
            return body == null ? new ArrayList<>() : body;
        }
        switch (answer.code()) {
            case 401: throw new UnauthorizedError();
            case 404: throw new HttpPageNoFoundError();
            case 504: throw new HttpError(HttpErrorCode.NO_CACHE_AND_NETWORK);
            default: throw new GitHubApi.ApiException(answer.code(), GitHubApi.errorMessage(answer));
        }
    }

    private void show(int page, @NonNull ArrayList<T> rows) {
        hideLoading();
        if (page > 1 && rows.isEmpty()) {
            setCanLoadMore(false);
            return;
        }
        if (page == 1 || items == null) items = new ArrayList<>(rows);
        else items.addAll(rows);
        lastPage = page;
        adapter.setData(items);
        postNotifyDataSetChanged();
    }

    private void failed(int page, @NonNull Throwable error) {
        hideLoading();
        settled = true;
        if (page > 1) pageFailed();
        if (items != null && !items.isEmpty()) showErrorToast(ErrorTexts.of(error));
        else showFailure(error);
    }

    /** The first load failed and there is nothing to show. A 404 is an empty list. */
    protected void showFailure(@NonNull Throwable error) {
        if (error instanceof HttpPageNoFoundError) show(1, new ArrayList<>());
        else showLoadError(ErrorTexts.of(error));
    }

    /** The rows on the screen; changes are followed by a notify call of the adapter. */
    @NonNull
    protected List<T> rows() {
        if (items == null) {
            items = new ArrayList<>();
            adapter.setData(items);
        }
        return items;
    }

    /**
     * Something the user does with a row. The list changes in {@code done}, that is only after
     * GitHub accepted it; otherwise GitHub's explanation is shown and the list stays.
     */
    protected <R> void perform(@NonNull Callable<R> work, @NonNull Consumer<R> done) {
        refreshLayout.setRefreshing(true);
        actions.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> {
                    if (refreshLayout != null) refreshLayout.setRefreshing(false);
                })
                .subscribe(done, error -> showErrorToast(ErrorTexts.of(error))));
    }

    /** The list inside another answer (a search result, a comparison). */
    @NonNull
    protected static <L, T> Observable<Response<ArrayList<T>>> listIn(@NonNull Observable<Response<L>> request,
                                                                      @NonNull Function<L, ArrayList<T>> list) {
        return request.map(answer -> answer.isSuccessful() && answer.body() != null
                ? Response.success(list.apply(answer.body()), answer.raw())
                : Response.error(answer.errorBody(), answer.raw()));
    }

    @Override
    public void onDestroy() {
        if (loading != null) loading.dispose();
        actions.clear();
        super.onDestroy();
    }
}
