/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.deskclock.alarms;

import android.text.format.DateFormat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.android.deskclock.provider.Alarm;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;

/** Connects the Material time picker to the alarm editor. */
public final class AlarmTimePicker {
    private static final String TAG = "AlarmTimePicker";
    private static final String ARG_ALARM_ID = TAG + "_alarm_id";

    private AlarmTimePicker() {}

    public static void show(Fragment parent, Alarm alarm) {
        final FragmentManager manager = parent.getChildFragmentManager();
        if (manager.isDestroyed() || manager.isStateSaved()
                || manager.findFragmentByTag(TAG) != null) {
            return;
        }

        final Calendar now = Calendar.getInstance();
        final boolean is24Hour = DateFormat.is24HourFormat(parent.requireContext());
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(is24Hour ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(alarm == null ? now.get(Calendar.HOUR_OF_DAY) : alarm.hour)
                .setMinute(alarm == null ? now.get(Calendar.MINUTE) : alarm.minutes)
                .setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK)
                .build();

        // Fragment arguments survive configuration changes, unlike click listeners.
        picker.requireArguments().putLong(ARG_ALARM_ID,
                alarm == null ? Alarm.INVALID_ID : alarm.id);
        bind(parent, picker);
        picker.show(manager, TAG);
    }

    public static void restore(Fragment parent, boolean isTabSelected) {
        final Fragment fragment = parent.getChildFragmentManager().findFragmentByTag(TAG);
        if (fragment instanceof MaterialTimePicker) {
            final MaterialTimePicker picker = (MaterialTimePicker) fragment;
            if (isTabSelected) {
                bind(parent, picker);
            } else {
                picker.dismiss();
            }
        }
    }

    private static void bind(Fragment parent, MaterialTimePicker picker) {
        final OnTimeSetListener listener = (OnTimeSetListener) parent;
        final long alarmId = picker.requireArguments().getLong(ARG_ALARM_ID);
        picker.clearOnPositiveButtonClickListeners();
        picker.addOnPositiveButtonClickListener(view ->
                listener.onTimeSet(alarmId, picker.getHour(), picker.getMinute()));
    }

    public interface OnTimeSetListener {
        void onTimeSet(long alarmId, int hourOfDay, int minute);
    }
}
