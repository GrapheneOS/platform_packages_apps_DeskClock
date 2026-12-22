/*
 * Copyright (C) 2009 The Android Open Source Project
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

package com.android.alarmclock;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;

import com.android.deskclock.DeskClock;
import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.data.DataModel;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Simple widget to show an analog clock.
 */
public class AnalogAppWidgetProvider extends AppWidgetProvider {

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        final AppWidgetManager wm = AppWidgetManager.getInstance(context);
        if (wm == null) {
            return;
        }

        // Send events for newly created/deleted widgets.
        final ComponentName provider = new ComponentName(context, getClass());
        final int[] ids = wm.getAppWidgetIds(provider);
        if (ClockWidgetRefresh.handles(intent.getAction())) {
            onUpdate(context, wm, ids);
        }
        final int widgetCount = ids.length;

        final DataModel dm = DataModel.getDataModel();
        dm.updateWidgetCount(getClass(), widgetCount, R.string.category_analog_widget);
    }

    // Stored values are stable IDs independent of the generated Android resource IDs.
    static final int SCALLOP = 0;
    static final int NUMERALS = 1;
    static final int MINIMAL = 2;

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("analog_widget_faces", Context.MODE_PRIVATE);
    }

    private static String key(int widgetId) {
        return "face_" + widgetId;
    }

    static int validFace(int face) {
        return face == NUMERALS || face == MINIMAL ? face : SCALLOP;
    }

    static int getFace(Context context, int widgetId) {
        return validFace(preferences(context).getInt(key(widgetId), SCALLOP));
    }

    static void saveFace(Context context, int widgetId, int face) {
        preferences(context).edit().putInt(key(widgetId), validFace(face)).apply();
    }

    static int layoutFor(int face) {
        switch (face) {
            case NUMERALS:
                return R.layout.analog_appwidget_numbers;
            case MINIMAL:
                return R.layout.analog_appwidget_indices;
            default:
                return R.layout.analog_appwidget;
        }
    }

    static RemoteViews faceViews(Context context, int face) {
        final RemoteViews views = new RemoteViews(context.getPackageName(), layoutFor(face));
        if (face == SCALLOP && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ScallopSeconds.bind(context, views);
        }
        return views;
    }

    static void updateWidget(Context context, AppWidgetManager manager, int widgetId) {
        final RemoteViews widget = faceViews(context, getFace(context, widgetId));
        if (Utils.isWidgetClickable(manager, widgetId)) {
            final Intent openApp = new Intent(context, DeskClock.class)
                    .setAction(DeskClock.ACTION_SHOW_CLOCK);
            final PendingIntent pi = PendingIntent.getActivity(
                    context, 0, openApp, PendingIntent.FLAG_IMMUTABLE);
            widget.setOnClickPendingIntent(R.id.analog_appwidget, pi);
        }
        manager.updateAppWidget(widgetId, widget);
    }

    static void scheduleDate(Context context, AppWidgetManager manager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        final ComponentName provider = new ComponentName(context, AnalogAppWidgetProvider.class);
        for (int id : manager.getAppWidgetIds(provider)) {
            if (getFace(context, id) == SCALLOP) {
                final ZoneId zone = ZoneId.systemDefault();
                ClockWidgetRefresh.schedule(context, AnalogAppWidgetProvider.class,
                        LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant());
                return;
            }
        }
        ClockWidgetRefresh.cancel(context, AnalogAppWidgetProvider.class);
    }

    @Override
    public void onDisabled(Context context) {
        ClockWidgetRefresh.cancel(context, AnalogAppWidgetProvider.class);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int widgetId : widgetIds) {
            updateWidget(context, manager, widgetId);
        }
        scheduleDate(context, manager);
    }

    @Override
    public void onDeleted(Context context, int[] widgetIds) {
        final SharedPreferences.Editor edit = preferences(context).edit();
        for (int widgetId : widgetIds) {
            edit.remove(key(widgetId));
        }
        edit.apply();
        scheduleDate(context, AppWidgetManager.getInstance(context));
    }

    @Override
    public void onRestored(Context context, int[] oldIds, int[] newIds) {
        if (oldIds.length != newIds.length) {
            return;
        }
        // Read from the unmodified preferences until every mapping has been staged.
        final SharedPreferences.Editor edit = preferences(context).edit();
        for (int id : oldIds) {
            edit.remove(key(id));
        }
        for (int i = 0; i < newIds.length; i++) {
            edit.putInt(key(newIds[i]), getFace(context, oldIds[i]));
        }
        edit.apply();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        final Bundle options = new Bundle();
        options.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true);
        final AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : newIds) {
            manager.updateAppWidgetOptions(id, options);
        }
        // The framework calls onUpdate with the new IDs after this callback.
    }
}
