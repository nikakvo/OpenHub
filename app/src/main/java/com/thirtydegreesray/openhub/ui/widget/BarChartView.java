package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.util.Insights;
import com.thirtydegreesray.openhub.util.ViewUtils;

import java.util.Collections;
import java.util.List;

/**
 * Bars over the whole width, the highest one as high as the view. The part of different people
 * is drawn strong inside the pale bar. A bar without a number is a short grey line at the
 * bottom, so a gap does not look like a quiet day. A tapped bar goes to the listener.
 */
public class BarChartView extends View {

    public interface Listener {
        void onBar(@NonNull Insights.Bar bar);
    }

    private final float density = getResources().getDisplayMetrics().density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int gapColor;
    private final GestureDetector gestures;

    private List<Insights.Bar> bars = Collections.emptyList();
    private int color;
    private int selected = -1;
    @Nullable private Listener listener;

    public BarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        color = ViewUtils.getAccentColor(context);
        gapColor = ViewUtils.getSecondaryTextColor(context) & 0x00FFFFFF | 0x66000000;
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                if (bars.isEmpty() || getWidth() == 0) return false;
                select(Math.max(0, Math.min(bars.size() - 1, (int) (e.getX() * bars.size() / getWidth()))));
                return true;
            }
        });
    }

    public void setColor(@ColorInt int color) {
        this.color = color;
        invalidate();
    }

    public void show(@NonNull List<Insights.Bar> bars, @NonNull Listener listener) {
        this.bars = bars;
        this.listener = listener;
        selected = -1;
        invalidate();
    }

    private void select(int index) {
        selected = index;
        invalidate();
        performClick();
        if (listener != null) listener.onBar(bars.get(index));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (bars.isEmpty()) return;
        int max = 1;
        for (Insights.Bar bar : bars) max = Math.max(max, bar.count);
        float slot = getWidth() / (float) bars.size();
        float space = Math.min(4 * density, slot * 0.3f);
        for (int i = 0; i < bars.size(); i++) {
            Insights.Bar bar = bars.get(i);
            float left = i * slot + space / 2;
            float right = (i + 1) * slot - space / 2;
            if (bar.known == 0) {
                paint.setColor(gapColor);
                canvas.drawRect(left, getHeight() - density, right, getHeight(), paint);
                continue;
            }
            boolean strong = bar.uniques < 0 || i == selected;
            paint.setColor(strong ? color : color & 0x00FFFFFF | 0x59000000);
            // a quiet day is a thin line in the color of the chart
            drawBar(canvas, left, right, Math.max(density, bar.count * (float) getHeight() / max));
            if (bar.uniques > 0 && i != selected) {
                paint.setColor(color);
                drawBar(canvas, left, right, bar.uniques * (float) getHeight() / max);
            }
        }
    }

    private void drawBar(@NonNull Canvas canvas, float left, float right, float height) {
        float radius = Math.min(2 * density, (right - left) / 3);
        canvas.drawRoundRect(left, getHeight() - height, right, getHeight(), radius, radius, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event) || super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
