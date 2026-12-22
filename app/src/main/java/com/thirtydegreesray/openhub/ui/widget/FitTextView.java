package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * One line that gets smaller instead of being cut when its place is too narrow (names below the
 * numbers of a page with a big font size).
 */
public final class FitTextView extends AppCompatTextView {

    private static final float SMALLEST = 0.5f;

    private final float fullSize;

    public FitTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        fullSize = getTextSize();
        setSingleLine(true);
        setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            int width = MeasureSpec.getSize(widthSpec) - getCompoundPaddingLeft() - getCompoundPaddingRight();
            TextPaint paint = new TextPaint(getPaint());
            paint.setTextSize(fullSize);
            float needed = paint.measureText(getText().toString());
            float scale = needed <= width || needed == 0 ? 1 : Math.max(SMALLEST, width / needed * 0.98f);
            float size = fullSize * scale;
            if (Math.abs(size - getTextSize()) > 0.5f) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
