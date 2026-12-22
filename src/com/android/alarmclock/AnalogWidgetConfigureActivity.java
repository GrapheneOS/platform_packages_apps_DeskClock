// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RemoteViews;

import androidx.appcompat.app.AppCompatActivity;

import com.android.deskclock.R;

/** Launcher configuration for a single Analog widget. Back and Cancel discard the draft. */
public final class AnalogWidgetConfigureActivity extends AppCompatActivity {
    private static final String STATE_FACE = "selected_face";
    private static final int[] FACES = {
            AnalogAppWidgetProvider.SCALLOP,
            AnalogAppWidgetProvider.NUMERALS,
            AnalogAppWidgetProvider.MINIMAL
    };
    private static final int[] LABELS = {
            R.string.analog_face_scallop,
            R.string.analog_face_numerals,
            R.string.analog_face_minimal
    };

    private final RadioButton[] mChoices = new RadioButton[FACES.length];
    private int mWidgetId;
    private int mSelectedFace;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        final Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mWidgetId);
        setResult(RESULT_CANCELED, result);
        final AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!isAnalogWidget(manager)) {
            finish();
            return;
        }

        setContentView(R.layout.analog_widget_configure);
        final LinearLayout options = findViewById(R.id.analog_face_options);
        for (int i = 0; i < FACES.length; i++) {
            final int face = FACES[i];
            final View row = getLayoutInflater().inflate(R.layout.analog_face_option, options, false);
            final RadioButton choice = row.findViewById(R.id.analog_face_choice);
            choice.setText(LABELS[i]);
            choice.setOnClickListener(v -> selectFace(face));
            mChoices[i] = choice;

            // Inflate the same native clock layout as the launcher, without its tap intent.
            final FrameLayout preview = row.findViewById(R.id.analog_face_preview);
            final RemoteViews views = AnalogAppWidgetProvider.faceViews(this, face);
            preview.addView(views.apply(this, preview));
            options.addView(row);
        }

        final int current = AnalogAppWidgetProvider.getFace(this, mWidgetId);
        selectFace(savedInstanceState == null ? current
                : savedInstanceState.getInt(STATE_FACE, current));
        findViewById(R.id.analog_face_cancel).setOnClickListener(v -> finish());
        findViewById(R.id.analog_face_save).setOnClickListener(v -> {
            if (isAnalogWidget(manager)) {
                AnalogAppWidgetProvider.saveFace(this, mWidgetId, mSelectedFace);
                AnalogAppWidgetProvider.updateWidget(this, manager, mWidgetId);
                AnalogAppWidgetProvider.scheduleDate(this, manager);
                setResult(RESULT_OK, result);
            }
            finish();
        });
    }

    private boolean isAnalogWidget(AppWidgetManager manager) {
        if (manager == null || mWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) {
            return false;
        }
        final AppWidgetProviderInfo info = manager.getAppWidgetInfo(mWidgetId);
        return info != null && new ComponentName(this, AnalogAppWidgetProvider.class)
                .equals(info.provider);
    }

    private void selectFace(int face) {
        mSelectedFace = AnalogAppWidgetProvider.validFace(face);
        for (int i = 0; i < FACES.length; i++) {
            mChoices[i].setChecked(FACES[i] == mSelectedFace);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_FACE, mSelectedFace);
    }
}
