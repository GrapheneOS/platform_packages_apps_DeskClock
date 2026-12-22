/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.deskclock.stopwatch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;

/** Marks seconds within the current minute, independent of the lengths of recorded laps. */
public final class StopwatchDial extends FrameLayout {
    private final float mDensity;
    private final Paint mMinor;
    private final Paint mMajor;
    private final Paint mActive;
    private final float[] mShortTicks = new float[48 * 4];
    private final float[] mLongTicks = new float[12 * 4];
    private final float[] mMarker = new float[4];

    private TextView mTime;
    private TextView mFraction;
    private TextView mLapName;
    private TextView mSplit;
    private TextView mSplitFraction;
    private float mMaxTextSize;
    private float mMaxSplitSize;
    private float mCenter;
    private int mMillisInMinute;
    private boolean mDrawTicks;

    public StopwatchDial(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        final int neutral = ThemeUtils.resolveColor(context, R.attr.colorOnSurfaceVariant);
        mMinor = tickPaint(neutral, 1.6f, 85);
        mMajor = tickPaint(neutral, 2, 170);
        mActive = tickPaint(ThemeUtils.resolveColor(context, R.attr.colorPrimary), 5, 255);
        setWillNotDraw(false);
    }

    private Paint tickPaint(int color, float width, int alpha) {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setAlpha(alpha);
        paint.setStrokeWidth(width * mDensity);
        paint.setStrokeCap(Paint.Cap.ROUND);
        return paint;
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mTime = findViewById(R.id.stopwatch_time_text);
        mFraction = findViewById(R.id.stopwatch_hundredths_text);
        mLapName = findViewById(R.id.stopwatch_lap_name);
        mSplit = findViewById(R.id.stopwatch_split_time);
        mSplitFraction = findViewById(R.id.stopwatch_split_fraction);
        mMaxTextSize = mTime.getTextSize();
        mMaxSplitSize = mSplit.getTextSize();
    }

    void setElapsedTime(long elapsed) {
        // Reduce before converting to float so even long runs retain millisecond precision.
        final int millis = (int) (Math.max(0L, elapsed) % DateUtils.MINUTE_IN_MILLIS);
        if (millis != mMillisInMinute) {
            mMillisInMinute = millis;
            if (mDrawTicks) {
                invalidate();
            }
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int availableWidth = MeasureSpec.getSize(widthSpec);
        final int availableHeight = MeasureSpec.getSize(heightSpec);
        final int diameter = Math.min(Math.round(320 * mDensity),
                Math.min(availableWidth, availableHeight));
        // In a shallow split-screen window give the text the full available width.
        mDrawTicks = diameter >= 152 * mDensity;
        final int width = mDrawTicks ? diameter : availableWidth;
        final int height = mDrawTicks ? diameter : availableHeight;

        // Scale the two parts together. Measuring the full readout keeps it centered at rollover.
        final float unitWidth = relativeWidth(mTime) + 0.48f * relativeWidth(mFraction);
        final float inner = width - (mDrawTicks ? 48 : 16) * mDensity;
        final float size = Math.max(1f, Math.min(mMaxTextSize,
                Math.min(height * 0.22f, inner / Math.max(1f, unitWidth))));
        resize(mTime, size);
        resize(mFraction, size * 0.48f);
        reserveFractionWidth(mFraction);
        if (mLapName.length() > 0) {
            final float units = relativeWidth(mLapName) + relativeWidth(mSplit)
                    + relativeWidth(mSplitFraction);
            final float space = (mDrawTicks ? width * 0.70f : width) - 22 * mDensity;
            final float splitSize = Math.max(1f, Math.min(mMaxSplitSize,
                    Math.min(height * 0.09f, space / Math.max(1f, units))));
            resize(mLapName, splitSize);
            resize(mSplit, splitSize);
            resize(mSplitFraction, splitSize);
            reserveFractionWidth(mSplitFraction);
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private static float relativeWidth(TextView view) {
        final CharSequence text = view.getText();
        return view.getPaint().measureText(text, 0, text.length()) / view.getTextSize();
    }

    // A fixed width for the localized decimal and two tabular digits avoids a layout per tick.
    private static void reserveFractionWidth(TextView view) {
        if (view.length() != 0) {
            final int width = (int) Math.ceil(view.getTextSize() * relativeWidth(view)) + 1;
            if (view.getMinWidth() != width || view.getMaxWidth() != width) {
                view.setWidth(width);
            }
        }
    }

    private static void resize(TextView text, float pixels) {
        if (Math.abs(text.getTextSize() - pixels) > 0.5f) {
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX, pixels);
        }
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        final float center = Math.min(width, height) / 2f;
        final float radius = center - 3 * mDensity;
        mCenter = center;
        tick(mMarker, 0, center, radius, 0, -1, 12);
        int minor = 0;
        for (int i = 0; i < 60; i++) {
            final double angle = i * Math.PI / 30;
            final float dx = (float) Math.sin(angle);
            final float dy = (float) -Math.cos(angle);
            if (i % 5 == 0) {
                tick(mLongTicks, i / 5, center, radius, dx, dy, 9);
            } else {
                tick(mShortTicks, minor++, center, radius, dx, dy, 4);
            }
        }
    }

    private void tick(float[] lines, int index, float center, float radius,
            float dx, float dy, float length) {
        final float inner = radius - length * mDensity;
        final int offset = index * 4;
        lines[offset] = center + radius * dx;
        lines[offset + 1] = center + radius * dy;
        lines[offset + 2] = center + inner * dx;
        lines[offset + 3] = center + inner * dy;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mDrawTicks) {
            canvas.drawLines(mShortTicks, mMinor);
            canvas.drawLines(mLongTicks, mMajor);
            final int save = canvas.save();
            canvas.rotate(360f * mMillisInMinute / DateUtils.MINUTE_IN_MILLIS, mCenter, mCenter);
            canvas.drawLines(mMarker, mActive);
            canvas.restoreToCount(save);
        }
    }
}
