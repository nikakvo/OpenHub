

package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.Issue;
import com.thirtydegreesray.openhub.mvp.model.Label;
import com.thirtydegreesray.openhub.mvp.model.Milestone;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.AttachFlow;
import com.thirtydegreesray.openhub.ui.widget.ChooseLabelsDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.Attachments;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.IssueTemplates;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.RequestBody;


/**
 * Created by ThirtyDegreesRay on 2017/10/13 17:37:35
 */

public class EditIssueActivity extends BaseActivity<IBaseContract.Presenter>
        implements ChooseLabelsDialog.ChooseLabelsListener {

    TextInputEditText titleEdit;
    TextInputLayout titleLayout;
    TextInputEditText commentEdit;
    TextInputLayout commentLayout;
    TextView labelsText;
    LinearLayout editLabelsLay;
    TextView assigneesText;
    TextView milestoneText;
    View metaSection;
    private final io.reactivex.rxjava3.disposables.CompositeDisposable disposables =
            new io.reactivex.rxjava3.disposables.CompositeDisposable();

    public static void showForAdd(@NonNull Activity activity, @NonNull String userId,
                                  @NonNull String repoName, int requestCode) {
        Intent intent = new Intent(activity, EditIssueActivity.class);
        intent.putExtras(BundleHelper.builder().put("addMode", true).put("userId", userId)
                .put("repoName", repoName).build());
        activity.startActivityForResult(intent, requestCode);
    }

    public static void showForEdit(@NonNull Activity activity, @NonNull Issue issue, int requestCode) {
        Intent intent = new Intent(activity, EditIssueActivity.class);
        intent.putExtras(BundleHelper.builder().put("addMode", false).put("issue", issue).build());
        activity.startActivityForResult(intent, requestCode);
    }

    private final int MARKDOWN_EDITOR_REQUEST_CODE= 100;
    private final AttachFlow attachFlow = new AttachFlow(this, markdown -> {
        Attachments.Insertion insertion = Attachments.insert(commentEdit.getText().toString(),
                commentEdit.getSelectionStart(), commentEdit.getSelectionEnd(), markdown);
        commentEdit.setText(insertion.text);
        commentEdit.setSelection(Math.min(insertion.cursor, commentEdit.length()));
        commentEdit.requestFocus();
    });
    @AutoAccess String userId;
    @AutoAccess String repoName;
    /** What is being written; the texts come from the fields when it is sent. */
    @AutoAccess Issue issue = new Issue();
    @AutoAccess boolean addMode;
    /** the user may set labels, assignees and the milestone (triage, write or admin) */
    @AutoAccess boolean canEditMeta;

    @AutoAccess String titleEditStr;
    @AutoAccess String commentEditStr;


    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected int getContentView() {
        return R.layout.activity_edit_issue;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_confirm, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if(item.getItemId() == R.id.action_commit){
            if(checkForCommit())
                send(titleEdit.getText().toString(), commentEdit.getText().toString());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(addMode ? getString(R.string.create_issue) : getString(R.string.edit_issue));
        titleEdit.setText(issue.getTitle());
        commentEdit.setText(issue.getBody());
        titleEdit.setSelection(titleEdit.length());
        commentEdit.setSelection(commentEdit.length());
        attachFlow.setRepository(repoOwner(), repo(), attachWebUrl());
        findViewById(R.id.attach_bn).setVisibility(attachFlow.isAvailable() ? View.VISIBLE : View.GONE);

        boolean isOwner = AppData.INSTANCE.getLoggedUser().getLogin().equals(repoOwner());
        if (isOwner) canEditMeta = true;
        updateMeta();
        // collaborators with triage or write access may set them too
        background(() -> GitHubApi.call(GitHubApi.service(IssueService.class)
                .getRepoJson(repoOwner(), repo())), repo -> {
            boolean can = Json.bool(repo, "permissions.admin") || Json.bool(repo, "permissions.maintain")
                    || Json.bool(repo, "permissions.push") || Json.bool(repo, "permissions.triage");
            if (can != canEditMeta) {
                canEditMeta = can;
                updateMeta();
            }
        }, false);

        boolean empty = StringUtils.isBlank(issue.getTitle()) && StringUtils.isBlank(issue.getBody());
        if (addMode && savedInstanceState == null && empty) loadTemplates();
    }

    /** The page on github.com where files can be attached by hand. */
    private String attachWebUrl() {
        if (!addMode && issue != null
                && !StringUtils.isBlank(issue.getHtmlUrl())) {
            return issue.getHtmlUrl();
        }
        return "https://github.com/" + repoOwner() + "/" + repo() + "/issues/new";
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        attachFlow.dispose();
        super.onDestroy();
    }

    private void updateMeta() {
        metaSection.setVisibility(canEditMeta ? View.VISIBLE : View.GONE);
        setLabelsText();
        setAssigneesText();
        setMilestoneText();
    }

    private void setAssigneesText() {
        StringBuilder text = new StringBuilder();
        if (issue.getAssignees() != null) {
            for (User user : issue.getAssignees()) {
                if (text.length() > 0) text.append(", ");
                text.append(user.getLogin());
            }
        }
        assigneesText.setText(text);
    }

    private void setMilestoneText() {
        Milestone milestone = issue.getMilestone();
        milestoneText.setText(milestone == null ? "" : milestone.getTitle());
    }

    // ---------------------------------------------------------------------------------
    // Assignees and milestone
    // ---------------------------------------------------------------------------------

    private void pickAssignees() {
        background(() -> GitHubApi.call(GitHubApi.service(IssueService.class)
                .getAssignees(repoOwner(), repo())), array -> {
            List<String> logins = new ArrayList<>();
            List<String> avatars = new ArrayList<>();
            for (JsonElement element : array) {
                logins.add(Json.str(element.getAsJsonObject(), "login"));
                avatars.add(Json.str(element.getAsJsonObject(), "avatar_url"));
            }
            if (logins.isEmpty()) {
                showInfoToast(getString(R.string.issue_assignees_empty));
                return;
            }
            boolean[] checked = new boolean[logins.size()];
            ArrayList<User> current = issue.getAssignees();
            for (int i = 0; i < logins.size(); i++) {
                if (current == null) break;
                for (User user : current) if (logins.get(i).equalsIgnoreCase(user.getLogin())) checked[i] = true;
            }
            new ScreenDialog.Builder(this)
                    .setTitle(R.string.issue_assignees)
                    .setMultiChoiceItems(logins.toArray(new CharSequence[0]), checked,
                            (d, which, isChecked) -> checked[which] = isChecked)
                    .setPositiveButton(R.string.ok, (d, w) -> {
                        ArrayList<User> chosen = new ArrayList<>();
                        for (int i = 0; i < logins.size(); i++) {
                            if (!checked[i]) continue;
                            User user = new User();
                            user.setLogin(logins.get(i));
                            user.setAvatarUrl(avatars.get(i));
                            chosen.add(user);
                        }
                        if (chosen.size() > 10) {
                            showWarningToast(getString(R.string.issue_assignees_max));
                            return;
                        }
                        issue.setAssignees(chosen);
                        setAssigneesText();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }, true);
    }

    private void pickMilestone() {
        background(() -> GitHubApi.call(GitHubApi.service(IssueService.class)
                .getOpenMilestones(repoOwner(), repo())), array -> {
            List<JsonObject> milestones = new ArrayList<>();
            for (JsonElement element : array) milestones.add(element.getAsJsonObject());
            if (milestones.isEmpty()) {
                showInfoToast(getString(R.string.issue_milestone_empty));
                return;
            }
            CharSequence[] items = new CharSequence[milestones.size() + 1];
            items[0] = getString(R.string.issue_milestone_none);
            Milestone current = issue.getMilestone();
            int selected = 0;
            for (int i = 0; i < milestones.size(); i++) {
                JsonObject m = milestones.get(i);
                items[i + 1] = Json.str(m, "title");
                if (current != null && current.getNumber() == Json.integer(m, "number")) selected = i + 1;
            }
            new ScreenDialog.Builder(this)
                    .setTitle(R.string.issue_milestone)
                    .setSingleChoiceItems(items, selected, (d, which) -> {
                        if (which == 0) {
                            issue.setMilestone(null);
                        } else {
                            JsonObject m = milestones.get(which - 1);
                            Milestone milestone = new Milestone();
                            milestone.setNumber(Json.integer(m, "number"));
                            milestone.setTitle(Json.str(m, "title"));
                            issue.setMilestone(milestone);
                        }
                        setMilestoneText();
                        d.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }, true);
    }

    // ---------------------------------------------------------------------------------
    // Templates
    // ---------------------------------------------------------------------------------

    private void loadTemplates() {
        String owner = repoOwner();
        String repo = repo();
        background(() -> IssueTemplates.load(owner, repo), templates -> {
            if (templates.isEmpty() || isFinishing()) return;
            CharSequence[] items = new CharSequence[templates.size() + 1];
            int secondary = secondaryTextColor();
            for (int i = 0; i < templates.size(); i++) {
                IssueTemplates.Template t = templates.get(i);
                android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(t.name);
                if (!t.about.isEmpty()) {
                    int start = text.length();
                    text.append('\n').append(t.about);
                    text.setSpan(new android.text.style.RelativeSizeSpan(0.85f), start, text.length(), 0);
                    text.setSpan(new android.text.style.ForegroundColorSpan(secondary), start, text.length(), 0);
                }
                items[i] = text;
            }
            items[templates.size()] = getString(R.string.issue_template_blank);
            new ScreenDialog.Builder(this)
                    .setTitle(R.string.issue_template_choose)
                    .setItems(items, (d, which) -> {
                        if (which < templates.size()) applyTemplate(templates.get(which));
                    })
                    .setNegativeButton(R.string.issue_template_blank, null)
                    .show();
        }, false);
    }

    private void applyTemplate(@NonNull IssueTemplates.Template template) {
        if (!template.title.isEmpty()) {
            titleEdit.setText(template.title);
            titleEdit.setSelection(titleEdit.length());
        }
        commentEdit.setText(template.body);
        if (!canEditMeta) return;
        if (!template.assignees.isEmpty()) {
            ArrayList<User> users = new ArrayList<>();
            for (String login : template.assignees) {
                User user = new User();
                user.setLogin(login);
                users.add(user);
            }
            issue.setAssignees(users);
            setAssigneesText();
        }
        if (template.labels.isEmpty()) return;
        // the labels' colors and ids come from the repository
        background(() -> GitHubApi.call(GitHubApi.service(IssueService.class)
                .getAllLabels(repoOwner(), repo())), array -> {
            ArrayList<Label> labels = new ArrayList<>();
            for (String name : template.labels) {
                for (JsonElement element : array) {
                    JsonObject l = element.getAsJsonObject();
                    if (!name.equalsIgnoreCase(Json.str(l, "name"))) continue;
                    Label label = new Label();
                    label.setId(l.get("id").getAsLong());
                    label.setName(Json.str(l, "name"));
                    label.setColor(Json.str(l, "color"));
                    labels.add(label);
                }
            }
            issue.setLabels(labels);
            setLabelsText();
        }, false);
    }

    private int secondaryTextColor() {
        android.content.res.TypedArray array = obtainStyledAttributes(new int[]{android.R.attr.textColorSecondary});
        int color = array.getColor(0, 0xFF8B949E);
        array.recycle();
        return color;
    }

    private <T> void background(@NonNull java.util.concurrent.Callable<T> work,
                                @NonNull io.reactivex.rxjava3.functions.Consumer<T> onSuccess, boolean withProgress) {
        if (withProgress) showProgressDialog(getString(R.string.please_wait));
        disposables.add(io.reactivex.rxjava3.core.Single.fromCallable(work)
                .subscribeOn(io.reactivex.rxjava3.schedulers.Schedulers.io())
                .observeOn(io.reactivex.rxjava3.android.schedulers.AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    if (withProgress) dismissProgressDialog();
                    onSuccess.accept(result);
                }, error -> {
                    if (withProgress) {
                        dismissProgressDialog();
                        showErrorToast(ErrorTexts.of(error));
                    }
                }));
    }

    /** Labels and assignees by name, the milestone by number; null removes it. */
    private void send(@NonNull String title, @NonNull String comment) {
        issue.setTitle(title);
        issue.setBody(comment);
        JsonObject json = new JsonObject();
        json.addProperty("title", title);
        json.addProperty("body", comment);
        if (canEditMeta) {
            JsonArray labels = new JsonArray();
            if (issue.getLabels() != null) for (Label label : issue.getLabels()) labels.add(label.getName());
            json.add("labels", labels);
            JsonArray assignees = new JsonArray();
            if (issue.getAssignees() != null) for (User user : issue.getAssignees()) assignees.add(user.getLogin());
            json.add("assignees", assignees);
            if (issue.getMilestone() != null) json.addProperty("milestone", issue.getMilestone().getNumber());
            else if (!addMode) json.add("milestone", JsonNull.INSTANCE);
        }
        RequestBody body = RequestBody.create(new GsonBuilder().serializeNulls().create().toJson(json),
                MediaType.get("application/json; charset=utf-8"));
        IssueService service = GitHubApi.service(IssueService.class);
        background(() -> GitHubApi.call(addMode ? service.createIssueJson(repoOwner(), repo(), body)
                : service.editIssueJson(repoOwner(), repo(), issue.getNumber(), body)), this::saved, true);
    }

    @NonNull
    private String repoOwner() {
        return addMode ? userId : issue.getRepoAuthorName();
    }

    @NonNull
    private String repo() {
        return addMode ? repoName : issue.getRepoName();
    }

    /** The labels of the repository; the ones the issue has can always be chosen, or saving loses them. */
    private void pickLabels() {
        background(() -> GitHubApi.call(GitHubApi.service(IssueService.class)
                .getRepoLabels(true, repoOwner(), repo(), 100, 1)), labels -> {
            ArrayList<Label> chosen = issue.getLabels() == null ? new ArrayList<>() : issue.getLabels();
            for (Label label : chosen) if (!labels.contains(label)) labels.add(label);
            for (Label label : labels) label.setSelect(chosen.contains(label));
            new ChooseLabelsDialog(this, labels, this).show();
        }, true);
    }

    private void saved(@NonNull Issue issue) {
        showSuccessToast(addMode ? getString(R.string.create_issue_success) :
                getString(R.string.edit_issue_success));
        Intent data = new Intent();
        data.putExtra("issue", issue);
        setResult(RESULT_OK, data);
        finish();
    }

    public void onViewClicked(View view) {
        int viewId = view.getId();
        if (viewId == R.id.markdown_editor_bn) {
            MarkdownEditorActivity.show(getActivity(), R.string.edit,
                    MARKDOWN_EDITOR_REQUEST_CODE, commentEdit.getText().toString(), null,
                    repoOwner(), repo(), attachWebUrl());
        } else if (viewId == R.id.attach_bn) {
            attachFlow.start();
        } else if (viewId == R.id.edit_labels) {
            pickLabels();
        } else if (viewId == R.id.edit_assignees) {
            pickAssignees();
        } else if (viewId == R.id.edit_milestone) {
            pickMilestone();
        }
    }

    private boolean checkForCommit(){
        if(StringUtils.isBlank(titleEdit.getText().toString())){
            titleLayout.setError(getString(R.string.issue_title_null_tip));
            return false;
        }else {
            titleLayout.setErrorEnabled(false);
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(resultCode != RESULT_OK) return;
        if(requestCode == MARKDOWN_EDITOR_REQUEST_CODE){
            String text = data.getStringExtra("text");
            commentEdit.setText(text);
            commentEdit.requestFocus();
            commentEdit.setSelection(text.length());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        titleEditStr = titleEdit.getText().toString();
        commentEditStr = commentEdit.getText().toString();
    }

    private void setLabelsText(){
        labelsText.setText(ViewUtils.getLabelsSpan(getActivity(), issue.getLabels()));
    }

    @Override
    public void onChooseLabelsComplete(@NonNull ArrayList<Label> labels) {
        issue.setLabels(labels);
        setLabelsText();
    }

    @Override
    public void onShowManageLabels() {
        LabelManageActivity.show(getActivity(), repoOwner(), repo());
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        titleEdit = root.findViewById(R.id.title_edit);
        titleLayout = root.findViewById(R.id.title_layout);
        commentEdit = root.findViewById(R.id.comment_edit);
        commentLayout = root.findViewById(R.id.comment_layout);
        labelsText = root.findViewById(R.id.labels_text);
        editLabelsLay = root.findViewById(R.id.edit_labels);
        ViewUtils.setOnClick(root, R.id.markdown_editor_bn, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.attach_bn, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.edit_labels, v -> onViewClicked(v));
        assigneesText = root.findViewById(R.id.assignees_text);
        milestoneText = root.findViewById(R.id.milestone_text);
        metaSection = root.findViewById(R.id.meta_section);
        ViewUtils.setOnClick(root, R.id.edit_assignees, v -> onViewClicked(v));
        ViewUtils.setOnClick(root, R.id.edit_milestone, v -> onViewClicked(v));
    }
}
