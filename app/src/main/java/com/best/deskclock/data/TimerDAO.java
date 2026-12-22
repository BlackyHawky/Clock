/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.data;

import static com.best.deskclock.data.Timer.State.RESET;
import static com.best.deskclock.settings.PreferencesKeys.*;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.data.Timer.State;
import com.best.deskclock.utils.CategoryUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * This class encapsulates the transfer of data between {@link Timer} domain objects and their
 * permanent storage in {@link SharedPreferences}.
 */
final class TimerDAO {

    private TimerDAO() {
    }

    /**
     * @return the timers from permanent storage
     */
    @NonNull
    static List<Timer> getTimers(@NonNull SharedPreferences prefs, @Nullable Uri defaultUri) {
        // Read the set of timer ids.
        final Set<String> timerIds = prefs.getStringSet(TIMER_IDS, Collections.emptySet());
        final List<Timer> timers = new ArrayList<>(timerIds.size());
        final boolean defaultVibrateFallback = SettingsDAO.isTimerVibrate(prefs);
        final String defaultVibrationPatternFallback = SettingsDAO.getTimerVibrationPattern(prefs);
        final boolean defaultFlashOnFallback = SettingsDAO.shouldTurnOnBackFlashForExpiredTimer(prefs);
        final String addTimeButtonValueFallback = String.valueOf(SettingsDAO.getDefaultTimeToAddToTimer(prefs));
        final String removeTimeButtonValueFallback = String.valueOf(SettingsDAO.getDefaultTimeToRemoveToTimer(prefs));
        final Uri ringtoneFallback = SettingsDAO.getTimerRingtoneUri(prefs, defaultUri);
        final int autoSilenceDurationFallback = SettingsDAO.getTimerAutoSilenceDuration(prefs);
        final int volumeCrescendoDurationFallback = SettingsDAO.getTimerVolumeCrescendoDuration(prefs);

        // Build a timer using the data associated with each timer id.
        for (String timerId : timerIds) {
            final int id = Integer.parseInt(timerId);
            final int stateValue = prefs.getInt(STATE + id, RESET.getValue());
            final State state = State.fromValue(stateValue);

            // Timer state may be null when migrating timers from prior releases which defined a
            // "deleted" state. Such a state is no longer required.
            if (state != null) {
                final long length = prefs.getLong(LENGTH + id, Long.MIN_VALUE);
                final long totalLength = prefs.getLong(TOTAL_LENGTH + id, Long.MIN_VALUE);
                final long lastStartTime = prefs.getLong(LAST_START_TIME + id, Timer.UNUSED);
                final long lastWallClockTime = prefs.getLong(LAST_WALL_CLOCK_TIME + id, Timer.UNUSED);
                final long remainingTime = prefs.getLong(REMAINING_TIME + id, totalLength);
                final String label = prefs.getString(LABEL + id, null);
                final String buttonAddTime = prefs.getString(BUTTON_TIME + id, addTimeButtonValueFallback);
                final String buttonRemoveTime = prefs.getString(BUTTON_REMOVE_TIME + id, removeTimeButtonValueFallback);

                String uriString = prefs.getString(TIMER_RINGTONE + id, null);

                if (TextUtils.isEmpty(uriString) || uriString.equals("null")) {
                    uriString = ringtoneFallback.toString();
                }

                final Uri ringtone = Uri.parse(uriString);

                final int autoSilenceDuration = prefs.getInt(AUTO_SILENCE + id, autoSilenceDurationFallback);
                final int volumeCrescendoDuration = prefs.getInt(VOLUME_CRESCENDO + id, volumeCrescendoDurationFallback);
                final boolean vibrate = prefs.getBoolean(VIBRATE + id, defaultVibrateFallback);
                final String vibrationPattern = prefs.getString(VIBRATION_PATTERN + id, defaultVibrationPatternFallback);
                final boolean flashOn = prefs.getBoolean(FLASH_ON + id, defaultFlashOnFallback);
                final boolean turnOffMedia = prefs.getBoolean(TURN_OFF_MEDIA + id, false);
                final boolean deleteAfterUse = prefs.getBoolean(DELETE_AFTER_USE + id, false);
                final long[] categoryIds = CategoryUtils.parseCategoryIds(prefs.getString(CATEGORY_IDS + id, null));

                timers.add(new Timer(id, state, length, totalLength, lastStartTime, lastWallClockTime, remainingTime, label, buttonAddTime,
                    buttonRemoveTime, ringtone, autoSilenceDuration, volumeCrescendoDuration, vibrate, vibrationPattern, flashOn,
                    turnOffMedia, deleteAfterUse, categoryIds)
                );
            }
        }

        return timers;
    }

    /**
     * @param timer the timer to be added
     */
    @NonNull
    static Timer addTimer(@NonNull SharedPreferences prefs, @NonNull Timer timer) {
        final SharedPreferences.Editor editor = prefs.edit();

        // Fetch the next timer id.
        final int id = prefs.getInt(NEXT_TIMER_ID, 0);
        editor.putInt(NEXT_TIMER_ID, id + 1);

        // Add the new timer id to the set of all timer ids.
        final Set<String> timerIds = new HashSet<>(getTimerIds(prefs));
        timerIds.add(String.valueOf(id));
        editor.putStringSet(TIMER_IDS, timerIds);

        // Record the fields of the timer.
        editor.putInt(STATE + id, timer.getState().getValue());
        editor.putLong(LENGTH + id, timer.getLength());
        editor.putLong(TOTAL_LENGTH + id, timer.getTotalLength());
        editor.putLong(LAST_START_TIME + id, timer.getLastStartTime());
        editor.putLong(LAST_WALL_CLOCK_TIME + id, timer.getLastWallClockTime());
        editor.putLong(REMAINING_TIME + id, timer.getRemainingTime());
        editor.putString(LABEL + id, timer.getLabel());
        editor.putString(BUTTON_TIME + id, timer.getButtonAddTime());
        editor.putString(BUTTON_REMOVE_TIME + id, timer.getButtonRemoveTime());

        String ringtoneString = (timer.getRingtoneUri() != null) ? timer.getRingtoneUri().toString() : "";
        editor.putString(TIMER_RINGTONE + id, ringtoneString);

        editor.putInt(AUTO_SILENCE + id, timer.getAutoSilence());
        editor.putInt(VOLUME_CRESCENDO + id, timer.getVolumeCrescendoDuration());
        editor.putBoolean(VIBRATE + id, timer.isVibrate());
        editor.putString(VIBRATION_PATTERN + id, timer.getVibrationPattern());
        editor.putBoolean(FLASH_ON + id, timer.isFlashOn());
        editor.putBoolean(TURN_OFF_MEDIA + id, timer.getTurnOffMedia());
        editor.putBoolean(DELETE_AFTER_USE + id, timer.getDeleteAfterUse());
        editor.putString(CATEGORY_IDS + id, CategoryUtils.formatCategoryIds(timer.getCategoryIds()));

        editor.apply();

        // Return a new timer with the generated timer id present.
        return new Timer(id, timer.getState(), timer.getLength(), timer.getTotalLength(), timer.getLastStartTime(),
            timer.getLastWallClockTime(), timer.getRemainingTime(), timer.getLabel(), timer.getButtonAddTime(), timer.getButtonRemoveTime(),
            timer.getRingtoneUri(), timer.getAutoSilence(), timer.getVolumeCrescendoDuration(), timer.isVibrate(),
            timer.getVibrationPattern(), timer.isFlashOn(), timer.getTurnOffMedia(), timer.getDeleteAfterUse(), timer.getCategoryIds()
        );
    }

    /**
     * @param timer the timer to be updated
     */
    static void updateTimer(@NonNull SharedPreferences prefs, @NonNull Timer timer) {
        final SharedPreferences.Editor editor = prefs.edit();

        // Record the fields of the timer.
        final int id = timer.getId();
        editor.putInt(STATE + id, timer.getState().getValue());
        editor.putLong(LENGTH + id, timer.getLength());
        editor.putLong(TOTAL_LENGTH + id, timer.getTotalLength());
        editor.putLong(LAST_START_TIME + id, timer.getLastStartTime());
        editor.putLong(LAST_WALL_CLOCK_TIME + id, timer.getLastWallClockTime());
        editor.putLong(REMAINING_TIME + id, timer.getRemainingTime());
        editor.putString(LABEL + id, timer.getLabel());
        editor.putString(BUTTON_TIME + id, timer.getButtonAddTime());
        editor.putString(BUTTON_REMOVE_TIME + id, timer.getButtonRemoveTime());

        String ringtoneString = (timer.getRingtoneUri() != null) ? timer.getRingtoneUri().toString() : "";
        editor.putString(TIMER_RINGTONE + id, ringtoneString);

        editor.putInt(AUTO_SILENCE + id, timer.getAutoSilence());
        editor.putInt(VOLUME_CRESCENDO + id, timer.getVolumeCrescendoDuration());
        editor.putBoolean(VIBRATE + id, timer.isVibrate());
        editor.putString(VIBRATION_PATTERN + id, timer.getVibrationPattern());
        editor.putBoolean(FLASH_ON + id, timer.isFlashOn());
        editor.putBoolean(TURN_OFF_MEDIA + id, timer.getTurnOffMedia());
        editor.putBoolean(DELETE_AFTER_USE + id, timer.getDeleteAfterUse());
        editor.putString(CATEGORY_IDS + id, CategoryUtils.formatCategoryIds(timer.getCategoryIds()));

        editor.apply();
    }

    /**
     * @param timer the timer to be removed
     */
    static void removeTimer(@NonNull SharedPreferences prefs, @NonNull Timer timer) {
        final SharedPreferences.Editor editor = prefs.edit();

        final int id = timer.getId();

        // Remove the timer id from the set of all timer ids.
        final Set<String> timerIds = new HashSet<>(getTimerIds(prefs));
        timerIds.remove(String.valueOf(id));
        if (timerIds.isEmpty()) {
            editor.remove(TIMER_IDS);
            editor.remove(NEXT_TIMER_ID);
        } else {
            editor.putStringSet(TIMER_IDS, timerIds);
        }

        // Record the fields of the timer.
        editor.remove(STATE + id);
        editor.remove(LENGTH + id);
        editor.remove(TOTAL_LENGTH + id);
        editor.remove(LAST_START_TIME + id);
        editor.remove(LAST_WALL_CLOCK_TIME + id);
        editor.remove(REMAINING_TIME + id);
        editor.remove(LABEL + id);
        editor.remove(BUTTON_TIME + id);
        editor.remove(BUTTON_REMOVE_TIME + id);
        editor.remove(TIMER_RINGTONE + id);
        editor.remove(AUTO_SILENCE + id);
        editor.remove(VOLUME_CRESCENDO + id);
        editor.remove(VIBRATE + id);
        editor.remove(VIBRATION_PATTERN + id);
        editor.remove((FLASH_ON + id));
        editor.remove(TURN_OFF_MEDIA + id);
        editor.remove(DELETE_AFTER_USE + id);
        editor.remove(CATEGORY_IDS + id);

        editor.apply();
    }

    /**
     * Update the default timer ringtone.
     * This is only necessary when updating the app to version 2.42.
     */
    @SuppressLint("ApplySharedPref")
    static boolean migrateDefaultTimerRingtone(@NonNull SharedPreferences prefs, @NonNull Set<String> oldUris, @NonNull Uri newUri) {
        Set<String> timerIds = new HashSet<>(prefs.getStringSet(TIMER_IDS, Collections.emptySet()));

        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;

        for (String timerId : timerIds) {
            String key = TIMER_RINGTONE + timerId;
            String storedUri = prefs.getString(key, null);

            if (oldUris.contains(storedUri)) {
                editor.putString(key, newUri.toString());
                changed = true;
            }
        }

        return !changed || editor.commit();
    }

    private static Set<String> getTimerIds(@NonNull SharedPreferences prefs) {
        return prefs.getStringSet(TIMER_IDS, Collections.emptySet());
    }

}
