// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.android.deskclock.alarms.AlarmTimePicker;
import com.android.deskclock.alarms.dataadapter.AlarmItemHolder;
import com.android.deskclock.alarms.dataadapter.ExpandedAlarmViewHolder;
import com.android.deskclock.events.Events;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.ringtone.RingtonePickerActivity;
import com.android.deskclock.uidata.UiDataModel;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.time.LocalDate;
import java.util.Calendar;

/** One editor and one Save action for both repeating and date-specific alarms. */
public final class AlarmEditorSheet extends BottomSheetDialogFragment
        implements AlarmTimePicker.OnTimeSetListener {
    private static final String TAG = "AlarmEditorSheet";
    private static final String DATE_TAG = "AlarmDate";
    private static final String ARG_ALARM = "alarm";
    private AlarmDraft mDraft;
    private boolean mClosing;
    private final Runnable mUpdateSchedule = this::refresh;
    private final ActivityResultLauncher<Intent> mSoundPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null
                        && result.getData().getData() != null && !mClosing) {
                    mDraft.alarm.alert = result.getData().getData();
                    refresh();
                }
            });
    private ExpandedAlarmViewHolder mEditor;
    private BottomSheetBehavior<?> mBehavior;

    // The accessibility drag handle can request COLLAPSED directly, bypassing skipCollapsed.
    private final BottomSheetBehavior.BottomSheetCallback mSheetCallback =
            new BottomSheetBehavior.BottomSheetCallback() {
                @Override
                public void onStateChanged(View sheet, int state) {
                    if (state == BottomSheetBehavior.STATE_COLLAPSED
                            || state == BottomSheetBehavior.STATE_HALF_EXPANDED) {
                        final BottomSheetBehavior<?> behavior = mBehavior;
                        // Let the current settle callback finish before requesting another state.
                        sheet.post(() -> {
                            if (behavior != null && behavior == mBehavior && isResumed()
                                    && !isRemoving() && behavior.getState() == state) {
                                behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
                            }
                        });
                    }
                }

                @Override
                public void onSlide(View sheet, float offset) {}
            };

    static AlarmEditorSheet find(AlarmClockFragment host) {
        return host.isAdded()
                ? (AlarmEditorSheet) host.getChildFragmentManager().findFragmentByTag(TAG) : null;
    }

    static void open(AlarmClockFragment host, long alarmId) {
        final AlarmItemHolder item = host.findAlarmItem(alarmId);
        if (item != null) {
            open(host, new Alarm(item.item));
        }
    }

    static void openNew(AlarmClockFragment host, int hour, int minute) {
        final Alarm alarm = new Alarm(hour, minute);
        alarm.enabled = true;
        open(host, alarm);
    }

    private static void open(AlarmClockFragment host, Alarm alarm) {
        if (!host.isAdded() || !host.isTabSelected()) {
            return;
        }
        final FragmentManager manager = host.getChildFragmentManager();
        if (manager.isDestroyed() || manager.isStateSaved() || find(host) != null) {
            return;
        }
        final Bundle args = new Bundle();
        args.putParcelable(ARG_ALARM, alarm);
        final AlarmEditorSheet sheet = new AlarmEditorSheet();
        sheet.setArguments(args);
        sheet.showNow(manager, TAG);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (AlarmDraft.hasSavedDraft(state)) {
            mDraft = new AlarmDraft(state);
            return;
        }
        Alarm source = requireArguments().getParcelable(ARG_ALARM);
        if (source == null) {
            // Before the draft editor, restored sheets only carried an ID. refresh() will
            // populate every field from the live cursor before making this view interactive.
            source = new Alarm();
            source.id = requireArguments().getLong("alarm_id");
        }
        mDraft = new AlarmDraft(source);
    }

    @Override
    public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        mDraft.saveState(state);
    }

    long alarmId() {
        return mDraft.alarm.id;
    }

    private AlarmClockFragment host() {
        return (AlarmClockFragment) requireParentFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedState) {
        final View root = inflater.inflate(R.layout.alarm_editor_sheet, container, false);
        final ViewGroup content = root.findViewById(R.id.alarm_editor_content);
        mEditor = (ExpandedAlarmViewHolder) new ExpandedAlarmViewHolder.Factory(root.getContext())
                .createViewHolder(content, ExpandedAlarmViewHolder.VIEW_TYPE);
        // Restore from the draft instead of restoring seven checkboxes with identical IDs.
        mEditor.itemView.setSaveFromParentEnabled(false);
        mEditor.itemView.setVisibility(View.INVISIBLE);
        mEditor.setOnItemClickedListener((holder, id) -> onAction(id));
        content.addView(mEditor.itemView);

        final BottomSheetDialog dialog = (BottomSheetDialog) requireDialog();
        mBehavior = dialog.getBehavior();
        mBehavior.setDraggable(true);
        mBehavior.setFitToContents(true);
        mBehavior.setHideable(true);
        mBehavior.setSkipCollapsed(true);
        mBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        return root;
    }

    @Override
    @SuppressWarnings("unchecked") // DATE_TAG is reserved for the single-day picker.
    public void onStart() {
        super.onStart();
        // A restored view may contain a collapsed state from an earlier version.
        mBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        mBehavior.addBottomSheetCallback(mSheetCallback);
        UiDataModel.getUiDataModel().addMinuteCallback(mUpdateSchedule, 100);
        AlarmTimePicker.restore(this, true);
        final Fragment picker = getChildFragmentManager().findFragmentByTag(DATE_TAG);
        if (picker instanceof MaterialDatePicker) {
            bindDatePicker((MaterialDatePicker<Long>) picker);
        }
        refresh();
    }

    @Override
    public void onStop() {
        UiDataModel.getUiDataModel().removePeriodicCallback(mUpdateSchedule);
        mBehavior.removeBottomSheetCallback(mSheetCallback);
        super.onStop();
    }

    /** Keep edits independent of cursor refreshes and the alarm displayed behind the sheet. */
    void refresh() {
        if (mEditor == null || !isAdded() || isRemoving() || mClosing) {
            return;
        }
        final AlarmClockFragment host = host();
        final AlarmItemHolder live = host.findAlarmItem(alarmId());
        if (!mDraft.isNew()) {
            if (!host.areAlarmsLoaded()) {
                return;
            }
            if (live == null) {
                dismissAllowingStateLoss();
                return;
            }
            mDraft.refresh(live.item);
        }
        mEditor.bindItemView(new AlarmItemHolder(mDraft.alarm,
                live == null || mDraft.scheduleChanged() ? null : live.getAlarmInstance(),
                host.alarmClickHandler()));
        mEditor.itemView.setVisibility(View.VISIBLE);
    }

    private void onAction(int id) {
        if (mClosing || !isResumed() || isRemoving()) {
            return;
        }
        final Alarm alarm = mDraft.alarm;
        if (id == R.id.alarm_edit_done) {
            if (alarm.enabled && mDraft.scheduleChanged()
                    && !alarm.isScheduledDateValid(Calendar.getInstance())) {
                mEditor.showDateError();
                return;
            }
            mClosing = true;
            if (mDraft.changed()) {
                host().saveAlarm(mDraft);
            }
            dismiss();
        } else if (id == R.id.delete) {
            mClosing = true;
            final AlarmItemHolder live = host().findAlarmItem(alarm.id);
            if (live == null) {
                dismiss();
            } else {
                // Undo must restore what was saved, never the discarded draft.
                host().alarmClickHandler().onDeleteClicked(live);
            }
        } else if (id == R.id.repeat_days || id == R.id.onoff) {
            // Hide stale instance actions when the draft no longer matches the live alarm.
            refresh();
        } else if (id == R.id.alarm_schedule) {
            showDatePicker();
        } else if (id == R.id.digital_clock) {
            Events.sendAlarmEvent(R.string.action_set_time, R.string.label_deskclock);
            AlarmTimePicker.show(this, alarm);
        } else if (id == R.id.edit_label) {
            host().alarmClickHandler().onEditLabelClicked(alarm);
        } else if (id == R.id.choose_ringtone) {
            Events.sendAlarmEvent(R.string.action_set_ringtone, R.string.label_deskclock);
            mSoundPicker.launch(RingtonePickerActivity.createDraftRingtonePickerIntent(
                    requireContext(), alarm));
        }
    }

    @Override
    public void onTimeSet(long alarmId, int hourOfDay, int minute) {
        if (alarmId == alarmId() && !mClosing) {
            mDraft.alarm.hour = hourOfDay;
            mDraft.alarm.minutes = minute;
            mDraft.alarm.enabled = true;
            refresh();
        }
    }

    void setLabel(String label) {
        mDraft.alarm.label = label;
        refresh();
    }

    private void showDatePicker() {
        final FragmentManager manager = getChildFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(DATE_TAG) != null) {
            return;
        }
        final Alarm alarm = mDraft.alarm;
        // Material date pickers represent a calendar day as midnight UTC, regardless of zone.
        final LocalDate today = LocalDate.now();
        final long first = today.toEpochDay() * DateUtils.DAY_IN_MILLIS;
        final LocalDate selected = alarm.scheduledDate;
        final LocalDate start = selected != null && !selected.isBefore(today) ? selected : today;
        final CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(first)
                .setOpenAt(start.toEpochDay() * DateUtils.DAY_IN_MILLIS)
                .setValidator(DateValidatorPointForward.from(first))
                .build();
        final MaterialDatePicker.Builder<Long> builder = MaterialDatePicker.Builder.datePicker()
                .setCalendarConstraints(constraints)
                .setTitleText(alarm.daysOfWeek.isRepeating()
                        ? R.string.alarm_replace_repeat : R.string.alarm_date_once);
        if (selected != null) {
            builder.setNegativeButtonText(R.string.alarm_clear_date);
            if (!selected.isBefore(today)) {
                builder.setSelection(selected.toEpochDay() * DateUtils.DAY_IN_MILLIS);
            }
        }
        final MaterialDatePicker<Long> picker = builder.build();
        bindDatePicker(picker);
        picker.showNow(manager, DATE_TAG);
    }

    private void bindDatePicker(MaterialDatePicker<Long> picker) {
        picker.clearOnPositiveButtonClickListeners();
        picker.clearOnNegativeButtonClickListeners();
        picker.addOnPositiveButtonClickListener(utc -> {
            mDraft.setDate(LocalDate.ofEpochDay(Math.floorDiv(utc, DateUtils.DAY_IN_MILLIS)));
            refresh();
        });
        if (mDraft.alarm.scheduledDate != null) {
            picker.addOnNegativeButtonClickListener(view -> {
                mDraft.setDate(null);
                refresh();
            });
        }
    }

    @Override
    public void onDestroyView() {
        mBehavior = null;
        if (mEditor != null) {
            mEditor.recycleItemView();
            mEditor = null;
        }
        super.onDestroyView();
    }
}
