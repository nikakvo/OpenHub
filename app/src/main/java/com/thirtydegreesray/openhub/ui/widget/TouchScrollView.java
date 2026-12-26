package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/**
 * For pages with long selectable texts. A selectable text takes the focus when it is touched,
 * and a scroll view then moves the page to show the start of it: the text jumps away under the
 * finger. Here only a focus that did not come from a touch (keyboard, D-pad) moves the page.
 * Selecting past the edge of the screen still scrolls.
 */
public class TouchScrollView extends NestedScrollView {

    private boolean focusByTouch;

    public TouchScrollView(@NonNull Context context) {
        super(context);
    }

    public TouchScrollView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void requestChildFocus(View child, View focused) {
        focusByTouch = isInTouchMode();
        super.requestChildFocus(child, focused);
        focusByTouch = false;
    }

    @Override
    protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        return focusByTouch ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
    }
}
