// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import static android.app.PendingIntent.FLAG_IMMUTABLE;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static com.android.deskclock.stopwatch.StopwatchService.ACTION_LAP_STOPWATCH;
import static com.android.deskclock.stopwatch.StopwatchService.ACTION_PAUSE_STOPWATCH;
import static com.android.deskclock.stopwatch.StopwatchService.ACTION_RESET_STOPWATCH;
import static com.android.deskclock.stopwatch.StopwatchService.ACTION_SHOW_STOPWATCH;
import static com.android.deskclock.stopwatch.StopwatchService.ACTION_START_STOPWATCH;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.widget.RemoteViews;

import com.android.deskclock.DeskClock;
import com.android.deskclock.R;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Lap;
import com.android.deskclock.data.Stopwatch;
import com.android.deskclock.data.StopwatchListener;

/** The launcher ticks the running chronometer; DeskClock only updates on state changes. */
public final class StopwatchAppWidgetProvider extends AppWidgetProvider {

    /** Called once from DeskClockApplication, after DataModel has been initialized. */
    public static void registerListener(Context applicationContext) {
        DataModel.getDataModel().addStopwatchListener(new StopwatchListener() {
            @Override
            public void stopwatchUpdated(Stopwatch before, Stopwatch after) {
                refresh();
            }

            @Override
            public void lapAdded(Lap lap) {
                refresh();
            }

            private void refresh() {
                final AppWidgetManager manager = AppWidgetManager.getInstance(applicationContext);
                if (manager == null) {
                    return;
                }
                final ComponentName provider = new ComponentName(applicationContext,
                        StopwatchAppWidgetProvider.class);
                update(applicationContext, manager, manager.getAppWidgetIds(provider));
            }
        });
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent.getAction();
        final DataModel model = DataModel.getDataModel();
        if (ACTION_START_STOPWATCH.equals(action)) {
            model.startStopwatch();
        } else if (ACTION_PAUSE_STOPWATCH.equals(action)) {
            model.pauseStopwatch();
        } else if (ACTION_RESET_STOPWATCH.equals(action)) {
            // A delayed tap on Reset must never discard a running session.
            if (model.getStopwatch().isPaused()) {
                model.resetStopwatch();
            }
        } else if (ACTION_LAP_STOPWATCH.equals(action)) {
            if (model.getStopwatch().isRunning()) {
                model.addLap();
            }
        } else {
            super.onReceive(context, intent);
        }
    }

    private static PendingIntent control(Context context, String action) {
        final Intent intent = new Intent(context, StopwatchAppWidgetProvider.class)
                .setAction(action);
        return PendingIntent.getBroadcast(context, 0, intent, FLAG_IMMUTABLE);
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        if (ids.length == 0) {
            return;
        }

        final DataModel model = DataModel.getDataModel();
        final Stopwatch stopwatch = model.getStopwatch();
        final boolean running = stopwatch.isRunning();
        final RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.stopwatch_appwidget);
        final Intent show = new Intent(context, DeskClock.class).setAction(ACTION_SHOW_STOPWATCH);
        final PendingIntent open = PendingIntent.getActivity(context, 0, show, FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_sw_face, open);

        // A stopped Chronometer can re-evaluate its old base if the launcher reinflates it.
        // A static label preserves exactly the elapsed time recorded at Pause.
        final long elapsed = stopwatch.getTotalTime();
        views.setChronometer(R.id.widget_sw_running, SystemClock.elapsedRealtime() - elapsed,
                null, running);
        views.setViewVisibility(R.id.widget_sw_running, running ? VISIBLE : GONE);
        views.setViewVisibility(R.id.widget_sw_stopped, running ? GONE : VISIBLE);
        if (!running) {
            views.setTextViewText(R.id.widget_sw_stopped,
                    DateUtils.formatElapsedTime(elapsed / 1000));
        }

        final int laps = running ? model.getLaps().size() : 0;
        views.setViewVisibility(R.id.widget_sw_lap, laps > 0 ? VISIBLE : GONE);
        if (laps > 0) {
            views.setTextViewText(R.id.widget_sw_lap,
                    context.getString(R.string.sw_notification_lap_number, laps + 1));
        }

        views.setImageViewResource(R.id.widget_sw_primary,
                running ? R.drawable.ic_pause_24dp : R.drawable.ic_start_24dp);
        views.setContentDescription(R.id.widget_sw_primary, context.getString(running
                ? R.string.sw_pause_button : stopwatch.isPaused()
                        ? R.string.sw_resume_button : R.string.sw_start_button));
        views.setOnClickPendingIntent(R.id.widget_sw_primary, control(context,
                running ? ACTION_PAUSE_STOPWATCH : ACTION_START_STOPWATCH));

        if (stopwatch.isPaused()) {
            views.setImageViewResource(R.id.widget_sw_secondary, R.drawable.ic_reset_24dp);
            views.setContentDescription(R.id.widget_sw_secondary,
                    context.getString(R.string.sw_reset_button));
            views.setOnClickPendingIntent(R.id.widget_sw_secondary,
                    control(context, ACTION_RESET_STOPWATCH));
        } else if (running && model.canAddMoreLaps()) {
            views.setImageViewResource(R.id.widget_sw_secondary, R.drawable.ic_sw_lap_24dp);
            views.setContentDescription(R.id.widget_sw_secondary,
                    context.getString(R.string.sw_lap_button));
            views.setOnClickPendingIntent(R.id.widget_sw_secondary,
                    control(context, ACTION_LAP_STOPWATCH));
        } else {
            views.setImageViewResource(R.id.widget_sw_secondary, R.drawable.ic_stopwatch);
            views.setContentDescription(R.id.widget_sw_secondary,
                    context.getString(R.string.menu_stopwatch));
            views.setOnClickPendingIntent(R.id.widget_sw_secondary, open);
        }
        manager.updateAppWidget(ids, views);
    }
}
