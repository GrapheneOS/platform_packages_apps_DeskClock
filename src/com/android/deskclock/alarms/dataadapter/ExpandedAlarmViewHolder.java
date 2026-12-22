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

package com.android.deskclock.alarms.dataadapter;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Vibrator;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.deskclock.AlarmUtils;
import com.android.deskclock.AnimatorUtils;
import com.android.deskclock.ItemAdapter;
import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.events.Events;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;
import com.android.deskclock.uidata.UiDataModel;

import java.time.LocalDate;
import java.util.Calendar;
import java.util.List;

import static android.content.Context.VIBRATOR_SERVICE;

/**
 * Binds the controls in the alarm editor sheet.
 */
public final class ExpandedAlarmViewHolder extends AlarmItemViewHolder {
    public static final int VIEW_TYPE = R.layout.alarm_time_expanded;

    private final TextView editLabel;
    public final LinearLayout repeatDays;
    private final CompoundButton[] dayButtons = new CompoundButton[7];
    public final CompoundButton vibrate;
    public final TextView ringtone;
    public final TextView delete;
    private final View done;
    private final View schedule;
    private final TextView heading;
    private final TextView date;
    private final View error;
    private boolean mBindingAlarmOptions;

    private final boolean mHasVibrator;

    private ExpandedAlarmViewHolder(View itemView, boolean hasVibrator) {
        super(itemView);

        mHasVibrator = hasVibrator;

        delete = (TextView) itemView.findViewById(R.id.delete);
        vibrate = (CompoundButton) itemView.findViewById(R.id.vibrate_onoff);
        ringtone = (TextView) itemView.findViewById(R.id.choose_ringtone);
        editLabel = (TextView) itemView.findViewById(R.id.edit_label);
        repeatDays = (LinearLayout) itemView.findViewById(R.id.repeat_days);

        final Context context = itemView.getContext();

        // Build button for each day.
        final LayoutInflater inflater = LayoutInflater.from(context);
        final List<Integer> weekdays = DataModel.getDataModel().getWeekdayOrder().getCalendarDays();
        for (int i = 0; i < 7; i++) {
            final View dayButtonFrame = inflater.inflate(R.layout.day_button, repeatDays,
                    false /* attachToRoot */);
            final CompoundButton dayButton =
                    (CompoundButton) dayButtonFrame.findViewById(R.id.day_button_box);
            final int weekday = weekdays.get(i);
            dayButton.setText(UiDataModel.getUiDataModel().getShortWeekday(weekday));
            dayButton.setContentDescription(UiDataModel.getUiDataModel().getLongWeekday(weekday));
            repeatDays.addView(dayButtonFrame);
            dayButtons[i] = dayButton;
        }

        // Cannot set in xml since we need compat functionality for API < 21
        final Drawable labelIcon = Utils.getVectorDrawable(context, R.drawable.ic_label);
        setSettingIcon(editLabel, labelIcon);

        schedule = itemView.findViewById(R.id.alarm_schedule);
        heading = itemView.findViewById(R.id.alarm_schedule_heading);
        date = itemView.findViewById(R.id.alarm_schedule_date);
        error = itemView.findViewById(R.id.alarm_schedule_error);
        done = itemView.findViewById(R.id.alarm_edit_done);
        final View.OnClickListener edit = view -> notifyItemClicked(view.getId());
        done.setOnClickListener(edit);
        clock.setOnClickListener(edit);
        schedule.setOnClickListener(edit);
        delete.setOnClickListener(edit);
        ringtone.setOnClickListener(edit);
        editLabel.setOnClickListener(edit);
        ViewCompat.replaceAccessibilityAction(clock, AccessibilityActionCompat.ACTION_CLICK,
                context.getString(R.string.alarm_edit_time), (view, args) -> view.performClick());

        vibrate.setOnCheckedChangeListener((button, checked) -> {
            if (!mBindingAlarmOptions && getItemHolder() != null) {
                getItemHolder().item.vibrate = checked;
                if (checked && mHasVibrator) {
                    ((Vibrator) context.getSystemService(VIBRATOR_SERVICE)).vibrate(300);
                }
            }
        });
        for (int i = 0; i < dayButtons.length; i++) {
            final int weekday = weekdays.get(i);
            dayButtons[i].setOnClickListener(view -> {
                final Alarm alarm = getItemHolder().item;
                alarm.daysOfWeek = alarm.daysOfWeek.setBit(weekday,
                        ((CompoundButton) view).isChecked());
                alarm.scheduledDate = null;
                notifyItemClicked(R.id.repeat_days);
                Events.sendAlarmEvent(R.string.action_toggle_repeat_days, R.string.label_deskclock);
            });
        }

        itemView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onBindItemView(final AlarmItemHolder itemHolder) {
        super.onBindItemView(itemHolder);

        final Alarm alarm = itemHolder.item;
        final AlarmInstance alarmInstance = itemHolder.getAlarmInstance();
        final Context context = itemView.getContext();
        delete.setText(alarm.id == Alarm.INVALID_ID ? android.R.string.cancel : R.string.delete);
        bindSchedule(alarm);
        bindEditLabel(context, alarm);
        bindDaysOfWeekButtons(alarm);
        bindVibrator(alarm);
        bindRingtone(context, alarm);
        bindPreemptiveDismissButton(context, alarm, alarmInstance);
    }

    @Override
    protected void onAlarmToggled(AlarmItemHolder holder, boolean checked) {
        holder.item.enabled = checked;
        notifyItemClicked(R.id.onoff);
    }

    private void bindSchedule(Alarm alarm) {
        final Context context = itemView.getContext();
        final Calendar now = Calendar.getInstance();
        final LocalDate today = LocalDate.now();
        final boolean oneTime = alarm.scheduledDate != null;
        heading.setText(oneTime ? R.string.alarm_one_time_label : R.string.alarm_schedule_label);
        final AlarmInstance instance = getItemHolder().getAlarmInstance();
        final boolean snoozed = instance != null && alarm.instanceState == AlarmInstance.SNOOZE_STATE;
        if (oneTime && !snoozed) {
            date.setText(AlarmUtils.getDateLabel(context, alarm.scheduledDate));
        } else if (!alarm.enabled && !snoozed) {
            date.setText(R.string.alarm_schedule_off);
        } else {
            final Calendar when = snoozed ? instance.getAlarmTime() : alarm.getNextAlarmTime(now);
            final LocalDate next = when.toInstant().atZone(now.getTimeZone().toZoneId()).toLocalDate();
            if (next.equals(today) || next.equals(today.plusDays(1))) {
                date.setText(next.equals(today) ? R.string.alarm_today : R.string.alarm_tomorrow);
            } else {
                date.setText(AlarmUtils.getDateLabel(context, next));
            }
        }
        final String status = context.getString(alarm.enabled
                ? R.string.alarm_upcoming_label : R.string.alarm_disabled_label);
        final String action = context.getString(oneTime
                ? R.string.alarm_change_date : R.string.alarm_schedule_action);
        schedule.setContentDescription(status + (oneTime || alarm.enabled || snoozed
                ? ", " + date.getText() : "") + ". " + action);
        error.setVisibility(alarm.enabled && !alarm.isScheduledDateValid(now)
                && instance == null ? View.VISIBLE : View.GONE);
    }

    public void showDateError() {
        error.setVisibility(View.VISIBLE);
        error.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                error.getWidth(), error.getHeight()));
        error.announceForAccessibility(itemView.getContext().getString(R.string.alarm_future_time));
    }

    private void bindRingtone(Context context, Alarm alarm) {
        final String title = DataModel.getDataModel().getRingtoneTitle(alarm.alert);
        ringtone.setText(title);

        final String description = context.getString(R.string.ringtone_description);
        ringtone.setContentDescription(description + " " + title);

        final boolean silent = Utils.RINGTONE_SILENT.equals(alarm.alert);
        final Drawable icon = Utils.getVectorDrawable(context,
                silent ? R.drawable.ic_ringtone_silent : R.drawable.ic_ringtone);
        setSettingIcon(ringtone, icon);
    }

    private void bindDaysOfWeekButtons(Alarm alarm) {
        final List<Integer> weekdays = DataModel.getDataModel().getWeekdayOrder().getCalendarDays();
        for (int i = 0; i < weekdays.size(); i++) {
            final CompoundButton dayButton = dayButtons[i];
            dayButton.setChecked(alarm.daysOfWeek.isBitOn(weekdays.get(i)));
        }
    }

    private void bindEditLabel(Context context, Alarm alarm) {
        editLabel.setText(alarm.label);
        editLabel.setContentDescription(alarm.label != null && alarm.label.length() > 0
                ? context.getString(R.string.label_description) + " " + alarm.label
                : context.getString(R.string.no_label_specified));
    }

    // Allocate the same leading space even for silent and small icon variants.
    private static void setSettingIcon(TextView row, Drawable icon) {
        final int size = row.getResources().getDimensionPixelSize(R.dimen.alarm_setting_icon);
        icon.setBounds(0, 0, size, size);
        row.setCompoundDrawablesRelative(icon, null, null, null);
    }

    // Binding a recycled row must not trigger a user edit. Limit the guard
    // to the individual state change, independent of the order of the binders.
    private void bindAlarmOption(CompoundButton option, boolean checked) {
        final boolean wasBinding = mBindingAlarmOptions;
        mBindingAlarmOptions = true;
        try {
            option.setChecked(checked);
        } finally {
            mBindingAlarmOptions = wasBinding;
        }
    }

    private void bindVibrator(Alarm alarm) {
        if (!mHasVibrator) {
            vibrate.setVisibility(View.GONE);
        } else {
            vibrate.setVisibility(View.VISIBLE);
            bindAlarmOption(vibrate, alarm.vibrate);
        }
    }

    @Override
    public Animator onAnimateChange(List<Object> payloads, int fromLeft, int fromTop, int fromRight,
            int fromBottom, long duration) {
        return null;
    }

    @Override
    public Animator onAnimateChange(final ViewHolder oldHolder, ViewHolder newHolder,
            long duration) {
        if (!(oldHolder instanceof AlarmItemViewHolder)
                || !(newHolder instanceof AlarmItemViewHolder)) {
            return null;
        }

        final boolean isExpanding = this == newHolder;
        AnimatorUtils.setBackgroundAlpha(itemView, isExpanding ? 0 : 255);
        setChangingViewsAlpha(isExpanding ? 0f : 1f);

        final Animator changeAnimatorSet = isExpanding
                ? createExpandingAnimator((AlarmItemViewHolder) oldHolder, duration)
                : createCollapsingAnimator((AlarmItemViewHolder) newHolder, duration);
        changeAnimatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                AnimatorUtils.setBackgroundAlpha(itemView, 255);
                clock.setVisibility(View.VISIBLE);
                onOff.setVisibility(View.VISIBLE);

                done.setTranslationY(0f);
                setChangingViewsAlpha(1f);

            }
        });
        return changeAnimatorSet;
    }

    private Animator createCollapsingAnimator(AlarmItemViewHolder newHolder, long duration) {

        clock.setVisibility(View.INVISIBLE);
        onOff.setVisibility(View.INVISIBLE);

        final int numberOfItems = countNumberOfItems();

        final View oldView = itemView;
        final View newView = newHolder.itemView;

        final Animator backgroundAnimator = ObjectAnimator.ofPropertyValuesHolder(oldView,
                PropertyValuesHolder.ofInt(AnimatorUtils.BACKGROUND_ALPHA, 255, 0));
        backgroundAnimator.setDuration(duration);

        final Animator boundsAnimator = AnimatorUtils.getBoundsAnimator(oldView, oldView, newView);
        boundsAnimator.setDuration(duration);
        boundsAnimator.setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN);

        final long shortDuration = (long) (duration * ANIM_SHORT_DURATION_MULTIPLIER);
        final Animator editLabelAnimation = ObjectAnimator.ofFloat(editLabel, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator repeatDaysAnimation = ObjectAnimator.ofFloat(repeatDays, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator vibrateAnimation = ObjectAnimator.ofFloat(vibrate, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator ringtoneAnimation = ObjectAnimator.ofFloat(ringtone, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator dismissAnimation = ObjectAnimator.ofFloat(preemptiveDismissButton,
                View.ALPHA, 0f).setDuration(shortDuration);
        final Animator deleteAnimation = ObjectAnimator.ofFloat(delete, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator doneAnimation = ObjectAnimator.ofFloat(done, View.ALPHA, 0f)
                .setDuration(shortDuration);
        final Animator scheduleAnimation = ObjectAnimator.ofFloat(schedule, View.ALPHA, 0f)
                .setDuration(shortDuration);

        // Set the staggered delays; use the first portion (duration * (1 - 1/4 - 1/6)) of the time,
        // so that the final animation, with a duration of 1/4 the total duration, finishes exactly
        // before the collapsed holder begins expanding.
        long startDelay = 0L;
        final long delayIncrement = (long) (duration * ANIM_LONG_DELAY_INCREMENT_MULTIPLIER)
                / (numberOfItems - 1);
        deleteAnimation.setStartDelay(startDelay);
        doneAnimation.setStartDelay(startDelay);
        if (preemptiveDismissButton.getVisibility() == View.VISIBLE) {
            startDelay += delayIncrement;
            dismissAnimation.setStartDelay(startDelay);
        }
        scheduleAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        editLabelAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        vibrateAnimation.setStartDelay(startDelay);
        ringtoneAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        repeatDaysAnimation.setStartDelay(startDelay);

        final AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(backgroundAnimator, boundsAnimator,
                repeatDaysAnimation, vibrateAnimation, ringtoneAnimation, editLabelAnimation,
                deleteAnimation, doneAnimation, scheduleAnimation, dismissAnimation);
        return animatorSet;
    }

    private Animator createExpandingAnimator(AlarmItemViewHolder oldHolder, long duration) {
        final View oldView = oldHolder.itemView;
        final View newView = itemView;
        final Animator boundsAnimator = AnimatorUtils.getBoundsAnimator(newView, oldView, newView);
        boundsAnimator.setDuration(duration);
        boundsAnimator.setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN);

        final Animator backgroundAnimator = ObjectAnimator.ofPropertyValuesHolder(newView,
                PropertyValuesHolder.ofInt(AnimatorUtils.BACKGROUND_ALPHA, 0, 255));
        backgroundAnimator.setDuration(duration);

        clock.setVisibility(View.VISIBLE);
        onOff.setVisibility(View.VISIBLE);

        final long longDuration = (long) (duration * ANIM_LONG_DURATION_MULTIPLIER);
        final Animator repeatDaysAnimation = ObjectAnimator.ofFloat(repeatDays, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator ringtoneAnimation = ObjectAnimator.ofFloat(ringtone, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator dismissAnimation = ObjectAnimator.ofFloat(preemptiveDismissButton,
                View.ALPHA, 1f).setDuration(longDuration);
        final Animator vibrateAnimation = ObjectAnimator.ofFloat(vibrate, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator editLabelAnimation = ObjectAnimator.ofFloat(editLabel, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator scheduleAnimation = ObjectAnimator.ofFloat(schedule, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator deleteAnimation = ObjectAnimator.ofFloat(delete, View.ALPHA, 1f)
                .setDuration(longDuration);
        final Animator doneAnimation = ObjectAnimator.ofFloat(done, View.ALPHA, 1f)
                .setDuration(longDuration);

        // Set the stagger delays; delay the first by the amount of time it takes for the collapse
        // to complete, then stagger the expansion with the remaining time.
        long startDelay = (long) (duration * ANIM_STANDARD_DELAY_MULTIPLIER);
        final int numberOfItems = countNumberOfItems();
        final long delayIncrement = (long) (duration * ANIM_SHORT_DELAY_INCREMENT_MULTIPLIER)
                / (numberOfItems - 1);
        repeatDaysAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        ringtoneAnimation.setStartDelay(startDelay);
        vibrateAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        editLabelAnimation.setStartDelay(startDelay);
        startDelay += delayIncrement;
        scheduleAnimation.setStartDelay(startDelay);
        if (preemptiveDismissButton.getVisibility() == View.VISIBLE) {
            dismissAnimation.setStartDelay(startDelay);
            startDelay += delayIncrement;
        }
        deleteAnimation.setStartDelay(startDelay);
        doneAnimation.setStartDelay(startDelay);

        final AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(backgroundAnimator, boundsAnimator,
                repeatDaysAnimation, vibrateAnimation, ringtoneAnimation, editLabelAnimation,
                deleteAnimation, doneAnimation, scheduleAnimation, dismissAnimation);
        animatorSet.play(alarmHeaderMotion(oldHolder, duration));
        return animatorSet;
    }

    private int countNumberOfItems() {
        // Four groups, plus the optional dismiss action.
        int numberOfItems = 4;
        if (preemptiveDismissButton.getVisibility() == View.VISIBLE) {
            numberOfItems++;
        }
        return numberOfItems;
    }

    private void setChangingViewsAlpha(float alpha) {
        editLabel.setAlpha(alpha);
        repeatDays.setAlpha(alpha);
        vibrate.setAlpha(alpha);
        ringtone.setAlpha(alpha);
        schedule.setAlpha(alpha);
        delete.setAlpha(alpha);
        done.setAlpha(alpha);
        preemptiveDismissButton.setAlpha(alpha);
    }

    public static class Factory implements ItemAdapter.ItemViewHolder.Factory {

        private final LayoutInflater mLayoutInflater;
        private final boolean mHasVibrator;

        public Factory(Context context) {
            mLayoutInflater = LayoutInflater.from(context);
            mHasVibrator = ((Vibrator) context.getSystemService(VIBRATOR_SERVICE)).hasVibrator();
        }

        @Override
        public ItemAdapter.ItemViewHolder<?> createViewHolder(ViewGroup parent, int viewType) {
            final View itemView = mLayoutInflater.inflate(viewType, parent, false);
            return new ExpandedAlarmViewHolder(itemView, mHasVibrator);
        }
    }
}
