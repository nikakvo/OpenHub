package com.thirtydegreesray.openhub.ui.fragment.base;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.state.DataAutoAccess;

import java.util.ArrayList;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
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
    /** GitHub has more pages. */
    private boolean more;
    /** Rows of the last answer, and of all pages since the user asked for more. */
    private int added;
    private int gained;
    private int extraPages;
    /** False while the first page is asked for: its rows are not GitHub's answer of now yet. */
    private boolean settled;
    /** The first load was started (a page of a pager waits until it is shown). */
    private boolean started;
    /** The rows on the screen belong to something else (another folder, another search). */
    private boolean replaced;
    @Nullable private Disposable loading;
    private final CompositeDisposable actions = new CompositeDisposable();

    /** Rows and pages outlive a rotation, so the list stays where it was. */
    public static final class Kept extends ViewModel {
        @Nullable private ArrayList<?> items;
        private int lastPage;
        private boolean more;
    }

    /** Rows a load should bring, or the list might not even fill the screen. */
    private static final int MIN_ROWS = 10;
    private static final int MAX_EXTRA_PAGES = 20;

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
        more = kept.more;
        kept.items = null;
        settled = true;
        started = true;
        restorePages(lastPage);
        adapter.setData(visible(items));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        Kept kept = new ViewModelProvider(this).get(Kept.class);
        // nothing found so far, but pages left: it starts again
        kept.items = settled && items != null && !(items.isEmpty() && more) ? items : null;
        kept.lastPage = lastPage;
        kept.more = more;
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        setLoadMoreEnable(paged());
        setAutoJudgeCanLoadMoreEnable(false); // GitHub says itself whether there are more pages
        setCanLoadMore(more);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (items != null) {
            showRows();
        }
        loadWhenShown();
    }

    @Override
    public void onFragmentShowed() {
        super.onFragmentShowed();
        loadWhenShown();
    }

    /** Whether the list was asked for at all (a page of a pager waits until it is shown). */
    protected boolean started() {
        return started && getView() != null;
    }

    private void loadWhenShown() {
        if (started || getView() == null || !ready() || isPagerFragment() && !isFragmentShowed()) return;
        started = true;
        resetPages();
        begin(1, false);
    }

    /** What is listed has changed (another branch, another search): load it from the start. */
    protected void restart() {
        started = false;
        settled = false; // the old rows must not come back after a rotation
        replaced = true;
        loadWhenShown();
    }

    @Override
    protected void onReLoadData() {
        begin(1, true);
    }

    @Override
    protected void onLoadMore(int page) {
        super.onLoadMore(page);
        begin(page, false);
    }

    /** The first page again from GitHub, e.g. after a change that adds rows elsewhere. */
    protected void reload() {
        resetPages();
        begin(1, true);
    }

    private void begin(int page, boolean reload) {
        gained = 0;
        extraPages = 0;
        load(page, reload);
    }

    private void load(int page, boolean reload) {
        if (loading != null) loading.dispose();
        showLoading();
        if (page == 1) {
            settled = false;
            beforeFirstPage();
        } else {
            beforeNextPage();
        }
        loading = Loads.of(forceNetwork -> request(forceNetwork, page), page == 1 && !reload && keepsAnswers())
                .subscribe(answer -> show(page, answer), error -> failed(page, error), () -> loaded(page));
    }

    private void show(int page, @NonNull Response<ArrayList<T>> answer) {
        ArrayList<T> got = answer.body() == null ? new ArrayList<>() : answer.body();
        ArrayList<T> rows = prepare(page, got);
        if (page == 1 || items == null) items = new ArrayList<>(rows);
        else items.addAll(rows);
        added = rows.size();
        lastPage = page;
        setMore(paged() && hasMore(answer));
        adapter.setData(visible(items));
        if (replaced) recyclerView.scrollToPosition(0);
        replaced = false;
        // nothing for this list on GitHub's first pages: not "empty" while there are more
        if (!items.isEmpty() || !more) showRows();
    }

    private void showRows() {
        hideLoading();
        postNotifyDataSetChanged();
        rowsShown();
    }

    /** A page that gave hardly any row (the rest is not for this list): the next one at once. */
    private void loaded(int page) {
        settled = true;
        gained += added;
        if (more && gained < MIN_ROWS && extraPages < MAX_EXTRA_PAGES) {
            extraPages++;
            restorePages(page + 1);
            load(page + 1, false);
        } else if (items.isEmpty() && more) {
            showRows(); // enough pages read for nothing
        }
    }

    /** Whether there is a page after this answer: GitHub says so in its Link header. */
    protected boolean hasMore(@NonNull Response<ArrayList<T>> answer) {
        return Loads.hasNextPage(answer);
    }

    protected void setMore(boolean more) {
        this.more = more;
        setCanLoadMore(more);
    }

    /** The rows of a page that belong into the list; a page may also bring rows of its own. */
    @NonNull
    protected ArrayList<T> prepare(int page, @NonNull ArrayList<T> rows) {
        return rows;
    }

    /** The rows to draw, e.g. only the ones that match a text. */
    @NonNull
    protected ArrayList<T> visible(@NonNull ArrayList<T> items) {
        return items;
    }

    /** What {@link #visible} gives is another list now. */
    protected void visibleChanged() {
        if (items == null) return;
        adapter.setData(visible(items));
        postNotifyDataSetChanged();
    }

    /** False when the request always goes to GitHub: there is no kept answer to show first. */
    protected boolean keepsAnswers() {
        return true;
    }

    /** Before the first page is asked for, also when it is asked for again. */
    protected void beforeFirstPage() {
    }

    /** Before a further page is asked for. */
    protected void beforeNextPage() {
    }

    /** The rows on the screen are other ones now. */
    protected void rowsShown() {
    }

    private void failed(int page, @NonNull Throwable error) {
        hideLoading();
        settled = true;
        if (page > 1) pageFailed();
        if (items != null && !items.isEmpty() && !replaced) {
            showErrorToast(ErrorTexts.of(error));
            return;
        }
        replaced = false;
        items = null;
        adapter.setData(new ArrayList<>());
        adapter.notifyDataSetChanged();
        showFailure(error);
    }

    /** The first load failed and there is nothing to show. A 404 is an empty list. */
    protected void showFailure(@NonNull Throwable error) {
        if (!(error instanceof HttpPageNoFoundError)) {
            showLoadError(ErrorTexts.of(error));
            return;
        }
        setMore(false);
        items = new ArrayList<>(prepare(1, new ArrayList<>()));
        adapter.setData(items);
        showRows();
    }

    /** The rows on the screen; changes are followed by a notify call of the adapter. */
    @NonNull
    protected ArrayList<T> rows() {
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
        perform(work, done, error -> { });
    }

    /** @param failed runs after the message, e.g. to give a text back that was not saved */
    protected <R> void perform(@NonNull Callable<R> work, @NonNull Consumer<R> done,
                               @NonNull Consumer<Throwable> failed) {
        refreshLayout.setRefreshing(true);
        actions.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> {
                    if (refreshLayout != null) refreshLayout.setRefreshing(false);
                })
                .subscribe(done, error -> {
                    showErrorToast(ErrorTexts.of(error));
                    failed.accept(error);
                }));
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
