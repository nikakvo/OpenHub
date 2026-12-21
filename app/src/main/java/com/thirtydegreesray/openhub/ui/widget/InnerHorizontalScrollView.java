package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.HorizontalScrollView;

import androidx.annotation.Nullable;

/**
 * Scrolls sideways inside a page of a ViewPager: the page is not turned while there is more to
 * see here, and is when the end is reached. Up and down moves stay with the page.
 */
public class InnerHorizontalScrollView extends HorizontalScrollView {

    private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private float downX;
    private float downY;

    public InnerHorizontalScrollView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        ViewParent parent = getParent();
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            parent.requestDisallowInterceptTouchEvent(true);
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) {
                parent.requestDisallowInterceptTouchEvent(false);
            } else if (Math.abs(dx) > slop && Math.abs(dx) >= Math.abs(dy)
                    && !canScrollHorizontally(dx > 0 ? -1 : 1)) {
                parent.requestDisallowInterceptTouchEvent(false);
            }
        }
        return super.dispatchTouchEvent(event);
    }
}
