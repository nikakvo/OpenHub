package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.IssueService;
import com.thirtydegreesray.openhub.mvp.model.Label;
import com.thirtydegreesray.openhub.ui.adapter.LabelManageAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.EditLabelDialog;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** The labels of a repository. The list changes only after GitHub accepted a change. */
public class LabelManageFragment extends PagedListFragment<Label, LabelManageAdapter>
        implements EditLabelDialog.EditLabelListener {

    @AutoAccess String owner;
    @AutoAccess String repo;

    public static LabelManageFragment create(@NonNull String owner, @NonNull String repo) {
        LabelManageFragment fragment = new LabelManageFragment();
        fragment.setArguments(BundleHelper.builder().put("owner", owner).put("repo", repo).build());
        return fragment;
    }

    @NonNull
    @Override
    protected LabelManageAdapter createAdapter() {
        return new LabelManageAdapter(requireContext(), this);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        addVerticalDivider();
    }

    @NonNull
    private static IssueService service() {
        return GitHubApi.service(IssueService.class);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Label>>> request(boolean forceNetwork, int page) {
        return service().getRepoLabels(forceNetwork, owner, repo, getPagerSize(), page);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.issue_labels_none);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        new EditLabelDialog(getActivity(), this, rows().get(position)).show();
    }

    public void onCreateLabelClick() {
        new EditLabelDialog(getActivity(), this).show();
    }

    @Override
    public void onCreateLabel(@NonNull Label label) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", label.getName());
        body.put("color", label.getColor());
        perform(() -> GitHubApi.call(service().createLabel(owner, repo, body)), created -> {
            rows().add(created);
            adapter.notifyItemInserted(rows().size() - 1);
            recyclerView.smoothScrollToPosition(rows().size() - 1);
        });
    }

    @Override
    public void onUpdateLabel(@NonNull Label oriLabel, @NonNull Label newLabel) {
        Map<String, Object> body = new HashMap<>();
        body.put("new_name", newLabel.getName());
        body.put("color", newLabel.getColor());
        perform(() -> GitHubApi.call(service().updateLabel(owner, repo, oriLabel.getName(), body)), changed -> {
            int position = position(oriLabel);
            if (position < 0) return; // the list was loaded again meanwhile
            rows().set(position, changed);
            adapter.notifyItemChanged(position);
        });
    }

    @Override
    public void onDeleteLabel(@NonNull Label label) {
        perform(() -> {
            GitHubApi.call(service().deleteLabel(owner, repo, label.getName()));
            return true;
        }, deleted -> {
            int position = position(label);
            if (position < 0) return;
            rows().remove(position);
            adapter.notifyItemRemoved(position);
        });
    }

    private int position(@NonNull Label label) {
        for (int i = 0; i < rows().size(); i++) {
            if (rows().get(i).getId() == label.getId()) return i;
        }
        return -1;
    }
}
