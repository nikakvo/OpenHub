package com.thirtydegreesray.openhub.ui.fragment;

import android.view.View;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.dao.AppDatabase;
import com.thirtydegreesray.openhub.dao.Bookmark;
import com.thirtydegreesray.openhub.dao.LocalRepo;
import com.thirtydegreesray.openhub.dao.LocalUser;
import com.thirtydegreesray.openhub.mvp.model.BookmarkExt;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.adapter.BookmarksAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.LocalListFragment;
import com.thirtydegreesray.openhub.util.LocalChanges;
import com.thirtydegreesray.openhub.util.PrefUtils;

import java.util.ArrayList;
import java.util.List;

/** Bookmarked repositories and users. */
public class BookmarksFragment extends LocalListFragment<BookmarkExt, BookmarksAdapter> {

    public static BookmarksFragment create() {
        return new BookmarksFragment();
    }

    @NonNull
    @Override
    protected BookmarksAdapter createAdapter() {
        return new BookmarksAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected List<BookmarkExt> read(@NonNull AppDatabase database, int offset, int limit) {
        List<BookmarkExt> rows = new ArrayList<>();
        for (Bookmark stored : database.bookmarkDao().page(offset, limit)) {
            BookmarkExt row = BookmarkExt.generate(stored);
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
    protected void delete(@NonNull AppDatabase database, @NonNull BookmarkExt row) {
        database.bookmarkDao().deleteById(row.getId());
    }

    @Override
    protected void insert(@NonNull AppDatabase database, @NonNull BookmarkExt row) {
        database.bookmarkDao().insert(row);
    }

    @Override
    protected int removedText() {
        return R.string.bookmark_removed;
    }

    @Override
    protected long changeStamp() {
        // bookmarked or no longer bookmarked on another screen: read again without a pull
        return LocalChanges.bookmarksStamp();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_bookmarks);
    }

    @Override
    protected void rowsShown() {
        if (adapter.getItemCount() == 0 || !PrefUtils.isBookmarksTipAble()) return;
        showOperationTip(R.string.bookmarks_tip);
        PrefUtils.set(PrefUtils.BOOKMARKS_TIP_ABLE, false);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        BookmarkExt row = adapter.getData().get(position);
        if ("user".equals(row.getType())) {
            ProfileActivity.show(getActivity(), view.findViewById(R.id.avatar), row.getUser().getLogin(),
                    row.getUser().getAvatarUrl());
        } else {
            RepositoryActivity.show(getActivity(), row.getRepository().getOwner().getLogin(),
                    row.getRepository().getName());
        }
    }
}
