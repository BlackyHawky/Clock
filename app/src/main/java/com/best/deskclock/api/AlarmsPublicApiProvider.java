// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.api;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;
import java.util.List;

/**
 * Public API exposing alarms to authorized installed apps.
 * Read + controlled write (create/update/delete) without exposing the internal DB schema.
 */
public class AlarmsPublicApiProvider extends ContentProvider {

    private static final LogUtils.Logger LOGGER = new LogUtils.Logger("AlarmsPublicApi");

    public static final String AUTHORITY_SUFFIX = ".alarms.api";
    public static final String PATH_ALARMS = "alarms";

    public static final String COL_ID = "id";
    public static final String COL_HOUR = "hour";
    public static final String COL_MINUTES = "minutes";
    public static final String COL_ENABLED = "enabled";
    public static final String COL_LABEL = "label";
    public static final String COL_DAYS_OF_WEEK = "days_of_week";
    public static final String COL_VIBRATE = "vibrate";
    public static final String COL_RINGTONE = "ringtone";
    public static final String COL_DELETE_AFTER_USE = "delete_after_use";

    private static final String[] COLUMNS = {
            COL_ID, COL_HOUR, COL_MINUTES, COL_ENABLED, COL_LABEL,
            COL_DAYS_OF_WEEK, COL_VIBRATE, COL_RINGTONE, COL_DELETE_AFTER_USE
    };

    private static final int CODE_ALARMS = 1;
    private static final int CODE_ALARM_ID = 2;

    private UriMatcher mUriMatcher;
    private String mAuthority;

    @Override
    public boolean onCreate() {
        if (getContext() == null) {
            return false;
        }
        mAuthority = getContext().getPackageName() + AUTHORITY_SUFFIX;
        mUriMatcher = new UriMatcher(UriMatcher.NO_MATCH);
        mUriMatcher.addURI(mAuthority, PATH_ALARMS, CODE_ALARMS);
        mUriMatcher.addURI(mAuthority, PATH_ALARMS + "/#", CODE_ALARM_ID);
        return true;
    }

    private void requireAuthorized() {
        Context context = getContext();
        if (context == null) {
            throw new SecurityException("No context");
        }
        if (!AlarmApiAccessStore.isCallerAllowed(context)) {
            String caller = AlarmApiAccessStore.describeCaller(context);
            LOGGER.w("Denied alarms API access to " + caller);
            throw new SecurityException("App not authorized to access alarms API: " + caller);
        }
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        requireAuthorized();
        Context context = getContext();
        if (context == null) throw new SecurityException("No context");

        int match = mUriMatcher.match(uri);
        if (match != CODE_ALARMS && match != CODE_ALARM_ID) {
            throw new IllegalArgumentException("Unknown URI: " + uri);
        }

        List<Alarm> alarms = Alarm.getAlarms(context.getContentResolver(), null, (String[]) null);
        MatrixCursor cursor = new MatrixCursor(COLUMNS);
        for (Alarm alarm : alarms) {
            if (match == CODE_ALARM_ID) {
                String idSegment = uri.getLastPathSegment();
                if (idSegment == null || alarm.id != Long.parseLong(idSegment)) {
                    continue;
                }
            }
            cursor.addRow(new Object[]{
                    alarm.id,
                    alarm.hour,
                    alarm.minutes,
                    alarm.enabled ? 1 : 0,
                    alarm.label,
                    alarm.daysOfWeek.getBits(),
                    alarm.vibrate ? 1 : 0,
                    alarm.alert == null ? null : alarm.alert.toString(),
                    alarm.deleteAfterUse ? 1 : 0
            });
        }
        LOGGER.i("Alarms API query by " + AlarmApiAccessStore.describeCaller(context)
                + " uri=" + uri + " rows=" + cursor.getCount());
        return cursor;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        int match = mUriMatcher.match(uri);
        if (match == CODE_ALARMS) return "vnd.android.cursor.dir/vnd." + mAuthority + ".alarm";
        if (match == CODE_ALARM_ID) return "vnd.android.cursor.item/vnd." + mAuthority + ".alarm";
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        requireAuthorized();
        Context context = getContext();
        if (context == null) throw new SecurityException("No context");
        if (mUriMatcher.match(uri) != CODE_ALARMS) {
            throw new IllegalArgumentException("Insert supported only at /alarms: " + uri);
        }
        if (values == null) throw new IllegalArgumentException("values required");

        Alarm alarm = new Alarm();
        applyValues(alarm, values, true);
        alarm.addAlarm(context.getContentResolver());
        scheduleAlarm(context, alarm);
        LOGGER.i("Alarms API insert by " + AlarmApiAccessStore.describeCaller(context) + " id=" + alarm.id);
        return ContentUris.withAppendedId(uri, alarm.id);
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        requireAuthorized();
        Context context = getContext();
        if (context == null) throw new SecurityException("No context");
        int match = mUriMatcher.match(uri);
        int deleted = 0;

        if (match == CODE_ALARM_ID) {
            long id = Long.parseLong(String.valueOf(uri.getLastPathSegment()));
            deleted = deleteOne(context, id) ? 1 : 0;
        } else if (match == CODE_ALARMS) {
            // delete all or by id selection
            List<Alarm> alarms = Alarm.getAlarms(context.getContentResolver(), selection, selectionArgs);
            for (Alarm alarm : alarms) {
                if (deleteOne(context, alarm.id)) deleted++;
            }
        } else {
            throw new IllegalArgumentException("Unknown URI: " + uri);
        }
        LOGGER.i("Alarms API delete by " + AlarmApiAccessStore.describeCaller(context)
                + " uri=" + uri + " deleted=" + deleted);
        return deleted;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        requireAuthorized();
        Context context = getContext();
        if (context == null) throw new SecurityException("No context");
        if (values == null) throw new IllegalArgumentException("values required");
        int match = mUriMatcher.match(uri);
        int updated = 0;

        if (match == CODE_ALARM_ID) {
            long id = Long.parseLong(String.valueOf(uri.getLastPathSegment()));
            updated = updateOne(context, id, values) ? 1 : 0;
        } else if (match == CODE_ALARMS) {
            List<Alarm> alarms = Alarm.getAlarms(context.getContentResolver(), selection, selectionArgs);
            for (Alarm alarm : alarms) {
                if (updateOne(context, alarm.id, values)) updated++;
            }
        } else {
            throw new IllegalArgumentException("Unknown URI: " + uri);
        }
        LOGGER.i("Alarms API update by " + AlarmApiAccessStore.describeCaller(context)
                + " uri=" + uri + " updated=" + updated);
        return updated;
    }

    private boolean deleteOne(@NonNull Context context, long id) {
        SharedPreferences prefs = getDefaultSharedPreferences(context);
        AlarmStateManager.deleteAllInstances(context, prefs, id);
        return Alarm.deleteAlarm(context.getContentResolver(), id);
    }

    private boolean updateOne(@NonNull Context context, long id, @NonNull ContentValues values) {
        Alarm alarm = Alarm.getAlarm(context.getContentResolver(), id);
        if (alarm == null) return false;
        applyValues(alarm, values, false);
        alarm.updateAlarm(context.getContentResolver());
        SharedPreferences prefs = getDefaultSharedPreferences(context);
        AlarmStateManager.deleteAllInstances(context, prefs, alarm.id);
        if (alarm.enabled) {
            scheduleAlarm(context, alarm);
        }
        return true;
    }

    private void applyValues(@NonNull Alarm alarm, @NonNull ContentValues values, boolean isCreate) {
        if (values.containsKey(COL_HOUR)) alarm.hour = getInt(values, COL_HOUR, alarm.hour);
        if (values.containsKey(COL_MINUTES)) alarm.minutes = getInt(values, COL_MINUTES, alarm.minutes);
        if (values.containsKey(COL_ENABLED)) alarm.enabled = getInt(values, COL_ENABLED, alarm.enabled ? 1 : 0) != 0;
        if (values.containsKey(COL_LABEL)) alarm.label = values.getAsString(COL_LABEL);
        if (values.containsKey(COL_DAYS_OF_WEEK)) {
            alarm.daysOfWeek = Weekdays.fromBits(getInt(values, COL_DAYS_OF_WEEK, alarm.daysOfWeek.getBits()));
        }
        if (values.containsKey(COL_VIBRATE)) alarm.vibrate = getInt(values, COL_VIBRATE, alarm.vibrate ? 1 : 0) != 0;
        if (values.containsKey(COL_DELETE_AFTER_USE)) {
            alarm.deleteAfterUse = getInt(values, COL_DELETE_AFTER_USE, alarm.deleteAfterUse ? 1 : 0) != 0;
        }
        if (values.containsKey(COL_RINGTONE)) {
            String ringtone = values.getAsString(COL_RINGTONE);
            alarm.alert = ringtone == null ? null : Uri.parse(ringtone);
        }

        if (isCreate) {
            if (!values.containsKey(COL_ENABLED)) alarm.enabled = true;
            // basic validation
            if (alarm.hour < 0 || alarm.hour > 23) throw new IllegalArgumentException("Invalid hour");
            if (alarm.minutes < 0 || alarm.minutes > 59) throw new IllegalArgumentException("Invalid minutes");
        }
    }

    private int getInt(@NonNull ContentValues values, @NonNull String key, int def) {
        Integer v = values.getAsInteger(key);
        return v == null ? def : v;
    }

    private void scheduleAlarm(@NonNull Context context, @NonNull Alarm alarm) {
        if (!alarm.enabled) return;
        Calendar now = DataModel.getDataModel().getCalendar();
        AlarmInstance instance = alarm.createInstanceAfter(now);
        if (instance == null) return;
        instance.addInstance(context.getContentResolver());
        AlarmStateManager.registerInstance(context, getDefaultSharedPreferences(context), instance, true);
    }
}
