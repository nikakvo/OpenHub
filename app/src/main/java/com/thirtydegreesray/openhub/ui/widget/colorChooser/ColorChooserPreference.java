

package com.thirtydegreesray.openhub.ui.widget.colorChooser;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.graphics.BlendModeColorFilterCompat;
import androidx.core.graphics.BlendModeCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.ui.widget.ColorGridDialog;
import com.thirtydegreesray.openhub.util.MatrixColor;
import com.thirtydegreesray.openhub.util.PrefUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Created on 2017/8/4.
 *
 * @author ThirtyDegreesRay
 */

public class ColorChooserPreference extends Preference {

    private ColorChooserCallback colorChooserCallback;
    private int oriColor;

    public ColorChooserPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init();
    }

    public ColorChooserPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public ColorChooserPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ColorChooserPreference(Context context) {
        super(context);
        init();
    }

    public void setColorChooserCallback(ColorChooserCallback colorChooserCallback) {
        this.colorChooserCallback = colorChooserCallback;
    }

    private void init() {
        setWidgetLayoutResource(R.layout.preference_widget_color);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View colorView = holder.findViewById(R.id.color_view);
        colorView.setBackgroundResource(R.drawable.shape_circle);
        colorView.getBackground().setColorFilter(BlendModeColorFilterCompat
                .createBlendModeColorFilterCompat(getSelectedColor(), BlendModeCompat.SRC_IN));
    }

    @Override
    protected void onClick() {
        super.onClick();
        oriColor = getSelectedColor();
        ColorGridDialog.show(BaseActivity.getCurActivity(), title(),
                getColors(), oriColor, this::onColorSelection);
    }

    private void onColorSelection(@ColorInt int selectedColor) {
        if (isMatrix()) MatrixColor.save(getContext(), getKey(), getColorIndex(selectedColor));
        else PrefUtils.set(PrefUtils.ACCENT_COLOR, getColorIndex(selectedColor));
        if (colorChooserCallback != null && oriColor != selectedColor) {
            colorChooserCallback.onColorChanged(oriColor, selectedColor);
        }
    }

    /** The same row for the colors of the Matrix as for the accent color of the theme. */
    private boolean isMatrix() {
        return MatrixColor.PREF.equals(getKey()) || isRain();
    }

    private boolean isRain() {
        return MatrixColor.RAIN.equals(getKey());
    }

    @StringRes
    private int title() {
        return isRain() ? R.string.rain_color_title
                : isMatrix() ? R.string.matrix_color_title : R.string.theme_accent_color;
    }

    @NonNull
    private int[] getColors() {
        return getContext().getResources().getIntArray(isRain() ? R.array.rain_color_array
                : isMatrix() ? R.array.matrix_color_array : R.array.accent_color_array);
    }

    private int getColorByIndex(int index) {
        return getColorList().get(index);
    }

    private int getColorIndex(int color) {
        return getColorList().indexOf(color);
    }

    private int getSelectedColor() {
        return getColorByIndex(isMatrix() ? MatrixColor.index(getContext(), getKey()) : PrefUtils.getAccentColor());
    }

    private List<Integer> getColorList() {
        int[] colorsResId = getColors();
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < colorsResId.length; i++) {
            list.add(colorsResId[i]);
        }
        return list;
    }

    public interface ColorChooserCallback {
        void onColorChanged(@ColorInt int oriColor, @ColorInt int selectedColor);
    }
}
