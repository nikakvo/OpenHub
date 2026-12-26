package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitDataService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoSettingsService;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.CommitDialog;
import com.thirtydegreesray.openhub.ui.widget.MarkdownWritePreview;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.ForkProposal;
import com.thirtydegreesray.openhub.util.RepoChanges;
import com.thirtydegreesray.openhub.util.RepoCommitter;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Creates or edits a text file in a repository and commits it, like "Add file /
 * Create new file" and the pencil on github.com. Changing the path renames or moves
 * the file in the same commit. Markdown files get Write / Preview.
 */
public class EditFileActivity extends BaseActivity {

    /** Files above this size are not edited on the phone. */
    private static final int MAX_EDIT_BYTES = 512 * 1024;
    /** Longer texts are not put into the saved state (Android limits its size). */
    private static final int MAX_SAVED_CHARS = 100_000;

    /** New file in {@code dir} ("" for the top folder). */
    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                      @NonNull String branch, @NonNull String dir) {
        return new Intent(context, EditFileActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo).put("branch", branch)
                .put("dir", dir).build());
    }

    /** Edit the existing file {@code path}. */
    @NonNull
    public static Intent editIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                    @NonNull String branch, @NonNull String path) {
        return new Intent(context, EditFileActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo).put("branch", branch)
                .put("path", path).build());
    }

    /**
     * Edit a file of a repository the user cannot write to: the change goes to a new branch of
     * his fork, and the next screen opens the pull request.
     */
    @NonNull
    public static Intent proposeIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                       @NonNull String branch, @NonNull String path) {
        return editIntent(context, owner, repo, branch, path).putExtra("propose", true);
    }

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess String branch;
    @AutoAccess boolean propose;
    /** the commit of the branch the text was read at (propose) */
    @AutoAccess String baseSha;
    /** the file's id as loaded: another one now means that somebody else changed it */
    @AutoAccess String blobSha;
    /** existing file, null for a new one */
    @AutoAccess String path;
    @AutoAccess String dir;
    /** hash and length of the content as loaded, to know whether anything changed */
    @AutoAccess int originalHash;
    @AutoAccess int originalLength;
    @AutoAccess boolean loaded;
    @AutoAccess boolean dirty;
    /** the repository's default branch, for "Start a pull request" when committing elsewhere */
    @AutoAccess String defaultBranch;

    private TextInputLayout pathLayout;
    private TextInputEditText pathEdit;
    private TextView branchText;
    private Button commitBn;
    private ProgressBar loader;
    private MarkdownWritePreview editor;
    private TextInputEditText contentEdit;

    private final CompositeDisposable disposables = new CompositeDisposable();
    private boolean committing;
    @Nullable private ForkProposal.Plan plan;
    /** Commit was tapped before the plan was there. */
    private boolean askAfterPlan;
    private boolean saidWhy;

    @Override
    protected int getContentView() {
        return R.layout.activity_edit_file;
    }

    private boolean isNew() {
        return path == null;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(isNew() ? R.string.file_new : R.string.file_edit), owner + "/" + repo);
        showBranch();
        if (propose) {
            commitBn.setText(R.string.propose_changes);
            loadPlan();
        } else if (defaultBranch == null) {
            loadDefaultBranch();
        }
        contentEdit.setTypeface(Typeface.MONOSPACE);
        contentEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        contentEdit.setHorizontallyScrolling(false);
        editor.setHint(getString(R.string.file_content_hint));
        if (savedInstanceState == null) {
            if (isNew()) {
                String prefix = StringUtils.isBlank(dir) ? "" : dir + "/";
                pathEdit.setText(prefix);
                pathEdit.setSelection(prefix.length());
                pathEdit.requestFocus();
                originalHash = 0;
                originalLength = 0;
                loaded = true;
            } else {
                pathEdit.setText(path);
            }
        }
        updatePreviewTabs();
        if (!loaded) loadContent();
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!loaded) return;
                pathLayout.setErrorEnabled(false);
                updatePreviewTabs();
                if (!dirty) {
                    dirty = true;
                    invalidateBack();
                }
            }
        };
        pathEdit.addTextChangedListener(watcher);
        contentEdit.addTextChangedListener(watcher);
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        if (editor != null) editor.dispose();
        super.onDestroy();
    }

    @NonNull
    private String pathText() {
        String text = pathEdit.getText() == null ? "" : pathEdit.getText().toString().trim();
        while (text.startsWith("/")) text = text.substring(1);
        return text;
    }

    private void updatePreviewTabs() {
        String lower = pathText().toLowerCase(Locale.ROOT);
        editor.setPreviewAvailable(lower.endsWith(".md") || lower.endsWith(".markdown"));
    }

    // ---------------------------------------------------------------------------------
    // Load
    // ---------------------------------------------------------------------------------

    private void loadContent() {
        loader.setVisibility(View.VISIBLE);
        commitBn.setEnabled(false);
        disposables.add(Single.fromCallable(() -> fetchText(branch))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(text -> {
                    loader.setVisibility(View.GONE);
                    showText(text);
                }, error -> {
                    loader.setVisibility(View.GONE);
                    cannotEdit(ErrorTexts.of(error));
                }));
    }

    /** A file as it was read, with what is needed to commit against exactly that. */
    private static final class Loaded {
        final String text;
        final String blob;
        @Nullable final String commit;

        Loaded(@NonNull String text, @NonNull String blob, @Nullable String commit) {
            this.text = text;
            this.blob = blob;
            this.commit = commit;
        }
    }

    /** The file's text on the branch {@code from}; throws with a readable message when it cannot be edited. */
    @NonNull
    private Loaded fetchText(@NonNull String from) throws java.io.IOException {
        GitDataService git = GitHubApi.service(GitDataService.class);
        String commit = null;
        if (propose) {
            try {
                commit = GitHubApi.call(git.getBranchRef(owner, repo, RepoCommitter.encode(from)))
                        .getAsJsonObject("object").get("sha").getAsString();
            } catch (GitHubApi.ApiException e) {
                if (e.code != 404) throw e;
                throw new java.io.IOException(getString(R.string.file_only_on_branch, from));
            }
        }
        JsonObject file = GitHubApi.call(git.getContent(owner, repo, RepoCommitter.encode(path),
                commit != null ? commit : from));
        if (file == null || !"file".equals(string(file, "type"))) {
            throw new java.io.IOException(getString(R.string.file_not_a_file));
        }
        if (file.get("size").getAsLong() > MAX_EDIT_BYTES || !"base64".equals(string(file, "encoding"))) {
            throw new java.io.IOException(getString(R.string.file_too_large));
        }
        byte[] bytes = Base64.decode(string(file, "content"), Base64.DEFAULT);
        for (byte b : bytes) {
            if (b == 0) throw new java.io.IOException(getString(R.string.file_binary));
        }
        return new Loaded(new String(bytes, StandardCharsets.UTF_8), String.valueOf(string(file, "sha")), commit);
    }

    /** Somebody else changed the file while it was edited here: his change must not be lost. */
    private void checkUnchanged() throws java.io.IOException {
        if (path == null || blobSha == null) return;
        JsonObject now = GitHubApi.call(GitHubApi.service(GitDataService.class)
                .getContent(owner, repo, RepoCommitter.encode(path), branch));
        String sha = now == null ? null : string(now, "sha");
        if (sha != null && !sha.equals(blobSha)) {
            throw new GitHubApi.ApiException(409, getString(R.string.file_changed_meanwhile, path, branch));
        }
    }

    /** Whether the repository takes a pull request, and which fork the change goes to. */
    private void loadPlan() {
        com.thirtydegreesray.openhub.mvp.model.User me = com.thirtydegreesray.openhub.AppData.INSTANCE.getLoggedUser();
        if (me == null) return;
        disposables.add(Single.fromCallable(() -> ForkProposal.plan(owner, repo, me.getLogin()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    if (answer.refusal != 0) {
                        cannotEdit(getString(answer.refusal, owner + "/" + repo));
                        return;
                    }
                    plan = answer;
                    if (askAfterPlan) onCommitClick();
                    askAfterPlan = false;
                }, error -> {
                    // with a changed text on the screen the next tap asks again
                    if (dirty) showErrorToast(ErrorTexts.of(error));
                    else cannotEdit(ErrorTexts.of(error));
                    askAfterPlan = false;
                }));
    }

    /** The reason; a text that was already changed stays on the screen to be copied. */
    private void cannotEdit(@NonNull String reason) {
        if (isFinishing() || saidWhy && !dirty) return;
        saidWhy = true;
        new ScreenDialog.Builder(this)
                .setTitle(R.string.file_cannot_edit)
                .setMessage(reason)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    if (!dirty) finish();
                })
                .setOnCancelListener(d -> {
                    if (!dirty) finish();
                })
                .show();
    }

    private void showText(@NonNull Loaded file) {
        String text = file.text;
        blobSha = file.blob;
        baseSha = file.commit;
        loaded = false;
        originalHash = text.hashCode();
        originalLength = text.length();
        contentEdit.setSaveEnabled(text.length() <= MAX_SAVED_CHARS);
        contentEdit.setText(text);
        loaded = true;
        dirty = false;
        invalidateBack();
        commitBn.setEnabled(true);
    }

    // ---------------------------------------------------------------------------------
    // Branch
    // ---------------------------------------------------------------------------------

    private void showBranch() {
        branchText.setText(getString(R.string.file_on_branch_choose, branch));
    }

    private void loadDefaultBranch() {
        disposables.add(Single.fromCallable(() -> GitHubApi.call(GitHubApi.service(RepoSettingsService.class)
                        .getRepo(owner, repo)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(json -> {
                    String name = string(json, "default_branch");
                    if (name != null) defaultBranch = name;
                }, error -> {
                }));
    }

    private void chooseBranch() {
        if (committing) return;
        loader.setVisibility(View.VISIBLE);
        disposables.add(Single.fromCallable(() -> {
            List<String> names = new ArrayList<>();
            RepoSettingsService service = GitHubApi.service(RepoSettingsService.class);
            for (int page = 1; page <= 5; page++) {
                JsonArray array = GitHubApi.call(service.getBranches(owner, repo, page));
                if (array == null || array.size() == 0) break;
                for (JsonElement e : array) {
                    String name = string(e.getAsJsonObject(), "name");
                    if (name != null) names.add(name);
                }
                if (array.size() < 100) break;
            }
            return names;
        }).subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(names -> {
                    loader.setVisibility(View.GONE);
                    String[] items = names.toArray(new String[0]);
                    new ScreenDialog.Builder(this)
                            .setTitle(R.string.file_choose_branch)
                            .setSingleChoiceItems(items, names.indexOf(branch), (dialog, which) -> {
                                dialog.dismiss();
                                if (!items[which].equals(branch)) switchBranch(items[which]);
                            })
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                }, error -> {
                    loader.setVisibility(View.GONE);
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    /**
     * A new file just changes its target. An existing file is loaded again from the other
     * branch, like switching branches on github.com; unsaved changes are lost, so ask first.
     */
    private void switchBranch(@NonNull String target) {
        if (isNew()) {
            branch = target;
            showBranch();
            return;
        }
        Runnable load = () -> {
            loader.setVisibility(View.VISIBLE);
            commitBn.setEnabled(false);
            disposables.add(Single.fromCallable(() -> fetchText(target))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(text -> {
                        loader.setVisibility(View.GONE);
                        branch = target;
                        showBranch();
                        showText(text);
                    }, error -> {
                        loader.setVisibility(View.GONE);
                        commitBn.setEnabled(true);
                        String reason = error instanceof GitHubApi.ApiException
                                && ((GitHubApi.ApiException) error).code == 404
                                ? getString(R.string.file_not_on_branch, path, target)
                                : ErrorTexts.of(error);
                        showErrorToast(reason);
                    }));
        };
        if (!dirty) {
            load.run();
            return;
        }
        new ScreenDialog.Builder(this)
                .setTitle(R.string.file_switch_branch_title)
                .setMessage(getString(R.string.file_switch_branch_message, target))
                .setPositiveButton(R.string.file_switch_branch, (d, w) -> load.run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Nullable
    private static String string(@NonNull JsonObject object, @NonNull String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : null;
    }

    // ---------------------------------------------------------------------------------
    // Commit
    // ---------------------------------------------------------------------------------

    private void onCommitClick() {
        if (!loaded || committing) return;
        String newPath = pathText();
        if (newPath.isEmpty() || newPath.endsWith("/")) {
            pathLayout.setError(getString(R.string.file_name_required));
            pathEdit.requestFocus();
            return;
        }
        if (newPath.contains("//") || newPath.contains("\\") || newPath.startsWith(".git/")
                || newPath.equals(".git")) {
            pathLayout.setError(getString(R.string.file_name_invalid));
            return;
        }
        String text = contentEdit.getText() == null ? "" : contentEdit.getText().toString();
        boolean renamed = !isNew() && !newPath.equals(path);
        boolean unchanged = text.length() == originalLength && text.hashCode() == originalHash;
        if (!isNew() && !renamed && unchanged) {
            showInfoToast(getString(R.string.file_no_changes));
            return;
        }
        String message;
        if (isNew()) message = getString(R.string.commit_default_create, newPath);
        else if (renamed && unchanged) message = getString(R.string.commit_default_rename, path, newPath);
        else message = getString(R.string.commit_default_update, newPath);

        final List<RepoCommitter.Change> changes = new ArrayList<>();
        if (renamed) {
            changes.add(RepoCommitter.Change.textMoved(newPath, text, path));
            changes.add(RepoCommitter.Change.delete(path));
        } else {
            changes.add(RepoCommitter.Change.text(newPath, text));
        }
        if (propose) {
            if (baseSha == null) return;
            if (plan == null) {
                askAfterPlan = true;
                loadPlan();
                return;
            }
            String note = plan.fork != null ? getString(R.string.propose_note, owner + "/" + repo, plan.fork)
                    : getString(R.string.propose_note_fork, owner + "/" + repo);
            CommitDialog.propose(this, branch, note, message, options -> propose(changes, options, plan.fork));
            return;
        }
        CommitDialog.show(this, branch, defaultBranch, message, options -> commit(changes, options, newPath));
    }

    /** The commit in the fork, then "New pull request" with both branches chosen. */
    private void propose(@NonNull List<RepoCommitter.Change> changes, @NonNull RepoCommitter.Options options,
                         @Nullable String fork) {
        committing = true;
        invalidateBack();
        commitBn.setEnabled(false);
        showProgressDialog(getString(fork == null ? R.string.propose_forking : R.string.commit_working));
        String from = baseSha;
        disposables.add(Single.fromCallable(() -> ForkProposal.commit(getApplicationContext(), owner, repo, branch,
                        from, fork, changes, options))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(full -> {
                    dismissProgressDialog();
                    RepoChanges.markChanged();
                    dirty = false;
                    showSuccessToast(getString(R.string.commit_done, full + ":" + options.newBranch));
                    String[] name = full.split("/", 2);
                    startActivity(NewPullRequestActivity.createIntent(this, name[0], name[1],
                            owner + "/" + repo, branch, options.newBranch));
                    finish();
                }, error -> {
                    dismissProgressDialog();
                    committing = false;
                    commitBn.setEnabled(true);
                    invalidateBack();
                    commitFailed(error);
                    // the fork may exist by now: found again, so that no second one is asked for
                    if (fork == null) {
                        plan = null;
                        loadPlan();
                    }
                }));
    }

    /** In a dialog: a toast shows two lines only, and the end says what to do now. */
    private void commitFailed(@NonNull Throwable error) {
        if (isFinishing()) return;
        new ScreenDialog.Builder(this)
                .setTitle(R.string.commit_failed)
                .setMessage(ErrorTexts.of(error))
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    private void commit(@NonNull List<RepoCommitter.Change> changes, @NonNull RepoCommitter.Options options,
                        @NonNull String newPath) {
        committing = true;
        invalidateBack();
        commitBn.setEnabled(false);
        showProgressDialog(getString(R.string.commit_working));
        disposables.add(Single.fromCallable(() -> {
                    checkUnchanged();
                    return RepoCommitter.commit(getApplicationContext(), owner, repo, branch, changes, options, null);
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    dismissProgressDialog();
                    RepoChanges.markChanged();
                    dirty = false;
                    showSuccessToast(getString(R.string.commit_done, result.branch));
                    if (result.pullRequestUrl != null) {
                        AppOpener.launchUrl(this, Uri.parse(result.pullRequestUrl));
                    }
                    Intent done = new Intent();
                    // the file of the screen below, unless the commit went to a branch of its own
                    if (options.newBranch == null) done.putExtra("path", newPath).putExtra("branch", branch);
                    setResult(RESULT_OK, done);
                    finish();
                }, error -> {
                    dismissProgressDialog();
                    committing = false;
                    commitBn.setEnabled(true);
                    invalidateBack();
                    commitFailed(error);
                }));
    }

    // ---------------------------------------------------------------------------------
    // Back
    // ---------------------------------------------------------------------------------

    @Override
    protected boolean interceptsBack() {
        return super.interceptsBack() || (dirty && !committing);
    }

    @Override
    protected void handleBack() {
        super.handleBack();
        if (!dirty || committing) return;
        new ScreenDialog.Builder(this)
                .setTitle(R.string.release_discard_title)
                .setMessage(R.string.file_discard_message)
                .setPositiveButton(R.string.release_discard, (d, w) -> {
                    dirty = false;
                    invalidateBack();
                    finish();
                })
                .setNegativeButton(R.string.release_keep_editing, null)
                .show();
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        pathLayout = root.findViewById(R.id.path_layout);
        pathEdit = root.findViewById(R.id.path_edit);
        branchText = root.findViewById(R.id.branch_text);
        commitBn = root.findViewById(R.id.commit_bn);
        loader = root.findViewById(R.id.loader);
        editor = new MarkdownWritePreview(root, owner + "/" + repo);
        contentEdit = editor.getEditText();
        ViewUtils.setOnClick(root, R.id.commit_bn, v -> onCommitClick());
        branchText.setOnClickListener(v -> chooseBranch());
    }
}
