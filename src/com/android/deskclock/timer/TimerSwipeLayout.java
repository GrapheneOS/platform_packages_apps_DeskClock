// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.timer;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.viewpager.widget.ViewPager;

import com.android.deskclock.R;

/** Give a short, deliberate vertical drag a one-page fallback after normal pager handling. */
public final class TimerSwipeLayout extends FrameLayout {
    private final int mSlop;
    private final float mMaxDistance;
    private ViewPager mPager;
    private int mScrollState;
    private int mStartPage = -1;
    private int mStartCount;
    private float mStartX;
    private float mStartY;
    private float mPeak;
    private boolean mDragged;

    public TimerSwipeLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mMaxDistance = 64f * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mPager = findViewById(R.id.vertical_view_pager);
        mPager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrollStateChanged(int state) {
                mScrollState = state;
                if (state == ViewPager.SCROLL_STATE_DRAGGING) {
                    mDragged = true;
                }
            }

            @Override
            public void onPageSelected(int position) {
                // Includes flings, accessibility actions and automatic expiry navigation.
                mStartPage = -1;
            }
        });
    }

    private int pageCount() {
        return mPager.getAdapter() == null ? 0 : mPager.getAdapter().getCount();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Observe the unmodified coordinates outside VerticalViewPager. Never intercept a
        // button press or change the coordinates used by the horizontal tab pager.
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mStartCount = pageCount();
            mStartPage = mStartCount > 1 && mScrollState == ViewPager.SCROLL_STATE_IDLE
                    ? mPager.getCurrentItem() : -1;
            mStartX = event.getX();
            mStartY = event.getY();
            mPeak = 0f;
            mDragged = false;
        } else if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1) {
            mStartPage = -1;
        }

        final float dy = mStartY - event.getY();
        final float dx = mStartX - event.getX();
        if (action == MotionEvent.ACTION_MOVE && Math.abs(dy) > Math.abs(mPeak)) {
            mPeak = dy;
        }
        final boolean handled = super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP) {
            final int start = mStartPage;
            mStartPage = -1;
            // A native fling that already selected a page has invalidated start above.
            final float threshold = Math.max(3f * mSlop,
                    Math.min(mMaxDistance, 0.16f * mPager.getHeight()));
            if (handled && mDragged && start >= 0 && mPager.getCurrentItem() == start
                    && pageCount() == mStartCount && Math.abs(dy) >= threshold
                    && Math.abs(dy) > 1.3f * Math.abs(dx)
                    && (Math.abs(mPeak) < mSlop || Math.signum(dy) == Math.signum(mPeak))
                    && Math.abs(mPeak) - Math.abs(dy) <= 2f * mSlop) {
                final int target = start + (dy > 0 ? 1 : -1);
                if (target >= 0 && target < mStartCount) {
                    mPager.setCurrentItem(target, true);
                }
            }
        }
        return handled;
    }
}
