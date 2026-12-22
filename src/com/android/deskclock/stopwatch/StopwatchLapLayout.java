// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.stopwatch;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.LinearLayout;

import com.android.deskclock.R;

/** Moves the live dial between the full and lap layouts without resizing text boxes mid-frame. */
public final class StopwatchLapLayout extends LinearLayout {
    private final ValueAnimator mMotion = ValueAnimator.ofFloat(0f, 1f);
    private View mWrapper;
    private View mDial;
    private View mReadout;
    private View mCurrentLap;
    private View mHistory;
    private boolean mShowingLaps;
    private float mOffsetX;
    private float mOffsetY;
    private float mDialRatio;
    private float mTextRatio;

    public StopwatchLapLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        mMotion.setDuration(300);
        mMotion.setInterpolator(AnimationUtils.loadInterpolator(context,
                android.R.interpolator.fast_out_slow_in));
        mMotion.addUpdateListener(animation -> applyProgress(animation.getAnimatedFraction()));
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mWrapper = findViewById(R.id.stopwatch_time_wrapper);
        mDial = findViewById(R.id.stopwatch_dial);
        mReadout = findViewById(R.id.stopwatch_readout);
        mCurrentLap = findViewById(R.id.stopwatch_current_lap);
        mHistory = findViewById(R.id.stopwatch_history);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final boolean show = mHistory.getVisibility() == VISIBLE;
        if (show == mShowingLaps) {
            // Ordinary clock updates and later laps must not restart or cut short the move.
            if (changed && mMotion.isStarted()) {
                mMotion.end();
            }
            super.onLayout(changed, left, top, right, bottom);
            return;
        }

        // Capture the displayed geometry, even if Reset interrupted the first lap.
        final float oldX = centerX() + mDial.getTranslationX();
        final float oldY = centerY() + mDial.getTranslationY();
        final float oldDiameter = diameter() * mDial.getScaleX();
        final float oldText = mReadout.getHeight() * mReadout.getScaleY() * mDial.getScaleY();
        mMotion.cancel();
        mShowingLaps = show;

        // Measure and position both TextViews together at their destination before drawing.
        super.onLayout(changed, left, top, right, bottom);
        if (!isLaidOut() || !isShown() || getWindowVisibility() != VISIBLE
                || oldDiameter <= 0 || oldText <= 0 || diameter() == 0 || mReadout.getHeight() == 0
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        && !ValueAnimator.areAnimatorsEnabled())) {
            applyProgress(1f);
            return;
        }

        mOffsetX = oldX - centerX();
        mOffsetY = oldY - centerY();
        mDialRatio = oldDiameter / diameter();
        mTextRatio = oldText / mReadout.getHeight();
        applyProgress(0f);
        mMotion.start();
    }

    private float centerX() {
        return mWrapper.getLeft() + mDial.getLeft() + mDial.getWidth() * 0.5f;
    }

    private float centerY() {
        return mWrapper.getTop() + mDial.getTop() + mDial.getHeight() * 0.5f;
    }

    private int diameter() {
        return Math.min(mDial.getWidth(), mDial.getHeight());
    }

    private void applyProgress(float progress) {
        final float remaining = 1f - progress;
        final float scale = 1f + (mDialRatio - 1f) * remaining;
        mDial.setTranslationX(mOffsetX * remaining);
        mDial.setTranslationY(mOffsetY * remaining);
        mDial.setScaleX(scale);
        mDial.setScaleY(scale);

        // The large font has a size cap. Correct for it on the entire row, including hundredths.
        final float textScale = (1f + (mTextRatio - 1f) * remaining) / scale;
        mReadout.setScaleX(textScale);
        mReadout.setScaleY(textScale);

        // Reveal the table behind the moving edge. Reset hides the old lap immediately.
        final float reveal = mShowingLaps ? remaining : 0f;
        final boolean vertical = getOrientation() == VERTICAL;
        final int direction = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1 : 1;
        mHistory.setTranslationX(vertical ? 0f : direction * mHistory.getWidth() * reveal);
        mHistory.setTranslationY(vertical ? mHistory.getHeight() * reveal : 0f);
        mHistory.setAlpha(1f - reveal);
        mCurrentLap.setAlpha(1f - reveal);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mMotion.isStarted()) {
            mMotion.end();
        }
        super.onDetachedFromWindow();
    }
}
