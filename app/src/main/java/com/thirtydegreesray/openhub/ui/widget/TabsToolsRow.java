package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * The Write / Preview tabs on the left and the tool buttons on the right, in one line. When
 * both do not fit (largest font and display size) the buttons move to a second line on the
 * right, so no tab and no button is cut off. Two children: the tabs, then the buttons.
 */
public class TabsToolsRow extends ViewGroup {

    public TabsToolsRow(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    private boolean oneLine(int width) {
        View tabs = getChildAt(0);
        View tools = getChildAt(1);
        int toolsWidth = tools.getVisibility() == GONE ? 0 : tools.getMeasuredWidth();
        return tabs.getMeasuredWidth() + toolsWidth <= width;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
        int childWidth = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.AT_MOST);
        int childHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        View tabs = getChildAt(0);
        View tools = getChildAt(1);
        tabs.measure(childWidth, childHeight);
        tools.measure(childWidth, childHeight);
        int toolsHeight = tools.getVisibility() == GONE ? 0 : tools.getMeasuredHeight();
        int height = oneLine(width) ? Math.max(tabs.getMeasuredHeight(), toolsHeight)
                : tabs.getMeasuredHeight() + toolsHeight;
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),
                resolveSize(height + getPaddingTop() + getPaddingBottom(), heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int left = getPaddingLeft();
        int right = r - l - getPaddingRight();
        int top = getPaddingTop();
        View tabs = getChildAt(0);
        View tools = getChildAt(1);
        boolean oneLine = oneLine(right - left);
        int lineHeight = oneLine ? getMeasuredHeight() - top - getPaddingBottom() : tabs.getMeasuredHeight();
        int tabsTop = top + (lineHeight - tabs.getMeasuredHeight()) / 2;
        tabs.layout(left, tabsTop, left + tabs.getMeasuredWidth(), tabsTop + tabs.getMeasuredHeight());
        if (tools.getVisibility() == GONE) return;
        int toolsTop = oneLine ? top + (lineHeight - tools.getMeasuredHeight()) / 2 : top + lineHeight;
        tools.layout(right - tools.getMeasuredWidth(), toolsTop, right, toolsTop + tools.getMeasuredHeight());
    }
}
