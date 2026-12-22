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

package com.android.deskclock.settings;

import android.annotation.TargetApi;
import android.app.NotificationManager;
import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.deskclock.R;
import com.android.deskclock.RingtonePreviewKlaxon;
import com.android.deskclock.Utils;
import com.android.deskclock.data.DataModel;

import java.text.NumberFormat;

import static android.content.Context.NOTIFICATION_SERVICE;
import static android.media.AudioManager.STREAM_ALARM;

public class AlarmVolumePreference extends Preference {

    private static final long ALARM_PREVIEW_DURATION_MS = 2000;
    // SeekBar progress is integral. Subdivide each real volume step for finger tracking only.
    private static final int UNITS_PER_STEP = 1000;

    private boolean mPreviewPlaying;

    public AlarmVolumePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);

        final SeekBar slider = (SeekBar) holder.findViewById(R.id.alarm_volume_slider);
        // A recycled slider keeps a single observer and any gesture in progress.
        final VolumeControl control = (VolumeControl) slider.getTag(R.id.alarm_volume_slider);
        if (control != null) {
            control.refresh(false);
        } else {
            slider.setTag(R.id.alarm_volume_slider, new VolumeControl(slider,
                    (ImageView) holder.findViewById(R.id.alarm_icon),
                    (TextView) holder.findViewById(R.id.alarm_volume_level)));
        }
    }

    private final class VolumeControl extends View.AccessibilityDelegate implements
            SeekBar.OnSeekBarChangeListener, View.OnAttachStateChangeListener {
        private final SeekBar mSlider;
        private final ImageView mIcon;
        private final TextView mLevel;
        private final AudioManager mAudio = getContext().getSystemService(AudioManager.class);
        private final NumberFormat mPercent = NumberFormat.getPercentInstance();
        private boolean mTracking;

        private final ContentObserver mObserver = new ContentObserver(
                new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                if (mSlider.isAttachedToWindow()) {
                    refresh(false);
                }
            }
        };

        VolumeControl(SeekBar slider, ImageView icon, TextView level) {
            mSlider = slider;
            mIcon = icon;
            mLevel = level;
            slider.setOnSeekBarChangeListener(this);
            slider.setAccessibilityDelegate(this);
            slider.addOnAttachStateChangeListener(this);
            slider.setOnTouchListener((v, event) -> {
                // SeekBar calls onStopTrackingTouch for cancellation as well as release.
                if (event.getActionMasked() == MotionEvent.ACTION_CANCEL && mTracking) {
                    mTracking = false;
                    refresh(true);
                }
                return false;
            });
            if (slider.isAttachedToWindow()) {
                onViewAttachedToWindow(slider);
            } else {
                refresh(false);
            }
        }

        @Override
        public void onViewAttachedToWindow(View v) {
            getContext().getContentResolver().registerContentObserver(Settings.System.CONTENT_URI,
                    true, mObserver);
            refresh(false);
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            mTracking = false;
            getContext().getContentResolver().unregisterContentObserver(mObserver);
        }

        private void refresh(boolean animate) {
            final boolean allowed = doesDoNotDisturbAllowAlarmPlayback();
            if (mTracking && allowed) {
                // Settings notifications and row rebinds must not pull the thumb off the finger.
                return;
            }
            mTracking = false;
            final int min = mAudio.getStreamMinVolume(STREAM_ALARM);
            final int max = mAudio.getStreamMaxVolume(STREAM_ALARM);
            final int actual = mAudio.getStreamVolume(STREAM_ALARM) * UNITS_PER_STEP;
            mSlider.setEnabled(allowed && max > min);
            if (mSlider.getMin() > max * UNITS_PER_STEP) {
                mSlider.setMin(0);
            }
            mSlider.setMax(max * UNITS_PER_STEP);
            mSlider.setMin(min * UNITS_PER_STEP);
            mSlider.setKeyProgressIncrement(UNITS_PER_STEP);
            mSlider.setProgress(actual, animate);
            showLevel(actual);
        }

        private void showLevel(int units) {
            // Only the endpoint can mute an alarm. Keep even a small positive request visible.
            final double fraction = units / (double) Math.max(1, mSlider.getMax());
            final String text = mPercent.format(units == 0 ? 0 : Math.max(0.01, fraction));
            if (!text.contentEquals(mLevel.getText())) {
                mLevel.setText(text);
                mIcon.setImageResource(units == 0
                        ? R.drawable.ic_alarm_off_24dp : R.drawable.ic_alarm_small);
            }
        }

        private void apply(int units) {
            if (mSlider.isEnabled() && doesDoNotDisturbAllowAlarmPlayback()) {
                // The system range could have changed during the drag. Preserve the fraction.
                final int min = mAudio.getStreamMinVolume(STREAM_ALARM);
                final int max = mAudio.getStreamMaxVolume(STREAM_ALARM);
                final int requested = (int) Math.round(units * (double) max / mSlider.getMax());
                final int floor = units == 0 ? min : Math.max(1, min);
                final int step = Math.max(floor, requested);
                if (max > min && step != mAudio.getStreamVolume(STREAM_ALARM)) {
                    mAudio.setStreamVolume(STREAM_ALARM, step, 0);
                }
            }
            // Read back the actual system index, including any device policy clamp.
            refresh(true);
        }

        @Override
        public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (fromUser) {
                if (mTracking) {
                    showLevel(progress);
                } else {
                    // Keyboard and accessibility changes have no touch release.
                    apply(progress);
                }
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar bar) {
            mTracking = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar bar) {
            if (!mTracking) {
                return;
            }
            mTracking = false;
            apply(bar.getProgress());
            if (bar.isEnabled() && !mPreviewPlaying && bar.getProgress() != 0) {
                final Context context = getContext();
                RingtonePreviewKlaxon.start(
                        context, DataModel.getDataModel().getDefaultAlarmRingtoneUri());
                mPreviewPlaying = true;
                bar.postDelayed(() -> {
                    RingtonePreviewKlaxon.stop(context);
                    mPreviewPlaying = false;
                }, ALARM_PREVIEW_DURATION_MS);
            }
        }

        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle args) {
            // The standard fractional scroll increment can be smaller than one volume step.
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                final int delta = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        ? UNITS_PER_STEP : -UNITS_PER_STEP;
                final int next = mSlider.getProgress() + delta;
                if (!host.isEnabled() || mTracking || next < mSlider.getMin()
                        || next > mSlider.getMax()) {
                    return false;
                }
                apply(next);
                return mSlider.getProgress() == next;
            }
            return super.performAccessibilityAction(host, action, args);
        }
    }

    private boolean doesDoNotDisturbAllowAlarmPlayback() {
        return !Utils.isNOrLater() || doesDoNotDisturbAllowAlarmPlaybackNPlus();
    }

    @TargetApi(Build.VERSION_CODES.N)
    private boolean doesDoNotDisturbAllowAlarmPlaybackNPlus() {
        final NotificationManager notificationManager = (NotificationManager)
                getContext().getSystemService(NOTIFICATION_SERVICE);
        return notificationManager.getCurrentInterruptionFilter() !=
                NotificationManager.INTERRUPTION_FILTER_NONE;
    }
}
