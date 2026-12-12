package com.qwibbler.salarm.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import com.qwibbler.salarm.salah.SalahUtils;
import com.qwibbler.salarm.utils.LogUtils;
import com.qwibbler.salarm.utils.SdkUtils;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Receiver that handles boundary updates for Salah widgets.
 * Schedules alarms only for prayer transitions while utilizing native
 * Chronometer rendering for continuous countdowns without background wakeups.
 */
public class SalahWidgetUpdateReceiver extends BroadcastReceiver {

    public static final String ACTION_MINUTE_UPDATE = "com.qwibbler.salarm.SALAH_MINUTE_UPDATE";
    private static final long DEBOUNCE_INTERVAL_MS = 500L;
    private static final AtomicLong sLastUpdateTimestamp = new AtomicLong(0);

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null) {
            LogUtils.i("SalahWidgetUpdateReceiver onReceive action: " + intent.getAction());
        }

        updateWidgetsAndSchedule(context);
    }

    public static void updateWidgetsAndSchedule(Context context) {
        updateWidgetsAndSchedule(context, false);
    }

    public static void updateWidgetsAndSchedule(Context context, boolean force) {
        long now = SystemClock.elapsedRealtime();
        long last = sLastUpdateTimestamp.get();
        if (!force && last != 0 && (now - last) < DEBOUNCE_INTERVAL_MS) {
            LogUtils.d("Skipping redundant prayer widget update (debounced)");
            return;
        }
        sLastUpdateTimestamp.set(now);

        updateWidgets(context);

        AppWidgetManager wm = AppWidgetManager.getInstance(context);
        int[] timelineIds = wm.getAppWidgetIds(new ComponentName(context, SalahTimelineWidgetProvider.class));
        int[] countdownIds = wm.getAppWidgetIds(new ComponentName(context, SalahCountdownWidgetProvider.class));

        // Reschedule for the next update if any Salah widget is active
        if (timelineIds.length > 0 || countdownIds.length > 0) {
            scheduleNextUpdate(context);
        }
    }

    public static void updateWidgets(Context context) {
        AppWidgetManager wm = AppWidgetManager.getInstance(context);

        // Update Timeline Widgets
        int[] timelineIds = wm.getAppWidgetIds(new ComponentName(context, SalahTimelineWidgetProvider.class));
        for (int id : timelineIds) {
            SalahTimelineWidgetProvider.updateAppWidget(context, wm, id);
        }

        // Update Countdown Widgets
        int[] countdownIds = wm.getAppWidgetIds(new ComponentName(context, SalahCountdownWidgetProvider.class));
        for (int id : countdownIds) {
            SalahCountdownWidgetProvider.updateAppWidget(context, wm, id);
        }
    }

    public static void scheduleNextUpdate(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent intent = new Intent(context, SalahWidgetUpdateReceiver.class);
        intent.setAction(ACTION_MINUTE_UPDATE);

        PendingIntent pi = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long now = System.currentTimeMillis();
        long nextPrayer = SalahUtils.getNextPrayerTime(context);
        if (nextPrayer <= now) {
            LogUtils.w("No future prayer time found for widget scheduling");
            return;
        }

        // Buffer 1 second after next prayer time so calculations flip cleanly to the next prayer
        long triggerAtMillis = nextPrayer + 1000;
        LogUtils.i("Scheduling next prayer widget update for prayer boundary in " + ((triggerAtMillis - now) / 1000) + "s");

        try {
            if (SdkUtils.isAtLeastAndroid6()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi);
            }
        } catch (SecurityException e) {
            LogUtils.w("Exact alarm permission denied for prayer widget update, falling back to setAndAllowWhileIdle", e);
            try {
                if (SdkUtils.isAtLeastAndroid6()) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi);
                }
            } catch (Exception ex) {
                LogUtils.e("Failed to schedule prayer widget update alarm", ex);
            }
        } catch (Exception e) {
            LogUtils.e("Failed to schedule prayer widget update alarm", e);
        }
    }

    public static void cancelUpdate(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        Intent intent = new Intent(context, SalahWidgetUpdateReceiver.class);
        intent.setAction(ACTION_MINUTE_UPDATE);

        PendingIntent pi = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }
}
