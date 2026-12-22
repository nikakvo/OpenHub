package com.thirtydegreesray.openhub.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.ReleaseService;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.error.HttpPageNoFoundError;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.mvp.model.ReleaseAsset;
import com.thirtydegreesray.openhub.mvp.model.UploadItem;
import com.thirtydegreesray.openhub.service.UploadService;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.DownloadSourceDialog;
import com.thirtydegreesray.openhub.ui.widget.LoadFailed;
import com.thirtydegreesray.openhub.ui.widget.RepoLink;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenPopupMenu;
import com.thirtydegreesray.openhub.ui.widget.TextInputDialog;
import com.thirtydegreesray.openhub.ui.widget.webview.CodeWebView;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.Checksums;
import com.thirtydegreesray.openhub.util.ContentFiles;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.MarkdownHtml;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.ReleaseChanges;
import com.thirtydegreesray.openhub.util.ReleaseFiles;
import com.thirtydegreesray.openhub.util.RepoAccess;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;
import retrofit2.Response;


/**
 * Created by ThirtyDegreesRay on 2017/9/16 13:13:46
 *
 * One release: notes, assets, and for maintainers edit / publish / upload / delete.
 */

public class ReleaseInfoActivity extends BaseActivity {

    public static void show(Activity activity, @NonNull String owner, @NonNull String repoName,
                            @NonNull String tagName) {
        Intent intent = createIntent(activity, owner, repoName, tagName);
        activity.startActivity(intent);
    }

    public static void show(Activity activity, @NonNull String owner,
                            @NonNull String repoName, @Nullable Release release) {
        Intent intent = new Intent(activity, ReleaseInfoActivity.class);
        intent.putExtras(BundleHelper.builder().put("release", release)
                .put("owner", owner).put("repoName", repoName).build());
        activity.startActivity(intent);
    }

    /** Opens the newest release of the repository (not drafts or pre-releases). */
    public static void showLatest(Activity activity, @NonNull String owner, @NonNull String repoName) {
        Intent intent = new Intent(activity, ReleaseInfoActivity.class);
        intent.putExtras(BundleHelper.builder().put("owner", owner).put("repoName", repoName)
                .put("latest", true).build());
        activity.startActivity(intent);
    }

    public static Intent createIntent(Activity activity, @NonNull String owner, @NonNull String repoName,
                                      @NonNull String tagName) {
        return new Intent(activity, ReleaseInfoActivity.class)
                .putExtras(BundleHelper.builder()
                        .put("tagName", tagName)
                        .put("owner", owner)
                        .put("repoName", repoName).build());
    }

    @AutoAccess String owner;
    @AutoAccess String repoName;
    @AutoAccess String tagName;
    /** Opens a release by id, e.g. a draft (drafts have no tag page) from an upload notification. */
    @AutoAccess String releaseId;
    @AutoAccess Release release;
    /** Open the newest release instead of a given tag. */
    @AutoAccess boolean latest;
    /** The user has push access: may edit, publish and delete. */
    @AutoAccess boolean canEdit;
    /** Id of the repository's Latest release, for the badge. */
    @AutoAccess String latestId;

    /** ReleaseChanges when the shown release was loaded, 0 = not yet. */
    private long loadedStamp;
    @Nullable private Disposable loading;
    @Nullable private Disposable latestLookup;
    private final CompositeDisposable work = new CompositeDisposable();

    NestedScrollView scrollView;
    CodeWebView webView;
    ImageView userAvatar;
    TextView userName;
    TextView releaseTitle;
    TextView releaseTag;
    View badges;
    TextView badgeDraft;
    TextView badgePreRelease;
    TextView badgeLatest;
    View assetsSection;
    TextView assetsTitle;
    LinearLayout assetsList;
    FloatingActionButton downloadBn;
    ProgressBar loader;

    private final ActivityResultLauncher<Intent> filePicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    onFilesPicked(ContentFiles.fromPickerResult(this, result.getData()));
                }
            });

    private final ActivityResultLauncher<Intent> editor = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) load(false);
            });

    // ---- loading

    @NonNull
    private static RepoService repos() {
        return GitHubApi.service(RepoService.class);
    }

    @NonNull
    private static ReleaseService releases() {
        return GitHubApi.service(ReleaseService.class);
    }

    /** The shown release again from GitHub; before that the one the screen was opened for. */
    private void load(boolean keptFirst) {
        load(keptFirst, release == null);
    }

    /** @param asOpened what the screen was opened for, e.g. whatever is the newest by now */
    private void load(boolean keptFirst, boolean asOpened) {
        LoadFailed.hide(this);
        loader.setVisibility(View.VISIBLE);
        if (loading != null) loading.dispose();
        long stamp = ReleaseChanges.stamp();
        loading = Loads.of(force -> request(force, asOpened), keptFirst)
                .subscribe(answer -> {
                    release = answer.body();
                    loadedStamp = stamp;
                    showRelease(release);
                }, error -> {
                    loader.setVisibility(View.GONE);
                    if (error instanceof HttpPageNoFoundError) {
                        showInfoToast(getString(release == null && newest() ? R.string.no_releases
                                : R.string.release_gone));
                        finish();
                    } else if (release == null) {
                        LoadFailed.show(this, ErrorTexts.of(error), () -> load(false));
                    } else {
                        showErrorToast(ErrorTexts.of(error));
                    }
                }, () -> loader.setVisibility(View.GONE));
    }

    /** The screen shows whatever release is the newest. */
    private boolean newest() {
        return latest && tagName == null && StringUtils.isBlank(releaseId);
    }

    @NonNull
    private Observable<Response<Release>> request(boolean forceNetwork, boolean asOpened) {
        if (asOpened && newest()) return repos().getLatestRelease(forceNetwork, owner, repoName);
        String id = release != null ? release.getId() : releaseId;
        // by id a draft is found too; its state must be the one of now
        return StringUtils.isBlank(id) ? repos().getReleaseByTagName(forceNetwork, owner, repoName, tagName)
                : releases().getRelease(true, owner, repoName, id);
    }

    private void loadAccess() {
        work.add(Loads.of(force -> repos().getRepoInfo(force, owner, repoName), true)
                .subscribe(answer -> {
                    boolean edit = RepoAccess.canPush(answer.body());
                    if (edit == canEdit) return;
                    canEdit = edit;
                    if (release != null) showAssets(release);
                    invalidateOptionsMenu();
                }, error -> { })); // without an answer nothing is offered
    }

    /** Which release carries the Latest badge; a 404 = the repository has none. */
    private void loadLatestId() {
        if (latestLookup != null) latestLookup.dispose();
        latestLookup = Loads.of(force -> releases().getLatestRelease(true, owner, repoName), false)
                .subscribe(answer -> showLatestId(answer.body().getId()), error -> {
                    if (error instanceof HttpPageNoFoundError) showLatestId(null);
                });
    }

    private void showLatestId(@Nullable String id) {
        if (Objects.equals(id, latestId)) return;
        latestId = id;
        if (release != null) showBadges(release);
    }

    private boolean isLatest() {
        return release != null && latestId != null && latestId.equals(release.getId());
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.dispose();
        if (latestLookup != null) latestLookup.dispose();
        work.clear();
        super.onDestroy();
    }

    // ---- changes (push access)

    /** What GitHub answers is shown only after it accepted the change. */
    private <T> void change(@NonNull Callable<T> request, @NonNull Consumer<T> done) {
        showProgressDialog(getString(R.string.please_wait));
        work.add(Single.fromCallable(request)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(answer -> {
                    dismissProgressDialog();
                    ReleaseChanges.markChanged();
                    done.accept(answer);
                }, error -> {
                    dismissProgressDialog();
                    showErrorToast(ErrorTexts.of(error));
                }));
    }

    /** Publishes a draft. It becomes the Latest release unless it is a pre-release. */
    private void publish(@NonNull Release draft) {
        Map<String, Object> body = new HashMap<>();
        body.put("draft", false);
        body.put("make_latest", draft.isPreRelease() ? "false" : "true");
        change(() -> GitHubApi.call(releases().updateRelease(owner, repoName, draft.getId(), body)), updated -> {
            showSuccessToast(getString(R.string.release_published, updated.getTagName()));
            load(false);
            loadLatestId();
        });
    }

    private void makeLatest(@NonNull Release published) {
        Map<String, Object> body = new HashMap<>();
        body.put("make_latest", "true");
        change(() -> GitHubApi.call(releases().updateRelease(owner, repoName, published.getId(), body)), updated -> {
            showSuccessToast(getString(R.string.release_now_latest, updated.getTagName()));
            load(false);
            loadLatestId();
        });
    }

    private void delete(@NonNull Release release, boolean alsoTag) {
        String tag = release.getTagName();
        change(() -> {
            GitHubApi.call(releases().deleteRelease(owner, repoName, release.getId()));
            if (!alsoTag || release.isDraft() || StringUtils.isBlank(tag)) return "";
            try {
                GitHubApi.call(releases().deleteTag(owner, repoName, Uri.encode(tag, "/")));
                return "";
            } catch (IOException e) {
                return ErrorTexts.of(e); // the release is gone all the same
            }
        }, tagError -> {
            if (tagError.isEmpty()) showSuccessToast(getString(R.string.release_deleted));
            else showWarningToast(getString(R.string.release_deleted_tag_kept, tag, tagError));
            finish();
        });
    }

    private void deleteAsset(@NonNull ReleaseAsset asset) {
        change(() -> {
            GitHubApi.call(releases().deleteAsset(owner, repoName, asset.getId()));
            return true;
        }, done -> {
            showSuccessToast(getString(R.string.release_asset_deleted, asset.getName()));
            load(false);
        });
    }

    private void renameAsset(@NonNull ReleaseAsset asset, @NonNull String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        change(() -> GitHubApi.call(releases().updateAsset(owner, repoName, asset.getId(), body)),
                updated -> load(false));
    }

    // ---- what is shown

    private void showRelease(@NonNull Release release) {
        downloadBn.setVisibility(release.isDraft() ? View.GONE : View.VISIBLE);
        setToolbarTitle(StringUtils.isBlank(release.getTagName())
                        ? getString(R.string.release_draft_badge) : release.getTagName(),
                owner.concat("/").concat(repoName));
        // GitHub's rendered HTML when we have it; a just-saved release only has the Markdown
        String body = !StringUtils.isBlank(release.getBodyHtml()) ? release.getBodyHtml()
                : StringUtils.isBlank(release.getBody()) ? "" : MarkdownHtml.render(release.getBody());
        webView.setMdSource(body, null);

        if (release.getAuthor() != null) {
            GlideApp.with(getActivity())
                    .load(release.getAuthor().getAvatarUrl())
                    .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                    .into(userAvatar);
            String time = release.getDisplayDate() == null ? ""
                    : StringUtils.getNewsTimeStr(getActivity(), release.getDisplayDate());
            String action = getString(release.isDraft() ? R.string.release_drafted_this : R.string.released_this);
            String timeStr = time.contains("-")
                    ? action.concat(" ").concat(getString(R.string.on)).concat(" ").concat(time)
                    : action.concat(" ").concat(time);
            String login = release.getAuthor().getLogin();
            SpannableStringBuilder spannable = new SpannableStringBuilder(login.concat(" ").concat(timeStr));
            spannable.setSpan(new ForegroundColorSpan(ViewUtils.getAccentColor(getActivity())),
                    0, login.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            userName.setText(spannable);
        }

        String name = release.getName();
        boolean showTitle = !StringUtils.isBlank(name) && !name.equals(release.getTagName());
        releaseTitle.setText(showTitle ? name : "");
        releaseTitle.setVisibility(showTitle ? View.VISIBLE : View.GONE);
        boolean hasTag = !StringUtils.isBlank(release.getTagName());
        releaseTag.setText(hasTag ? release.getTagName() : "");
        RepoLink.icon(releaseTag, R.drawable.ic_tag);
        releaseTag.setVisibility(hasTag ? View.VISIBLE : View.GONE);

        showBadges(release);
        showAssets(release);
    }

    private void showBadges(@NonNull Release release) {
        badgeDraft.setVisibility(release.isDraft() ? View.VISIBLE : View.GONE);
        badgePreRelease.setVisibility(release.isPreRelease() ? View.VISIBLE : View.GONE);
        badgeLatest.setVisibility(isLatest() ? View.VISIBLE : View.GONE);
        badges.setVisibility(release.isDraft() || release.isPreRelease() || isLatest()
                ? View.VISIBLE : View.GONE);
        invalidateOptionsMenu();
    }

    private void showAssets(@NonNull Release release) {
        assetsList.removeAllViews();
        List<ReleaseAsset> assets = release.getAssets();
        if (assets == null || assets.isEmpty()) {
            assetsSection.setVisibility(View.GONE);
            return;
        }
        assetsSection.setVisibility(View.VISIBLE);
        assetsTitle.setText(getString(R.string.release_assets_count, assets.size()));
        LayoutInflater inflater = LayoutInflater.from(this);
        for (ReleaseAsset asset : assets) {
            View row = inflater.inflate(R.layout.layout_item_release_asset, assetsList, false);
            ((TextView) row.findViewById(R.id.asset_name)).setText(asset.getName());
            ((TextView) row.findViewById(R.id.asset_meta)).setText(assetMeta(asset));
            View action = row.findViewById(R.id.asset_action_bn);
            action.setVisibility(canEdit ? View.VISIBLE : View.GONE);
            action.setOnClickListener(v -> showAssetMenu(v, asset));
            View edit = row.findViewById(R.id.asset_edit_bn);
            edit.setVisibility(canEdit ? View.VISIBLE : View.GONE);
            edit.setOnClickListener(v -> renameAsset(asset));
            row.findViewById(R.id.asset_download_bn).setOnClickListener(v -> download(asset));
            row.setOnClickListener(v -> download(asset));
            row.setOnLongClickListener(v -> {
                showCopyMenu(v, asset);
                return true;
            });
            assetsList.addView(row);
        }
    }

    @NonNull
    private String assetMeta(@NonNull ReleaseAsset asset) {
        StringBuilder meta = new StringBuilder(StringUtils.getSizeString(asset.getSize()));
        if (!release.isDraft()) {
            meta.append(" · ").append(getResources().getQuantityString(R.plurals.release_downloads,
                    asset.getDownloadCount(), asset.getDownloadCount()));
        }
        if (!"uploaded".equals(asset.getState())) {
            meta.append(" · ").append(getString(R.string.release_asset_incomplete));
        }
        if (!StringUtils.isBlank(asset.getLabel())) meta.append(" · ").append(asset.getLabel());
        String sha = Checksums.sha256Of(asset.getDigest());
        if (sha != null) meta.append(" · SHA-256 ").append(Checksums.shortForm(sha)).append('…');
        return meta.toString();
    }

    /** Long-press on a file: copy its link or its SHA-256 (to compare it elsewhere). */
    private void showCopyMenu(@NonNull View anchor, @NonNull ReleaseAsset asset) {
        String sha = Checksums.sha256Of(asset.getDigest());
        if (sha == null) {
            AppUtils.copyToClipboard(this, asset.getDownloadUrl());
            return;
        }
        PopupMenu popup = new ScreenPopupMenu(this, anchor, android.view.Gravity.NO_GRAVITY,
                R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 1, 0, R.string.copy_link);
        popup.getMenu().add(0, 2, 1, R.string.copy_sha256);
        popup.setOnMenuItemClickListener(item -> {
            AppUtils.copyToClipboard(this, item.getItemId() == 2 ? sha : asset.getDownloadUrl());
            return true;
        });
        popup.show();
    }

    private void download(@NonNull ReleaseAsset asset) {
        ReleaseFiles.download(this, release, asset);
    }

    private void renameAsset(@NonNull ReleaseAsset asset) {
        TextInputDialog.show(this, R.string.release_rename_file, R.string.release_file_name,
                asset.getName(), true, name -> {
                    String clean = ContentFiles.assetName(name);
                    if (!clean.equals(asset.getName())) renameAsset(asset, clean);
                });
    }

    private void showAssetMenu(@NonNull View anchor, @NonNull ReleaseAsset asset) {
        PopupMenu popup = new ScreenPopupMenu(this, anchor, android.view.Gravity.NO_GRAVITY,
                R.attr.popup_menu_theme, 0);
        popup.getMenu().add(0, 1, 0, R.string.rename);
        popup.getMenu().add(0, 2, 1, R.string.copy_link);
        String sha = Checksums.sha256Of(asset.getDigest());
        if (sha != null) popup.getMenu().add(0, 4, 2, R.string.copy_sha256);
        popup.getMenu().add(0, 3, 3, R.string.delete);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                renameAsset(asset);
            } else if (item.getItemId() == 4) {
                AppUtils.copyToClipboard(this, sha);
            } else if (item.getItemId() == 2) {
                AppUtils.copyToClipboard(this, asset.getDownloadUrl());
            } else if (item.getItemId() == 3) {
                new ScreenDialog.Builder(this)
                        .setTitle(R.string.release_delete_file)
                        .setMessage(getString(R.string.release_delete_file_message, asset.getName()))
                        .setPositiveButton(R.string.delete, (d, w) -> deleteAsset(asset))
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            }
            return true;
        });
        popup.show();
    }

    @Nullable
    @Override
    protected int getContentView() {
        return R.layout.activity_release_info;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        String title = release == null ? tagName : release.getTagName();
        setToolbarTitle(title == null ? getString(R.string.latest_release) : title,
                owner.concat("/").concat(repoName));
        RepoLink.show(findViewById(R.id.repo_link), owner, repoName);
        downloadBn.setVisibility(View.GONE);
        setToolbarScrollAble(true);
        PullRefresh.wrap(scrollView, () -> {
            load(false, true);
            loadLatestId();
        }).follow(loader);
        if (release != null) {
            loadedStamp = ReleaseChanges.stamp();
            showRelease(release);
        }
        // the list loads releases as rendered HTML only: the full, current copy has "body"
        if (release == null || release.getBody() == null) load(true);
        loadAccess();
        loadLatestId();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ReleaseChanges.listen(onChanged);
        followChanges();
    }

    @Override
    protected void onPause() {
        ReleaseChanges.unlisten(onChanged);
        super.onPause();
    }

    /** An upload ended (and published the release) while the page is open. */
    private final Runnable onChanged = () -> runOnUiThread(this::followChanges);

    private void followChanges() {
        if (isDestroyed() || release == null || !ReleaseChanges.changedSince(loadedStamp)) return;
        load(false);
        loadLatestId();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_release_info, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        boolean edit = canEdit && release != null;
        boolean draft = release != null && release.isDraft();
        menu.findItem(R.id.action_edit_release).setVisible(edit);
        menu.findItem(R.id.action_publish_release).setVisible(edit && draft);
        menu.findItem(R.id.action_make_latest).setVisible(edit && !draft
                && !release.isPreRelease() && !isLatest());
        menu.findItem(R.id.action_upload_assets).setVisible(edit);
        menu.findItem(R.id.action_update_checksums).setVisible(edit
                && release.getAssets() != null && !release.getAssets().isEmpty());
        menu.findItem(R.id.action_delete_release).setVisible(edit);
        menu.findItem(R.id.action_share_release).setVisible(release != null && !draft);
        menu.findItem(R.id.action_release_in_browser).setVisible(release != null);
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (release == null) return super.onOptionsItemSelected(item);
        if (id == R.id.action_edit_release) {
            editor.launch(EditReleaseActivity.editIntent(this, owner,
                    repoName, release));
            return true;
        } else if (id == R.id.action_publish_release) {
            confirmPublish(release);
            return true;
        } else if (id == R.id.action_make_latest) {
            makeLatest(release);
            return true;
        } else if (id == R.id.action_upload_assets) {
            filePicker.launch(ContentFiles.pickerIntent());
            return true;
        } else if (id == R.id.action_update_checksums) {
            UploadService.writeChecksums(this, owner, repoName, release);
            showInfoToast(getString(R.string.checksums_started));
            return true;
        } else if (id == R.id.action_delete_release) {
            confirmDelete(release);
            return true;
        } else if (id == R.id.action_share_release) {
            AppOpener.shareText(this, releaseUrl(release));
            return true;
        } else if (id == R.id.action_release_in_browser) {
            AppOpener.openInCustomTabsOrBrowser(this, releaseUrl(release));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @NonNull
    private String releaseUrl(@NonNull Release release) {
        if (!StringUtils.isBlank(release.getHtmlUrl())) return release.getHtmlUrl();
        String base = AppConfig.GITHUB_BASE_URL + owner + "/" + repoName;
        return StringUtils.isBlank(release.getTagName()) ? base + "/releases"
                : base + "/releases/tag/" + release.getTagName();
    }

    private void confirmPublish(@NonNull Release release) {
        int pending = 0;
        if (release.getAssets() != null) {
            for (ReleaseAsset asset : release.getAssets()) {
                if (!"uploaded".equals(asset.getState())) pending++;
            }
        }
        String message = getString(R.string.release_publish_message, release.getTagName());
        if (pending > 0) message += "\n\n" + getString(R.string.release_publish_incomplete_files);
        new ScreenDialog.Builder(this)
                .setTitle(R.string.release_publish)
                .setMessage(message)
                .setPositiveButton(R.string.release_publish, (d, w) -> publish(release))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmDelete(@NonNull Release release) {
        AlertDialog.Builder builder = new ScreenDialog.Builder(this)
                .setTitle(R.string.release_delete)
                .setNegativeButton(R.string.cancel, null);
        String title = StringUtils.isBlank(release.getTagName())
                ? getString(R.string.release_draft_badge) : release.getTagName();
        builder.setMessage(getString(R.string.release_delete_message, title));
        final CheckBox deleteTag;
        if (!release.isDraft() && !StringUtils.isBlank(release.getTagName())) {
            deleteTag = new CheckBox(builder.getContext());
            deleteTag.setText(getString(R.string.release_delete_tag_too, release.getTagName()));
            FrameLayout frame = new FrameLayout(this);
            int pad = getResources().getDimensionPixelSize(R.dimen.spacing_large);
            frame.setPadding(pad, pad / 2, pad, 0);
            frame.addView(deleteTag);
            builder.setView(frame);
        } else {
            deleteTag = null;
        }
        builder.setPositiveButton(R.string.delete, (d, w) ->
                delete(release, deleteTag != null && deleteTag.isChecked()));
        builder.show();
    }

    private void onFilesPicked(@NonNull ArrayList<UploadItem> items) {
        if (items.isEmpty() || release == null) return;
        Set<String> existing = new HashSet<>();
        if (release.getAssets() != null) {
            for (ReleaseAsset asset : release.getAssets()) existing.add(asset.getName());
        }
        Set<String> picked = new HashSet<>();
        for (UploadItem item : items) {
            if (existing.contains(item.getName()) || !picked.add(item.getName())) {
                showErrorToast(getString(R.string.upload_name_exists, item.getName()));
                return;
            }
        }
        // a release that already has a SHA256SUMS file keeps it up to date
        boolean checksums = UploadService.checksumsWanted(this)
                || existing.contains(com.thirtydegreesray.openhub.util.ReleaseChecksums.FILE_NAME);
        UploadService.start(this, owner, repoName, release,
                items, false, null, checksums);
        showInfoToast(getResources().getQuantityString(R.plurals.upload_started,
                items.size(), items.size()));
    }

    public void showDownloadDialog() {
        DownloadSourceDialog.show(getActivity(), repoName,
                release.getTagName(), release);
    }

    public void onUserClick() {
        if (release == null || release.getAuthor() == null) return;
        ProfileActivity.show(getActivity(), userAvatar, release.getAuthor().getLogin(),
                release.getAuthor().getAvatarUrl());
    }

    @Override
    protected void onToolbarDoubleClick() {
        super.onToolbarDoubleClick();
        scrollView.scrollTo(0, 0);
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        scrollView = root.findViewById(R.id.scroll_view);
        webView = root.findViewById(R.id.web_view);
        userAvatar = root.findViewById(R.id.user_avatar);
        userName = root.findViewById(R.id.user_name);
        releaseTitle = root.findViewById(R.id.release_title);
        releaseTag = root.findViewById(R.id.release_tag);
        badges = root.findViewById(R.id.badges);
        badgeDraft = root.findViewById(R.id.badge_draft);
        badgePreRelease = root.findViewById(R.id.badge_prerelease);
        badgeLatest = root.findViewById(R.id.badge_latest);
        assetsSection = root.findViewById(R.id.assets_section);
        assetsTitle = root.findViewById(R.id.assets_title);
        assetsList = root.findViewById(R.id.assets_list);
        downloadBn = root.findViewById(R.id.download_bn);
        loader = root.findViewById(R.id.loader);
        ViewUtils.setOnClick(root, R.id.download_bn, v -> showDownloadDialog());
        ViewUtils.setOnClick(root, R.id.user_name, v -> onUserClick());
        ViewUtils.setOnClick(root, R.id.user_avatar, v -> onUserClick());
    }
}
