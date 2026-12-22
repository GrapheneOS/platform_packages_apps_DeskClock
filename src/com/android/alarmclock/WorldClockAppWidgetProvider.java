// SPDX-License-Identifier: Apache-2.0

package com.android.alarmclock;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

import com.android.deskclock.DeskClock;
import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.data.City;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.worldclock.CitySelectionActivity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/** Up to three clocks. The launcher updates both the time and weekday in each city's zone. */
public final class WorldClockAppWidgetProvider extends WidgetSurface.Provider {
    private static final int[] CARDS = {
            R.id.world_first_card, R.id.world_second_card, R.id.world_third_card
    };
    private static final int DAY_START = 6;
    private static final int NIGHT_START = 18;

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent.getAction();
        if (DataModel.ACTION_WORLD_CITIES_CHANGED.equals(action)
                || ClockWidgetRefresh.handles(action)) {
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
            ClockWidgetRefresh.cancel(context, WorldClockAppWidgetProvider.class);
            return;
        }
        final List<City> cities = cities();
        final Instant now = Instant.now();
        for (int id : ids) {
            final RemoteViews views = clocks(context, cities, WidgetSurface.read(context, id), now);
            if (Utils.isWidgetClickable(manager, id)) {
                final Intent clock = new Intent(context, DeskClock.class)
                        .setAction(DeskClock.ACTION_SHOW_CLOCK);
                final PendingIntent open = PendingIntent.getActivity(context, 0, clock,
                        PendingIntent.FLAG_IMMUTABLE);
                for (int card : CARDS) {
                    views.setOnClickPendingIntent(card, open);
                }
                views.setOnClickPendingIntent(R.id.world_choose_city, PendingIntent.getActivity(
                        context, 0, new Intent(context, CitySelectionActivity.class),
                        PendingIntent.FLAG_IMMUTABLE));
            }
            manager.updateAppWidget(id, views);
        }
        // A configuration change may update just one ID. All solid widgets share a single alarm.
        if (hasSolidWidget(context, manager)) {
            ClockWidgetRefresh.schedule(context, WorldClockAppWidgetProvider.class,
                    nextBoundary(cities, now));
        } else {
            ClockWidgetRefresh.cancel(context, WorldClockAppWidgetProvider.class);
        }
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        super.onDeleted(context, ids);
        if (!hasSolidWidget(context, AppWidgetManager.getInstance(context))) {
            ClockWidgetRefresh.cancel(context, WorldClockAppWidgetProvider.class);
        }
    }

    @Override
    public void onDisabled(Context context) {
        ClockWidgetRefresh.cancel(context, WorldClockAppWidgetProvider.class);
    }

    private static boolean hasSolidWidget(Context context, AppWidgetManager manager) {
        final ComponentName provider = new ComponentName(context, WorldClockAppWidgetProvider.class);
        for (int id : manager.getAppWidgetIds(provider)) {
            if (WidgetSurface.read(context, id) == WidgetSurface.SOLID) {
                return true;
            }
        }
        return false;
    }

    private static int visibleCount(List<City> cities) {
        // With no saved cities the first card shows local time.
        return Math.max(1, Math.min(CARDS.length, cities.size()));
    }

    private static ZonedDateTime localTime(List<City> cities, int index, Instant now) {
        final TimeZone zone = cities.isEmpty() ? TimeZone.getDefault()
                : cities.get(index).getTimeZone();
        return now.atZone(zone.toZoneId());
    }

    private static boolean isNight(int hour) {
        return hour < DAY_START || hour >= NIGHT_START;
    }

    private static Instant nextBoundary(List<City> cities, Instant now) {
        Instant earliest = Instant.MAX;
        for (int i = 0; i < visibleCount(cities); i++) {
            final ZonedDateTime local = localTime(cities, i, now);
            final int hour = local.getHour();
            // Resolve tomorrow's local time in the city's zone, including daylight saving changes.
            final LocalDate date = hour >= NIGHT_START
                    ? local.toLocalDate().plusDays(1) : local.toLocalDate();
            final Instant boundary = date.atTime(isNight(hour) ? DAY_START : NIGHT_START, 0)
                    .atZone(local.getZone()).toInstant();
            if (boundary.isBefore(earliest)) {
                earliest = boundary;
            }
        }
        return earliest;
    }

    private static List<City> cities() {
        final DataModel model = DataModel.getDataModel();
        final List<City> cities = new ArrayList<>();
        if (model.getShowHomeClock()) {
            cities.add(model.getHomeCity());
        }
        cities.addAll(model.getSelectedCities());
        return cities;
    }

    /** The same visible cities as the home screen, without any tap actions. */
    static RemoteViews preview(Context context, int mode) {
        return clocks(context, cities(), mode, Instant.now());
    }

    private static RemoteViews clocks(Context context, List<City> cities, int mode, Instant now) {
        final RemoteViews views = WidgetSurface.views(context, R.layout.world_appwidget, mode);
        final int count = cities.size();
        bind(views, R.id.world_first_name, R.id.world_first_time, R.id.world_first_date,
                count == 0 ? context.getString(R.string.world_widget_local) : cities.get(0).getName(),
                count == 0 ? TimeZone.getDefault() : cities.get(0).getTimeZone());
        if (count >= 2) {
            final City city = cities.get(1);
            bind(views, R.id.world_second_name, R.id.world_second_time, R.id.world_second_date,
                    city.getName(), city.getTimeZone());
        }
        if (count >= 3) {
            final City city = cities.get(2);
            bind(views, R.id.world_third_name, R.id.world_third_time, R.id.world_third_date,
                    city.getName(), city.getTimeZone());
        }
        views.setViewVisibility(R.id.world_second_card, count < 2 ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.world_third_card, count < 3 ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.world_choose_city, count < 2 ? View.VISIBLE : View.GONE);
        if (mode == WidgetSurface.SOLID) {
            for (int i = 0; i < visibleCount(cities); i++) {
                final boolean night = isNight(localTime(cities, i, now).getHour());
                views.setInt(CARDS[i], "setBackgroundResource",
                        night ? R.drawable.world_widget_card_night : R.drawable.world_widget_card);
            }
        }
        return views;
    }

    private static void bind(RemoteViews views, int nameId, int timeId, int dateId,
            String name, TimeZone zone) {
        views.setTextViewText(nameId, name);
        // The second TextClock displays the localized day period alongside the weekday.
        views.setCharSequence(timeId, "setFormat12Hour", Utils.get12ModeFormat(0f, false));
        views.setCharSequence(timeId, "setFormat24Hour", Utils.get24ModeFormat(false));
        views.setString(timeId, "setTimeZone", zone.getID());
        views.setString(dateId, "setTimeZone", zone.getID());
    }
}
