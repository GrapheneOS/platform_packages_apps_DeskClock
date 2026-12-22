/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.deskclock.timer;

import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.widget.Button;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

/** Keep each symbol scoped to its label, including on the action buttons shared across tabs. */
final class TimerActionIcon {
    private TimerActionIcon() {}

    static void set(Button button, @DrawableRes int iconId, @StringRes int labelId) {
        final CharSequence label = button.getResources().getText(labelId);
        final Drawable icon = button.getContext().getDrawable(iconId).mutate();
        icon.setTint(button.getCurrentTextColor());
        icon.setBounds(0, 0, icon.getIntrinsicWidth(), icon.getIntrinsicHeight());
        final SpannableString text = new SpannableString(label);
        text.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_CENTER), 0, text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        button.setText(text);
        button.setContentDescription(label);
    }
}
