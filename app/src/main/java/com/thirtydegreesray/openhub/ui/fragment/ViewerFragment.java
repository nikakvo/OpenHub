

package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.BlobLookup;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpError;
import com.thirtydegreesray.openhub.http.error.HttpErrorCode;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.CommitFile;
import com.thirtydegreesray.openhub.mvp.model.FileModel;
import com.thirtydegreesray.openhub.ui.activity.ViewerActivity;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.ui.widget.webview.CodeWebView;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.BlobRefs;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GitHubHelper;
import com.thirtydegreesray.openhub.util.GitHubLinks;
import com.thirtydegreesray.openhub.util.NetHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Objects;
import javax.net.ssl.SSLException;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;


/**
 * Created by ThirtyDegreesRay on 2017/8/19 15:59:55
 */

public class ViewerFragment extends BaseFragment
        implements CodeWebView.ContentChangedListener{

    CodeWebView webView;
    ProgressBar loader;
    View problemLayout;
    TextView problemText;
    Button problemAction;
    Button problemBrowser;

    @AutoAccess ViewerActivity.ViewerType viewerType;
    @AutoAccess FileModel fileModel;
    @AutoAccess CommitFile commitFile;
    @AutoAccess String title;
    @AutoAccess String source;
    @AutoAccess String imageUrl;

    /** The text of the file (HTML for Markdown), null until it came. */
    @Nullable private String fileText;
    @Nullable private Disposable loading;
    @Nullable private Disposable lookup;

    @AutoAccess boolean wrap = false;
    //store scroll y percent, recover position when needed
    @AutoAccess float scrollYPercent = 0;

    @NonNull
    public static ViewerFragment createForHtml(@NonNull String title, @NonNull String htmlSource) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.HtmlSource)
                .put("title", title).put("source", htmlSource).build());
        return fragment;
    }

    @NonNull
    public static ViewerFragment createForMd(@NonNull String title, @NonNull String mdSource) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.MarkDown)
                .put("title", title).put("source", mdSource).build());
        return fragment;
    }

    @NonNull
    public static ViewerFragment createForCode(@NonNull String fileName, @NonNull String source) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.Code)
                .put("title", fileName).put("source", source).build());
        return fragment;
    }

    @NonNull
    public static ViewerFragment createForImage(@NonNull String title, @NonNull String imageUrl) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.Image)
                .put("title", title).put("imageUrl", imageUrl).build());
        return fragment;
    }

    @NonNull
    public static ViewerFragment create(@NonNull FileModel fileModel) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.RepoFile)
                .put("fileModel", fileModel).build());
        return fragment;
    }

    @NonNull
    public static ViewerFragment createForDiff(@NonNull CommitFile commitFile) {
        ViewerFragment fragment = new ViewerFragment();
        fragment.setArguments(BundleHelper.builder().put("viewerType", ViewerActivity.ViewerType.DiffFile)
                .put("commitFile", commitFile).build());
        return fragment;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.fragment_viewer;
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        wrap = PrefUtils.isCodeWrap();
        loader.setVisibility(View.VISIBLE);
        loader.setIndeterminate(true);
    }

    @Nullable
    @Override
    protected MenuProvider menuProvider() {
        // the items belong to the screen's menu, this page shows and handles them
        return new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
            }

            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                prepareMenu(menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                return onItemSelected(item);
            }
        };
    }

    private void prepareMenu(@NonNull Menu menu) {
        MenuItem menuItem = menu.findItem(R.id.action_wrap_lines);
        MenuItem menuItemDownload = menu.findItem(R.id.action_download);
        MenuItem menuItemViewFile = menu.findItem(R.id.action_view_file);
        MenuItem menuItemRefresh = menu.findItem(R.id.action_refresh);
        if(ViewerActivity.ViewerType.RepoFile.equals(viewerType)) {
            menuItem.setVisible(GitHubHelper.isCode(fileModel.getUrl()) && !StringUtils.isBlank(fileText));
            menuItem.setChecked(wrap);
            menuItemDownload.setVisible(!StringUtils.isBlank(fileModel.getDownloadUrl()));
            menuItemViewFile.setVisible(false);
            menuItemRefresh.setVisible(true);
        } else if(ViewerActivity.ViewerType.DiffFile.equals(viewerType)){
            menuItem.setVisible(true);
            menuItem.setChecked(wrap);
            menuItemDownload.setVisible(false);
            menuItemViewFile.setVisible(true);
            menuItemRefresh.setVisible(false);
        } else if(ViewerActivity.ViewerType.Image.equals(viewerType)) {
            menuItem.setVisible(false);
            menuItemViewFile.setVisible(false);
            menuItemRefresh.setVisible(false);
        }
    }

    private boolean onItemSelected(@NonNull MenuItem item) {
        if(item.getItemId() == R.id.action_wrap_lines){
            item.setChecked(!item.isChecked());
            wrap = item.isChecked();
            PrefUtils.set(PrefUtils.CODE_WRAP, wrap);
            if(ViewerActivity.ViewerType.RepoFile.equals(viewerType)){
                loadCode(fileText, GitHubHelper.getExtension(fileModel.getUrl()));
            } else if(ViewerActivity.ViewerType.DiffFile.equals(viewerType)){
                loadDiffFile(commitFile.getPatch());
            }
            return true;
        } else if(item.getItemId() == R.id.action_refresh){
            refresh();
            return true;
        }
        return false;
    }

    private void loadImageUrl(@NonNull String url) {
        hideFileProblem();
        webView.loadImage(url);
        webView.setContentChangedListener(this);
    }

    private void loadMdText(@NonNull String text, @Nullable String baseUrl) {
        hideFileProblem();
        webView.setMdSource(text, baseUrl);
        webView.setContentChangedListener(this);
        loader.setVisibility(View.VISIBLE);
        loader.setIndeterminate(false);
    }

    private void loadCode(@NonNull String text, @Nullable String extension) {
        hideFileProblem();
        webView.setCodeSource(text, wrap, extension);
        webView.setContentChangedListener(this);
        getActivity().invalidateOptionsMenu();
        loader.setVisibility(View.VISIBLE);
        loader.setIndeterminate(false);
    }

    private void loadDiffFile(@Nullable String text) {
        if (StringUtils.isBlank(text)) {
            loader.setVisibility(View.GONE);
            showFileProblem(getString(R.string.viewer_no_diff), null, null, commitFile.getBlobUrl());
            return;
        }
        webView.setDiffFileSource(text, wrap);
        webView.setContentChangedListener(this);
        getActivity().invalidateOptionsMenu();
        loader.setVisibility(View.VISIBLE);
        loader.setIndeterminate(false);
    }

    private void showFileProblem(@NonNull String text, @Nullable String actionLabel,
                                @Nullable Runnable action, @Nullable String browserUrl) {
        if (problemLayout == null) return;
        problemText.setText(text);
        if (actionLabel != null && action != null) {
            problemAction.setText(actionLabel);
            problemAction.setOnClickListener(v -> action.run());
            problemAction.setVisibility(View.VISIBLE);
        } else {
            problemAction.setVisibility(View.GONE);
        }
        if (browserUrl != null) {
            problemBrowser.setOnClickListener(v -> AppOpener.openInCustomTabsOrBrowser(
                    getActivity(), browserUrl));
            problemBrowser.setVisibility(View.VISIBLE);
        } else {
            problemBrowser.setVisibility(View.GONE);
        }
        problemLayout.setVisibility(View.VISIBLE);
    }

    private void hideFileProblem() {
        if (problemLayout != null) problemLayout.setVisibility(View.GONE);
    }

    private void openFile(@NonNull FileModel file) {
        if (getActivity() == null) return;
        String repoName = getActivity().getIntent() == null ? null
                : getActivity().getIntent().getStringExtra("repoName");
        ViewerActivity.show(getActivity(), file, repoName);
        getActivity().finish();
    }

    private boolean missing;
    /** The page says that there is no network: it loads when there is one. */
    private boolean offline;
    private final Runnable whenOnline = () -> {
        if (offline && getView() != null) load(false);
    };

    @Override
    public void onStart() {
        super.onStart();
        NetHelper.INSTANCE.addOnline(whenOnline);
    }

    @Override
    public void onStop() {
        NetHelper.INSTANCE.removeOnline(whenOnline);
        super.onStop();
    }

    private void showWaiting() {
        hideFileProblem();
        loader.setVisibility(View.VISIBLE);
        loader.setIndeterminate(true);
    }

    // ---- a file of a repository

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        switch (viewerType) {
            case RepoFile: load(true); break;
            case DiffFile: loadDiffFile(commitFile.getPatch()); break;
            case Image: loadImageUrl(imageUrl); break;
            case Code: loadCode(source, GitHubHelper.getExtension(title)); break;
            default: loadMdText(source, null); break;
        }
    }

    /** @param keptFirst a file seen before is shown at once, and again if it is another one now */
    private void load(boolean keptFirst) {
        String url = fileModel.getUrl();
        if (StringUtils.isBlank(url) || StringUtils.isBlank(fileModel.getHtmlUrl()) || GitHubHelper.isArchive(url)) {
            loader.setVisibility(View.GONE);
            pullDone();
            showFileProblem(getString(StringUtils.isBlank(url) || !GitHubHelper.isArchive(url)
                    ? R.string.url_invalid : R.string.view_archive_file_error), null, null, fileModel.getHtmlUrl());
            return;
        }
        if (GitHubHelper.isImage(url)) {
            loadPicture(url);
            return;
        }
        offline = false;
        stopLoading();
        showWaiting();
        RepoService service = GitHubApi.service(RepoService.class);
        boolean markdown = GitHubHelper.isMarkdown(url);
        fileText = keptFirst ? null : fileText;
        loading = Loads.of(force -> Loads.text(markdown ? service.getFileAsHtmlStream(force, url)
                        : service.getFileAsStream(force, url)), keptFirst)
                .distinctUntilChanged((kept, now) -> Objects.equals(kept.body(), now.body()))
                .subscribe(answer -> {
                    missing = false;
                    fileText = answer.body();
                    if (markdown) loadMdText(fileText, fileModel.getHtmlUrl());
                    else loadCode(fileText, GitHubHelper.getExtension(url));
                }, error -> {
                    loader.setVisibility(View.GONE);
                    pullDone();
                    if (fileText != null && isOffline(error)) {
                        // the kept file stays; only a reload the user asked for says why
                        if (!keptFirst) showErrorToast(ErrorTexts.of(error));
                        return;
                    }
                    explain(error);
                });
    }

    /**
     * GitHub names an address for the picture that also works for a private repository, but
     * only for some minutes: it is asked for each time. Or it says why there is none.
     */
    private void loadPicture(@NonNull String url) {
        stopLoading();
        showWaiting();
        loading = Loads.of(force -> GitHubApi.service(RepoService.class).getFileInfo(true, url), false)
                .subscribe(answer -> {
                    String address = answer.body().getDownloadUrl();
                    if (!StringUtils.isBlank(address)) {
                        loadImageUrl(address);
                        return;
                    }
                    loader.setVisibility(View.GONE);
                    showFileProblem(getString(R.string.url_invalid), null, null, fileModel.getHtmlUrl());
                }, error -> {
                    loader.setVisibility(View.GONE);
                    pullDone();
                    explain(error);
                });
    }

    private void stopLoading() {
        if (loading != null) loading.dispose();
        if (lookup != null) lookup.dispose();
    }

    @Override
    public void onDestroyView() {
        stopLoading();
        super.onDestroyView();
    }

    /** Network trouble (no answer from GitHub), not an answer that says "no". */
    private static boolean isOffline(@NonNull Throwable error) {
        Throwable t = error;
        for (int i = 0; t != null && i < 10; i++, t = t.getCause()) {
            if (t instanceof UnknownHostException || t instanceof SocketTimeoutException
                    || t instanceof ConnectException || t instanceof NoRouteToHostException
                    || t instanceof SSLException) {
                return true;
            }
            if (t instanceof HttpError && !(t instanceof HttpPageNoFoundError)
                    && ((HttpError) t).getErrorCode() == HttpErrorCode.NO_CACHE_AND_NETWORK) {
                return true;
            }
        }
        return false;
    }

    /** A file that could not be loaded: the reason in the page, and what can be done. */
    private void explain(@NonNull Throwable error) {
        missing = error instanceof HttpPageNoFoundError;
        offline = isOffline(error);
        requireActivity().invalidateOptionsMenu();
        String htmlUrl = fileModel.getHtmlUrl();
        GitHubLinks.Blob blob = GitHubLinks.blob(htmlUrl);
        if (isOffline(error)) {
            showFileProblem(getString(R.string.viewer_offline), getString(R.string.splash_try_again),
                    () -> load(false), null);
        } else if (!(error instanceof HttpPageNoFoundError)) {
            showFileProblem(getString(R.string.viewer_load_failed, ErrorTexts.of(error)),
                    getString(R.string.splash_try_again), () -> load(false), htmlUrl);
        } else if (blob == null) {
            showFileProblem(getString(R.string.viewer_no_file_plain, fileModel.getPath() != null
                    ? fileModel.getPath() : fileModel.getName()), null, null, htmlUrl);
        } else {
            showWaiting();
            lookup = Single.fromCallable(() -> BlobLookup.resolve(blob))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(answer -> {
                        loader.setVisibility(View.GONE);
                        explain(blob, answer);
                    }, failed -> {
                        loader.setVisibility(View.GONE);
                        if (failed instanceof HttpPageNoFoundError) { // never asked twice
                            showFileProblem(getString(R.string.viewer_load_failed, ErrorTexts.of(failed)),
                                    null, null, htmlUrl);
                        } else {
                            explain(failed);
                        }
                    });
        }
    }

    /** GitHub has no such file: there is nothing to edit. */
    public boolean isMissing() {
        return missing;
    }

    private void explain(@NonNull GitHubLinks.Blob blob, @NonNull BlobLookup.Answer answer) {
        String repoName = blob.owner + "/" + blob.repo;
        if (answer.noRepo) {
            showFileProblem(getString(R.string.viewer_no_repo, repoName), null, null, blob.htmlUrl());
            return;
        }
        List<String> s = answer.segments;
        if (answer.refLength > 0) {
            String ref = BlobRefs.join(s, 0, answer.refLength);
            if (!ref.equals(blob.ref)) {
                // the branch name has a "/" in it: the same link, read correctly
                openFile(BlobLookup.fileAt(blob, ref, BlobRefs.join(s, answer.refLength, s.size())));
                return;
            }
        }
        String text = answer.refLength > 0 || BlobRefs.looksLikeSha(blob.ref)
                ? getString(R.string.viewer_no_file, blob.path, blob.ref, repoName)
                : getString(R.string.viewer_no_ref, blob.ref + "/" + blob.path, repoName);
        String defaultBranch = answer.defaultBranch;
        if (defaultBranch == null || defaultBranch.equals(blob.ref)) {
            showFileProblem(text, null, null, blob.htmlUrl());
        } else {
            showFileProblem(text, getString(R.string.viewer_open_default_branch),
                    () -> openFile(BlobLookup.fileAt(blob, defaultBranch, blob.path)), blob.htmlUrl());
        }
    }

    // ---- page

    public void refresh() {
        load(false);
    }

    /** Pull down reloads a file of a repository (other kinds of pages have nothing to reload). */
    @Override
    protected PullRefresh createPullRefresh(@NonNull View root) {
        if (!ViewerActivity.ViewerType.RepoFile.equals(viewerType)) {
            return null;
        }
        return PullRefresh.wrap(root, this::refresh).scrollTarget(webView).follow(loader);
    }

    @Override
    public void onContentChanged(int progress) {
        if (loader != null) {
            loader.setProgress(progress);
            if (progress == 100) {
                loader.setVisibility(View.GONE);
                //delay 300 mills, in case of content height unavailable
                webView.postDelayed(() -> {
                    if(webView == null) return;
                    int scrollY = (int) (webView.getContentHeight() * scrollYPercent);
                    webView.scrollTo(0, scrollY);
                }, 300);
            }
        }
    }

    @Override
    public void onScrollChanged(boolean reachedTop, int scroll) {

    }

    @Override
    public void scrollToTop() {
        super.scrollToTop();
        webView.scrollTo(0, 0);
    }

    @Override
    public void onPause() {
        super.onPause();
        if(webView != null){
            int scrollY = webView.getScrollY();
            scrollYPercent = scrollY * 1.0f / webView.getContentHeight();
        }
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        webView = root.findViewById(R.id.web_view);
        loader = root.findViewById(R.id.loader);
        problemLayout = root.findViewById(R.id.problem_layout);
        problemText = root.findViewById(R.id.problem_text);
        problemAction = root.findViewById(R.id.problem_action);
        problemBrowser = root.findViewById(R.id.problem_browser);
    }
}
