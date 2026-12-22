package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.mvp.model.CommitFile;
import com.thirtydegreesray.openhub.mvp.model.CommitFilesPathModel;
import com.thirtydegreesray.openhub.ui.activity.ViewerActivity;
import com.thirtydegreesray.openhub.ui.adapter.CommitFilesAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.DoubleTypesModel;
import com.thirtydegreesray.openhub.ui.fragment.base.ListFragment;
import com.thirtydegreesray.openhub.util.GitHubHelper;

import java.util.ArrayList;
import java.util.List;

/** The changed files of a commit or a comparison, by folder. The screen around it has them. */
public class CommitFilesFragment extends ListFragment<IBaseContract.Presenter, CommitFilesAdapter> {

    /** A screen whose file list can change (Compare) reloads it on a pull. */
    public interface Host {
        void reloadFiles();
    }

    @Nullable private ArrayList<CommitFile> commitFiles;

    public static CommitFilesFragment create(@NonNull ArrayList<CommitFile> commitFiles) {
        CommitFilesFragment fragment = new CommitFilesFragment();
        fragment.commitFiles = commitFiles;
        return fragment;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.fragment_list;
    }

    @Override
    protected void setupFragmentComponent(AppComponent appComponent) {
        adapter = new CommitFilesAdapter(requireContext(), this);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        setLoadMoreEnable(false);
        setRefreshEnable(getActivity() instanceof Host);
        if (commitFiles != null) showCommitFiles(commitFiles);
        // the files are already here: no circle (ListFragment starts with one); posted too, a
        // circle set before the first layout would otherwise stay
        refreshLayout.setRefreshing(false);
        refreshLayout.post(() -> refreshLayout.setRefreshing(false));
    }

    @Override
    protected void onReLoadData() {
        if (getActivity() instanceof Host) ((Host) getActivity()).reloadFiles();
        else hideLoading();
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_file);
    }

    public void showCommitFiles(@NonNull ArrayList<CommitFile> commitFiles) {
        this.commitFiles = commitFiles;
        if (adapter == null) return;
        adapter.setData(byFolder(commitFiles));
        postNotifyDataSetChanged();
    }

    /** A row with the folder above the files that are in it. */
    @NonNull
    private static ArrayList<DoubleTypesModel<CommitFilesPathModel, CommitFile>> byFolder(
            @NonNull List<CommitFile> commitFiles) {
        ArrayList<DoubleTypesModel<CommitFilesPathModel, CommitFile>> rows = new ArrayList<>();
        String folder = "";
        for (CommitFile file : commitFiles) {
            if (!folder.equals(file.getBasePath())) {
                folder = file.getBasePath();
                rows.add(new DoubleTypesModel<>(new CommitFilesPathModel().setPath(folder), null));
            }
            rows.add(new DoubleTypesModel<>(null, file));
        }
        return rows;
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        CommitFile file = adapter.getData().get(position).getM2();
        if (file == null) return;
        if (GitHubHelper.isImage(file.getFileName())) {
            ViewerActivity.showImage(requireContext(), file.getRawUrl());
        } else {
            ViewerActivity.showForDiff(requireContext(), file);
        }
    }
}
