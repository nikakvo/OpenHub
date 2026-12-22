package com.thirtydegreesray.openhub.ui.fragment;

import android.net.Uri;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.MenuProvider;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.NotificationsService;
import com.thirtydegreesray.openhub.mvp.model.Notification;
import com.thirtydegreesray.openhub.mvp.model.NotificationSubject;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.request.MarkNotificationReadRequestModel;
import com.thirtydegreesray.openhub.ui.activity.ActionsActivity;
import com.thirtydegreesray.openhub.ui.activity.CommitDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.IssueDetailActivity;
import com.thirtydegreesray.openhub.ui.activity.PullRequestActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.adapter.NotificationsAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.ScreenPopupMenu;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.NotificationLinks;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/**
 * The inbox: unread, participating or all. A notification is shown as read or disappears only
 * after GitHub accepted it.
 */
public class NotificationsFragment extends PagedListFragment<Notification, NotificationsAdapter>
        implements NotificationsAdapter.NotificationAdapterListener {

    public enum NotificationsType {
        Unread, Participating, All
    }

    /** per_page of the request */
    private static final int PAGE_SIZE = 50;

    @AutoAccess NotificationsType type;
    /** Notifications that left this list at GitHub since its last page came. */
    @AutoAccess int left;
    /** What left the list moved the rest forward: so many pages earlier is the next one. */
    @AutoAccess int pagesBack;

    public static NotificationsFragment create(@NonNull NotificationsType type) {
        NotificationsFragment fragment = new NotificationsFragment();
        fragment.setArguments(BundleHelper.builder().put("type", type).build());
        return fragment;
    }

    @NonNull
    @Override
    protected NotificationsAdapter createAdapter() {
        NotificationsAdapter adapter = new NotificationsAdapter(requireContext(), this);
        adapter.setListener(this);
        return adapter;
    }

    @NonNull
    private static NotificationsService service() {
        return GitHubApi.service(NotificationsService.class);
    }

    // ---- list

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Notification>>> request(boolean forceNetwork, int page) {
        return service().getMyNotifications(forceNetwork, type != NotificationsType.Unread,
                type == NotificationsType.Participating, page == 1 ? 1 : Math.max(1, page - pagesBack));
    }

    @Override
    protected void beforeNextPage() {
        pagesBack += (left + PAGE_SIZE - 1) / PAGE_SIZE;
        left = 0;
    }

    @NonNull
    @Override
    protected ArrayList<Notification> prepare(int page, @NonNull ArrayList<Notification> rows) {
        if (page == 1) {
            left = 0;
            pagesBack = 0;
            return rows;
        }
        Set<String> listed = new HashSet<>();
        for (Notification notification : rows()) listed.add(notification.getId());
        ArrayList<Notification> more = new ArrayList<>();
        for (Notification notification : rows) if (listed.add(notification.getId())) more.add(notification);
        return more;
    }

    @Override
    protected void rowsShown() {
        if (getActivity() != null) getActivity().invalidateOptionsMenu();
    }

    private void changed() {
        adapter.group();
        adapter.notifyDataSetChanged();
        rowsShown();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_notifications_tip);
    }

    // ---- rows

    @Override
    public void onItemClick(int position, @NonNull View view) {
        Notification notification = adapter.notification(position);
        if (notification == null) {
            Repository repository = adapter.repository(position);
            RepositoryActivity.show(requireContext(), repository.getOwner().getLogin(), repository.getName());
            return;
        }
        open(notification);
        if (notification.isUnread()) markRead(notification);
    }

    /** Opens what the notification is about, in the app where possible. */
    private void open(@NonNull Notification notification) {
        NotificationSubject subject = notification.getSubject();
        String url = subject == null ? null : subject.getUrl();
        NotificationSubject.Type type = subject == null ? null : subject.getType();
        if (type == NotificationSubject.Type.Issue && url != null) {
            IssueDetailActivity.show(getActivity(), url);
        } else if (type == NotificationSubject.Type.Commit && url != null) {
            CommitDetailActivity.show(getActivity(), url);
        } else if (type == NotificationSubject.Type.PullRequest && url != null
                && PullRequestActivity.createIntent(requireContext(), url) != null) {
            startActivity(PullRequestActivity.createIntent(requireContext(), url));
        } else if (type == NotificationSubject.Type.CheckSuite) {
            Repository repository = notification.getRepository();
            ActionsActivity.show(requireActivity(), repository.getOwner().getLogin(), repository.getName(),
                    null, false);
        } else {
            AppOpener.launchUrl(requireContext(), Uri.parse(NotificationLinks.htmlUrl(notification)));
        }
    }

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        Notification notification = adapter.notification(position);
        if (notification == null) return super.onItemLongClick(position, view);
        PopupMenu menu = new ScreenPopupMenu(requireContext(), view, Gravity.NO_GRAVITY, R.attr.popup_menu_theme, 0);
        if (notification.isUnread()) menu.getMenu().add(0, 1, 0, R.string.notification_mark_read);
        menu.getMenu().add(0, 2, 1, R.string.notification_mark_done);
        menu.getMenu().add(0, 3, 2, R.string.notification_unsubscribe);
        menu.getMenu().add(0, 4, 3, R.string.open_in_browser);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    markRead(notification);
                    break;
                case 2:
                    markDone(notification);
                    break;
                case 3:
                    unsubscribe(notification);
                    break;
                default:
                    AppOpener.openInCustomTabsOrBrowser(requireContext(), NotificationLinks.htmlUrl(notification));
            }
            return true;
        });
        menu.show();
        return true;
    }

    private void read(@NonNull Notification notification) {
        if (!notification.isUnread()) return;
        notification.setUnread(false);
        if (type == NotificationsType.Unread) left++;
    }

    private void markRead(@NonNull Notification notification) {
        perform(() -> {
            GitHubApi.call(service().markNotificationAsRead(notification.getId()));
            return true;
        }, done -> {
            read(notification);
            changed();
        });
    }

    private void markDone(@NonNull Notification notification) {
        perform(() -> {
            GitHubApi.call(service().markNotificationAsDone(notification.getId()));
            return true;
        }, done -> {
            if (type == NotificationsType.Unread) {
                remove(notification);
                return;
            }
            // GitHub keeps what is done in these lists, as read: the row would come back
            read(notification);
            changed();
            showInfoToast(getString(R.string.notification_done));
        });
    }

    /** Like github.com: unsubscribing also marks the thread as done. */
    private void unsubscribe(@NonNull Notification notification) {
        perform(() -> {
            GitHubApi.call(service().unsubscribeThread(notification.getId()));
            GitHubApi.call(service().markNotificationAsDone(notification.getId()));
            return true;
        }, done -> {
            if (type == NotificationsType.Unread) {
                remove(notification);
            } else {
                read(notification);
                changed();
            }
            showInfoToast(getString(R.string.notification_unsubscribed));
        });
    }

    private void remove(@NonNull Notification notification) {
        // one that was read has left the unread list already
        if (notification.isUnread()) left++;
        rows().removeIf(row -> row.getId().equals(notification.getId()));
        changed();
    }

    @Override
    public void onRepoMarkAsReadClicked(@NonNull Repository repository) {
        perform(() -> {
            GitHubApi.call(service().markRepoNotificationsAsRead(MarkNotificationReadRequestModel.newInstance(),
                    repository.getOwner().getLogin(), repository.getName()));
            return true;
        }, done -> {
            for (Notification notification : rows()) {
                if (notification.getRepository().getId() == repository.getId()) read(notification);
            }
            changed();
        });
    }

    private void markAllRead() {
        perform(() -> {
            GitHubApi.call(service().markAllNotificationsAsRead(MarkNotificationReadRequestModel.newInstance()));
            return true;
        }, done -> {
            for (Notification notification : rows()) read(notification);
            setMore(false); // nothing unread is left behind the last page
            changed();
        });
    }

    private boolean hasUnread() {
        for (Notification notification : rows()) if (notification.isUnread()) return true;
        return false;
    }

    @Nullable
    @Override
    protected MenuProvider menuProvider() {
        if (type != NotificationsType.Unread) return null;
        return new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                if (hasUnread()) inflater.inflate(R.menu.menu_notifications, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() != R.id.action_mark_all_as_read) return false;
                markAllRead();
                return true;
            }
        };
    }
}
