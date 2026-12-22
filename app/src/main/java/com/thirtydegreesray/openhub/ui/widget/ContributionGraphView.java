package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.Contributions;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The squares of a contribution calendar: a column per week with Sunday on top, the month names
 * above, GitHub's colors. A tapped day gets a border and goes to the listener.
 * The sizes match the weekday names in layout_contributions.xml.
 */
public class ContributionGraphView extends View {

    public interface Listener {
        void onDay(@NonNull Contributions.Day day);
    }

    private static final int[] DARK = {0xFF2D333B, 0xFF0E4429, 0xFF006D32, 0xFF26A641, 0xFF39D353};
    private static final int[] LIGHT = {0xFFEBEDF0, 0xFF9BE9A8, 0xFF40C463, 0xFF30A14E, 0xFF216E39};

    private final float density = getResources().getDisplayMetrics().density;
    private final float cell = 12 * density;
    private final float pitch = 15 * density;
    private final float monthsHeight = 16 * density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] colors = colors();
    private final GestureDetector gestures;

    private List<List<Contributions.Day>> weeks = Collections.emptyList();
    private Map<Integer, String> months = Collections.emptyMap();
    @Nullable private Contributions.Day selected;
    @Nullable private Listener listener;

    public ContributionGraphView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(1.5f * density);
        border.setColor(ViewUtils.getPrimaryTextColor(context));
        text.setTextSize(10 * density);
        text.setColor(ViewUtils.getSecondaryTextColor(context));
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                select(e.getX(), e.getY());
                return true;
            }
        });
    }

    /** GitHub's five shades for the theme of the app. */
    @NonNull
    public static int[] colors() {
        return AppUtils.isNightMode() ? DARK : LIGHT;
    }

    public void show(@NonNull Contributions contributions, @NonNull Listener listener) {
        this.listener = listener;
        weeks = contributions.weeks;
        months = contributions.months();
        selected = null;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // the month name over the last column may need more than the column
        float width = weeks.isEmpty() ? 0 : weeks.size() * pitch + pitch / 2;
        setMeasuredDimension((int) Math.ceil(width), (int) Math.ceil(monthsHeight + 7 * pitch));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        for (Map.Entry<Integer, String> month : months.entrySet()) {
            canvas.drawText(month.getValue(), month.getKey() * pitch, 10 * density, text);
        }
        float radius = 2 * density;
        float inset = border.getStrokeWidth() / 2;
        for (int column = 0; column < weeks.size(); column++) {
            float left = column * pitch;
            for (Contributions.Day day : weeks.get(column)) {
                float top = monthsHeight + day.weekday * pitch;
                fill.setColor(colors[day.level]);
                canvas.drawRoundRect(left, top, left + cell, top + cell, radius, radius, fill);
                if (day == selected) {
                    canvas.drawRoundRect(left + inset, top + inset, left + cell - inset, top + cell - inset,
                            radius, radius, border);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event) || super.onTouchEvent(event);
    }

    private void select(float x, float y) {
        int column = (int) (x / pitch);
        int row = (int) ((y - monthsHeight) / pitch);
        if (y < monthsHeight || column < 0 || column >= weeks.size()) return;
        for (Contributions.Day day : weeks.get(column)) {
            if (day.weekday != row) continue;
            selected = day;
            invalidate();
            performClick();
            if (listener != null) listener.onDay(day);
        }
    }
}
