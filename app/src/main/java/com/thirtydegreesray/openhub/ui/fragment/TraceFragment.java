package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.LocalRepo;
import com.thirtydegreesray.openhub.dao.LocalUser;
import com.thirtydegreesray.openhub.dao.Trace;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.TraceExt;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.adapter.TraceAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.StickyHeaderDecoration;
import com.thirtydegreesray.openhub.ui.fragment.base.LocalListFragment;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.LocalChanges;

import java.util.ArrayList;
import java.util.List;

/** The repositories and users opened before, by day. */
public class TraceFragment extends LocalListFragment<TraceExt, TraceAdapter> {

    public static TraceFragment create() {
        return new TraceFragment();
    }

    @NonNull
    @Override
    protected TraceAdapter createAdapter() {
        return new TraceAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected List<TraceExt> read(@NonNull AppDatabase database, int offset, int limit) {
        List<TraceExt> rows = new ArrayList<>();
        for (Trace stored : database.traceDao().page(offset, limit)) {
            TraceExt row = TraceExt.generate(stored);
            if ("user".equals(row.getType())) {
                LocalUser user = database.localUserDao().load(row.getUserId());
                if (user != null) row.setUser(User.generateFromLocalUser(user));
                rows.add(user == null ? null : row);
            } else {
                LocalRepo repo = row.getRepoId() == null ? null : database.localRepoDao().load(row.getRepoId());
                if (repo != null) row.setRepository(Repository.generateFromLocalRepo(repo));
                rows.add(repo == null ? null : row);
            }
        }
        return rows;
    }

    @Override
    protected void delete(@NonNull AppDatabase database, @NonNull TraceExt row) {
        database.traceDao().deleteById(row.getId());
    }

    @Override
    protected void insert(@NonNull AppDatabase database, @NonNull TraceExt row) {
        database.traceDao().insert(row);
    }

    @Override
    protected int removedText() {
        return R.string.trace_deleted;
    }

    @Override
    protected long changeStamp() {
        // opened on another screen: read again without a pull
        return LocalChanges.historyStamp();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_trace);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        recyclerView.addItemDecoration(new StickyHeaderDecoration(adapter));
    }

    @Override
    protected void rowsShown() {
        if (getActivity() != null) getActivity().invalidateOptionsMenu();
    }

    @Nullable
    @Override
    protected MenuProvider menuProvider() {
        return new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.menu_trace, menu);
            }

            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                MenuItem clear = menu.findItem(R.id.action_clear_trace);
                if (clear != null) clear.setVisible(adapter != null && adapter.getItemCount() > 0);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() != R.id.action_clear_trace) return false;
                new ScreenDialog.Builder(requireContext())
                        .setTitle(R.string.trace_clear_title)
                        .setMessage(R.string.trace_clear_message)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.trace_clear_all, (d, w) -> clearAll())
                        .show();
                return true;
            }
        };
    }

    private void clearAll() {
        AppDatabase database = database();
        perform(() -> {
            database.runInTransaction(() -> {
                database.traceDao().deleteAll();
                database.localRepoDao().deleteUnused();
                database.localUserDao().deleteUnused();
            });
            return true;
        }, done -> {
            showSuccessToast(getString(R.string.trace_cleared));
            reload();
        });
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        TraceExt row = adapter.getData().get(position);
        if ("user".equals(row.getType())) {
            ProfileActivity.show(getActivity(), view.findViewById(R.id.avatar), row.getUser().getLogin(),
                    row.getUser().getAvatarUrl());
        } else {
            RepositoryActivity.show(getActivity(), row.getRepository().getOwner().getLogin(),
                    row.getRepository().getName());
        }
    }
}
