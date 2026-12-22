/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.deskclock;

import android.widget.TextView;

import static android.text.format.DateUtils.SECOND_IN_MILLIS;

/**
 * A controller which will format a provided time in millis to display as a timer.
 */
public final class TimerTextController {

    private final TextView mTextView;
    private long mLastDisplaySecond = Long.MIN_VALUE;

    public TimerTextController(TextView textView) {
        mTextView = textView;
    }

    public void setTimeString(long remainingTime) {
        // Round up positive countdowns. After expiry show only whole seconds overdue.
        final long displaySecond = remainingTime / SECOND_IN_MILLIS
                + (remainingTime % SECOND_IN_MILLIS > 0 ? 1 : 0);
        if (displaySecond == mLastDisplaySecond) {
            return;
        }
        mLastDisplaySecond = displaySecond;

        final long absolute = Math.abs(displaySecond);
        final int hours = (int) (absolute / 3600);
        final int minutes = (int) (absolute / 60 % 60);
        final int seconds = (int) (absolute % 60);
        final String time = Utils.getTimeString(mTextView.getContext(), hours, minutes, seconds);
        mTextView.setText(displaySecond < 0 ? "\u2212" + time : time);
    }
}
