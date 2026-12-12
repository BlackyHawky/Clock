/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.provider;

import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_ALARM_SNOOZE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_ALARM_VOLUME;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_AUTO_SILENCE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MISSED_ALARM_REPEAT_LIMIT;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VIBRATION_PATTERN;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VOLUME_CRESCENDO_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_END_OF_RINGTONE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.RingtoneManager;
import android.net.Uri;
import android.text.TextUtils;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.Utils;

import java.util.Calendar;
import java.util.LinkedList;
import java.util.List;
import java.util.TimeZone;

public final class AlarmInstance implements ClockContract.InstancesColumns {

    /**
     * AlarmInstances start with an invalid id when it hasn't been saved to the database.
     */
    public static final long INVALID_ID = -1;

    /**
     * Offset from alarm time to stop showing missed notification.
     */
    public static final int MISSED_TIME_TO_LIVE_HOUR_OFFSET = 12;

    private static final String[] QUERY_COLUMNS = {
        _ID,
        YEAR,
        MONTH,
        DAY,
        HOUR,
        MINUTES,
        LABEL,
        SYNC_BY_LABEL,
        VIBRATE,
        VIBRATION_PATTERN,
        FLASH,
        RINGTONE,
        ALARM_ID,
        ALARM_STATE,
        AUTO_SILENCE_DURATION,
        SNOOZE_DURATION,
        MISSED_ALARM_REPEAT_COUNT,
        MISSED_ALARM_REPEAT_LIMIT,
        CRESCENDO_DURATION,
        ALARM_VOLUME,
        TIMEZONE,
        SKIP_MISSED_ALARM_NOTIFICATION
    };

    /**
     * These save calls to cursor.getColumnIndexOrThrow()
     * THEY MUST BE KEPT IN SYNC WITH ABOVE QUERY COLUMNS
     */
    private static final int ID_INDEX = 0;
    private static final int YEAR_INDEX = 1;
    private static final int MONTH_INDEX = 2;
    private static final int DAY_INDEX = 3;
    private static final int HOUR_INDEX = 4;
    private static final int MINUTES_INDEX = 5;
    private static final int LABEL_INDEX = 6;
    private static final int SYNC_BY_LABEL_INDEX = 7;
    private static final int VIBRATE_INDEX = 8;
    private static final int VIBRATION_PATTERN_INDEX = 9;
    private static final int FLASH_INDEX = 10;
    private static final int RINGTONE_INDEX = 11;
    private static final int ALARM_ID_INDEX = 12;
    private static final int ALARM_STATE_INDEX = 13;
    private static final int AUTO_SILENCE_DURATION_INDEX = 14;
    private static final int SNOOZE_DURATION_INDEX = 15;
    private static final int MISSED_ALARM_REPEAT_COUNT_INDEX = 16;
    private static final int MISSED_ALARM_MAX_COUNT_INDEX = 17;
    private static final int CRESCENDO_DURATION_INDEX = 18;
    private static final int ALARM_VOLUME_INDEX = 19;
    private static final int TIMEZONE_INDEX = 20;
    private static final int SKIP_MISSED_ALARM_NOTIFICATION_INDEX = 21;

    private static final int COLUMN_COUNT = SKIP_MISSED_ALARM_NOTIFICATION_INDEX + 1;
    // Public fields
    public long mId;
    public int mYear;
    public int mMonth;
    public int mDay;
    public int mHour;
    public int mMinute;
    public String mLabel;
    public boolean mSyncByLabel;
    public boolean mVibrate;
    public String mVibrationPattern;
    public boolean mFlash;
    public Uri mRingtone;
    public Long mAlarmId;
    public int mAlarmState;
    public int mAutoSilenceDuration;
    public int mSnoozeDuration;
    public int mMissedAlarmCurrentCount;
    public int mMissedAlarmRepeatLimit;
    public int mCrescendoDuration;
    // Alarm volume level in steps; not a percentage
    public int mAlarmVolume;
    public String mTimeZone;
    public boolean mSkipMissedAlarmNotification;

    public AlarmInstance(@NonNull Calendar calendar, @NonNull Long alarmId) {
        this(calendar);
        mAlarmId = alarmId;
    }

    public AlarmInstance(@NonNull Calendar calendar) {
        mId = INVALID_ID;
        setAlarmTime(calendar);
        mLabel = "";
        mSyncByLabel = false;
        mVibrate = false;
        mVibrationPattern = DEFAULT_VIBRATION_PATTERN;
        mFlash = false;
        mRingtone = null;
        mAlarmState = SILENT_STATE;
        mAutoSilenceDuration = DEFAULT_AUTO_SILENCE_DURATION;
        mSnoozeDuration = DEFAULT_ALARM_SNOOZE_DURATION;
        mMissedAlarmCurrentCount = 0;
        mMissedAlarmRepeatLimit = Integer.parseInt(DEFAULT_MISSED_ALARM_REPEAT_LIMIT);
        mCrescendoDuration = DEFAULT_VOLUME_CRESCENDO_DURATION;
        mAlarmVolume = DEFAULT_ALARM_VOLUME;
        mTimeZone = "";
        mSkipMissedAlarmNotification = false;
    }

    public AlarmInstance(@NonNull AlarmInstance instance) {
        this.mId = instance.mId;
        this.mYear = instance.mYear;
        this.mMonth = instance.mMonth;
        this.mDay = instance.mDay;
        this.mHour = instance.mHour;
        this.mMinute = instance.mMinute;
        this.mLabel = instance.mLabel;
        this.mSyncByLabel = instance.mSyncByLabel;
        this.mVibrate = instance.mVibrate;
        this.mVibrationPattern = instance.mVibrationPattern;
        this.mFlash = instance.mFlash;
        this.mRingtone = instance.mRingtone;
        this.mAlarmId = instance.mAlarmId;
        this.mAlarmState = instance.mAlarmState;
        this.mAutoSilenceDuration = instance.mAutoSilenceDuration;
        this.mSnoozeDuration = instance.mSnoozeDuration;
        this.mMissedAlarmCurrentCount = instance.mMissedAlarmCurrentCount;
        this.mMissedAlarmRepeatLimit = instance.mMissedAlarmRepeatLimit;
        this.mCrescendoDuration = instance.mCrescendoDuration;
        this.mAlarmVolume = instance.mAlarmVolume;
        this.mTimeZone = instance.mTimeZone;
        this.mSkipMissedAlarmNotification = instance.mSkipMissedAlarmNotification;
    }

    public AlarmInstance(@NonNull Cursor c, boolean joinedTable) {
        if (joinedTable) {
            mId = c.getLong(Alarm.INSTANCE_ID_INDEX);
            mYear = c.getInt(Alarm.INSTANCE_YEAR_INDEX);
            mMonth = c.getInt(Alarm.INSTANCE_MONTH_INDEX);
            mDay = c.getInt(Alarm.INSTANCE_DAY_INDEX);
            mHour = c.getInt(Alarm.INSTANCE_HOUR_INDEX);
            mMinute = c.getInt(Alarm.INSTANCE_MINUTE_INDEX);
            mLabel = c.getString(Alarm.INSTANCE_LABEL_INDEX);
            mSyncByLabel = c.getInt(Alarm.INSTANCE_SYNC_BY_LABEL_INDEX) == 1;
            mVibrate = c.getInt(Alarm.INSTANCE_VIBRATE_INDEX) == 1;
            mVibrationPattern = c.getString(Alarm.INSTANCE_VIBRATION_PATTERN_INDEX);
            mFlash = c.getInt(Alarm.INSTANCE_FLASH_INDEX) == 1;
            mAutoSilenceDuration = c.getInt(Alarm.INSTANCE_AUTO_SILENCE_DURATION_INDEX);
            mSnoozeDuration = c.getInt(Alarm.INSTANCE_SNOOZE_DURATION_INDEX);
            mMissedAlarmCurrentCount = c.getInt(Alarm.INSTANCE_MISSED_ALARM_REPEAT_COUNT_INDEX);
            mMissedAlarmRepeatLimit = c.getInt(Alarm.INSTANCE_MISSED_ALARM_REPEAT_LIMIT_INDEX);
            mCrescendoDuration = c.getInt(Alarm.INSTANCE_CRESCENDO_DURATION_INDEX);
            mAlarmVolume = c.getInt(Alarm.INSTANCE_ALARM_VOLUME_INDEX);
            mTimeZone = c.getString(Alarm.INSTANCE_TIMEZONE_INDEX);
            mSkipMissedAlarmNotification = c.getInt(Alarm.INSTANCE_SKIP_MISSED_ALARM_NOTIFICATION_INDEX) == 1;
        } else {
            mId = c.getLong(ID_INDEX);
            mYear = c.getInt(YEAR_INDEX);
            mMonth = c.getInt(MONTH_INDEX);
            mDay = c.getInt(DAY_INDEX);
            mHour = c.getInt(HOUR_INDEX);
            mMinute = c.getInt(MINUTES_INDEX);
            mLabel = c.getString(LABEL_INDEX);
            mSyncByLabel = c.getInt(SYNC_BY_LABEL_INDEX) == 1;
            mVibrate = c.getInt(VIBRATE_INDEX) == 1;
            mVibrationPattern = c.getString(VIBRATION_PATTERN_INDEX);
            mFlash = c.getInt(FLASH_INDEX) == 1;
            mAutoSilenceDuration = c.getInt(AUTO_SILENCE_DURATION_INDEX);
            mSnoozeDuration = c.getInt(SNOOZE_DURATION_INDEX);
            mMissedAlarmCurrentCount = c.getInt(MISSED_ALARM_REPEAT_COUNT_INDEX);
            mMissedAlarmRepeatLimit = c.getInt(MISSED_ALARM_MAX_COUNT_INDEX);
            mCrescendoDuration = c.getInt(CRESCENDO_DURATION_INDEX);
            mAlarmVolume = c.getInt(ALARM_VOLUME_INDEX);
            mTimeZone = c.getString(TIMEZONE_INDEX);
            mSkipMissedAlarmNotification = c.getInt(SKIP_MISSED_ALARM_NOTIFICATION_INDEX) == 1;
        }
        if (c.isNull(RINGTONE_INDEX)) {
            // Should we be saving this with the current ringtone or leave it null
            // so it changes when user changes default ringtone?
            mRingtone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        } else {
            mRingtone = Uri.parse(c.getString(RINGTONE_INDEX));
        }

        if (!c.isNull(ALARM_ID_INDEX)) {
            mAlarmId = c.getLong(ALARM_ID_INDEX);
        }
        mAlarmState = c.getInt(ALARM_STATE_INDEX);
    }

    @NonNull
    public ContentValues createContentValues() {
        ContentValues values = new ContentValues(COLUMN_COUNT);
        if (mId != INVALID_ID) {
            values.put(_ID, mId);
        }

        values.put(YEAR, mYear);
        values.put(MONTH, mMonth);
        values.put(DAY, mDay);
        values.put(HOUR, mHour);
        values.put(MINUTES, mMinute);
        values.put(LABEL, mLabel);
        values.put(SYNC_BY_LABEL, mSyncByLabel ? 1 : 0);
        values.put(VIBRATE, mVibrate ? 1 : 0);
        values.put(VIBRATION_PATTERN, mVibrationPattern);
        values.put(FLASH, mFlash ? 1 : 0);
        if (mRingtone == null) {
            // We want to put null in the database, so we'll be able
            // to pick up on changes to the default alarm
            values.putNull(RINGTONE);
        } else {
            values.put(RINGTONE, mRingtone.toString());
        }
        values.put(ALARM_ID, mAlarmId);
        values.put(ALARM_STATE, mAlarmState);
        values.put(AUTO_SILENCE_DURATION, mAutoSilenceDuration);
        values.put(SNOOZE_DURATION, mSnoozeDuration);
        values.put(MISSED_ALARM_REPEAT_COUNT, mMissedAlarmCurrentCount);
        values.put(MISSED_ALARM_REPEAT_LIMIT, mMissedAlarmRepeatLimit);
        values.put(CRESCENDO_DURATION, mCrescendoDuration);
        values.put(ALARM_VOLUME, mAlarmVolume);
        values.put(TIMEZONE, mTimeZone);
        values.put(SKIP_MISSED_ALARM_NOTIFICATION, mSkipMissedAlarmNotification ? 1 : 0);

        return values;
    }

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull Class<?> cls, long instanceId) {
        return new Intent(context, cls).setData(getContentUri(instanceId));
    }

    public static long getId(@NonNull Uri contentUri) {
        return ContentUris.parseId(contentUri);
    }

    /**
     * @return the {@link Uri} identifying the alarm instance
     */
    @NonNull
    public static Uri getContentUri(long instanceId) {
        return ContentUris.withAppendedId(CONTENT_URI, instanceId);
    }

    /**
     * Get alarm instance from instanceId.
     *
     * @param cr         provides access to the content model
     * @param instanceId for the desired instance.
     * @return instance if found, null otherwise
     */
    @Nullable
    public static AlarmInstance getInstance(@NonNull ContentResolver cr, long instanceId) {
        try (Cursor cursor = cr.query(getContentUri(instanceId), QUERY_COLUMNS, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return new AlarmInstance(cursor, false);
            }
        }

        return null;
    }

    /**
     * Get an alarm instances by alarmId.
     *
     * @param contentResolver provides access to the content model
     * @param alarmId         of instances desired.
     * @return list of alarms instances that are owned by alarmId.
     */
    @NonNull
    public static List<AlarmInstance> getInstancesByAlarmId(@NonNull ContentResolver contentResolver, long alarmId) {
        return getInstances(contentResolver, ALARM_ID + "=" + alarmId);
    }

    /**
     * Returns an alarm instance of an alarm that's going to fire next.
     *
     * @param context application context
     * @return an alarm instance that will fire the earliest relative to current time.
     */
    public static AlarmInstance getNextFiringAlarm(@NonNull Context context) {
        final ContentResolver cr = context.getContentResolver();
        final String activeAlarmQuery = ALARM_STATE + "<" + FIRED_STATE;
        final List<AlarmInstance> alarmInstances = getInstances(cr, activeAlarmQuery);

        AlarmInstance nextAlarm = null;
        for (AlarmInstance instance : alarmInstances) {
            if (nextAlarm == null || instance.getAlarmTime().before(nextAlarm.getAlarmTime())) {
                nextAlarm = instance;
            }
        }
        return nextAlarm;
    }

    /**
     * Get the next instance of an alarm given its alarmId
     *
     * @param contentResolver provides access to the content model
     * @param alarmId         of instance desired
     * @return the next instance of an alarm by alarmId.
     */
    @Nullable
    public static AlarmInstance getNextUpcomingInstanceByAlarmId(@NonNull ContentResolver contentResolver, long alarmId) {
        final List<AlarmInstance> alarmInstances = getInstancesByAlarmId(contentResolver, alarmId);
        if (alarmInstances.isEmpty()) {
            return null;
        }
        AlarmInstance nextAlarmInstance = alarmInstances.get(0);
        for (AlarmInstance instance : alarmInstances) {
            if (instance.getAlarmTime().before(nextAlarmInstance.getAlarmTime())) {
                nextAlarmInstance = instance;
            }
        }
        return nextAlarmInstance;
    }

    /**
     * Returns the next active upcoming {@link AlarmInstance} for the given alarm,
     * excluding dismissed and pre-dismissed instances.
     *
     * @param contentResolver The {@link ContentResolver} used to query instances.
     * @param alarmId         The ID of the alarm.
     * @return The earliest active {@link AlarmInstance}, or {@code null} if none exists.
     */
    @Nullable
    public static AlarmInstance getNextActiveInstanceByAlarmId(@NonNull ContentResolver contentResolver, long alarmId) {
        final List<AlarmInstance> alarmInstances = getInstancesByAlarmId(contentResolver, alarmId);
        AlarmInstance nextAlarmInstance = null;

        for (AlarmInstance instance : alarmInstances) {
            if (instance.mAlarmState == PREDISMISSED_STATE || instance.mAlarmState == DISMISSED_STATE) {
                continue;
            }

            if (nextAlarmInstance == null || instance.getAlarmTime().before(nextAlarmInstance.getAlarmTime())) {
                nextAlarmInstance = instance;
            }
        }

        return nextAlarmInstance;
    }

    /**
     * Returns the next upcoming alarm instance among all stored alarm instances that share the specified label.
     *
     * <p>This method scans all alarm instances in the database, filters them by the given {@code targetLabel},
     * and selects the one whose scheduled time is strictly in the future and closest to the current time.
     * If no future instance with the matching label exists, this method returns {@code null}.</p>
     *
     * @param contentResolver the content resolver used to query alarm instances
     * @param targetLabel     the label used to filter the synchronized alarms
     * @return the next upcoming {@link AlarmInstance} matching the label, or {@code null} if none exists
     */
    @Nullable
    public static AlarmInstance getNextAlarmInstanceByLabel(@NonNull ContentResolver contentResolver, @NonNull String targetLabel) {
        final String selection = LABEL + "=?";
        final String[] args = {targetLabel};
        List<AlarmInstance> instances = getInstances(contentResolver, selection, args);

        long now = Utils.currentTimeMillis();
        AlarmInstance next = null;

        for (AlarmInstance instance : instances) {
            long time = instance.getAlarmTime().getTimeInMillis();
            if (time > now) {
                if (next == null || time < next.getAlarmTime().getTimeInMillis()) {
                    next = instance;
                }
            }
        }

        return next;
    }

    /**
     * Get alarm instances in the specified state.
     */
    @NonNull
    public static List<AlarmInstance> getInstancesByState(@NonNull ContentResolver contentResolver, int state) {
        return getInstances(contentResolver, ALARM_STATE + "=" + state);
    }

    /**
     * Returns the alarm instance for the given alarm that is either currently firing
     * or snoozed. If no such instance exists, {@code null} is returned.
     */
    @Nullable
    public static AlarmInstance getFiredOrSnoozedInstanceForAlarm(@NonNull ContentResolver cr, long alarmId) {
        final String selection = ALARM_ID + "=? AND " + ALARM_STATE + " IN (?, ?)";
        final String[] args = {
            String.valueOf(alarmId),
            String.valueOf(FIRED_STATE),
            String.valueOf(SNOOZE_STATE)
        };

        List<AlarmInstance> instances = getInstances(cr, selection, args);

        if (!instances.isEmpty()) {
            return instances.get(0);
        }

        return null;
    }

    /**
     * Get a list of instances given selection.
     *
     * @param cr            provides access to the content model
     * @param selection     A filter declaring which rows to return, formatted as an
     *                      SQL WHERE clause (excluding the WHERE itself). Passing null will
     *                      return all rows for the given URI.
     * @param selectionArgs You may include ?s in selection, which will be
     *                      replaced by the values from selectionArgs, in the order that they
     *                      appear in the selection. The values will be bound as Strings.
     * @return list of alarms matching where clause or empty list if none found.
     */
    @NonNull
    public static List<AlarmInstance> getInstances(@NonNull ContentResolver cr, @Nullable String selection,
                                                   @NonNull String... selectionArgs) {

        final List<AlarmInstance> result = new LinkedList<>();
        try (Cursor cursor = cr.query(CONTENT_URI, QUERY_COLUMNS, selection, selectionArgs, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                do {
                    result.add(new AlarmInstance(cursor, false));
                } while (cursor.moveToNext());
            }
        }

        return result;
    }

    public void addInstance(@NonNull ContentResolver contentResolver) {
        // Make sure we are not adding a duplicate instances. This is not a
        // fix and should never happen. This is only a safeguard against bad code, and you
        // should fix the root issue if you see the error message.
        String dupSelector = ALARM_ID + " = " + mAlarmId;
        for (AlarmInstance otherInstances : getInstances(contentResolver, dupSelector)) {
            if (otherInstances.getAlarmTime().equals(getAlarmTime())) {
                LogUtils.i("Detected duplicate instance in DB. Updating " + otherInstances + " to " + this);
                // Copy over the new instance values and update the db
                mId = otherInstances.mId;
                updateInstance(contentResolver);
                return;
            }
        }

        ContentValues values = createContentValues();
        Uri uri = contentResolver.insert(CONTENT_URI, values);
        if (uri == null) {
            throw new IllegalStateException("Failed to insert alarm into ContentResolver");
        }
        mId = getId(uri);
    }

    public void updateInstance(@NonNull ContentResolver contentResolver) {
        if (mId == INVALID_ID) return;
        ContentValues values = createContentValues();
        contentResolver.update(getContentUri(mId), values, null, null);
    }

    public static void deleteInstance(@NonNull ContentResolver contentResolver, long instanceId) {
        if (instanceId == INVALID_ID) return;
        contentResolver.delete(getContentUri(instanceId), "", null);
    }

    public String getLabelOrDefault(@NonNull Context context) {
        return mLabel.isEmpty() ? context.getString(R.string.default_label) : mLabel;
    }

    /**
     * Return the time when an alarm should fire.
     *
     * @return the time
     */
    @NonNull
    public Calendar getAlarmTime() {
        Calendar calendar = Calendar.getInstance(getTimeZone());
        calendar.set(Calendar.YEAR, mYear);
        calendar.set(Calendar.MONTH, mMonth);
        calendar.set(Calendar.DAY_OF_MONTH, mDay);
        calendar.set(Calendar.HOUR_OF_DAY, mHour);
        calendar.set(Calendar.MINUTE, mMinute);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    public void setAlarmTime(@NonNull Calendar calendar) {
        mYear = calendar.get(Calendar.YEAR);
        mMonth = calendar.get(Calendar.MONTH);
        mDay = calendar.get(Calendar.DAY_OF_MONTH);
        mHour = calendar.get(Calendar.HOUR_OF_DAY);
        mMinute = calendar.get(Calendar.MINUTE);
        mTimeZone = calendar.getTimeZone().getID();
    }

    /**
     * Return the time when the notification should be shown.
     *
     * @return the time
     */
    @NonNull
    public Calendar getNotificationTime(int notificationReminderTime) {
        Calendar calendar = getAlarmTime();
        calendar.add(Calendar.MINUTE, -notificationReminderTime);
        return calendar;
    }

    /**
     * Return the time when a missed notification should be removed.
     *
     * @return the time
     */
    @NonNull
    public Calendar getMissedTimeToLive() {
        Calendar calendar = getAlarmTime();
        calendar.add(Calendar.HOUR, MISSED_TIME_TO_LIVE_HOUR_OFFSET);
        return calendar;
    }

    /**
     * Return the time when the alarm should stop firing and be marked as missed.
     *
     * @return the time when alarm should be silence, or null if never
     */
    @Nullable
    public Calendar getTimeout(@NonNull Context context, boolean hasMathMission) {
        Calendar calendar = getAlarmTime();

        if (mAutoSilenceDuration == TIMEOUT_NEVER) {
            // Alarm silence has been set to "Never"
            return null;
        }

        int durationSeconds;

        if (mAutoSilenceDuration == TIMEOUT_END_OF_RINGTONE) {
            // Alarm silence has been set to "At the end of the ringtone"
            // or "Dismiss alarm when ringtone ends" has been ticked in the alarm editing panel
            durationSeconds = (int) (RingtoneUtils.getRingtoneDuration(context, mRingtone) / DateUtils.SECOND_IN_MILLIS);
        } else {
            durationSeconds = mAutoSilenceDuration;
        }

        if (hasMathMission) {
            durationSeconds = Math.max(durationSeconds, DEFAULT_AUTO_SILENCE_DURATION);
        }

        calendar.add(Calendar.SECOND, durationSeconds);

        return calendar;
    }

    @NonNull
    public TimeZone getTimeZone() {
        return TextUtils.isEmpty(mTimeZone) ? TimeZone.getDefault() : TimeZone.getTimeZone(mTimeZone);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof final AlarmInstance other)) return false;
        return mId == other.mId;
    }

    @Override
    public int hashCode() {
        return Long.valueOf(mId).hashCode();
    }

    @NonNull
    @Override
    public String toString() {
        return "AlarmInstance{" +
            "mId=" + mId +
            ", mYear=" + mYear +
            ", mMonth=" + mMonth +
            ", mDay=" + mDay +
            ", mHour=" + mHour +
            ", mMinute=" + mMinute +
            ", mLabel=" + mLabel +
            ", mSyncByLabel=" + mSyncByLabel +
            ", mVibrate=" + mVibrate +
            ", mVibrationPattern=" + mVibrationPattern +
            ", mFlash=" + mFlash +
            ", mRingtone=" + mRingtone +
            ", mAlarmId=" + mAlarmId +
            ", mAlarmState=" + mAlarmState +
            ", mAutoSilenceDuration=" + mAutoSilenceDuration +
            ", mSnoozeDuration=" + mSnoozeDuration +
            ", mMissedAlarmCurrentCount=" + mMissedAlarmCurrentCount +
            ", mMissedAlarmRepeatLimit=" + mMissedAlarmRepeatLimit +
            ", mCrescendoDuration=" + mCrescendoDuration +
            ", mAlarmVolume=" + mAlarmVolume +
            ", mTimeZone=" + mTimeZone +
            '}';
    }
}
