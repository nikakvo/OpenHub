package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.AppUtils;
import com.thirtydegreesray.openhub.util.Look;
import com.thirtydegreesray.openhub.util.MatrixColor;

/** A tiny picture of a list style, in the colors of the dark or light theme (Settings - List style). */
public final class LookPreview extends View {

    private static final float[] NAMES = {0.42f, 0.62f, 0.34f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final String look;
    private final float dp;
    private final boolean night = AppUtils.isNightMode();

    public LookPreview(@NonNull Context context, @NonNull String look) {
        super(context);
        this.look = look;
        dp = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // the corners of the picture
        setClipToOutline(true);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * dp);
            }
        });
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Math.round(64 * dp), Math.round(60 * dp));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!Look.AUTOMATIC.equals(look)) {
            draw(canvas, look);
            return;
        }
        // half and half: it follows the side menu
        draw(canvas, Look.CARDS);
        canvas.save();
        canvas.clipRect(getWidth() / 2f, 0, getWidth(), getHeight());
        draw(canvas, Look.MATRIX);
        canvas.restore();
    }

    private void draw(@NonNull Canvas canvas, @NonNull String style) {
        boolean compact = Look.COMPACT.equals(style);
        boolean matrix = Look.MATRIX.equals(style);
        boolean classic = Look.CLASSIC.equals(style);
        fill(canvas, matrix ? color(R.attr.mx_window) : compact ? (night ? 0xFF17191D : 0xFFFFFFFF)
                : night ? 0xFF22252A : 0xFFE3E8ED, 0, 0, getWidth(), getHeight(), 0);
        float side = compact ? 0 : classic ? 3 * dp : 5 * dp;
        float gap = compact ? 0 : classic ? 2 * dp : 3 * dp;
        float corner = compact ? 0 : classic ? dp : matrix ? 2 * dp : 5 * dp;
        float height = (getHeight() - 2 * gap - 2 * gap) / 3f;
        for (int i = 0; i < 3; i++) {
            float top = gap + i * (height + gap);
            float right = getWidth() - side;
            if (matrix) {
                fill(canvas, color(R.attr.mx_stroke), side, top, right, top + height, corner);
                fill(canvas, color(R.attr.mx_card), side + dp, top + dp, right - dp, top + height - dp, corner);
            } else if (compact) {
                fill(canvas, night ? 0xFF3B4047 : 0xFFC9D0D7, 0, top + height - dp, getWidth(), top + height, 0);
            } else {
                fill(canvas, night ? 0xFF2D3035 : 0xFFFFFFFF, side, top, right, top + height, corner);
            }
            float left = side + 5 * dp;
            if (classic) {
                paint.setColor(night ? 0xFF46505C : 0xFFB4BDC6);
                canvas.drawCircle(left + 3 * dp, top + height / 2, 3.5f * dp, paint);
                left += 10 * dp;
            }
            int name = matrix ? color(R.attr.mx_accent) : compact ? (night ? 0xFFF2F4F6 : 0xFF1F2328)
                    : night ? 0xFF40C4FF : 0xFF0068B5;
            float middle = top + height / 2;
            fill(canvas, name, left, middle - 4 * dp, left + NAMES[i] * getWidth(), middle - dp, dp);
            fill(canvas, matrix ? 0x80000000 | MatrixColor.rgb(color(R.attr.mx_secondary)) : night ? 0xFF6B737C : 0xFFA3ABB3, left, middle + dp,
                    left + 0.5f * getWidth(), middle + 3 * dp, dp);
        }
    }

    private int color(int attr) {
        return MatrixColor.get(getContext(), attr);
    }

    private void fill(Canvas canvas, int color, float left, float top, float right, float bottom, float corner) {
        paint.setColor(color);
        canvas.drawRoundRect(left, top, right, bottom, corner, corner, paint);
    }
}
