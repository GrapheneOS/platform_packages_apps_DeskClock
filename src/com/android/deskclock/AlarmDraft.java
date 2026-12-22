// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock;

import android.os.Bundle;

import com.android.deskclock.data.Weekdays;
import com.android.deskclock.provider.Alarm;

import java.time.LocalDate;
import java.util.Objects;

/** An isolated copy of one alarm. Only Save passes it to the update handler. */
final class AlarmDraft {
    private static final String ORIGINAL = "alarm_original";
    private static final String DRAFT = "alarm_draft";

    private Alarm mOriginal;
    final Alarm alarm;

    AlarmDraft(Alarm source) {
        mOriginal = new Alarm(source);
        alarm = new Alarm(source);
    }

    static boolean hasSavedDraft(Bundle state) {
        return state != null && state.getParcelable(ORIGINAL) != null
                && state.getParcelable(DRAFT) != null;
    }

    AlarmDraft(Bundle state) {
        mOriginal = state.getParcelable(ORIGINAL);
        alarm = state.getParcelable(DRAFT);
    }

    void saveState(Bundle out) {
        out.putParcelable(ORIGINAL, new Alarm(mOriginal));
        out.putParcelable(DRAFT, new Alarm(alarm));
    }

    void setDate(LocalDate date) {
        alarm.scheduledDate = date;
        if (date != null) {
            alarm.daysOfWeek = Weekdays.NONE;
            alarm.enabled = true;
        }
    }

    boolean isNew() {
        return alarm.id == Alarm.INVALID_ID;
    }

    boolean scheduleChanged() {
        return isNew() || alarm.enabled != mOriginal.enabled
                || alarm.hour != mOriginal.hour || alarm.minutes != mOriginal.minutes
                || !alarm.daysOfWeek.equals(mOriginal.daysOfWeek)
                || !Objects.equals(alarm.scheduledDate, mOriginal.scheduledDate);
    }

    boolean soundChanged() {
        return !Objects.equals(alarm.alert, mOriginal.alert);
    }

    boolean changed() {
        return scheduleChanged() || soundChanged() || alarm.vibrate != mOriginal.vibrate
                || !Objects.equals(alarm.label, mOriginal.label);
    }

    /** Reload untouched fields, for example when a ringing alarm is dismissed elsewhere. */
    void refresh(Alarm live) {
        if (!scheduleChanged()) {
            alarm.hour = live.hour;
            alarm.minutes = live.minutes;
            alarm.daysOfWeek = live.daysOfWeek;
            alarm.scheduledDate = live.scheduledDate;
            alarm.enabled = live.enabled;
        }
        if (!soundChanged()) {
            alarm.alert = live.alert;
        }
        if (alarm.vibrate == mOriginal.vibrate) {
            alarm.vibrate = live.vibrate;
        }
        if (Objects.equals(alarm.label, mOriginal.label)) {
            alarm.label = live.label;
        }
        alarm.instanceId = live.instanceId;
        alarm.instanceState = live.instanceState;
        alarm.deleteAfterUse = live.deleteAfterUse;
        mOriginal = new Alarm(live);
    }
}
