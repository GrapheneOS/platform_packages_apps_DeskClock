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

package com.android.deskclock.stopwatch;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.android.deskclock.DeskClockFragment;
import com.android.deskclock.LogUtils;
import com.android.deskclock.R;
import com.android.deskclock.StopwatchTextController;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.Utils;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Lap;
import com.android.deskclock.data.Stopwatch;
import com.android.deskclock.data.StopwatchListener;
import com.android.deskclock.events.Events;
import com.android.deskclock.uidata.TabListener;
import com.android.deskclock.uidata.UiDataModel;
import com.android.deskclock.uidata.UiDataModel.Tab;

import com.google.android.material.button.MaterialButton;

import java.util.List;

import static android.R.attr.state_activated;
import static android.R.attr.state_pressed;
import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static com.android.deskclock.uidata.UiDataModel.Tab.STOPWATCH;

/**
 * Fragment that shows the stopwatch and recorded laps.
 */
public final class StopwatchFragment extends DeskClockFragment {

    /** Keep the screen on when this tab is selected. */
    private final TabListener mTabWatcher = new TabWatcher();

    /** Scheduled to update the stopwatch time and current lap time while stopwatch is running. */
    private final Runnable mTimeUpdateRunnable = new TimeUpdateRunnable();

    /** Updates the user interface in response to stopwatch changes. */
    private final StopwatchListener mStopwatchWatcher = new StopwatchWatcher();

    /** The data source for {@link #mLapsList}. */
    private LapsAdapter mLapsAdapter;

    private StopwatchDial mDial;
    private View mHistory;
    private View mCurrentLap;
    private TextView mLapName;
    private StopwatchTextController mLapTextController;
    private long mLapStart = -1;
    private MaterialButton mPrimary;
    private MaterialButton mSecondary;
    private Button mShare;

    /** Status displayed above the elapsed time. */
    private View mPausedStatus;

    /** Displays the recorded lap times. */
    private RecyclerView mLapsList;

    private LapBackdrop mLapBackdrop;

    /** Displays the current stopwatch time (seconds and above only). */
    private TextView mMainTimeText;

    /** Formats and displays the text in the stopwatch. */
    private StopwatchTextController mStopwatchTextController;

    /** The public no-arg constructor required by all fragments. */
    public StopwatchFragment() {
        super(STOPWATCH);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        mLapsAdapter = new LapsAdapter(getActivity());

        final View v = inflater.inflate(R.layout.stopwatch_container, container, false);
        mLapsList = (RecyclerView) v.findViewById(R.id.laps_list);
        ((SimpleItemAnimator) mLapsList.getItemAnimator()).setSupportsChangeAnimations(false);
        mLapsList.setLayoutManager(new LinearLayoutManager(getActivity()));

        // Only the landscape list can scroll up to the toolbar.
        if (Utils.isLandscape(getActivity())) {
            final ScrollPositionWatcher scrollPositionWatcher = new ScrollPositionWatcher();
            mLapsList.addOnLayoutChangeListener(scrollPositionWatcher);
            mLapsList.addOnScrollListener(scrollPositionWatcher);
        } else {
            setTabScrolledToTop(true);
        }
        mLapsList.setAdapter(mLapsAdapter);
        mLapBackdrop = new LapBackdrop(mLapsList, v.findViewById(R.id.lap_backdrop));
        mHistory = v.findViewById(R.id.stopwatch_history);
        mCurrentLap = v.findViewById(R.id.stopwatch_current_lap);
        mLapName = v.findViewById(R.id.stopwatch_lap_name);
        mDial = v.findViewById(R.id.stopwatch_dial);
        mPausedStatus = v.findViewById(R.id.timing_paused);
        mMainTimeText = v.findViewById(R.id.stopwatch_time_text);
        mStopwatchTextController = new StopwatchTextController(mMainTimeText,
                v.findViewById(R.id.stopwatch_hundredths_text));
        mLapTextController = new StopwatchTextController(v.findViewById(R.id.stopwatch_split_time),
                v.findViewById(R.id.stopwatch_split_fraction));

        mPrimary = v.findViewById(R.id.stopwatch_primary);
        mSecondary = v.findViewById(R.id.stopwatch_secondary);
        mShare = v.findViewById(R.id.stopwatch_share);
        mPrimary.setOnClickListener(button -> toggleStopwatchState());
        v.findViewById(R.id.stopwatch_readout).setOnClickListener(button -> toggleStopwatchState());
        mSecondary.setOnClickListener(button -> {
            if (getStopwatch().isPaused()) {
                doReset();
            } else if (getStopwatch().isRunning() && canRecordMoreLaps()) {
                doAddLap();
            }
        });
        mShare.setOnClickListener(button -> doShare());

        final Context c = mMainTimeText.getContext();
        final int colorAccent = ThemeUtils.resolveColor(c, R.attr.colorPrimary);
        final int textColorPrimary = ThemeUtils.resolveColor(c, R.attr.colorOnSurface);
        final ColorStateList timeTextColor = new ColorStateList(
                new int[][] { { -state_activated, -state_pressed }, {} },
                new int[] { textColorPrimary, colorAccent });
        mMainTimeText.setTextColor(timeTextColor);

        return v;
    }

    @Override
    public void onStart() {
        super.onStart();
        DataModel.getDataModel().addStopwatchListener(mStopwatchWatcher);
        if (isTabSelected()) {
            mLapBackdrop.start();
        }

        final Activity activity = getActivity();
        final Intent intent = activity.getIntent();
        if (intent != null) {
            final String action = intent.getAction();
            if (StopwatchService.ACTION_START_STOPWATCH.equals(action)) {
                DataModel.getDataModel().startStopwatch();
                // Consume the intent
                activity.setIntent(null);
            } else if (StopwatchService.ACTION_PAUSE_STOPWATCH.equals(action)) {
                DataModel.getDataModel().pauseStopwatch();
                // Consume the intent
                activity.setIntent(null);
            }
        }

        // Conservatively assume the data in the adapter has changed while the fragment was paused.
        mLapsAdapter.notifyDataSetChanged();

        // Synchronize the user interface with the data model.
        updateUI();
        if (isTabSelected()) {
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);
        }

        // Start watching for page changes away from this fragment.
        UiDataModel.getUiDataModel().addTabListener(mTabWatcher);
    }

    @Override
    public void onResume() {
        super.onResume();
        mShare.setEnabled(true);
    }

    @Override
    public void onStop() {
        stopUpdatingTime();
        mLapBackdrop.stop();
        DataModel.getDataModel().removeStopwatchListener(mStopwatchWatcher);
        UiDataModel.getUiDataModel().removeTabListener(mTabWatcher);
        releaseWakeLock();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        mLapsList.setAdapter(null);
        mLapBackdrop = null;
        mDial = null;
        mHistory = null;
        mCurrentLap = null;
        mLapName = null;
        mPausedStatus = null;
        mMainTimeText = null;
        mStopwatchTextController = null;
        mLapTextController = null;
        mLapsList = null;
        mLapsAdapter = null;
        mPrimary = null;
        mSecondary = null;
        mShare = null;
        super.onDestroyView();
    }

    @Override
    public void onFabClick(@NonNull ImageView fab) {
        toggleStopwatchState();
    }

    // The stopwatch has a local action row. Leave the shared controls to the other tabs.
    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        fab.setVisibility(INVISIBLE);
    }

    @Override
    public void onMorphFab(@NonNull ImageView fab) {
        onUpdateFab(fab);
    }

    @Override
    public void onUpdateFabButtons(@NonNull Button left, @NonNull Button right) {
        left.setVisibility(INVISIBLE);
        right.setVisibility(INVISIBLE);
    }

    private void updateControls(Stopwatch stopwatch) {
        final boolean running = stopwatch.isRunning();
        final boolean paused = stopwatch.isPaused();
        mPrimary.setText(running ? R.string.sw_pause_button
                : paused ? R.string.sw_resume_button : R.string.sw_start_button);
        mPrimary.setIconResource(running ? R.drawable.ic_play_pause : R.drawable.ic_pause_play);
        mSecondary.setVisibility(stopwatch.isReset() ? GONE : VISIBLE);
        mSecondary.setText(running ? R.string.sw_lap_button : R.string.sw_reset_button);
        if (running) {
            mSecondary.setIconResource(R.drawable.ic_stopwatch_lap_flag);
        } else {
            mSecondary.setIcon(null);
        }
        mSecondary.setEnabled(!running || canRecordMoreLaps());
        mShare.setVisibility(paused ? VISIBLE : GONE);
        mPausedStatus.setVisibility(paused ? VISIBLE : INVISIBLE);
    }

    /**
     * Start the stopwatch.
     */
    private void doStart() {
        Events.sendStopwatchEvent(R.string.action_start, R.string.label_deskclock);
        DataModel.getDataModel().startStopwatch();
    }

    /**
     * Pause the stopwatch.
     */
    private void doPause() {
        Events.sendStopwatchEvent(R.string.action_pause, R.string.label_deskclock);
        DataModel.getDataModel().pauseStopwatch();
    }

    /**
     * Reset the stopwatch.
     */
    private void doReset() {
        Events.sendStopwatchEvent(R.string.action_reset, R.string.label_deskclock);
        DataModel.getDataModel().resetStopwatch();
    }

    /**
     * Send stopwatch time and lap times to an external sharing application.
     */
    private void doShare() {
        if (!getStopwatch().isPaused()) {
            return;
        }
        mShare.setEnabled(false);
        final String[] subjects = getResources().getStringArray(R.array.sw_share_strings);
        final String subject = subjects[(int) (Math.random() * subjects.length)];
        final String text = mLapsAdapter.getShareText();

        @SuppressLint("InlinedApi")
        @SuppressWarnings("deprecation")
        final Intent shareIntent = new Intent(Intent.ACTION_SEND)
                .addFlags(Utils.isLOrLater() ? Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                        : Intent.FLAG_ACTIVITY_CLEAR_WHEN_TASK_RESET)
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, text)
                .setType("text/plain");

        final Context context = getActivity();
        final String title = context.getString(R.string.sw_share_button);
        final Intent shareChooserIntent = Intent.createChooser(shareIntent, title);
        try {
            context.startActivity(shareChooserIntent);
        } catch (ActivityNotFoundException anfe) {
            LogUtils.e("Cannot share lap data because no suitable receiving Activity exists");
            mShare.setEnabled(true);
        }
    }

    /**
     * Record and add a new lap ending now.
     */
    private void doAddLap() {
        Events.sendStopwatchEvent(R.string.action_lap, R.string.label_deskclock);

        DataModel.getDataModel().addLap();
    }

    private void updateLaps() {
        final List<Lap> laps = DataModel.getDataModel().getLaps();
        final boolean hasLaps = !laps.isEmpty() && !getStopwatch().isReset();
        // Lay out the time, fraction and lap state in the same frame, including on reset.
        mHistory.setVisibility(hasLaps ? VISIBLE : GONE);
        mCurrentLap.setVisibility(hasLaps ? VISIBLE : GONE);
        if (hasLaps) {
            mLapStart = laps.get(0).getAccumulatedTime();
            mLapName.setText(getString(R.string.sw_notification_lap_number, laps.size() + 1));
        } else {
            mLapStart = -1;
            setTabScrolledToTop(true);
        }
        mLapBackdrop.update();
    }

    private void adjustWakeLock() {
        final boolean appInForeground = DataModel.getDataModel().isApplicationInForeground();
        if (getStopwatch().isRunning() && isTabSelected() && appInForeground) {
            getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            releaseWakeLock();
        }
    }

    private void releaseWakeLock() {
        getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /**
     * Either pause or start the stopwatch based on its current state.
     */
    private void toggleStopwatchState() {
        if (getStopwatch().isRunning()) {
            doPause();
        } else {
            doStart();
        }
    }

    private Stopwatch getStopwatch() {
        return DataModel.getDataModel().getStopwatch();
    }

    private boolean canRecordMoreLaps() {
        return DataModel.getDataModel().canAddMoreLaps();
    }

    /**
     * Post the first runnable to update times within the UI. It will reschedule itself as needed.
     */
    private void startUpdatingTime() {
        // Ensure only one copy of the runnable is ever scheduled by first stopping updates.
        stopUpdatingTime();
        mMainTimeText.postOnAnimation(mTimeUpdateRunnable);
    }

    /**
     * Remove the runnable that updates times within the UI.
     */
    private void stopUpdatingTime() {
        mMainTimeText.removeCallbacks(mTimeUpdateRunnable);
    }

    /** Use one snapshot for the dial, the main digits and the current split. */
    private void updateTime() {
        final long totalTime = getStopwatch().getTotalTime();
        mStopwatchTextController.setTimeString(totalTime);
        mDial.setElapsedTime(totalTime);
        if (mLapStart >= 0) {
            mLapTextController.setTimeString(Math.max(0L, totalTime - mLapStart));
        }
    }

    private void updateUI() {
        adjustWakeLock();
        updateLaps();
        updateControls(getStopwatch());
        updateTime();
        if (isTabSelected() && getStopwatch().isRunning()) {
            startUpdatingTime();
        } else {
            stopUpdatingTime();
        }
    }

    /** Keep the dial and digits on the same display frame, using the stopwatch as the clock. */
    private final class TimeUpdateRunnable implements Runnable {
        @Override
        public void run() {
            if (isTabSelected() && getStopwatch().isRunning()) {
                updateTime();
                mMainTimeText.postOnAnimation(this);
            }
        }
    }

    /**
     * Acquire or release the wake lock based on the tab state.
     */
    private final class TabWatcher implements TabListener {
        @Override
        public void selectedTabChanged(Tab oldSelectedTab, Tab newSelectedTab) {
            if (newSelectedTab == STOPWATCH) {
                mLapBackdrop.start();
                updateUI();
            } else if (oldSelectedTab == STOPWATCH) {
                mLapBackdrop.stop();
                stopUpdatingTime();
                releaseWakeLock();
            }
        }
    }

    private final class StopwatchWatcher implements StopwatchListener {
        @Override
        public void stopwatchUpdated(Stopwatch before, Stopwatch after) {
            if (after.isReset()) {
                mLapsAdapter.notifyDataSetChanged();
            }
            updateUI();
        }

        @Override
        public void lapAdded(Lap lap) {
            mLapsAdapter.onLapAdded();
            updateLaps();
            updateTime();
            mSecondary.setEnabled(canRecordMoreLaps());
            mLapsList.scrollToPosition(0);
        }
    }

    /**
     * Updates the vertical scroll state of this tab in the {@link UiDataModel} as the user scrolls
     * the recyclerview or when the size/position of elements within the recyclerview changes.
     */
    private final class ScrollPositionWatcher extends RecyclerView.OnScrollListener
            implements View.OnLayoutChangeListener {
        @Override
        public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
            setTabScrolledToTop(Utils.isScrolledToTop(mLapsList));
        }

        @Override
        public void onLayoutChange(View v, int left, int top, int right, int bottom,
                int oldLeft, int oldTop, int oldRight, int oldBottom) {
            setTabScrolledToTop(Utils.isScrolledToTop(mLapsList));
        }
    }
}
