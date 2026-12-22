package com.thirtydegreesray.openhub.ui.adapter;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.text.HtmlCompat;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.util.StringUtils;


/**
 * Created by ThirtyDegreesRay on 2017/9/16 12:14:02
 */

public class ReleasesAdapter extends BaseAdapter<ReleasesAdapter.ViewHolder, Release> {

    /** Which release GitHub calls Latest; null until it said so, or when there is none. */
    @Nullable private String latestId;

    public void setLatestId(@Nullable String latestId) {
        if (java.util.Objects.equals(this.latestId, latestId)) return;
        this.latestId = latestId;
        notifyDataSetChanged();
    }

    public ReleasesAdapter(Context context, BaseFragment fragment) {
        super(context, fragment);
    }

    @Override
    protected int getLayoutId(int viewType) {
        return R.layout.layout_item_release;
    }

    @Override
    protected ViewHolder getViewHolder(View itemView, int viewType) {
        return new ViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        Release model = data.get(position);
        String tag = StringUtils.isBlank(model.getTagName())
                ? context.getString(R.string.release_draft_badge) : model.getTagName();
        holder.releaseName.setText(tag);
        String title = model.getName();
        boolean showTitle = !StringUtils.isBlank(title) && !title.equals(model.getTagName());
        holder.title.setText(showTitle ? title : "");
        holder.title.setVisibility(showTitle ? View.VISIBLE : View.GONE);
        if (model.isDraft()) {
            holder.badge.setText(R.string.release_draft_badge);
            holder.badge.setVisibility(View.VISIBLE);
        } else if (model.isPreRelease()) {
            holder.badge.setText(R.string.release_prerelease_badge);
            holder.badge.setVisibility(View.VISIBLE);
        } else if (latestId != null && latestId.equals(model.getId())) {
            holder.badge.setText(R.string.release_latest_badge);
            holder.badge.setVisibility(View.VISIBLE);
        } else {
            holder.badge.setVisibility(View.GONE);
        }
        holder.time.setText(model.getDisplayDate() == null ? ""
                : StringUtils.getNewsTimeStr(context, model.getDisplayDate()));
        if(!StringUtils.isBlank(model.getBodyHtml())){
            holder.body.setText(com.thirtydegreesray.openhub.util.QuoteStyle.apply(context, HtmlCompat.fromHtml(model.getBodyHtml(), HtmlCompat.FROM_HTML_MODE_LEGACY)));
            holder.body.setVisibility(View.VISIBLE);
        } else {
            holder.body.setText("");
            holder.body.setVisibility(View.GONE);
        }
    }

    class ViewHolder extends BaseViewHolder {

        TextView releaseName;
        TextView title;
        TextView badge;
        TextView time;
        TextView body;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        @Override
        protected void bindViews(View root) {
            super.bindViews(root);
            releaseName = root.findViewById(R.id.release_name);
            title = root.findViewById(R.id.release_title);
            badge = root.findViewById(R.id.release_badge);
            time = root.findViewById(R.id.time);
            body = root.findViewById(R.id.body);
        }
    }

}
