// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.timer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;

import java.util.Locale;

/** A stationary indicator in the timer card gutter. Never takes touch input. */
public final class TimerPageIndicator extends View {
    static final int MAX_DOTS = 7;
    private final float mDp;
    private final Paint mInk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mActive;
    private final int mMuted;
    private int mCount;
    private int mPage;
    private int[] mStates;
    private String mOrdinal;
    private String mTotal;

    public TimerPageIndicator(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDp = getResources().getDisplayMetrics().density;
        mActive = ThemeUtils.resolveColor(context, R.attr.colorPrimary);
        mMuted = ThemeUtils.resolveColor(context, R.attr.colorOnSurfaceVariant);
        mInk.setStrokeCap(Paint.Cap.ROUND);
        mInk.setTextAlign(Paint.Align.CENTER);
        setVisibility(GONE);
    }

    void showPage(int page, int count, int[] states) {
        if (mCount == count && mPage == page) {
            return;
        }
        mPage = page;
        mCount = count;
        if (count < 2) {
            setVisibility(GONE);
            setContentDescription(null);
            return;
        }
        mStates = states;
        mOrdinal = String.format(Locale.getDefault(), "%d", page + 1);
        mTotal = String.format(Locale.getDefault(), "%d", count);
        setContentDescription(getResources().getString(
                R.string.timer_page_position, page + 1, count));
        setVisibility(VISIBLE);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mCount < 2) {
            return;
        }
        final float x = getWidth() / 2f;
        final int dots = Math.min(mCount, MAX_DOTS);
        final float step = 16f * mDp;
        // Keep the exact position available when the dots form a sliding window.
        final boolean compact = getHeight() < (dots + (mCount > dots ? 3 : 1)) * step;
        final boolean numbers = compact || mCount > dots;
        final float numbersHeight = numbers ? 36f * mDp : 0;
        if (!compact) {
            final float top = (getHeight() - numbersHeight - (dots - 1) * step) / 2f;
            for (int i = 0; i < dots; i++) {
                final float y = top + i * step;
                final int state = mStates[i];
                if (state == R.drawable.ic_swipe_circle_light) {
                    mInk.setColor(mActive);
                    mInk.setStrokeWidth(6f * mDp);
                    canvas.drawLine(x, y - 4f * mDp, x, y + 4f * mDp, mInk);
                } else {
                    final boolean more = state == R.drawable.ic_swipe_circle_top
                            || state == R.drawable.ic_swipe_circle_bottom;
                    mInk.setColor(mMuted);
                    mInk.setAlpha(more ? 110 : 165);
                    canvas.drawCircle(x, y, (more ? 1.75f : 2.5f) * mDp, mInk);
                }
            }
        }
        if (numbers) {
            final float y = getHeight() / 2f + (compact ? 0f : dots * step / 2f);
            mInk.setTextSize(11f * mDp);
            final float width = Math.max(mInk.measureText(mTotal), mInk.measureText(mOrdinal));
            if (width > getWidth() - 2f * mDp) {
                mInk.setTextSize(mInk.getTextSize() * (getWidth() - 2f * mDp) / width);
            }
            mInk.setColor(mActive);
            canvas.drawText(mOrdinal, x, y - 4f * mDp, mInk);
            mInk.setColor(mMuted);
            mInk.setStrokeWidth(mDp);
            canvas.drawLine(x - 5f * mDp, y, x + 5f * mDp, y, mInk);
            canvas.drawText(mTotal, x, y + 12f * mDp, mInk);
        }
    }
}
