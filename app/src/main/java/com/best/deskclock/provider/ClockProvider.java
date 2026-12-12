/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.provider;

import static com.best.deskclock.provider.ClockContract.AlarmsColumns;
import static com.best.deskclock.provider.ClockContract.InstancesColumns;
import static com.best.deskclock.provider.ClockDatabaseHelper.ALARMS_TABLE_NAME;
import static com.best.deskclock.provider.ClockDatabaseHelper.INSTANCES_TABLE_NAME;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteQueryBuilder;
import android.net.Uri;
import android.text.TextUtils;
import android.util.ArrayMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.utils.LogUtils;

import java.util.Map;
import java.util.Objects;

public class ClockProvider extends ContentProvider {

    private static final int ALARMS = 1;
    private static final int ALARMS_ID = 2;
    private static final int INSTANCES = 3;
    private static final int INSTANCES_ID = 4;
    private static final int ALARMS_WITH_INSTANCES = 5;
    private static final int CATEGORIES = 6;
    private static final int CATEGORIES_ID = 7;
    public static final int SYNCED_LABELS_ID = 8;

    /**
     * Projection map used by query for snoozed alarms.
     */
    private static final Map<String, String> sAlarmsWithInstancesProjection = new ArrayMap<>();

    private static final String ALARM_JOIN_INSTANCE_TABLE_STATEMENT =
        ALARMS_TABLE_NAME + " LEFT JOIN " + INSTANCES_TABLE_NAME + " ON (" +
            ALARMS_TABLE_NAME + "." + AlarmsColumns._ID + " = " + InstancesColumns.ALARM_ID + ")";

    private static final String ALARM_JOIN_INSTANCE_WHERE_STATEMENT =
        INSTANCES_TABLE_NAME + "." + InstancesColumns._ID + " IS NULL OR " +
            INSTANCES_TABLE_NAME + "." + InstancesColumns._ID + " = (" +
            "SELECT " + InstancesColumns._ID +
            " FROM " + INSTANCES_TABLE_NAME +
            " WHERE " + InstancesColumns.ALARM_ID +
            " = " + ALARMS_TABLE_NAME + "." + AlarmsColumns._ID +
            " ORDER BY " + InstancesColumns.ALARM_STATE + ", " +
            InstancesColumns.YEAR + ", " + InstancesColumns.MONTH + ", " +
            InstancesColumns.DAY + " LIMIT 1)";

    public static final Uri SYNCED_LABELS_URI = Uri.withAppendedPath(AlarmsColumns.CONTENT_URI, "synced_labels");

    private static final UriMatcher sURIMatcher = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns._ID,
            ALARMS_TABLE_NAME + "." + AlarmsColumns._ID);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.YEAR,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.YEAR);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.MONTH,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.MONTH);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.DAY,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.DAY);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.HOUR,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.HOUR);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.MINUTES,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.MINUTES);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.DAYS_OF_WEEK,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.DAYS_OF_WEEK);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.ENABLED,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.ENABLED);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.VIBRATE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.VIBRATE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.VIBRATION_PATTERN,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.VIBRATION_PATTERN);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.FLASH,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.FLASH);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.LABEL,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.LABEL);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.SYNC_BY_LABEL,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.SYNC_BY_LABEL);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.RINGTONE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.RINGTONE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.DELETE_AFTER_USE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.DELETE_AFTER_USE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.AUTO_SILENCE_DURATION,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.AUTO_SILENCE_DURATION);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.SNOOZE_DURATION,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.SNOOZE_DURATION);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.MISSED_ALARM_REPEAT_LIMIT,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.MISSED_ALARM_REPEAT_LIMIT);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.CRESCENDO_DURATION,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.CRESCENDO_DURATION);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.ALARM_VOLUME,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.ALARM_VOLUME);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.MANUAL_SORT_ORDER,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.MANUAL_SORT_ORDER);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.PAUSE_START_DATE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.PAUSE_START_DATE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.PAUSE_END_DATE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.PAUSE_END_DATE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.BACKGROUND_IMAGE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.BACKGROUND_IMAGE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.BLUR_INTENSITY,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.BLUR_INTENSITY);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.MATH_HARDNESS_LEVEL,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.MATH_HARDNESS_LEVEL);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.LOCK,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.LOCK);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.TIMEZONE,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.TIMEZONE);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.CATEGORY_IDS,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.CATEGORY_IDS);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.TASK_NAME,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.TASK_NAME);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.TASK_URL,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.TASK_URL);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.DISABLE_DND,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.DISABLE_DND);
        sAlarmsWithInstancesProjection.put(ALARMS_TABLE_NAME + "." + AlarmsColumns.SKIP_MISSED_ALARM_NOTIFICATION,
            ALARMS_TABLE_NAME + "." + AlarmsColumns.SKIP_MISSED_ALARM_NOTIFICATION);

        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.ALARM_STATE,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.ALARM_STATE);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns._ID,
            INSTANCES_TABLE_NAME + "." + InstancesColumns._ID);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.YEAR,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.YEAR);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.MONTH,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.MONTH);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.DAY,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.DAY);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.HOUR,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.HOUR);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.MINUTES,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.MINUTES);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.LABEL,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.LABEL);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.SYNC_BY_LABEL,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.SYNC_BY_LABEL);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.VIBRATE,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.VIBRATE);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.VIBRATION_PATTERN,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.VIBRATION_PATTERN);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.FLASH,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.FLASH);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.AUTO_SILENCE_DURATION,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.AUTO_SILENCE_DURATION);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.SNOOZE_DURATION,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.SNOOZE_DURATION);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.MISSED_ALARM_REPEAT_COUNT,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.MISSED_ALARM_REPEAT_COUNT);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.MISSED_ALARM_REPEAT_LIMIT,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.MISSED_ALARM_REPEAT_LIMIT);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.CRESCENDO_DURATION,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.CRESCENDO_DURATION);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.ALARM_VOLUME,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.ALARM_VOLUME);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.TIMEZONE,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.TIMEZONE);
        sAlarmsWithInstancesProjection.put(INSTANCES_TABLE_NAME + "." + InstancesColumns.SKIP_MISSED_ALARM_NOTIFICATION,
            INSTANCES_TABLE_NAME + "." + InstancesColumns.SKIP_MISSED_ALARM_NOTIFICATION);
    }

    static {
        sURIMatcher.addURI(ClockContract.AUTHORITY, "alarms", ALARMS);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "alarms/#", ALARMS_ID);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "instances", INSTANCES);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "instances/#", INSTANCES_ID);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "alarms_with_instances", ALARMS_WITH_INSTANCES);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "categories", CATEGORIES);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "categories/#", CATEGORIES_ID);
        sURIMatcher.addURI(ClockContract.AUTHORITY, "alarms/synced_labels", SYNCED_LABELS_ID);
    }

    private ClockDatabaseHelper mOpenHelper;

    public ClockProvider() {
    }

    @Override
    public boolean onCreate() {
        final Context context = getContext();

        if (context == null) {
            LogUtils.wtf("Context is null, cannot create device protected storage context.");
            return false;
        }

        final Context storageContext = context.createDeviceProtectedStorageContext();

        // Migrate the existing database into device protected storage.
        if (!storageContext.moveDatabaseFrom(context, ClockDatabaseHelper.DATABASE_NAME)) {
            LogUtils.wtf("Failed to migrate database: %s", ClockDatabaseHelper.DATABASE_NAME);
        }

        mOpenHelper = new ClockDatabaseHelper(storageContext);
        return true;
    }

    @Override
    @Nullable
    public Cursor query(@NonNull Uri uri, @Nullable String[] projectionIn, @Nullable String selection, @Nullable String[] selectionArgs,
                        @Nullable String sort) {

        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        SQLiteDatabase db = mOpenHelper.getReadableDatabase();

        // Generate the body of the query
        int match = sURIMatcher.match(uri);
        switch (match) {
            case ALARMS -> qb.setTables(ALARMS_TABLE_NAME);

            case ALARMS_ID -> {
                qb.setTables(ALARMS_TABLE_NAME);
                qb.appendWhere(AlarmsColumns._ID + "=");
                qb.appendWhere(Objects.requireNonNull(uri.getLastPathSegment()));
            }

            case INSTANCES -> qb.setTables(INSTANCES_TABLE_NAME);

            case INSTANCES_ID -> {
                qb.setTables(INSTANCES_TABLE_NAME);
                qb.appendWhere(InstancesColumns._ID + "=");
                qb.appendWhere(Objects.requireNonNull(uri.getLastPathSegment()));
            }

            case ALARMS_WITH_INSTANCES -> {
                qb.setTables(ALARM_JOIN_INSTANCE_TABLE_STATEMENT);
                qb.appendWhere(ALARM_JOIN_INSTANCE_WHERE_STATEMENT);
                qb.setProjectionMap(sAlarmsWithInstancesProjection);
            }

            case CATEGORIES -> qb.setTables(ClockDatabaseHelper.CATEGORIES_TABLE_NAME);

            case CATEGORIES_ID -> {
                qb.setTables(ClockDatabaseHelper.CATEGORIES_TABLE_NAME);
                qb.appendWhere(ClockContract.CategoryColumns._ID + "=");
                qb.appendWhere(Objects.requireNonNull(uri.getLastPathSegment()));
            }

            case SYNCED_LABELS_ID -> {
                Cursor ret = db.rawQuery(
                    "SELECT " + AlarmsColumns.LABEL
                        + " FROM " + ALARMS_TABLE_NAME
                        + " WHERE " + AlarmsColumns.SYNC_BY_LABEL + "=?"
                        + " AND " + AlarmsColumns.LABEL + " IS NOT NULL"
                        + " AND " + AlarmsColumns.LABEL + " != ?"
                        + " GROUP BY " + AlarmsColumns.LABEL
                        + " HAVING COUNT(*) >= 2",
                    new String[]{"1", ""}
                );

                ret.setNotificationUri(Objects.requireNonNull(getContext()).getContentResolver(), uri);
                return ret;
            }

            default -> throw new IllegalArgumentException("Unknown URI " + uri);
        }

        Cursor ret = qb.query(db, projectionIn, selection, selectionArgs, null, null, sort);

        if (ret == null) {
            LogUtils.e("Alarms.query: failed");
        } else {
            ret.setNotificationUri(Objects.requireNonNull(getContext()).getContentResolver(), uri);
        }

        return ret;
    }

    @Override
    @Nullable
    public String getType(@NonNull Uri uri) {
        int match = sURIMatcher.match(uri);
        return switch (match) {
            case ALARMS -> "vnd.android.cursor.dir/alarms";
            case ALARMS_ID -> "vnd.android.cursor.item/alarms";
            case INSTANCES -> "vnd.android.cursor.dir/instances";
            case INSTANCES_ID -> "vnd.android.cursor.item/instances";
            case CATEGORIES -> "vnd.android.cursor.dir/categories";
            case CATEGORIES_ID -> "vnd.android.cursor.item/categories";
            case SYNCED_LABELS_ID -> "vnd.android.cursor.dir/synced_labels";
            default -> throw new IllegalArgumentException("Unknown URI");
        };
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String where, @Nullable String[] whereArgs) {
        int count;
        String id = null;
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();

        switch (sURIMatcher.match(uri)) {
            case ALARMS -> count = db.update(ALARMS_TABLE_NAME, values, where, whereArgs);

            case ALARMS_ID -> {
                id = uri.getLastPathSegment();
                count = db.update(ALARMS_TABLE_NAME, values, AlarmsColumns._ID + "=" + id, null);
            }

            case INSTANCES_ID -> {
                id = uri.getLastPathSegment();
                count = db.update(INSTANCES_TABLE_NAME, values, InstancesColumns._ID + "=" + id, null);
            }

            case CATEGORIES_ID -> {
                id = uri.getLastPathSegment();
                count = db.update(ClockDatabaseHelper.CATEGORIES_TABLE_NAME, values,
                    ClockContract.CategoryColumns._ID + "=" + id, null);
            }

            default -> throw new UnsupportedOperationException("Cannot update URI: " + uri);
        }

        LogUtils.v("*** notifyChange() id: " + id + " url " + uri);
        notifyChange(uri);
        return count;
    }

    @Override
    @Nullable
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues initialValues) {
        long rowId;
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        rowId = switch (sURIMatcher.match(uri)) {
            case ALARMS -> mOpenHelper.fixAlarmInsert(initialValues);
            case INSTANCES -> db.insert(INSTANCES_TABLE_NAME, null, initialValues);
            case CATEGORIES -> db.insert(ClockDatabaseHelper.CATEGORIES_TABLE_NAME, null, initialValues);
            default -> throw new IllegalArgumentException("Cannot insert from URI: " + uri);
        };

        Uri uriResult = ContentUris.withAppendedId(uri, rowId);
        notifyChange(uriResult);
        return uriResult;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String where, @Nullable String[] whereArgs) {
        int count;
        String primaryKey;
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        switch (sURIMatcher.match(uri)) {
            case ALARMS -> count = db.delete(ALARMS_TABLE_NAME, where, whereArgs);

            case ALARMS_ID -> {
                primaryKey = uri.getLastPathSegment();
                if (TextUtils.isEmpty(where)) {
                    where = AlarmsColumns._ID + "=" + primaryKey;
                } else {
                    where = AlarmsColumns._ID + "=" + primaryKey + " AND (" + where + ")";
                }
                count = db.delete(ALARMS_TABLE_NAME, where, whereArgs);
            }

            case INSTANCES -> count = db.delete(INSTANCES_TABLE_NAME, where, whereArgs);

            case INSTANCES_ID -> {
                primaryKey = uri.getLastPathSegment();
                if (TextUtils.isEmpty(where)) {
                    where = InstancesColumns._ID + "=" + primaryKey;
                } else {
                    where = InstancesColumns._ID + "=" + primaryKey + " AND (" + where + ")";
                }
                count = db.delete(INSTANCES_TABLE_NAME, where, whereArgs);
            }

            case CATEGORIES -> count = db.delete(ClockDatabaseHelper.CATEGORIES_TABLE_NAME, where, whereArgs);

            case CATEGORIES_ID -> {
                primaryKey = uri.getLastPathSegment();
                if (TextUtils.isEmpty(where)) {
                    where = ClockContract.CategoryColumns._ID + "=" + primaryKey;
                } else {
                    where = ClockContract.CategoryColumns._ID + "=" + primaryKey + " AND (" + where + ")";
                }
                count = db.delete(ClockDatabaseHelper.CATEGORIES_TABLE_NAME, where, whereArgs);
            }
            default -> throw new IllegalArgumentException("Cannot delete from URI: " + uri);
        }

        notifyChange(uri);

        return count;
    }

    /**
     * Notify affected URIs of changes.
     */
    private void notifyChange(@NonNull Uri uri) {
        final Context context = getContext();
        if (context != null) {
            final ContentResolver resolver = context.getContentResolver();
            resolver.notifyChange(uri, null);

            final int match = sURIMatcher.match(uri);
            if (match == ALARMS || match == INSTANCES || match == ALARMS_ID || match == INSTANCES_ID) {
                resolver.notifyChange(AlarmsColumns.ALARMS_WITH_INSTANCES_URI, null);
            }
        }
    }
}
