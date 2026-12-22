// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.time.Instant;

/** Non-wakeup refreshes only at calendar boundaries. The launcher handles all ticks. */
final class ClockWidgetRefresh {
    private static final String REFRESH = "com.android.deskclock.widget.REFRESH_CALENDAR";

    private ClockWidgetRefresh() {}

    static boolean handles(String action) {
        return REFRESH.equals(action) || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_LOCALE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
    }

    static void schedule(Context context, Class<? extends AppWidgetProvider> provider,
            Instant when) {
        final AlarmManager alarms = context.getSystemService(AlarmManager.class);
        final PendingIntent refresh = intent(context, provider, PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExact(AlarmManager.RTC, when.toEpochMilli(), refresh);
                return;
            } catch (SecurityException ignored) {
                // Exact alarm access can change between the check and the call.
            }
        }
        alarms.set(AlarmManager.RTC, when.toEpochMilli(), refresh);
    }

    static void cancel(Context context, Class<? extends AppWidgetProvider> provider) {
        final PendingIntent refresh = intent(context, provider, PendingIntent.FLAG_NO_CREATE);
        if (refresh != null) {
            context.getSystemService(AlarmManager.class).cancel(refresh);
            refresh.cancel();
        }
    }

    private static PendingIntent intent(Context context, Class<? extends AppWidgetProvider> provider,
            int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, provider).setAction(REFRESH),
                flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
