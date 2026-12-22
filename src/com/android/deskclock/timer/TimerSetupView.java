/*
 * Copyright (C) 2008 The Android Open Source Project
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
import android.icu.text.CaseMap;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.deskclock.R;
import com.android.deskclock.data.Timer;
import com.google.android.material.button.MaterialButton;

import java.io.Serializable;
import java.util.Locale;

public class TimerSetupView extends LinearLayout {
    private TimerWheelView mHours;
    private TimerWheelView mMinutes;
    private TimerWheelView mSeconds;
    private MaterialButton mStart;
    private MaterialButton mReset;
    private MaterialButton mCancel;
    private MaterialButton[] mQuickAddButtons;
    private boolean mActionsEnabled;

    public TimerSetupView(Context context) {
        this(context, null);
    }

    public TimerSetupView(Context context, AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.timer_setup_container, this);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        mHours = findViewById(R.id.timer_setup_hours);
        mMinutes = findViewById(R.id.timer_setup_minutes);
        mSeconds = findViewById(R.id.timer_setup_seconds);
        mStart = findViewById(R.id.timer_setup_start);
        mReset = findViewById(R.id.timer_setup_reset);
        mCancel = findViewById(R.id.timer_setup_cancel);
        mQuickAddButtons = new MaterialButton[] {
                findViewById(R.id.timer_setup_add_30s),
                findViewById(R.id.timer_setup_add_1m),
                findViewById(R.id.timer_setup_add_5m)
        };

        final Locale locale = getResources().getConfiguration().getLocales().get(0);
        final MeasureFormat wide = MeasureFormat.getInstance(locale,
                MeasureFormat.FormatWidth.WIDE);
        final MeasureFormat narrow = MeasureFormat.getInstance(locale,
                MeasureFormat.FormatWidth.NARROW);
        final CharSequence hoursLabel = setUnitLabel(R.id.timer_setup_hours_label, wide,
                MeasureUnit.HOUR, R.string.hours_label);
        final CharSequence minutesLabel = setUnitLabel(R.id.timer_setup_minutes_label, wide,
                MeasureUnit.MINUTE, R.string.minutes_label);
        final CharSequence secondsLabel = setUnitLabel(R.id.timer_setup_seconds_label, wide,
                MeasureUnit.SECOND, R.string.seconds_label);
        mHours.configure((int) (Timer.MAX_LENGTH / DateUtils.HOUR_IN_MILLIS), false,
                hoursLabel, R.plurals.hours, locale);
        mMinutes.configure(59, true, minutesLabel, R.plurals.minutes, locale);
        mSeconds.configure(59, true, secondsLabel, R.plurals.seconds, locale);

        configureQuickAdd(mQuickAddButtons[0], new Measure(30, MeasureUnit.SECOND),
                30 * DateUtils.SECOND_IN_MILLIS,
                wide, narrow);
        configureQuickAdd(mQuickAddButtons[1], new Measure(1, MeasureUnit.MINUTE),
                DateUtils.MINUTE_IN_MILLIS,
                wide, narrow);
        configureQuickAdd(mQuickAddButtons[2], new Measure(5, MeasureUnit.MINUTE),
                5 * DateUtils.MINUTE_IN_MILLIS,
                wide, narrow);
        mReset.setOnClickListener(view -> reset());

        final Runnable listener = () -> setDuration(readDuration());
        mHours.setOnValueChangedListener(listener);
        mMinutes.setOnValueChangedListener(listener);
        mSeconds.setOnValueChangedListener(listener);

        updateActions();
    }

    private CharSequence setUnitLabel(int id, MeasureFormat format, MeasureUnit unit,
            int fallback) {
        final TextView label = findViewById(id);
        final String name = format.getUnitDisplayName(unit);
        // Titlecase standalone unit labels using the locale's casing rules.
        label.setText(name != null
                ? CaseMap.toTitle().wholeString().noLowercase()
                        .apply(format.getLocale().toLocale(), null, name)
                : getResources().getString(fallback));
        return label.getText();
    }

    private void configureQuickAdd(MaterialButton button, Measure measure, long millis,
            MeasureFormat wide, MeasureFormat narrow) {
        button.setText(narrow.format(measure));
        button.setContentDescription(getResources().getString(
                R.string.timer_setup_add_duration, wide.format(measure)));
        button.setOnClickListener(view -> setDuration(getTimeInMillis() + millis));
    }

    public void setActionListeners(Runnable start, Runnable cancel) {
        mStart.setOnClickListener(view -> start.run());
        mCancel.setOnClickListener(view -> cancel.run());
    }

    public void setActionsEnabled(boolean enabled) {
        mActionsEnabled = enabled;
        mHours.setEnabled(enabled);
        mMinutes.setEnabled(enabled);
        mSeconds.setEnabled(enabled);
        updateActions();
    }

    public boolean areActionsEnabled() {
        return mActionsEnabled;
    }

    public void setCancelVisible(boolean visible) {
        mCancel.setVisibility(visible ? VISIBLE : GONE);
    }

    private void updateActions() {
        final long duration = readDuration();
        mStart.setEnabled(mActionsEnabled && duration >= Timer.MIN_LENGTH);
        mReset.setEnabled(mActionsEnabled && duration > 0);
        mCancel.setEnabled(mActionsEnabled);
        for (MaterialButton button : mQuickAddButtons) {
            button.setEnabled(mActionsEnabled && duration < Timer.MAX_LENGTH);
        }
    }

    private long readDuration() {
        return mHours.getValue() * DateUtils.HOUR_IN_MILLIS
                + mMinutes.getValue() * DateUtils.MINUTE_IN_MILLIS
                + mSeconds.getValue() * DateUtils.SECOND_IN_MILLIS;
    }

    private void setDuration(long millis) {
        final long duration = Math.max(0, Math.min(millis, Timer.MAX_LENGTH));
        mHours.setValue((int) (duration / DateUtils.HOUR_IN_MILLIS));
        mMinutes.setValue((int) (duration / DateUtils.MINUTE_IN_MILLIS % 60));
        mSeconds.setValue((int) (duration / DateUtils.SECOND_IN_MILLIS % 60));
        updateActions();
    }

    private void commitPickerInput() {
        // Freeze the visible selection before adding, resetting, saving or starting.
        mHours.settleSelection();
        mMinutes.settleSelection();
        mSeconds.settleSelection();
    }

    public void reset() {
        commitPickerInput();
        setDuration(0);
    }

    public long getTimeInMillis() {
        commitPickerInput();
        return Math.min(readDuration(), Timer.MAX_LENGTH);
    }

    public Serializable getState() {
        return getTimeInMillis();
    }

    public void setState(Serializable state) {
        if (state instanceof Long) {
            setDuration((Long) state);
        } else if (state instanceof int[]) {
            // Restore an in-progress duration saved by the previous keypad.
            final int[] input = (int[]) state;
            if (input.length == 6) {
                final int seconds = input[1] * 10 + input[0];
                final int minutes = input[3] * 10 + input[2];
                final int hours = input[5] * 10 + input[4];
                setDuration(hours * DateUtils.HOUR_IN_MILLIS
                        + minutes * DateUtils.MINUTE_IN_MILLIS
                        + seconds * DateUtils.SECOND_IN_MILLIS);
            }
        }
    }
}
