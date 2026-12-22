package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.CollaboratorService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.Collaborators;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/** Repositories the user is invited to work in: accept or decline. */
public class InvitationsActivity extends BaseActivity<IBaseContract.Presenter> {

    @NonNull
    public static Intent createIntent(@NonNull Context context) {
        return new Intent(context, InvitationsActivity.class);
    }

    private static final int PER_PAGE = 100;
    private static final int MAX_PAGES = 5;
    private static final int MENU_REFRESH = 1;

    private LinearLayout list;
    private TextView emptyText;
    private ProgressBar loader;

    private final CompositeDisposable disposables = new CompositeDisposable();

    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_collaborators;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.invitations));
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

    private void reload() {
        loader.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);
        disposables.add(Single.fromCallable(() -> {
                    List<JsonObject> all = new ArrayList<>();
                    for (int page = 1; page <= MAX_PAGES; page++) {
                        JsonArray items = GitHubApi.call(service().getMyInvitations(PER_PAGE, page));
                        if (items == null) break;
                        for (JsonElement item : items) all.add(item.getAsJsonObject());
                        if (items.size() < PER_PAGE) break;
                    }
                    return all;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(invitations -> {
                    loader.setVisibility(View.GONE);
                    list.removeAllViews();
                    for (JsonObject invitation : invitations) list.addView(row(invitation));
                    emptyText.setText(R.string.invitations_none);
                    emptyText.setVisibility(invitations.isEmpty() ? View.VISIBLE : View.GONE);
                }, error -> {
                    loader.setVisibility(View.GONE);
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    @NonNull
    private View row(@NonNull JsonObject invitation) {
        View row = LayoutInflater.from(this).inflate(R.layout.layout_item_collaborator, list, false);
        String name = Json.str(invitation, "repository.full_name");
        String inviter = Json.str(invitation, "inviter.login");
        String role = Collaborators.role(Json.str(invitation, "permissions"));
        int index = Collaborators.index(role);
        if (index >= 0) role = getResources().getStringArray(R.array.collaborator_roles)[index];
        Date date = Json.date(invitation, "created_at");
        ((TextView) row.findViewById(R.id.person_name)).setText(name);
        ((TextView) row.findViewById(R.id.person_detail)).setText(getString(R.string.invitations_from, inviter,
                date == null ? "-" : StringUtils.getNewsTimeStr(this, date), role));
        GlideApp.with(this).load(Json.str(invitation, "repository.owner.avatar_url"))
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into((ImageView) row.findViewById(R.id.person_avatar));
        row.setOnClickListener(v -> new ScreenDialog.Builder(this)
                .setTitle(name)
                .setMessage(getString(R.string.invitations_message, inviter))
                .setPositiveButton(R.string.invitations_accept, (d, w) -> answer(invitation, name, true))
                .setNegativeButton(R.string.invitations_decline, (d, w) -> answer(invitation, name, false))
                .setNeutralButton(R.string.close, null)
                .show());
        return row;
    }

    private void answer(@NonNull JsonObject invitation, @NonNull String name, boolean accept) {
        long id = Json.lng(invitation, "id");
        showProgressDialog(getString(R.string.please_wait));
        disposables.add(Single.fromCallable(() -> {
                    GitHubApi.call(accept ? service().accept(id) : service().decline(id));
                    return true;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(done -> {
                    dismissProgressDialog();
                    showSuccessToast(accept ? getString(R.string.invitations_accepted, name)
                            : getString(R.string.invitations_declined));
                    if (accept) {
                        RepositoryActivity.show(this, Json.str(invitation, "repository.owner.login"),
                                Json.str(invitation, "repository.name"));
                    }
                    reload();
                }, error -> {
                    dismissProgressDialog();
                    showErrorToast(ErrorTexts.of(error));
                    reload();
                }));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_REFRESH, 0, R.string.refresh);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            reload();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        list = root.findViewById(R.id.people_list);
        emptyText = root.findViewById(R.id.empty_text);
        loader = root.findViewById(R.id.loader);
        root.findViewById(R.id.invite_bn).setVisibility(View.GONE);
    }
}
