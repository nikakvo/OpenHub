

package com.thirtydegreesray.openhub.ui.fragment;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.navigation.NavigationView;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.AppEventBus;
import com.thirtydegreesray.openhub.common.Event;
import com.thirtydegreesray.openhub.common.Subscribe;
import com.thirtydegreesray.openhub.http.GitHubApi;
import com.thirtydegreesray.openhub.http.GitHubExplore;
import com.thirtydegreesray.openhub.http.GitHubWebPageService;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.RepoService;
import com.thirtydegreesray.openhub.http.SearchService;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;
import com.thirtydegreesray.openhub.mvp.model.Collection;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.SearchModel;
import com.thirtydegreesray.openhub.mvp.model.SearchResult;
import com.thirtydegreesray.openhub.mvp.model.Topic;
import com.thirtydegreesray.openhub.mvp.model.TrendingLanguage;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.mvp.model.filter.RepositoriesFilter;
import com.thirtydegreesray.openhub.mvp.model.filter.TrendingSince;
import com.thirtydegreesray.openhub.ui.activity.RepositoryActivity;
import com.thirtydegreesray.openhub.ui.activity.TrendingActivity;
import com.thirtydegreesray.openhub.ui.adapter.RepositoriesAdapter;
import com.thirtydegreesray.openhub.ui.fragment.base.OnDrawerSelectedListener;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.util.AccountChanges;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.RepoFilter;
import com.thirtydegreesray.openhub.util.TrendingPage;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import retrofit2.Response;

/**
 * Created on 2017/7/18.
 *
 * @author ThirtyDegreesRay
 */

public class RepositoriesFragment extends PagedListFragment<Repository, RepositoriesAdapter>
        implements OnDrawerSelectedListener, TrendingActivity.LanguageUpdateListener{

    public enum RepositoriesType{
        OWNED, PUBLIC, STARRED, TRENDING, SEARCH, FORKS, COLLECTION, TOPIC
    }

    public static RepositoriesFragment create(@NonNull RepositoriesType type,
                                              @NonNull String user){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(BundleHelper.builder().put("type", type)
                .put("user", user).build());
        return fragment;
    }

    public static RepositoriesFragment createForCollection(@NonNull Collection collection){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("type", RepositoriesType.COLLECTION)
                .put("collection", collection)
                .build());
        return fragment;
    }

    public static RepositoriesFragment createForTopic(@NonNull Topic topic){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("type", RepositoriesType.TOPIC)
                .put("topic", topic)
                .build());
        return fragment;
    }

    public static RepositoriesFragment createForForks(@NonNull String user, @NonNull String repo){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(BundleHelper.builder()
                .put("type", RepositoriesType.FORKS)
                .put("user", user)
                .put("repo", repo)
                .build());
        return fragment;
    }

    public static RepositoriesFragment createForSearch(@NonNull SearchModel searchModel){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(
                BundleHelper.builder()
                        .put("type", RepositoriesType.SEARCH)
                        .put("searchModel", searchModel)
                        .build()
        );
        return fragment;
    }

    public static RepositoriesFragment createForTrending(@NonNull TrendingSince since){
        RepositoriesFragment fragment = new RepositoriesFragment();
        fragment.setArguments(
                BundleHelper.builder()
                        .put("type", RepositoriesType.TRENDING)
                        .put("since", since)
                        .build()
        );
        return fragment;
    }

    /** The filter field reads every repository of the list, 100 per page, at most 5000. */
    private static final int ALL_PER_PAGE = 100;
    private static final int ALL_MAX_PAGES = 50;

    @AutoAccess RepositoriesType type;
    @AutoAccess String user;
    @AutoAccess String repo;
    @AutoAccess SearchModel searchModel;
    @AutoAccess TrendingSince since;
    @AutoAccess RepositoriesFilter filter;
    @AutoAccess TrendingLanguage language;
    @AutoAccess Collection collection;
    @AutoAccess Topic topic;

    @NonNull private String query = "";
    /** Every repository of the list for the filter field; what was read so far while it is read. */
    @Nullable private ArrayList<Repository> allRepos;
    @Nullable private Disposable allLoad;
    private boolean allLoadFailed;
    private boolean allTruncated;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (type == RepositoriesType.SEARCH) AppEventBus.INSTANCE.getEventBus().register(this);
    }

    @Override
    public void onDestroy() {
        AppEventBus.INSTANCE.getEventBus().unregister(this);
        if (allLoad != null) allLoad.dispose();
        super.onDestroy();
    }

    @NonNull
    @Override
    protected RepositoriesAdapter createAdapter() {
        return new RepositoriesAdapter(requireContext(), this);
    }

    // ---- list

    @Override
    protected boolean paged() {
        return type != RepositoriesType.COLLECTION && type != RepositoriesType.TRENDING;
    }

    @Override
    protected boolean ready() {
        return (type != RepositoriesType.SEARCH || searchModel != null)
                && (type != RepositoriesType.TRENDING || language != null);
    }

    /** The files of a collection are read directly, without the store of kept answers. */
    @Override
    protected boolean keepsAnswers() {
        return type != RepositoriesType.COLLECTION;
    }

    @NonNull
    private RepositoriesFilter filter() {
        if (filter == null) {
            filter = type == RepositoriesType.STARRED ? RepositoriesFilter.DEFAULT_STARRED_REPO
                    : RepositoriesFilter.DEFAULT;
        }
        return filter;
    }

    @NonNull
    private static RepoService service() {
        return GitHubApi.service(RepoService.class);
    }

    @NonNull
    @Override
    protected Observable<Response<ArrayList<Repository>>> request(boolean forceNetwork, int page) {
        RepositoriesFilter order = filter();
        switch (type) {
            case OWNED:
                return service().getUserRepos(forceNetwork, page, order.getType(), order.getSort(),
                        order.getSortDirection());
            case PUBLIC:
                return service().getUserPublicRepos(forceNetwork, user, page, order.getType(), order.getSort(),
                        order.getSortDirection());
            case STARRED:
                return service().getStarredRepos(forceNetwork, user, page, order.getSort(), order.getSortDirection());
            case FORKS:
                return service().getForks(forceNetwork, user, repo, page);
            case COLLECTION:
                return Observable.fromCallable(() ->
                        Response.success(GitHubExplore.getCollectionRepos(collection.getId())));
            case TRENDING:
                return listIn(AppRetrofit.INSTANCE.getRetrofit(AppConfig.GITHUB_BASE_URL, null, false)
                                .create(GitHubWebPageService.class)
                                .getTrendingRepos(forceNetwork, language.getSlug(), since.name()),
                        answer -> TrendingPage.read(answer.string(), since));
            case TOPIC:
                return search(new SearchModel(SearchModel.SearchType.Repository, "topic:" + topic.getId()), page);
            default:
                return search(searchModel, page);
        }
    }

    @NonNull
    private static Observable<Response<ArrayList<Repository>>> search(@NonNull SearchModel search, int page) {
        return listIn(GitHubApi.service(SearchService.class).searchRepos(search.getQuery(), search.getSort(),
                search.getOrder(), page), SearchResult::getItems);
    }

    @Override
    protected void showFailure(@NonNull Throwable error) {
        if (type == RepositoriesType.TRENDING && error instanceof IllegalStateException) {
            showLoadError(getString(R.string.github_page_parse_error, getString(R.string.trending)));
        } else {
            super.showFailure(error);
        }
    }

    /** Another text or another order in the search screen. */
    @Subscribe
    public void onSearchEvent(@NonNull Event.SearchEvent event) {
        if (event.searchModel.getType() != SearchModel.SearchType.Repository) return;
        searchModel = event.searchModel;
        restart();
    }

    // ---- filter field

    private boolean mine() {
        User me = AppData.INSTANCE.getLoggedUser();
        return user == null || me != null && user.equalsIgnoreCase(me.getLogin());
    }

    private void setQuery(@NonNull String text) {
        String next = text.trim();
        if (next.equals(query)) return;
        query = next;
        setLoadMoreEnable(paged() && query.isEmpty());
        if (!query.isEmpty() && allRepos == null && allLoad == null) readAll();
        visibleChanged();
        showFilterStatus();
    }

    /** The most complete list there is: all repositories, or what the list has loaded. */
    @NonNull
    private ArrayList<Repository> source(@NonNull ArrayList<Repository> items) {
        return allRepos != null && (allLoad == null && !allLoadFailed || allRepos.size() >= items.size())
                ? allRepos : items;
    }

    @NonNull
    @Override
    protected ArrayList<Repository> visible(@NonNull ArrayList<Repository> items) {
        return query.isEmpty() ? items : RepoFilter.filter(source(items), query);
    }

    @Override
    protected void rowsShown() {
        showFilterStatus();
    }

    /** "3 of 120", and whether all of them were looked at. */
    private void showFilterStatus() {
        if (filterStatus == null) return;
        filterStatus.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        if (query.isEmpty()) return;
        int text = allLoad != null ? R.string.repo_filter_loading : allLoadFailed ? R.string.repo_filter_partial
                : allTruncated ? R.string.repo_filter_first : R.string.repo_filter_count;
        filterStatus.setText(getString(text, visible(rows()).size(), source(rows()).size()));
    }

    /** The list is asked for again (pull down, another order): the complete one too. */
    @Override
    protected void beforeFirstPage() {
        if (allLoad != null) allLoad.dispose();
        allLoad = null;
        allRepos = null;
        allLoadFailed = false;
        allTruncated = false;
        if (!query.isEmpty()) readAll();
    }

    private void readAll() {
        allLoadFailed = false;
        allTruncated = false;
        allLoad = Observable.<ArrayList<Repository>>create(emitter -> {
            ArrayList<Repository> all = new ArrayList<>();
            for (int page = 1; page <= ALL_MAX_PAGES && !emitter.isDisposed(); page++) {
                Response<ArrayList<Repository>> answer = GitHubApi.response(allPage(page));
                if (answer.body() != null) all.addAll(answer.body());
                emitter.onNext(new ArrayList<>(all));
                if (!Loads.hasNextPage(answer)) break;
                if (page == ALL_MAX_PAGES) allTruncated = true;
            }
            emitter.onComplete();
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread(), true).subscribe(all -> {
            allRepos = all;
            visibleChanged();
            showFilterStatus();
        }, error -> {
            allLoad = null;
            allLoadFailed = true;
            visibleChanged();
            showFilterStatus();
        }, () -> {
            allLoad = null;
            visibleChanged();
            showFilterStatus();
        });
    }

    @NonNull
    private Observable<Response<ArrayList<Repository>>> allPage(int page) {
        RepositoriesFilter order = filter();
        switch (type) {
            case OWNED:
                return service().getUserReposPage(true, page, ALL_PER_PAGE, order.getType(), order.getSort(),
                        order.getSortDirection());
            case PUBLIC:
                return service().getUserPublicReposPage(true, user, page, ALL_PER_PAGE, order.getType(),
                        order.getSort(), order.getSortDirection());
            default:
                return service().getStarredReposPage(true, user, page, ALL_PER_PAGE, order.getSort(),
                        order.getSortDirection());
        }
    }

    @Override
    protected int getLayoutId() {
        return hasFilterField() ? R.layout.fragment_repo_list : R.layout.fragment_list;
    }

    /** My, starred and a user's repositories get the filter field. */
    private boolean hasFilterField() {
        return RepositoriesType.OWNED.equals(type) || RepositoriesType.PUBLIC.equals(type)
                || RepositoriesType.STARRED.equals(type);
    }

    @Nullable private EditText filterEdit;
    @Nullable private View filterClear;
    @Nullable private TextView filterStatus;

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        filterEdit = root.findViewById(R.id.repo_filter);
        filterClear = root.findViewById(R.id.repo_filter_clear);
        filterStatus = root.findViewById(R.id.repo_filter_status);
        if (filterEdit == null) return;
        filterEdit.setHint(filterHint());
        filterEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (filterClear != null) filterClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                setQuery(s.toString());
            }
        });
        filterEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                AppUtils.hideKeyboard(v);
                return true;
            }
            return false;
        });
        if (filterClear != null) filterClear.setOnClickListener(v -> filterEdit.setText(""));
    }

    /** The hint says which list the field filters. */
    @NonNull
    private String filterHint() {
        boolean mine = mine();
        if (RepositoriesType.STARRED.equals(type)) {
            return mine ? getString(R.string.repo_filter_hint_my_stars)
                    : getString(R.string.repo_filter_hint_user_stars, user);
        }
        if (RepositoriesType.PUBLIC.equals(type) && !mine) {
            return getString(R.string.repo_filter_hint_user, user);
        }
        return getString(R.string.repo_filter_hint_mine);
    }

    @Override
    protected long changeStamp() {
        if (RepositoriesType.OWNED.equals(type)) return AccountChanges.reposStamp();
        if (RepositoriesType.STARRED.equals(type)) return AccountChanges.starsStamp();
        return 0;
    }

    @Override
    protected long autoRefreshAfterMs() {
        return RepositoriesType.OWNED.equals(type)
                || RepositoriesType.STARRED.equals(type)
                ? AUTO_REFRESH_LIST_MS : 0;
    }

    @Override
    protected String getEmptyTip() {
        if(RepositoriesType.TRENDING.equals(type)){
            return String.format(getString(R.string.no_trending_repos), language == null ? "" : language.getName());
        }
        if (!query.isEmpty()) {
            return getString(R.string.repo_filter_no_match, query);
        }
        return getString(R.string.no_repository);
    }

    @Override
    public void onItemClick(int position, @NonNull View view) {
        if(RepositoriesType.TRENDING.equals(type)
                || RepositoriesType.COLLECTION.equals(type)){
            RepositoryActivity.show(getActivity(), adapter.getData().get(position).getOwner().getLogin(),
                    adapter.getData().get(position).getName());
        } else {
            RepositoryActivity.show(getActivity(), adapter.getData().get(position));
        }
    }

    @Override
    public void onDrawerSelected(@NonNull NavigationView navView, @NonNull MenuItem item) {
        filter = RepositoriesFilter.generateFromDrawer(navView);
        restart();
    }

    @Override
    public void onLanguageUpdate(TrendingLanguage language) {
        if (getView() == null) requireArguments().putParcelable("language", language);
        this.language = language;
        restart();
    }

}
