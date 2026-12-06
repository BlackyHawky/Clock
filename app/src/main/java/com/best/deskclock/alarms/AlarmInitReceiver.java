/*
 * Copyright (C) 2007 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.content.Intent.ACTION_APPLICATION_LOCALE_CHANGED;
import static android.content.Intent.ACTION_LOCALE_CHANGED;
import static android.content.Intent.ACTION_TIME_CHANGED;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager.WakeLock;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.KeepAliveService;
import com.best.deskclock.controller.Controller;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.util.Calendar;
import java.util.List;

public class AlarmInitReceiver extends BroadcastReceiver {

    private static final String ACTION_UPDATE_ALARM_STATUS = "org.codeaurora.poweroffalarm.action.UPDATE_ALARM";

    private static final int SNOOZE_STATUS = 2;
    private static final int DISMISS_STATUS = 3;

    private static final String STATUS = "status";
    private static final String TIME = "time";
    private static final String SNOOZE_TIME = "snooze_time";

    /**
     * When running on N devices, we're interested in the boot completed event that is sent while
     * the user is still locked, so that we can schedule alarms.
     */
    private static final String ACTION_BOOT_COMPLETED = SdkUtils.isAtLeastAndroid7()
        ? Intent.ACTION_LOCKED_BOOT_COMPLETED
        : Intent.ACTION_BOOT_COMPLETED;

    /**
     * This receiver handles a variety of actions:
     *
     * <ul>
     *     <li>Update timers and stopwatch data on ACTION_BOOT_COMPLETED, TIME_SET and TIMEZONE_CHANGED</li>
     *     <li>Starts the {@link KeepAliveService} if enabled in the settings on ACTION_BOOT_COMPLETED</li>
     *     <li>Rebuild notifications on ACTION_BOOT_COMPLETED, LOCALE_CHANGED and APPLICATION_LOCALE_CHANGED</li>
     *     <li>Fix alarm states on ACTION_BOOT_COMPLETED, TIME_SET, TIMEZONE_CHANGED, LOCALE_CHANGED and APPLICATION_LOCALE_CHANGED</li>
     * </ul>
     */

    @SuppressLint({"WakelockTimeout", "Wakelock"})
    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        final String action = intent.getAction();
        LogUtils.i("AlarmInitReceiver " + action);

        final Context appContext = context.getApplicationContext();
        SharedPreferences prefs = getDefaultSharedPreferences(appContext);
        DataModel dataModel = DataModel.getDataModel();
        final PendingResult result = goAsync();
        final WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(appContext);
        wl.acquire();

        // We need to increment the global id out of the async task to prevent race conditions
        SettingsDAO.updateGlobalIntentId(prefs);

        // Updates stopwatch and timer data after a device reboot so they are as accurate as
        // possible.
        // Starts the KeepAliveService if enabled in the settings.
        if (ACTION_BOOT_COMPLETED.equals(action)) {
            // Ensure that KeepAliveService is the first to be called after a restart
            if (SettingsDAO.isForegroundServiceEnabled(prefs)) {
                try {
                    ContextCompat.startForegroundService(appContext, new Intent(appContext, KeepAliveService.class));
                } catch (Exception e) {
                    LogUtils.e("Failed to start KeepAliveService on boot", e);
                }
            }

            dataModel.updateAfterReboot();
        } else if (ACTION_TIME_CHANGED.equals(action)) {
            // Stopwatch and timer data need to be updated on time change so the reboot
            // functionality works as expected.
            dataModel.updateAfterTimeSet();
        }

        // Update shortcuts so they exist for the user.
        if (ACTION_BOOT_COMPLETED.equals(action)
            || ACTION_LOCALE_CHANGED.equals(action)
            || ACTION_APPLICATION_LOCALE_CHANGED.equals(action)) {
            Controller.getController().updateShortcuts();
            dataModel.updateAllNotifications();

            if (SdkUtils.isAtLeastAndroid8()) {
                NotificationUtils.updateNotificationChannels(appContext);
            }
        }

        // Update alarm status once receive the status update broadcast
        if (ACTION_UPDATE_ALARM_STATUS.equals(action)) {
            long alarmTime = intent.getLongExtra(TIME, 0L);
            int alarmStatus = intent.getIntExtra(STATUS, 0);

            if (alarmTime != 0) {
                ContentResolver cr = appContext.getContentResolver();
                List<AlarmInstance> alarmInstances = AlarmInstance.getInstances(cr, null);
                AlarmInstance alarmInstance = null;
                for (AlarmInstance instance : alarmInstances) {
                    if (instance.getAlarmTime().getTimeInMillis() == alarmTime) {
                        alarmInstance = instance;
                        break;
                    }
                }

                if (alarmInstance != null) {
                    // Update alarm status if the alarm instance is not null
                    if (alarmStatus == DISMISS_STATUS) {
                        AlarmStateManager.setDismissState(appContext, prefs, alarmInstance);
                    } else if (alarmStatus == SNOOZE_STATUS) {
                        long snoozeTime = intent.getLongExtra(SNOOZE_TIME, 0L);
                        if (snoozeTime > Utils.currentTimeMillis()) {
                            AlarmNotifications.clearNotification(appContext, alarmInstance);
                            Calendar calendar = Calendar.getInstance(alarmInstance.getTimeZone());
                            calendar.setTimeInMillis(snoozeTime);
                            alarmInstance.setAlarmTime(calendar);
                            alarmInstance.mAlarmState = AlarmInstance.SNOOZE_STATE;
                            alarmInstance.updateInstance(cr);
                        }
                    }
                }
            }
        }

        AppExecutors.getDiskIO().execute(() -> {
            try {
                // Update all the alarm instances
                AlarmStateManager.fixAlarmInstances(appContext, prefs);
            } finally {
                result.finish();
                wl.release();
                LogUtils.v("AlarmInitReceiver finished");
            }
        });
    }
}
