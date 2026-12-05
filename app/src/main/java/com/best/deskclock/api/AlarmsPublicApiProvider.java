// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.api;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import android.os.Looper;
import android.os.Handler;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import java.util.List;

public class AlarmsPublicApiProvider extends ContentProvider {
    public static final String AUTHORITY_SUFFIX = ".alarms.api";
    private static final String PATH = "alarms";
    private static final String[] COLS = {"id","hour","minutes","enabled","label","days_of_week","vibrate","ringtone","delete_after_use"};
    private static final int ALL = 1, ONE = 2;
    private UriMatcher mMatcher;
    private String mAuthority;

    @Override public boolean onCreate() {
        Context c = getContext(); if (c == null) return false;
        mAuthority = c.getPackageName() + AUTHORITY_SUFFIX;
        mMatcher = new UriMatcher(UriMatcher.NO_MATCH);
        mMatcher.addURI(mAuthority, PATH, ALL);
        mMatcher.addURI(mAuthority, PATH + "/#", ONE);
        return true;
    }


    private static <T> T runOnMain(java.util.concurrent.Callable<T> task) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { return task.call(); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }
        }
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicReference<T> out = new java.util.concurrent.atomic.AtomicReference<>();
        final java.util.concurrent.atomic.AtomicReference<Throwable> err = new java.util.concurrent.atomic.AtomicReference<>();
        new android.os.Handler(Looper.getMainLooper()).post(() -> {
            try { out.set(task.call()); } catch (Throwable t) { err.set(t); } finally { latch.countDown(); }
        });
        try { latch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new RuntimeException(e); }
        if (err.get() instanceof RuntimeException) throw (RuntimeException) err.get();
        if (err.get() != null) throw new RuntimeException(err.get());
        return out.get();
    }
    private Context ctx() { Context c = getContext(); if (c == null) throw new SecurityException("No context"); return c; }
    private void auth() {
        Context c = ctx();
        if (!AlarmApiAccessStore.isCallerAllowed(c))
            throw new SecurityException("App not authorized to access alarms API: " + AlarmApiAccessStore.describeCaller(c));
    }
    private static int i(ContentValues v, String k, int def) { Integer x = v == null ? null : v.getAsInteger(k); return x == null ? def : x; }
    private static void row(MatrixCursor cur, Alarm a) {
        cur.addRow(new Object[]{a.id, a.hour, a.minutes, a.enabled ? 1 : 0, a.label, a.daysOfWeek.getBits(), a.vibrate ? 1 : 0, a.alert == null ? null : a.alert.toString(), a.deleteAfterUse ? 1 : 0});
    }

    @Nullable @Override public Cursor query(@NonNull Uri uri, String[] p, String s, String[] a, String o) {
        auth(); Context c = ctx(); MatrixCursor cur = new MatrixCursor(COLS);
        int m = mMatcher.match(uri);
        final long token = Binder.clearCallingIdentity();
        try {
            runOnMain(() -> {
                if (m == ONE) { Alarm al = Alarm.getAlarm(c.getContentResolver(), ContentUris.parseId(uri)); if (al != null) row(cur, al); }
                else if (m == ALL) { for (Alarm al : Alarm.getAlarms(c.getContentResolver(), s, a)) row(cur, al); }
                else throw new IllegalArgumentException("Unknown URI: " + uri);
                return null;
            });
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return cur;
    }

    @Nullable @Override public String getType(@NonNull Uri uri) {
        int m = mMatcher.match(uri);
        return m == ALL ? "vnd.android.cursor.dir/vnd." + mAuthority + ".alarm" : m == ONE ? "vnd.android.cursor.item/vnd." + mAuthority + ".alarm" : null;
    }

    @Nullable @Override public Uri insert(@NonNull Uri uri, @Nullable ContentValues v) {
        auth(); Context c = ctx();
        if (mMatcher.match(uri) != ALL || v == null) throw new IllegalArgumentException("Invalid insert");
        final long token = Binder.clearCallingIdentity();
        try {
            Uri result = runOnMain(() -> {
                Alarm al = new Alarm(); apply(al, v, true); al.addAlarm(c.getContentResolver()); schedule(c, al);
                c.getContentResolver().notifyChange(uri, null);
                return ContentUris.withAppendedId(uri, al.id);
            });
            return result;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override public int delete(@NonNull Uri uri, String s, String[] a) {
        auth(); Context c = ctx(); int m = mMatcher.match(uri), n = 0;
        final long token = Binder.clearCallingIdentity();
        try {
            if (m == ONE) n = del(c, ContentUris.parseId(uri)) ? 1 : 0;
            else if (m == ALL) { for (Alarm al : Alarm.getAlarms(c.getContentResolver(), s, a)) if (del(c, al.id)) n++; }
            else throw new IllegalArgumentException("Unknown URI: " + uri);
            if (n > 0) c.getContentResolver().notifyChange(uri, null);
            return n;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override public int update(@NonNull Uri uri, ContentValues v, String s, String[] a) {
        auth(); Context c = ctx(); if (v == null) throw new IllegalArgumentException("values required");
        int m = mMatcher.match(uri), n = 0;
        final long token = Binder.clearCallingIdentity();
        try {
            if (m == ONE) n = upd(c, ContentUris.parseId(uri), v) ? 1 : 0;
            else if (m == ALL) { for (Alarm al : Alarm.getAlarms(c.getContentResolver(), s, a)) if (upd(c, al.id, v)) n++; }
            else throw new IllegalArgumentException("Unknown URI: " + uri);
            if (n > 0) c.getContentResolver().notifyChange(uri, null);
            return n;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private boolean del(Context c, long id) {
        return runOnMain(() -> {
            AlarmStateManager.deleteAllInstances(c, getDefaultSharedPreferences(c), id);
            return Alarm.deleteAlarm(c.getContentResolver(), id);
        });
    }

    private boolean upd(Context c, long id, ContentValues v) {
        return runOnMain(() -> {
            Alarm al = Alarm.getAlarm(c.getContentResolver(), id); if (al == null) return false;
            apply(al, v, false); al.updateAlarm(c.getContentResolver());
            AlarmStateManager.deleteAllInstances(c, getDefaultSharedPreferences(c), al.id);
            if (al.enabled) schedule(c, al);
            return true;
        });
    }

    private void apply(Alarm al, ContentValues v, boolean create) {
        if (v.containsKey("hour")) al.hour = i(v, "hour", al.hour);
        if (v.containsKey("minutes")) al.minutes = i(v, "minutes", al.minutes);
        if (v.containsKey("enabled")) al.enabled = i(v, "enabled", al.enabled ? 1 : 0) != 0;
        if (v.containsKey("label")) al.label = v.getAsString("label");
        if (v.containsKey("days_of_week")) al.daysOfWeek = Weekdays.fromBits(i(v, "days_of_week", al.daysOfWeek.getBits()));
        if (v.containsKey("vibrate")) al.vibrate = i(v, "vibrate", al.vibrate ? 1 : 0) != 0;
        if (v.containsKey("delete_after_use")) al.deleteAfterUse = i(v, "delete_after_use", al.deleteAfterUse ? 1 : 0) != 0;
        if (v.containsKey("ringtone")) { String r = v.getAsString("ringtone"); al.alert = r == null ? null : Uri.parse(r); }
        if (create) {
            if (!v.containsKey("enabled")) al.enabled = true;
            if (al.hour < 0 || al.hour > 23 || al.minutes < 0 || al.minutes > 59) throw new IllegalArgumentException("Invalid time");
        }
    }

    private void schedule(Context c, Alarm al) {
        if (!al.enabled) return;
        AlarmInstance inst = al.createInstanceAfter(DataModel.getDataModel().getCalendar());
        if (inst == null) return;
        inst.addInstance(c.getContentResolver());
        AlarmStateManager.registerInstance(c, getDefaultSharedPreferences(c), inst, true);
    }
}
