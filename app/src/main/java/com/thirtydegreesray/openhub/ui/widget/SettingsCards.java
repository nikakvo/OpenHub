package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.ViewUtils;

/**
 * Every group of the settings on a card of the list style. A group starts at its title, a row
 * with the tag "look_group" in its layout.
 */
public final class SettingsCards extends RecyclerView.ItemDecoration {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float corner;
    private final int side;
    private final int gap;

    public SettingsCards(@NonNull Context context) {
        corner = Look.dimension(context, R.attr.look_corner);
        side = Math.round(Look.dimension(context, R.attr.look_side));
        gap = Math.round(Look.dimension(context, R.attr.look_gap)) * 2;
        fill.setColor(ViewUtils.getColorAttr(context, R.attr.card_background));
        line.setColor(ViewUtils.getColorAttr(context, R.attr.look_stroke));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(context.getResources().getDisplayMetrics().density);
    }

    private static boolean startsGroup(@NonNull View row) {
        return "look_group".equals(row.getTag());
    }

    @Override
    public void getItemOffsets(@NonNull Rect out, @NonNull View row, @NonNull RecyclerView list,
                               @NonNull RecyclerView.State state) {
        boolean last = list.getChildAdapterPosition(row) == state.getItemCount() - 1;
        out.set(side, startsGroup(row) ? gap : 0, side, last ? gap : 0);
    }

    @Override
    public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView list, @NonNull RecyclerView.State state) {
        int count = list.getChildCount();
        // a group that goes on above or below the screen has no corners there
        float beyond = corner + line.getStrokeWidth() + 1;
        float top = -beyond;
        boolean open = count > 0 && !startsGroup(list.getChildAt(0));
        for (int i = 0; i < count; i++) {
            View row = list.getChildAt(i);
            if (startsGroup(row)) {
                if (open) card(canvas, list, top, row.getTop() - gap);
                top = row.getTop();
                open = true;
            }
        }
        if (!open) return;
        View last = list.getChildAt(count - 1);
        boolean end = list.getChildAdapterPosition(last) == state.getItemCount() - 1;
        card(canvas, list, top, end ? last.getBottom() : Math.max(last.getBottom(), list.getHeight()) + beyond);
    }

    private void card(@NonNull Canvas canvas, @NonNull RecyclerView list, float top, float bottom) {
        float half = line.getStrokeWidth() / 2;
        float right = list.getWidth() - side;
        canvas.drawRoundRect(side, top, right, bottom, corner, corner, fill);
        canvas.drawRoundRect(side + half, top + half, right - half, bottom - half, corner, corner, line);
    }
}
