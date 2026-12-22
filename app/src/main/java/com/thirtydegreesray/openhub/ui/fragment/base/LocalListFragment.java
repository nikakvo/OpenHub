package com.thirtydegreesray.openhub.ui.fragment.base;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.ItemTouchHelper;

import com.google.android.material.snackbar.Snackbar;
import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.ItemTouchHelperCallback;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.functions.Action;
import io.reactivex.rxjava3.schedulers.Schedulers;
import retrofit2.Response;

/**
 * A list kept on the phone (bookmarks, history), newest first. A row swiped away is gone from
 * the database at once and can be brought back while the message is shown.
 */
public abstract class LocalListFragment<T, A extends BaseAdapter<?, T>> extends PagedListFragment<T, A>
        implements ItemTouchHelperCallback.ItemGestureListener {

    private static final int PAGE_SIZE = 30;

    /** Rows of the database that were read so far; swiped ones are no longer among them. */
    @AutoAccess int read;
    /** Rows the last page had in the database, also the ones that cannot be shown. */
    private volatile int pageRows;

    /** Up to {@code limit} rows of the database, null in the place of one that cannot be shown. */
    @NonNull
    protected abstract List<T> read(@NonNull AppDatabase database, int offset, int limit);

    protected abstract void delete(@NonNull AppDatabase database, @NonNull T row);

    protected abstract void insert(@NonNull AppDatabase database, @NonNull T row);

    /** Said when a row was swiped away. */
    @StringRes
    protected abstract int removedText();

    @NonNull
    protected AppDatabase database() {
        return AppApplication.get().getDatabase();
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<T>>> request(boolean forceNetwork, int page) {
        int offset = page == 1 ? 0 : read;
        return Loads.answer(() -> {
            AppDatabase database = database();
            ArrayList<T> rows = new ArrayList<>();
            database.runInTransaction(() -> {
                List<T> found = read(database, offset, PAGE_SIZE);
                pageRows = found.size();
                for (T row : found) if (row != null) rows.add(row);
            });
            return rows;
        });
    }

    @NonNull
    @Override
    protected ArrayList<T> prepare(int page, @NonNull ArrayList<T> rows) {
        read = (page == 1 ? 0 : read) + pageRows;
        return rows;
    }

    @Override
    protected boolean hasMore(@NonNull Response<ArrayList<T>> answer) {
        return pageRows == PAGE_SIZE;
    }

    @Override
    protected boolean keepsAnswers() {
        return false;
    }

    @Override
    protected boolean usesNetwork() {
        return false;
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        new ItemTouchHelper(new ItemTouchHelperCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, this))
                .attachToRecyclerView(recyclerView);
    }

    @Override
    public boolean onItemMoved(int fromPosition, int toPosition) {
        return false;
    }

    @Override
    public void onItemSwiped(int position, int direction) {
        T row = rows().remove(position);
        read--;
        adapter.notifyItemRemoved(position);
        rowsShown();
        store(() -> delete(database(), row));
        Snackbar.make(recyclerView, removedText(), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> bringBack(position, row))
                .show();
    }

    private void bringBack(int position, @NonNull T row) {
        if (getView() == null) return;
        int place = Math.min(position, rows().size()); // the list may be another one by now
        rows().add(place, row);
        read++;
        adapter.notifyItemInserted(place);
        rowsShown();
        store(() -> insert(database(), row));
    }

    /** One after the other; what could not be stored is said and the list read again. */
    private void store(@NonNull Action work) {
        Completable.fromAction(work)
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> { }, error -> {
                    if (getView() == null) return;
                    showErrorToast(ErrorTexts.of(error));
                    reload();
                });
    }
}
