// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static android.Manifest.permission.POST_NOTIFICATIONS;

import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.best.deskclock.DeskClockApplication;

public class PermissionUtils {

    private static final String PERMISSION_POWER_OFF_ALARM = "org.codeaurora.permission.POWER_OFF_ALARM";

    /**
     * @return {@code true} when Ignore Battery Optimizations permission is granted; {@code false} otherwise.
     */
    public static boolean isIgnoringBatteryOptimizations() {
        final Context appContext = DeskClockApplication.getAppContext();
        final PowerManager powerManager = appContext.getSystemService(PowerManager.class);
        return powerManager.isIgnoringBatteryOptimizations(appContext.getPackageName());
    }

    /**
     * @return {@code true} when Notifications permission is granted; {@code false} otherwise.
     */
    public static boolean areNotificationsEnabled() {
        final Context appContext = DeskClockApplication.getAppContext();
        if (SdkUtils.isAtLeastAndroid13()) {
            return ContextCompat.checkSelfPermission(appContext, POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        } else {
            return NotificationManagerCompat.from(appContext).areNotificationsEnabled();
        }
    }

    /**
     * @return {@code true} when "Do Not Disturb" permission is granted; {@code false} otherwise.
     */
    public static boolean isDNDPermissionEnabled() {
        NotificationManager notificationManager = DeskClockApplication.getAppContext().getSystemService(NotificationManager.class);
        return notificationManager.isNotificationPolicyAccessGranted();
    }

    /**
     * @return {@code true} when "Display over other apps" permission is granted; {@code false} otherwise.
     * Used to show alarms on the cover screen of a folded phone.
     */
    public static boolean canDrawOverlays() {
        return Settings.canDrawOverlays(DeskClockApplication.getAppContext());
    }

    /**
     * @return {@code true} when Full Screen Notifications permission is granted for Android 14+; {@code false} otherwise.
     */
    public static boolean areFullScreenNotificationsEnabled() {
        if (SdkUtils.isAtLeastAndroid14()) {
            final NotificationManager notificationManager =
                DeskClockApplication.getAppContext().getSystemService(NotificationManager.class);
            return notificationManager.canUseFullScreenIntent();
        }

        return false;
    }

    /**
     * @return {@code true} when essential permissions are not granted; {@code false} otherwise.
     */
    public static boolean areEssentialPermissionsNotGranted() {
        return !isIgnoringBatteryOptimizations()
            || !areNotificationsEnabled()
            || SdkUtils.isAtLeastAndroid14() && !areFullScreenNotificationsEnabled();
    }

    /**
     * Grant or revoke Power-off alarm permission (available only on specific devices).
     */
    public static void grantPowerOffAlarmPermission(@NonNull FragmentActivity activity) {
        int powerOffAlarmCode = 1001;

        if (activity.checkSelfPermission(PERMISSION_POWER_OFF_ALARM) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{PERMISSION_POWER_OFF_ALARM}, powerOffAlarmCode);
        }
    }

}
