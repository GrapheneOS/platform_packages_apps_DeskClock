/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.deskclock.widget.toast;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.snackbar.Snackbar;

import java.lang.ref.WeakReference;

/**
 * Manages visibility of Snackbar and allow preemptive dismiss of current displayed Snackbar.
 */
public final class SnackbarManager {

    private static WeakReference<Snackbar> sSnackbar = null;

    private SnackbarManager() {}

    public static void show(Snackbar snackbar) {
        applyDeskClockAppearance(snackbar);
        sSnackbar = new WeakReference<>(snackbar);
        snackbar.show();
    }

    public static void dismiss() {
        final Snackbar snackbar = sSnackbar == null ? null : sSnackbar.get();
        if (snackbar != null) {
            snackbar.dismiss();
            sSnackbar = null;
        }
    }

    /** Apply the same themed appearance to every in-app Snackbar. */
    private static void applyDeskClockAppearance(Snackbar snackbar) {
        final View view = snackbar.getView();
        final Context context = view.getContext();
        final int surface = ThemeUtils.resolveColor(context, R.attr.colorSurfaceContainerHighest);
        final int foreground = ThemeUtils.resolveColor(context, R.attr.colorOnSurface);
        final int action = ThemeUtils.resolveColor(context, R.attr.colorPrimary);
        final float radius = 20f * context.getResources().getDisplayMetrics().density;

        // Preserve the library's existing shape drawable when possible.
        final Drawable background = view.getBackground();
        final MaterialShapeDrawable shape;
        if (background instanceof MaterialShapeDrawable) {
            shape = (MaterialShapeDrawable) background.mutate();
            shape.setShapeAppearanceModel(shape.getShapeAppearanceModel().toBuilder()
                    .setAllCornerSizes(radius).build());
        } else {
            shape = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
                    .setAllCornerSizes(radius).build());
            view.setBackground(shape);
        }
        shape.setFillColor(ColorStateList.valueOf(surface));
        snackbar.setBackgroundTint(surface);
        snackbar.setTextColor(foreground);
        snackbar.setActionTextColor(action);
    }
}