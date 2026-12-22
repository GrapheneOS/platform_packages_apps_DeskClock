/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.deskclock.timer;

import android.content.Context;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.uidata.UiDataModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;

/**
 * A duration wheel built from ordinary recycled text views. Only the presentation changes as the
 * list scrolls; the selected value is an integer and is owned by the timer setup view.
 */
public final class TimerWheelView extends FrameLayout {
    // A bounded repeating adapter gives the minute and second wheels room to wrap. The wheel
    // returns to a middle cycle when it reaches either end, without changing the selected value.
    private static final int WRAP_CYCLES = 201;

    private final RecyclerView mRecycler;
    private final LinearLayoutManager mLayout;
    private final LinearSnapHelper mSnapHelper;
    private final int mRowHeight;
    private final float mTextSize;
    private final int mTextColor;

    private int mMax;
    private int mValue;
    private int mPosition;
    private int mPendingPosition = RecyclerView.NO_POSITION;
    private boolean mWrap;
    private String[] mValues;
    private String[] mDescriptions;
    private CharSequence mLabel;
    private Locale mLocale;
    private Runnable mListener;
    private AlertDialog mInputDialog;

    public TimerWheelView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mRowHeight = getResources().getDimensionPixelSize(R.dimen.timer_setup_wheel_row_height);
        mTextSize = getResources().getDimension(R.dimen.timer_setup_wheel_text_size);
        mTextColor = ThemeUtils.resolveColor(context, R.attr.colorOnSurface);

        // Expose the wheel as one adjustable accessibility control, rather than thousands of
        // duplicate recycled rows. The underlying list still handles normal touch scrolling.
        setFocusable(true);
        setClickable(true);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setSaveFromParentEnabled(false);

        mRecycler = new RecyclerView(context);
        mRecycler.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        mRecycler.setFocusable(false);
        mRecycler.setClipToPadding(false);
        mRecycler.setOverScrollMode(OVER_SCROLL_NEVER);
        mRecycler.setVerticalScrollBarEnabled(false);
        mRecycler.setNestedScrollingEnabled(false);
        mRecycler.setItemAnimator(null);
        mRecycler.setHasFixedSize(true);

        mLayout = new LinearLayoutManager(context, RecyclerView.VERTICAL, false);
        mRecycler.setLayoutManager(mLayout);
        mSnapHelper = new LinearSnapHelper() {
            @Override
            public View findSnapView(RecyclerView.LayoutManager layoutManager) {
                // A model-driven jump owns the next layout; don't start a competing snap fling.
                return mPendingPosition == RecyclerView.NO_POSITION
                        ? super.findSnapView(layoutManager) : null;
            }
        };
        mSnapHelper.attachToRecyclerView(mRecycler);

        mRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                updateSelectionAndTransforms();
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE
                        && mPendingPosition == RecyclerView.NO_POSITION && mValues != null) {
                    updateSelectionAndTransforms();
                    if (mPendingPosition != RecyclerView.NO_POSITION) {
                        return;
                    }
                    final View center = mLayout.findViewByPosition(mPosition);
                    if (center != null && Math.abs(distanceFromCenter(center)) <= 1) {
                        if (mWrap && (mPosition < mValues.length * 2
                                || mPosition >= itemCount() - mValues.length * 2)) {
                            alignToPosition(middlePosition(mValue));
                        }
                        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
                    }
                }
            }
        });
        addView(mRecycler, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void configure(int max, boolean wrap, CharSequence label, int pluralRes, Locale locale) {
        mMax = max;
        mWrap = wrap;
        mLabel = label;
        mLocale = locale;
        mValues = new String[max + 1];
        mDescriptions = new String[max + 1];
        final UiDataModel uidm = UiDataModel.getUiDataModel();
        for (int value = 0; value <= max; value++) {
            mValues[value] = uidm.getFormattedNumber(value, 2);
            mDescriptions[value] = getResources().getQuantityString(
                    pluralRes, value, uidm.getFormattedNumber(value, 1));
        }

        mValue = 0;
        mPosition = middlePosition(0);
        mPendingPosition = mPosition;
        mRecycler.setAdapter(new WheelAdapter());
        alignToPosition(mPosition);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // In short windows the neighbors may be clipped, but the selected row retains its
        // text size and alignment. Use the same row dimension as the shared selection band.
        final int height = resolveSize(mRowHeight * 3, heightMeasureSpec);
        final int space = Math.max(0, height - mRowHeight);
        final int top = space / 2;
        final int bottom = space - top;
        if (mRecycler.getPaddingTop() != top || mRecycler.getPaddingBottom() != bottom) {
            mRecycler.setPadding(0, top, 0, bottom);
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (mPendingPosition != RecyclerView.NO_POSITION
                && mLayout.findViewByPosition(mPendingPosition) != null) {
            final View target = mLayout.findViewByPosition(mPendingPosition);
            final int offset = Math.round(distanceFromCenter(target));
            if (Math.abs(offset) > 1) {
                mRecycler.scrollBy(0, offset);
            }
            mPendingPosition = RecyclerView.NO_POSITION;
        }
        updateSelectionAndTransforms();
    }

    private int itemCount() {
        return mWrap ? mValues.length * WRAP_CYCLES : mValues.length;
    }

    private int middlePosition(int value) {
        return mWrap ? (WRAP_CYCLES / 2) * mValues.length + value : value;
    }

    private int positionForValue(int value) {
        if (!mWrap) {
            return value;
        }
        final int length = mValues.length;
        int position = mPosition - mPosition % length + value;
        if (position - mPosition > length / 2) {
            position -= length;
        } else if (mPosition - position > length / 2) {
            position += length;
        }
        return position >= 0 && position < itemCount() ? position : middlePosition(value);
    }

    private void alignToPosition(int position) {
        mPosition = position;
        mPendingPosition = position;
        mRecycler.stopScroll();
        mLayout.scrollToPositionWithOffset(position, 0);
    }

    public int getValue() {
        return mValue;
    }

    public void setValue(int value) {
        final int bounded = Math.max(0, Math.min(value, mMax));
        if (bounded == mValue) {
            return;
        }
        mValue = bounded;
        alignToPosition(positionForValue(bounded));
    }

    public void setOnValueChangedListener(Runnable listener) {
        mListener = listener;
    }

    public void settleSelection() {
        if (mValues == null) {
            return;
        }
        if (mPendingPosition != RecyclerView.NO_POSITION) {
            return;
        }
        updateSelectionAndTransforms();
        if (mPendingPosition != RecyclerView.NO_POSITION) {
            return;
        }
        final View center = mLayout.findViewByPosition(mPosition);
        if (mRecycler.getScrollState() != RecyclerView.SCROLL_STATE_IDLE
                || center == null || Math.abs(distanceFromCenter(center)) > 1) {
            alignToPosition(mPosition);
        }
    }

    private float distanceFromCenter(View row) {
        final float center = (mRecycler.getPaddingTop()
                + mRecycler.getHeight() - mRecycler.getPaddingBottom()) / 2f;
        return (row.getTop() + row.getBottom()) / 2f - center;
    }

    private void updateSelectionAndTransforms() {
        if (mValues == null || mRecycler.getHeight() == 0) {
            return;
        }
        int nearest = RecyclerView.NO_POSITION;
        float nearestDistance = Float.MAX_VALUE;
        for (int i = 0; i < mRecycler.getChildCount(); i++) {
            final FrameLayout row = (FrameLayout) mRecycler.getChildAt(i);
            final TextView number = (TextView) row.getChildAt(0);
            final float distance = distanceFromCenter(row);
            final float relative = distance / mRowHeight;
            final float edge = Math.min(1f, Math.abs(relative));
            // Transform the label, not the row: snapping, touch targets and layout stay unchanged.
            number.setScaleX(1f - 0.20f * edge);
            number.setScaleY(1f - 0.26f * edge);
            number.setRotationX(-22f * Math.max(-1f, Math.min(1f, relative)));
            number.setAlpha(1f - 0.54f * edge);

            final int position = mRecycler.getChildAdapterPosition(row);
            if (position != RecyclerView.NO_POSITION && Math.abs(distance) < nearestDistance) {
                nearest = position;
                nearestDistance = Math.abs(distance);
            }
        }

        if (mPendingPosition == RecyclerView.NO_POSITION && nearest != RecyclerView.NO_POSITION) {
            mPosition = nearest;
            final int value = nearest % mValues.length;
            if (value != mValue) {
                mValue = value;
                if (mListener != null) {
                    mListener.run();
                }
            }
        }
    }

    private boolean step(int delta) {
        if (mValues == null || !isEnabled()) {
            return false;
        }
        final int next = mWrap ? Math.floorMod(mValue + delta, mValues.length)
                : Math.max(0, Math.min(mValue + delta, mMax));
        if (next == mValue) {
            return false;
        }
        selectFromUser(next);
        return true;
    }

    private void selectFromUser(int value) {
        final int previous = mValue;
        setValue(value);
        if (previous != mValue && mListener != null) {
            mListener.run();
        }
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (mRecycler != null) {
            mRecycler.setEnabled(enabled);
            if (!enabled) {
                settleSelection();
                if (mInputDialog != null) {
                    mInputDialog.dismiss();
                }
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return isEnabled() && super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isEnabled()) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    return step(-1) || super.onKeyDown(keyCode, event);
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    return step(1) || super.onKeyDown(keyCode, event);
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    return performClick();
                default:
                    final int digit = event.getUnicodeChar();
                    if (Character.isDigit(digit)) {
                        showInputDialog(new String(Character.toChars(digit)));
                        return true;
                    }
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (!isEnabled() || mValues == null) {
            return false;
        }
        showInputDialog(null);
        return true;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(NumberPicker.class.getName());
        if (mValues == null) {
            return;
        }
        info.setContentDescription(mDescriptions[mValue]);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, mMax, mValue));
        info.setScrollable(isEnabled());
        if (isEnabled()) {
            if (mWrap || mValue < mMax) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            }
            if (mWrap || mValue > 0) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            }
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (isEnabled() && mValues != null) {
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.getId()) {
                return step(1);
            }
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.getId()) {
                return step(-1);
            }
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()
                    && arguments != null
                    && arguments.containsKey(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)) {
                final float value = arguments.getFloat(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE);
                if (!Float.isNaN(value) && !Float.isInfinite(value)) {
                    selectFromUser(Math.round(value));
                    return true;
                }
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        event.setClassName(NumberPicker.class.getName());
        if (mValues != null) {
            event.setContentDescription(mDescriptions[mValue]);
            event.setItemCount(mValues.length);
            event.setCurrentItemIndex(mValue);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showInputDialog(String firstDigit) {
        if (mValues == null || mInputDialog != null || !isEnabled()) {
            return;
        }
        settleSelection();
        final Context context = getContext();
        final FrameLayout content = new FrameLayout(context);
        content.setPaddingRelative(dp(24), dp(8), dp(24), 0);
        final AppCompatEditText input = new AppCompatEditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setKeyListener(DigitsKeyListener.getInstance(mLocale, false, false));
        input.setFilters(new InputFilter[] {
                new InputFilter.LengthFilter(Integer.toString(mMax).length())
        });
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setContentDescription(mLabel);
        input.setText(firstDigit == null ? mValues[mValue] : firstDigit);
        if (firstDigit == null) {
            input.selectAll();
        } else {
            input.setSelection(input.length());
        }
        content.addView(input, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(mLabel)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        mInputDialog = dialog;
        dialog.setOnDismissListener(ignored -> mInputDialog = null);
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                final int value = parseInput(input.getText());
                if (value < 0 || value > mMax) {
                    input.setError(getResources().getString(R.string.timer_setup_wheel_range,
                            mValues[0], mValues[mMax]));
                    return;
                }
                selectFromUser(value);
                dialog.dismiss();
            });
            input.setOnEditorActionListener((view, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                    return true;
                }
                return false;
            });
            input.requestFocus();
            if (firstDigit == null) {
                input.selectAll();
            }
        });
        input.requestFocus();
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
    }

    private int parseInput(CharSequence text) {
        if (text == null || text.length() == 0) {
            return -1;
        }
        int value = 0;
        for (int offset = 0; offset < text.length();) {
            final int codePoint = Character.codePointAt(text, offset);
            final int digit = Character.digit(codePoint, 10);
            if (digit < 0) {
                return -1;
            }
            value = value * 10 + digit;
            if (value > mMax) {
                return -1;
            }
            offset += Character.charCount(codePoint);
        }
        return value;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mInputDialog != null) {
            mInputDialog.dismiss();
        }
        if (mValues != null) {
            alignToPosition(mPosition);
        } else {
            mRecycler.stopScroll();
        }
        super.onDetachedFromWindow();
    }

    private final class WheelAdapter extends RecyclerView.Adapter<WheelHolder> {
        @NonNull
        @Override
        public WheelHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            final FrameLayout row = new FrameLayout(parent.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, mRowHeight));
            final TextView number = new TextView(parent.getContext());
            number.setGravity(Gravity.CENTER);
            number.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mTextSize);
            number.setTextColor(mTextColor);
            number.setSingleLine(true);
            number.setCameraDistance(dp(1200));
            row.addView(number, new FrameLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            row.setFocusable(false);
            final WheelHolder holder = new WheelHolder(row, number);
            row.setOnClickListener(view -> {
                if (!isEnabled()) {
                    return;
                }
                final int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                if (Math.abs(distanceFromCenter(row)) <= mRowHeight / 2f) {
                    performClick();
                } else {
                    mRecycler.smoothScrollBy(0, Math.round(distanceFromCenter(row)));
                }
            });
            row.setFocusable(false);
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull WheelHolder holder, int position) {
            holder.number.setText(mValues[position % mValues.length]);
        }

        @Override
        public int getItemCount() {
            return itemCount();
        }
    }

    private static final class WheelHolder extends RecyclerView.ViewHolder {
        private final TextView number;

        WheelHolder(View row, TextView number) {
            super(row);
            this.number = number;
        }
    }
}
