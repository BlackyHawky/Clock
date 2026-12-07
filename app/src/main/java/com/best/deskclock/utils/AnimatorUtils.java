/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.TypeEvaluator;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

public class AnimatorUtils {

    public static final Interpolator INTERPOLATOR_FAST_OUT_SLOW_IN = new FastOutSlowInInterpolator();

    @SuppressWarnings("unchecked")
    public static final TypeEvaluator<Integer> ARGB_EVALUATOR = new ArgbEvaluator();

    /** Short duration (in milliseconds) for quick UI animations. */
    public static final long SHORT_ANIMATION_DURATION = 200;

    /** Default duration (in milliseconds) for standard UI animations. */
    public static final long DEFAULT_ANIMATION_DURATION = 300;

    /** Medium duration (in milliseconds) for UI animations. */
    public static final int MEDIUM_ANIMATION_DURATION = 400;

    /** Long duration (in milliseconds) for slower UI animations. */
    public static final long LONG_ANIMATION_DURATION = 600;

    /** Initial delay (in milliseconds) before starting the alarm pill translation animation. */
    public static final int PILL_TRANSLATION_DURATION_START_DELAY = 1000;

    /** Default delay (in milliseconds) between repeated alarm pill translation animations. */
    public static final int PILL_TRANSLATION_DURATION_DEFAULT_DELAY = 400;

    /** Duration (in milliseconds) of the alarm pill translation animation. */
    public static final int PILL_TRANSLATION_DURATION = 1000;

    /** Duration (in milliseconds) of the reveal animation when dismissing or snoozing an alarm alert. */
    public static final int ALARM_ALERT_REVEAL_DURATION_MILLIS = 500;

    /** Delay (in milliseconds) before finishing the alarm alert screen after it is dismissed or snoozed. */
    public static final int ALARM_ALERT_DISMISS_DELAY_MILLIS = 2500;

    /** Progress threshold (from 0.0 to 1.0) at which the alarm alert text begins to fade out. */
    public static final float ALARM_TEXT_FADE_START_THRESHOLD = 0.5f;

    /** Full cycle duration (in milliseconds) for blinking UI elements such as paused or expired timers and stopwatches. */
    private static final long BLINK_PERIOD_MS = 1000;

    /** Half-cycle duration and refresh interval (in milliseconds) used to animate blinking UI elements smoothly. */
    public static final long BLINK_INTERVAL_MS = 500;

    @NonNull
    public static ValueAnimator getScaleAnimator(@NonNull View view, float... values) {
        return ObjectAnimator.ofPropertyValuesHolder(view,
            PropertyValuesHolder.ofFloat(View.SCALE_X, values),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, values));
    }

    @NonNull
    public static ValueAnimator getAlphaAnimator(@NonNull View view, float... values) {
        return ObjectAnimator.ofFloat(view, View.ALPHA, values);
    }

    /**
     * @return {@code true} during the "off" phase of the standard UI blink cycle
     */
    public static boolean isBlinkOff(long elapsedRealtime) {
        return elapsedRealtime % BLINK_PERIOD_MS < BLINK_INTERVAL_MS;
    }

}
