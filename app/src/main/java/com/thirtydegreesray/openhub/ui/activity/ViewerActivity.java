package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.BlobLookup;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.mvp.model.CommitFile;
import com.thirtydegreesray.openhub.mvp.model.FileModel;
import com.thirtydegreesray.openhub.ui.activity.base.SingleFragmentActivity;
import com.thirtydegreesray.openhub.ui.fragment.ViewerFragment;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.GitHubLinks;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;


/**
 * Created by ThirtyDegreesRay on 2017/8/19 15:05:44
 */

public class ViewerActivity extends SingleFragmentActivity<ViewerFragment> {

    public enum ViewerType{
        RepoFile, MarkDown, DiffFile, Image, HtmlSource, Code
    }

    public static void showMdSource(@NonNull Context context, @NonNull String title,
                                    @NonNull String mdSource){
        Intent intent = new Intent(context, ViewerActivity.class);
        intent.putExtras(BundleHelper.builder().put("viewerType", ViewerType.MarkDown)
                .put("title", title).put("source", mdSource).build());
        context.startActivity(intent);
    }

    /** Highlighted source text; the language comes from the file name's extension. */
    public static void showCode(@NonNull Context context, @NonNull String fileName,
                                @NonNull String source){
        Intent intent = new Intent(context, ViewerActivity.class);
        intent.putExtras(BundleHelper.builder().put("viewerType", ViewerType.Code)
                .put("title", fileName).put("source", source).build());
        context.startActivity(intent);
    }

    public static void showImage(@NonNull Context context, @NonNull String imageUrl){
        String title = imageUrl.substring(imageUrl.lastIndexOf("/") + 1);
        showImage(context, title, imageUrl);
    }

    public static void showImage(@NonNull Context context, @NonNull String title,
                                 @NonNull String imageUrl){
        GitHubLinks.Blob file = GitHubLinks.raw(imageUrl);
        if (file != null) { // of a repository, maybe a private one: GitHub's API knows the sign-in
            show(context, file);
            return;
        }
        Intent intent = new Intent(context, ViewerActivity.class);
        intent.putExtras(BundleHelper.builder().put("viewerType", ViewerType.Image)
                .put("title", title).put("imageUrl", imageUrl).build());
        context.startActivity(intent);
    }

    public static void show(@NonNull Context context, @NonNull String url
            , @Nullable String htmlUrl){
        show(context, url, htmlUrl, null);
    }

    public static void show(@NonNull Context context, @NonNull String url
            , @Nullable String htmlUrl, @Nullable String downloadUrl){
        FileModel fileModel = new FileModel();
        fileModel.setHtmlUrl(htmlUrl);
        fileModel.setDownloadUrl(downloadUrl);
        fileModel.setUrl(url);
        String path = Uri.decode(url.contains("?") ? url.substring(0, url.indexOf('?')) : url);
        fileModel.setName(path.substring(path.lastIndexOf('/') + 1));
        show(context, fileModel);
    }

    /** A file of a repository from a link. */
    public static void show(@NonNull Context context, @NonNull GitHubLinks.Blob blob) {
        FileModel file = new FileModel();
        file.setName(blob.name());
        file.setPath(blob.path);
        file.setUrl(blob.apiUrl());
        file.setHtmlUrl(blob.htmlUrl());
        file.setDownloadUrl(blob.rawUrl());
        show(context, file, blob.repo);
    }

    /** The whole file of a commit, as it was then. */
    public static void show(@NonNull Context context, @NonNull CommitFile file) {
        FileModel fileModel = new FileModel();
        fileModel.setName(file.getShortFileName());
        fileModel.setPath(file.getFileName());
        fileModel.setUrl(file.getContentsUrl());
        fileModel.setHtmlUrl(file.getBlobUrl());
        fileModel.setDownloadUrl(file.getRawUrl());
        show(context, fileModel);
    }

    public static void show(@NonNull Context context, @NonNull FileModel fileModel){
        show(context, fileModel, null);
    }

    public static void show(@NonNull Context context, @NonNull FileModel fileModel
            , @Nullable String repoName){
        Intent intent = new Intent(context, ViewerActivity.class);
        intent.putExtras(BundleHelper.builder().put("viewerType", ViewerType.RepoFile)
                .put("fileModel", fileModel).put("repoName", repoName).build());
        context.startActivity(intent);
    }

    public static void showForDiff(@NonNull Context context, @NonNull CommitFile commitFile){
        Intent intent = new Intent(context, ViewerActivity.class);
        intent.putExtras(BundleHelper.builder().put("viewerType", ViewerType.DiffFile)
                .put("commitFile", commitFile).build());
        context.startActivity(intent);
    }

    @AutoAccess ViewerType viewerType;

    @AutoAccess FileModel fileModel;
    @AutoAccess CommitFile commitFile;
    @AutoAccess String repoName;

    @AutoAccess String title;
    @AutoAccess String source;

    @AutoAccess String imageUrl;

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if(fileModel != null || commitFile != null || imageUrl != null)
            getMenuInflater().inflate(R.menu.menu_viewer, menu);
        return super.onCreateOptionsMenu(menu);
    }

    // ---------------------------------------------------------------------------------
    // Editing a repository file (push access)
    // ---------------------------------------------------------------------------------

    /** owner, repo, path, branch of a repository file, from its contents API url */
    @Nullable private String[] fileRef;
    private boolean canEdit;
    /** Somebody else's repository: the pencil proposes the change through a fork. */
    private boolean canPropose;
    @Nullable private io.reactivex.rxjava3.disposables.Disposable permissionCheck;

    @Nullable
    private static String[] parseFileRef(@Nullable String url) {
        if (url == null) return null;
        Uri uri = Uri.parse(url);
        java.util.List<String> parts = uri.getPathSegments();
        // repos/{owner}/{repo}/contents/{path...}
        if (parts.size() < 5 || !"repos".equals(parts.get(0)) || !"contents".equals(parts.get(3))) return null;
        String path = String.join("/", parts.subList(4, parts.size()));
        String ref = uri.getQueryParameter("ref");
        return new String[]{parts.get(1), parts.get(2), path, ref};
    }

    @Nullable private io.reactivex.rxjava3.disposables.Disposable shaLookup;

    /** The file is another one after the commit: shown again, with the id a rename needs. */
    private final ActivityResultLauncher<Intent> editor = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || getFragment() == null) return;
                Intent done = result.getData();
                String path = done == null ? null : done.getStringExtra("path");
                String branch = done == null ? null : done.getStringExtra("branch");
                if (path != null && branch != null && fileRef != null
                        && (!path.equals(fileRef[2]) || !branch.equals(fileRef[3]))) {
                    // renamed in the editor, or committed to another branch: that file
                    show(this, BlobLookup.fileAt(new GitHubLinks.Blob(fileRef[0], fileRef[1], branch, path),
                            branch, path), repoName);
                    finish();
                    return;
                }
                fileModel.setSha(null);
                invalidateOptionsMenu();
                PullRefresh.freshFromNow();
                getFragment().refresh();
                lookUpSha();
            });

    /** The id of the file as it is now; without it only Rename is not offered. */
    private void lookUpSha() {
        String url = fileModel.getUrl();
        if (shaLookup != null) shaLookup.dispose();
        shaLookup = Loads.of(force -> GitHubApi.service(RepoService.class).getFileInfo(true, url), false)
                .subscribe(answer -> {
                    fileModel.setSha(answer.body().getSha());
                    invalidateOptionsMenu();
                }, error -> { });
    }

    /** A file of a commit is history: only a branch can be changed. */
    private boolean isOnBranch() {
        return fileRef != null && fileRef[3] != null && !fileRef[3].matches("[0-9a-f]{40}");
    }

    /** The file is gone. Opened from a link there is no screen below: the repository instead. */
    private void leave() {
        if (isTaskRoot() && fileRef != null) RepositoryActivity.show(this, fileRef[0], fileRef[1]);
        finish();
    }

    private void checkCanEdit() {
        if (!ViewerType.RepoFile.equals(viewerType) || fileModel == null) return;
        fileRef = parseFileRef(fileModel.getUrl());
        if (fileRef == null) return;
        final String owner = fileRef[0];
        final String repo = fileRef[1];
        permissionCheck = io.reactivex.rxjava3.core.Single.fromCallable(() ->
                com.thirtydegreesray.openhub.http.GitHubApi.call(
                        com.thirtydegreesray.openhub.http.GitHubApi.service(
                                com.thirtydegreesray.openhub.http.RepoService.class)
                                .getRepoInfo(false, owner, repo)))
                .subscribeOn(io.reactivex.rxjava3.schedulers.Schedulers.io())
                .observeOn(io.reactivex.rxjava3.android.schedulers.AndroidSchedulers.mainThread())
                .subscribe(repository -> {
                    canEdit = RepoAccess.canPush(repository);
                    canPropose = RepoAccess.canPropose(repository);
                    if (fileRef[3] == null) fileRef[3] = repository.getDefaultBranch();
                    invalidateOptionsMenu();
                    // opened from a link: the list of files knows the id, a link does not
                    if (canEdit && isOnBranch() && fileModel.getSha() == null) lookUpSha();
                }, error -> { });
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        boolean missing = getFragment() != null && getFragment().isMissing();
        boolean edit = canEdit && !missing && isOnBranch();
        MenuItem item = menu.findItem(R.id.action_edit_file);
        if (item != null) item.setVisible(edit || canPropose && !missing && isOnBranch()
                && !com.thirtydegreesray.openhub.util.GitHubHelper.isImage(fileRef[2]));
        item = menu.findItem(R.id.action_rename_file);
        if (item != null) item.setVisible(edit && fileModel.getSha() != null);
        item = menu.findItem(R.id.action_delete_file);
        if (item != null) item.setVisible(edit);
        // history and blame: everyone who can read the file
        item = menu.findItem(R.id.action_file_history);
        if (item != null) item.setVisible(fileRef != null);
        item = menu.findItem(R.id.action_file_blame);
        if (item != null) item.setVisible(fileRef != null
                && !com.thirtydegreesray.openhub.util.GitHubHelper.isImage(fileRef[2]));
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    protected void onDestroy() {
        if (permissionCheck != null) permissionCheck.dispose();
        if (shaLookup != null) shaLookup.dispose();
        super.onDestroy();
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        String title;
        if(ViewerType.RepoFile.equals(viewerType)){
            title = fileModel.getName();
        } else if(ViewerType.DiffFile.equals(viewerType)){
            title = commitFile.getShortFileName();
        } else {
            title = this.title;
        }
        setToolbarTitle(title);
        checkCanEdit();
    }

    @Override
    protected ViewerFragment createFragment() {
        ViewerFragment fragment;
        if(ViewerType.RepoFile.equals(viewerType)){
            fragment = ViewerFragment.create(fileModel);
        } else if(ViewerType.DiffFile.equals(viewerType)){
            fragment = ViewerFragment.createForDiff(commitFile);
        } else if(ViewerType.Image.equals(viewerType)){
            fragment = ViewerFragment.createForImage(title, imageUrl);
        } else if(ViewerType.HtmlSource.equals(viewerType)){
            fragment = ViewerFragment.createForHtml(title, source);
        } else if(ViewerType.Code.equals(viewerType)){
            fragment = ViewerFragment.createForCode(title, source);
        } else {
            fragment = ViewerFragment.createForMd(title, source);
        }
        return fragment;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if(item.getItemId() == android.R.id.home)
            return super.onOptionsItemSelected(item);
        if(item.getItemId() == R.id.action_fullscreen){
            intoFullScreen();
            return true;
        }
        if (fileRef != null && item.getItemId() == R.id.action_edit_file) {
            editor.launch(canEdit
                    ? EditFileActivity.editIntent(this, fileRef[0], fileRef[1], fileRef[3], fileRef[2])
                    : EditFileActivity.proposeIntent(this, fileRef[0], fileRef[1], fileRef[3], fileRef[2]));
            return true;
        } else if (fileRef != null && item.getItemId() == R.id.action_rename_file) {
            com.thirtydegreesray.openhub.ui.widget.RepoFileActions.rename(this, fileRef[0], fileRef[1],
                    fileRef[3], fileRef[2], fileModel.getSha(), this::leave);
            return true;
        } else if (fileRef != null && item.getItemId() == R.id.action_file_history) {
            startActivity(CommitsListActivity.createIntentForFile(this, fileRef[0], fileRef[1], fileRef[3], fileRef[2]));
            return true;
        } else if (fileRef != null && item.getItemId() == R.id.action_file_blame) {
            startActivity(BlameActivity.createIntent(this, fileRef[0], fileRef[1], fileRef[3], fileRef[2]));
            return true;
        } else if (fileRef != null && item.getItemId() == R.id.action_delete_file) {
            com.thirtydegreesray.openhub.ui.widget.RepoFileActions.delete(this, fileRef[0], fileRef[1],
                    fileRef[3], fileRef[2], this::leave);
            return true;
        }
        String htmlUrl = null;
        if(fileModel != null) htmlUrl = fileModel.getHtmlUrl();
        if(commitFile != null) htmlUrl = commitFile.getBlobUrl();
        if(imageUrl != null) htmlUrl = imageUrl;
        if(!StringUtils.isBlank(htmlUrl)){
            int itemId = item.getItemId();
            if (itemId == R.id.action_open_in_browser) {
                AppOpener.openInCustomTabsOrBrowser(getActivity(), htmlUrl);
                return true;
            } else if (itemId == R.id.action_share) {
                AppOpener.shareText(getActivity(), htmlUrl);
                return true;
            } else if (itemId == R.id.action_copy_url) {
                AppUtils.copyToClipboard(getActivity(), htmlUrl);
                return true;
            }
        }

        int selectedItemId = item.getItemId();
        if (selectedItemId == R.id.action_view_file) {
            ViewerActivity.show(getActivity(), commitFile);
            return true;
        } else if (selectedItemId == R.id.action_download) {
            String downloadUrl ;
            String fileName ;
            if(fileModel != null){
                downloadUrl = fileModel.getDownloadUrl();
                fileName = fileModel.getName();
                if(!StringUtils.isBlank(repoName)) fileName = repoName.concat("-").concat(fileName);
            } else {
                downloadUrl = imageUrl;
                fileName = title;
            }
            AppOpener.startDownload(getActivity(), downloadUrl, fileName);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
