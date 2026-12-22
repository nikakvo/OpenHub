package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.CollaboratorService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.OhEditText;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenPopupMenu;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.Collaborators;
import com.thirtydegreesray.openhub.util.EdgeToEdge;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GraphQl;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * People with access to a repository and the invitations nobody answered yet, like
 * github.com/owner/repo/settings/access (admins): invite, cancel, remove; in an
 * organization's repository also the role. After a change the list is read again.
 */
public class CollaboratorsActivity extends BaseActivity {

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                      boolean organization) {
        return new Intent(context, CollaboratorsActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo).put("organization", organization).build());
    }

    private static final int PER_PAGE = 100;
    private static final int MAX_PAGES = 10;
    private static final int MENU_REFRESH = 1;
    private static final int MENU_BROWSER = 2;

    @AutoAccess String owner;
    @AutoAccess String repo;
    /** Only the repositories of organizations have roles. */
    @AutoAccess boolean organization;

    private LinearLayout list;
    private ProgressBar loader;

    private final CompositeDisposable disposables = new CompositeDisposable();

    private static final class Answer {
        List<Collaborators.Person> people;
        final List<JsonObject> invitations = new ArrayList<>();
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_collaborators;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.collaborators), owner + "/" + repo);
        PullRefresh.wrap(findViewById(R.id.people_scroll), this::reload).follow(loader);
        reload();
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        super.onDestroy();
    }

    @NonNull
    private CollaboratorService service() {
        return GitHubApi.service(CollaboratorService.class);
    }

    // ---------------------------------------------------------------------------------
    // List
    // ---------------------------------------------------------------------------------

    private void reload() {
        loader.setVisibility(View.VISIBLE);
        disposables.add(Single.fromCallable(this::load)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    loader.setVisibility(View.GONE);
                    show(answer);
                }, error -> {
                    loader.setVisibility(View.GONE);
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    @NonNull
    private Answer load() throws IOException {
        Answer answer = new Answer();
        answer.people = people();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonArray items = GitHubApi.call(service().getInvitations(owner, repo, PER_PAGE, page));
            if (items == null) break;
            for (JsonElement item : items) answer.invitations.add(item.getAsJsonObject());
            if (items.size() < PER_PAGE) break;
        }
        return answer;
    }

    /** GitHub may refuse the REST list to a sign-in that may read the same over GraphQL. */
    @NonNull
    private List<Collaborators.Person> people() throws IOException {
        try {
            List<Collaborators.Person> people = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES; page++) {
                List<Collaborators.Person> part = Collaborators.parse(
                        GitHubApi.call(service().getCollaborators(owner, repo, PER_PAGE, page)));
                people.addAll(part);
                if (part.size() < PER_PAGE) break;
            }
            return people;
        } catch (GitHubApi.ApiException refused) {
            if (refused.code != 403 && refused.code != 404) throw refused;
            try {
                return peopleFromGraph(refused);
            } catch (GitHubApi.ApiException again) {
                throw refused;
            }
        }
    }

    @NonNull
    private List<Collaborators.Person> peopleFromGraph(@NonNull GitHubApi.ApiException refused) throws IOException {
        List<Collaborators.Person> people = new ArrayList<>();
        String after = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonObject found = Json.obj(GraphQl.run(Collaborators.QUERY,
                    GraphQl.vars("owner", owner, "repo", repo, "after", after)), "repository.collaborators");
            if (found == null) throw refused;
            people.addAll(Collaborators.parseGraph(found));
            if (!Json.bool(found, "pageInfo.hasNextPage")) break;
            after = Json.str(found, "pageInfo.endCursor");
        }
        return people;
    }

    private void show(@NonNull Answer answer) {
        list.removeAllViews();
        section(R.string.collaborators_people);
        for (Collaborators.Person person : answer.people) {
            boolean isOwner = person.login.equalsIgnoreCase(owner);
            String role = isOwner ? getString(R.string.collaborators_owner) : roleName(person.role);
            View row = row(isMe(person.login) ? getString(R.string.collaborators_you, person.login) : person.login,
                    role, person.avatarUrl);
            row.setOnClickListener(v -> showPersonActions(v, person, isOwner));
        }
        if (answer.invitations.isEmpty()) return;
        section(R.string.collaborators_waiting);
        for (JsonObject invitation : answer.invitations) {
            String login = Json.str(invitation, "invitee.login");
            String detail = getString(R.string.collaborators_invited_on,
                    roleName(Collaborators.role(Json.str(invitation, "permissions"))),
                    when(Json.date(invitation, "created_at")));
            if (Json.bool(invitation, "expired")) detail += ", " + getString(R.string.collaborators_expired);
            row(login, detail, Json.str(invitation, "invitee.avatar_url"))
                    .setOnClickListener(v -> showInvitationActions(v, invitation, login));
        }
    }

    private void section(@StringRes int title) {
        TextView view = (TextView) LayoutInflater.from(this).inflate(R.layout.layout_setting_section, list, false);
        view.setText(title);
        list.addView(view);
    }

    @NonNull
    private View row(@NonNull String name, @NonNull String detail, @NonNull String avatarUrl) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_item_collaborator, list, false);
        ((TextView) row.findViewById(R.id.person_name)).setText(name);
        ((TextView) row.findViewById(R.id.person_detail)).setText(detail);
        GlideApp.with(this).load(avatarUrl).onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into((ImageView) row.findViewById(R.id.person_avatar));
        list.addView(row);
        return row;
    }

    private static boolean isMe(@NonNull String login) {
        return AppData.INSTANCE.getLoggedUser() != null
                && login.equalsIgnoreCase(AppData.INSTANCE.getLoggedUser().getLogin());
    }

    @NonNull
    private String roleName(@NonNull String role) {
        int index = Collaborators.index(role);
        return index < 0 ? role : getResources().getStringArray(R.array.collaborator_roles)[index];
    }

    @NonNull
    private String when(Date date) {
        return date == null ? "-" : StringUtils.getNewsTimeStr(this, date);
    }

    // ---------------------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------------------

    private void showPersonActions(@NonNull View anchor, @NonNull Collaborators.Person person, boolean isOwner) {
        PopupMenu popup = new ScreenPopupMenu(this, anchor, Gravity.NO_GRAVITY, R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 1, 0, R.string.collaborators_open_profile);
        if (!isOwner) {
            boolean me = isMe(person.login);
            // an admin who lowers the own role could not raise it again
            if (organization && !me) popup.getMenu().add(0, 2, 1, R.string.collaborators_role);
            popup.getMenu().add(0, 3, 2, me ? R.string.collaborators_leave : R.string.collaborators_remove);
        }
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) ProfileActivity.show(this, person.login);
            else if (item.getItemId() == 2) chooseRole(person);
            else confirmRemove(person.login);
            return true;
        });
        popup.show();
    }

    private void chooseRole(@NonNull Collaborators.Person person) {
        int current = Collaborators.index(person.role);
        new ScreenDialog.Builder(this)
                .setTitle(person.login)
                .setSingleChoiceItems(R.array.collaborator_roles, current, (dialog, which) -> {
                    dialog.dismiss();
                    if (which != current) setRole(person.login, which);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Sets the role, then reads the list: the toast tells GitHub's real state. */
    private void setRole(@NonNull String login, int role) {
        work(() -> {
            GitHubApi.call(service().invite(owner, repo, login, permission(role)));
            for (Collaborators.Person person : people()) {
                if (person.login.equalsIgnoreCase(login)) return person.role;
            }
            return "";
        }, now -> {
            if (now.equals(Collaborators.ROLES[role])) {
                showSuccessToast(getString(R.string.collaborators_role_set, login, roleName(now)));
            } else {
                showWarningToast(getString(R.string.collaborators_role_not_changed));
            }
            reload();
        });
    }

    @NonNull
    private Map<String, Object> permission(int role) {
        Map<String, Object> body = new HashMap<>();
        if (organization) body.put("permission", Collaborators.permission(role));
        return body;
    }

    private void confirmRemove(@NonNull String login) {
        boolean me = isMe(login);
        String name = owner + "/" + repo;
        new ScreenDialog.Builder(this)
                .setTitle(me ? R.string.collaborators_leave : R.string.collaborators_remove)
                .setMessage(me ? getString(R.string.collaborators_leave_message, name)
                        : getString(R.string.collaborators_remove_message, login, name))
                .setPositiveButton(me ? R.string.collaborators_leave : R.string.collaborators_remove,
                        (d, w) -> remove(login, me))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void remove(@NonNull String login, boolean me) {
        work(() -> {
            GitHubApi.call(service().remove(owner, repo, login));
            if (me) return true; // the list is no longer ours to read
            for (Collaborators.Person person : people()) {
                if (person.login.equalsIgnoreCase(login)) return false;
            }
            return true;
        }, gone -> {
            if (gone) showSuccessToast(getString(R.string.collaborators_removed, login));
            else showWarningToast(getString(R.string.collaborators_still_there, login));
            if (me) finish();
            else reload();
        });
    }

    private void showInvitationActions(@NonNull View anchor, @NonNull JsonObject invitation, @NonNull String login) {
        PopupMenu popup = new ScreenPopupMenu(this, anchor, Gravity.NO_GRAVITY, R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 1, 0, R.string.collaborators_open_profile);
        popup.getMenu().add(0, 2, 1, R.string.collaborators_copy_link);
        popup.getMenu().add(0, 3, 2, R.string.collaborators_cancel_invitation);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                ProfileActivity.show(this, login);
            } else if (item.getItemId() == 2) {
                AppUtils.copyToClipboard(this, Json.str(invitation, "html_url"));
                showSuccessToast(getString(R.string.collaborators_link_copied));
            } else {
                new ScreenDialog.Builder(this)
                        .setTitle(R.string.collaborators_cancel_invitation)
                        .setMessage(getString(R.string.collaborators_cancel_message, login))
                        .setPositiveButton(R.string.collaborators_cancel_invitation,
                                (d, w) -> cancelInvitation(Json.lng(invitation, "id")))
                        .setNegativeButton(R.string.close, null)
                        .show();
            }
            return true;
        });
        popup.show();
    }

    private void cancelInvitation(long id) {
        work(() -> {
            GitHubApi.call(service().cancelInvitation(owner, repo, id));
            return true;
        }, done -> {
            showSuccessToast(getString(R.string.collaborators_canceled));
            reload();
        });
    }

    // ---------------------------------------------------------------------------------
    // Invite
    // ---------------------------------------------------------------------------------

    private void showInvite() {
        AlertDialog.Builder builder = new ScreenDialog.Builder(this);
        Context ctx = builder.getContext();
        int pad = Math.round(24 * getResources().getDisplayMetrics().density); // where the title starts
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText loginEdit = new OhEditText(ctx);
        loginEdit.setHint(R.string.collaborators_login_hint);
        loginEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        loginEdit.setSingleLine(true);
        // the line of the field is drawn a little inside of it
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wide.leftMargin = -loginEdit.getPaddingLeft();
        wide.rightMargin = -loginEdit.getPaddingRight();
        box.addView(loginEdit, wide);

        // Write, like GitHub gives a collaborator of a personal repository
        final int[] role = {Collaborators.index("write")};
        if (organization) {
            Button roleBn = new Button(ctx);
            roleBn.setAllCaps(false);
            roleBn.setText(roleName(Collaborators.ROLES[role[0]]));
            com.thirtydegreesray.openhub.util.ButtonStyles.tonal(roleBn);
            roleBn.setOnClickListener(v -> new ScreenDialog.Builder(this)
                    .setTitle(R.string.collaborators_role)
                    .setSingleChoiceItems(R.array.collaborator_roles, role[0], (choice, which) -> {
                        choice.dismiss();
                        role[0] = which;
                        roleBn.setText(roleName(Collaborators.ROLES[which]));
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = pad / 2;
            box.addView(roleBn, params);
        }

        TextView note = new TextView(ctx);
        note.setText(organization ? R.string.collaborators_invite_note_org : R.string.collaborators_invite_note);
        note.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_small));
        note.setPadding(0, pad / 2, 0, 0);
        box.addView(note);

        AlertDialog dialog = builder.setTitle(R.string.collaborators_invite_title)
                .setView(box)
                .setPositiveButton(R.string.collaborators_invite, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String login = Collaborators.login(loginEdit.getText().toString());
            if (login == null) loginEdit.setError(getString(R.string.collaborators_not_a_login));
            else invite(login, role[0], dialog, loginEdit);
        }));
        if (dialog.getWindow() != null) EdgeToEdge.dialogAboveKeyboard(dialog.getWindow());
        dialog.show();
    }

    /** The dialog stays with its text until GitHub accepted. */
    private void invite(@NonNull String login, int role, @NonNull AlertDialog dialog, @NonNull EditText loginEdit) {
        work(() -> {
            try {
                return GitHubApi.call(service().invite(owner, repo, login, permission(role))) == null ? 204 : 201;
            } catch (GitHubApi.ApiException e) {
                if (e.code == 404) return 404;
                throw e;
            }
        }, code -> {
            if (code == 404) {
                loginEdit.setError(getString(R.string.collaborators_no_user, login));
                return;
            }
            dialog.dismiss();
            showSuccessToast(getString(code == 201 ? R.string.collaborators_invited
                    : R.string.collaborators_already, login));
            reload();
        });
    }

    // ---------------------------------------------------------------------------------

    /** A change behind the progress dialog. */
    private <T> void work(@NonNull Callable<T> task, @NonNull Consumer<T> onSuccess) {
        showProgressDialog(getString(R.string.please_wait));
        disposables.add(Single.fromCallable(task)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    dismissProgressDialog();
                    onSuccess.accept(result);
                }, error -> {
                    dismissProgressDialog();
                    showErrorToast(ErrorTexts.of(error));
                    reload();
                }));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_REFRESH, 0, R.string.refresh);
        menu.add(0, MENU_BROWSER, 1, R.string.open_in_browser);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            reload();
            return true;
        } else if (item.getItemId() == MENU_BROWSER) {
            AppOpener.openInCustomTabsOrBrowser(this,
                    "https://github.com/" + owner + "/" + repo + "/settings/access");
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        list = root.findViewById(R.id.people_list);
        loader = root.findViewById(R.id.loader);
        FloatingActionButton inviteBn = root.findViewById(R.id.invite_bn);
        inviteBn.setOnClickListener(v -> showInvite());
    }
}
