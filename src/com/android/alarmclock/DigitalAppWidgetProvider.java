/*
 * Copyright (C) 2012 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

package com.android.alarmclock;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import androidx.annotation.NonNull;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.ArraySet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextClock;
import android.widget.TextView;

import com.android.deskclock.DeskClock;
import com.android.deskclock.LogUtils;
import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.data.City;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.worldclock.CitySelectionActivity;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import static android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED;
import static android.app.PendingIntent.FLAG_IMMUTABLE;
import static android.app.PendingIntent.FLAG_NO_CREATE;
import static android.app.PendingIntent.FLAG_UPDATE_CURRENT;
import static android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT;
import static android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH;
import static android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT;
import static android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH;
import static android.content.Intent.ACTION_DATE_CHANGED;
import static android.content.Intent.ACTION_LOCALE_CHANGED;
import static android.content.Intent.ACTION_SCREEN_ON;
import static android.content.Intent.ACTION_TIMEZONE_CHANGED;
import static android.content.Intent.ACTION_TIME_CHANGED;
import static android.util.TypedValue.COMPLEX_UNIT_PX;
import static android.view.View.GONE;
import static android.view.View.MeasureSpec.UNSPECIFIED;
import static android.view.View.VISIBLE;
import static com.android.deskclock.alarms.AlarmStateManager.ACTION_ALARM_CHANGED;
import static com.android.deskclock.data.DataModel.ACTION_WORLD_CITIES_CHANGED;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.lang.Math.round;

/** A live date, local time and optional alarm, with room for cities on larger widgets. */
public class DigitalAppWidgetProvider extends WidgetSurface.Provider {

    private static final LogUtils.Logger LOGGER = new LogUtils.Logger("DigitalWidgetProvider");

    /**
     * Intent action used for refreshing a world city display when any of them changes days or when
     * the default TimeZone changes days. This affects the widget display because the day-of-week is
     * only visible when the world city day-of-week differs from the default TimeZone's day-of-week.
     */
    private static final String ACTION_ON_DAY_CHANGE = "com.android.deskclock.ON_DAY_CHANGE";

    /** Intent used to deliver the {@link #ACTION_ON_DAY_CHANGE} callback. */
    private static final Intent DAY_CHANGE_INTENT = new Intent(ACTION_ON_DAY_CHANGE);

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);

        // Schedule the day-change callback if necessary.
        updateDayChangeCallback(context);
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);

        // Remove any scheduled day-change callback.
        removeDayChangeCallback(context);
    }

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        LOGGER.i("onReceive: " + intent);
        super.onReceive(context, intent);

        final AppWidgetManager wm = AppWidgetManager.getInstance(context);
        if (wm == null) {
            return;
        }

        final ComponentName provider = new ComponentName(context, getClass());
        final int[] widgetIds = wm.getAppWidgetIds(provider);

        final String action = intent.getAction();
        switch (action) {
            case ACTION_NEXT_ALARM_CLOCK_CHANGED:
            case ACTION_DATE_CHANGED:
            case ACTION_LOCALE_CHANGED:
            case ACTION_SCREEN_ON:
            case ACTION_TIME_CHANGED:
            case ACTION_TIMEZONE_CHANGED:
            case ACTION_ALARM_CHANGED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
            case ACTION_ON_DAY_CHANGE:
            case ACTION_WORLD_CITIES_CHANGED:
                for (int widgetId : widgetIds) {
                    relayoutWidget(context, wm, widgetId, wm.getAppWidgetOptions(widgetId));
                }
        }

        final DataModel dm = DataModel.getDataModel();
        dm.updateWidgetCount(getClass(), widgetIds.length, R.string.category_digital_widget);

        if (widgetIds.length > 0) {
            updateDayChangeCallback(context);
        }
    }

    /**
     * Called when widgets must provide remote views.
     */
    @Override
    public void onUpdate(Context context, AppWidgetManager wm, int[] widgetIds) {
        super.onUpdate(context, wm, widgetIds);

        for (int widgetId : widgetIds) {
            relayoutWidget(context, wm, widgetId, wm.getAppWidgetOptions(widgetId));
        }
    }

    /**
     * Called when the app widget changes sizes.
     */
    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager wm, int widgetId,
            Bundle options) {
        super.onAppWidgetOptionsChanged(context, wm, widgetId, options);

        // scale the fonts of the clock to fit inside the new size
        relayoutWidget(context, AppWidgetManager.getInstance(context), widgetId, options);
    }

    /**
     * Compute optimal text sizes offscreen for both portrait and landscape orientations
     * using the last known widget size and apply them to the widget.
     */
    private static void relayoutWidget(Context context, AppWidgetManager wm, int widgetId,
            Bundle options) {
        final RemoteViews portrait = relayoutWidget(context, wm, widgetId, options, true);
        final RemoteViews landscape = relayoutWidget(context, wm, widgetId, options, false);
        final RemoteViews widget = new RemoteViews(landscape, portrait);
        wm.updateAppWidget(widgetId, widget);
        wm.notifyAppWidgetViewDataChanged(widgetId, R.id.world_city_list);
    }

    /**
     * Compute optimal text sizes offscreen for the given orientation.
     */
    private static RemoteViews relayoutWidget(Context context, AppWidgetManager wm, int widgetId,
            Bundle options, boolean portrait) {
        // Create a remote view for the digital clock.
        final RemoteViews rv = WidgetSurface.views(context, R.layout.digital_widget,
                WidgetSurface.read(context, widgetId));

        // Tapping on the widget opens the app (if not on the lock screen).
        if (Utils.isWidgetClickable(wm, widgetId)) {
            final Intent openApp = new Intent(context, DeskClock.class)
                    .setAction(DeskClock.ACTION_SHOW_CLOCK);
            final PendingIntent pi = PendingIntent.getActivity(context, widgetId, openApp,
                    FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT);
            rv.setOnClickPendingIntent(R.id.digital_widget, pi);
        }

        // Configure child views of the remote view.
        final CharSequence dateFormat = getDateFormat(context);
        rv.setCharSequence(R.id.date, "setFormat12Hour", dateFormat);
        rv.setCharSequence(R.id.date, "setFormat24Hour", dateFormat);

        final String nextAlarmTime = Utils.getNextAlarm(context);
        final boolean hasAlarm = !TextUtils.isEmpty(nextAlarmTime);
        rv.setViewVisibility(R.id.digital_widget_alarm, hasAlarm ? VISIBLE : GONE);
        if (hasAlarm) {
            rv.setTextViewText(R.id.nextAlarm, nextAlarmTime);
            rv.setContentDescription(R.id.nextAlarm,
                    context.getString(R.string.next_alarm_description, nextAlarmTime));
        }

        if (options == null) {
            options = wm.getAppWidgetOptions(widgetId);
        }

        // Fetch the widget size selected by the user.
        final Resources resources = context.getResources();
        final float density = resources.getDisplayMetrics().density;
        // Some hosts initially send empty size options. Use the default grid footprint until
        // they send real bounds instead of shrinking the clock to a single pixel.
        final int width = options.getInt(portrait ? OPTION_APPWIDGET_MIN_WIDTH
                : OPTION_APPWIDGET_MAX_WIDTH);
        final int height = options.getInt(portrait ? OPTION_APPWIDGET_MAX_HEIGHT
                : OPTION_APPWIDGET_MIN_HEIGHT);
        final int targetWidthPx = round(density * (width > 0 ? width : 110));
        final int targetHeightPx = round(density * (height > 0 ? height : 110));

        final DataModel dm = DataModel.getDataModel();
        final boolean hasCities = dm.getShowHomeClock() || !dm.getSelectedCities().isEmpty();
        final int minListHeightPx =
                resources.getDimensionPixelSize(R.dimen.widget_min_world_city_list_size);
        // Reserve a city row on tall widgets and allow the header to fill smaller ones.
        final int reserved = hasCities && height >= 200 ? minListHeightPx : 0;
        final int headerHeight = sizeHeader(context, rv, targetWidthPx, targetHeightPx - reserved,
                dateFormat, nextAlarmTime);
        if (!hasCities || targetHeightPx - headerHeight < minListHeightPx) {
            rv.setViewVisibility(R.id.world_city_list, GONE);
        } else {
            // Set an adapter on the world city list. That adapter connects to a Service via intent.
            final Intent intent = new Intent(context, DigitalAppWidgetCityService.class);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            intent.setData(Uri.parse(intent.toUri(Intent.URI_INTENT_SCHEME)));
            rv.setRemoteAdapter(R.id.world_city_list, intent);
            rv.setViewVisibility(R.id.world_city_list, VISIBLE);

            // Tapping on the widget opens the city selection activity (if not on the lock screen).
            if (Utils.isWidgetClickable(wm, widgetId)) {
                final Intent selectCity = new Intent(context, CitySelectionActivity.class);
                // List item clicks require a fill-in intent, unlike the header.
                final int flags = android.os.Build.VERSION.SDK_INT >= 31
                        ? PendingIntent.FLAG_MUTABLE : 0;
                final PendingIntent pi = PendingIntent.getActivity(context, widgetId, selectCity,
                        flags | FLAG_UPDATE_CURRENT);
                rv.setPendingIntentTemplate(R.id.world_city_list, pi);
            }
        }

        return rv;
    }

    /** Measure the same header used by RemoteViews, including its padding and alarm icon. */
    static int sizeHeader(Context context, RemoteViews rv, int width, int height,
            CharSequence dateFormat, String nextAlarmTime) {
        final Resources res = context.getResources();
        final float density = res.getDisplayMetrics().density;
        @SuppressLint("InflateParams")
        final View header = LayoutInflater.from(context).inflate(R.layout.digital_widget_sizer, null);
        // Keep the previous one-row resize option usable.
        if (height < 90 * density) {
            final int h = round(8 * density);
            final int v = round(2 * density);
            header.setPadding(h, v, h, v);
        }
        rv.setViewPadding(R.id.digital_widget_header, header.getPaddingLeft(),
                header.getPaddingTop(), header.getPaddingRight(), header.getPaddingBottom());

        final TextClock date = header.findViewById(R.id.date);
        date.setFormat12Hour(dateFormat);
        date.setFormat24Hour(dateFormat);
        final TextClock clock = header.findViewById(R.id.clock);
        clock.setText(getLongestTimeString(clock));
        final TextView alarm = header.findViewById(R.id.nextAlarm);
        if (!TextUtils.isEmpty(nextAlarmTime)) {
            alarm.setText(nextAlarmTime);
            header.findViewById(R.id.digital_widget_alarm).setVisibility(VISIBLE);
        }

        int low = 1;
        int high = res.getDimensionPixelSize(R.dimen.widget_max_clock_font_size);
        final int labelMax = res.getDimensionPixelSize(R.dimen.digital_widget_label_max);
        final int spec = View.MeasureSpec.makeMeasureSpec(0, UNSPECIFIED);
        int bestClockSize = 1;
        int bestLabelSize = 1;
        int bestHeight = height;
        while (low <= high) {
            final int size = (low + high) / 2;
            final int labelSize = max(1, min(labelMax, round(size / 3f)));
            clock.setTextSize(COMPLEX_UNIT_PX, size);
            date.setTextSize(COMPLEX_UNIT_PX, labelSize);
            alarm.setTextSize(COMPLEX_UNIT_PX, labelSize);
            header.measure(spec, spec);
            if (header.getMeasuredWidth() <= width && header.getMeasuredHeight() <= height) {
                bestClockSize = size;
                bestLabelSize = labelSize;
                bestHeight = header.getMeasuredHeight();
                low = size + 1;
            } else {
                high = size - 1;
            }
        }

        rv.setTextViewTextSize(R.id.clock, COMPLEX_UNIT_PX, bestClockSize);
        rv.setTextViewTextSize(R.id.date, COMPLEX_UNIT_PX, bestLabelSize);
        rv.setTextViewTextSize(R.id.nextAlarm, COMPLEX_UNIT_PX, bestLabelSize);
        return bestHeight;
    }

    /**
     * Remove the existing day-change callback if it is not needed (no selected cities exist).
     * Add the day-change callback if it is needed (selected cities exist).
     */
    private void updateDayChangeCallback(Context context) {
        final DataModel dm = DataModel.getDataModel();
        final List<City> selectedCities = dm.getSelectedCities();
        final boolean showHomeClock = dm.getShowHomeClock();
        if (selectedCities.isEmpty() && !showHomeClock) {
            // Remove the existing day-change callback.
            removeDayChangeCallback(context);
            return;
        }

        // Look up the time at which the next day change occurs across all timezones.
        final Set<TimeZone> zones = new ArraySet<>(selectedCities.size() + 2);
        zones.add(TimeZone.getDefault());
        if (showHomeClock) {
            zones.add(dm.getHomeCity().getTimeZone());
        }
        for (City city : selectedCities) {
            zones.add(city.getTimeZone());
        }
        final Date nextDay = Utils.getNextDay(new Date(), zones);

        // Schedule the next day-change callback; at least one city is displayed.
        final PendingIntent pi =
                PendingIntent.getBroadcast(context, 0, DAY_CHANGE_INTENT, FLAG_UPDATE_CURRENT);
        getAlarmManager(context).setExact(AlarmManager.RTC, nextDay.getTime(), pi);
    }

    /**
     * Remove the existing day-change callback.
     */
    private void removeDayChangeCallback(Context context) {
        final PendingIntent pi =
                PendingIntent.getBroadcast(context, 0, DAY_CHANGE_INTENT, FLAG_NO_CREATE);
        if (pi != null) {
            getAlarmManager(context).cancel(pi);
            pi.cancel();
        }
    }

    private static AlarmManager getAlarmManager(Context context) {
        return (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    /**
     * @return "11:59" or "23:59" in the current locale
     */
    private static CharSequence getLongestTimeString(TextClock clock) {
        final CharSequence format = clock.is24HourModeEnabled()
                ? clock.getFormat24Hour()
                : clock.getFormat12Hour();
        final Calendar longestPMTime = Calendar.getInstance();
        longestPMTime.set(0, 0, 0, 23, 59);
        return DateFormat.format(format, longestPMTime);
    }

    /**
     * @return the locale-specific date pattern
     */
    private static String getDateFormat(Context context) {
        final Locale locale = Locale.getDefault();
        final String skeleton = context.getString(R.string.abbrev_wday_month_day_no_year);
        return DateFormat.getBestDateTimePattern(locale, skeleton);
    }
}
