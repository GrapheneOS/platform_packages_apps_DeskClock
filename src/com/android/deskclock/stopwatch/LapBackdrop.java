/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.deskclock.stopwatch;

import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;

/** Fade the last few pixels into the controls while there are more laps below. */
final class LapBackdrop extends RecyclerView.OnScrollListener {
    private final RecyclerView mList;
    private final View mEdge;
    private boolean mStarted;

    LapBackdrop(RecyclerView list, View edge) {
        mList = list;
        mEdge = edge;
        final int surface = ThemeUtils.resolveColor(edge.getContext(), R.attr.colorSurface);
        edge.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { ColorUtils.setAlphaComponent(surface, 0),
                        ColorUtils.setAlphaComponent(surface, 100), surface }));
        list.addOnScrollListener(this);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> update());
    }

    void start() {
        mStarted = true;
        update();
    }

    void stop() {
        mStarted = false;
        update();
    }

    @Override
    public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
        update();
    }

    void update() {
        final boolean show = mStarted && mList.isShown() && mList.canScrollVertically(1);
        mEdge.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
    }
}
