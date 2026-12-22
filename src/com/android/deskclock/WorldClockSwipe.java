// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;

import com.android.deskclock.data.City;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.widget.toast.SnackbarManager;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

/** Swipe a saved clock in either direction. The main clock and automatic home row are protected. */
final class WorldClockSwipe extends ItemTouchHelper.SimpleCallback {
    private static final float THRESHOLD = 0.45f;

    private final RecyclerView mList;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable mTrash;
    private final int mRest, mOnRest, mReady, mOnReady;
    private final float mDensity;
    private boolean mCancelled;
    private String mStartId;

    WorldClockSwipe(RecyclerView list) {
        super(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
        mList = list;
        final Context context = list.getContext();
        mDensity = context.getResources().getDisplayMetrics().density;
        mTrash = context.getDrawable(R.drawable.ic_delete_small).mutate();
        mRest = ThemeUtils.resolveColor(context, R.attr.colorErrorContainer);
        mOnRest = ThemeUtils.resolveColor(context, R.attr.colorOnErrorContainer);
        mReady = ThemeUtils.resolveColor(context, R.attr.colorError);
        mOnReady = ThemeUtils.resolveColor(context, R.attr.colorOnError);
    }

    static void bind(View row, City city) {
        final boolean saved = city.getId() != null;
        row.setTag(R.id.swipe_city, saved ? city : null);
        row.setScreenReaderFocusable(saved);
        if (saved) {
            ViewCompat.replaceAccessibilityAction(row, AccessibilityActionCompat.ACTION_DISMISS,
                    row.getContext().getString(R.string.delete), (view, args) -> remove(view));
        } else {
            ViewCompat.removeAccessibilityAction(row, AccessibilityActionCompat.ACTION_DISMISS.getId());
        }
    }

    void track(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mCancelled = false;
                final View row = mList.findChildViewUnder(event.getX(), event.getY());
                final City start = row == null ? null : (City) row.getTag(R.id.swipe_city);
                mStartId = start == null ? null : start.getId();
                if (mStartId != null) {
                    // Keep the parent ViewPager off saved cards. RecyclerView still scrolls
                    // vertically, and horizontal gestures elsewhere still change tabs.
                    mList.getParent().requestDisallowInterceptTouchEvent(true);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                mCancelled = true;
                break;
        }
    }

    @Override
    public int getSwipeDirs(RecyclerView list, ViewHolder holder) {
        final City city = (City) holder.itemView.getTag(R.id.swipe_city);
        return !mCancelled && mStartId != null && city != null && mStartId.equals(city.getId())
                ? super.getSwipeDirs(list, holder) : 0;
    }

    @Override
    public float getSwipeThreshold(ViewHolder holder) {
        // ItemTouchHelper measures against the list, which includes the side insets.
        return THRESHOLD * holder.itemView.getWidth() / Math.max(1, mList.getWidth());
    }

    @Override
    public float getSwipeEscapeVelocity(float defaultValue) {
        // Distance is the only commit condition. A fast, short flick must snap back.
        return Float.MAX_VALUE;
    }

    @Override
    public boolean onMove(RecyclerView list, ViewHolder from, ViewHolder to) {
        return false;
    }

    @Override
    public void onChildDraw(Canvas canvas, RecyclerView list, ViewHolder holder, float dx,
            float dy, int state, boolean active) {
        final View row = holder.itemView;
        final float reveal = Math.min(Math.abs(dx), row.getWidth()) - 2 * mDensity;
        if (state == ItemTouchHelper.ACTION_STATE_SWIPE && reveal > 0) {
            final boolean ready = !mCancelled && Math.abs(dx) > THRESHOLD * row.getWidth();
            final float left = dx > 0 ? row.getLeft() : row.getRight() - reveal;
            final float radius = Math.min(22 * mDensity, reveal / 2);
            mPaint.setColor(ready ? mReady : mRest);
            canvas.drawRoundRect(left, row.getTop(), left + reveal, row.getBottom(),
                    radius, radius, mPaint);
            final int half = Math.round(Math.min(12 * mDensity, reveal / 3));
            final float inset = Math.min(36 * mDensity, reveal / 2);
            final int x = Math.round(dx > 0 ? left + inset : left + reveal - inset);
            final int y = row.getTop() + row.getHeight() / 2;
            mTrash.setBounds(x - half, y - half, x + half, y + half);
            mTrash.setTint(ready ? mOnReady : mOnRest);
            mTrash.draw(canvas);
        }
        super.onChildDraw(canvas, list, holder, dx, dy, state, active);
    }

    @Override
    public void onSelectedChanged(ViewHolder holder, int state) {
        if (holder != null && state == ItemTouchHelper.ACTION_STATE_SWIPE) {
            holder.itemView.setTag(R.id.swipe_target, mStartId);
        }
        super.onSelectedChanged(holder, state);
    }

    @Override
    public void clearView(RecyclerView list, ViewHolder holder) {
        holder.itemView.setTag(R.id.swipe_target, null);
        super.clearView(list, holder);
    }

    @Override
    public void onSwiped(ViewHolder holder, int direction) {
        // The callback runs after the exit animation. A refresh may have recycled the row.
        final View row = holder.itemView;
        final City bound = (City) row.getTag(R.id.swipe_city);
        final String target = (String) row.getTag(R.id.swipe_target);
        row.setTag(R.id.swipe_target, null);
        if (target == null || bound == null || !target.equals(bound.getId()) || !remove(row)) {
            clearView(mList, holder);
        }
    }

    private static boolean remove(View row) {
        final City bound = (City) row.getTag(R.id.swipe_city);
        if (bound == null || bound.getId() == null || !row.isAttachedToWindow()) {
            return false;
        }
        final DataModel model = DataModel.getDataModel();
        // Use the bound ID, never a position that could refer to a different city after a refresh.
        final List<City> cities = new ArrayList<>(model.getSelectedCities());
        final int index = indexOf(cities, bound.getId());
        if (index < 0) {
            return false;
        }
        final City removed = cities.remove(index);
        // Find the snackbar parent before removing the last landscape row hides the list.
        final Snackbar undo = Snackbar.make(row,
                row.getContext().getString(R.string.world_city_removed, removed.getName()),
                Snackbar.LENGTH_LONG).setAction(R.string.alarm_undo, v -> {
                    final List<City> current = new ArrayList<>(model.getSelectedCities());
                    if (indexOf(current, removed.getId()) < 0) {
                        current.add(Math.min(index, current.size()), removed);
                        model.setSelectedCities(current);
                    }
                });
        model.setSelectedCities(cities);
        SnackbarManager.show(undo);
        return true;
    }

    private static int indexOf(List<City> cities, String id) {
        for (int i = 0; i < cities.size(); i++) {
            if (id.equals(cities.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }
}
