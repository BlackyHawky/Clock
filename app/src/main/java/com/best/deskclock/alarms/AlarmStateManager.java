/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.ALARM_SNOOZE_DURATION_DISABLED;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MISSED_ALARM_REPEAT_LIMIT;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_MATH_HARDNESS_LEVEL;
import static com.best.deskclock.utils.AlarmUtils.ACTION_NEXT_ALARM_CHANGED_BY_CLOCK;

import android.app.AlarmManager;
import android.app.AlarmManager.AlarmClockInfo;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Looper;
import android.os.PowerManager;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.CombinedDays;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.tiles.AlarmTileService;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.WidgetUtils;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * This class handles all the state changes for alarm instances. You need to
 * register all alarm instances with the state manager if you want them to
 * be activated. If a major time change has occurred (i.e. TIMEZONE_CHANGE, TIMESET_CHANGE),
 * then you must also re-register instances to fix their states.
 * <p>
 * Please see {@link #registerInstance} for special transitions when major time changes occur.
 * <p>
 * Following states:
 * <p>
 * SILENT_STATE:
 * This state is used when the alarm is activated, but doesn't need to display anything. It
 * is in charge of changing the alarm instance state to a NOTIFICATION_STATE.
 * <p>
 * NOTIFICATION_STATE:
 * This state is used to notify the user that the alarm will go off
 * It is in charge of triggering a FIRED_STATE or DISMISS_STATE
 * <p>
 * SNOOZED_STATE:
 * The SNOOZED_STATE behaves like a NOTIFICATION_STATE, but with a different message. It
 * also increments the alarm time in the instance to reflect the new snooze time.
 * <p>
 * FIRED_STATE:
 * The FIRED_STATE is used when the alarm is firing. It will start the AlarmService, and wait
 * until the user interacts with the alarm via SNOOZED_STATE or DISMISS_STATE change. If the user
 * doesn't then it might be changed to MISSED_STATE if auto-silenced was enabled.
 * <p>
 * MISSED_STATE:
 * The MISSED_STATE is used when the alarm already fired, but the user could not interact with
 * it. At this point the alarm instance is dead, and we check the parent alarm to see if we need
 * to disable or schedule a new alarm_instance. There is also a notification shown to the user
 * that he/she missed the alarm and that stays for
 * {@link AlarmInstance#MISSED_TIME_TO_LIVE_HOUR_OFFSET} or until the user acknowledges it.
 * <p>
 * DISMISS_STATE:
 * This is really a transient state that will properly delete the alarm instance. Use this state,
 * whenever you want to get rid of the alarm instance. This state will also check the alarm
 * parent to see if it should disable or schedule a new alarm instance.
 */
public final class AlarmStateManager extends BroadcastReceiver {

    // Intent action to trigger an instance state change.
    public static final String CHANGE_STATE_ACTION = "change_state";

    // Extra key to set the desired state change.
    public static final String ALARM_STATE_EXTRA = "intent.extra.alarm.state";

    // Extra key to indicate the state change was launched from a notification.
    public static final String FROM_NOTIFICATION_EXTRA = "intent.extra.from.notification";

    // Intent category tags used to dismiss or snooze an alarm
    public static final String ALARM_DISMISS_TAG = "DISMISS_TAG";
    public static final String ALARM_SNOOZE_TAG = "SNOOZE_TAG";

    public static final String ACTION_DISMISS_MISSED_ALARM = "dismiss_missed_alarm";

    // Buffer time in seconds to fire alarm instead of marking it missed.
    public static final int ALARM_FIRE_BUFFER = 15;

    // Intent action for an AlarmManager alarm serving only to set the next alarm indicators
    private static final String INDICATOR_ACTION = "indicator";

    // Extra key to set the global broadcast id.
    private static final String ALARM_GLOBAL_ID_EXTRA = "intent.extra.alarm.global.id";

    // Intent category tag used when schedule state change intents in alarm manager.
    private static final String ALARM_MANAGER_TAG = "ALARM_MANAGER";
    private static final String ACTION_SET_POWEROFF_ALARM = "org.codeaurora.poweroffalarm.action.SET_ALARM";
    private static final String ACTION_CANCEL_POWEROFF_ALARM = "org.codeaurora.poweroffalarm.action.CANCEL_ALARM";
    private static final String POWER_OFF_ALARM_PACKAGE = "com.qualcomm.qti.poweroffalarm";
    private static final String TIME = "time";

    // Schedules alarm state transitions; can be mocked for testing purposes.
    private static final StateChangeScheduler sStateChangeScheduler = new AlarmManagerStateChangeScheduler();

    @NonNull
    private static Calendar getCurrentTime() {
        return DataModel.getDataModel().getCalendar();
    }

    /**
     * Update the next alarm stored in framework.
     * This value is displayed:
     * <ul>
     *     <li>in the Clock app (alarm tab and screensaver)</li>
     *     <li>in the app's digital widgets (if accessible)</li>
     * </ul>
     * <p>
     * Note: This method performs operations that require access to credential-protected storage.
     * Therefore, if the user is currently locked (i.e., the device is in Direct Boot mode),
     * the update will be skipped to avoid runtime exceptions when accessing system services
     * like {@code AppWidgetManager}.</p>
     */
    public static void updateNextAlarm() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            // If called from the Main Thread (e.g., UI interaction), execute in the background
            // to prevent freezing the UI.
            AppExecutors.getDiskIO().execute(AlarmStateManager::performUpdateNextAlarm);
        } else {
            // If called from a background thread (e.g., PackageReplacedReceiver or AlarmStateManager),
            // execute synchronously to ensure any active WakeLock is maintained until completion.
            performUpdateNextAlarm();
        }
    }

    private static void performUpdateNextAlarm() {
        final Context appContext = DeskClockApplication.getAppContext();
        final AlarmInstance nextAlarm = AlarmInstance.getNextFiringAlarm();

        if (nextAlarm != null) {
            setPowerOffAlarm(nextAlarm);
        }

        updateNextAlarmInAlarmManager(nextAlarm);

        // Important: Do not proceed if the user is locked (direct boot mode).
        // Updating widgets may fail because credential-protected storage
        // is not yet accessible, and AppWidgetManager.getAppWidgetIds() will throw an exception.
        // Fix https://github.com/BlackyHawky/Clock/issues/369#issuecomment-3344303993
        if (!DeviceUtils.isUserUnlocked()) {
            return;
        }

        TileService.requestListeningState(appContext, new ComponentName(appContext, AlarmTileService.class));

        AppExecutors.getMainThread().post(() -> {
            Intent nextAlarmChangedIntent = new Intent(ACTION_NEXT_ALARM_CHANGED_BY_CLOCK);
            nextAlarmChangedIntent.setPackage(appContext.getPackageName());
            appContext.sendBroadcast(nextAlarmChangedIntent);

            WidgetUtils.updateAllDigitalWidgets();
        });
    }

    /**
     * Used in L and later devices where "next alarm" is stored in the Alarm Manager.
     */
    private static void updateNextAlarmInAlarmManager(@Nullable AlarmInstance nextAlarm) {
        // Sets a surrogate alarm with alarm manager that provides the AlarmClockInfo for the
        // alarm that is going to fire next. The operation is constructed such that it is ignored
        // by AlarmStateManager.

        final Context appContext = DeskClockApplication.getAppContext();
        final AlarmManager alarmManager = appContext.getSystemService(AlarmManager.class);

        final int flags = (nextAlarm == null ? PendingIntent.FLAG_NO_CREATE : 0) | PendingIntent.FLAG_IMMUTABLE;
        final PendingIntent operation = PendingIntent.getBroadcast(appContext, 0, createIndicatorIntent(), flags);

        if (nextAlarm != null) {
            LogUtils.i("Setting upcoming AlarmClockInfo for alarm: " + nextAlarm.mId);
            long alarmTime = nextAlarm.getAlarmTime().getTimeInMillis();

            // Create an intent that can be used to show or edit details of the next alarm.
            PendingIntent viewIntent = PendingIntent.getActivity(appContext, nextAlarm.hashCode(),
                AlarmNotifications.createViewAlarmIntent(nextAlarm), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            final AlarmClockInfo info = new AlarmClockInfo(alarmTime, viewIntent);
            updateNextAlarm(alarmManager, info, operation);
        } else if (operation != null) {
            LogUtils.i("Canceling upcoming AlarmClockInfo");
            alarmManager.cancel(operation);
        }
    }

    private static void updateNextAlarm(@NonNull AlarmManager alarmManager, @NonNull AlarmClockInfo info,
                                        @NonNull PendingIntent pendingIntent) {

        alarmManager.setAlarmClock(info, pendingIntent);
    }

    /**
     * Used by dismissed and missed states, to update parent alarm. This will either
     * disable, delete or reschedule parent alarm.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to update parent for
     */
    private static void updateParentAlarm(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        Alarm alarm = Alarm.getAlarm(instance.mAlarmId);
        if (alarm == null) {
            LogUtils.e("Parent has been deleted with instance: " + instance);
            return;
        }

        CombinedDays originalCombinedDays = alarm.combinedDays;
        if (!alarm.combinedDays.isEmpty()) {
            Calendar occurrence = Calendar.getInstance(alarm.getTimeZone());
            occurrence.setTimeInMillis(instance.getAlarmTime().getTimeInMillis());
            int year = occurrence.get(Calendar.YEAR);
            int month = occurrence.get(Calendar.MONTH);
            int day = occurrence.get(Calendar.DAY_OF_MONTH);
            int dayOfWeek = occurrence.get(Calendar.DAY_OF_WEEK);
            boolean isScheduledOccurrence = alarm.daysOfWeek.isBitOn(dayOfWeek)
                ? !alarm.combinedDays.isDateDeselected(year, month, day)
                : alarm.combinedDays.isDateSelected(year, month, day);
            if (isScheduledOccurrence && !alarm.combinedDays.isDateDismissed(year, month, day)) {
                alarm.combinedDays = alarm.combinedDays.addDismissedDate(year, month, day);
            }
            alarm.combinedDays = alarm.combinedDays.removePastDates(
                alarm.hour, alarm.minutes, alarm.getTimeZone());
        }
        boolean combinedDaysChanged = !alarm.combinedDays.equals(originalCombinedDays);

        if (!alarm.daysOfWeek.isRepeating()) {
            if (alarm.hasFutureSelectedDate(getCurrentTime())) {
                LogUtils.i("Keeping parent alarm enabled: more selected dates remain for " + alarm.id);
                alarm.enabled = true;
                alarm.updateAlarm(cr);
                AlarmVisualCache.invalidate(alarm.id);

                AlarmInstance nextInstance = alarm.createInstanceAfter(getCurrentTime());
                LogUtils.i("Creating new instance for date alarm %d at %s", alarm.id,
                    AlarmUtils.getFormattedTime(context, nextInstance.getAlarmTime()));
                nextInstance.addInstance(cr);
                registerInstance(context, prefs, nextInstance, true);
            } else if (alarm.deleteAfterUse) {
                LogUtils.i("Deleting parent alarm: " + alarm.id);
                Alarm.deleteAlarm(alarm.id);
            } else {
                LogUtils.i("Disabling parent alarm: " + alarm.id);
                alarm.enabled = false;
                alarm.updateAlarm();
            }
        } else {
            if (combinedDaysChanged) {
                alarm.updateAlarm(cr);
            }

            AlarmInstance nextRepeatedInstance;

            if (SettingsDAO.isDismissButtonDisplayedWhenAlarmEnabled(prefs)) {
                // If the Dismiss button is permanently displayed, create the next instance only from the current instance.
                nextRepeatedInstance = alarm.createInstanceAfter(instance.getAlarmTime());
            } else {
                // Schedule the next repeating instance which may be before the current instance if a
                // time jump has occurred. Otherwise, if the current instance is the next instance
                // and has already been fired, schedule the subsequent instance.
                nextRepeatedInstance = alarm.createInstanceAfter(getCurrentTime());
                if (instance.mAlarmState > AlarmInstance.FIRED_STATE
                    && nextRepeatedInstance.getAlarmTime().equals(instance.getAlarmTime())) {
                    nextRepeatedInstance = alarm.createInstanceAfter(instance.getAlarmTime());
                }
            }

            SimpleDateFormat logFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss", Locale.US);
            String logTime = logFormat.format(nextRepeatedInstance.getAlarmTime().getTime());

            LogUtils.i("Creating new instance for repeating alarm " + alarm.id + " at " + logTime);

            nextRepeatedInstance.addInstance();
            registerInstance(prefs, nextRepeatedInstance, true);
        }
    }

    /**
     * Utility method to create a proper change state intent.
     *
     * @param instance       the alarm instance.
     * @param tag            used to make intent differ from other state change intents.
     * @param state          the state to transition to.
     * @param globalIntentId the id used to discriminate relevant AlarmManager callbacks from defunct ones.
     * @return intent that can be used to change an alarm instance state.
     */
    @NonNull
    public static Intent createStateChangeIntent(@NonNull AlarmInstance instance, @NonNull String tag, @Nullable Integer state,
                                                 int globalIntentId) {

        Intent intent = AlarmInstance.createIntent(AlarmStateManager.class, instance.mId);
        intent.setAction(CHANGE_STATE_ACTION);
        intent.addCategory(tag);
        intent.putExtra(ALARM_GLOBAL_ID_EXTRA, globalIntentId);
        if (state != null) {
            intent.putExtra(ALARM_STATE_EXTRA, state.intValue());
        }
        return intent;
    }

    /**
     * Schedule alarm instance state changes with {@link AlarmManager}.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param time     to trigger state change
     * @param instance to change state to
     * @param newState to change to
     */
    private static void scheduleInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull Calendar time,
                                                    @NonNull AlarmInstance instance, int newState) {

        sStateChangeScheduler.scheduleInstanceStateChange(prefs, time, instance, newState);
    }

    /**
     * Cancel all {@link AlarmManager} timers for instance.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to disable all {@link AlarmManager} timers
     */
    private static void cancelScheduledInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        sStateChangeScheduler.cancelScheduledInstanceStateChange(prefs, instance);
    }

    /**
     * This will set the alarm instance to the SILENT_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setSilentState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Setting silent state to instance " + instance.mId);

        // Update alarm in db
        instance.mAlarmState = AlarmInstance.SILENT_STATE;
        instance.updateInstance();

        // Setup instance notification and scheduling timers
        AlarmNotifications.clearNotification(instance);
        int notificationReminderTimer = SettingsDAO.getAlarmNotificationReminderTime(prefs);
        scheduleInstanceStateChange(
            prefs, instance.getNotificationTime(notificationReminderTimer), instance, AlarmInstance.NOTIFICATION_STATE);
    }

    /**
     * This will set the alarm instance to the NOTIFICATION_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setNotificationState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Setting notification state to instance " + instance.mId);

        // Update alarm state in db
        instance.mAlarmState = AlarmInstance.NOTIFICATION_STATE;
        instance.updateInstance();

        if (instance.mAlarmId != null) {
            AlarmVisualCache.invalidate(instance.mAlarmId);
        }

        // Setup instance notification and scheduling timers
        AlarmNotifications.showUpcomingNotification(instance, SettingsDAO.getGlobalIntentId(prefs));
        scheduleInstanceStateChange(prefs, instance.getAlarmTime(), instance, AlarmInstance.FIRED_STATE);
    }

    /**
     * This will set the alarm instance to the FIRED_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setFiredState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Setting fire state to instance " + instance.mId);

        // Update alarm state in db
        instance.mAlarmState = AlarmInstance.FIRED_STATE;

        // If the alarm ringtone is set to "Random", assign a random ringtone uri to the alarm.
        Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);
        Uri alertUri = alarm != null ? alarm.alert : instance.mRingtone;
        if (alertUri != null) {
            if (RingtoneUtils.isRandomRingtone(alertUri)) {
                instance.mRingtone = RingtoneUtils.getRandomRingtoneUri();
            } else if (RingtoneUtils.isRandomCustomRingtone(alertUri)) {
                instance.mRingtone = RingtoneUtils.getRandomCustomRingtoneUri();
            }
        }

        instance.updateInstance();

        if (instance.mAlarmId != null) {
            AlarmVisualCache.invalidate(instance.mAlarmId);

            // if the time changed *backward* and pushed an instance from missed back to fired,
            // remove any other scheduled instances that may exist
            deleteOtherInstances(prefs, instance.mAlarmId, instance.mId);
        }

        Events.sendAlarmEvent(R.string.action_fire, 0);

        boolean hasMathMission = AlarmUtils.hasMathMission(
            alarm,
            SettingsDAO.getAlarmMathHardnessLevel(prefs),
            !SettingsDAO.getAlarmFeaturesToDisplay(prefs).contains(VISIBLE_MATH_HARDNESS_LEVEL)
        );

        Calendar timeout = instance.getTimeout(hasMathMission);
        if (timeout != null) {
            scheduleInstanceStateChange(prefs, timeout, instance, AlarmInstance.MISSED_STATE);
        }

        // Instance not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm();

        AlarmAlertWakeLock.acquireCpuWakeLock();

        Intent serviceIntent = AlarmInstance.createIntent(AlarmService.class, instance.mId);
        serviceIntent.setAction(AlarmService.START_ALARM_ACTION);
        try {
            ContextCompat.startForegroundService(DeskClockApplication.getAppContext(), serviceIntent);
        } catch (RuntimeException e) {
            LogUtils.e("Failed to start AlarmService for instance " + instance.mId, e);
            AlarmAlertWakeLock.releaseCpuLock();
        }
    }

    /**
     * This will set the alarm instance to the SNOOZE_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setSnoozeState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance, boolean showToast) {
        final Context appContext = DeskClockApplication.getAppContext();

        final int snoozeMinutes = instance.mSnoozeDuration;
        Calendar newAlarmTime = Calendar.getInstance(instance.getTimeZone());
        // If the "Snooze duration" setting has been set to "None" simply dismiss the alarm.
        if (snoozeMinutes == ALARM_SNOOZE_DURATION_DISABLED) {
            deleteInstanceAndUpdateParent(prefs, instance, true);
            return;
        }

        // Stop alarm if this instance is firing it; a double vibration will be performed if enabled in settings
        // to indicate that the alarm is correctly snoozed.
        if (SettingsDAO.areSnoozedOrDismissedAlarmVibrationsEnabled(prefs)) {
            AlarmService.stopAlarmWithDoubleVibration(instance);
        } else {
            AlarmService.stopAlarm(instance);
        }

        // Calculate the new snooze alarm time
        newAlarmTime.add(Calendar.MINUTE, snoozeMinutes);

        // Update alarm state and new alarm time in db.
        SimpleDateFormat logFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss", Locale.US);
        LogUtils.i("Setting snoozed state to instance " + instance.mId + " for " + logFormat.format(newAlarmTime.getTime()));
        instance.setAlarmTime(newAlarmTime);
        instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
        instance.updateInstance();

        if (instance.mAlarmId != null) {
            AlarmVisualCache.cacheSnoozedAlarm(instance.mAlarmId, instance);
        }

        // Setup instance notification and scheduling timers
        AlarmNotifications.showSnoozeNotification(instance, SettingsDAO.getGlobalIntentId(prefs));
        scheduleInstanceStateChange(prefs, instance.getAlarmTime(), instance, AlarmInstance.FIRED_STATE);

        // Display the snooze minutes in a toast.
        if (showToast) {
            final Context localizedContext = DeskClockApplication.getLocalizedContext();

            String durationText = AlarmUtils.getSnoozeText(snoozeMinutes, true);
            String displayTime = localizedContext.getString(R.string.alarm_alert_snooze_duration_message, durationText);

            int style = ThemeUtils.getAccentStyle(appContext,
                SettingsDAO.isAutoNightAccentColorEnabled(prefs),
                SettingsDAO.getAccentColor(prefs),
                SettingsDAO.getNightAccentColor(prefs));

            Typeface font = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

            AppExecutors.getMainThread().post(() -> {
                if (DataModel.getDataModel().isApplicationInForeground()) {
                    CustomToast.showLong(appContext, style, font, displayTime);
                } else {
                    Toast.makeText(appContext, displayTime, Toast.LENGTH_LONG).show();
                }
            });
        }

        // Instance time changed, so find next alarm that will fire and notify system
        updateNextAlarm();
    }

    /**
     * This will set the alarm instance to the MISSED_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setMissedState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Setting missed state to instance " + instance.mId);

        final int maxMissedAlarmRepeatCount = instance.mMissedAlarmRepeatLimit;

        if (instance.mSnoozeDuration != ALARM_SNOOZE_DURATION_DISABLED) {
            // If the "Silence after" or the "Repeat missed alarms" feature has been set to "Never"
            // in Settings or in the alarm editing panel, the alarm is snoozed instead of marked as missed.
            if (instance.mAutoSilenceDuration == TIMEOUT_NEVER
                || maxMissedAlarmRepeatCount == Integer.parseInt(DEFAULT_MISSED_ALARM_REPEAT_LIMIT)) {

                LogUtils.i("Alarm auto-silenced. Snoozing");
                setSnoozeState(prefs, instance, true);
                return;
            }

            instance.mMissedAlarmCurrentCount += 1;

            // Snooze the alarm until the missed alarm repeat limit is reached.
            if (instance.mMissedAlarmCurrentCount < maxMissedAlarmRepeatCount + 1) {
                LogUtils.i("Alarm auto-silenced. Snoozing (missedAlarmCurrentCount = " + instance.mMissedAlarmCurrentCount + ")");
                setSnoozeState(prefs, instance, true);
                return;
            }
        }

        LogUtils.i("Max count reached. Marking instance as MISSED: " + instance.mId);

        // Stop alarm if this instance is firing it
        AlarmService.stopAlarm(instance);

        // Check parent if it needs to reschedule, disable or delete itself
        if (instance.mAlarmId != null) {
            updateParentAlarm(prefs, instance);
        }

        // Update alarm state
        instance.mAlarmState = AlarmInstance.MISSED_STATE;
        instance.updateInstance();

        // Setup instance notification and scheduling timers
        AlarmNotifications.showMissedNotification(instance);
        scheduleInstanceStateChange(prefs, instance.getMissedTimeToLive(), instance, AlarmInstance.DISMISSED_STATE);

        cancelPowerOffAlarm(instance);
        // Instance is not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm();
    }

    /**
     * This will set the alarm instance to the PREDISMISSED_STATE and schedule an instance state
     * change to DISMISSED_STATE at the regularly scheduled firing time.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void setPreDismissState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance, boolean showToast) {
        LogUtils.i("Setting pre-dismissed state to instance " + instance.mId);

        final boolean alreadyPreDismissed = instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE;

        // Stop alarm if this instance is firing it; a single vibration will be performed if enabled in settings
        // to indicate that the alarm is correctly dismissed.
        if (!alreadyPreDismissed
            && SettingsDAO.areSnoozedOrDismissedAlarmVibrationsEnabled(prefs)) {
            AlarmService.stopAlarmWithSingleVibration(instance);
        }

        // Update alarm in database
        instance.mMissedAlarmCurrentCount = 0;
        instance.mAlarmState = AlarmInstance.PREDISMISSED_STATE;
        instance.updateInstance();

        // Setup instance notification and scheduling timers
        AlarmNotifications.clearNotification(instance);
        scheduleInstanceStateChange(prefs, instance.getAlarmTime(), instance, AlarmInstance.DISMISSED_STATE);

        final Alarm alarm = Alarm.getAlarm(instance.mAlarmId);

        // Display the alarm dismissal warning in a toast
        if (alarm != null && showToast && !alreadyPreDismissed) {
            final Context appContext = DeskClockApplication.getAppContext();

            final int style = ThemeUtils.getAccentStyle(appContext,
                SettingsDAO.isAutoNightAccentColorEnabled(prefs),
                SettingsDAO.getAccentColor(prefs),
                SettingsDAO.getNightAccentColor(prefs));

            final Typeface font = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

            AppExecutors.getMainThread().post(() -> AlarmUtils.showDismissToast(style, font, alarm, instance));
        }

        // Already pre-dismissed instances are only being re-registered. Their parent was
        // rescheduled when the user originally dismissed them.
        if (instance.mAlarmId != null && !alreadyPreDismissed) {
            updateParentAlarm(prefs, instance);

            AlarmInstance nextInstance = AlarmInstance.getNextActiveInstanceByAlarmId(instance.mAlarmId);
            AlarmVisualCache.cacheDismissedAlarm(instance.mAlarmId, nextInstance);
        }

        // When the alarm is dismissed from the notification and all days of the week are selected,
        // correctly display the next occurrence in the alarm item.
        if (alarm != null && !alreadyPreDismissed && !SettingsDAO.isRepeatDayStyleEnabled(prefs, alarm.id)) {
            SettingsDAO.enableRepeatDayStyleIfAllDaysSelected(prefs, alarm.id);
        }

        cancelPowerOffAlarm(instance);
        updateNextAlarm();
    }

    /**
     * This just sets the alarm instance to DISMISSED_STATE.
     */
    public static void setDismissState(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Setting dismissed state to instance " + instance.mId);
        instance.mMissedAlarmCurrentCount = 0;
        instance.mAlarmState = AlarmInstance.DISMISSED_STATE;

        instance.updateInstance();

        // Clean up styled repeat day if needed
        Alarm alarm = Alarm.getAlarm(instance.mAlarmId);
        if (alarm != null && SettingsDAO.isRepeatDayStyleEnabled(prefs, alarm.id)) {
            SettingsDAO.removeRepeatDayStyle(prefs, alarm.id);
        }

        cancelPowerOffAlarm(instance);
    }

    /**
     * This will delete the alarm instance, update the application notifications, and schedule
     * any state changes that need to occur in the future.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to set state to
     */
    public static void deleteInstanceAndUpdateParent(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance, boolean showToast) {
        final boolean wasPreDismissed = instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE;
        LogUtils.i("Deleting instance " + instance.mId
            + (wasPreDismissed ? " without updating parent alarm." : " and updating parent alarm."));

        // Stop alarm if this instance is firing it; a single vibration will be performed if enabled in settings
        // to indicate that the alarm is correctly dismissed.
        if (SettingsDAO.areSnoozedOrDismissedAlarmVibrationsEnabled(prefs)) {
            AlarmService.stopAlarmWithSingleVibration(instance);
        } else {
            // Stop alarm if this instance is firing it
            AlarmService.stopAlarm(instance);
        }

        // Remove all other timers and notifications associated to it
        unregisterInstance(prefs, instance);

        Alarm alarm = Alarm.getAlarm(instance.mAlarmId);
        // Display the alarm dismissal warning in a toast
        if (alarm != null && showToast && !wasPreDismissed) {
            final Context appContext = DeskClockApplication.getAppContext();

            final int style = ThemeUtils.getAccentStyle(appContext,
                SettingsDAO.isAutoNightAccentColorEnabled(prefs),
                SettingsDAO.getAccentColor(prefs),
                SettingsDAO.getNightAccentColor(prefs));

            final Typeface font = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

            AppExecutors.getMainThread().post(() -> AlarmUtils.showDismissToast(style, font, alarm, instance));
        }

        // Pre-dismissed instances reschedule their parent when they enter PREDISMISSED_STATE.
        // When their original firing time arrives, only retire the skipped instance. Rescheduling
        // again can recreate the already skipped next occurrence as a normal active instance.
        if (instance.mAlarmId != null && !wasPreDismissed) {
            updateParentAlarm(prefs, instance);
        }

        // Delete instance as it is not needed anymore
        AlarmInstance.deleteInstance(instance.mId);

        if (instance.mAlarmId != null && !wasPreDismissed) {
            AlarmInstance nextInstance = AlarmInstance.getNextActiveInstanceByAlarmId(instance.mAlarmId);
            AlarmVisualCache.cacheDismissedAlarm(instance.mAlarmId, nextInstance);
        }

        // Instance is not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm();
    }

    /**
     * Unregisters and deletes all scheduled instances associated with a specific alarm, except for the currently active instance.
     *
     * <p>This is primarily used as a cleanup mechanism (e.g., when the system time changes backward, pushing a missed instance
     * back to a fired state) to ensure no duplicate or "ghost" instances remain scheduled for the same alarm.</p>
     *
     * @param prefs      The SharedPreferences used to unregister the alarm states.
     * @param alarmId    The ID of the parent alarm whose instances are being cleaned up.
     * @param instanceId The ID of the current active instance that must be kept.
     */
    private static void deleteOtherInstances(@NonNull SharedPreferences prefs, long alarmId, long instanceId) {
        final List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(alarmId);

        for (AlarmInstance instance : instances) {
            if (instance.mId != instanceId) {
                unregisterInstance(prefs, instance);
                AlarmInstance.deleteInstance(instance.mId);
            }
        }
    }

    /**
     * This will set the instance state to DISMISSED_STATE and remove its notifications and
     * alarm timers.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to unregister
     */
    public static void unregisterInstance(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
        LogUtils.i("Unregistering instance " + instance.mId);

        if (SettingsDAO.areSnoozedOrDismissedAlarmVibrationsEnabled(prefs)) {
            // Stop alarm if this instance is firing it; a single vibration will be performed
            // if enabled in settings to indicate that the alarm is correctly dismissed.
            AlarmService.stopAlarmWithSingleVibration(instance);
        } else {
            // Otherwise, stop alarm if this instance is firing it without vibration.
            AlarmService.stopAlarm(instance);
        }

        AlarmNotifications.clearNotification(instance);
        cancelScheduledInstanceStateChange(prefs, instance);
        setDismissState(prefs, instance);
    }

    /**
     * This registers the AlarmInstance to the state manager. This will look at the instance
     * and choose the most appropriate state to put it in. This is primarily used by new
     * alarms, but it can also be called when the system time changes.
     * <p>
     * Most state changes are handled by the states themselves, but during major time changes we
     * have to correct the alarm instance state. This means we have to handle special cases as
     * describe below:
     *
     * <ul>
     *     <li>Make sure all dismissed alarms are never re-activated</li>
     *     <li>Make sure pre-dismissed alarms stay pre-dismissed</li>
     *     <li>Make sure firing alarms stayed fired unless they should be auto-silenced</li>
     *     <li>Missed instance that have parents should be re-enabled if we went back in time</li>
     *     <li>If alarm was SNOOZED, then show the notification but don't update time</li>
     *     <li>If low priority notification was hidden, then make sure it stays hidden</li>
     * </ul>
     * <p>
     * If none of these special case are found, then we just check the time and see what is the
     * proper state for the instance.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to register
     */
    public static void registerInstance(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance, boolean updateNextAlarm) {
        LogUtils.i("Registering instance: " + instance.mId);

        final Alarm alarm = Alarm.getAlarm(instance.mAlarmId);
        final Calendar currentTime = getCurrentTime();
        final Calendar alarmTime = instance.getAlarmTime();

        boolean hasMathMission = AlarmUtils.hasMathMission(
            alarm,
            SettingsDAO.getAlarmMathHardnessLevel(prefs),
            !SettingsDAO.getAlarmFeaturesToDisplay(prefs).contains(VISIBLE_MATH_HARDNESS_LEVEL)
        );

        final Calendar timeoutTime = instance.getTimeout(hasMathMission);
        final int notificationReminderTime = SettingsDAO.getAlarmNotificationReminderTime(prefs);
        final Calendar notificationTime = instance.getNotificationTime(notificationReminderTime);
        final Calendar missedTTL = instance.getMissedTimeToLive();

        // Handle special use cases here
        if (instance.mAlarmState == AlarmInstance.DISMISSED_STATE) {
            // This should never happen, but add a quick check here
            LogUtils.e("Alarm Instance is dismissed, but never deleted");
            deleteInstanceAndUpdateParent(prefs, instance, false);
            return;
        } else if (instance.mAlarmState == AlarmInstance.FIRED_STATE) {
            // Keep alarm firing, unless it should be timed out
            boolean hasTimeout = timeoutTime != null && currentTime.after(timeoutTime);
            if (!hasTimeout) {
                setFiredState(prefs, instance);
                return;
            }
        } else if (instance.mAlarmState == AlarmInstance.MISSED_STATE) {
            if (currentTime.before(alarmTime)) {
                if (instance.mAlarmId == null) {
                    LogUtils.i("Cannot restore missed instance for one-time alarm");
                    // This instance parent got deleted (i.e. deleteAfterUse), so we should not re-activate it.
                    deleteInstanceAndUpdateParent(prefs, instance, false);
                    return;
                }

                // Make sure we re-enable the parent alarm of the instance because it will get activated by the below code
                Objects.requireNonNull(alarm).enabled = true;
                AlarmVisualCache.invalidate(alarm.id);
                alarm.updateAlarm();

                // If the hours and minutes of the instance differ from those of the parent alarm, it is a Snooze.
                boolean wasSnoozed = alarmTime.get(Calendar.HOUR_OF_DAY) != alarm.hour
                    || alarmTime.get(Calendar.MINUTE) != alarm.minutes;

                if (wasSnoozed) {
                    // We explicitly restore the SNOOZE_STATE to the database.
                    instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
                    instance.updateInstance();
                    LogUtils.i("Restored missed snoozed alarm to SNOOZE_STATE");
                }
            }
        } else if (instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE) {
            if (currentTime.before(alarmTime)) {
                setPreDismissState(prefs, instance, false);
            } else {
                deleteInstanceAndUpdateParent(prefs, instance, false);
            }
            return;
        }

        // Fix states that are time-sensitive
        if (currentTime.after(missedTTL)) {
            // Alarm is so old, just dismiss it
            deleteInstanceAndUpdateParent(prefs, instance, false);
        } else if (currentTime.after(alarmTime)) {
            // There is a chance that the TIME_SET occurred right when the alarm should go off, so
            // we need to add a check to see if we should fire the alarm instead of marking it missed.
            Calendar alarmBuffer = Calendar.getInstance(instance.getTimeZone());
            alarmBuffer.setTime(alarmTime.getTime());
            alarmBuffer.add(Calendar.SECOND, ALARM_FIRE_BUFFER);

            if (currentTime.before(alarmBuffer)) {
                setFiredState(prefs, instance);
            } else {
                setMissedState(prefs, instance);
            }
        } else if (instance.mAlarmState == AlarmInstance.SNOOZE_STATE) {
            // We only want to display snooze notification and not update the time,
            // so handle showing the notification directly
            AlarmNotifications.showSnoozeNotification(instance, SettingsDAO.getGlobalIntentId(prefs));
            scheduleInstanceStateChange(prefs, instance.getAlarmTime(), instance, AlarmInstance.FIRED_STATE);
        } else if (currentTime.after(notificationTime)) {
            setNotificationState(prefs, instance);
        } else {
            // Alarm is still active, so initialize as a silent alarm
            setSilentState(prefs, instance);
        }

        // The caller prefers to handle updateNextAlarm for optimization
        if (updateNextAlarm) {
            updateNextAlarm();
        }
    }

    /**
     * This will delete and unregister all instances associated with alarmId, without affect
     * the alarm itself. This should be used whenever modifying or deleting an alarm.
     *
     * @param prefs   the {@link SharedPreferences} containing the user settings
     * @param alarmId to find instances to delete.
     */
    public static void deleteAllInstances(@NonNull SharedPreferences prefs, long alarmId) {
        LogUtils.i("Deleting all instances of alarm: " + alarmId);

        List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(alarmId);

        for (AlarmInstance instance : instances) {
            unregisterInstance(prefs, instance);
            AlarmInstance.deleteInstance(instance.mId);
        }

        updateNextAlarm();
    }

    /**
     * Fix and update all alarm instance when a time change event occurs.
     *
     * @param prefs   the {@link SharedPreferences} containing the user settings
     */
    public static void fixAlarmInstances(@NonNull SharedPreferences prefs) {
        LogUtils.i("Fixing alarm instances");

        // Register all instances after major time changes or when phone restarts
        final Calendar currentTime = getCurrentTime();

        // Sort the instances in reverse chronological order so that later instances are fixed or deleted
        // before re-scheduling prior instances (which may re-create or update the later instances).
        final List<AlarmInstance> instances = AlarmInstance.getInstances(null);
        instances.sort((lhs, rhs) -> rhs.getAlarmTime().compareTo(lhs.getAlarmTime()));

        for (AlarmInstance instance : instances) {
            final Alarm alarm = Alarm.getAlarm(instance.mAlarmId);
            if (alarm == null) {
                unregisterInstance(prefs, instance);
                AlarmInstance.deleteInstance(instance.mId);
                LogUtils.e("Found instance without matching alarm; deleting instance %s", instance);
                continue;
            }
            final Calendar instanceTime = instance.getAlarmTime();
            final Calendar nextAlarmTime = alarm.getNextAlarmTime(currentTime);
            if (alarm.enabled && alarm.daysOfWeek.isRepeating() && !alarm.combinedDays.isEmpty()
                && instance.mAlarmState <= AlarmInstance.NOTIFICATION_STATE
                && instance.mMissedAlarmCurrentCount == 0 && instanceTime.after(currentTime)
                && nextAlarmTime.compareTo(instanceTime) != 0) {
                // Older builds could store a placeholder a year out after a long run of
                // exclusions. Replace it without treating the placeholder as a dismissed date.
                boolean alreadyScheduled = AlarmInstance.getInstancesByAlarmId(contentResolver, alarm.id)
                    .stream()
                    .filter(other -> other.mId != instance.mId && other.mAlarmState < AlarmInstance.FIRED_STATE)
                    .map(AlarmInstance::getAlarmTime)
                    .anyMatch(time -> !time.before(currentTime) && !time.after(nextAlarmTime));
                if (alreadyScheduled) {
                    unregisterInstance(context, prefs, instance);
                    AlarmInstance.deleteInstance(contentResolver, instance.mId);
                } else {
                    cancelScheduledInstanceStateChange(context, prefs, instance);
                    instance.setAlarmTime(nextAlarmTime);
                    instance.mTimeZone = alarm.timeZone;
                    instance.updateInstance(contentResolver);
                    registerInstance(context, prefs, instance, false);
                }
                continue;
            }

            final Calendar priorAlarmTime = alarm.getPreviousAlarmTime(instanceTime);
            final Calendar missedTTLTime = instance.getMissedTimeToLive();
            final boolean isCurrentCombinedOccurrence = !alarm.combinedDays.isEmpty()
                && nextAlarmTime.getTimeInMillis() == instanceTime.getTimeInMillis();
            if (!isCurrentCombinedOccurrence
                && ((priorAlarmTime != null && currentTime.before(priorAlarmTime))
                    || currentTime.after(missedTTLTime))) {
                final SimpleDateFormat logFormat = new SimpleDateFormat("MM/dd/yyyy hh:mm a", Locale.US);
                final String oldTime = logFormat.format(instanceTime.getTime());
                final String newTime = logFormat.format(nextAlarmTime.getTime());

                LogUtils.i("A time change has caused an existing alarm scheduled to fire at %s to" +
                    " be replaced by a new alarm scheduled to fire at %s", oldTime, newTime);

                // The time change is so dramatic the AlarmInstance doesn't make any sense;
                // remove it and schedule the new appropriate instance.
                deleteInstanceAndUpdateParent(prefs, instance, false);
            } else {
                registerInstance(prefs, instance, false);
            }
        }

        updateNextAlarm();
    }

    /**
     * Utility method to set alarm instance state via constants.
     *
     * @param prefs    the {@link SharedPreferences} containing the user settings
     * @param instance to change state on
     * @param state    to change to
     */
    private static void setAlarmState(@NonNull SharedPreferences prefs, @Nullable AlarmInstance instance, int state) {
        if (instance == null) {
            LogUtils.e("Null alarm instance while setting state to %d", state);
            return;
        }
        switch (state) {
            case AlarmInstance.SILENT_STATE -> setSilentState(prefs, instance);
            case AlarmInstance.NOTIFICATION_STATE -> setNotificationState(prefs, instance);
            case AlarmInstance.FIRED_STATE -> setFiredState(prefs, instance);
            case AlarmInstance.SNOOZE_STATE -> setSnoozeState(prefs, instance, true);
            case AlarmInstance.MISSED_STATE -> setMissedState(prefs, instance);
            case AlarmInstance.PREDISMISSED_STATE -> setPreDismissState(prefs, instance, true);
            case AlarmInstance.DISMISSED_STATE -> deleteInstanceAndUpdateParent(prefs, instance, true);
            default -> LogUtils.e("Trying to change to unknown alarm state: " + state);
        }
    }

    public static void handleIntent(@NonNull SharedPreferences prefs, @NonNull Intent intent) {
        final String action = intent.getAction();
        LogUtils.v("AlarmStateManager received intent " + intent);
        if (CHANGE_STATE_ACTION.equals(action)) {
            Uri uri = intent.getData();

            if (uri == null) {
                LogUtils.e("Cannot change state: intent data URI is null");
                return;
            }

            AlarmInstance instance = AlarmInstance.getInstance(AlarmInstance.getId(uri));
            if (instance == null) {
                LogUtils.e("Can not change state for unknown instance: " + uri);
                return;
            }

            int globalId = SettingsDAO.getGlobalIntentId(prefs);
            int intentId = intent.getIntExtra(ALARM_GLOBAL_ID_EXTRA, -1);
            int alarmState = intent.getIntExtra(ALARM_STATE_EXTRA, -1);
            if (intentId != globalId) {
                LogUtils.i("IntentId: " + intentId + " GlobalId: " + globalId + " AlarmState: " + alarmState);
                // Allows to dismiss/snooze requests to go through
                if (!intent.hasCategory(ALARM_DISMISS_TAG) && !intent.hasCategory(ALARM_SNOOZE_TAG)) {
                    LogUtils.i("Ignoring old Intent");
                    return;
                }
            }

            if (intent.getBooleanExtra(FROM_NOTIFICATION_EXTRA, false)) {
                if (intent.hasCategory(ALARM_DISMISS_TAG)) {
                    Events.sendAlarmEvent(R.string.action_dismiss, R.string.label_notification);
                } else if (intent.hasCategory(ALARM_SNOOZE_TAG)) {
                    Events.sendAlarmEvent(R.string.action_snooze, R.string.label_notification);
                }
            }

            if (alarmState >= 0) {
                setAlarmState(prefs, instance, alarmState);

                if (alarmState == AlarmInstance.PREDISMISSED_STATE || alarmState == AlarmInstance.DISMISSED_STATE) {
                    Alarm parentAlarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);
                    if (parentAlarm != null && !parentAlarm.combinedDays.isEmpty()) {
                        // The parent now points at the next date occurrence; do not hide its
                        // pre-emptive dismiss action using the cache for the old occurrence.
                        AlarmVisualCache.invalidate(instance.mAlarmId);
                    }
                }
            } else {
                registerInstance(prefs, instance, true);
            }
        } else if (ACTION_DISMISS_MISSED_ALARM.equals(action)) {
            int notificationId = intent.getIntExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID, -1);
            long instanceId = intent.getLongExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID, -1);

            // Update the missed alarm notifications group
            AlarmNotifications.updateMissedAlarmGroupNotification(notificationId, null);

            // Clean instance
            if (instanceId != -1) {
                AlarmInstance instance = AlarmInstance.getInstance(instanceId);
                if (instance != null) {
                    deleteInstanceAndUpdateParent(prefs, instance, false);
                }
            }
        }
    }

    /**
     * Creates an intent that can be used to set an AlarmManager alarm to set the next alarm
     * indicators.
     */
    @NonNull
    public static Intent createIndicatorIntent() {
        return new Intent(DeskClockApplication.getAppContext(), AlarmStateManager.class).setAction(INDICATOR_ACTION);
    }

    /**
     * Attempts to set a power-off alarm on supported devices.
     * <p>
     * On certain models (e.g., ZTE Libero 5G II), this action is blocked by the system.
     * This method performs a compatibility check before sending the broadcast.</p>
     */
    private static void setPowerOffAlarm(@NonNull AlarmInstance instance) {
        final Context appContext = DeskClockApplication.getAppContext();

        try {
            LogUtils.i("Set next Power-off alarm : instance id " + instance.mId);
            Intent intent = new Intent(ACTION_SET_POWEROFF_ALARM);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            intent.setPackage(POWER_OFF_ALARM_PACKAGE);
            intent.putExtra(TIME, instance.getAlarmTime().getTimeInMillis());
            appContext.sendBroadcast(intent);
        } catch (Exception ignored) {
            // Power-off alarm feature is unsupported or blocked.
        }
    }

    /**
     * Attempts to cancel a previously set power-off alarm on supported devices.
     * <p>
     * Some manufacturers (e.g., ZTE Libero 5G II) do not support this broadcast,
     * in which case the method safely aborts and logs a warning.
     */
    private static void cancelPowerOffAlarm(@NonNull AlarmInstance instance) {
        final Context appContext = DeskClockApplication.getAppContext();

        try {
            LogUtils.i("Cancel Power-off alarm : instance id " + instance.mId);
            Intent intent = new Intent(ACTION_CANCEL_POWEROFF_ALARM);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            intent.putExtra(TIME, instance.getAlarmTime().getTimeInMillis());
            intent.setPackage(POWER_OFF_ALARM_PACKAGE);
            appContext.sendBroadcast(intent);
        } catch (Exception ignored) {
            // Power-off alarm feature is unsupported or blocked.
        }
    }

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        if (INDICATOR_ACTION.equals(intent.getAction())) {
            return;
        }

        final PendingResult result = goAsync();
        final PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock();
        wl.acquire(60_000L);

        AppExecutors.getDiskIO().execute(() -> {
            try {
                handleIntent(getDefaultSharedPreferences(), intent);
            } finally {
                result.finish();
                if (wl.isHeld()) {
                    wl.release();
                }
            }
        });
    }

    /**
     * Schedules state change callbacks within the AlarmManager.
     */
    private static class AlarmManagerStateChangeScheduler implements StateChangeScheduler {
        @Override
        public void scheduleInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull Calendar time, @NonNull AlarmInstance instance,
                                                int newState) {

            final Context appContext = DeskClockApplication.getAppContext();

            final long timeInMillis = time.getTimeInMillis();
            SimpleDateFormat logFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss", Locale.US);

            LogUtils.i("Scheduling state change %d to instance %d at %s (%d)", newState, instance.mId,
                logFormat.format(time.getTime()), timeInMillis);

            final Intent stateChangeIntent = createStateChangeIntent(
                instance, ALARM_MANAGER_TAG, newState, SettingsDAO.getGlobalIntentId(prefs)
            );
            // Treat alarm state change as high priority, use foreground broadcasts
            stateChangeIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

            cancelLegacyServicePendingIntent(instance);

            PendingIntent pendingIntent = PendingIntent.getBroadcast(appContext, instance.hashCode(),
                stateChangeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            final AlarmManager am = appContext.getSystemService(AlarmManager.class);

            if (newState == AlarmInstance.FIRED_STATE) {
                PendingIntent viewIntent = PendingIntent.getActivity(appContext, instance.hashCode(),
                    AlarmNotifications.createViewAlarmIntent(instance),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

                AlarmClockInfo info = new AlarmClockInfo(timeInMillis, viewIntent);
                am.setAlarmClock(info, pendingIntent);
            } else {
                // Ensure non-firing state changes (notification, timeout) fire even if the device is dozing.
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent);
            }
        }

        @Override
        public void cancelScheduledInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance) {
            LogUtils.v("Canceling instance " + instance.mId + " timers");

            final Context appContext = DeskClockApplication.getAppContext();

            // Create a PendingIntent that will match any one set for this instance
            Intent intent = createStateChangeIntent(instance, ALARM_MANAGER_TAG, null, SettingsDAO.getGlobalIntentId(prefs));

            cancelLegacyServicePendingIntent(instance);

            PendingIntent pendingIntent = PendingIntent.getBroadcast(appContext, instance.hashCode(), intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);

            if (pendingIntent != null) {
                AlarmManager am = appContext.getSystemService(AlarmManager.class);
                am.cancel(pendingIntent);
                pendingIntent.cancel();
            }
        }

        private void cancelLegacyServicePendingIntent(@NonNull AlarmInstance instance) {
            final Context appContext = DeskClockApplication.getAppContext();

            Intent legacyIntent = AlarmInstance.createIntent(AlarmService.class, instance.mId);
            legacyIntent.setAction(CHANGE_STATE_ACTION);
            legacyIntent.addCategory(ALARM_MANAGER_TAG);

            PendingIntent legacyPendingIntent = PendingIntent.getService(appContext, instance.hashCode(),
                legacyIntent, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);

            if (legacyPendingIntent != null) {
                AlarmManager am = appContext.getApplicationContext().getSystemService(AlarmManager.class);
                am.cancel(legacyPendingIntent);
                legacyPendingIntent.cancel();
            }
        }

    }

    /**
     * Abstracts away how state changes are scheduled. The {@link AlarmManagerStateChangeScheduler}
     * implementation schedules callbacks within the system AlarmManager. Alternate
     * implementations, such as test case mocks can subvert this behavior.
     */
    interface StateChangeScheduler {
        void scheduleInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull Calendar time, @NonNull AlarmInstance instance,
                                         int newState);

        void cancelScheduledInstanceStateChange(@NonNull SharedPreferences prefs, @NonNull AlarmInstance instance);
    }
}
