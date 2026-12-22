/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.deskclock.timer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.data.Timer;

/**
 * Custom view that draws timer progress as a circle.
 */
public final class TimerCircleView extends View {

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mArcRect = new RectF();
    private final int mTrackColor;
    private final int mIndicatorColor;
    private Timer mTimer;

    public TimerCircleView(Context context) {
        this(context, null);
    }

    public TimerCircleView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTrackColor = ThemeUtils.resolveColor(context, R.attr.colorSurfaceContainerHighest);
        mIndicatorColor = ThemeUtils.resolveColor(context, R.attr.colorPrimary);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeWidth(getResources().getDimension(R.dimen.countdown_track_width));
    }

    void update(Timer timer) {
        if (mTimer != timer) {
            mTimer = timer;
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mTimer == null) {
            return;
        }

        final float x = getWidth() / 2f;
        final float y = getHeight() / 2f;
        final float radius = Math.min(x, y) - mPaint.getStrokeWidth();
        if (radius <= 0f) {
            return;
        }

        // Show a steady full ring when there is no active countdown to draw.
        if (mTimer.isExpired() || mTimer.isMissed() || mTimer.isReset()) {
            mPaint.setColor(mIndicatorColor);
            canvas.drawCircle(x, y, radius, mPaint);
            return;
        }

        final long total = mTimer.getTotalLength();
        final float fraction = total <= 0 ? 0f
                : Math.min(1f, Math.max(0f, (float) mTimer.getRemainingTime() / total));
        mPaint.setColor(mTrackColor);
        canvas.drawCircle(x, y, radius, mPaint);
        if (fraction > 0f) {
            mPaint.setColor(mIndicatorColor);
            mArcRect.set(x - radius, y - radius, x + radius, y + radius);
            canvas.drawArc(mArcRect, -90f, 360f * fraction, false, mPaint);
        }

        if (mTimer.isRunning()) {
            postInvalidateOnAnimation();
        }
    }
}
