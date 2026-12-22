// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;

import com.android.deskclock.R;

/** Per-instance background choice shared by the three text clocks. */
final class WidgetSurface {
    static final int SOLID = 0;
    static final int TRANSPARENT = 1;
    private static final int LEGACY_DARK_TEXT = 2;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("clock_widget_backgrounds", Context.MODE_PRIVATE);
    }

    private static String key(int id) {
        return "widget_" + id;
    }

    static int read(Context context, int id) {
        int mode = prefs(context).getInt(key(id), SOLID);
        // Both old foreground choices represented transparent widgets.
        return mode == TRANSPARENT || mode == LEGACY_DARK_TEXT ? TRANSPARENT : SOLID;
    }

    static void save(Context context, int id, int mode) {
        prefs(context).edit().putInt(key(id), mode).apply();
    }

    /** The system assigns widget IDs across all providers in this user profile. */
    abstract static class Provider extends AppWidgetProvider {
        @Override
        public void onDeleted(Context context, int[] ids) {
            final SharedPreferences.Editor editor = prefs(context).edit();
            for (int id : ids) {
                editor.remove(key(id));
            }
            editor.apply();
        }

        @Override
        public void onRestored(Context context, int[] oldIds, int[] newIds) {
            if (oldIds.length != newIds.length) {
                return;
            }
            final SharedPreferences.Editor editor = prefs(context).edit();
            for (int id : oldIds) {
                editor.remove(key(id));
            }
            // Read the unmodified preferences in case old and new IDs overlap.
            for (int i = 0; i < newIds.length; i++) {
                editor.putInt(key(newIds[i]), read(context, oldIds[i]));
            }
            editor.apply();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                final Bundle options = new Bundle();
                options.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true);
                final AppWidgetManager manager = AppWidgetManager.getInstance(context);
                for (int id : newIds) {
                    manager.updateAppWidgetOptions(id, options);
                }
            }
        }
    }

    /**
     * Transparent widgets provide both palettes. The host chooses when inflating the
     * views, so the widget never needs access to the wallpaper. Keep colors in XML:
     * a RemoteViews color action would overwrite the host's choice in both layouts.
     */
    static RemoteViews views(Context context, int layout, int mode) {
        final String pkg = context.getPackageName();
        if (mode == SOLID) {
            return new RemoteViews(pkg, layout);
        }

        final RemoteViews views;
        if (layout == R.layout.digital_widget) {
            views = transparent(pkg, R.layout.digital_widget_on_dark,
                    R.layout.digital_widget_on_light, R.id.digital_widget);
        } else if (layout == R.layout.stacked_appwidget) {
            views = transparent(pkg, R.layout.stacked_appwidget_on_dark,
                    R.layout.stacked_appwidget_on_light, R.id.stacked_widget);
        } else if (layout == R.layout.world_appwidget) {
            views = transparent(pkg, R.layout.world_appwidget_on_dark,
                    R.layout.world_appwidget_on_light, R.id.world_first_card,
                    R.id.world_second_card, R.id.world_third_card, R.id.world_choose_city);
        } else if (layout == R.layout.world_clock_remote_list_item) {
            views = transparent(pkg, R.layout.world_clock_remote_list_item_on_dark,
                    R.layout.world_clock_remote_list_item_on_light);
        } else {
            throw new IllegalArgumentException("Unknown clock widget layout " + layout);
        }
        return views;
    }

    private static RemoteViews transparent(String pkg, int onDark, int onLight, int... surfaces) {
        final RemoteViews views = new RemoteViews(pkg, onDark);
        views.setLightBackgroundLayoutId(onLight);
        for (int id : surfaces) {
            views.setInt(id, "setBackgroundResource", 0);
        }
        return views;
    }

    private WidgetSurface() {}
}
