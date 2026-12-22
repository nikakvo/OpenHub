package com.thirtydegreesray.openhub.ui.adapter;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.text.HtmlCompat;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.mvp.model.Release;
import com.thirtydegreesray.openhub.mvp.model.ReleaseAsset;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseAdapter;
import com.thirtydegreesray.openhub.ui.adapter.base.BaseViewHolder;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.ReleaseFiles;
import com.thirtydegreesray.openhub.util.StringUtils;

import java.util.List;


/**
 * Created by ThirtyDegreesRay on 2017/9/16 12:14:02
 */

public class ReleasesAdapter extends BaseAdapter<ReleasesAdapter.ViewHolder, Release> {

    /** Files shown in a row. */
    private static final int FILES = 3;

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
        return Look.layout(context, R.layout.layout_item_release, R.layout.layout_item_release_classic);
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
        if (holder.files != null && holder.downloads != null) {
            if (model.isDraft() || model.isPreRelease()) Look.pill(holder.badge);
            else Look.pill(holder.badge, context.getColor(R.color.pull_open), 0);
            showFiles(holder, model);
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

    /** The first files with their downloads; the rest is on the release's own page. */
    private void showFiles(@NonNull ViewHolder holder, @NonNull Release release) {
        List<ReleaseAsset> files = release.getAssets();
        int count = files == null ? 0 : files.size();
        holder.files.removeAllViews();
        holder.files.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        holder.downloads.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        if (count == 0) return;
        holder.downloads.setText(ReleaseFiles.summary(context, release));
        LayoutInflater inflater = LayoutInflater.from(context);
        for (int i = 0; i < Math.min(count, FILES); i++) {
            ReleaseAsset file = files.get(i);
            View row = inflater.inflate(R.layout.layout_item_release_file, holder.files, false);
            ((TextView) row.findViewById(R.id.file_name)).setText(file.getName());
            ((TextView) row.findViewById(R.id.file_meta)).setText(ReleaseFiles.meta(context, release, file));
            if (Look.hasBigText(context)) stack(row);
            row.setOnClickListener(v -> ReleaseFiles.download(context, release, file));
            holder.files.addView(row);
        }
    }

    /** Name and numbers do not fit side by side: one below the other. */
    private static void stack(@NonNull View row) {
        LinearLayout texts = row.findViewById(R.id.file_texts);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.START);
        for (int i = 0; i < texts.getChildCount(); i++) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) texts.getChildAt(i).getLayoutParams();
            params.width = LinearLayout.LayoutParams.MATCH_PARENT;
            params.weight = 0;
            params.setMarginStart(0);
        }
    }

    class ViewHolder extends BaseViewHolder {

        TextView releaseName;
        TextView title;
        TextView badge;
        TextView time;
        TextView body;
        /** Not in the classic row. */
        @Nullable TextView downloads;
        @Nullable LinearLayout files;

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
            downloads = root.findViewById(R.id.release_downloads);
            files = root.findViewById(R.id.release_files);
        }
    }

}
