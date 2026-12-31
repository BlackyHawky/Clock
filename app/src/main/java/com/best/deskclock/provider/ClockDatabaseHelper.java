/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.provider;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.data.CombinedDays;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;

/**
 * Helper class for opening the database from multiple providers.  Also provides
 * some common functionality.
 */
class ClockDatabaseHelper extends SQLiteOpenHelper {

    static final String DATABASE_NAME = "alarms.db";
    static final String ALARMS_TABLE_NAME = "alarm_templates";
    static final String INSTANCES_TABLE_NAME = "alarm_instances";
    static final String CATEGORIES_TABLE_NAME = "alarm_categories";

    // Version 34 aligned the fork and upstream schemas; version 35 cleans redundant date rules.
    private static final int DATABASE_VERSION = 35;
    private static final int MINIMUM_SUPPORTED_VERSION = 15;

    public ClockDatabaseHelper(@Nullable Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    private static void createCategoriesTable(@NonNull SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + CATEGORIES_TABLE_NAME + " (" +
            ClockContract.CategoryColumns._ID + " INTEGER PRIMARY KEY AUTOINCREMENT," +
            ClockContract.CategoryColumns.NAME + " TEXT NOT NULL, " +
            ClockContract.CategoryColumns.SORT_ORDER + " INTEGER NOT NULL DEFAULT 0);");

        LogUtils.i("Categories Table created");
    }

    private static void createAlarmsTable(@NonNull SQLiteDatabase db, @NonNull String alarmsTableName) {
        db.execSQL("CREATE TABLE " + alarmsTableName + " (" +
            ClockContract.AlarmsColumns._ID + " INTEGER PRIMARY KEY," +
            ClockContract.AlarmsColumns.YEAR + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.MONTH + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.DAY + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.HOUR + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.MINUTES + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.DAYS_OF_WEEK + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.ENABLED + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.VIBRATE + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.VIBRATION_PATTERN + " TEXT NOT NULL DEFAULT 'default', " +
            ClockContract.AlarmsColumns.FLASH + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.LABEL + " TEXT NOT NULL, " +
            ClockContract.AlarmsColumns.SYNC_BY_LABEL + " INTEGER NOT NULL, " +
            ClockContract.AlarmsColumns.RINGTONE + " TEXT, " +
            ClockContract.AlarmsColumns.DELETE_AFTER_USE + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION + " INTEGER NOT NULL DEFAULT 600, " +
            ClockContract.AlarmsColumns.SNOOZE_DURATION + " INTEGER NOT NULL DEFAULT 10, " +
            ClockContract.AlarmsColumns.MISSED_ALARM_REPEAT_LIMIT + " INTEGER NOT NULL DEFAULT -1, " +
            ClockContract.AlarmsColumns.CRESCENDO_DURATION + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.ALARM_VOLUME + " INTEGER NOT NULL DEFAULT 5, " +
            ClockContract.AlarmsColumns.MANUAL_SORT_ORDER + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.PAUSE_START_DATE + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.PAUSE_END_DATE + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.BACKGROUND_IMAGE + " TEXT NOT NULL, " +
            ClockContract.AlarmsColumns.BLUR_INTENSITY + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.MATH_HARDNESS_LEVEL + " TEXT NOT NULL DEFAULT 'off', " +
            ClockContract.AlarmsColumns.LOCK + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.TIMEZONE + " TEXT DEFAULT '', " +
            ClockContract.AlarmsColumns.CATEGORY_IDS + " TEXT NOT NULL DEFAULT ',0,', " +
            ClockContract.AlarmsColumns.TASK_NAME + " TEXT NOT NULL DEFAULT '', " +
            ClockContract.AlarmsColumns.TASK_URL + " TEXT NOT NULL DEFAULT '', " +
            ClockContract.AlarmsColumns.DISABLE_DND + " INTEGER NOT NULL DEFAULT 0, " +
            ClockContract.AlarmsColumns.COMBINED_DAYS + " TEXT NOT NULL DEFAULT '');");

        LogUtils.i("Alarms Table created");
    }

    private static void createInstanceTable(@NonNull SQLiteDatabase db, @NonNull String instanceTableName) {
        db.execSQL("CREATE TABLE " + instanceTableName + " (" +
            ClockContract.InstancesColumns._ID + " INTEGER PRIMARY KEY," +
            ClockContract.InstancesColumns.YEAR + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.MONTH + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.DAY + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.HOUR + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.MINUTES + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.VIBRATE + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.VIBRATION_PATTERN + " TEXT NOT NULL DEFAULT 'default', " +
            ClockContract.InstancesColumns.FLASH + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.LABEL + " TEXT NOT NULL, " +
            ClockContract.InstancesColumns.SYNC_BY_LABEL + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.RINGTONE + " TEXT, " +
            ClockContract.InstancesColumns.ALARM_STATE + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.AUTO_SILENCE_DURATION + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.SNOOZE_DURATION + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_COUNT + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_LIMIT + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.CRESCENDO_DURATION + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.ALARM_VOLUME + " INTEGER NOT NULL, " +
            ClockContract.InstancesColumns.TIMEZONE + " TEXT DEFAULT '', " +
            ClockContract.InstancesColumns.ALARM_ID + " INTEGER REFERENCES " +
            ALARMS_TABLE_NAME + "(" + ClockContract.AlarmsColumns._ID + ") " +
            "ON UPDATE CASCADE ON DELETE CASCADE);");

        LogUtils.i("Instance table created");
    }

    @Override
    public void onCreate(@NonNull SQLiteDatabase db) {
        createCategoriesTable(db);
        createAlarmsTable(db, ALARMS_TABLE_NAME);
        createInstanceTable(db, INSTANCES_TABLE_NAME);
    }

    @Override
    public void onUpgrade(@NonNull SQLiteDatabase db, int oldVersion, int currentVersion) {
        if (oldVersion < MINIMUM_SUPPORTED_VERSION) {
            throw new IllegalStateException(
                "Database version too old (" + oldVersion + "). Minimum supported version is " + MINIMUM_SUPPORTED_VERSION + "."
            );
        }

        LogUtils.v("Upgrading alarms database from version %d to %d", oldVersion, currentVersion);

        // Add the ability to set an alarm on a specific date
        if (oldVersion < 16) {
            int year = Calendar.getInstance().get(Calendar.YEAR);
            int month = Calendar.getInstance().get(Calendar.MONTH);
            int day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);

            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.YEAR, "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.MONTH, "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.DAY, "INTEGER NOT NULL DEFAULT 0");

            db.execSQL("UPDATE " + ALARMS_TABLE_NAME + " SET year = " + year + ", month = " + month + ", day = " + day + ";");

            LogUtils.i("Added jear, month and day columns to alarm table for version 16 upgrade.");
        }

        // Add the ability to set the volume crescendo duration per alarm
        if (oldVersion < 17) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.CRESCENDO_DURATION, "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.CRESCENDO_DURATION, "INTEGER NOT NULL DEFAULT 0");

            LogUtils.i("Added crescendoDuration column for version 17 upgrade.");
        }

        // Add the ability to set the snooze duration per alarm
        if (oldVersion < 18) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.SNOOZE_DURATION, "INTEGER NOT NULL DEFAULT 10");
            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.SNOOZE_DURATION, "INTEGER NOT NULL DEFAULT 10");

            LogUtils.i("Added snoozeDuration column for version 18 upgrade.");
        }

        // Add the ability to set the auto silence duration per alarm
        if (oldVersion < 19) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION, "INTEGER NOT NULL DEFAULT 10");
            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.AUTO_SILENCE_DURATION, "INTEGER NOT NULL DEFAULT 10");

            LogUtils.i("Added autoSilenceDuration column for version 19 upgrade.");
        }

        // Add the ability to set the alarm volume per alarm
        if (oldVersion < 20) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.ALARM_VOLUME, "INTEGER NOT NULL DEFAULT 11");
            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.ALARM_VOLUME, "INTEGER NOT NULL DEFAULT 11");

            LogUtils.i("Added alarmVolume column for version 20 upgrade.");
        }

        // Remove "Dismiss alarm when ringtone ends", "Alarm snooze action" and "Increasing volume"
        if (oldVersion < 21) {
            LogUtils.i("Copying alarms to temporary table");
            final String TEMP_ALARMS_TABLE_NAME = ALARMS_TABLE_NAME + "_temp";
            final String TEMP_INSTANCES_TABLE_NAME = INSTANCES_TABLE_NAME + "_temp";
            createAlarmsTable(db, TEMP_ALARMS_TABLE_NAME);
            createInstanceTable(db, TEMP_INSTANCES_TABLE_NAME);
            final String[] OLD_TABLE_COLUMNS = {
                ClockContract.AlarmsColumns._ID,
                ClockContract.AlarmsColumns.YEAR,
                ClockContract.AlarmsColumns.MONTH,
                ClockContract.AlarmsColumns.DAY,
                ClockContract.AlarmsColumns.HOUR,
                ClockContract.AlarmsColumns.MINUTES,
                ClockContract.AlarmsColumns.DAYS_OF_WEEK,
                ClockContract.AlarmsColumns.ENABLED,
                ClockContract.AlarmsColumns.VIBRATE,
                ClockContract.AlarmsColumns.FLASH,
                ClockContract.AlarmsColumns.LABEL,
                ClockContract.AlarmsColumns.RINGTONE,
                ClockContract.AlarmsColumns.DELETE_AFTER_USE,
                ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION,
                ClockContract.AlarmsColumns.SNOOZE_DURATION,
                ClockContract.AlarmsColumns.CRESCENDO_DURATION,
                ClockContract.AlarmsColumns.ALARM_VOLUME
            };

            try (Cursor cursor = db.query(ALARMS_TABLE_NAME, OLD_TABLE_COLUMNS,
                null, null, null, null, null)) {
                final Calendar currentTime = Calendar.getInstance();
                while (cursor.moveToNext()) {
                    final Alarm alarm = new Alarm(cursor);
                    // Save new version of alarm and create alarm instance for it
                    db.insert(TEMP_ALARMS_TABLE_NAME, null, alarm.createContentValues());
                    if (alarm.enabled) {
                        AlarmInstance newInstance = alarm.createInstanceAfter(currentTime);
                        db.insert(TEMP_INSTANCES_TABLE_NAME, null,
                            newInstance.createContentValues());
                    }
                }
            }
            db.execSQL("DROP TABLE IF EXISTS " + ALARMS_TABLE_NAME + ";");
            db.execSQL("DROP TABLE IF EXISTS " + INSTANCES_TABLE_NAME + ";");
            db.execSQL("ALTER TABLE " + TEMP_ALARMS_TABLE_NAME + " RENAME TO " + ALARMS_TABLE_NAME + ";");
            db.execSQL("ALTER TABLE " + TEMP_INSTANCES_TABLE_NAME + " RENAME TO " + INSTANCES_TABLE_NAME + ";");

            LogUtils.i("dismissAlarmWhenRingtoneEnds, alarmSnoozeActions and increasingVolume " +
                "columns removed for version 21 upgrade.");
        }

        if (oldVersion < 22) {
            // Convert the auto silence duration into seconds
            db.execSQL("UPDATE " + ALARMS_TABLE_NAME +
                " SET " + ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION +
                " = " + ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION + " * 60 " +
                "WHERE " + ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION + " > 0");

            db.execSQL("UPDATE " + INSTANCES_TABLE_NAME +
                " SET " + ClockContract.InstancesColumns.AUTO_SILENCE_DURATION +
                " = " + ClockContract.InstancesColumns.AUTO_SILENCE_DURATION + " * 60 " +
                "WHERE " + ClockContract.InstancesColumns.AUTO_SILENCE_DURATION + " > 0");

            // Add columns related to the “Repeat missed alarms” feature
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.MISSED_ALARM_REPEAT_LIMIT,
                "INTEGER NOT NULL DEFAULT -1");

            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_COUNT,
                "INTEGER NOT NULL DEFAULT 0");

            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_LIMIT,
                "INTEGER NOT NULL DEFAULT -1");

            LogUtils.i("Migrating autoSilenceDuration values from minutes to seconds and " +
                "added missed_alarm_repeat_count + missed_alarm_repeat_limit columns for version 22 upgrade.");
        }

        if (oldVersion < 23) {
            // Add columns related to the "Vibration pattern" feature
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.VIBRATION_PATTERN,
                "TEXT NOT NULL DEFAULT 'default'");

            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.VIBRATION_PATTERN,
                "TEXT NOT NULL DEFAULT 'default'");

            LogUtils.i("vibrationPattern column added for version 23 upgrade.");
        }

        if (oldVersion < 24) {
            // Add columns related to the "synchronization of alarms by label" feature
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.SYNC_BY_LABEL,
                "INTEGER NOT NULL DEFAULT 0");

            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.SYNC_BY_LABEL,
                "INTEGER NOT NULL DEFAULT 0");

            LogUtils.i("syncByLabel column added for version 24 upgrade.");
        }

        if (oldVersion < 25) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.MANUAL_SORT_ORDER,
                "INTEGER NOT NULL DEFAULT 0");

            LogUtils.i("manualSortOrder column added for version 25 upgrade.");
        }

        if (oldVersion < 26) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.PAUSE_START_DATE, "INTEGER NOT NULL DEFAULT 0");

            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.PAUSE_END_DATE, "INTEGER NOT NULL DEFAULT 0");

            LogUtils.i("pauseStartDate and pauseEndDate columns added for version 26 upgrade.");
        }

        if (oldVersion < 27) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.BACKGROUND_IMAGE, "TEXT NOT NULL DEFAULT ''");

            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.BLUR_INTENSITY, "INTEGER NOT NULL DEFAULT 0");

            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.MATH_HARDNESS_LEVEL, "TEXT NOT NULL DEFAULT 'off'");

            LogUtils.i("backgroundImage + blurIntensity + mathHardnessLevel columns added for version 27 upgrade.");
        }

        if (oldVersion < 28) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.LOCK, "INTEGER NOT NULL DEFAULT 0");

            LogUtils.i("lock column added for version 28 upgrade.");
        }

        if (oldVersion < 29) {
            ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.TIMEZONE, "TEXT DEFAULT ''");

            ensureColumn(db, INSTANCES_TABLE_NAME, ClockContract.InstancesColumns.TIMEZONE, "TEXT DEFAULT ''");

            LogUtils.i("timezone column added for version 29 upgrade.");
        }

        // Versions 30-33 were used by both upstream and earlier multi-date previews. Repair
        // the final schema by checking each column instead of trusting the database version:
        // matching version numbers did not guarantee matching schemas.
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.CATEGORY_IDS, "TEXT NOT NULL DEFAULT ',0,'");
        createCategoriesTable(db);
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.TASK_NAME, "TEXT NOT NULL DEFAULT ''");
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.TASK_URL, "TEXT NOT NULL DEFAULT ''");
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.DISABLE_DND, "INTEGER NOT NULL DEFAULT 0");
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.COMBINED_DAYS, "TEXT NOT NULL DEFAULT ''");
        ensureColumn(db, ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.LOCK, "INTEGER NOT NULL DEFAULT 0");

        if (oldVersion < 35 && currentVersion >= 35) {
            cleanupDateOverrides(db);
        }
    }

    private static void cleanupDateOverrides(@NonNull SQLiteDatabase db) {
        String id = ClockContract.AlarmsColumns._ID;
        String combinedDays = ClockContract.AlarmsColumns.COMBINED_DAYS;
        String weekdays = ClockContract.AlarmsColumns.DAYS_OF_WEEK;
        try (Cursor cursor = db.query(ALARMS_TABLE_NAME, new String[]{id, weekdays, combinedDays},
            null, null, null, null, id)) {
            while (cursor.moveToNext()) {
                CombinedDays stored = CombinedDays.fromJson(cursor.getString(2));
                CombinedDays cleaned = stored.cleanup(Weekdays.fromBits(cursor.getInt(1)));
                if (!cleaned.equals(stored)) {
                    ContentValues values = new ContentValues();
                    values.put(combinedDays, cleaned.toJson());
                    db.update(ALARMS_TABLE_NAME, values, id + " = ?", new String[]{cursor.getString(0)});
                }
            }
        }
    }

    private static void ensureColumn(@NonNull SQLiteDatabase db, @NonNull String table, @NonNull String column,
                                     @NonNull String definition) {
        if (!columnExists(db, table, column)) {
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition + ";");
            LogUtils.i("Added missing %s column to %s", column, table);
        }
    }

    private static boolean columnExists(@NonNull SQLiteDatabase db, @NonNull String table, @NonNull String column) {
        try (Cursor cursor = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (cursor.moveToNext()) {
                if (column.equals(cursor.getString(cursor.getColumnIndexOrThrow("name")))) {
                    return true;
                }
            }
        }
        return false;
    }

    long fixAlarmInsert(@Nullable ContentValues values) {
        // Why are we doing this? Is this not a programming bug if we try to
        // insert an already used id?
        final SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        long rowId;
        try {
            // Check if we are trying to re-use an existing id.
            final ContentValues nonNullValues = values != null ? values : new ContentValues();
            final Object value = nonNullValues.get(ClockContract.AlarmsColumns._ID);
            if (value != null) {
                long id = (Long) value;
                if (id > -1) {
                    final String[] columns = {ClockContract.AlarmsColumns._ID};
                    final String selection = ClockContract.AlarmsColumns._ID + " = ?";
                    final String[] selectionArgs = {String.valueOf(id)};
                    try (Cursor cursor = db.query(ALARMS_TABLE_NAME, columns, selection, selectionArgs, null, null, null)) {
                        if (cursor.moveToFirst()) {
                            // Record exists. Remove the id so sqlite can generate a new one.
                            nonNullValues.putNull(ClockContract.AlarmsColumns._ID);
                        }
                    }
                }
            }

            rowId = db.insert(ALARMS_TABLE_NAME, ClockContract.AlarmsColumns.RINGTONE, nonNullValues);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (rowId < 0) {
            throw new SQLException("Failed to insert row");
        }
        LogUtils.v("Added alarm rowId = " + rowId);

        return rowId;
    }
}
