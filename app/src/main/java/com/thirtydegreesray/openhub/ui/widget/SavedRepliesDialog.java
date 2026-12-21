package com.thirtydegreesray.openhub.ui.widget;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.Attachments;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.SavedReplies;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * The saved replies: first the ones on this phone, then the ones of the GitHub account. In a
 * comment a tap puts the text in and a long press edits; in Settings a tap edits.
 */
public final class SavedRepliesDialog {

    private final Context context;
    /** The comment being written; null in Settings. */
    @Nullable private final EditText target;
    private final Runnable changed;
    private final Adapter adapter = new Adapter();
    private List<SavedReplies.Reply> gitHub = new ArrayList<>();
    /** What is said under the GitHub title instead of replies. */
    private String gitHubStatus;
    private AlertDialog dialog;
    @Nullable private Disposable loading;

    private SavedRepliesDialog(@NonNull Context context, @Nullable EditText target, @NonNull Runnable changed) {
        this.context = screen(context);
        this.target = target;
        this.changed = changed;
        gitHubStatus = context.getString(R.string.saved_replies_loading);
    }

    /**
     * The screen behind a context. The comment box of a pull request is itself a dialog: a
     * dialog built on its themed context would take the default dialog colors, not the app's.
     */
    @NonNull
    private static Context screen(@NonNull Context context) {
        Context current = context;
        for (int i = 0; i < 10; i++) {
            if (current instanceof Activity) return current;
            if (!(current instanceof ContextWrapper)) break;
            Context base = ((ContextWrapper) current).getBaseContext();
            if (base == null) break;
            current = base;
        }
        return context;
    }

    /** In a comment: the chosen reply goes to the cursor. */
    public static void pick(@NonNull Context context, @NonNull EditText target) {
        new SavedRepliesDialog(context, target, () -> { }).show();
    }

    /** In Settings. @param changed called after a reply was added, changed or deleted */
    public static void manage(@NonNull Context context, @NonNull Runnable changed) {
        new SavedRepliesDialog(context, null, changed).show();
    }

    private void show() {
        ListView list = new ListView(new ScreenDialog.Builder(context).getContext());
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            SavedReplies.Reply reply = adapter.reply(position);
            if (reply == null) return;
            if (target != null) insert(reply);
            else open(reply);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            SavedReplies.Reply reply = adapter.reply(position);
            if (reply == null) return false;
            open(reply);
            return true;
        });
        dialog = new ScreenDialog.Builder(context)
                .setTitle(R.string.saved_replies)
                .setView(list)
                .setPositiveButton(R.string.saved_replies_new, null)
                .setNegativeButton(R.string.close, null)
                .create();
        // New reply does not close the list
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> edit(null)));
        dialog.setOnDismissListener(d -> {
            if (loading != null) loading.dispose();
        });
        adapter.refresh();
        dialog.show();
        loading = Single.fromCallable(SavedReplies::fromGitHub)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(replies -> {
                    gitHub = replies;
                    gitHubStatus = context.getString(R.string.saved_replies_github_none);
                    adapter.refresh();
                }, error -> {
                    gitHubStatus = ErrorTexts.of(error);
                    adapter.refresh();
                });
    }

    private void insert(@NonNull SavedReplies.Reply reply) {
        dialog.dismiss();
        if (target == null) return;
        Attachments.Insertion insertion = SavedReplies.insert(target.getText().toString(),
                target.getSelectionStart(), target.getSelectionEnd(), reply.body);
        target.setText(insertion.text);
        target.setSelection(Math.min(insertion.cursor, target.length()));
        target.requestFocus();
    }

    /** One reply: edit or delete it; one of GitHub can only be read or copied to this phone. */
    private void open(@NonNull SavedReplies.Reply reply) {
        CharSequence[] items = reply.gitHub
                ? new CharSequence[]{context.getString(R.string.saved_replies_copy),
                context.getString(R.string.saved_replies_on_github)}
                : new CharSequence[]{context.getString(R.string.edit), context.getString(R.string.delete)};
        new ScreenDialog.Builder(context)
                .setTitle(reply.title)
                .setItems(items, (d, which) -> {
                    if (reply.gitHub) {
                        if (which == 0) {
                            SavedReplies.save(context, null, reply.title, reply.body);
                            changed();
                        } else {
                            AppOpener.openInCustomTabsOrBrowser(context, SavedReplies.GITHUB_PAGE);
                        }
                    } else if (which == 0) {
                        edit(reply);
                    } else {
                        confirmDelete(reply);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void edit(@Nullable SavedReplies.Reply reply) {
        new ComposeDialog.Builder(context)
                .title(context.getString(reply == null ? R.string.saved_replies_new : R.string.saved_replies_edit))
                .titleField(context.getString(R.string.saved_replies_title_hint), reply == null ? null : reply.title)
                .body(context.getString(R.string.saved_replies_body_hint), reply == null ? null : reply.body)
                .bodyRequired(true, null)
                .noSavedReplies()
                .positive(context.getString(R.string.save))
                .callback((choice, title, body) -> {
                    SavedReplies.save(context, reply == null ? null : reply.id, title, body);
                    changed();
                })
                .show();
    }

    private void confirmDelete(@NonNull SavedReplies.Reply reply) {
        new ScreenDialog.Builder(context)
                .setTitle(R.string.saved_replies_delete)
                .setMessage(reply.title)
                .setPositiveButton(R.string.delete, (d, which) -> {
                    SavedReplies.delete(context, reply.id);
                    changed();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void changed() {
        adapter.refresh();
        changed.run();
    }

    /** Two groups with a title; a group without replies has one line that says why. */
    private final class Adapter extends BaseAdapter {

        /** Replies, and texts for the group titles and the status lines. */
        private final List<Object> rows = new ArrayList<>();

        void refresh() {
            rows.clear();
            rows.add(new Title(context.getString(R.string.saved_replies_phone)));
            List<SavedReplies.Reply> phone = SavedReplies.load(context);
            if (phone.isEmpty()) rows.add(context.getString(R.string.saved_replies_phone_none));
            else rows.addAll(phone);
            rows.add(new Title(context.getString(R.string.saved_replies_github)));
            if (gitHub.isEmpty()) rows.add(gitHubStatus);
            else rows.addAll(gitHub);
            notifyDataSetChanged();
        }

        @Nullable
        SavedReplies.Reply reply(int position) {
            Object row = rows.get(position);
            return row instanceof SavedReplies.Reply ? (SavedReplies.Reply) row : null;
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int position) {
            return reply(position) != null;
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            View view = recycled != null ? recycled : LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.layout_item_saved_reply, parent, false);
            TextView group = view.findViewById(R.id.reply_group);
            TextView title = view.findViewById(R.id.reply_title);
            TextView body = view.findViewById(R.id.reply_body);
            Object row = rows.get(position);
            SavedReplies.Reply reply = reply(position);
            group.setVisibility(row instanceof Title ? View.VISIBLE : View.GONE);
            title.setVisibility(reply != null ? View.VISIBLE : View.GONE);
            body.setVisibility(row instanceof Title ? View.GONE : View.VISIBLE);
            if (row instanceof Title) {
                group.setText(((Title) row).text);
            } else if (reply != null) {
                title.setText(reply.title);
                body.setText(reply.body.trim().replaceAll("\\s+", " "));
            } else {
                body.setText(String.valueOf(row));
            }
            // a line that says why there is nothing is not cut
            body.setMaxLines(reply != null ? 2 : 6);
            return view;
        }
    }

    private static final class Title {
        final String text;

        Title(String text) {
            this.text = text;
        }
    }
}
