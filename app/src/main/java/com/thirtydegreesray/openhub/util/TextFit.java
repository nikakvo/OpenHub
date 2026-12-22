package com.thirtydegreesray.openhub.util;

import java.util.function.DoubleUnaryOperator;

/** The size at which one line of text fits a width (pure, tested). */
public final class TextFit {

    private static final float STEP = 0.5f;

    private TextFit() {
    }

    /**
     * Every size is measured: letters can be rounded to whole pixels, so a line at 90 % of the size
     * may need more than 90 % of the width.
     *
     * @param widthAt the width of the line at a text size
     * @return {@code full} when it fits, else the largest smaller size that does, {@code smallest} at least
     */
    public static float size(float full, float smallest, float width, DoubleUnaryOperator widthAt) {
        double needed = Math.ceil(widthAt.applyAsDouble(full));
        if (needed <= width || needed == 0) return full;
        float size = Math.max(smallest, (float) (full * width / needed));
        while (size > smallest && Math.ceil(widthAt.applyAsDouble(size)) > width) {
            size = Math.max(smallest, size - STEP);
        }
        return size;
    }
}
