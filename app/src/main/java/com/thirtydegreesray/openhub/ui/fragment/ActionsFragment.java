package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.mvp.model.Workflow;
import com.thirtydegreesray.openhub.mvp.model.WorkflowRun;
import com.thirtydegreesray.openhub.mvp.model.WorkflowRunsResult;
import com.thirtydegreesray.openhub.ui.activity.ActionsActivity;
import com.thirtydegreesray.openhub.ui.activity.WorkflowRunActivity;
import com.thirtydegreesray.openhub.ui.adapter.ActionsAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.RunChanges;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.WindowUtil;
import com.thirtydegreesray.openhub.util.WorkflowChanges;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import io.reactivex.rxjava3.core.Observable;
import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Workflow runs of a repository. Tap a run to see it with its artifacts, long tap to open it
 * on GitHub.
 */
public class ActionsFragment extends PagedListFragment<WorkflowRun, ActionsAdapter> {

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess String defaultBranch;
    @AutoAccess boolean successfulOnly;
    /** 0 = all workflows */
    @AutoAccess long workflowId;
    @AutoAccess String workflowName;

    @Nullable private ArrayList<Workflow> workflows;
    /** WorkflowChanges.stamp() when {@link #workflows} was asked for */
    private long workflowsStamp;

    public static ActionsFragment create(@NonNull String owner, @NonNull String repo,
                                         @Nullable String defaultBranch) {
        ActionsFragment fragment = new ActionsFragment();
        fragment.setArguments(BundleHelper.builder().put("owner", owner).put("repo", repo)
                .put("defaultBranch", defaultBranch).build());
        return fragment;
    }

    @NonNull
    private static RepoService service() {
        return GitHubApi.service(RepoService.class);
    }

    @NonNull
    @Override
    protected ActionsAdapter createAdapter() {
        return new ActionsAdapter(requireContext(), this);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<WorkflowRun>>> request(boolean forceNetwork, int page) {
        String status = successfulOnly ? "success" : null;
        return listIn(workflowId == 0 ? service().getWorkflowRuns(forceNetwork, owner, repo, status, page)
                        : service().getWorkflowRunsOf(forceNetwork, owner, repo, workflowId, status, page),
                WorkflowRunsResult::getWorkflowRuns);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (workflowName != null) showFilter();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.actions_no_runs);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        WorkflowRun run = adapter.getData().get(position);
        startActivity(WorkflowRunActivity.createIntent(requireContext(), owner,
                repo, run.getId()));
    }

    @Override
    protected long changeStamp() {
        // re-run or cancelled on the run screen
        return RunChanges.stamp();
    }

    @Override
    protected long autoRefreshAfterMs() {
        return 60 * 1000L;
    }

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        AppOpener.openInCustomTabsOrBrowser(getActivity(), adapter.getData().get(position).getHtmlUrl());
        return true;
    }

    public void setSuccessfulOnly(boolean successfulOnly) {
        if (this.successfulOnly == successfulOnly) return;
        this.successfulOnly = successfulOnly;
        restart();
    }

    /** Opened from a link, the screen learns the branch from GitHub a moment later. */
    public void setDefaultBranch(@Nullable String defaultBranch) {
        if (!StringUtils.isBlank(defaultBranch)) this.defaultBranch = defaultBranch;
    }

    public boolean isSuccessfulOnly() {
        return successfulOnly;
    }

    // ---- workflows ----

    /** From the Workflows screen ("Show runs"). */
    public void selectWorkflow(long workflowId, @Nullable String workflowName) {
        if (this.workflowId == workflowId) return;
        this.workflowId = workflowId;
        this.workflowName = workflowId == 0 ? null : workflowName;
        showFilter();
        restart();
    }

    public void pickWorkflow(boolean forRun) {
        if (workflows != null && workflowsStamp == WorkflowChanges.stamp()) {
            showWorkflowPicker(workflows, forRun);
            return;
        }
        long asked = WorkflowChanges.stamp();
        perform(() -> GitHubApi.call(service().getWorkflows(true, owner, repo)), answer -> {
            workflows = answer.getWorkflows();
            workflowsStamp = asked;
            showWorkflowPicker(workflows, forRun);
        });
    }

    private void showWorkflowPicker(final ArrayList<Workflow> workflows, final boolean forRun) {
        if (getActivity() == null) return;
        if (workflows.isEmpty()) {
            showInfoToast(getString(R.string.actions_no_workflows));
            return;
        }
        int offset = forRun ? 0 : 1;
        String[] items = new String[workflows.size() + offset];
        if (!forRun) items[0] = getString(R.string.actions_all_workflows);
        for (int i = 0; i < workflows.size(); i++) {
            Workflow workflow = workflows.get(i);
            String label = StringUtils.isBlank(workflow.getName()) ? workflow.getFileName() : workflow.getName();
            if (!workflow.isActive()) label += " (" + getString(R.string.actions_workflow_disabled) + ")";
            items[i + offset] = label;
        }
        new ScreenDialog.Builder(getActivity())
                .setTitle(forRun ? R.string.actions_run_workflow : R.string.actions_filter_workflow)
                .setItems(items, (dialog, which) -> {
                    if (!forRun && which == 0) {
                        selectWorkflow(0, null);
                    } else if (forRun) {
                        showRunDialog(workflows.get(which));
                    } else {
                        Workflow picked = workflows.get(which - offset);
                        selectWorkflow(picked.getId(), picked.getName());
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showRunDialog(final Workflow workflow) {
        int padding = WindowUtil.dipToPx(getActivity(), 20);
        LinearLayout content = new LinearLayout(getActivity());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, padding / 2, padding, 0);

        final EditText refEt = new com.thirtydegreesray.openhub.ui.widget.OhEditText(getActivity());
        refEt.setSingleLine(true);
        refEt.setHint(R.string.actions_branch);
        refEt.setText(defaultBranch);
        content.addView(refEt);

        final EditText inputsEt = new com.thirtydegreesray.openhub.ui.widget.OhEditText(getActivity());
        inputsEt.setHint(R.string.actions_inputs);
        inputsEt.setMinLines(2);
        inputsEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        content.addView(inputsEt);

        String title = StringUtils.isBlank(workflow.getName()) ? workflow.getFileName() : workflow.getName();
        new ScreenDialog.Builder(getActivity())
                .setTitle(title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.actions_run, (dialog, which) -> {
                    String ref = refEt.getText().toString().trim();
                    if (ref.isEmpty()) ref = defaultBranch;
                    if (StringUtils.isBlank(ref)) ref = "main";
                    dispatch(workflow, ref, parseInputs(inputsEt.getText().toString()));
                })
                .show();
    }

    private static Map<String, String> parseInputs(String text) {
        Map<String, String> inputs = new LinkedHashMap<>();
        for (String line : text.split("\\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            if (!key.isEmpty()) inputs.put(key, line.substring(eq + 1).trim());
        }
        return inputs;
    }

    private void showFilter() {
        if (getActivity() instanceof ActionsActivity) {
            ((ActionsActivity) getActivity()).onWorkflowFilterChanged(workflowName);
        }
    }

    private void dispatch(@NonNull Workflow workflow, @NonNull String ref, @NonNull Map<String, String> inputs) {
        Map<String, Object> body = new HashMap<>();
        body.put("ref", ref);
        if (!inputs.isEmpty()) body.put("inputs", inputs);
        perform(() -> runId(GitHubApi.call(service().dispatchWorkflow(owner, repo, workflow.getId(), body))),
                runId -> onDispatched(workflow.getName(), ref, runId));
    }

    /** The id of the started run: {"workflow_run_id", "run_url", "html_url"}, or 0 (old 204). */
    private static long runId(@Nullable ResponseBody answer) {
        if (answer == null) return 0;
        try (ResponseBody body = answer) {
            JsonObject json = JsonParser.parseString(body.string()).getAsJsonObject();
            return json.has("workflow_run_id") && !json.get("workflow_run_id").isJsonNull()
                    ? json.get("workflow_run_id").getAsLong() : 0;
        } catch (Exception e) {
            return 0; // the run was started all the same
        }
    }

    private void onDispatched(@NonNull String workflowName, @NonNull String ref, long runId) {
        showSuccessToast(getString(R.string.actions_workflow_started, workflowName, ref));
        if (runId > 0 && getActivity() != null) {
            // straight to the new run, it updates itself while it runs
            startActivity(com.thirtydegreesray.openhub.ui.activity.WorkflowRunActivity.createIntent(
                    getActivity(), owner, repo, runId));
        }
        if (getContext() != null) {
            // announce the end of the run, even if the user leaves the app
            com.thirtydegreesray.openhub.util.ActionsWatcher.followOnce(getContext(),
                    owner + "/" + repo);
            if (getActivity() instanceof ActionsActivity) {
                ((ActionsActivity) getActivity()).askNotificationPermission();
            }
        }
        // the new run shows up in the API after a few seconds
        if (recyclerView != null) {
            recyclerView.postDelayed(() -> {
                if (started()) reload();
            }, 4000);
        }
    }
}
