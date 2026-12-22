// SPDX-License-Identifier: Apache-2.0
package com.android.alarmclock;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.DisplayMetrics;
import android.widget.RemoteViews;

import androidx.annotation.RequiresApi;

import com.android.deskclock.R;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DecimalStyle;
import java.util.Locale;

/** A single native second hand. The host rotates the date and dot together. */
@RequiresApi(Build.VERSION_CODES.S)
final class ScallopSeconds {
    private static final float CENTER = 80f;
    // The rounded minute cap ends at 47.5. The narrowest point of the face is at 70.
    private static final float TRACK = 58.75f;
    private static final float DOT_RADIUS = 9.5f;
    private static final float DATE_SIZE = 17f;
    private static final float SWEEP = 116f;

    private ScallopSeconds() {}

    static void bind(Context context, RemoteViews views) {
        final Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        final String label = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE d", locale)
                .withDecimalStyle(DecimalStyle.of(locale)));
        views.setIcon(R.id.analog_appwidget, "setSecondHand",
                hand(label, locale, 0xff1d2c25, 0xff387672),
                hand(label, locale, 0xffe3f0e4, 0xff87d4cc));
    }

    private static Icon hand(String label, Locale locale, int textColor, int dotColor) {
        // The dial and the two vector hands are 320dp with a 160-unit viewport.
        // Render at hdpi regardless of screen density so all widgets have bounded bitmap cost.
        final Bitmap bitmap = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888);
        bitmap.setDensity(DisplayMetrics.DENSITY_HIGH);
        final Canvas canvas = new Canvas(bitmap);
        canvas.scale(3f, 3f);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setColor(dotColor);
        canvas.drawCircle(CENTER, CENTER - TRACK, DOT_RADIUS, paint);

        paint.setTextLocale(locale);
        paint.setColor(textColor);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(DATE_SIZE);

        // Fit the localized label in the same ring as the dot. Reserve a little clearance
        // for curved glyphs and measure the shortest available arc before scaling.
        final Rect ink = new Rect();
        paint.getTextBounds(label, 0, label.length(), ink);
        final float radians = (float) Math.toRadians(SWEEP);
        final float available = (TRACK - DOT_RADIUS) * radians - 4f;
        final float scale = Math.min(1f, Math.min(available / Math.max(1f, paint.measureText(label)),
                (2f * DOT_RADIUS - 1f) / Math.max(1, ink.height())));
        paint.setTextSize(DATE_SIZE * scale);

        // Center the ink opposite the dot even for alphabets with tall accents or descenders.
        final float baseline = TRACK + ink.exactCenterY() * scale;
        final Path arc = new Path();
        arc.addArc(new RectF(CENTER - baseline, CENTER - baseline,
                CENTER + baseline, CENTER + baseline), 90f - SWEEP / 2f, SWEEP);
        final float offset = (baseline * radians - paint.measureText(label)) / 2f;
        canvas.drawTextOnPath(label, arc, offset, 0f, paint);
        return Icon.createWithBitmap(bitmap.asShared());
    }
}
