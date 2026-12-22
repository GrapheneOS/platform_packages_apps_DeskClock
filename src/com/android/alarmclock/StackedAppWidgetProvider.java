// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.RemoteViews;

import com.android.deskclock.DeskClock;
import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.alarms.AlarmStateManager;

import java.util.Locale;

/** The launcher updates the hour, minute and date. Only the alarm label needs rebinding. */
public final class StackedAppWidgetProvider extends WidgetSurface.Provider {
    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent.getAction();
        if (AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(action)
                || AlarmStateManager.ACTION_ALARM_CHANGED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_LOCALE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final ComponentName provider = new ComponentName(context, getClass());
            onUpdate(context, manager, manager.getAppWidgetIds(provider));
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        if (ids.length == 0) {
            return;
        }
        final Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        final String pattern = DateFormat.getBestDateTimePattern(locale,
                context.getString(R.string.abbrev_wday_month_day_no_year));
        final String nextAlarm = Utils.getNextAlarm(context);
        final boolean hasAlarm = !TextUtils.isEmpty(nextAlarm);
        for (int id : ids) {
            final RemoteViews views = WidgetSurface.views(context, R.layout.stacked_appwidget,
                    WidgetSurface.read(context, id));
            views.setCharSequence(R.id.stacked_date, "setFormat12Hour", pattern);
            views.setCharSequence(R.id.stacked_date, "setFormat24Hour", pattern);
            views.setViewVisibility(R.id.stacked_alarm_row, hasAlarm ? View.VISIBLE : View.GONE);
            if (hasAlarm) {
                views.setTextViewText(R.id.stacked_alarm, nextAlarm);
                views.setContentDescription(R.id.stacked_alarm,
                        context.getString(R.string.next_alarm_description, nextAlarm));
            }
            if (Utils.isWidgetClickable(manager, id)) {
                final Intent show = new Intent(context, DeskClock.class)
                        .setAction(DeskClock.ACTION_SHOW_CLOCK);
                views.setOnClickPendingIntent(R.id.stacked_widget, PendingIntent.getActivity(
                        context, 0, show, PendingIntent.FLAG_IMMUTABLE));
            }
            manager.updateAppWidget(id, views);
        }
    }
}
