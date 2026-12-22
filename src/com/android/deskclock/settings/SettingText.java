// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** A setting and its value share one line only when both fit at the user's text size. */
public final class SettingText extends ViewGroup {
    private final int mColumnGap;
    private final int mLineGap;
    private boolean mInline;

    public SettingText(Context context, AttributeSet attrs) {
        super(context, attrs);
        final float density = getResources().getDisplayMetrics().density;
        mColumnGap = Math.round(12 * density);
        mLineGap = Math.round(3 * density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final TextView title = (TextView) getChildAt(0);
        final TextView value = (TextView) getChildAt(1);
        final int width = MeasureSpec.getSize(widthSpec);
        final int available = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? widthSpec : MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
        final int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        title.measure(available, natural);
        int desired = title.getMeasuredWidth();
        int height = title.getMeasuredHeight();
        mInline = false;
        if (value.getVisibility() != GONE) {
            value.measure(available, natural);
            final int both = desired + mColumnGap + value.getMeasuredWidth();
            mInline = title.getLineCount() == 1 && value.getLineCount() == 1
                    && (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED || both <= width);
            if (mInline) {
                desired = both;
                height = Math.max(height, value.getMeasuredHeight());
            } else {
                desired = Math.max(desired, value.getMeasuredWidth());
                height += mLineGap + value.getMeasuredHeight();
            }
        }
        setMeasuredDimension(resolveSize(desired, widthSpec), resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final View title = getChildAt(0);
        final View value = getChildAt(1);
        final boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        place(title, rtl, mInline ? (getHeight() - title.getMeasuredHeight()) / 2 : 0);
        if (value.getVisibility() != GONE) {
            place(value, mInline ? !rtl : rtl, mInline
                    ? (getHeight() - value.getMeasuredHeight()) / 2 : title.getBottom() + mLineGap);
        }
    }

    private void place(View view, boolean atRight, int y) {
        final int x = atRight ? getWidth() - view.getMeasuredWidth() : 0;
        view.layout(x, y, x + view.getMeasuredWidth(), y + view.getMeasuredHeight());
    }
}
