// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.base;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_BACKGROUND_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_FEATURES_TO_DISPLAY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_SKIP_MISSED_ALARM_NOTIFICATION_FEATURE_MIGRATED;
import static com.best.deskclock.settings.PreferencesKeys.KEY_SCREENSAVER_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_FEATURES_TO_DISPLAY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_RINGTONE;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.PowerManager;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.utils.FileUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;

import java.io.File;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * BroadcastReceiver triggered when the application package is replaced
 * (typically after an update). This receiver is responsible for restoring
 * all scheduled alarms by re-registering every existing AlarmInstance.
 * <p>
 * Since updating the app invalidates existing PendingIntents, this ensures
 * that all alarms continue to function normally after the update.
 * <p>
 * Note: This receiver must not be directBootAware, as
 * ACTION_MY_PACKAGE_REPLACED is only delivered to receivers running in
 * credential-protected storage.
 */
public class PackageReplacedReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }

        LogUtils.i("MY_PACKAGE_REPLACED received");

        final Context appContext = context.getApplicationContext();
        final SharedPreferences prefs = getDefaultSharedPreferences(appContext);
        final PendingResult result = goAsync();
        final PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(appContext);
        wl.acquire(60_000L);

        AppExecutors.getDiskIO().execute(() -> {
            try {
                // Update all the alarm instances
                AlarmStateManager.fixAlarmInstances(appContext, prefs);

                // Update all the timer keys stored in SharedPreferences
                updateTimerKeys(prefs);

                // Update the blur setting keys stored in SharedPreferences
                migrateBlurSettings(prefs);

                // Update the default alarm background color stored in SharedPreferences
                migrateAlarmBackgroundColor(prefs);

                // Migrate all system ringtones currently used by alarms to the device's protected storage
                RingtoneUtils.migrateSystemRingtonesToLocal(appContext);

                // Update all the "per alarm" keys stored in SharedPreferences
                updatePerAlarmKeys(prefs);

                // Update all the "per timer" keys stored in SharedPreferences
                updatePerTimerKeys(prefs);

                // Update the default timer ringtone
                migrateDefaultTimerRingtone(appContext, prefs);
            } finally {
                result.finish();

                if (wl.isHeld()) {
                    wl.release();
                }

                LogUtils.v("PackageReplacedReceiver finished");
            }
        });
    }

    @SuppressLint("ApplySharedPref")
    private void updateTimerKeys(@NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Update timer keys started");

        SharedPreferences.Editor editor = prefs.edit();
        Map<String, ?> allEntries = prefs.getAll();
        boolean hasChanges = false;

        for (Map.Entry<String, ?> entry : allEntries.entrySet()) {
            String oldKey = entry.getKey();

            if (oldKey.startsWith("delete_after_use_") && !oldKey.startsWith(PreferencesKeys.DELETE_AFTER_USE)) {
                String timerId = oldKey.replace("delete_after_use_", "");
                String newKey = PreferencesKeys.DELETE_AFTER_USE + timerId;
                boolean oldValue = prefs.getBoolean(oldKey, false);

                // Migrate values
                editor.putBoolean(newKey, oldValue);

                // Delete the old keys
                editor.remove(oldKey);
                hasChanges = true;
            } else if (oldKey.startsWith("timer_button_time") && !oldKey.startsWith(PreferencesKeys.BUTTON_TIME)) {
                String timerId = oldKey.replace("timer_button_time", "");
                String newKey = PreferencesKeys.BUTTON_TIME + timerId;
                String oldTime = prefs.getString(oldKey, String.valueOf(SettingsDAO.getDefaultTimeToAddToTimer(prefs)));

                // Migrate values
                editor.putString(newKey, oldTime);

                // Delete the old keys
                editor.remove(oldKey);
                hasChanges = true;
            }
        }

        if (hasChanges) {
            editor.commit();
            LogUtils.i("PackageReplacedReceiver - Timer keys cleaned up successfully");
        } else {
            LogUtils.i("PackageReplacedReceiver - Timer key have already been changed");
        }
    }

    @SuppressLint("ApplySharedPref")
    private void migrateBlurSettings(@NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Migration of blur settings started");

        SharedPreferences.Editor editor = prefs.edit();
        boolean hasChanges = false;

        if (prefs.contains("key_enable_alarm_blur_effect")) {
            boolean wasEnabled = prefs.getBoolean("key_enable_alarm_blur_effect", false);
            if (!wasEnabled) {
                editor.putInt(KEY_ALARM_BLUR_INTENSITY, 0);
            }

            editor.remove("key_enable_alarm_blur_effect");
            hasChanges = true;
        }

        if (prefs.contains("key_enable_timer_blur_effect")) {
            boolean wasEnabled = prefs.getBoolean("key_enable_timer_blur_effect", false);
            if (!wasEnabled) {
                editor.putInt(KEY_TIMER_BLUR_INTENSITY, 0);
            }

            editor.remove("key_enable_timer_blur_effect");
            hasChanges = true;
        }

        if (prefs.contains("key_enable_screensaver_blur_effect")) {
            boolean wasEnabled = prefs.getBoolean("key_enable_screensaver_blur_effect", false);
            if (!wasEnabled) {
                editor.putInt(KEY_SCREENSAVER_BLUR_INTENSITY, 0);
            }

            editor.remove("key_enable_screensaver_blur_effect");
            hasChanges = true;
        }

        if (hasChanges) {
            editor.commit();
            LogUtils.i("PackageReplacedReceiver - Blur settings migrated successfully");
        } else {
            LogUtils.i("PackageReplacedReceiver - Migration of blur settings have already been changed");
        }
    }

    @SuppressLint("ApplySharedPref")
    private void migrateAlarmBackgroundColor(@NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Migration of alarm background color started");

        String key = KEY_ALARM_BACKGROUND_COLOR;

        if (prefs.contains(key)) {
            int savedColor = prefs.getInt(key, 0);
            int oldDefaultColor = Color.parseColor("#FF191C1E");

            if (savedColor == oldDefaultColor) {
                SharedPreferences.Editor editor = prefs.edit();
                editor.remove(key);
                editor.commit();

                LogUtils.i("PackageReplacedReceiver - Alarm background color setting migrated successfully");
            } else {
                LogUtils.i("PackageReplacedReceiver - Migration of alarm background have already been changed");
            }
        }
    }

    @SuppressLint("ApplySharedPref")
    private void updatePerAlarmKeys(@NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Update \"Per alarm\" settings started");

        SharedPreferences.Editor editor = prefs.edit();
        boolean hasChanges = false;

        Set<String> currentFeatures = new HashSet<>(
            prefs.getStringSet(KEY_ALARM_FEATURES_TO_DISPLAY, DEFAULT_ALARM_FEATURES_TO_DISPLAY)
        );

        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_auto_silence", VISIBLE_AUTO_SILENCE);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_snooze_duration", VISIBLE_SNOOZE_DURATION);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_missed_repeat_limit", VISIBLE_MISSED_ALARM_REPEAT_LIMIT);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_volume_crescendo_duration", VISIBLE_CRESCENDO_DURATION);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_volume", VISIBLE_VOLUME);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_math_hardness_level", VISIBLE_MATH_HARDNESS_LEVEL);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_vibration_pattern", VISIBLE_VIBRATION_PATTERN);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_alarm_background_image", VISIBLE_BACKGROUND_IMAGE);

        if (!prefs.getBoolean(KEY_SKIP_MISSED_ALARM_NOTIFICATION_FEATURE_MIGRATED, false)) {
            currentFeatures.add(VISIBLE_SKIP_MISSED_ALARM_NOTIFICATION);
            editor.putBoolean(KEY_SKIP_MISSED_ALARM_NOTIFICATION_FEATURE_MIGRATED, true);
            hasChanges = true;
        }

        if (hasChanges) {
            editor.putStringSet(KEY_ALARM_FEATURES_TO_DISPLAY, currentFeatures);
            editor.commit();
            LogUtils.i("PackageReplacedReceiver - Per alarm keys migrated and cleaned up successfully");
        } else {
            LogUtils.i("PackageReplacedReceiver - Update \"Per alarm\" settings have already been changed");
        }
    }

    @SuppressLint("ApplySharedPref")
    private void updatePerTimerKeys(@NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Update \"Per timer\" settings started");

        SharedPreferences.Editor editor = prefs.edit();
        boolean hasChanges = false;

        Set<String> currentFeatures = new HashSet<>(
            prefs.getStringSet(KEY_TIMER_FEATURES_TO_DISPLAY, DEFAULT_TIMER_FEATURES_TO_DISPLAY)
        );

        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_timer_auto_silence", VISIBLE_TIMER_AUTO_SILENCE);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_timer_volume_crescendo_duration", VISIBLE_TIMER_CRESCENDO_DURATION);
        hasChanges |= migrateAndRemoveOldKey(prefs, editor, currentFeatures, "key_enable_per_timer_vibration_pattern", VISIBLE_TIMER_VIBRATION_PATTERN);

        if (hasChanges) {
            editor.putStringSet(KEY_TIMER_FEATURES_TO_DISPLAY, currentFeatures);
            editor.commit();
            LogUtils.i("PackageReplacedReceiver - Per timer keys migrated and cleaned up successfully");
        } else {
            LogUtils.i("PackageReplacedReceiver - Update \"Per timer\" settings have already been changed");
        }
    }

    private boolean migrateAndRemoveOldKey(SharedPreferences prefs, SharedPreferences.Editor editor,
                                           Set<String> newFeaturesSet, String oldKey, String newValueConstant) {

        if (prefs.contains(oldKey)) {
            boolean wasEnabled = prefs.getBoolean(oldKey, true);
            if (!wasEnabled) {
                newFeaturesSet.remove(newValueConstant);
            }

            editor.remove(oldKey);
            return true;
        }

        return false;
    }

    @SuppressLint("ApplySharedPref")
    private void migrateDefaultTimerRingtone(@NonNull Context context, @NonNull SharedPreferences prefs) {
        LogUtils.i("PackageReplacedReceiver - Migration of timer ringtone started");

        // Old URIs of the Release and Nightly versions
        final Uri oldReleaseUri = Uri.parse("android.resource://" + context.getPackageName() + "/2131886081");

        // Corresponding older local copies
        final File oldReleaseFile = FileUtils.getLocalRingtoneFile(context, oldReleaseUri);

        // All legacy URIs to be migrated
        final Set<String> oldUris = new HashSet<>();
        oldUris.add(oldReleaseUri.toString());
        oldUris.add(Uri.fromFile(oldReleaseFile).toString());

        // New ringtone
        final Uri newUri = RingtoneUtils.getResourceUri(context, R.raw.default_app_ringtone);

        // Migration of the general timer ringtone
        final Uri defaultRingtone = SettingsDAO.getTimerRingtoneUri(prefs, null);

        if (defaultRingtone != null && oldUris.contains(defaultRingtone.toString())) {
            prefs.edit().putString(KEY_TIMER_RINGTONE, newUri.toString()).commit();
        }

        // Migration of individual timer ringtones
        if (DataModel.getDataModel().migrateDefaultTimerRingtone(oldUris, newUri)) {
            LogUtils.i("PackageReplacedReceiver - Individual timer ringtones migrated successfully");
        }

        // Delete old local copies
        FileUtils.clearFile(oldReleaseFile.getAbsolutePath());

        LogUtils.i("PackageReplacedReceiver - Default timer ringtone migrated successfully");
    }

}
