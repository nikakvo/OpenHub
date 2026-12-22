package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.thirtydegreesray.openhub.util.TextFit;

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
            String text = getText().toString();
            float size = TextFit.size(fullSize, fullSize * SMALLEST, width, at -> {
                paint.setTextSize((float) at);
                return paint.measureText(text);
            });
            if (size != getTextSize()) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
