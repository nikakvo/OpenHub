

package com.thirtydegreesray.openhub.ui.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Branch;
import com.thirtydegreesray.openhub.mvp.model.FileModel;
import com.thirtydegreesray.openhub.mvp.model.FilePath;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.ui.activity.BlameActivity;
import com.thirtydegreesray.openhub.ui.activity.CommitsListActivity;
import com.thirtydegreesray.openhub.ui.activity.EditFileActivity;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.activity.ViewerActivity;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.activity.base.PagerActivity;
import com.thirtydegreesray.openhub.ui.adapter.FilePathAdapter;
import com.thirtydegreesray.openhub.ui.adapter.RepoFilesAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.RepoFileActions;
import com.thirtydegreesray.openhub.ui.widget.ScreenPopupMenu;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ContentFiles;
import com.thirtydegreesray.openhub.util.GitHubHelper;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.RepoChanges;
import com.thirtydegreesray.openhub.util.RepoCommitter;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;


/**
 * Created by ThirtyDegreesRay on 2017/8/14 16:13:20
 */

public class RepoFilesFragment extends PagedListFragment<FileModel, RepoFilesAdapter>
        implements PagerActivity.IFragmentBackHandler,
        RepositoryActivity.RepositoryListener{

    public static RepoFilesFragment create(Repository repository) {
        RepoFilesFragment fragment = new RepoFilesFragment();
        fragment.setArguments(BundleHelper.builder().put("repo", repository).build());
        return fragment;
    }

    @AutoAccess Repository repo;
    @AutoAccess String curPath = "";
    @AutoAccess String curBranch = "";

    RecyclerView pathRecyclerView;
    FloatingActionButton addButton;
    private long loadedStamp = RepoChanges.stamp();

    private final ActivityResultLauncher<Intent> uploadPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != android.app.Activity.RESULT_OK || getActivity() == null) return;
                RepoFileActions.upload(getActivity(), owner(), repoName(), branch(),
                        curPath, ContentFiles.fromPickerResult(getActivity(), result.getData()),
                        shownNames(), this::reloadAfterChange);
            });
    private FilePathAdapter filePathAdapter;

    @NonNull
    @Override
    protected RepoFilesAdapter createAdapter() {
        return new RepoFilesAdapter(requireContext());
    }

    // ---- folder

    @Override
    protected boolean paged() {
        return false;
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<FileModel>>> request(boolean forceNetwork, int page) {
        return GitHubApi.service(RepoService.class).getRepoFiles(forceNetwork, owner(), repoName(),
                RepoCommitter.encode(curPath), branch());
    }

    @NonNull
    @Override
    protected ArrayList<FileModel> prepare(int page, @NonNull ArrayList<FileModel> files) {
        files.sort(Comparator.comparingInt(FileModel::sortRank));
        return files;
    }

    /** Git keeps no empty folders: after its last file the folder is gone too, the one above shows. */
    @Override
    protected void showFailure(@NonNull Throwable error) {
        if (!(error instanceof HttpPageNoFoundError) || curPath.isEmpty()) {
            super.showFailure(error);
            return;
        }
        showInfoToast(getString(R.string.folder_gone, curPath, branch()));
        int slash = curPath.lastIndexOf('/');
        open(slash < 0 ? "" : curPath.substring(0, slash));
    }

    /** Opens a folder, "" for the top. */
    private void open(@NonNull String path) {
        curPath = path;
        showPath();
        restart();
    }

    /** The folders from the top to this one, each can be tapped. */
    private void showPath() {
        ArrayList<FilePath> folders = new ArrayList<>();
        folders.add(new FilePath("", ""));
        if (!curPath.isEmpty()) {
            StringBuilder path = new StringBuilder();
            for (String name : curPath.split("/")) {
                if (path.length() > 0) path.append('/');
                path.append(name);
                folders.add(new FilePath(name, path.toString()));
            }
        }
        filePathAdapter.setData(folders);
        filePathAdapter.notifyDataSetChanged();
        pathRecyclerView.post(() -> pathRecyclerView.smoothScrollToPosition(folders.size() - 1));
        if (getActivity() instanceof BaseActivity) ((BaseActivity) getActivity()).invalidateBack();
    }

    /** The branch shown in the list (the default branch until another one is picked). */
    @NonNull
    private String branch() {
        return StringUtils.isBlank(curBranch) ? repo.getDefaultBranch() : curBranch;
    }

    @NonNull
    private Set<String> shownNames() {
        Set<String> names = new HashSet<>();
        for (FileModel file : rows()) names.add(file.getName());
        return names;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.fragment_repo_files;
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        pathRecyclerView.setLayoutManager(
                new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        filePathAdapter = new FilePathAdapter(requireContext());
        pathRecyclerView.setAdapter(filePathAdapter);
        filePathAdapter.setOnItemClickListener((position, view) ->
                open(filePathAdapter.getData().get(position).getFullPath())
        );
        showPath();
        updateAddButton();
    }

    // ---------------------------------------------------------------------------------
    // Writing (push access)
    // ---------------------------------------------------------------------------------

    private boolean canEdit() {
        return repo != null && RepoAccess.canPush(repo);
    }

    private String owner() {
        return repo.getOwner().getLogin();
    }

    private String repoName() {
        return repo.getName();
    }

    /** The "Add file" button belongs to the screen; it shows only while this tab is shown. */
    private void updateAddButton() {
        if (addButton == null && getActivity() != null) {
            addButton = getActivity().findViewById(R.id.float_action_bn);
            if (addButton != null) addButton.setOnClickListener(this::showAddMenu);
        }
        if (addButton == null) return;
        if (canEdit() && isFragmentShowed()) addButton.show();
        else addButton.hide();
    }

    @Override
    public void onFragmentHided() {
        super.onFragmentHided();
        updateAddButton();
    }

    private void showAddMenu(View anchor) {
        if (!canEdit()) return;
        PopupMenu popup = new ScreenPopupMenu(requireContext(), anchor, android.view.Gravity.NO_GRAVITY,
                R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 1, 0, R.string.file_create);
        popup.getMenu().add(0, 2, 1, R.string.file_upload);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                startActivity(EditFileActivity.createIntent(requireContext(), owner(), repoName(),
                        branch(), curPath));
            } else {
                uploadPicker.launch(ContentFiles.pickerIntent());
            }
            return true;
        });
        popup.show();
    }

    private void showFileMenu(@NonNull View anchor, @NonNull FileModel file) {
        PopupMenu popup = new ScreenPopupMenu(requireContext(), anchor, android.view.Gravity.NO_GRAVITY,
                R.attr.popup_menu_theme, 0);
        boolean edit = canEdit() && !file.isDir();
        // in somebody else's repository the change goes through a fork
        boolean propose = RepoAccess.canPropose(repo) && !file.isDir() && !GitHubHelper.isImage(file.getName());
        if (edit || propose) popup.getMenu().add(0, 1, 0, R.string.file_edit);
        if (edit) popup.getMenu().add(0, 2, 1, R.string.file_rename);
        if (edit) popup.getMenu().add(0, 3, 2, R.string.file_delete);
        if (!file.isDir() && file.getDownloadUrl() != null) popup.getMenu().add(0, 4, 3, R.string.download);
        // history works for folders too (commits that changed anything inside)
        popup.getMenu().add(0, 5, 4, R.string.file_history);
        // no blame for folders and pictures (GitHub has none for binary files)
        if (!file.isDir() && !GitHubHelper.isImage(file.getName())) {
            popup.getMenu().add(0, 6, 5, R.string.file_blame);
        }
        popup.setOnMenuItemClickListener(item -> {
            String branch = branch();
            if (item.getItemId() == 1) {
                startActivity(edit
                        ? EditFileActivity.editIntent(requireContext(), owner(), repoName(), branch, file.getPath())
                        : EditFileActivity.proposeIntent(requireContext(), owner(), repoName(), branch, file.getPath()));
            } else if (item.getItemId() == 2) {
                RepoFileActions.rename(requireActivity(), owner(), repoName(), branch, file.getPath(),
                        file.getSha(), this::reloadAfterChange);
            } else if (item.getItemId() == 3) {
                RepoFileActions.delete(requireActivity(), owner(), repoName(), branch, file.getPath(),
                        this::reloadAfterChange);
            } else if (item.getItemId() == 4) {
                AppOpener.startDownload(requireContext(), file.getDownloadUrl(), file.getName());
            } else if (item.getItemId() == 5) {
                startActivity(CommitsListActivity.createIntentForFile(requireActivity(), owner(), repoName(),
                        branch, file.getPath()));
            } else if (item.getItemId() == 6) {
                startActivity(BlameActivity.createIntent(requireContext(), owner(), repoName(),
                        branch, file.getPath()));
            }
            return true;
        });
        popup.show();
    }

    private void reloadAfterChange() {
        loadedStamp = RepoChanges.stamp();
        if (started()) reload();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (RepoChanges.changedSince(loadedStamp)) reloadAfterChange();
    }

    @Override
    public boolean onItemLongClick(int position, @NonNull View view) {
        FileModel model = rows().get(position);
        if (model.isSubmodule()) return false;
        showFileMenu(view, model);
        return true;
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_file);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        FileModel model = rows().get(position);
        if(model.isDir()){
            open(model.getPath());
        }else if(model.isSubmodule()){
            // the submodule's own repository at the commit this repository points to
            if (model.getHtmlUrl() != null && getActivity() != null) {
                AppOpener.launchUrl(getActivity(), android.net.Uri.parse(model.getHtmlUrl()));
            }
        }else{
            ViewerActivity.show(getActivity(), model, repoName());
        }
    }

    @Override
    public boolean canHandleBack() {
        return !curPath.isEmpty();
    }

    @Override
    public void handleBack() {
        int slash = curPath.lastIndexOf('/');
        open(slash < 0 ? "" : curPath.substring(0, slash));
    }

    @Override
    public void onFragmentShowed() {
        super.onFragmentShowed();
        updateAddButton();
    }

    @Override
    public void onRepositoryInfoUpdated(Repository repository) {
        if (repository != null) {
            repo = repository;
            updateAddButton();
        }
    }

    /** Shows this folder ("" for the top), e.g. for a github.com/.../tree/branch/folder link. */
    public void openFolder(@NonNull String path) {
        if (getView() == null) requireArguments().putString("curPath", path);
        else open(path);
    }

    @Override
    public void onBranchChanged(Branch branch) {
        if (getView() == null) {
            requireArguments().putString("curBranch", branch.getName());
        } else {
            curBranch = branch.getName();
            open("");
        }
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        pathRecyclerView = root.findViewById(R.id.path_recycler_view);
    }
}
