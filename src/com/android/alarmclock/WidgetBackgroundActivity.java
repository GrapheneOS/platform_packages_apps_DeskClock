// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.android.deskclock.R;
import com.android.deskclock.Utils;

/** One tap chooses a background for this widget. Back cancels without writing anything. */
public final class WidgetBackgroundActivity extends AppCompatActivity {
    private int mWidgetId;
    private int mLayout;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mWidgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        final Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mWidgetId);
        setResult(RESULT_CANCELED, result);
        final AppWidgetManager manager = AppWidgetManager.getInstance(this);
        final WidgetSurface.Provider provider = providerFor(manager);
        if (provider == null) {
            finish();
            return;
        }
        mLayout = provider instanceof DigitalAppWidgetProvider ? R.layout.digital_widget
                : provider instanceof StackedAppWidgetProvider ? R.layout.stacked_appwidget
                : R.layout.world_appwidget;
        setContentView(R.layout.widget_background_configure);
        final View panel = findViewById(R.id.background_options);
        if (getResources().getConfiguration().screenWidthDp >= 600) {
            panel.getLayoutParams().width = pixels(R.dimen.widget_style_max_width);
        }

        final int saved = WidgetSurface.read(this, mWidgetId);
        bindChoice(findViewById(R.id.background_solid), R.string.widget_background_solid,
                WidgetSurface.SOLID, saved, provider, manager, result);
        bindChoice(findViewById(R.id.background_transparent), R.string.widget_background_transparent,
                WidgetSurface.TRANSPARENT, saved, provider, manager, result);
    }

    private void bindChoice(View row, int label, int mode, int saved, WidgetSurface.Provider provider,
            AppWidgetManager manager, Intent result) {
        final TextView caption = row.findViewById(R.id.background_caption);
        caption.setText(label);
        // Expose each option as one focus target. The sample clocks are decorative.
        row.setContentDescription(getString(label));
        row.setSelected(mode == saved);
        if (mode == saved) {
            caption.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.ic_checkmark, 0, 0, 0);
            // Keep both captions on the same center line in either writing direction.
            caption.setPaddingRelative(0, 0, caption.getCompoundPaddingStart(), 0);
        }
        row.setOnClickListener(v -> {
            if (isFinishing()) {
                return;
            }
            // The launcher may have removed the widget while this activity was open.
            final WidgetSurface.Provider current = providerFor(manager);
            if (current != null && current.getClass() == provider.getClass()) {
                WidgetSurface.save(this, mWidgetId, mode);
                current.onUpdate(this, manager, new int[] {mWidgetId});
                setResult(RESULT_OK, result);
            }
            finish();
        });

        final FrameLayout host = row.findViewById(R.id.background_preview);
        host.getLayoutParams().height = pixels(mLayout == R.layout.world_appwidget
                ? R.dimen.widget_style_world_height : mLayout == R.layout.stacked_appwidget
                ? R.dimen.widget_style_stacked_height : R.dimen.widget_style_digital_height);
        host.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r > l && b > t && (r - l != oldR - oldL || b - t != oldB - oldT)) {
                // Add the sample after layout, once the real width is known in split screen.
                host.post(() -> {
                    if (!isFinishing() && host.getWidth() == r - l && host.getHeight() == b - t) {
                        showPreview(host, mode, r - l, b - t);
                    }
                });
            }
        });
    }

    private WidgetSurface.Provider providerFor(AppWidgetManager manager) {
        if (manager == null || mWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) {
            return null;
        }
        final AppWidgetProviderInfo info = manager.getAppWidgetInfo(mWidgetId);
        if (info == null) {
            return null;
        }
        if (new ComponentName(this, DigitalAppWidgetProvider.class).equals(info.provider)) {
            return new DigitalAppWidgetProvider();
        }
        if (new ComponentName(this, StackedAppWidgetProvider.class).equals(info.provider)) {
            return new StackedAppWidgetProvider();
        }
        if (new ComponentName(this, WorldClockAppWidgetProvider.class).equals(info.provider)) {
            return new WorldClockAppWidgetProvider();
        }
        return null;
    }

    private int pixels(int dimen) {
        return getResources().getDimensionPixelSize(dimen);
    }

    private void showPreview(FrameLayout host, int mode, int available, int height) {
        final boolean world = mLayout == R.layout.world_appwidget;
        final boolean digital = mLayout == R.layout.digital_widget;
        final int width = world ? available : Math.min(available, pixels(digital
                ? R.dimen.widget_style_digital_width : R.dimen.widget_style_stacked_width));

        // The picker has a dark Material surface in both system modes. Use light ink on
        // both local samples and add a capsule only to Solid. The launcher keeps its own
        // background, corner radii, and automatic wallpaper contrast.
        final RemoteViews views = world ? WorldClockAppWidgetProvider.preview(this, mode)
                : WidgetSurface.views(this, mLayout, WidgetSurface.TRANSPARENT);
        if (!world) {
            final int date = digital ? R.id.date : R.id.stacked_date;
            final String pattern = DateFormat.getBestDateTimePattern(
                    getResources().getConfiguration().getLocales().get(0),
                    getString(R.string.abbrev_wday_month_day_no_year));
            views.setCharSequence(date, "setFormat12Hour", pattern);
            views.setCharSequence(date, "setFormat24Hour", pattern);
            final String next = Utils.getNextAlarm(this);
            if (!TextUtils.isEmpty(next)) {
                views.setViewVisibility(digital ? R.id.digital_widget_alarm : R.id.stacked_alarm_row,
                        View.VISIBLE);
                views.setTextViewText(digital ? R.id.nextAlarm : R.id.stacked_alarm, next);
            }
            if (digital) {
                DigitalAppWidgetProvider.sizeHeader(this, views, width, height, pattern, next);
            } else {
                // Keep the date and alarm inside the rounded ends of the taller preview.
                final int inset = pixels(R.dimen.widget_style_stacked_inset);
                views.setViewPadding(R.id.stacked_widget, inset, inset, inset, inset);
            }
        }
        final View sample = views.apply(this, host);
        if (!world && mode == WidgetSurface.SOLID) {
            sample.setBackground(getDrawable(R.drawable.widget_style_capsule));
        }
        sample.setSaveFromParentEnabled(false);
        host.removeAllViews();
        host.addView(sample, new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
    }
}
