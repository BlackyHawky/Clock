/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.data;

import static android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP;
import static android.text.format.DateUtils.MINUTE_IN_MILLIS;
import static com.best.deskclock.data.Timer.State.EXPIRED;
import static com.best.deskclock.data.Timer.State.RESET;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_END_OF_RINGTONE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ADVANCED_AUDIO_PLAYBACK;
import static com.best.deskclock.settings.PreferencesKeys.KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.quicksettings.TileService;
import android.util.ArraySet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.events.Events;
import com.best.deskclock.ringtone.RingtonePlayer;
import com.best.deskclock.tiles.TimerTileService;
import com.best.deskclock.timer.TimerAlertReceiver;
import com.best.deskclock.timer.TimerKlaxon;
import com.best.deskclock.timer.TimerService;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * All {@link Timer} data is accessed via this model.
 */
public final class TimerModel {

    /**
     * AlarmManager enforces a 5-second minimum futurity (MIN_FUTURITY) on scheduled alarms.
     * Timers with less remaining time use a short wakelock + Handler callback to fire on time.
     */
    private static final long WAKELOCK_THRESHOLD_MS = 5000L;

    /**
     * Running timers less than this threshold are left running/expired; greater than this
     * threshold are considered missed.
     */
    private static final long MISSED_THRESHOLD = -MINUTE_IN_MILLIS;

    private final Context mContext;

    private final SharedPreferences mPrefs;
    private PowerManager.WakeLock mCpuWakeLock;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private Runnable mAutoSilenceRunnable;

    @SuppressWarnings("FieldCanBeLocal")
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
        (sharedPreferences, key) -> {
            if (KEY_ADVANCED_AUDIO_PLAYBACK.equals(key) || KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE.equals(key)) {
                boolean enabled = SettingsDAO.isAutoRoutingToExternalAudioDevice(sharedPreferences);
                TimerKlaxon.setAutoRoutingEnabled(enabled);
            }
        };

    /**
     * The alarm manager system service that calls back when timers expire.
     */
    private final AlarmManager mAlarmManager;

    /**
     * The model from which notification data are fetched.
     */
    private final NotificationModel mNotificationModel;

    /**
     * The model from which ringtone data are fetched.
     */
    private final RingtoneModel mRingtoneModel;

    /**
     * Used to create and destroy system notifications related to timers.
     */
    private final NotificationManagerCompat mNotificationManager;

    /**
     * Update timer notification when locale changes.
     */
    @SuppressWarnings("FieldCanBeLocal")
    private final BroadcastReceiver mLocaleChangedReceiver = new LocaleChangedReceiver();

    /**
     * The listeners to notify when a timer is added, updated or removed.
     */
    private final List<TimerListener> mTimerListeners = new ArrayList<>();

    /**
     * Delegate that builds platform-specific timer notifications.
     */
    private final TimerNotificationBuilder mNotificationBuilder = new TimerNotificationBuilder();

    /**
     * The ids of expired timers for which the ringer is ringing. Not all expired timers have their
     * ids in this collection. If a timer was already expired when the app was started its id will
     * be absent from this collection.
     */
    @SuppressLint("NewApi")
    private final Set<Integer> mRingingIds = new ArraySet<>();

    /**
     * The uri of the default ringtone to use for timers until the user explicitly chooses one.
     */
    private Uri mDefaultTimerRingtoneUri;

    /**
     * The uri of the ringtone to play for timers.
     */
    private Uri mTimerRingtoneUri;

    /**
     * The title of the ringtone to play for timers.
     */
    private String mTimerRingtoneTitle;

    /**
     * A mutable copy of the timers.
     */
    private List<Timer> mTimers;

    /**
     * A mutable copy of the expired timers.
     */
    private List<Timer> mExpiredTimers;

    /**
     * A mutable copy of the missed timers.
     */
    private List<Timer> mMissedTimers;

    /**
     * The service that keeps this application in the foreground while a heads-up timer
     * notification is displayed. Marking the service as foreground prevents the operating system
     * from killing this application while expired timers are actively firing.
     */
    private Service mService;

    TimerModel(@NonNull Context context, @NonNull SharedPreferences prefs, @NonNull RingtoneModel ringtoneModel,
               @NonNull NotificationModel notificationModel) {

        mContext = context.getApplicationContext();
        mPrefs = prefs;
        mRingtoneModel = ringtoneModel;
        mNotificationModel = notificationModel;
        mNotificationManager = NotificationManagerCompat.from(context);
        mAlarmManager = mContext.getSystemService(AlarmManager.class);

        prefs.registerOnSharedPreferenceChangeListener(mPrefListener);

        // Update timer notification when locale changes.
        final IntentFilter localeBroadcastFilter = new IntentFilter();
        localeBroadcastFilter.addAction(Intent.ACTION_LOCALE_CHANGED);

        if (SdkUtils.isAtLeastAndroid13()) {
            localeBroadcastFilter.addAction(Intent.ACTION_APPLICATION_LOCALE_CHANGED);
        }

        if (SdkUtils.isAtLeastAndroid13()) {
            mContext.registerReceiver(mLocaleChangedReceiver, localeBroadcastFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            mContext.registerReceiver(mLocaleChangedReceiver, localeBroadcastFilter);
        }
    }

    static void schedulePendingIntent(@NonNull AlarmManager alarmManager, long triggerTime, @NonNull PendingIntent pendingIntent) {
        // Ensure the timer fires even if the device is dozing.
        alarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, triggerTime, pendingIntent);
    }

    /**
     * @param timerListener to be notified when timers are added, updated and removed
     */
    void addTimerListener(@NonNull TimerListener timerListener) {
        mTimerListeners.add(timerListener);
    }

    /**
     * @param timerListener to no longer be notified when timers are added, updated and removed
     */
    void removeTimerListener(@NonNull TimerListener timerListener) {
        mTimerListeners.remove(timerListener);
    }

    /**
     * @return all defined timers in their creation order
     */
    List<Timer> getTimers() {
        return getMutableTimers();
    }

    /**
     * @return all expired timers in their expiration order
     */
    List<Timer> getExpiredTimers() {
        return getMutableExpiredTimers();
    }

    /**
     * @return all missed timers in their expiration order
     */
    private List<Timer> getMissedTimers() {
        return getMutableMissedTimers();
    }

    /**
     * @param timerId identifies the timer to return
     * @return the timer with the given {@code timerId}
     */
    @Nullable
    Timer getTimer(int timerId) {
        for (Timer timer : getMutableTimers()) {
            if (timer.getId() == timerId) {
                return timer;
            }
        }

        return null;
    }

    /**
     * @param length            the length of the timer in milliseconds
     * @param label             describes the purpose of the timer
     * @param buttonAddTime     the time indicated in the timer "Add time" button
     * @param buttonRemoveTime  the time indicated in the timer "Remove time" button
     * @param ringtone          the timer ringtone
     * @param autoSilence       the auto silence duration
     * @param crescendoDuration the volume crescendo duration
     * @param isVibrate         {@code true} indicates the timer should vibrate when it is expired
     * @param vibrationPattern  the vibration pattern
     * @param isFlashOn         {@code true} indicates the flash should turn on when the timer is expired
     * @param turnOffMedia      {@code true} indicates the media should turn off when the timer is expired
     * @param deleteAfterUse    {@code true} indicates the timer should be deleted when it is reset
     * @param categoryIds       the category ids
     * @return the newly added timer
     */
    @NonNull
    Timer addTimer(long length, @Nullable String label, @NonNull String buttonAddTime, @NonNull String buttonRemoveTime,
                   @Nullable Uri ringtone, int autoSilence, int crescendoDuration, boolean isVibrate, @NonNull String vibrationPattern,
                   boolean isFlashOn, boolean turnOffMedia, boolean deleteAfterUse, @NonNull long[] categoryIds) {

        // Create the timer instance.
        Timer timer = new Timer(-1, RESET, length, length, Timer.UNUSED, Timer.UNUSED, length, label, buttonAddTime, buttonRemoveTime,
            ringtone, autoSilence, crescendoDuration, isVibrate, vibrationPattern, isFlashOn, turnOffMedia, deleteAfterUse, categoryIds);

        // Add the timer to permanent storage.
        timer = TimerDAO.addTimer(mPrefs, timer);

        // Add the timer to the cache.
        getMutableTimers().add(0, timer);

        // Update the timer notification (Heads-Up notification is unaffected by this change).
        updateNotification();

        // Update the timer tile.
        updateQuickSettingsTile();

        // Notify listeners of the change.
        for (TimerListener timerListener : mTimerListeners) {
            timerListener.timerAdded(timer);
        }

        return timer;
    }

    /**
     * @param service used to start foreground notifications related to expired timers
     * @param timer   the timer to be expired
     */
    void expireTimer(@Nullable Service service, @NonNull Timer timer) {
        if (mService == null) {
            // If this is the first expired timer, retain the service that will be used to start
            // the heads-up notification in the foreground.
            mService = service;
        } else if (mService != service) {
            // If this is not the first expired timer, the service should match the one given when
            // the first timer expired.
            LogUtils.wtf("Expected TimerServices to be identical");
        }

        updateTimer(timer.expire());
    }

    /**
     * Updates a given timer.
     *
     * @param timer an updated timer to store
     */
    void updateTimer(@NonNull Timer timer) {
        final Timer before = doUpdateTimer(timer);

        updateNotificationProgressBar(timer);

        // Update the notification after updating the timer data.
        updateNotification();

        // If the timer started or stopped being expired, update the heads-up notification.
        if (before.getState() != timer.getState()) {
            if (before.isExpired() || timer.isExpired()) {
                updateHeadsUpNotification();
            }
        }

        // Update the timer tile.
        updateQuickSettingsTile();
    }

    /**
     * Deletes a given timer.
     *
     * @param timer        the timer to be deleted
     * @param eventLabelId the label of the timer event to send; 0 if no event should be sent
     */
    void removeTimer(@NonNull Timer timer, @StringRes int eventLabelId) {
        doRemoveTimer(timer, eventLabelId);

        // Update the timer notifications after removing the timer data.
        if (timer.isMissed()) {
            updateMissedNotification();
        } else if (timer.isExpired()) {
            updateHeadsUpNotification();
        } else {
            updateNotification();
        }

        cancelNotificationProgressBar(timer);

        // Update the timer tile after removing the timer data.
        updateQuickSettingsTile();
    }

    /**
     * Resets a given timer.
     *
     * @param timer        the timer to be reset
     * @param eventLabelId the label of the timer event to send; 0 if no event should be sent
     */
    public void resetTimer(@NonNull Timer timer, @StringRes int eventLabelId) {
        doResetTimer(timer, eventLabelId);

        // Update the notification after updating the timer data.
        if (timer.isMissed()) {
            updateMissedNotification();
        } else if (timer.isExpired()) {
            updateHeadsUpNotification();
        } else {
            updateNotification();
        }

        cancelNotificationProgressBar(timer);

        // Update the timer tile after updating the timer data.
        updateQuickSettingsTile();
    }

    /**
     * Update timers after system reboot.
     */
    void updateTimersAfterReboot() {
        final List<Timer> timers = new ArrayList<>(getTimers());
        for (Timer timer : timers) {
            doUpdateAfterRebootTimer(timer);

            updateNotificationProgressBar(timer);
        }

        // Update the notifications once after all timers are updated.
        updateNotification();
        updateMissedNotification();
        updateHeadsUpNotification();

        // Update the timer tile once after all timers are updated.
        updateQuickSettingsTile();
    }

    /**
     * Update timers after time set.
     */
    void updateTimersAfterTimeSet() {
        final List<Timer> timers = new ArrayList<>(getTimers());
        for (Timer timer : timers) {
            doUpdateAfterTimeSetTimer(timer);

            updateNotificationProgressBar(timer);
        }

        // Update the notifications once after all timers are updated.
        updateNotification();
        updateMissedNotification();
        updateHeadsUpNotification();

        // Update the timer tile once after all timers are updated.
        updateQuickSettingsTile();
    }

    /**
     * Resets or deletes all expired timers.
     *
     * @param eventLabelId the label of the timer event to send; 0 if no event should be sent
     */
    void resetOrDeleteExpiredTimers(@StringRes int eventLabelId) {
        final List<Timer> timers = new ArrayList<>(getTimers());
        boolean hasChanged = false;

        for (Timer timer : timers) {
            if (timer.isExpired()) {
                if (timer.getDeleteAfterUse()) {
                    doRemoveTimer(timer, eventLabelId);
                } else {
                    doResetTimer(timer, eventLabelId);
                }

                hasChanged = true;
            }
        }

        if (hasChanged) {
            // Update the notifications once after all timers are updated.
            updateHeadsUpNotification();

            // Update the timer tile once after all timers are updated.
            updateQuickSettingsTile();
        }
    }

    /**
     * Resets or deletes all missed timers.
     *
     * @param eventLabelId the label of the timer event to send; 0 if no event should be sent
     */
    void resetOrDeleteMissedTimers(@StringRes int eventLabelId) {
        final List<Timer> timers = new ArrayList<>(getTimers());
        for (Timer timer : timers) {
            if (timer.isMissed()) {
                if (timer.getDeleteAfterUse()) {
                    doRemoveTimer(timer, eventLabelId);
                } else {
                    doResetTimer(timer, eventLabelId);
                }
            }
        }

        // Update the notifications once after all timers are updated.
        updateMissedNotification();

        // Update the timer tile once after all timers are updated.
        updateQuickSettingsTile();
    }

    /**
     * Returns the list of all timer categories.
     */
    @NonNull
    List<TimerCategory> getTimerCategories() {
        return TimerCategoryDAO.getTimerCategories(mPrefs);
    }

    /**
     * Creates and adds a new timer category with the given name.
     */
    @NonNull
    TimerCategory addTimerCategory(@NonNull String name) {
        return TimerCategoryDAO.addTimerCategory(mPrefs, name);
    }

    /**
     * Renames an existing timer category.
     */
    void renameTimerCategory(long categoryId, @NonNull String newName) {
        TimerCategoryDAO.renameTimerCategory(mPrefs, categoryId, newName);
    }

    /**
     * Removes a timer category and optionally deletes its associated timers.
     */
    void removeTimerCategory(long categoryId, boolean deleteAssociatedTimers) {
        TimerCategoryDAO.removeTimerCategory(mPrefs, categoryId);

        // Reset the default timer category setting if it pointed to the deleted category
        if (SettingsDAO.getDefaultTimerCategory(mPrefs) == categoryId) {
            SettingsDAO.setDefaultTimerCategory(mPrefs, CategoryUtils.DEFAULT_CATEGORY_ID);
        }

        final List<Timer> timers = new ArrayList<>(getMutableTimers());
        for (Timer timer : timers) {
            final long[] currentIds = timer.getCategoryIds();
            final List<Long> remainingIds = new ArrayList<>(currentIds.length);
            boolean belongsToCategory = false;

            for (long id : currentIds) {
                if (id == categoryId) {
                    belongsToCategory = true;
                } else {
                    remainingIds.add(id);
                }
            }

            if (!belongsToCategory) {
                continue;
            }

            if (deleteAssociatedTimers && remainingIds.isEmpty()) {
                // Only delete if the timer belonged exclusively to this category
                removeTimer(timer, R.string.label_deskclock);
            } else {
                final long[] newIds;
                if (remainingIds.isEmpty()) {
                    newIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
                } else {
                    newIds = new long[remainingIds.size()];
                    for (int i = 0; i < remainingIds.size(); i++) {
                        newIds[i] = remainingIds.get(i);
                    }
                }
                updateTimer(timer.setCategoryIds(newIds));
            }
        }
    }

    /**
     * @return the uri of the default ringtone to play for all timers when no user selection exists
     */
    Uri getDefaultTimerRingtoneUri() {
        if (mDefaultTimerRingtoneUri == null) {
            mDefaultTimerRingtoneUri = RingtoneUtils.getResourceUri(mContext, R.raw.default_app_ringtone);
        }

        return mDefaultTimerRingtoneUri;
    }

    /**
     * @return the uri of the ringtone to play for all timers
     */
    Uri getTimerRingtoneUri() {
        if (mTimerRingtoneUri == null) {
            mTimerRingtoneUri = SettingsDAO.getTimerRingtoneUri(mPrefs, getDefaultTimerRingtoneUri());
        }

        return mTimerRingtoneUri;
    }

    /**
     * @param uri the uri of the ringtone to play for all timers
     */
    void setTimerRingtoneUri(@NonNull Uri uri) {
        SettingsDAO.setTimerRingtoneUri(mPrefs, uri);

        mTimerRingtoneUri = null;
        mTimerRingtoneTitle = null;
    }

    /**
     * @return the title of the ringtone that is played for all timers
     */
    String getTimerRingtoneTitle() {
        if (mTimerRingtoneTitle == null) {
            if (RingtoneUtils.RINGTONE_SILENT.equals(getTimerRingtoneUri())) {
                // Special case: no ringtone has a title of "Silent".
                mTimerRingtoneTitle = mContext.getString(R.string.silent_ringtone_title);
            } else {
                final Uri defaultUri = getDefaultTimerRingtoneUri();
                final Uri uri = getTimerRingtoneUri();

                if (defaultUri.equals(uri)) {
                    // Special case: default ringtone has a title of "Timer Expired".
                    mTimerRingtoneTitle = mContext.getString(R.string.default_timer_ringtone_title);
                } else {
                    mTimerRingtoneTitle = mRingtoneModel.getRingtoneTitle(uri);
                }
            }
        }

        return mTimerRingtoneTitle;
    }

    /**
     * @return the duration for which a timer can ring before expiring and being reset
     */
    long getTimerAutoSilenceDuration(@NonNull Timer timer) {
        return timer.getAutoSilence();
    }

    private List<Timer> getMutableTimers() {
        if (mTimers == null) {
            mTimers = TimerDAO.getTimers(mPrefs, getDefaultTimerRingtoneUri());
        }

        return mTimers;
    }

    /**
     * Load timers from SharedPreferences after a restore or reset of settings
     */
    public void loadTimers() {
        mTimers = TimerDAO.getTimers(mPrefs, getDefaultTimerRingtoneUri());
    }

    private List<Timer> getMutableExpiredTimers() {
        if (mExpiredTimers == null) {
            mExpiredTimers = new ArrayList<>();

            for (Timer timer : getMutableTimers()) {
                if (timer.isExpired()) {
                    mExpiredTimers.add(timer);
                }
            }

            Collections.sort(mExpiredTimers, Timer.createTimerStateComparator(SettingsDAO.getTimerSortingPreference(mPrefs)));
        }

        return mExpiredTimers;
    }

    private List<Timer> getMutableMissedTimers() {
        if (mMissedTimers == null) {
            mMissedTimers = new ArrayList<>();

            for (Timer timer : getMutableTimers()) {
                if (timer.isMissed()) {
                    mMissedTimers.add(timer);
                }
            }

            Collections.sort(mMissedTimers, Timer.createTimerStateComparator(SettingsDAO.getTimerSortingPreference(mPrefs)));
        }

        return mMissedTimers;
    }

    /**
     * This method updates timer data without updating notifications. This is useful in bulk-update
     * scenarios so the notifications are only rebuilt once.
     *
     * @param timer an updated timer to store
     * @return the state of the timer prior to the update
     */
    private Timer doUpdateTimer(@NonNull Timer timer) {
        // Retrieve the cached form of the timer.
        final List<Timer> timers = getMutableTimers();

        int index = -1;
        for (int i = 0; i < timers.size(); i++) {
            if (timers.get(i).getId() == timer.getId()) {
                index = i;
                break;
            }
        }

        if (index == -1) {
            return timer;
        }

        final Timer before = timers.get(index);

        // If no change occurred, ignore this update.
        if (timer.equals(before)) {
            return timer;
        }

        // Update the timer in permanent storage.
        TimerDAO.updateTimer(mPrefs, timer);

        // Update the timer in the cache.
        final Timer oldTimer = timers.set(index, timer);

        // Clear the cache of expired timers if the timer changed to/from expired.
        if (before.isExpired() || timer.isExpired()) {
            mExpiredTimers = null;
        }
        // Clear the cache of missed timers if the timer changed to/from missed.
        if (before.isMissed() || timer.isMissed()) {
            mMissedTimers = null;
        }

        // Update the timer expiration callback.
        updateAlarmManager();

        // Update the timer ringer.
        updateRinger(before, timer);

        // Notify listeners of the change.
        for (TimerListener timerListener : mTimerListeners) {
            timerListener.timerUpdated(before, timer);
        }

        return oldTimer;
    }

    /**
     * Removes timer data without updating notifications. This is useful in bulk-remove
     * scenarios so the notifications are only rebuilt once.
     *
     * @param timer an existing timer to be removed
     */
    private void doRemoveTimer(@NonNull Timer timer, @StringRes int eventLabelId) {
        if (eventLabelId != 0) {
            Events.sendTimerEvent(R.string.action_delete, eventLabelId);
        }

        // Cancel the specific notification before clearing the timer from memory.
        int notificationId = mNotificationModel.getUnexpiredTimerNotificationId(timer.getId());
        mNotificationManager.cancel(notificationId);

        // Remove the timer from permanent storage.
        TimerDAO.removeTimer(mPrefs, timer);

        // Remove the timer from the cache.
        final List<Timer> timers = getMutableTimers();

        int index = -1;
        for (int i = 0; i < timers.size(); i++) {
            if (timers.get(i).getId() == timer.getId()) {
                index = i;
                break;
            }
        }

        // If the timer cannot be located there is nothing to remove.
        if (index == -1) {
            return;
        }

        timer = timers.remove(index);

        // Clear the cache of expired timers if a new expired timer was added.
        if (timer.isExpired()) {
            mExpiredTimers = null;
        }

        // Clear the cache of missed timers if a new missed timer was added.
        if (timer.isMissed()) {
            mMissedTimers = null;
        }

        // Update the timer expiration callback.
        updateAlarmManager();

        // Update the timer ringer.
        updateRinger(timer, null);

        // Notify listeners of the change.
        for (TimerListener timerListener : mTimerListeners) {
            timerListener.timerRemoved(timer);
        }
    }

    /**
     * Resets timer data without updating notifications.
     *
     * @param timer an existing timer to be reset
     */
    private void doResetTimer(@NonNull Timer timer, @StringRes int eventLabelId) {
        if (!timer.isReset()) {
            final Timer reset = timer.reset();
            doUpdateTimer(reset);
            if (eventLabelId != 0) {
                Events.sendTimerEvent(R.string.action_reset, eventLabelId);
            }
        }
    }

    /**
     * This method updates/removes timer data after a reboot without updating notifications.
     *
     * @param timer the timer to be updated
     */
    private void doUpdateAfterRebootTimer(@NonNull Timer timer) {
        Timer updated = timer.updateAfterReboot();
        if (updated.getRemainingTime() < MISSED_THRESHOLD && updated.isRunning()) {
            updated = updated.miss();
        }
        doUpdateTimer(updated);
    }

    private void doUpdateAfterTimeSetTimer(@NonNull Timer timer) {
        final Timer updated = timer.updateAfterTimeSet();
        doUpdateTimer(updated);
    }

    /**
     * Updates the callback given to this application from the {@link AlarmManager} that signals the
     * expiration of the next timer. If no timers are currently set to expire (i.e. no running
     * timers exist) then this method clears the expiration callback from AlarmManager.
     */
    private void updateAlarmManager() {
        // Locate the next firing timer if one exists.
        Timer nextExpiringTimer = null;
        for (Timer timer : getMutableTimers()) {
            if (timer.isRunning()) {
                if (nextExpiringTimer == null) {
                    nextExpiringTimer = timer;
                } else if (timer.getExpirationTime() < nextExpiringTimer.getExpirationTime()) {
                    nextExpiringTimer = timer;
                }
            }
        }

        // Build the intent that signals the timer expiration.
        final Intent intent = TimerService.createTimerExpiredIntent(mContext, nextExpiringTimer);

        if (nextExpiringTimer == null) {
            // Cancel the existing timer expiration callback.
            intent.setClass(mContext, TimerAlertReceiver.class);
            final PendingIntent pi = PendingIntent.getBroadcast(mContext, 0, intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);

            if (pi != null) {
                mAlarmManager.cancel(pi);
                pi.cancel();
            }
            return;
        }

        final long remainingTime = nextExpiringTimer.getRemainingTime();

        if (remainingTime <= 0) {
            try {
                ContextCompat.startForegroundService(mContext, intent);
                return;
            } catch (Exception e) {
                // Fallback: let AlarmManager -> TimerAlertReceiver handle it
                LogUtils.e("Failed to start TimerService directly, falling back to AlarmManager", e);
            }
        }

        // Update the existing timer expiration callback.
        intent.setClass(mContext, TimerAlertReceiver.class);
        final PendingIntent pi = PendingIntent.getBroadcast(mContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        if (remainingTime > 0 && remainingTime <= WAKELOCK_THRESHOLD_MS) {
            PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(mContext);
            wl.acquire(remainingTime + 1500L);
            AppExecutors.getMainThread().postDelayed(this::updateAlarmManager, remainingTime);
        }

        schedulePendingIntent(mAlarmManager, nextExpiringTimer.getExpirationTime(), pi);
    }

    /**
     * Starts and stops the ringer for timers if the change to the timer demands it.
     *
     * @param before the state of the timer before the change; {@code null} indicates added
     * @param after  the state of the timer after the change; {@code null} indicates delete
     */
    private void updateRinger(@Nullable Timer before, @Nullable Timer after) {
        // Retrieve the states before and after the change.
        final Timer.State beforeState = before == null ? null : before.getState();
        final Timer.State afterState = after == null ? null : after.getState();

        // If the timer state did not change, the ringer state is unchanged.
        if (beforeState == afterState) {
            return;
        }

        // If the timer is the first to expire, start ringing.
        if (afterState == EXPIRED && mRingingIds.add(after.getId())) {
            if (mRingingIds.size() == 1) {
                acquireTimerWakeLock();
            }

            RingtonePlayer.Config playerConfig = new RingtonePlayer.Config(
                SettingsDAO.isAutoRoutingToExternalAudioDevice(mPrefs),
                SettingsDAO.shouldUseCustomMediaVolume(mPrefs),
                SettingsDAO.getExternalAudioDeviceVolumeValue(mPrefs)
            );

            TimerKlaxon.Config klaxonConfig = new TimerKlaxon.Config(
                SettingsDAO.isAdvancedAudioPlaybackEnabled(mPrefs),
                playerConfig
            );

            TimerKlaxon.start(after, klaxonConfig);

            stopRingtoneAfterDelay(after);
        }

        // If the expired timer was the last to reset, stop ringing.
        if (beforeState == EXPIRED && mRingingIds.remove(before.getId()) && mRingingIds.isEmpty()) {
            TimerKlaxon.stop();
            TimerKlaxon.releaseResources();
            releaseTimerWakeLock();

            if (mAutoSilenceRunnable != null) {
                mMainHandler.removeCallbacks(mAutoSilenceRunnable);
                mAutoSilenceRunnable = null;
            }
        }
    }

    /**
     * Stop timer ringing after a duration selected in Timers settings.
     */
    private void stopRingtoneAfterDelay(@NonNull Timer timer) {
        long duration;

        // Timer silence has been set to "Never"
        if (getTimerAutoSilenceDuration(timer) == TIMEOUT_NEVER) {
            return;
        }

        // Timer silence has been set to "At the end of the ringtone"
        if (getTimerAutoSilenceDuration(timer) == TIMEOUT_END_OF_RINGTONE) {
            duration = RingtoneUtils.getRingtoneDuration(mContext, mTimerRingtoneUri);
        } else {
            duration = getTimerAutoSilenceDuration(timer) * 1000L;
        }

        if (mAutoSilenceRunnable != null) {
            mMainHandler.removeCallbacks(mAutoSilenceRunnable);
        }

        mAutoSilenceRunnable = () -> {
            TimerKlaxon.stop();
            TimerKlaxon.releaseResources();
            markExpiredTimersAsMissed();
            releaseTimerWakeLock();
        };

        mMainHandler.postDelayed(mAutoSilenceRunnable, duration);
    }

    void markExpiredTimersAsMissed() {
        final List<Timer> timers = new ArrayList<>(getTimers());
        for (Timer timer : timers) {
            if (timer.isExpired()) {
                doUpdateTimer(timer.miss());
            }
        }

        updateMissedNotification();

        updateHeadsUpNotification();

        updateQuickSettingsTile();
    }

    @SuppressLint("WakelockTimeout")
    private void acquireTimerWakeLock() {
        if (mCpuWakeLock == null) {
            mCpuWakeLock = AlarmAlertWakeLock.createPartialWakeLock(mContext);
            mCpuWakeLock.setReferenceCounted(false);
        }

        if (!mCpuWakeLock.isHeld()) {
            mCpuWakeLock.acquire();
        }
    }

    private void releaseTimerWakeLock() {
        if (mCpuWakeLock != null && mCpuWakeLock.isHeld()) {
            mCpuWakeLock.release();
        }
    }

    /**
     * Updates the notification controlling unexpired timers. This notification is only displayed
     * when the application is not open.
     */
    void updateNotification() {
        if (ContextCompat.checkSelfPermission(mContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Always false, because notification activation is always checked when the application is started.
            return;
        }

        final boolean inForeground = mNotificationModel.isApplicationInForeground();
        final Timer primaryTimer = getPrimaryTimer(inForeground);
        final String languageCode = SettingsDAO.getLanguageCode(mPrefs);
        final boolean useMetric = SdkUtils.isAtLeastAndroid17() && SettingsDAO.areTimerMetricNotificationsEnabled(mPrefs);
        final boolean useLiveUpdate = !useMetric
            && SdkUtils.isAtLeastAndroid16()
            && SettingsDAO.areTimerLiveUpdateNotificationsEnabled(mPrefs);

        for (Timer timer : getMutableTimers()) {
            int notificationId = mNotificationModel.getUnexpiredTimerNotificationId(timer.getId());

            // Notifications should be displayed if the app is not open and the timer is unexpired.
            if (!inForeground && (timer.isRunning() || timer.isPaused())) {
                final boolean isPrimary = (primaryTimer != null && timer.getId() == primaryTimer.getId());
                final Notification notification;

                if (useMetric) {
                    notification =
                        mNotificationBuilder.buildMetricNotification(mContext, mNotificationModel, timer, languageCode, isPrimary);
                } else if (useLiveUpdate) {
                    notification =
                        mNotificationBuilder.buildLiveUpdateNotification(mContext, mNotificationModel, timer, languageCode, isPrimary);
                } else {
                    notification = mNotificationBuilder.build(mContext, mNotificationModel, timer, languageCode);
                }

                mNotificationManager.notify(notificationId, notification);
            } else {
                mNotificationManager.cancel(notificationId);
            }
        }

        // Display or delete the summary notification
        updateSummaryNotification();
    }

    /**
     * Retrieves the most relevant active timer to display when the application is in the background.
     *
     * <p>Priority is given to running timers over paused ones. If multiple timers share
     * the same state, the one with the shortest remaining time is selected.</p>
     *
     * @param inForeground {@code true} if the application is currently in the foreground
     * @return the primary {@link Timer}, or {@code null} if the app is in the foreground or if no active timers exist
     */
    @Nullable
    public Timer getPrimaryTimer(boolean inForeground) {
        Timer primaryTimer = null;

        if (!inForeground) {
            for (Timer timer : getMutableTimers()) {
                if (timer.isRunning() || timer.isPaused()) {
                    if (primaryTimer == null) {
                        primaryTimer = timer;
                    } else if (timer.isRunning() && primaryTimer.isPaused()) {
                        // A running timer always takes priority over a paused timer.
                        primaryTimer = timer;
                    } else if (timer.isRunning() == primaryTimer.isRunning()
                        && timer.getRemainingTime() < primaryTimer.getRemainingTime()) {
                        // For the same status, select the timer with the shortest remaining time.
                        primaryTimer = timer;
                    }
                }
            }
        }

        return primaryTimer;
    }

    /**
     * Updates the notification controlling missed timers. This notification is only displayed when
     * the application is not open.
     */
    void updateMissedNotification() {
        if (ContextCompat.checkSelfPermission(mContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Always false, because notification activation is always checked when the application is started.
            return;
        }

        final boolean inForeground = mNotificationModel.isApplicationInForeground();

        for (Timer timer : getMutableTimers()) {
            int notificationId = mNotificationModel.getMissedTimerNotificationId(timer.getId());

            // Notifications should be displayed if the app is not open and the timer is missed.
            if (!inForeground && timer.isMissed()) {
                Notification notification = mNotificationBuilder.buildMissed(
                    mContext, mNotificationModel, timer, SettingsDAO.getLanguageCode(mPrefs), SettingsDAO.isSingleTimerModeEnabled(mPrefs));
                mNotificationManager.notify(notificationId, notification);
            } else {
                mNotificationManager.cancel(notificationId);
            }
        }

        updateSummaryNotification();
    }

    private void updateSummaryNotification() {
        boolean hasActiveTimers = false;
        for (Timer timer : getMutableTimers()) {
            if (timer.isRunning() || timer.isPaused()) {
                hasActiveTimers = true;
                break;
            }
        }

        boolean hasMissedTimers = !getMissedTimers().isEmpty();

        if ((hasActiveTimers || hasMissedTimers) && !mNotificationModel.isApplicationInForeground()) {
            Notification summary = mNotificationBuilder.buildSummaryNotification(mContext, mNotificationModel);
            mNotificationManager.notify(mNotificationModel.getSummaryNotificationId(), summary);
        } else {
            mNotificationManager.cancel(mNotificationModel.getSummaryNotificationId());
        }
    }

    /**
     * Updates the heads-up notification controlling expired timers. This heads-up notification is
     * displayed whether the application is open or not.
     */
    void updateHeadsUpNotification() {
        // Nothing can be done with the heads-up notification without a valid service reference.
        if (mService == null) {
            return;
        }

        final List<Timer> expired = getExpiredTimers();

        // If no expired timers exist, stop the service (which cancels the foreground notification).
        if (expired.isEmpty()) {
            mService.stopSelf();
            mService = null;
            return;
        }

        // Otherwise build and post a foreground notification reflecting the latest expired timers.
        final boolean inForeground = mNotificationModel.isApplicationInForeground();

        final Notification notification = mNotificationBuilder.buildHeadsUp(
            mContext,
            expired,
            SettingsDAO.getLanguageCode(mPrefs),
            mNotificationModel,
            SettingsDAO.isSingleTimerModeEnabled(mPrefs),
            inForeground
        );
        final int notificationId = mNotificationModel.getExpiredTimerNotificationId();
        int foregroundServiceType = 0;

        if (SdkUtils.isAtLeastAndroid14()) {
            foregroundServiceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED;
        }

        ServiceCompat.startForeground(mService, notificationId, notification, foregroundServiceType);
    }

    /**
     * Schedules background alarms to update the notification progress bar at specific
     * milestones (25%, 50%, and 75% of the total duration).
     *
     * <p>This feature is only applicable for devices running Android 16 and above.
     * Any existing progress bar updates for this timer are canceled before scheduling new ones.</p>
     *
     * @param timer the timer for which to schedule progress bar updates
     */
    private void updateNotificationProgressBar(@NonNull Timer timer) {
        if (!SdkUtils.isAtLeastAndroid16()) {
            return;
        }

        cancelNotificationProgressBar(timer);

        boolean useMetric = SdkUtils.isAtLeastAndroid17() && SettingsDAO.areTimerMetricNotificationsEnabled(mPrefs);
        if (useMetric || !SettingsDAO.areTimerLiveUpdateNotificationsEnabled(mPrefs) || !timer.isRunning()) {
            return;
        }

        final long totalLength = timer.getTotalLength();
        if (totalLength <= 0) {
            return;
        }

        final long currentElapsedTime = totalLength - timer.getRemainingTime();
        final double[] milestones = {0.25, 0.50, 0.75};

        for (int i = 0; i < milestones.length; i++) {
            long targetElapsedTime = (long) (totalLength * milestones[i]);

            if (targetElapsedTime > currentElapsedTime) {
                long timeUntilTrigger = targetElapsedTime - currentElapsedTime;
                long triggerTime = Utils.elapsedRealtime() + timeUntilTrigger;

                Intent intent = TimerService.createUpdateNotificationIntent(mContext);
                intent.setClass(mContext, TimerAlertReceiver.class);

                int requestCode = (timer.getId() * 10) + i;
                final PendingIntent pi = PendingIntent.getBroadcast(mContext, requestCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

                schedulePendingIntent(mAlarmManager, triggerTime, pi);
            }
        }
    }

    /**
     * Cancels any previously scheduled background alarms responsible for updating the notification progress bar
     * of the specified timer.
     *
     * <p>This method has no effect on devices running below Android 16.</p>
     *
     * @param timer the timer whose progress bar updates should be canceled
     */
    private void cancelNotificationProgressBar(@NonNull Timer timer) {
        if (!SdkUtils.isAtLeastAndroid16()) {
            return;
        }

        for (int i = 0; i < 3; i++) {
            Intent intent = TimerService.createUpdateNotificationIntent(mContext);
            intent.setClass(mContext, TimerAlertReceiver.class);

            int requestCode = (timer.getId() * 10) + i;
            final PendingIntent pi = PendingIntent.getBroadcast(mContext, requestCode, intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);

            if (pi != null) {
                mAlarmManager.cancel(pi);
                pi.cancel();
            }
        }
    }

    /**
     * Update the timer tile in the quick settings panel.
     */
    private void updateQuickSettingsTile() {
        if (SdkUtils.isAtLeastAndroid7()) {
            TileService.requestListeningState(mContext, new ComponentName(mContext, TimerTileService.class));
        }
    }

    /**
     * Update the default timer ringtone.
     * This is only necessary when updating the app to version 2.42.
     */
    boolean migrateDefaultTimerRingtone(@NonNull Set<String> oldUris, @NonNull Uri newUri) {
        boolean success = TimerDAO.migrateDefaultTimerRingtone(mPrefs, oldUris, newUri);

        if (success) {
            invalidateTimerRingtoneCache();
        }

        return success;
    }

    void invalidateTimerRingtoneCache() {
        mDefaultTimerRingtoneUri = null;
        mTimerRingtoneUri = null;
        mTimerRingtoneTitle = null;
    }

    /**
     * Update the timer notification in response to a locale change.
     */
    private final class LocaleChangedReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            mTimerRingtoneTitle = null;
            updateNotification();
            updateMissedNotification();
            updateHeadsUpNotification();
        }
    }

}
