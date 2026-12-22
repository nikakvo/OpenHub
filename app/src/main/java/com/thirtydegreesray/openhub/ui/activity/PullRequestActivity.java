package com.thirtydegreesray.openhub.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.http.GitDataService;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.PullService;
import com.thirtydegreesray.openhub.http.RepoSettingsService;
import com.thirtydegreesray.openhub.http.RulesetService;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.AttachFlow;
import com.thirtydegreesray.openhub.ui.widget.ComposeDialog;
import com.thirtydegreesray.openhub.ui.widget.RepoLink;
import com.thirtydegreesray.openhub.ui.widget.ReviewDialog;
import com.thirtydegreesray.openhub.ui.widget.ScreenDialog;
import com.thirtydegreesray.openhub.ui.widget.webview.CodeWebView;
import com.thirtydegreesray.openhub.util.AppOpener;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.ArchivedPulls;
import com.thirtydegreesray.openhub.util.AsyncMerge;
import com.thirtydegreesray.openhub.util.AutoMerge;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.CommentDrafts;
import com.thirtydegreesray.openhub.util.CommentQuote;
import com.thirtydegreesray.openhub.util.ErrorTexts;
import com.thirtydegreesray.openhub.util.GraphQl;
import com.thirtydegreesray.openhub.util.Json;
import com.thirtydegreesray.openhub.util.MarkdownHtml;
import com.thirtydegreesray.openhub.util.MergeRules;
import com.thirtydegreesray.openhub.util.PullChanges;
import com.thirtydegreesray.openhub.util.PullLinks;
import com.thirtydegreesray.openhub.util.PullRefresh;
import com.thirtydegreesray.openhub.util.PullStacks;
import com.thirtydegreesray.openhub.util.RepoChanges;
import com.thirtydegreesray.openhub.util.RepoCommitter;
import com.thirtydegreesray.openhub.util.ReviewDrafts;
import com.thirtydegreesray.openhub.util.ReviewThreads;
import com.thirtydegreesray.openhub.util.RuleLabels;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;
import com.thirtydegreesray.openhub.util.richtext.RichText;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * One pull request, like on github.com: Conversation (description, comments and
 * reviews, checks, merge box), Commits and Files changed. Write access merges,
 * closes, reopens, marks ready for review and deletes the branch; everyone who can
 * see it comments and reviews.
 */
public class PullRequestActivity extends BaseActivity {

    private static final Pattern WEB_URL = Pattern.compile(
            "github\\.com/([^/]+)/([^/]+)/pull/(\\d+)");
    private static final Pattern API_URL = Pattern.compile(
            "api\\.github\\.com/repos/([^/]+)/([^/]+)/pulls/(\\d+)");

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String owner, @NonNull String repo,
                                      int number) {
        return new Intent(context, PullRequestActivity.class).putExtras(BundleHelper.builder()
                .put("owner", owner).put("repo", repo).put("number", number).build());
    }

    /** github.com/o/r/pull/12 or api.github.com/repos/o/r/pulls/12; null if it is neither. */
    @Nullable
    public static Intent createIntent(@NonNull Context context, @NonNull String url) {
        Matcher matcher = WEB_URL.matcher(url);
        if (!matcher.find()) {
            matcher = API_URL.matcher(url);
            if (!matcher.find()) return null;
        }
        // .../pull/12/files opens the Files tab, .../pull/12/commits the Commits tab
        return createIntent(context, matcher.group(1), matcher.group(2), Integer.parseInt(matcher.group(3)))
                .putExtra("tab", PullLinks.tab(url));
    }

    @AutoAccess String owner;
    @AutoAccess String repo;
    @AutoAccess int number;
    private final AttachFlow attachFlow = new AttachFlow(this, markdown -> { });

    /** "Attach image or video" of the comment dialogs, for this repository. */
    private AttachFlow attachFlow() {
        attachFlow.setRepository(owner, repo, "https://github.com/" + owner + "/" + repo + "/pull/" + number);
        return attachFlow;
    }
    @AutoAccess int tab;

    private TextView tabConversation;
    private TextView tabCommits;
    private TextView tabFiles;
    private NestedScrollView conversationScroll;
    private NestedScrollView commitsScroll;
    private NestedScrollView filesScroll;
    private TextView titleText;
    private TextView stateText;
    private TextView summaryText;
    private CodeWebView bodyWeb;
    private LinearLayout timeline;
    private View mergeBox;
    private TextView checksStatus;
    private TextView mergeStatus;
    private Button mergeBn;
    private Button autoMergeBn;
    private Button readyBn;
    private Button deleteBranchBn;
    private Button closeBn;
    private LinearLayout commitsList;
    private LinearLayout filesList;
    private TextView filesSummary;
    private ProgressBar loader;
    private View stackBox;
    private TextView stackTitle;
    private LinearLayout stackRows;
    private TextView stackBase;

    private final CompositeDisposable disposables = new CompositeDisposable();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ColorStateList tabNormalColor;

    private JsonObject pull;
    private JsonObject repoJson;
    private boolean commitsLoaded;
    private boolean filesLoaded;
    private boolean mergeableRetried;
    private boolean headBranchExists;
    private final Map<String, Integer> commentsPerFile = new HashMap<>();
    /** Review threads by the id of their first comment (resolved or not). */
    private Map<Long, ReviewThreads.Thread> reviewThreads = new HashMap<>();
    private long loadedStamp;
    /** What the base branch asks for, loaded only while GitHub says merging is blocked. */
    @Nullable private Blocked blocked;
    /** The stack this pull request belongs to, bottom first; null when it is not stacked. */
    @Nullable private List<PullStacks.Entry> stack;
    /** Auto-merge of an open pull request; null when GitHub did not say. */
    @Nullable private AutoMerge autoMerge;
    /** GitHub's search lists this pull request as archived (is:archived; only triage+ can see that). */
    private boolean archived;
    /** After Archive / Unarchive: the state GitHub confirmed, until search shows it (it lags). */
    @Nullable private Boolean expectArchived;
    private boolean archiveRetried;

    @Override
    protected int getContentView() {
        return R.layout.activity_pull_request;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        setToolbarTitle(getString(R.string.pull_title_number, number), owner + "/" + repo);
        RepoLink.show(findViewById(R.id.repo_link), owner, repo);
        tabNormalColor = tabConversation.getTextColors();
        showTab(tab);
        PullRefresh.wrap(conversationScroll, this::pullReload).follow(loader);
        PullRefresh.wrap(commitsScroll, this::pullReload).follow(loader);
        PullRefresh.wrap(filesScroll, this::pullReload).follow(loader);
        load();
    }

    /** Pull down on any tab: the pull request with its comments, commits and files again. */
    private void pullReload() {
        commitsLoaded = false;
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a line comment was written on the diff screen
        if (loadedStamp != 0 && PullChanges.changedSince(loadedStamp)) load();
        updateReviewButton();
    }

    /** "Finish review (3)" while line comments wait in a pending review. */
    private void updateReviewButton() {
        TextView button = findViewById(R.id.review_bn);
        if (button == null) return;
        int pending = ReviewDrafts.count(this, owner, repo, number);
        button.setText(pending > 0 ? getString(R.string.review_finish_count, pending)
                : getString(R.string.pull_review));
        invalidateOptionsMenu();
    }

    @Override
    protected void onDestroy() {
        attachFlow.dispose();
        handler.removeCallbacksAndMessages(null);
        disposables.clear();
        super.onDestroy();
    }

    private PullService pulls() {
        return GitHubApi.service(PullService.class);
    }

    // ---------------------------------------------------------------------------------
    // Tabs
    // ---------------------------------------------------------------------------------

    private void showTab(int index) {
        tab = index;
        conversationScroll.setVisibility(index == 0 && pull != null ? View.VISIBLE
                : index == 0 ? View.INVISIBLE : View.GONE);
        commitsScroll.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        filesScroll.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        styleTab(tabConversation, index == 0);
        styleTab(tabCommits, index == 1);
        styleTab(tabFiles, index == 2);
        if (index == 1 && !commitsLoaded && pull != null) loadCommits();
        if (index == 2 && !filesLoaded && pull != null) loadFiles();
    }

    private void styleTab(@NonNull TextView view, boolean selected) {
        view.setTextColor(selected ? ColorStateList.valueOf(ViewUtils.getAccentColor(this)) : tabNormalColor);
        view.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        if (selected) {
            view.setBackgroundResource(R.drawable.bg_tab_selected);
        } else {
            TypedValue ripple = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            view.setBackgroundResource(ripple.resourceId);
        }
    }

    // ---------------------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------------------

    private void load() {
        loader.setVisibility(View.VISIBLE);
        background(() -> {
            JsonObject p = GitHubApi.call(pulls().getPull(owner, repo, number));
            JsonObject r = GitHubApi.call(GitHubApi.service(RepoSettingsService.class).getRepo(owner, repo));
            List<JsonObject> items = new ArrayList<>();
            JsonArray comments = GitHubApi.call(pulls().getComments(owner, repo, number));
            if (comments != null) for (JsonElement c : comments) items.add(c.getAsJsonObject());
            JsonArray reviews = GitHubApi.call(pulls().getReviews(owner, repo, number));
            if (reviews != null) {
                for (JsonElement e : reviews) {
                    JsonObject review = e.getAsJsonObject();
                    // a review without text and without a verdict is the shell of line comments
                    if ("COMMENTED".equals(Json.str(review, "state")) && Json.str(review, "body").isEmpty()) continue;
                    review.addProperty("created_at", Json.str(review, "submitted_at"));
                    review.addProperty("_review", true);
                    items.add(review);
                }
            }
            List<JsonObject> lineComments = new ArrayList<>();
            for (int page = 1; page <= 30; page++) {
                JsonArray array = GitHubApi.call(pulls().getReviewComments(owner, repo, number, page));
                if (array == null || array.size() == 0) break;
                for (JsonElement e : array) {
                    JsonObject c = e.getAsJsonObject();
                    c.addProperty("_line", true);
                    lineComments.add(c);
                }
                if (array.size() < 100) break;
            }
            items.addAll(lineComments);
            items.sort((a, b) -> Json.str(a, "created_at").compareTo(Json.str(b, "created_at")));
            String checks = checksSummary(Json.str(p, "head.sha"));
            boolean branchExists = headBranchExists(p);
            Map<Long, ReviewThreads.Thread> threads = lineComments.isEmpty()
                    ? new HashMap<>() : ReviewThreads.fetch(owner, repo, number);
            Blocked why = "open".equals(Json.str(p, "state"))
                    && "blocked".equals(Json.str(p, "mergeable_state")) ? blockedBy(p, reviews) : null;
            List<PullStacks.Entry> stackEntries = loadStack(p);
            AutoMerge auto = null;
            if ("open".equals(Json.str(p, "state"))) {
                try {
                    auto = AutoMerge.read(owner, repo, number, stackEntries != null);
                } catch (Exception ignored) {
                    // the merge box then leaves auto-merge out
                }
            }
            boolean isArchived = false;
            if ("closed".equals(Json.str(p, "state")) && canTriage(r)) {
                try {
                    isArchived = ArchivedPulls.numbers(owner, repo).contains(number);
                } catch (Exception ignored) {
                    // search not available: shown as not archived
                }
            }
            return new Object[]{p, r, items, checks, branchExists, lineComments, threads, why, stackEntries,
                    isArchived, auto};
        }, (Object[] result) -> {
            loader.setVisibility(View.GONE);
            pull = (JsonObject) result[0];
            repoJson = (JsonObject) result[1];
            //noinspection unchecked
            reviewThreads = (Map<Long, ReviewThreads.Thread>) result[6];
            blocked = (Blocked) result[7];
            //noinspection unchecked
            stack = (List<PullStacks.Entry>) result[8];
            archived = (Boolean) result[9];
            autoMerge = (AutoMerge) result[10];
            if (expectArchived != null) {
                if (expectArchived == archived) {
                    expectArchived = null;
                } else if (!archiveRetried) {
                    // GitHub's search shows an archive a few seconds late
                    archiveRetried = true;
                    handler.postDelayed(this::load, 4000);
                }
            }
            updateReviewButton();
            //noinspection unchecked
            showConversation((List<JsonObject>) result[2], (String) result[3]);
            showStack();
            headBranchExists = (Boolean) result[4];
            commentsPerFile.clear();
            //noinspection unchecked
            for (JsonObject c : (List<JsonObject>) result[5]) {
                String file = Json.str(c, "path");
                Integer count = commentsPerFile.get(file);
                commentsPerFile.put(file, count == null ? 1 : count + 1);
            }
            loadedStamp = PullChanges.stamp();
            filesLoaded = false;
            if (tab == 2) loadFiles();
            updateMergeBox((String) result[3]);
            showTab(tab);
            invalidateOptionsMenu();
        }, error -> loader.setVisibility(View.GONE));
    }

    /** "All checks have passed (3)", "1 failing, 2 successful", or null when there are none. */
    @Nullable
    private String checksSummary(@NonNull String sha) {
        if (sha.isEmpty()) return null;
        int success = 0, failure = 0, pending = 0;
        try {
            JsonObject runs = GitHubApi.call(pulls().getCheckRuns(owner, repo, sha));
            if (runs != null && runs.has("check_runs")) {
                for (JsonElement e : runs.getAsJsonArray("check_runs")) {
                    JsonObject run = e.getAsJsonObject();
                    if (!"completed".equals(Json.str(run, "status"))) pending++;
                    else {
                        String c = Json.str(run, "conclusion");
                        if (c.equals("success") || c.equals("neutral") || c.equals("skipped")) success++;
                        else failure++;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        try {
            JsonObject status = GitHubApi.call(pulls().getCombinedStatus(owner, repo, sha));
            if (status != null && status.has("statuses")) {
                for (JsonElement e : status.getAsJsonArray("statuses")) {
                    String s = Json.str(e.getAsJsonObject(), "state");
                    if (s.equals("success")) success++;
                    else if (s.equals("pending")) pending++;
                    else failure++;
                }
            }
        } catch (Exception ignored) {
        }
        int total = success + failure + pending;
        if (total == 0) return null;
        if (failure == 0 && pending == 0) return getString(R.string.pull_checks_passed, total);
        List<String> parts = new ArrayList<>();
        if (failure > 0) parts.add(getString(R.string.pull_checks_failing, failure));
        if (pending > 0) parts.add(getString(R.string.pull_checks_pending, pending));
        if (success > 0) parts.add(getString(R.string.pull_checks_successful, success));
        return String.join(", ", parts);
    }

    /** The compare branch lives in this repository (not in a fork), so it can be deleted or restored here. */
    private boolean isOwnHeadBranch(@NonNull JsonObject p) {
        return Json.str(p, "head.repo.full_name").equalsIgnoreCase(owner + "/" + repo)
                && !Json.str(p, "head.ref").isEmpty();
    }

    private boolean headBranchExists(@NonNull JsonObject p) {
        String branch = Json.str(p, "head.ref");
        if (!isOwnHeadBranch(p)) return false;
        try {
            return pulls().getBranch(owner, repo, RepoCommitter.encode(branch)).blockingFirst().isSuccessful();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The stack of a stacked pull request (REST "stack" object on the pull request, then
     * GET stacks/{number}), bottom first. Null when the pull request is not stacked or the
     * stack cannot be read; the screen then works as for a plain pull request.
     */
    @Nullable
    private List<PullStacks.Entry> loadStack(@NonNull JsonObject p) {
        int stackNumber = Json.integer(p, "stack.number");
        if (stackNumber <= 0) return null;
        try {
            JsonObject s = GitHubApi.call(pulls().getStack(owner, repo, stackNumber));
            if (s == null || !s.has("pull_requests") || !s.get("pull_requests").isJsonArray()) return null;
            List<PullStacks.Entry> entries = new ArrayList<>();
            for (JsonElement e : s.getAsJsonArray("pull_requests")) {
                JsonObject item = e.getAsJsonObject();
                entries.add(new PullStacks.Entry(Json.integer(item, "number"), Json.str(item, "title"),
                        Json.str(item, "base.ref"), Json.str(item, "head.ref"),
                        "open".equals(Json.str(item, "state")), !Json.str(item, "merged_at").isEmpty(),
                        Json.bool(item, "draft")));
            }
            if (entries.size() < 2) return null;
            String base = Json.str(s, "base.ref");
            if (base.isEmpty()) base = Json.str(p, "stack.base.ref");
            return PullStacks.order(entries, base, number, Json.integer(p, "stack.position"));
        } catch (Exception e) {
            return null;
        }
    }

    /** The stack, top first like github.com's stack map, this pull request marked; tap another to open it. */
    private void showStack() {
        stackRows.removeAllViews();
        if (stack == null) {
            stackBox.setVisibility(View.GONE);
            return;
        }
        int position = 0;
        for (int i = 0; i < stack.size(); i++) if (stack.get(i).number == number) position = i + 1;
        stackTitle.setText(getString(R.string.pull_stack_title, position, stack.size()));
        String base = Json.str(pull, "stack.base.ref");
        if (base.isEmpty() && !stack.isEmpty()) base = stack.get(0).baseRef;
        stackBase.setText(getString(R.string.pull_stack_base, base));
        float density = getResources().getDisplayMetrics().density;
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        for (int i = stack.size() - 1; i >= 0; i--) {
            PullStacks.Entry entry = stack.get(i);
            boolean current = entry.number == number;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pad = (int) (8 * density);
            row.setPadding(pad + (int) (4 * density), (int) (6 * density), pad + (int) (4 * density), (int) (6 * density));

            @ColorRes int color = entry.merged ? R.color.pull_merged : !entry.open ? R.color.pull_closed
                    : entry.draft ? R.color.pull_draft : R.color.pull_open;
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_pull);
            androidx.core.widget.ImageViewCompat.setImageTintList(icon,
                    ColorStateList.valueOf(getResources().getColor(color, getTheme())));
            int size = (int) (16 * density);
            row.addView(icon, new LinearLayout.LayoutParams(size, size));

            TextView text = new TextView(this);
            text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    getResources().getDimension(R.dimen.text_normal));
            text.setMaxLines(2);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            String label = "#" + entry.number + "  " + entry.title;
            if (current) {
                text.setText(label + "  (" + getString(R.string.pull_stack_this) + ")");
                text.setTypeface(null, Typeface.BOLD);
                text.setTextColor(ViewUtils.getAccentColor(this));
            } else {
                text.setText(label);
                text.setTextColor(tabNormalColor);
            }
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textParams.setMarginStart(pad);
            row.addView(text, textParams);

            if (entry.merged || !entry.open || entry.draft) {
                TextView state = new TextView(this);
                state.setText(entry.merged ? R.string.pull_state_merged : !entry.open
                        ? R.string.pull_state_closed : R.string.pull_state_draft);
                state.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                        getResources().getDimension(R.dimen.text_small));
                state.setTextColor(getResources().getColor(color, getTheme()));
                LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                stateParams.setMarginStart(pad);
                row.addView(state, stateParams);
            }
            if (!current) {
                row.setBackgroundResource(ripple.resourceId);
                int target = entry.number;
                row.setOnClickListener(v -> startActivity(createIntent(this, owner, repo, target)));
            }
            stackRows.addView(row);
        }
        stackBox.setVisibility(View.VISIBLE);
    }

    /** The pull requests a merge of this one lands: the open ones below it in the stack plus itself. */
    @NonNull
    private List<PullStacks.Entry> mergedWithThis() {
        return stack == null ? new ArrayList<>() : PullStacks.mergedWith(stack, number);
    }

    // ---------------------------------------------------------------------------------
    // Conversation
    // ---------------------------------------------------------------------------------

    private boolean isMerged() {
        return !Json.str(pull, "merged_at").isEmpty();
    }

    /** Where it goes; a merged pull request of a stack went into the branch below the whole stack. */
    @NonNull
    private String baseBranch() {
        String stackBase = Json.str(pull, "stack.base.ref");
        return isMerged() && !stackBase.isEmpty() ? stackBase : Json.str(pull, "base.ref");
    }

    private boolean isClosed() {
        return "closed".equals(Json.str(pull, "state"));
    }

    private boolean isDraft() {
        return Json.bool(pull, "draft");
    }

    /** Triage role or higher (triage, push, maintain, admin): may archive and unarchive. */
    private static boolean canTriage(@Nullable JsonObject repository) {
        return Json.bool(repository, "permissions.triage") || Json.bool(repository, "permissions.push")
                || Json.bool(repository, "permissions.maintain") || Json.bool(repository, "permissions.admin");
    }

    private boolean canWrite() {
        return Json.bool(repoJson, "permissions.push") || Json.bool(repoJson, "permissions.admin");
    }

    private boolean isAuthor() {
        return AppData.INSTANCE.getLoggedUser() != null
                && AppData.INSTANCE.getLoggedUser().getLogin().equalsIgnoreCase(Json.str(pull, "user.login"));
    }

    private void showConversation(@NonNull List<JsonObject> items, @Nullable String checks) {
        titleText.setText(Json.str(pull, "title"));
        setToolbarTitle(getString(R.string.pull_title_number, number), owner + "/" + repo);
        @ColorRes int color;
        int label;
        if (isMerged()) {
            color = R.color.pull_merged;
            label = R.string.pull_state_merged;
        } else if (isClosed()) {
            color = R.color.pull_closed;
            label = R.string.pull_state_closed;
        } else if (isDraft()) {
            color = R.color.pull_draft;
            label = R.string.pull_state_draft;
        } else {
            color = R.color.pull_open;
            label = R.string.pull_state_open;
        }
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(getResources().getDisplayMetrics().density * 12);
        pill.setColor(getResources().getColor(color, getTheme()));
        stateText.setBackground(pill);
        stateText.setText(archived ? getString(label) + " · " + getString(R.string.pull_state_archived)
                : getString(label));

        int commits = Json.integer(pull, "commits");
        String author = Json.str(pull, "user.login");
        String base = baseBranch();
        String head = Json.str(pull, "head.label");
        summaryText.setText(isMerged()
                ? getResources().getQuantityString(R.plurals.pull_summary_merged, commits,
                        Json.str(pull, "merged_by.login"), commits, base, head)
                : getResources().getQuantityString(R.plurals.pull_summary_open, commits,
                        author, commits, base, head));

        tabCommits.setText(getString(R.string.pull_tab_commits_count, commits));
        tabFiles.setText(getString(R.string.pull_tab_files_count, Json.integer(pull, "changed_files")));

        String body = Json.str(pull, "body_html");
        if (body.isEmpty() && !Json.str(pull, "body").isEmpty()) body = MarkdownHtml.render(Json.str(pull, "body"));
        if (body.isEmpty()) body = "<p><i>" + getString(R.string.pull_no_description) + "</i></p>";
        bodyWeb.setMdSource(body, null);

        timeline.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (JsonObject item : items) {
            View view = inflater.inflate(R.layout.layout_item_pr_comment, timeline, false);
            GlideApp.with(this).load(Json.str(item, "user.avatar_url"))
                    .into((ImageView) view.findViewById(R.id.comment_avatar));
            Date date = Json.date(item, "created_at");
            String when = date == null ? "" : StringUtils.getNewsTimeStr(this, date);
            TextView header = view.findViewById(R.id.comment_header);
            if (Json.bool(item, "_line")) {
                String file = Json.str(item, "path");
                String line = Json.str(item, "line");
                header.setText(line.isEmpty()
                        ? getString(R.string.pull_line_comment_header_outdated, Json.str(item, "user.login"), when, file)
                        : getString(R.string.pull_line_comment_header, Json.str(item, "user.login"), when, file,
                        Integer.parseInt(line)));
                view.setOnClickListener(v -> openDiff(file));
            } else {
                header.setText(Json.str(item, "user.login") + " · " + when);
            }
            if (!Json.bool(item, "_review")) {
                View.OnLongClickListener menu = v -> {
                    commentMenu(v, item);
                    return true;
                };
                view.setOnLongClickListener(menu);
                view.findViewById(R.id.comment_body).setOnLongClickListener(menu);
            }
            TextView badge = view.findViewById(R.id.comment_badge);
            if (Json.bool(item, "_review")) {
                String state = Json.str(item, "state");
                int text = state.equals("APPROVED") ? R.string.pull_review_approved
                        : state.equals("CHANGES_REQUESTED") ? R.string.pull_review_changes
                        : state.equals("DISMISSED") ? R.string.pull_review_dismissed
                        : R.string.pull_review_commented;
                badge.setText(text);
                badge.setVisibility(View.VISIBLE);
            } else if (Json.bool(item, "_line")) {
                ReviewThreads.Thread thread = reviewThreads.get(ReviewThreads.rootOf(item));
                if (thread != null && thread.resolved) {
                    badge.setText(R.string.review_thread_resolved_badge);
                    badge.setVisibility(View.VISIBLE);
                }
            }
            TextView bodyView = view.findViewById(R.id.comment_body);
            String text = Json.str(item, "body");
            if (text.isEmpty()) bodyView.setVisibility(View.GONE);
            else RichText.show(bodyView, Json.str(item, "body_html"), text);
            if (Json.bool(item, "_line")) {
                String path = Json.str(item, "path");
                openOnTap(bodyView, () -> openDiff(path));
            }
            timeline.addView(view);
        }
    }

    /**
     * A tap on the text of a line comment opens its diff like a tap on the card; the text
     * takes the touches for its links, so a tap on a link still only opens the link.
     */
    private void openOnTap(@NonNull TextView body, @NonNull Runnable open) {
        final float[] at = new float[2];
        body.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (RichText.onCopyTouch(body, event)) return true;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    at[0] = event.getX();
                    at[1] = event.getY();
                }
                return false;
            }
        });
        body.setOnClickListener(v -> {
            CharSequence text = body.getText();
            if (text instanceof Spanned) {
                int offset = body.getOffsetForPosition(at[0], at[1]);
                if (offset >= 0 && ((Spanned) text).getSpans(offset, offset, ClickableSpan.class).length > 0) {
                    return;
                }
            }
            open.run();
        });
    }

    private void updateMergeBox(@Nullable String checks) {
        checksStatus.setText(checks);
        checksStatus.setVisibility(checks == null ? View.GONE : View.VISIBLE);
        boolean write = canWrite();
        boolean author = isAuthor();

        mergeBn.setVisibility(View.GONE);
        autoMergeBn.setVisibility(View.GONE);
        readyBn.setVisibility(View.GONE);
        deleteBranchBn.setVisibility(View.GONE);
        closeBn.setVisibility((write || author) && !isMerged() && !archived ? View.VISIBLE : View.GONE);
        closeBn.setText(isClosed() ? R.string.pull_reopen : R.string.pull_close);
        // an archived conversation is read-only on GitHub: no comments or reviews
        findViewById(R.id.comment_bn).setVisibility(archived ? View.GONE : View.VISIBLE);
        findViewById(R.id.review_bn).setVisibility(archived ? View.GONE : View.VISIBLE);

        if (isMerged() || isClosed()) {
            String text = isMerged() ? getString(R.string.pull_merged_into, baseBranch())
                    : getString(R.string.pull_closed_unmerged);
            boolean ownBranch = isOwnHeadBranch(pull);
            if (ownBranch && !headBranchExists) {
                text += "\n" + getString(R.string.pull_branch_deleted, Json.str(pull, "head.ref"));
            }
            if (archived) text += "\n\n" + getString(R.string.pull_archived_status);
            mergeStatus.setText(text);
            if (write && ownBranch) {
                deleteBranchBn.setText(headBranchExists ? R.string.pull_delete_branch : R.string.pull_restore_branch);
                deleteBranchBn.setVisibility(View.VISIBLE);
            }
            return;
        }
        if (isDraft()) {
            mergeStatus.setText(R.string.pull_draft_status);
            if (write || author) {
                readyBn.setText(R.string.pull_ready);
                readyBn.setVisibility(View.VISIBLE);
            }
            return;
        }
        if (write || author) {
            readyBn.setText(R.string.pull_to_draft);
            readyBn.setVisibility(View.VISIBLE);
        }
        String state = Json.str(pull, "mergeable_state");
        if (Json.get(pull, "mergeable") == null || state.equals("unknown")) {
            mergeStatus.setText(R.string.pull_checking_merge);
            if (!mergeableRetried) {
                // GitHub computes mergeability in the background after a change
                mergeableRetried = true;
                handler.postDelayed(this::load, 3000);
            }
        } else if (state.equals("dirty")) {
            mergeStatus.setText(R.string.pull_conflicts);
        } else if (state.equals("blocked")) {
            mergeStatus.setText(blockedText());
        } else if (state.equals("behind")) {
            mergeStatus.setText(R.string.pull_behind);
        } else if (state.equals("unstable")) {
            mergeStatus.setText(R.string.pull_unstable);
        } else {
            mergeStatus.setText(R.string.pull_mergeable);
        }
        int together = mergedWithThis().size();
        mergeBn.setText(together > 1 ? getString(R.string.pull_stack_merge_count, together)
                : getString(R.string.pull_merge));
        if (together > 1) {
            mergeStatus.append("\n\n" + getString(R.string.pull_stack_merge_note,
                    PullStacks.numbers(mergedWithThis(), number, getString(R.string.pull_stack_and))));
        }
        if (write && !state.equals("dirty")) mergeBn.setVisibility(View.VISIBLE);
        showAutoMerge(state);
    }

    /** Auto-merge is on: who and how. Off: the button, while something still stops the merge. */
    private void showAutoMerge(@NonNull String state) {
        AutoMerge auto = autoMerge;
        if (auto == null) return;
        if (auto.active()) {
            String by = auto.by.isEmpty() ? getString(R.string.pull_auto_merge_on, auto.method)
                    : getString(R.string.pull_auto_merge_on_by, auto.method, auto.by);
            if (auto.onForStack && auto.number != 0 && auto.number != number) {
                by += "\n" + getString(R.string.pull_auto_merge_from, auto.number);
            }
            if (!auto.covers.isEmpty()) {
                List<PullStacks.Entry> below = new ArrayList<>();
                for (PullStacks.Entry e : mergedWithThis()) if (auto.covers.contains(e.number)) below.add(e);
                if (!below.isEmpty()) {
                    by += "\n" + getString(R.string.pull_auto_merge_below,
                            PullStacks.numbers(below, number, getString(R.string.pull_stack_and)));
                }
            }
            mergeStatus.append("\n\n" + by);
            autoMergeBn.setText(R.string.pull_auto_merge_disable);
            autoMergeBn.setVisibility(auto.canDisable ? View.VISIBLE : View.GONE);
            return;
        }
        // GitHub refuses it for what can be merged right now
        List<PullStacks.Entry> together = mergedWithThis();
        boolean ready = together.size() > 1 ? auto.canMergeNow(together)
                : state.equals("clean") || state.equals("unstable") || state.equals("has_hooks");
        autoMergeBn.setText(R.string.pull_auto_merge_enable);
        autoMergeBn.setVisibility(auto.canEnable && !ready ? View.VISIBLE : View.GONE);
    }

    private void toggleAutoMerge() {
        AutoMerge auto = autoMerge;
        if (auto == null || pull == null) return;
        if (!auto.active()) {
            mergeDialog(true);
            return;
        }
        String id = Json.str(pull, "node_id");
        new ScreenDialog.Builder(this)
                .setTitle(R.string.pull_auto_merge_disable)
                .setMessage(auto.onForStack || !auto.covers.isEmpty() ? R.string.pull_auto_merge_disable_stack
                        : R.string.pull_auto_merge_disable_message)
                .setPositiveButton(R.string.pull_auto_merge_disable, (d, w) -> run(() -> {
                    AutoMerge.disable(id, auto.onForStack);
                    return Boolean.TRUE;
                }, getString(R.string.pull_auto_merge_disabled)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The rules of the base branch that can stop a merge, with what is still missing. */
    private static final class Blocked {
        @NonNull final String base;
        @NonNull final List<JsonObject> rules = new ArrayList<>();
        @NonNull final Map<Long, String> rulesetNames = new HashMap<>();
        /** Classic branch protection; null when the branch has none or we may not read it. */
        @Nullable JsonObject protection;
        int approvals;
        int changesRequested;

        Blocked(@NonNull String base) {
            this.base = base;
        }
    }

    /**
     * Runs in the background. GitHub only says "blocked", so ask which rules apply to the
     * base branch: the rulesets (GET rules/branches/{branch}, readable for everyone who can
     * read the repository) and the classic protection (admins only; 403/404 are skipped).
     */
    @NonNull
    private Blocked blockedBy(@NonNull JsonObject p, @Nullable JsonArray reviews) {
        Blocked why = new Blocked(Json.str(p, "base.ref"));
        why.approvals = MergeRules.approvals(reviews);
        why.changesRequested = MergeRules.changesRequested(reviews);
        String branch = RepoCommitter.encode(why.base);
        RulesetService rulesets = GitHubApi.service(RulesetService.class);
        try {
            JsonArray rules = GitHubApi.call(rulesets.getBranchRules(owner, repo, branch));
            if (rules != null) {
                for (JsonElement e : rules) {
                    if (!e.isJsonObject()) continue;
                    JsonObject rule = e.getAsJsonObject();
                    if (MergeRules.aboutMerging(Json.str(rule, "type"))) why.rules.add(rule);
                }
            }
            if (!why.rules.isEmpty()) {
                JsonArray all = GitHubApi.call(rulesets.getRulesets(owner, repo, 1));
                if (all != null) {
                    for (JsonElement e : all) {
                        if (!e.isJsonObject()) continue;
                        JsonObject r = e.getAsJsonObject();
                        why.rulesetNames.put((long) Json.integer(r, "id"), Json.str(r, "name"));
                    }
                }
            }
        } catch (Exception ignored) {
            // the merge box then shows GitHub's general "blocked" text only
        }
        try {
            why.protection = GitHubApi.call(GitHubApi.service(RepoSettingsService.class)
                    .getProtection(owner, repo, branch));
        } catch (Exception ignored) {
            why.protection = null;
        }
        return why;
    }

    /** "Merging is blocked..." plus one line per rule of the base branch that is about merging. */
    @NonNull
    private CharSequence blockedText() {
        String general = getString(R.string.pull_blocked);
        Blocked why = blocked;
        if (why == null) return general;
        int unresolved = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ReviewThreads.Thread t : reviewThreads.values()) {
            if (!t.resolved && seen.add(t.id)) unresolved++;
        }
        List<String> lines = new ArrayList<>();
        for (JsonObject rule : why.rules) {
            String line = "• " + RuleLabels.label(this, rule);
            String name = why.rulesetNames.get((long) Json.integer(rule, "ruleset_id"));
            String from = !StringUtils.isBlank(name) ? name : Json.str(rule, "ruleset_source");
            if (!StringUtils.isBlank(from)) line += "  (" + from + ")";
            if (com.thirtydegreesray.openhub.util.RulesetForm.PULL_REQUEST.equals(Json.str(rule, "type"))) {
                line += pullRequestState(MergeRules.requiredApprovals(rule), why,
                        MergeRules.requiresResolution(rule) ? unresolved : 0);
            }
            lines.add(line);
        }
        JsonObject protection = why.protection;
        if (protection != null && protection.size() > 0) {
            String from = "  (" + getString(R.string.pull_rules_classic) + ")";
            JsonObject reviews = Json.obj(protection, "required_pull_request_reviews");
            if (reviews != null) {
                int needed = Json.integer(reviews, "required_approving_review_count");
                String line = "• " + getString(R.string.ruleset_rule_pull_request) + (needed > 0
                        ? " (" + getResources().getQuantityString(R.plurals.ruleset_approvals_count,
                        needed, needed) + ")" : "") + from;
                boolean resolution = Json.bool(protection, "required_conversation_resolution.enabled");
                lines.add(line + pullRequestState(needed, why, resolution ? unresolved : 0));
            } else if (Json.bool(protection, "required_conversation_resolution.enabled")) {
                lines.add("• " + getString(R.string.ruleset_thread_resolution) + from
                        + (unresolved > 0 ? ": " + getResources().getQuantityString(
                        R.plurals.pull_rules_unresolved, unresolved, unresolved) : ""));
            }
            JsonObject checks = Json.obj(protection, "required_status_checks");
            if (checks != null) {
                List<String> names = new ArrayList<>();
                JsonElement contexts = Json.get(checks, "contexts");
                if (contexts != null && contexts.isJsonArray()) {
                    for (JsonElement c : contexts.getAsJsonArray()) names.add(c.getAsString());
                }
                lines.add("• " + getString(R.string.ruleset_rule_status_checks)
                        + (names.isEmpty() ? "" : ": " + String.join(", ", names)) + from);
            }
            if (Json.bool(protection, "required_linear_history.enabled")) {
                lines.add("• " + getString(R.string.ruleset_rule_linear) + from);
            }
            if (Json.bool(protection, "required_signatures.enabled")) {
                lines.add("• " + getString(R.string.ruleset_rule_signatures) + from);
            }
        }
        if (lines.isEmpty()) return general;
        return general + "\n\n" + getString(R.string.pull_rules_header, why.base) + "\n"
                + String.join("\n", lines);
    }

    /** ": 1 of 2 approved, 1 reviewer asked for changes, 2 unresolved conversations". */
    @NonNull
    private String pullRequestState(int needed, @NonNull Blocked why, int unresolved) {
        List<String> parts = new ArrayList<>();
        if (needed > 0) parts.add(getString(R.string.pull_rules_approved, Math.min(why.approvals, needed), needed));
        if (why.changesRequested > 0) {
            parts.add(getResources().getQuantityString(R.plurals.pull_rules_changes_requested,
                    why.changesRequested, why.changesRequested));
        }
        if (unresolved > 0) {
            parts.add(getResources().getQuantityString(R.plurals.pull_rules_unresolved, unresolved, unresolved));
        }
        return parts.isEmpty() ? "" : ": " + String.join(", ", parts);
    }

    // ---------------------------------------------------------------------------------
    // Commits and files
    // ---------------------------------------------------------------------------------

    private void loadCommits() {
        commitsLoaded = true;
        loader.setVisibility(View.VISIBLE);
        background(() -> {
            JsonArray all = new JsonArray();
            for (int page = 1; page <= 3; page++) {
                JsonArray array = GitHubApi.call(pulls().getCommits(owner, repo, number, page));
                if (array == null || array.size() == 0) break;
                all.addAll(array);
                if (array.size() < 100) break;
            }
            return all;
        }, (JsonArray array) -> {
            loader.setVisibility(View.GONE);
            commitsList.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(this);
            for (JsonElement e : array) {
                JsonObject commit = e.getAsJsonObject();
                View row = inflater.inflate(R.layout.layout_setting_row, commitsList, false);
                String message = Json.str(commit, "commit.message");
                int newline = message.indexOf('\n');
                ((TextView) row.findViewById(R.id.setting_title))
                        .setText(newline > 0 ? message.substring(0, newline) : message);
                String sha = Json.str(commit, "sha");
                Date date = Json.date(commit, "commit.author.date");
                String author = Json.str(commit, "author.login");
                if (author.isEmpty()) author = Json.str(commit, "commit.author.name");
                ((TextView) row.findViewById(R.id.setting_summary)).setText(
                        sha.substring(0, Math.min(7, sha.length())) + " · " + author
                                + (date == null ? "" : " · " + StringUtils.getNewsTimeStr(this, date)));
                String url = Json.str(commit, "url");
                row.setOnClickListener(v -> CommitDetailActivity.show(this, url));
                commitsList.addView(row);
            }
        }, error -> {
            loader.setVisibility(View.GONE);
            commitsLoaded = false;
        });
    }

    private void loadFiles() {
        filesLoaded = true;
        loader.setVisibility(View.VISIBLE);
        background(() -> {
            JsonArray all = new JsonArray();
            for (int page = 1; page <= 30; page++) {
                JsonArray array = GitHubApi.call(pulls().getFiles(owner, repo, number, page));
                if (array == null || array.size() == 0) break;
                all.addAll(array);
                if (array.size() < 100) break;
            }
            return all;
        }, (JsonArray array) -> {
            loader.setVisibility(View.GONE);
            filesList.removeAllViews();
            int additions = 0, deletions = 0;
            LayoutInflater inflater = LayoutInflater.from(this);
            for (JsonElement e : array) {
                JsonObject file = e.getAsJsonObject();
                additions += Json.integer(file, "additions");
                deletions += Json.integer(file, "deletions");
                View row = inflater.inflate(R.layout.layout_setting_row, filesList, false);
                ((TextView) row.findViewById(R.id.setting_title)).setText(Json.str(file, "filename"));
                String meta = getString(R.string.pull_file_meta,
                        Json.str(file, "status"), Json.integer(file, "additions"), Json.integer(file, "deletions"));
                Integer comments = commentsPerFile.get(Json.str(file, "filename"));
                if (comments != null) {
                    meta += " · " + getResources().getQuantityString(R.plurals.pull_file_comments, comments, comments);
                }
                ((TextView) row.findViewById(R.id.setting_summary)).setText(meta);
                row.setOnClickListener(v -> openDiff(Json.str(file, "filename")));
                filesList.addView(row);
            }
            filesSummary.setText(getResources().getQuantityString(R.plurals.pull_files_summary,
                    array.size(), array.size(), additions, deletions));
        }, error -> {
            loader.setVisibility(View.GONE);
            filesLoaded = false;
        });
    }

    // ---------------------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------------------

    private void comment() {
        comment(null);
    }

    /** The unsent conversation comment, null when there is none. */
    @Nullable
    private String commentDraft() {
        return CommentDrafts.get(this, CommentDrafts.pull(owner, repo, number));
    }

    /** A new conversation comment; {@code text} is written in the box already (a quote, a mention). */
    private void comment(@Nullable String text) {
        new ComposeDialog.Builder(this)
                .title(getString(R.string.pull_comment))
                .repo(owner + "/" + repo)
                .attach(attachFlow())
                .body(getString(R.string.pull_comment_hint), text)
                .draft(CommentDrafts.pull(owner, repo, number))
                .bodyRequired(true, null)
                .positive(getString(R.string.pull_comment))
                .callback((choice, title, body) -> {
                    Map<String, Object> data = new HashMap<>();
                    data.put("body", body);
                    run(() -> GitHubApi.call(pulls().createComment(owner, repo, number, data)), null);
                })
                .show();
    }

    private void review() {
        ReviewDialog.show(this, owner, repo, number, pull == null ? "" : Json.str(pull, "head.sha"),
                (data, hasDrafts) -> run(() -> {
                    com.thirtydegreesray.openhub.util.ReviewSender.send(owner, repo, number, data,
                            ReviewDrafts.list(getApplicationContext(), owner, repo, number));
                    if (hasDrafts) ReviewDrafts.clear(getApplicationContext(), owner, repo, number);
                    return Boolean.TRUE;
                }, getString(R.string.review_sent)));
    }

    private void merge() {
        mergeDialog(false);
    }

    /** @param auto GitHub merges later, once the requirements are met, instead of now */
    private void mergeDialog(boolean auto) {
        List<String> methods = new ArrayList<>();
        List<CharSequence> labels = new ArrayList<>();
        if (Json.bool(repoJson, "allow_merge_commit") || !repoJson.has("allow_merge_commit")) {
            methods.add("merge");
            labels.add(getString(R.string.pull_merge_commit));
        }
        if (Json.bool(repoJson, "allow_squash_merge")) {
            methods.add("squash");
            labels.add(getString(R.string.pull_merge_squash));
        }
        if (Json.bool(repoJson, "allow_rebase_merge")) {
            methods.add("rebase");
            labels.add(getString(R.string.pull_merge_rebase));
        }
        if (methods.isEmpty()) {
            methods.add("merge");
            labels.add(getString(R.string.pull_merge_commit));
        }
        List<PullStacks.Entry> together = mergedWithThis();
        boolean several = together.size() > 1;
        // the old merge endpoint bypassed rules for admins by itself; the asynchronous one
        // only does so when asked, like the check box on github.com
        boolean blockedNow = "blocked".equals(Json.str(pull, "mergeable_state"));
        boolean[] bypass = {false};
        String title = Json.str(pull, "title");
        String head = Json.str(pull, "head.label");
        String mergeTitle = getString(R.string.pull_merge_default_title, number, head);
        String squashTitle = title + " (#" + number + ")";
        ComposeDialog.Builder dialog = new ComposeDialog.Builder(this)
                .repo(owner + "/" + repo)
                .choices(labels.toArray(new CharSequence[0]), 0)
                .positive(getString(auto ? R.string.pull_auto_merge_enable : R.string.pull_merge_confirm));
        if (several) {
            String base = Json.str(pull, "stack.base.ref");
            if (base.isEmpty()) base = together.get(0).baseRef;
            dialog.title(getString(auto ? R.string.pull_auto_merge_stack_title
                            : R.string.pull_stack_merge_title, together.size()))
                    .header(getString(auto ? R.string.pull_auto_merge_stack_header
                                    : R.string.pull_stack_merge_header,
                            PullStacks.numbers(together, -1, getString(R.string.pull_stack_and)), base))
                    .noBody();
        } else {
            if (auto) dialog.header(getString(R.string.pull_auto_merge_header));
            String[] titles = new String[methods.size()];
            String[] bodies = new String[methods.size()];
            for (int i = 0; i < titles.length; i++) {
                if (methods.get(i).equals("rebase")) continue; // the commits keep their own messages
                boolean merge = methods.get(i).equals("merge");
                titles[i] = merge ? mergeTitle : squashTitle;
                bodies[i] = merge ? title : Json.str(pull, "body");
            }
            dialog.title(getString(auto ? R.string.pull_auto_merge_enable : R.string.pull_merge))
                    .titleField(getString(R.string.pull_merge_commit_title), titles[0])
                    .body(getString(R.string.pull_merge_commit_message), bodies[0])
                    .choiceTexts(titles, bodies);
        }
        if (blockedNow && !auto) dialog.checkbox(getString(R.string.pull_merge_bypass), false, bypass);
        dialog.callback((choice, commitTitle, message) -> {
            String method = methods.get(choice);
            boolean ownText = !several && !method.equals("rebase");
            if (auto) {
                String id = Json.str(pull, "node_id");
                String sha = Json.str(pull, "head.sha");
                run(() -> {
                    AutoMerge.enable(id, method, ownText ? commitTitle : null, message, sha, several);
                    return Boolean.TRUE;
                }, getString(R.string.pull_auto_merge_enabled));
                return;
            }
            Map<String, Object> data = new HashMap<>();
            data.put("merge_method", method);
            data.put("sha", Json.str(pull, "head.sha"));
            if (bypass[0]) data.put("bypass_rules", true);
            if (ownText) {
                data.put("commit_title", commitTitle);
                data.put("commit_message", message);
            }
            runMerge(data, together.size());
        }).show();
    }

    /** The asynchronous merge with a waiting dialog; the toast tells what GitHub did. */
    private void runMerge(@NonNull Map<String, Object> data, int count) {
        showProgressDialog(getString(R.string.pull_merge_waiting));
        background(() -> AsyncMerge.run(owner, repo, number, data), result -> {
            dismissProgressDialog();
            PullChanges.markChanged();
            String text;
            if (result.outcome == AsyncMerge.Outcome.MERGED) {
                text = count > 1 ? getString(R.string.pull_merged_stack_toast, count)
                        : getString(R.string.pull_merged_toast);
            } else if (result.outcome == AsyncMerge.Outcome.ENQUEUED) {
                text = getString(R.string.pull_merge_enqueued);
            } else {
                text = getString(R.string.pull_merge_pending);
            }
            if (result.earlierRequest) text = getString(R.string.pull_merge_earlier) + "\n" + text;
            if (result.outcome == AsyncMerge.Outcome.PENDING) showInfoToast(text);
            else showSuccessToast(text);
            mergeableRetried = false;
            commitsLoaded = false;
            filesLoaded = false;
            load();
        }, error -> {
            dismissProgressDialog();
            load();
        });
    }

    // ---- stacks (write access)

    private int stackNumber() {
        return pull == null ? 0 : Json.integer(pull, "stack.number");
    }

    /** Looks for open pull requests that build on each other around this one, then asks. */
    private void growStack() {
        showProgressDialog(getString(R.string.please_wait));
        background(() -> {
            List<PullStacks.Entry> open = new ArrayList<>();
            Map<Integer, Integer> stacks = new HashMap<>();
            for (int page = 1; page <= 10; page++) {
                JsonArray array = GitHubApi.call(pulls().getOpenPulls(owner, repo, page));
                if (array == null) break;
                for (JsonElement e : array) {
                    JsonObject p = e.getAsJsonObject();
                    if (!isOwnHeadBranch(p)) continue; // a branch of a fork cannot be in a stack
                    int n = Json.integer(p, "number");
                    open.add(new PullStacks.Entry(n, Json.str(p, "title"), Json.str(p, "base.ref"),
                            Json.str(p, "head.ref"), true, false, Json.bool(p, "draft")));
                    int in = Json.integer(p, "stack.number");
                    if (in > 0) stacks.put(n, in);
                }
                if (array.size() < 100) break;
            }
            return PullStacks.plan(open, stacks, number);
        }, plan -> {
            dismissProgressDialog();
            confirmStack(plan);
        }, error -> dismissProgressDialog());
    }

    private void confirmStack(@NonNull PullStacks.Plan plan) {
        ScreenDialog.Builder dialog = new ScreenDialog.Builder(this);
        dialog.setTitle(plan.stack == 0 ? R.string.pull_stack_create : R.string.pull_stack_add);
        if (!plan.possible()) {
            dialog.setMessage(getString(stackNumber() > 0 ? R.string.pull_stack_nothing_above
                    : R.string.pull_stack_nothing, Json.str(pull, "head.ref")))
                    .setPositiveButton(R.string.ok, null).show();
            return;
        }
        List<Integer> numbers = new ArrayList<>();
        StringBuilder rows = new StringBuilder();
        for (PullStacks.Entry e : plan.entries) {
            numbers.add(e.number);
            // top first, like the stack box
            rows.insert(0, "#" + e.number + "  " + e.title + "\n");
        }
        String text = getString(plan.stack == 0 ? R.string.pull_stack_create_message
                : R.string.pull_stack_add_message) + "\n\n" + rows.toString().trim();
        Map<String, Object> body = new HashMap<>();
        body.put("pull_requests", numbers);
        dialog.setMessage(text)
                .setPositiveButton(plan.stack == 0 ? R.string.pull_stack_create : R.string.pull_stack_add,
                        (d, w) -> run(() -> {
                            GitHubApi.call(plan.stack == 0 ? pulls().createStack(owner, repo, body)
                                    : pulls().addToStack(owner, repo, plan.stack, body));
                            return Boolean.TRUE;
                        }, getString(plan.stack == 0 ? R.string.pull_stack_created : R.string.pull_stack_added)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void dissolveStack() {
        int stackNumber = stackNumber();
        new ScreenDialog.Builder(this)
                .setTitle(R.string.pull_stack_dissolve)
                .setMessage(R.string.pull_stack_dissolve_message)
                .setPositiveButton(R.string.pull_stack_dissolve, (d, w) -> run(() -> {
                    GitHubApi.call(pulls().unstack(owner, repo, stackNumber));
                    return Boolean.TRUE;
                }, getString(R.string.pull_stack_dissolved)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void toggleClosed() {
        boolean reopen = isClosed();
        Runnable change = () -> {
            Map<String, Object> data = new HashMap<>();
            data.put("state", reopen ? "open" : "closed");
            run(() -> GitHubApi.call(pulls().updatePull(owner, repo, number, data)), null);
        };
        if (reopen) {
            change.run();
        } else {
            new ScreenDialog.Builder(this)
                    .setTitle(R.string.pull_close)
                    .setMessage(R.string.pull_close_message)
                    .setPositiveButton(R.string.pull_close, (d, w) -> change.run())
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }
    }

    private void toggleDraft() {
        boolean ready = isDraft();
        String mutation = ready
                ? "mutation($id:ID!){markPullRequestReadyForReview(input:{pullRequestId:$id}){pullRequest{isDraft}}}"
                : "mutation($id:ID!){convertPullRequestToDraft(input:{pullRequestId:$id}){pullRequest{isDraft}}}";
        run(() -> mutate(mutation), null);
    }

    /** A GraphQL mutation with $id = this pull request; GraphQL errors (HTTP 200) are thrown. */
    @Nullable
    private JsonObject mutate(@NonNull String mutation) throws java.io.IOException {
        return GraphQl.run(mutation, GraphQl.vars("id", Json.str(pull, "node_id")));
    }

    /**
     * Archive (closes it, read-only, visible only to triage and up) or unarchive (visible
     * again, stays closed). GitHub's mutations; the screen then shows what search reports.
     */
    private void toggleArchived() {
        boolean unarchive = archived;
        new ScreenDialog.Builder(this)
                .setTitle(unarchive ? R.string.pull_unarchive : R.string.pull_archive)
                .setMessage(unarchive ? R.string.pull_unarchive_message : R.string.pull_archive_message)
                .setPositiveButton(unarchive ? R.string.pull_unarchive : R.string.pull_archive, (d, w) -> {
                    expectArchived = !unarchive;
                    archiveRetried = false;
                    run(() -> mutate(unarchive
                                    ? "mutation($id:ID!){unarchivePullRequest(input:{pullRequestId:$id}){clientMutationId}}"
                                    : "mutation($id:ID!){archivePullRequest(input:{pullRequestId:$id}){clientMutationId}}"),
                            getString(unarchive ? R.string.pull_unarchived_toast : R.string.pull_archived_toast));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void deleteBranch() {
        String branch = Json.str(pull, "head.ref");
        new ScreenDialog.Builder(this)
                .setTitle(R.string.pull_delete_branch)
                .setMessage(getString(R.string.branches_delete_message, branch))
                .setPositiveButton(R.string.delete, (d, w) -> run(() -> {
                    GitHubApi.call(GitHubApi.service(RepoSettingsService.class)
                            .deleteBranch(owner, repo, RepoCommitter.encode(branch)));
                    RepoChanges.markChanged();
                    return Boolean.TRUE;
                }, getString(R.string.branches_deleted, branch)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void openDiff(@NonNull String file) {
        if (pull == null || file.isEmpty()) return;
        startActivity(PullDiffActivity.createIntent(this, owner, repo, number, file, Json.str(pull, "head.sha")));
    }

    /** Edit or delete a comment (your own, or any with write access), or copy its link. Line comments and conversation comments. */
    private void commentMenu(@NonNull View anchor, @NonNull JsonObject comment) {
        boolean line = Json.bool(comment, "_line");
        boolean mine = AppData.INSTANCE.getLoggedUser() != null && AppData.INSTANCE.getLoggedUser().getLogin()
                .equalsIgnoreCase(Json.str(comment, "user.login"));
        androidx.appcompat.widget.PopupMenu menu =
                com.thirtydegreesray.openhub.util.TouchAnchor.popup(this, anchor);
        // Quote reply and Mention go into the conversation's comment box; a line comment is
        // answered in its thread on the diff page
        boolean canWrite = !line && findViewById(R.id.comment_bn).getVisibility() == View.VISIBLE;
        String login = Json.str(comment, "user.login");
        String quote = CommentQuote.quote(Json.str(comment, "body"));
        String me = AppData.INSTANCE.getLoggedUser() == null ? null : AppData.INSTANCE.getLoggedUser().getLogin();
        if (canWrite && !quote.isEmpty()) menu.getMenu().add(0, 4, 0, R.string.comment_quote_reply);
        if (canWrite && CommentQuote.canMention(login, me, "Bot".equals(Json.str(comment, "user.type")))) {
            menu.getMenu().add(0, 5, 1, getString(R.string.comment_mention, login));
        }
        // whoever may write in the repository may change every comment, like on github.com
        if (mine || canWrite()) {
            menu.getMenu().add(0, 1, 2, R.string.comment_edit);
            menu.getMenu().add(0, 2, 3, R.string.comment_delete);
        }
        menu.getMenu().add(0, 3, 4, R.string.copy_url);
        if (!Json.str(comment, "body").trim().isEmpty()) menu.getMenu().add(0, 6, 5, R.string.copy_text);
        menu.setOnMenuItemClickListener(item -> {
            long id = comment.get("id").getAsLong();
            if (item.getItemId() == 4) {
                comment(CommentQuote.addQuote(commentDraft(), quote));
            } else if (item.getItemId() == 5) {
                comment(CommentQuote.addMention(commentDraft(), login));
            } else if (item.getItemId() == 1) {
                new ComposeDialog.Builder(this)
                        .title(getString(R.string.comment_edit))
                        .repo(owner + "/" + repo)
                        .attach(attachFlow())
                        .body(getString(R.string.pull_comment_hint), Json.str(comment, "body"))
                        .bodyRequired(true, null)
                        .positive(getString(R.string.save))
                        .callback((choice, title, body) -> {
                            Map<String, Object> data = new HashMap<>();
                            data.put("body", body);
                            run(() -> GitHubApi.call(line ? pulls().updateReviewComment(owner, repo, id, data)
                                    : pulls().updateComment(owner, repo, id, data)), null);
                        })
                        .show();
            } else if (item.getItemId() == 2) {
                new ScreenDialog.Builder(this)
                        .setTitle(R.string.comment_delete)
                        .setMessage(R.string.comment_delete_message)
                        .setPositiveButton(R.string.delete, (d, w) -> run(() -> {
                            GitHubApi.call(line ? pulls().deleteReviewComment(owner, repo, id)
                                    : pulls().deleteComment(owner, repo, id));
                            return Boolean.TRUE;
                        }, getString(R.string.comment_deleted)))
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            } else if (item.getItemId() == 6) {
                AppUtils.copyToClipboard(this, Json.str(comment, "body"));
            } else {
                AppUtils.copyToClipboard(this, Json.str(comment, "html_url"));
            }
            return true;
        });
        menu.show();
    }

    /** Like "Restore branch" on github.com: recreate the branch at the last commit of the pull request. */
    private void restoreBranch() {
        String branch = Json.str(pull, "head.ref");
        String sha = Json.str(pull, "head.sha");
        if (sha.isEmpty()) return;
        run(() -> {
            Map<String, Object> body = new HashMap<>();
            body.put("ref", "refs/heads/" + branch);
            body.put("sha", sha);
            GitHubApi.call(GitHubApi.service(GitDataService.class).createRef(owner, repo, body));
            RepoChanges.markChanged();
            return Boolean.TRUE;
        }, getString(R.string.pull_branch_restored, branch));
    }

    private void edit() {
        new ComposeDialog.Builder(this)
                .title(getString(R.string.pull_edit))
                .repo(owner + "/" + repo)
                .attach(attachFlow())
                .titleField(getString(R.string.title), Json.str(pull, "title"))
                .body(getString(R.string.pull_description_hint), Json.str(pull, "body"))
                .positive(getString(R.string.save))
                .callback((choice, title, body) -> {
                    Map<String, Object> data = new HashMap<>();
                    data.put("title", title);
                    data.put("body", body);
                    run(() -> GitHubApi.call(pulls().updatePull(owner, repo, number, data)), null);
                })
                .show();
    }

    /** Runs a change, then reloads the pull request. */
    private <T> void run(@NonNull Callable<T> work, @Nullable String successMessage) {
        showProgressDialog(getString(R.string.please_wait));
        background(work, done -> {
            dismissProgressDialog();
            PullChanges.markChanged();
            if (successMessage != null) showSuccessToast(successMessage);
            mergeableRetried = false;
            commitsLoaded = false;
            filesLoaded = false;
            load();
        }, error -> dismissProgressDialog());
    }

    // ---------------------------------------------------------------------------------
    // Menu
    // ---------------------------------------------------------------------------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, R.string.pull_edit);
        menu.add(0, 2, 1, R.string.refresh);
        menu.add(0, 3, 2, R.string.share);
        menu.add(0, 4, 3, R.string.copy_url);
        menu.add(0, 5, 4, R.string.open_in_browser);
        menu.add(0, 6, 5, R.string.review_discard);
        menu.add(0, 8, 6, R.string.pull_stack_create);
        menu.add(0, 9, 7, R.string.pull_stack_dissolve);
        menu.add(0, 7, 8, R.string.pull_archive);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem edit = menu.findItem(1);
        if (edit != null) edit.setVisible(pull != null && (canWrite() || isAuthor()));
        MenuItem discard = menu.findItem(6);
        if (discard != null) discard.setVisible(ReviewDrafts.count(this, owner, repo, number) > 0);
        MenuItem grow = menu.findItem(8);
        MenuItem dissolve = menu.findItem(9);
        boolean stackable = pull != null && canWrite() && !isClosed();
        if (grow != null) {
            grow.setVisible(stackable && isOwnHeadBranch(pull));
            grow.setTitle(stackNumber() > 0 ? R.string.pull_stack_add : R.string.pull_stack_create);
        }
        if (dissolve != null) dissolve.setVisible(stackable && stackNumber() > 0);
        MenuItem archive = menu.findItem(7);
        if (archive != null) {
            // GitHub refuses to archive a merged pull request ("Cannot archive a merged pull request")
            archive.setVisible(pull != null && canTriage(repoJson) && (!isMerged() || archived));
            archive.setTitle(archived ? R.string.pull_unarchive : R.string.pull_archive);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        String url = pull == null ? "https://github.com/" + owner + "/" + repo + "/pull/" + number
                : Json.str(pull, "html_url");
        switch (item.getItemId()) {
            case 1:
                if (pull != null) edit();
                return true;
            case 2:
                commitsLoaded = false;
                filesLoaded = false;
                load();
                return true;
            case 3:
                AppOpener.shareText(this, url);
                return true;
            case 4:
                AppUtils.copyToClipboard(this, url);
                return true;
            case 5:
                AppOpener.openInCustomTabsOrBrowser(this, url);
                return true;
            case 6:
                ReviewDialog.confirmDiscard(this, owner, repo, number, () -> {
                    updateReviewButton();
                    showInfoToast(getString(R.string.review_discarded));
                });
                return true;
            case 7:
                if (pull != null) toggleArchived();
                return true;
            case 8:
                if (pull != null) growStack();
                return true;
            case 9:
                if (pull != null) dissolveStack();
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ---------------------------------------------------------------------------------

    private <T> void background(@NonNull Callable<T> work, @NonNull Consumer<T> onSuccess,
                                @Nullable Consumer<Throwable> onError) {
        disposables.add(Single.fromCallable(work)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(onSuccess::accept, error -> {
                    showErrorToast(ErrorTexts.of(error));
                    if (onError != null) onError.accept(error);
                }));
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        tabConversation = root.findViewById(R.id.tab_conversation);
        tabCommits = root.findViewById(R.id.tab_commits);
        tabFiles = root.findViewById(R.id.tab_files);
        conversationScroll = root.findViewById(R.id.conversation_scroll);
        commitsScroll = root.findViewById(R.id.commits_scroll);
        filesScroll = root.findViewById(R.id.files_scroll);
        titleText = root.findViewById(R.id.pr_title);
        stateText = root.findViewById(R.id.pr_state);
        summaryText = root.findViewById(R.id.pr_summary);
        bodyWeb = root.findViewById(R.id.pr_body);
        timeline = root.findViewById(R.id.timeline);
        mergeBox = root.findViewById(R.id.merge_box);
        checksStatus = root.findViewById(R.id.checks_status);
        mergeStatus = root.findViewById(R.id.merge_status);
        mergeBn = root.findViewById(R.id.merge_bn);
        readyBn = root.findViewById(R.id.ready_bn);
        autoMergeBn = root.findViewById(R.id.auto_merge_bn);
        autoMergeBn.setOnClickListener(v -> toggleAutoMerge());
        deleteBranchBn = root.findViewById(R.id.delete_branch_bn);
        closeBn = root.findViewById(R.id.close_bn);
        commitsList = root.findViewById(R.id.commits_list);
        filesList = root.findViewById(R.id.files_list);
        filesSummary = root.findViewById(R.id.files_summary);
        loader = root.findViewById(R.id.loader);
        stackBox = root.findViewById(R.id.stack_box);
        stackTitle = root.findViewById(R.id.stack_title);
        stackRows = root.findViewById(R.id.stack_rows);
        stackBase = root.findViewById(R.id.stack_base);
        tabConversation.setOnClickListener(v -> showTab(0));
        tabCommits.setOnClickListener(v -> showTab(1));
        tabFiles.setOnClickListener(v -> showTab(2));
        mergeBn.setOnClickListener(v -> merge());
        readyBn.setOnClickListener(v -> toggleDraft());
        deleteBranchBn.setOnClickListener(v -> {
            if (headBranchExists) deleteBranch();
            else restoreBranch();
        });
        closeBn.setOnClickListener(v -> toggleClosed());
        root.findViewById(R.id.comment_bn).setOnClickListener(v -> comment());
        root.findViewById(R.id.review_bn).setOnClickListener(v -> review());
    }
}
