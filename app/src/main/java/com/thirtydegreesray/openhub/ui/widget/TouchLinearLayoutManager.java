package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/**
 * The same as {@link TouchScrollView} for lists with selectable texts: a text that takes the focus
 * because it was touched does not move the list, a focus from a keyboard or D-pad does.
 */
public class TouchLinearLayoutManager extends LinearLayoutManager {

    public TouchLinearLayoutManager(@NonNull Context context) {
        super(context);
    }

    @Override
    public boolean onRequestChildFocus(@NonNull RecyclerView parent, @NonNull RecyclerView.State state,
                                       @NonNull View child, @Nullable View focused) {
        return parent.isInTouchMode() || super.onRequestChildFocus(parent, state, child, focused);
    }
}
