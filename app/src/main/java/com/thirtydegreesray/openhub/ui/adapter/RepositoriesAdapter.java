

package com.thirtydegreesray.openhub.ui.adapter;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.AppData;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.common.GlideApp;
import com.thirtydegreesray.openhub.mvp.model.Repository;
import com.thirtydegreesray.openhub.mvp.model.User;
import com.thirtydegreesray.openhub.ui.activity.ProfileActivity;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.util.LanguageColorsHelper;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.PrefUtils;
import com.thirtydegreesray.openhub.util.StringUtils;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.util.Date;



/**
 * Created on 2017/7/18.
 *
 * @author ThirtyDegreesRay
 */

public class RepositoriesAdapter extends BaseAdapter<RepositoriesAdapter.ViewHolder, Repository> {

    public RepositoriesAdapter(Context context, BaseFragment fragment){
        super(context, fragment);
    }

    @Override
    protected int getLayoutId(int viewType) {
        return Look.layout(context, R.layout.layout_item_repository, R.layout.layout_item_repository_classic);
    }

    @NonNull
    @Override
    protected ViewHolder getViewHolder(@NonNull View itemView, int viewType) {
        ViewHolder holder = new ViewHolder(itemView);
        return holder;
    }

    public class ViewHolder extends BaseViewHolder {

        ImageView ivUserAvatar;
        ImageView languageColor;
        TextView tvRepoName;
        TextView tvLanguage;
        TextView tvRepoDescription;
        TextView tvStarNum;
        TextView tvForkNum;
        TextView tvOwnerName;
        TextView tvSinceStarNum;
        /** Stars of the trending period, or the last push; not in the classic row. */
        @Nullable TextView tvSide;
        @Nullable LinearLayout sinceStarLay;
        @Nullable LinearLayout ownerLay;
        View forkMark;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        public void onUserClick(){
            if(getBindingAdapterPosition() != RecyclerView.NO_POSITION){
                ProfileActivity.show((Activity) context, ivUserAvatar, data.get(getBindingAdapterPosition()).getOwner().getLogin(),
                        data.get(getBindingAdapterPosition()).getOwner().getAvatarUrl());
            }
        }

        @Override
        protected void bindViews(View root) {
            super.bindViews(root);
            ivUserAvatar = root.findViewById(R.id.iv_user_avatar);
            languageColor = root.findViewById(R.id.language_color);
            tvRepoName = root.findViewById(R.id.tv_repo_name);
            tvLanguage = root.findViewById(R.id.tv_language);
            tvRepoDescription = root.findViewById(R.id.tv_repo_description);
            tvStarNum = root.findViewById(R.id.tv_star_num);
            tvForkNum = root.findViewById(R.id.tv_fork_num);
            tvOwnerName = root.findViewById(R.id.tv_owner_name);
            tvSinceStarNum = root.findViewById(R.id.tv_since_star_num);
            tvSide = root.findViewById(R.id.tv_side);
            sinceStarLay = root.findViewById(R.id.since_star_lay);
            ownerLay = root.findViewById(R.id.owner_lay);
            forkMark = root.findViewById(R.id.fork_mark);
            ViewUtils.setOnClick(root, R.id.iv_user_avatar, v -> onUserClick());
            if (tvSide != null && root.getResources().getConfiguration().fontScale > 1.1f) stack(tvSide);
        }
    }

    /** With a bigger font the date finds no room beside the numbers: it stands below them. */
    private static void stack(@NonNull TextView side) {
        LinearLayout row = (LinearLayout) side.getParent();
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.START);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) side.getLayoutParams();
        params.width = LinearLayout.LayoutParams.MATCH_PARENT;
        params.weight = 0;
        params.setMarginStart(0);
        side.setGravity(Gravity.START);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        Repository repository = data.get(position);
        boolean hasOwnerAvatar = !StringUtils.isBlank(repository.getOwner().getAvatarUrl());
        holder.tvRepoName.setText(hasOwnerAvatar ? repository.getName(): repository.getFullName());
        ViewUtils.setTextView(holder.tvRepoDescription, repository.getDescription());
        holder.tvStarNum.setText(String.valueOf(repository.getStargazersCount()));
        holder.tvForkNum.setText(String.valueOf(repository.getForksCount()));
        holder.tvOwnerName.setText(repository.getOwner().getLogin());

        if(StringUtils.isBlank(repository.getLanguage())){
            holder.tvLanguage.setText("");
            // the classic row keeps the place
            holder.languageColor.setVisibility(holder.tvSide == null ? View.INVISIBLE : View.GONE);
            holder.tvLanguage.setVisibility(holder.tvSide == null ? View.VISIBLE : View.GONE);
        } else {
            holder.languageColor.setVisibility(View.VISIBLE);
            holder.tvLanguage.setVisibility(View.VISIBLE);
            holder.tvLanguage.setText(repository.getLanguage());
            int languageColor = LanguageColorsHelper.INSTANCE.getColor(context, repository.getLanguage());
            holder.languageColor.setImageTintList(ColorStateList.valueOf(languageColor));
        }


        if (holder.tvSide == null) {
            bindClassic(holder, repository, hasOwnerAvatar);
        } else {
            // the own repositories need no picture and name of their owner
            User me = AppData.INSTANCE.getLoggedUser();
            boolean owner = hasOwnerAvatar && (me == null
                    || !repository.getOwner().getLogin().equalsIgnoreCase(me.getLogin()));
            holder.ivUserAvatar.setVisibility(owner ? View.VISIBLE : View.GONE);
            holder.tvOwnerName.setVisibility(owner ? View.VISIBLE : View.GONE);
            if (owner) loadAvatar(holder, repository);
            String since = sinceStars(repository);
            Date pushed = repository.getPushedAt();
            holder.tvSide.setText(since != null ? since : pushed == null ? ""
                    : StringUtils.getNewsTimeStr(context, pushed));
            holder.tvSide.setVisibility(since == null && pushed == null ? View.GONE : View.VISIBLE);
        }
        holder.forkMark.setVisibility(repository.isFork() ? View.VISIBLE : View.GONE);
    }

    private void bindClassic(@NonNull ViewHolder holder, @NonNull Repository repository, boolean hasOwnerAvatar) {
        if (holder.ownerLay == null || holder.sinceStarLay == null) return;
        holder.ivUserAvatar.setVisibility(hasOwnerAvatar ? View.VISIBLE : View.GONE);
        holder.ownerLay.setVisibility(hasOwnerAvatar ? View.VISIBLE : View.GONE);
        if (hasOwnerAvatar) {
            holder.sinceStarLay.setVisibility(View.GONE);
            loadAvatar(holder, repository);
            return;
        }
        String since = sinceStars(repository);
        holder.sinceStarLay.setVisibility(since == null ? View.INVISIBLE : View.VISIBLE);
        holder.tvSinceStarNum.setText(since == null ? "" : since);
    }

    private void loadAvatar(@NonNull ViewHolder holder, @NonNull Repository repository) {
        GlideApp.with(fragment)
                .load(repository.getOwner().getAvatarUrl())
                .onlyRetrieveFromCache(!PrefUtils.isLoadImageEnable())
                .into(holder.ivUserAvatar);
    }

    /** "120 stars today" in Trending. */
    @Nullable
    private String sinceStars(@NonNull Repository repository) {
        if (repository.getSinceStargazersCount() == 0 || repository.getSince() == null) return null;
        int text;
        switch (repository.getSince()) {
            case Daily:
                text = R.plurals.star_num_today;
                break;
            case Weekly:
                text = R.plurals.star_num_this_week;
                break;
            default:
                text = R.plurals.star_num_this_month;
        }
        int stars = repository.getSinceStargazersCount();
        return context.getResources().getQuantityString(text, stars, stars);
    }
}
