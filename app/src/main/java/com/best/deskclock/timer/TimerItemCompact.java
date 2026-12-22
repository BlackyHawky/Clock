// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.TimerItemCompactBinding;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.BaseProgressIndicator;

public class TimerItemCompact extends BaseTimerItem {

    private TimerItemCompactBinding mBinding;

    public TimerItemCompact(@NonNull Context context) {
        this(context, null);
    }

    public TimerItemCompact(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        if (isInEditMode()) {
            // Skip logic during Android Studio preview
            return;
        }

        mBinding = TimerItemCompactBinding.bind(this);

        onFinishInflateShared();
    }

    public void setButtonPosition(boolean areTimerButtonPositionsInverted, boolean isRtl) {
        if (areTimerButtonPositionsInverted) {
            mBinding.timerControlsContainer.setLayoutDirection(isRtl
                ? LAYOUT_DIRECTION_LTR
                : LAYOUT_DIRECTION_RTL
            );
        } else {
            mBinding.timerControlsContainer.setLayoutDirection(LAYOUT_DIRECTION_LOCALE);
        }
    }

    @Override
    protected void onTimerButtonsUpdated(Timer.State state) {
        if (mIsAddTimeZero || mIsRemoveTimeZero) {
            mBinding.playPauseButton.setVisibility(VISIBLE);
            mBinding.stopButton.setVisibility(GONE);
            return;
        }

        mBinding.playPauseButton.setVisibility(state == Timer.State.RUNNING
            || state == Timer.State.PAUSED
            || state == Timer.State.EXPIRED
            || state == Timer.State.MISSED ? GONE : VISIBLE
        );

        mBinding.stopButton.setVisibility(state == Timer.State.EXPIRED || state == Timer.State.MISSED ? VISIBLE : GONE);
    }

    @Override
    protected void onTimerTopUpdated() {
        if (!TextUtils.isEmpty(mLastLabel) || mIsIndicatorStateDisplayed || mIsDeleteButtonDisplayed) {
            mBinding.timerTop.setVisibility(VISIBLE);
        } else {
            mBinding.timerTop.setVisibility(GONE);
        }
    }

    @Override protected TextView getTimeText() { return mBinding.timerTimeText; }
    @Override protected TextView getLabelText() { return mBinding.timerLabel; }
    @Override protected TextView getEndTimeText() { return mBinding.timerEndTime; }
    @Override protected MaterialButton getAddTimeButton() { return mBinding.timerAddTimeButton; }
    @Override protected MaterialButton getRemoveTimeButton() { return mBinding.timerRemoveTimeButton; }
    @Override protected View getIndicatorState() { return mBinding.timerIndicatorState; }
    @Override protected BaseProgressIndicator<?> getProgressIndicator() { return mBinding.linearProgressIndicator; }
    @Override protected View getResetButton() { return mBinding.resetButton; }
    @Override protected View getDeleteButton() { return mBinding.deleteTimerButton; }
    @Override protected MaterialButton getPlayPauseButton() { return mBinding.playPauseButton; }
    @Override protected int getRemoveTimeHiddenVisibility() { return GONE; }

}
