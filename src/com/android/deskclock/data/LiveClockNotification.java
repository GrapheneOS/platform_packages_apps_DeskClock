// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.data;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.DrawableRes;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.android.deskclock.R;

import java.time.Duration;
import java.time.Instant;

/** Keep the glyph and the direction of the live counter together across all clock states. */
enum LiveClockNotification {
    // The same static vector used by both resting states of the Timer tab.
    TIMER(R.drawable.ic_timer_glass_rest),
    STOPWATCH(R.drawable.ic_notify_stopwatch);

    @DrawableRes private final int mIcon;

    LiveClockNotification(@DrawableRes int icon) {
        mIcon = icon;
    }

    NotificationCompat.Builder newBuilder(Context context, String channelId) {
        final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(mIcon)
                .setColor(ContextCompat.getColor(context, R.color.clock_widget_accent));
        if (Build.VERSION.SDK_INT >= 37) {
            // Android 17 can substitute the launcher icon on a card unless asked otherwise.
            builder.getExtras().putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true);
        }
        return builder;
    }

    /** Returns null to keep the existing custom notification if promotion is unavailable. */
    Notification buildLive(Context context, NotificationCompat.Builder builder, String channelId,
            CharSequence name, CharSequence lap, long elapsedBase) {
        return buildLive(context, builder, channelId, name, lap, elapsedBase, null);
    }

    /** A fixed duration must not be anchored to the current time or inherit a running offset. */
    Notification buildPaused(Context context, NotificationCompat.Builder builder, String channelId,
            CharSequence name, Duration duration) {
        if (Build.VERSION.SDK_INT < 37) {
            return null;
        }
        return buildLive(context, builder, channelId, name, null, 0, duration);
    }

    private Notification buildLive(Context context, NotificationCompat.Builder builder,
            String channelId, CharSequence name, CharSequence lap, long elapsedBase,
            Duration pausedDuration) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            return null;
        }

        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()
                || !manager.canPostPromotedNotifications()) {
            return null;
        }
        final NotificationChannel channel = manager.getNotificationChannel(channelId);
        if (channel == null || channel.getImportance() <= NotificationManager.IMPORTANCE_MIN) {
            return null;
        }

        builder.setOnlyAlertOnce(true).setOngoing(true).setAutoCancel(false);
        builder.getExtras().putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true);
        if (Build.VERSION.SDK_INT >= 37) {
            return buildMetric(context, builder, name, lap, elapsedBase, pausedDuration);
        }

        // Android 16 displays the live count in the standard notification header.
        return builder.setContentTitle(name)
                .setContentText(lap)
                .setShowWhen(true)
                .setWhen(wallTime(elapsedBase))
                .setUsesChronometer(true)
                .setChronometerCountDown(this == TIMER)
                .build();
    }

    private static long wallTime(long elapsedBase) {
        return System.currentTimeMillis() + (elapsedBase - SystemClock.elapsedRealtime());
    }

    @RequiresApi(37)
    private Notification buildMetric(Context context, NotificationCompat.Builder builder,
            CharSequence name, CharSequence lap, long elapsedBase, Duration pausedDuration) {
        final int format = Notification.Metric.TimeDifference.FORMAT_CHRONOMETER;
        final Notification.Metric.TimeDifference time;
        if (pausedDuration != null) {
            time = this == TIMER
                    ? Notification.Metric.TimeDifference.forPausedTimer(pausedDuration, format)
                    : Notification.Metric.TimeDifference.forPausedStopwatch(pausedDuration, format);
        } else if (elapsedBase < 0) {
            // A stopwatch restored after a reboot can predate this boot. Android requires
            // nonnegative elapsed timestamps, so use the equivalent wall-clock instant.
            final Instant zero = Instant.ofEpochMilli(wallTime(elapsedBase));
            time = this == TIMER ? Notification.Metric.TimeDifference.forTimer(zero, format)
                    : Notification.Metric.TimeDifference.forStopwatch(zero, format);
        } else {
            time = this == TIMER ? Notification.Metric.TimeDifference.forTimer(elapsedBase, format)
                    : Notification.Metric.TimeDifference.forStopwatch(elapsedBase, format);
        }

        // With a single metric, Android displays the app name above the label. Keep the
        // complete pause message there. Only move long running names to the title.
        final String fallback = context.getString(this == TIMER
                ? R.string.timer_notification_label : R.string.menu_stopwatch);
        final CharSequence label;
        if (name.toString().isBlank()) {
            label = fallback;
        } else if (pausedDuration == null && name.length() > 10) {
            builder.setContentTitle(name);
            label = fallback;
        } else {
            label = name;
        }
        builder.setShowWhen(false).setSubText(lap);
        final Notification.MetricStyle style = new Notification.MetricStyle()
                .addMetric(new Notification.Metric(time, label))
                // Keep frozen time on the card. Only a running clock needs a status bar count.
                .setCriticalMetric(pausedDuration == null
                        ? 0 : Notification.MetricStyle.METRIC_INDEX_NONE);
        // Keep the action PendingIntents, small icon, channel and promotion request.
        return Notification.Builder.recoverBuilder(context, builder.build()).setStyle(style).build();
    }
}
