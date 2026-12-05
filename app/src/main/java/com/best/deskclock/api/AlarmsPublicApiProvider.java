// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.api;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.utils.LogUtils;

import java.util.List;

/**
 * Public read-only API exposing alarms to authorized installed apps.
 * This does NOT expose the internal database; it returns mapped alarm data.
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
            COL_ID,
            COL_HOUR,
            COL_MINUTES,
            COL_ENABLED,
            COL_LABEL,
            COL_DAYS_OF_WEEK,
            COL_VIBRATE,
            COL_RINGTONE,
            COL_DELETE_AFTER_USE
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

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        if (getContext() == null) {
            throw new SecurityException("No context");
        }
        if (!AlarmApiAccessStore.isCallerAllowed(getContext())) {
            String caller = AlarmApiAccessStore.describeCaller(getContext());
            LOGGER.w("Denied alarms API access to " + caller);
            throw new SecurityException("App not authorized to access alarms API: " + caller);
        }

        int match = mUriMatcher.match(uri);
        if (match != CODE_ALARMS && match != CODE_ALARM_ID) {
            throw new IllegalArgumentException("Unknown URI: " + uri);
        }

        List<Alarm> alarms = Alarm.getAlarms(getContext().getContentResolver(), null, (String[]) null);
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
        LOGGER.i("Alarms API query by " + AlarmApiAccessStore.describeCaller(getContext())
                + " uri=" + uri + " rows=" + cursor.getCount());
        return cursor;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        int match = mUriMatcher.match(uri);
        if (match == CODE_ALARMS) {
            return "vnd.android.cursor.dir/vnd." + mAuthority + ".alarm";
        }
        if (match == CODE_ALARM_ID) {
            return "vnd.android.cursor.item/vnd." + mAuthority + ".alarm";
        }
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        throw new UnsupportedOperationException("Read-only alarms API");
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only alarms API");
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only alarms API");
    }
}
