/*
 * Copyright (C) 2026 The Android Open Source Project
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

import android.app.Dialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.android.deskclock.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Routes alarm durations to a one-tap sheet and other lists to the standard dialog. */
public abstract class MaterialPreferenceFragment extends PreferenceFragmentCompat {

    private static final String DIALOG_TAG = "list_preference_dialog";
    static final String ARG_KEY = "preference_key";

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        // The cards have their own spacing. Leave room below the final switch.
        setDivider(null);
        setDividerHeight(0);
        final ViewGroup list = getListView();
        list.setPadding(0, 0, 0, getResources().getDimensionPixelSize(R.dimen.touch_target_min_size));
        list.setClipToPadding(false);
    }

    @Override
    public void onDisplayPreferenceDialog(Preference preference) {
        if (!(preference instanceof ListPreference)) {
            super.onDisplayPreferenceDialog(preference);
            return;
        }

        final FragmentManager manager = getChildFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(DIALOG_TAG) != null) {
            return;
        }

        final String key = preference.getKey();
        final Bundle args = new Bundle();
        args.putString(ARG_KEY, key);
        final boolean alarmDuration = SettingsActivity.KEY_ALARM_SNOOZE.equals(key)
                || SettingsActivity.KEY_AUTO_SILENCE.equals(key);
        final DialogFragment dialog = alarmDuration ? new AlarmDurationSheet() : new ListDialog();
        dialog.setArguments(args);
        dialog.showNow(manager, DIALOG_TAG);
    }

    public static class ListDialog extends DialogFragment {
        @NonNull
        @Override
        public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
            final MaterialPreferenceFragment parent =
                    (MaterialPreferenceFragment) requireParentFragment();
            final ListPreference preference =
                    parent.findPreference(requireArguments().getString(ARG_KEY));
            final CharSequence[] values = preference.getEntryValues();
            return new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(preference.getDialogTitle())
                    .setSingleChoiceItems(preference.getEntries(),
                            preference.findIndexOfValue(preference.getValue()), (dialog, index) -> {
                                final String value = values[index].toString();
                                if (preference.callChangeListener(value)) {
                                    preference.setValue(value);
                                }
                                dismiss();
                            })
                    .setNegativeButton(android.R.string.cancel, null)
                    .create();
        }
    }
}
