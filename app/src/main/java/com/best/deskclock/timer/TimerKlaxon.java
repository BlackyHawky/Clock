/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import android.content.Context;
import android.net.Uri;
import android.os.Vibrator;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.data.Timer;
import com.best.deskclock.ringtone.AsyncRingtonePlayer;
import com.best.deskclock.ringtone.RingtonePlayer;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.Utils;

/**
 * Manages playing the timer ringtone and vibrating the device.
 */
public final class TimerKlaxon {

    public record Config(
        boolean isAdvancedAudioPlaybackEnabled,
        @NonNull RingtonePlayer.Config ringtonePlayerConfig
    ) {}

    private static TimerKlaxon sInstance;

    private volatile Uri mCurrentRingtoneUri;
    private boolean mStarted = false;
    private AsyncRingtonePlayer mAsyncRingtonePlayer;
    private RingtonePlayer mRingtonePlayer;

    private TimerKlaxon() {
    }

    private static synchronized TimerKlaxon getInstance() {
        if (sInstance == null) {
            sInstance = new TimerKlaxon();
        }

        return sInstance;
    }

    public static void stop() {
        TimerKlaxon instance = getInstance();
        Context appContext = DeskClockApplication.getAppContext();

        if (instance.mStarted) {
            instance.mStarted = false;

            if (instance.mRingtonePlayer != null) {
                LogUtils.v("TimerKlaxon.stop() ExoPlayer");
                instance.mRingtonePlayer.stop();
            }

            if (instance.mAsyncRingtonePlayer != null) {
                LogUtils.v("TimerKlaxon.stop() MediaPlayer");
                instance.mAsyncRingtonePlayer.stop();
            }

            Vibrator vibrator = appContext.getSystemService(Vibrator.class);
            vibrator.cancel();
        }
    }

    public static void start(@NonNull Timer timer, @NonNull Config config) {
        // Make sure we are stopped before starting
        stop();
        LogUtils.i("TimerKlaxon.start()");

        Context appContext = DeskClockApplication.getAppContext();
        TimerKlaxon instance = getInstance();
        Uri uri = timer.getRingtoneUri();

        if (uri == null) {
            uri = RingtoneUtils.getResourceUri(appContext, R.raw.default_app_ringtone);
        }

        // Look up user-selected timer ringtone.
        if (RingtoneUtils.RINGTONE_SILENT.equals(uri)) {
            // Special case: Silent ringtone
            LogUtils.i("Playing silent ringtone for timer");
        } else {
            if (RingtoneUtils.isRandomRingtone(uri)) {
                uri = RingtoneUtils.getRandomRingtoneUri();
            } else if (RingtoneUtils.isRandomCustomRingtone(uri)) {
                uri = RingtoneUtils.getRandomCustomRingtoneUri();
            }

            // Crescendo duration always in milliseconds
            final int crescendoDuration = (int) (timer.getVolumeCrescendoDuration() * DateUtils.SECOND_IN_MILLIS);

            if (config.isAdvancedAudioPlaybackEnabled()) {
                instance.getRingtonePlayer(config.ringtonePlayerConfig()).play(uri, crescendoDuration);
            } else {
                instance.getAsyncRingtonePlayer().play(uri, crescendoDuration);
            }
        }

        LogUtils.i("TimerKlaxon URI: " + uri);

        instance.mCurrentRingtoneUri = uri;

        if (timer.isVibrate()) {
            final Vibrator vibrator = appContext.getSystemService(Vibrator.class);

            String patternKey = timer.getVibrationPattern();
            long[] pattern = Utils.getVibrationPatternForKey(patternKey);

            Utils.executeVibrations(vibrator, pattern, 0);
        }

        instance.mStarted = true;
    }

    public static void setAutoRoutingEnabled(boolean enabled) {
        TimerKlaxon instance = getInstance();
        if (instance.mRingtonePlayer != null) {
            instance.mRingtonePlayer.setAutoRoutingEnabled(enabled);
        }
    }

    @Nullable
    public static Uri getCurrentRingtoneUri() {
        return getInstance().mCurrentRingtoneUri;
    }

    public static synchronized void releaseResources() {
        if (sInstance != null) {
            if (sInstance.mAsyncRingtonePlayer != null) {
                sInstance.mAsyncRingtonePlayer.shutdown();
                sInstance.mAsyncRingtonePlayer = null;
            }

            if (sInstance.mRingtonePlayer != null) {
                sInstance.mRingtonePlayer.stop();
                sInstance.mRingtonePlayer = null;
            }

            sInstance.mCurrentRingtoneUri = null;
        }
    }

    // MediaPlayer
    private AsyncRingtonePlayer getAsyncRingtonePlayer() {
        if (mAsyncRingtonePlayer == null) {
            mAsyncRingtonePlayer = new AsyncRingtonePlayer(DeskClockApplication.getAppContext());
        }

        return mAsyncRingtonePlayer;
    }

    // ExoPlayer
    private RingtonePlayer getRingtonePlayer(@NonNull RingtonePlayer.Config config) {
        if (mRingtonePlayer == null) {
            mRingtonePlayer = new RingtonePlayer(DeskClockApplication.getAppContext(), config);
        }

        return mRingtonePlayer;
    }

}
