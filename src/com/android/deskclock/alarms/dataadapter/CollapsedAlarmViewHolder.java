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
import android.content.Context;
import android.icu.text.DateFormatSymbols;
import android.text.format.DateUtils;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;
import android.view.LayoutInflater;
import android.view.View;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.view.ViewCompat;
import android.view.ViewGroup;
import android.widget.TextView;

import com.android.deskclock.AlarmUtils;
import com.android.deskclock.AnimatorUtils;
import com.android.deskclock.ItemAdapter;
import com.android.deskclock.R;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Weekdays;
import com.android.deskclock.events.Events;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * The summary card for an alarm in the list.
 */
public final class CollapsedAlarmViewHolder extends AlarmItemViewHolder {

    public static final int VIEW_TYPE = R.layout.alarm_time_collapsed;

    private final TextView alarmLabel;
    private final TextView daysOfWeek;
    private final TextView upcomingInstanceLabel;

    private CollapsedAlarmViewHolder(View itemView) {
        super(itemView);

        alarmLabel = (TextView) itemView.findViewById(R.id.label);
        daysOfWeek = (TextView) itemView.findViewById(R.id.days_of_week);
        upcomingInstanceLabel = (TextView) itemView.findViewById(R.id.upcoming_instance_label);

        // The on/off switch and preemptive dismiss button keep their own actions.
        final View.OnClickListener edit = v -> {
            Events.sendAlarmEvent(R.string.action_expand_implied, R.string.label_deskclock);
            notifyItemClicked(v.getId());
        };
        itemView.setOnClickListener(edit);
        alarmLabel.setOnClickListener(edit);
        clock.setOnClickListener(edit);

        itemView.setFocusable(true);
        itemView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        ViewCompat.replaceAccessibilityAction(itemView, AccessibilityActionCompat.ACTION_CLICK,
                itemView.getResources().getString(R.string.expand_alarm),
                (view, args) -> view.performClick());
    }

    @Override
    protected void onAlarmToggled(AlarmItemHolder holder, boolean checked) {
        if (checked && !holder.item.isScheduledDateValid(Calendar.getInstance())) {
            // Never roll an expired calendar date forward on a switch tap.
            onOff.setChecked(false);
            notifyItemClicked(R.id.onoff);
            return;
        }
        super.onAlarmToggled(holder, checked);
        // Reflect switch changes immediately, before the database reloads the list.
        bindClock(holder.item);
    }

    @Override
    protected void bindClock(Alarm alarm) {
        super.bindClock(alarm);
        // The card passes its activated state to the time text, including on recycled rows.
        itemView.setActivated(alarm.enabled);
    }

    @Override
    protected void onBindItemView(AlarmItemHolder itemHolder) {
        super.onBindItemView(itemHolder);
        final Alarm alarm = itemHolder.item;
        final AlarmInstance alarmInstance = itemHolder.getAlarmInstance();
        final Context context = itemView.getContext();
        bindRepeatDays(context, alarm);
        bindReadOnlyLabel(context, alarm);
        bindUpcomingInstance(context, alarm);
        bindPreemptiveDismissButton(context, alarm, alarmInstance);
    }

    private void bindReadOnlyLabel(Context context, Alarm alarm) {
        if (alarm.label != null && alarm.label.length() != 0) {
            alarmLabel.setText(alarm.label);
            alarmLabel.setVisibility(View.VISIBLE);
            alarmLabel.setContentDescription(context.getString(R.string.label_description)
                    + " " + alarm.label);
        } else {
            alarmLabel.setVisibility(View.GONE);
        }
    }

    private void bindRepeatDays(Context context, Alarm alarm) {
        final Weekdays repeatDays = alarm.daysOfWeek;
        if (!repeatDays.isRepeating()) {
            daysOfWeek.setContentDescription(null);
            daysOfWeek.setVisibility(View.GONE);
            return;
        }

        final Weekdays.Order weekdayOrder = DataModel.getDataModel().getWeekdayOrder();
        final Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        final String description = repeatDays.toAccessibilityString(context, weekdayOrder);
        final int label = getRepeatLabel(repeatDays, locale);
        if (label != 0) {
            daysOfWeek.setText(context.getString(label));
        } else if (context.getResources().getConfiguration().fontScale >= 1.5f) {
            daysOfWeek.setText(description);
        } else {
            daysOfWeek.setText(formatCustomSchedule(context, repeatDays, weekdayOrder, locale));
        }
        daysOfWeek.setContentDescription(description);
        daysOfWeek.setVisibility(View.VISIBLE);
    }

    /** Use a range only for one uninterrupted run of at least three days in display order. */
    private static String formatCustomSchedule(Context context, Weekdays repeatDays,
            Weekdays.Order order, Locale locale) {
        final List<Integer> days = order.getCalendarDays();
        int first = -1;
        int last = -1;
        for (int i = 0; i < days.size(); i++) {
            if (!repeatDays.isBitOn(days.get(i))) {
                continue;
            }
            if (first < 0) {
                first = i;
            } else if (i != last + 1) {
                return repeatDays.toString(context, order);
            }
            last = i;
        }

        if (last - first < 2) {
            return repeatDays.toString(context, order);
        }
        final String[] names = DateFormatSymbols.getInstance(locale).getWeekdays(
                DateFormatSymbols.STANDALONE, DateFormatSymbols.ABBREVIATED);
        return names[days.get(first)] + "–" + names[days.get(last)];
    }

    /** Returns a localized summary only when the saved schedule matches exactly. */
    private static int getRepeatLabel(Weekdays repeatDays, Locale locale) {
        if (Weekdays.ALL.equals(repeatDays)) {
            return R.string.every_day;
        }

        final android.icu.util.Calendar.WeekData weekData =
                android.icu.util.Calendar.getInstance(locale).getWeekData();
        // A day-of-week alarm cannot represent a partially observed weekend.
        if (weekData.weekendOnsetMillis != 0
                || weekData.weekendCeaseMillis != DateUtils.DAY_IN_MILLIS) {
            return 0;
        }

        Weekdays weekend = Weekdays.NONE;
        int day = weekData.weekendOnset;
        for (int i = 0; i < 7; i++) {
            weekend = weekend.setBit(day, true);
            if (day == weekData.weekendCease) {
                break;
            }
            day = day == Calendar.SATURDAY ? Calendar.SUNDAY : day + 1;
        }

        if (weekend.equals(Weekdays.NONE) || weekend.equals(Weekdays.ALL)) {
            return 0;
        }
        if (repeatDays.equals(weekend)) {
            return R.string.alarm_repeat_weekends;
        }
        final Weekdays weekdays = Weekdays.fromBits(
                Weekdays.ALL.getBits() & ~weekend.getBits());
        return repeatDays.equals(weekdays) ? R.string.alarm_repeat_weekdays : 0;
    }

    private void bindUpcomingInstance(Context context, Alarm alarm) {
        if (alarm.daysOfWeek.isRepeating()) {
            upcomingInstanceLabel.setVisibility(View.GONE);
        } else {
            upcomingInstanceLabel.setVisibility(View.VISIBLE);
            if (alarm.scheduledDate != null) {
                upcomingInstanceLabel.setText(AlarmUtils.getDateLabel(context, alarm.scheduledDate));
                return;
            }
            final String labelText = Alarm.isTomorrow(alarm, Calendar.getInstance()) ?
                    context.getString(R.string.alarm_tomorrow) :
                    context.getString(R.string.alarm_today);
            upcomingInstanceLabel.setText(labelText);
        }
    }

    @Override
    public Animator onAnimateChange(List<Object> payloads, int fromLeft, int fromTop, int fromRight,
            int fromBottom, long duration) {
        /* There are no possible partial animations for collapsed view holders. */
        return null;
    }

    @Override
    public Animator onAnimateChange(final ViewHolder oldHolder, ViewHolder newHolder,
            long duration) {
        if (!(oldHolder instanceof AlarmItemViewHolder)
                || !(newHolder instanceof AlarmItemViewHolder)) {
            return null;
        }

        final boolean isCollapsing = this == newHolder;
        setChangingViewsAlpha(isCollapsing ? 0f : 1f);

        final Animator changeAnimatorSet = isCollapsing
                ? createCollapsingAnimator((AlarmItemViewHolder) oldHolder, duration)
                : createExpandingAnimator((AlarmItemViewHolder) newHolder, duration);
        changeAnimatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                clock.setVisibility(View.VISIBLE);
                onOff.setVisibility(View.VISIBLE);

                setChangingViewsAlpha(1f);

            }
        });
        return changeAnimatorSet;
    }

    private Animator createExpandingAnimator(AlarmItemViewHolder newHolder, long duration) {
        clock.setVisibility(View.INVISIBLE);
        onOff.setVisibility(View.INVISIBLE);

        final AnimatorSet alphaAnimatorSet = new AnimatorSet();
        alphaAnimatorSet.playTogether(
                ObjectAnimator.ofFloat(alarmLabel, View.ALPHA, 0f),
                ObjectAnimator.ofFloat(daysOfWeek, View.ALPHA, 0f),
                ObjectAnimator.ofFloat(upcomingInstanceLabel, View.ALPHA, 0f),
                ObjectAnimator.ofFloat(preemptiveDismissButton, View.ALPHA, 0f));
        alphaAnimatorSet.setDuration((long) (duration * ANIM_SHORT_DURATION_MULTIPLIER));

        final View oldView = itemView;
        final View newView = newHolder.itemView;
        final Animator boundsAnimator = AnimatorUtils.getBoundsAnimator(oldView, oldView, newView)
                .setDuration(duration);
        boundsAnimator.setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN);

        final AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(alphaAnimatorSet, boundsAnimator);
        return animatorSet;
    }

    private Animator createCollapsingAnimator(AlarmItemViewHolder oldHolder, long duration) {
        final AnimatorSet alphaAnimatorSet = new AnimatorSet();
        alphaAnimatorSet.playTogether(
                ObjectAnimator.ofFloat(alarmLabel, View.ALPHA, 1f),
                ObjectAnimator.ofFloat(daysOfWeek, View.ALPHA, 1f),
                ObjectAnimator.ofFloat(upcomingInstanceLabel, View.ALPHA, 1f),
                ObjectAnimator.ofFloat(preemptiveDismissButton, View.ALPHA, 1f));
        final long standardDelay = (long) (duration * ANIM_STANDARD_DELAY_MULTIPLIER);
        alphaAnimatorSet.setDuration(standardDelay);
        alphaAnimatorSet.setStartDelay(duration - standardDelay);

        final View oldView = oldHolder.itemView;
        final View newView = itemView;
        final Animator boundsAnimator = AnimatorUtils.getBoundsAnimator(newView, oldView, newView)
                .setDuration(duration);
        boundsAnimator.setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN);

        clock.setVisibility(View.VISIBLE);
        onOff.setVisibility(View.VISIBLE);

        final AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(alphaAnimatorSet, boundsAnimator);
        animatorSet.play(alarmHeaderMotion(oldHolder, duration));
        return animatorSet;
    }

    private void setChangingViewsAlpha(float alpha) {
        alarmLabel.setAlpha(alpha);
        daysOfWeek.setAlpha(alpha);
        upcomingInstanceLabel.setAlpha(alpha);
        preemptiveDismissButton.setAlpha(alpha);
    }

    public static class Factory implements ItemAdapter.ItemViewHolder.Factory {
        private final LayoutInflater mLayoutInflater;

        public Factory(LayoutInflater layoutInflater) {
            mLayoutInflater = layoutInflater;
        }

        @Override
        public ItemAdapter.ItemViewHolder<?> createViewHolder(ViewGroup parent, int viewType) {
            return new CollapsedAlarmViewHolder(mLayoutInflater.inflate(
                    viewType, parent, false /* attachToRoot */));
        }
    }
}
