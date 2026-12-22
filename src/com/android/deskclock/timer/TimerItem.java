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
import android.content.res.ColorStateList;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import androidx.core.view.ViewCompat;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.deskclock.AnimatorUtils;
import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.TimerTextController;
import com.android.deskclock.Utils.ClickAccessibilityDelegate;
import com.android.deskclock.data.Timer;

import static android.R.attr.state_activated;

/**
 * This view is a visual representation of a {@link Timer}.
 */
public class TimerItem extends LinearLayout {

    /** Displays the remaining time or time since expiration. */
    private TextView mTimerText;

    /** Formats and displays the text in the timer. */
    private TimerTextController mTimerTextController;

    /** Optional progress ring on sufficiently tall screens. */
    private TimerCircleView mCircleView;

    /** Adds a minute in the app. Full-screen alerts keep their original action. */
    private Button mResetAddButton;

    /** Displays the label associated with the timer. Tapping it presents an edit dialog. */
    private TextView mLabelView;

    /** Present only on the in-app countdown, never on the full-screen alert. */
    private TextView mStatus;

    /** The last state of the timer that was rendered; used to avoid expensive operations. */
    private Timer.State mLastState;

    public TimerItem(Context context) {
        this(context, null);
    }

    public TimerItem(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mLabelView = (TextView) findViewById(R.id.timer_label);
        mResetAddButton = (Button) findViewById(R.id.reset_add);
        mCircleView = (TimerCircleView) findViewById(R.id.timer_time);
        mTimerText = (TextView) findViewById(R.id.timer_time_text);
        mStatus = findViewById(R.id.timing_paused);
        mTimerTextController = new TimerTextController(mTimerText);

        final Context c = mTimerText.getContext();
        final int colorAccent = ThemeUtils.resolveColor(c, R.attr.colorPrimary);
        final int textColorPrimary = ThemeUtils.resolveColor(c, R.attr.colorOnSurface);
        // Only expired/missed timers are activated. Keep taps and long presses neutral.
        mTimerText.setTextColor(new ColorStateList(
                new int[][] { { state_activated }, {} },
                new int[] { colorAccent, textColorPrimary }));
    }

    /**
     * Updates this view to display the latest state of the {@code timer}.
     */
    void update(Timer timer) {
        // Update the time.
        mTimerTextController.setTimeString(timer.getRemainingTime());

        // Update the label if it changed.
        final String label = timer.getLabel();
        if (!TextUtils.equals(label, mLabelView.getText())) {
            mLabelView.setText(label);
        }

        if (mCircleView != null) {
            mCircleView.update(timer);
        }

        // Update some potentially expensive areas of the user interface only on state changes.
        if (timer.getState() != mLastState) {
            final Timer.State previous = mLastState;
            mLastState = timer.getState();
            final Context context = getContext();
            if (mStatus != null) {
                // Reserve the same space while running so the readout stays in place.
                final boolean finished = timer.isExpired() || timer.isMissed();
                if (timer.isPaused()) {
                    mStatus.setText(R.string.swn_paused);
                } else if (finished) {
                    mStatus.setText(timer.isMissed()
                            ? R.string.missed_timer_notification_label : R.string.timer_times_up);
                }
                mStatus.setVisibility(timer.isPaused() || finished ? VISIBLE : INVISIBLE);
            }
            configureAction(timer, previous);
            switch (mLastState) {
                case RESET:
                case PAUSED: {
                    mTimerText.setClickable(true);
                    mTimerText.setActivated(false);
                    mTimerText.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
                    ViewCompat.setAccessibilityDelegate(mTimerText, new ClickAccessibilityDelegate(
                            context.getString(timer.isPaused()
                                    ? R.string.sw_resume_button : R.string.timer_start), true));
                    break;
                }
                case RUNNING: {
                    mTimerText.setClickable(true);
                    mTimerText.setActivated(false);
                    mTimerText.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
                    ViewCompat.setAccessibilityDelegate(mTimerText, new ClickAccessibilityDelegate(
                            context.getString(R.string.timer_pause)));
                    break;
                }
                case EXPIRED:
                case MISSED: {
                    mTimerText.setClickable(false);
                    mTimerText.setActivated(true);
                    mTimerText.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                    break;
                }
            }
        }
    }

    private void configureAction(Timer timer, Timer.State previous) {
        final Context context = getContext();
        if (mStatus == null) {
            // The full-screen alert uses a different layout and its original single action.
            final boolean reset = timer.isReset() || timer.isPaused();
            mResetAddButton.setContentDescription(reset ? null
                    : context.getString(R.string.timer_plus_one));
            mResetAddButton.setText(reset ? context.getString(R.string.timer_reset)
                    : context.getString(R.string.timer_add_duration, formatOneMinute()));
            return;
        }

        // Keep the digits centered when the reset action isn't available.
        findViewById(R.id.timer_card_reset).setVisibility(
                timer.isRunning() || timer.isPaused() ? VISIBLE : INVISIBLE);
        mResetAddButton.setVisibility(timer.isReset() ? GONE : VISIBLE);
        if (previous == null) {
            mResetAddButton.setText(formatOneMinute());
        }

        final ImageButton primary = findViewById(R.id.timer_card_primary);
        final boolean wasRunning = previous == Timer.State.RUNNING;
        final boolean wasStopped = previous == Timer.State.PAUSED || previous == Timer.State.RESET;
        final int icon;
        final int description;
        if (timer.isRunning()) {
            icon = wasStopped ? R.drawable.ic_play_pause_animation : R.drawable.ic_play_pause;
            description = R.string.timer_pause;
        } else if (timer.isReset() || timer.isPaused()) {
            if (wasRunning) {
                icon = R.drawable.ic_pause_play_animation;
            } else if (previous == Timer.State.EXPIRED || previous == Timer.State.MISSED) {
                icon = R.drawable.ic_stop_play_animation;
            } else {
                icon = R.drawable.ic_pause_play;
            }
            description = timer.isPaused() ? R.string.sw_resume_button : R.string.timer_start;
        } else {
            icon = R.drawable.ic_stop_white_24dp;
            description = R.string.timer_stop;
        }
        primary.setContentDescription(context.getString(description));
        primary.setImageResource(icon);
        if (previous != null) {
            AnimatorUtils.startDrawableAnimation(primary);
        }
    }

    private String formatOneMinute() {
        final MeasureFormat format = MeasureFormat.getInstance(
                getResources().getConfiguration().getLocales().get(0),
                MeasureFormat.FormatWidth.NARROW);
        return format.format(new Measure(1, MeasureUnit.MINUTE));
    }
}
