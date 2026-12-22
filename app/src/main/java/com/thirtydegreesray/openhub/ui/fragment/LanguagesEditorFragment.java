package com.thirtydegreesray.openhub.ui.fragment;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.recyclerview.widget.ItemTouchHelper;

import com.thirtydegreesray.openhub.AppApplication;
import com.thirtydegreesray.openhub.AppConfig;
import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.http.GitHubWebPageService;
import com.thirtydegreesray.openhub.http.Loads;
import com.thirtydegreesray.openhub.http.core.AppRetrofit;
import com.thirtydegreesray.openhub.mvp.model.TrendingLanguage;
import com.thirtydegreesray.openhub.ui.activity.LanguagesEditorActivity;
import com.thirtydegreesray.openhub.ui.adapter.LanguagesAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.ItemTouchHelperCallback;
import com.thirtydegreesray.openhub.ui.fragment.base.PagedListFragment;
import com.thirtydegreesray.openhub.ui.widget.SwipeUndo;
import com.thirtydegreesray.openhub.util.BundleHelper;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.TrendingLanguages;
import com.thirtydegreesray.openhub.util.state.AutoAccess;

import java.util.ArrayList;
import java.util.Locale;

import io.reactivex.rxjava3.core.Observable;
import retrofit2.Response;

/** The languages of Trending: put in order and removed (Sort), or picked from all (Choose). */
public class LanguagesEditorFragment extends PagedListFragment<TrendingLanguage, LanguagesAdapter>
        implements ItemTouchHelperCallback.ItemGestureListener {

    @AutoAccess LanguagesEditorActivity.LanguageEditorMode mode;
    /** What the Sort screen has at the moment; the Choose screen starts with it. */
    @AutoAccess ArrayList<TrendingLanguage> selectedLanguages;

    private final SwipeUndo<TrendingLanguage> undo = new SwipeUndo<>();
    private EditText searchEditText;
    @NonNull private String search = "";

    public static LanguagesEditorFragment create(@NonNull LanguagesEditorActivity.LanguageEditorMode mode) {
        return createForChoose(mode, new ArrayList<>());
    }

    public static LanguagesEditorFragment createForChoose(@NonNull LanguagesEditorActivity.LanguageEditorMode mode,
                                                          @NonNull ArrayList<TrendingLanguage> selectedLanguages) {
        LanguagesEditorFragment fragment = new LanguagesEditorFragment();
        fragment.setArguments(BundleHelper.builder().put("mode", mode)
                .put("selectedLanguages", selectedLanguages).build());
        return fragment;
    }

    private boolean sorts() {
        return mode == LanguagesEditorActivity.LanguageEditorMode.Sort;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.fragment_list_with_search;
    }

    @Override
    protected void bindViews(@NonNull View root) {
        super.bindViews(root);
        searchEditText = root.findViewById(R.id.search_edit_text);
    }

    @NonNull
    @Override
    protected LanguagesAdapter createAdapter() {
        return new LanguagesAdapter(requireContext(), this);
    }

    @Override
    protected void initFragment(Bundle savedInstanceState) {
        super.initFragment(savedInstanceState);
        addVerticalDivider();
        if (!sorts()) return;
        searchEditText.setVisibility(View.GONE);
        new ItemTouchHelper(new ItemTouchHelperCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, this)).attachToRecyclerView(recyclerView);
    }

    @Override
    public void onViewStateRestored(@Nullable Bundle savedInstanceState) {
        super.onViewStateRestored(savedInstanceState);
        if (sorts()) return;
        // after a rotation the text is back by now
        search(searchEditText.getText().toString());
        searchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                search(s.toString());
            }
        });
    }

    private void search(@NonNull String text) {
        search = text.trim().toLowerCase(Locale.ROOT);
        visibleChanged();
    }

    // ---- list

    @NonNull
    @Override
    protected Observable<Response<ArrayList<TrendingLanguage>>> request(boolean forceNetwork, int page) {
        Context context = requireContext();
        if (sorts()) {
            return Loads.answer(() -> TrendingLanguages.chosen(context, AppApplication.get().getDatabase()));
        }
        return listIn(Loads.text(AppRetrofit.INSTANCE.getRetrofit(AppConfig.GITHUB_BASE_URL,
                        AppData.INSTANCE.getAccessToken(), false)
                .create(GitHubWebPageService.class).getTrendingLanguages()), html -> {
            ArrayList<TrendingLanguage> all = TrendingLanguages.read(context, html);
            for (TrendingLanguage language : all) language.setSelected(selectedLanguages.contains(language));
            return all;
        });
    }

    @Override
    protected boolean paged() {
        return false;
    }

    @Override
    protected boolean keepsAnswers() {
        return false;
    }

    @Override
    protected boolean usesNetwork() {
        return !sorts();
    }

    @NonNull
    @Override
    protected ArrayList<TrendingLanguage> visible(@NonNull ArrayList<TrendingLanguage> items) {
        if (search.isEmpty()) return items;
        ArrayList<TrendingLanguage> found = new ArrayList<>();
        for (TrendingLanguage language : items) {
            if (language.getName().toLowerCase(Locale.ROOT).contains(search)) found.add(language);
        }
        return found;
    }

    @Override
    protected void rowsShown() {
        if (!sorts() || !PrefUtils.isLanguagesEditorTipAble()) return;
        showOperationTip(R.string.languages_editor_tip);
        PrefUtils.set(PrefUtils.LANGUAGES_EDITOR_TIP_ABLE, false);
    }

    @Override
    protected String getEmptyTip() {
        return getString(R.string.no_languages);
    }

    /** The Choose screen saved: read the list again. */
    public void updateLanguages() {
        reload();
    }

    @NonNull
    public ArrayList<TrendingLanguage> getSelectedLanguages() {
        return new ArrayList<>(rows());
    }

    // ---- changes, kept until the check mark

    @Override
    public void onItemClick(int position, @NonNull View view) {
        if (sorts()) return;
        TrendingLanguage language = adapter.getData().get(position);
        language.setSelected(!language.isSelected());
        adapter.notifyItemChanged(position);
    }

    @Override
    public boolean onItemMoved(int fromPosition, int toPosition) {
        rows().add(toPosition, rows().remove(fromPosition));
        adapter.notifyItemMoved(fromPosition, toPosition);
        return false;
    }

    @Override
    public void onItemSwiped(int position, int direction) {
        TrendingLanguage removed = rows().remove(position);
        adapter.notifyItemRemoved(position);
        undo.removed(recyclerView, position, removed, getString(R.string.language_removed, removed.getName()),
                (place, language) -> {
                    if (getView() == null) return;
                    int at = Math.min(place, rows().size());
                    rows().add(at, language);
                    adapter.notifyItemInserted(at);
                });
    }

    @Nullable
    @Override
    protected MenuProvider menuProvider() {
        // the check mark belongs to the screen's menu
        return new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() != R.id.action_commit) return false;
                save();
                return true;
            }
        };
    }

    private void save() {
        ArrayList<TrendingLanguage> chosen = sorts() ? rows() : picked();
        if (chosen.isEmpty()) {
            showWarningToast(getString(R.string.no_choose_language_warning));
            return;
        }
        TrendingLanguages.save(AppApplication.get().getDatabase(), chosen);
        requireActivity().setResult(Activity.RESULT_OK);
        requireActivity().finish();
    }

    /** The languages chosen before in their order, then the new ones. */
    @NonNull
    private ArrayList<TrendingLanguage> picked() {
        ArrayList<TrendingLanguage> all = rows();
        ArrayList<TrendingLanguage> chosen = new ArrayList<>();
        for (TrendingLanguage language : selectedLanguages) {
            int position = all.indexOf(language);
            // GitHub no longer lists it: not the user's decision to lose it
            if (position < 0 || all.get(position).isSelected()) chosen.add(language);
        }
        for (TrendingLanguage language : all) {
            if (language.isSelected() && !chosen.contains(language)) chosen.add(language);
        }
        return chosen;
    }
}
