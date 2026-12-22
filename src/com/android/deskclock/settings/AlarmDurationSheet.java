// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.settings;

import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.ListPreference;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.Utils;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.Map;

/** Presets apply on tap. Valid custom durations save without closing the editor. */
public final class AlarmDurationSheet extends BottomSheetDialogFragment {
    private static final String STATE_EDITING = "editing_duration";
    private static final int MAX_SNOOZE_MINUTES = 30;
    private static final int MAX_SILENCE_MINUTES = 60;
    private static final long SECOND_DIGIT_WAIT_MS = 350;
    private boolean mEditing;
    private EditText mInput;
    private Runnable mPendingSave;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        final String key = requireArguments().getString(MaterialPreferenceFragment.ARG_KEY);
        final MaterialPreferenceFragment parent =
                (MaterialPreferenceFragment) requireParentFragment();
        final ListPreference preference = parent.findPreference(key);
        final View root = inflater.inflate(R.layout.alarm_duration_sheet, container, false);
        root.setAccessibilityPaneTitle(preference.getDialogTitle());
        final TextView title = root.findViewById(R.id.duration_title);
        final TextView current = root.findViewById(R.id.duration_current);
        title.setText(preference.getDialogTitle());
        current.setText(durationLabel(preference));

        final boolean snooze = SettingsActivity.KEY_ALARM_SNOOZE.equals(key);
        final Configuration config = getResources().getConfiguration();
        final boolean compact = config.screenWidthDp < 296
                || (config.fontScale > 1.3f && config.screenWidthDp < 480);
        final int columns = compact ? (snooze ? 1 : 2) : 3;
        final LinearLayout rows = root.findViewById(R.id.duration_rows);
        final CharSequence[] labels = preference.getEntries();
        final CharSequence[] values = preference.getEntryValues();
        final Map<String, MaterialButton> choices = new HashMap<>();
        int customIndex = -1;
        LinearLayout row = null;
        for (int i = 0; i < values.length; i++) {
            final String value = values[i].toString();
            if (snooze && !isSnoozePreset(value)) {
                continue;
            }
            final boolean never = "-1".equals(value);
            if (never) {
                // Keep Never last, below the custom editor.
                customIndex = rows.getChildCount();
            }
            if (row == null || row.getChildCount() == columns || never) {
                row = new LinearLayout(rows.getContext());
                row.setBaselineAligned(false);
                rows.addView(row, ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            final MaterialButton choice = (MaterialButton) inflater.inflate(
                    R.layout.alarm_duration_choice, row, false);
            choice.setText(never ? labels[i] : shortDuration(value));
            choice.setContentDescription(labels[i]);
            choices.put(value, choice);
            showSelection(choice, value.equals(preference.getValue()));
            choice.setOnClickListener(v -> {
                if (isResumed() && !isRemoving() && store(preference, value)) {
                    cancelPendingSave();
                    dismiss();
                }
            });
            row.addView(choice);
            if (never) {
                row = null;
            }
        }
        mEditing = state != null && state.getBoolean(STATE_EDITING);
        final View custom = inflater.inflate(R.layout.alarm_snooze_custom, rows, false);
        rows.addView(custom, customIndex);
        bindCustom(custom, preference, choices, current, snooze);
        return root;
    }

    private static boolean isSnoozePreset(String value) {
        return "5".equals(value) || "10".equals(value) || "15".equals(value);
    }

    private CharSequence durationLabel(ListPreference preference) {
        final CharSequence entry = preference.getEntry();
        if (entry != null) {
            return entry;
        }
        // Silence after only lists its presets. A custom value has no list entry.
        final int minutes = parseMinutes(preference.getValue());
        return minutes > 0 ? Utils.getNumberFormattedQuantityString(requireContext(),
                R.plurals.auto_silence_summary, minutes) : null;
    }

    private String shortDuration(String value) {
        return Utils.getNumberFormattedQuantityString(requireContext(),
                R.plurals.minutes_short, Integer.parseInt(value));
    }

    private void showSelection(MaterialButton choice, boolean selected) {
        if (choice.isSelected() == selected) {
            return;
        }
        choice.setSelected(selected);
        choice.setBackgroundTintList(ColorStateList.valueOf(ThemeUtils.resolveColor(
                choice.getContext(), selected ? R.attr.colorPrimary : R.attr.colorSurfaceContainerHighest)));
        choice.setTextColor(ThemeUtils.resolveColor(choice.getContext(),
                selected ? R.attr.colorOnPrimary : R.attr.colorOnSurface));
        choice.setCornerRadius(getResources().getDimensionPixelSize(
                selected ? R.dimen.duration_selected_corner : R.dimen.duration_idle_corner));
    }

    private static boolean store(ListPreference preference, String value) {
        if (!preference.isEnabled()) {
            return false;
        }
        if (!value.equals(preference.getValue())) {
            if (!preference.callChangeListener(value)) {
                return false;
            }
            preference.setValue(value);
        }
        return true;
    }

    private void bindCustom(View root, ListPreference preference,
            Map<String, MaterialButton> choices, TextView summary, boolean snooze) {
        final MaterialButton custom = root.findViewById(R.id.snooze_custom_button);
        final TextInputLayout field = root.findViewById(R.id.snooze_field);
        final EditText input = root.findViewById(R.id.snooze_minutes);
        final int maxMinutes = snooze ? MAX_SNOOZE_MINUTES : MAX_SILENCE_MINUTES;
        field.setHint(getString(R.string.duration_range, maxMinutes));
        mInput = input;
        final Window window = requireDialog().getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        final String current = preference.getValue();
        final int savedMinutes = parseMinutes(current);
        if (!choices.containsKey(current) && savedMinutes > 0 && savedMinutes <= maxMinutes) {
            custom.setText(getString(R.string.snooze_custom_current, shortDuration(current)));
            showSelection(custom, true);
            custom.setIconTint(custom.getTextColors());
            input.setText(NumberFormat.getIntegerInstance().format(savedMinutes));
        }

        // The EditText's stable ID lets Android restore its draft and selection on rotation.
        custom.setVisibility(mEditing ? View.GONE : View.VISIBLE);
        field.setVisibility(mEditing ? View.VISIBLE : View.GONE);
        custom.setOnClickListener(v -> {
            mEditing = true;
            custom.setVisibility(View.GONE);
            field.setVisibility(View.VISIBLE);
            input.requestFocus();
            input.selectAll();
            if (window != null) {
                WindowCompat.getInsetsController(window, input).show(WindowInsetsCompat.Type.ime());
            }
        });

        // Reject an entire invalid paste before the numeric key listener can turn "1.5" into "15".
        input.setFilters(new InputFilter[] { (source, start, end, dest, from, to) -> {
            for (int i = start; i < end; i++) {
                if (!Character.isDigit(source.charAt(i))) {
                    return dest.subSequence(from, to);
                }
            }
            return null;
        }});
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                // Ignore initial binding and Android restoring the text after a rotation.
                if (!mEditing || input != mInput || !isResumed() || isRemoving()) {
                    return;
                }
                cancelPendingSave();
                final int minutes = parseMinutes(text);
                final String value = Integer.toString(minutes);
                // Only the Snooze listener looks up the value in the translated list.
                if (minutes < 1 || minutes > maxMinutes
                        || (snooze && preference.findIndexOfValue(value) < 0)) {
                    field.setError(text.length() == 0 ? null
                            : getString(R.string.duration_invalid, maxMinutes));
                    return;
                }
                field.setError(null);
                mPendingSave = () -> {
                    if (store(preference, value)) {
                        summary.setText(durationLabel(preference));
                        for (Map.Entry<String, MaterialButton> entry : choices.entrySet()) {
                            showSelection(entry.getValue(), value.equals(entry.getKey()));
                        }
                    }
                };
                // Wait only when another digit could still make a valid duration.
                if (text.length() == 1 && minutes * 10 <= maxMinutes) {
                    input.postDelayed(mFlush, SECOND_DIGIT_WAIT_MS);
                } else {
                    flushPendingSave();
                }
            }
        });
        input.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE || (event != null
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                if (event == null || (event.getAction() == KeyEvent.ACTION_DOWN
                        && event.getRepeatCount() == 0)) {
                    flushPendingSave();
                    if (field.getError() == null && isResumed() && !isRemoving()) {
                        dismiss();
                    }
                }
                return true;
            }
            return false;
        });
    }

    private final Runnable mFlush = this::flushPendingSave;

    private void cancelPendingSave() {
        if (mPendingSave != null) {
            mInput.removeCallbacks(mFlush);
            mPendingSave = null;
        }
    }

    private void flushPendingSave() {
        final Runnable save = mPendingSave;
        if (save != null) {
            cancelPendingSave();
            save.run();
        }
    }

    @Override
    public void onDismiss(DialogInterface dialog) {
        flushPendingSave();
        super.onDismiss(dialog);
    }

    @Override
    public void onPause() {
        flushPendingSave();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        cancelPendingSave();
        mInput = null;
        super.onDestroyView();
    }

    private static int parseMinutes(CharSequence text) {
        if (text == null || text.length() == 0 || text.length() > 2) {
            return 0;
        }
        int minutes = 0;
        for (int i = 0; i < text.length(); i++) {
            final int digit = Character.digit(text.charAt(i), 10);
            if (digit < 0) {
                return 0;
            }
            minutes = minutes * 10 + digit;
        }
        return minutes;
    }

    @Override
    public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(STATE_EDITING, mEditing);
    }

    @Override
    public void onStart() {
        super.onStart();
        final BottomSheetBehavior<?> behavior = ((BottomSheetDialog) requireDialog()).getBehavior();
        behavior.setFitToContents(true);
        behavior.setHideable(true);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }
}
