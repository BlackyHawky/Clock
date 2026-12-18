/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.settings.PreferencesDefaultValues.ALARM_SNOOZE_DURATION_DISABLED;
import static com.best.deskclock.utils.NotificationUtils.ALARM_MISSED_NOTIFICATION_CHANNEL_ID;
import static com.best.deskclock.utils.NotificationUtils.ALARM_SNOOZE_NOTIFICATION_CHANNEL_ID;
import static com.best.deskclock.utils.NotificationUtils.ALARM_UPCOMING_NOTIFICATION_CHANNEL_ID;
import static com.best.deskclock.utils.NotificationUtils.FIRING_NOTIFICATION_CHANNEL_ID;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.Objects;

public final class AlarmNotifications {
    public static final String EXTRA_NOTIFICATION_ID = "extra_notification_id";
    public static final String EXTRA_MISSED_ALARM_NOTIFICATION = "extra_missed_alarm_notification";
    public static final String EXTRA_MISSED_ALARM_INSTANCE_ID = "extra_missed_alarm_instance_id";

    /**
     * Action of the intent used by the full-screen notification and the cover screen launch.
     */
    static final String ACTION_FULLSCREEN_ACTIVITY = "fullscreen_activity";

    /**
     * Formats times such that chronological order and lexicographical order agree.
     */
    private static final DateFormat SORT_KEY_FORMAT =
        new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);

    /**
     * This value is coordinated with group ids from
     * {link com.best.deskclock.data.NotificationModel}
     */
    private static final String UPCOMING_GROUP_KEY = "1";

    /**
     * This value is coordinated with group ids from
     * {link com.best.deskclock.data.NotificationModel}
     */
    private static final String MISSED_GROUP_KEY = "4";

    /**
     * This value is coordinated with notification ids from
     * {link com.best.deskclock.data.NotificationModel}
     */
    private static final int ALARM_GROUP_NOTIFICATION_ID = Integer.MAX_VALUE - 4;

    /**
     * This value is coordinated with notification ids from
     * {link com.best.deskclock.data.NotificationModel}
     */
    private static final int ALARM_GROUP_MISSED_NOTIFICATION_ID = Integer.MAX_VALUE - 5;

    /**
     * This value is coordinated with notification ids from
     * {link com.best.deskclock.data.NotificationModel}
     */
    private static final int ALARM_FIRING_NOTIFICATION_ID = Integer.MAX_VALUE - 7;

    private static boolean isGroupSummary(@NonNull Notification notification) {
        return (notification.flags & Notification.FLAG_GROUP_SUMMARY) == Notification.FLAG_GROUP_SUMMARY;
    }

    /**
     * Method which returns the first active notification for a given group. If a notification was
     * just posted, provide it to make sure it is included as a potential result. If a notification
     * was just canceled, provide the id so that it is not included as a potential result. These
     * extra parameters are needed due to a race condition which exists in
     * {@link NotificationManager#getActiveNotifications()}.
     *
     * @param context                Context from which to grab the NotificationManager
     * @param group                  The group key to query for notifications
     * @param canceledNotificationId The id of the just-canceled notification (-1 if none)
     * @param postedNotification     The notification that was just posted
     * @return The first active notification for the group
     */
    private static Notification getFirstActiveNotification(@NonNull Context context, @NonNull String group, int canceledNotificationId,
                                                           @Nullable Notification postedNotification) {

        final NotificationManager nm = context.getApplicationContext().getSystemService(NotificationManager.class);
        final StatusBarNotification[] notifications = nm.getActiveNotifications();
        Notification firstActiveNotification = postedNotification;

        for (StatusBarNotification statusBarNotification : notifications) {
            final Notification n = statusBarNotification.getNotification();
            if (!isGroupSummary(n) && group.equals(n.getGroup()) && statusBarNotification.getId() != canceledNotificationId) {
                if (firstActiveNotification == null) {
                    firstActiveNotification = n;
                } else {
                    String sortKey1 = n.getSortKey() != null ? n.getSortKey() : "";
                    String sortKey2 = firstActiveNotification.getSortKey() != null ? firstActiveNotification.getSortKey() : "";

                    if (sortKey1.compareTo(sortKey2) < 0) {
                        firstActiveNotification = n;
                    }
                }
            }
        }

        return firstActiveNotification;
    }

    @Nullable
    private static Notification getActiveGroupSummaryNotification(@NonNull Context context, @NonNull String group) {
        final NotificationManager nm = context.getApplicationContext().getSystemService(NotificationManager.class);
        final StatusBarNotification[] notifications = nm.getActiveNotifications();

        for (StatusBarNotification statusBarNotification : notifications) {
            final Notification n = statusBarNotification.getNotification();
            if (isGroupSummary(n) && group.equals(n.getGroup())) {
                return n;
            }
        }

        return null;
    }

    private static void updateUpcomingAlarmGroupNotification(@NonNull Context context, int canceledNotificationId,
                                                             @Nullable Notification postedNotification) {

        final NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        final Notification firstUpcoming = getFirstActiveNotification(
            context, UPCOMING_GROUP_KEY, canceledNotificationId, postedNotification);

        if (firstUpcoming == null) {
            nm.cancel(ALARM_GROUP_NOTIFICATION_ID);
            return;
        }

        Notification summary = getActiveGroupSummaryNotification(context, UPCOMING_GROUP_KEY);

        if (summary == null || !Objects.equals(summary.contentIntent, firstUpcoming.contentIntent)) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Always false, because notification activation is always checked when the application is started.
                return;
            }

            summary = new NotificationCompat.Builder(context, ALARM_UPCOMING_NOTIFICATION_CHANNEL_ID)
                .setShowWhen(true)
                .setContentIntent(firstUpcoming.contentIntent)
                .setColor(ContextCompat.getColor(context, R.color.notificationColor))
                .setSmallIcon(R.drawable.ic_tab_alarm_static)
                .setGroup(UPCOMING_GROUP_KEY)
                .setGroupSummary(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setLocalOnly(true)
                .build();

            nm.notify(ALARM_GROUP_NOTIFICATION_ID, summary);
        }
    }

    public static void updateMissedAlarmGroupNotification(@NonNull Context context, int canceledNotificationId,
                                                          @Nullable Notification postedNotification) {

        final NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        final Notification firstMissed = getFirstActiveNotification(context, MISSED_GROUP_KEY,
            canceledNotificationId, postedNotification);

        if (firstMissed == null) {
            nm.cancel(ALARM_GROUP_MISSED_NOTIFICATION_ID);
            return;
        }

        Notification summary = getActiveGroupSummaryNotification(context, MISSED_GROUP_KEY);

        if (summary == null || !Objects.equals(summary.contentIntent, firstMissed.contentIntent)) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Always false, because notification activation is always checked when the application is started.
                return;
            }

            summary = new NotificationCompat.Builder(context, ALARM_MISSED_NOTIFICATION_CHANNEL_ID)
                .setShowWhen(true)
                .setContentIntent(firstMissed.contentIntent)
                .setColor(ContextCompat.getColor(context, R.color.colorAlert))
                .setSmallIcon(R.drawable.ic_tab_alarm_static)
                .setGroup(MISSED_GROUP_KEY)
                .setGroupSummary(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setLocalOnly(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setOnlyAlertOnce(true)
                .build();

            nm.notify(ALARM_GROUP_MISSED_NOTIFICATION_ID, summary);
        }
    }

    public static synchronized void showUpcomingNotification(@NonNull Context context, @NonNull AlarmInstance instance,
                                                             @NonNull String languageCode, int globalIntentId) {

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Always false, because notification activation is always checked when the application is started.
            return;
        }

        LogUtils.v("Displaying upcoming alarm notification for alarm instance: " + instance.mId);

        final Context localizedContext = Utils.getLocalizedContext(context, languageCode);

        final Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);

        if (alarm == null) {
            LogUtils.wtf("Failed to retrieve alarm with ID: %d", instance.mAlarmId);
            return;
        }

        final int id = instance.hashCode();

        final String contentTitle = localizedContext.getString(alarm.isDeleteAfterUse()
            ? R.string.occasional_alarm_alert_predismiss_title
            : R.string.alarm_alert_predismiss_title);

        final String dismissActionTitle = localizedContext.getString(alarm.isDeleteAfterUse()
            ? R.string.alarm_alert_dismiss_and_delete_text
            : R.string.alarm_alert_dismiss_text);

        // Setup content action if instance is owned by alarm
        Intent viewAlarmIntent = createViewAlarmIntent(context, instance);
        PendingIntent contentIntent = PendingIntent.getActivity(context, id, viewAlarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, ALARM_UPCOMING_NOTIFICATION_CHANNEL_ID)
            .setShowWhen(false)
            .setContentTitle(contentTitle)
            .setContentText(NotificationUtils.getNotificationAlarmText(localizedContext, instance, languageCode, false))
            .setContentIntent(contentIntent)
            .setColor(ContextCompat.getColor(context, R.color.notificationColor))
            .setSmallIcon(R.drawable.ic_tab_alarm_static)
            .setSortKey(createSortKey(instance))
            .setDefaults(0) // No sound on Android 7 and earlier versions
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLocalOnly(true)
            .setOngoing(true)
            .setGroup(UPCOMING_GROUP_KEY);

        // Setup up dismiss action
        Intent dismissIntent = AlarmStateManager.createStateChangeIntent(
            context, instance, AlarmStateManager.ALARM_DISMISS_TAG, AlarmInstance.PREDISMISSED_STATE, globalIntentId);
        dismissIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

        builder.addAction(R.drawable.ic_alarm_off, dismissActionTitle, PendingIntent.getBroadcast(
            context, id, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        final Notification notification = builder.build();

        nm.notify(id, notification);

        updateUpcomingAlarmGroupNotification(context, -1, notification);
    }

    public static synchronized void showSnoozeNotification(@NonNull Context context, @NonNull AlarmInstance instance,
                                                           @NonNull String languageCode, int globalIntentId) {

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Always false, because notification activation is always checked when the application is started.
            return;
        }

        LogUtils.v("Displaying snoozed notification for alarm instance: " + instance.mId);

        final Context localizedContext = Utils.getLocalizedContext(context, languageCode);

        final Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);

        if (alarm == null) {
            LogUtils.wtf("Failed to retrieve alarm with ID: %d", instance.mAlarmId);
            return;
        }

        String dismissActionTitle = localizedContext.getString(alarm.isDeleteAfterUse()
            ? R.string.alarm_alert_dismiss_and_delete_text
            : R.string.alarm_alert_dismiss_text);

        final int id = instance.hashCode();

        // Setup content action if instance is owned by alarm
        Intent viewAlarmIntent = createViewAlarmIntent(context, instance);
        PendingIntent contentIntent = PendingIntent.getActivity(context, id, viewAlarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Setup up dismiss action
        Intent dismissIntent = AlarmStateManager.createStateChangeIntent(
            context, instance, AlarmStateManager.ALARM_DISMISS_TAG, AlarmInstance.DISMISSED_STATE, globalIntentId);
        dismissIntent.setClass(context, AlarmActionRoutingActivity.class);

        PendingIntent dismissPendingIntent = PendingIntent.getActivity(
            context, id, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, ALARM_SNOOZE_NOTIFICATION_CHANNEL_ID)
            .setShowWhen(false)
            .setContentTitle(instance.getLabelOrDefault(localizedContext))
            .setContentText(localizedContext.getString(R.string.alarm_alert_snooze_until,
                NotificationUtils.getNotificationAlarmText(localizedContext, instance, languageCode, true)))
            .setContentIntent(contentIntent)
            .setColor(ContextCompat.getColor(context, R.color.notificationColor))
            .setSmallIcon(R.drawable.ic_snooze)
            .setSortKey(createSortKey(instance))
            .setDefaults(0) // No sound on Android 7 and earlier versions
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLocalOnly(true)
            .setGroup(UPCOMING_GROUP_KEY);

        builder.addAction(R.drawable.ic_alarm_off, dismissActionTitle, dismissPendingIntent);

        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        final Notification notification = builder.build();

        nm.notify(id, notification);

        updateUpcomingAlarmGroupNotification(context, -1, notification);
    }

    @SuppressLint("LaunchActivityFromNotification")
    static synchronized void showMissedNotification(@NonNull Context context, @NonNull AlarmInstance instance,
                                                    @NonNull String languageCode) {

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Always false, because notification activation is always checked when the application is started.
            return;
        }

        LogUtils.v("Displaying missed notification for alarm instance: " + instance.mId);

        final Context localizedContext = Utils.getLocalizedContext(context, languageCode);

        String label = instance.mLabel;
        String alarmTime = AlarmUtils.getFormattedTime(localizedContext, instance.getAlarmTime());
        final int id = instance.hashCode();

        // Setup dismiss intent
        Intent dismissIntent = new Intent(context, AlarmStateManager.class)
            .setAction(AlarmStateManager.ACTION_DISMISS_MISSED_ALARM)
            .putExtra(EXTRA_NOTIFICATION_ID, id)
            .putExtra(EXTRA_MISSED_ALARM_INSTANCE_ID, instance.mId)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

        PendingIntent deleteIntent = PendingIntent.getBroadcast(
            context, id, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Setup content intent
        Intent viewAlarmIntent = createViewAlarmIntent(context, instance);
        viewAlarmIntent.putExtra(EXTRA_MISSED_ALARM_NOTIFICATION, true);
        viewAlarmIntent.putExtra(EXTRA_NOTIFICATION_ID, id);
        viewAlarmIntent.putExtra(EXTRA_MISSED_ALARM_INSTANCE_ID, instance.mId);
        PendingIntent contentIntent = PendingIntent.getActivity(
            context, id, viewAlarmIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, ALARM_MISSED_NOTIFICATION_CHANNEL_ID)
            .setShowWhen(false)
            .setContentTitle(localizedContext.getString(R.string.alarm_missed_title))
            .setContentText(label.isEmpty()
                ? alarmTime
                : localizedContext.getString(R.string.alarm_missed_text, alarmTime, label))
            .setContentIntent(contentIntent)
            .setDeleteIntent(deleteIntent)
            .setColor(ContextCompat.getColor(context, R.color.colorAlert))
            .setSortKey(createSortKey(instance))
            .setSmallIcon(R.drawable.ic_alarm_miss)
            .setDefaults(NotificationCompat.DEFAULT_ALL) // Sound + Vibrate on Android 7 and earlier versions
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLocalOnly(true)
            .setAutoCancel(true)
            .setGroup(MISSED_GROUP_KEY);

        NotificationManagerCompat nm = NotificationManagerCompat.from(context);

        final Notification notification = builder.build();

        nm.notify(id, notification);
        updateMissedAlarmGroupNotification(context, -1, notification);
    }

    /**
     * @return the intent that opens AlarmActivity in full screen for the given alarm instance.
     */
    static Intent createFullScreenIntent(@NonNull Context context, @NonNull AlarmInstance instance) {
        Intent fullScreenIntent = AlarmInstance.createIntent(context, AlarmActivity.class, instance.mId);
        // Set action, so we can be different from content pending intent
        fullScreenIntent.setAction(ACTION_FULLSCREEN_ACTIVITY);
        fullScreenIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        return fullScreenIntent;
    }

    @SuppressLint("FullScreenIntentPolicy")
    static synchronized void showAlarmNotification(@NonNull Context context, @NonNull AlarmInstance instance,
                                                   @NonNull String languageCode, int globalIntentId) {

        LogUtils.v("Displaying alarm notification for alarm instance: " + instance.mId);

        final Context localizedContext = Utils.getLocalizedContext(context, languageCode);

        final Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);

        if (alarm == null) {
            LogUtils.wtf("Failed to retrieve alarm with ID: %d", instance.mAlarmId);
            return;
        }

        String dismissActionTitle = localizedContext.getString(alarm.isDeleteAfterUse()
            ? R.string.alarm_alert_dismiss_and_delete_text
            : R.string.alarm_alert_dismiss_text);

        // Setup Content Action
        Intent viewAlarmIntent = AlarmInstance.createIntent(context, AlarmActivity.class, instance.mId);
        PendingIntent contentIntent = PendingIntent.getActivity(context, ALARM_FIRING_NOTIFICATION_ID,
            viewAlarmIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Setup up dismiss action
        Intent dismissIntent = AlarmStateManager.createStateChangeIntent(
            context, instance, AlarmStateManager.ALARM_DISMISS_TAG, AlarmInstance.DISMISSED_STATE, globalIntentId);
        dismissIntent.putExtra(AlarmStateManager.FROM_NOTIFICATION_EXTRA, true);
        dismissIntent.setClass(context, AlarmActionRoutingActivity.class);

        PendingIntent dismissPendingIntent = PendingIntent.getActivity(context,
            ALARM_FIRING_NOTIFICATION_ID, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Setup delete intent (swipe on Android 14+: direct broadcast to AlarmStateManager, never blocked in the background)
        Intent deleteIntent = AlarmStateManager.createStateChangeIntent(
            context, instance, AlarmStateManager.ALARM_DISMISS_TAG, AlarmInstance.DISMISSED_STATE, globalIntentId);
        deleteIntent.putExtra(AlarmStateManager.FROM_NOTIFICATION_EXTRA, true);
        deleteIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

        PendingIntent deletePendingIntent = PendingIntent.getBroadcast(context,
            ALARM_FIRING_NOTIFICATION_ID, deleteIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, FIRING_NOTIFICATION_CHANNEL_ID)
            .setContentTitle(instance.getLabelOrDefault(localizedContext))
            .setContentText(AlarmUtils.getFormattedTime(localizedContext, instance.getAlarmTime()))
            .setContentIntent(contentIntent)
            .setDeleteIntent(deletePendingIntent)
            .setColor(ContextCompat.getColor(context, R.color.notificationColor))
            .setSmallIcon(R.drawable.ic_tab_alarm_static)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS)
            .setWhen(0)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLocalOnly(true);

        // Setup Snooze Action only if snooze duration has NOT been set to "None" in the settings
        // or if "Enable alarm snooze actions" is enabled in the alarm editing panel.
        if (instance.mSnoozeDuration != ALARM_SNOOZE_DURATION_DISABLED) {
            Intent snoozeIntent = AlarmStateManager.createStateChangeIntent(
                context, instance, AlarmStateManager.ALARM_SNOOZE_TAG, AlarmInstance.SNOOZE_STATE, globalIntentId);
            snoozeIntent.putExtra(AlarmStateManager.FROM_NOTIFICATION_EXTRA, true);
            snoozeIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

            PendingIntent snoozePendingIntent = PendingIntent.getBroadcast(context,
                ALARM_FIRING_NOTIFICATION_ID, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            notification.addAction(R.drawable.ic_snooze, localizedContext.getString(R.string.alarm_alert_snooze_text), snoozePendingIntent);
        }

        notification.addAction(R.drawable.ic_alarm_off, dismissActionTitle, dismissPendingIntent);

        // Setup fullscreen intent
        Intent fullScreenIntent = createFullScreenIntent(context, instance);
        notification.setFullScreenIntent(PendingIntent.getActivity(context, ALARM_FIRING_NOTIFICATION_ID, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE), true);

        clearNotification(context, instance);

        final Notification builtNotification = notification.build();

        if (context instanceof Service) {
            int foregroundServiceType = 0;

            if (SdkUtils.isAtLeastAndroid14()) {
                foregroundServiceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED;
            }

            ServiceCompat.startForeground((Service) context, ALARM_FIRING_NOTIFICATION_ID, builtNotification, foregroundServiceType);
        } else {
            NotificationManagerCompat nm = NotificationManagerCompat.from(context);

            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Always false, because notification activation is always checked when the application is started.
                return;
            }

            nm.notify(ALARM_FIRING_NOTIFICATION_ID, builtNotification);
        }
    }

    public static synchronized void clearNotification(@NonNull Context context, @NonNull AlarmInstance instance) {
        LogUtils.v("Clearing notifications for alarm instance: " + instance.mId);
        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        final int id = instance.hashCode();
        nm.cancel(id);
        updateUpcomingAlarmGroupNotification(context, id, null);
        updateMissedAlarmGroupNotification(context, id, null);
    }

    static boolean shouldShowMissedNotification(@NonNull AlarmInstance instance) {
        return !instance.mSkipMissedAlarmNotification;
    }

    /**
     * Updates the notification for an existing alarm.
     */
    public static void updateNotification(@NonNull Context context, @NonNull AlarmInstance instance, @NonNull String languageCode,
                                          int globalIntentId) {

        switch (instance.mAlarmState) {
            case AlarmInstance.NOTIFICATION_STATE -> showUpcomingNotification(context, instance, languageCode, globalIntentId);
            case AlarmInstance.FIRED_STATE -> showAlarmNotification(context, instance, languageCode, globalIntentId);
            case AlarmInstance.SNOOZE_STATE -> showSnoozeNotification(context, instance, languageCode, globalIntentId);
            case AlarmInstance.MISSED_STATE -> {
                if (shouldShowMissedNotification(instance)) {
                    showMissedNotification(context, instance, languageCode);
                }
            }
            default -> LogUtils.d("No notification to update");
        }
    }

    @NonNull
    public static Intent createViewAlarmIntent(@NonNull Context context, @NonNull AlarmInstance instance) {
        final long alarmId = instance.mAlarmId == null ? Alarm.INVALID_ID : instance.mAlarmId;
        return Alarm.createIntent(context, DeskClock.class, alarmId)
            .putExtra(AlarmFragment.SCROLL_TO_ALARM_INTENT_EXTRA, alarmId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /**
     * Alarm notifications are sorted chronologically. Missed alarms are sorted chronologically
     * <strong>after</strong> all upcoming/snoozed alarms by including the "MISSED" prefix on the
     * sort key.
     *
     * @param instance the alarm instance for which the notification is generated
     * @return the sort key that specifies the order of this alarm notification
     */
    @NonNull
    private static String createSortKey(@NonNull AlarmInstance instance) {
        final String timeKey = SORT_KEY_FORMAT.format(instance.getAlarmTime().getTime());
        final boolean missedAlarm = instance.mAlarmState == AlarmInstance.MISSED_STATE;
        return missedAlarm ? ("MISSED " + timeKey) : timeKey;
    }

}
