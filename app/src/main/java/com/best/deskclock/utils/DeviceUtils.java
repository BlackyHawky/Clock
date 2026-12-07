// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.UserManager;
import android.os.Vibrator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class DeviceUtils {

    /** Delay (in milliseconds) before the power button action becomes active after an alarm starts. */
    public static final long POWER_BUTTON_ACTIVATION_DELAY = 1500;

    /** Interval (in milliseconds) between camera flash toggles when flashing for an alert. */
    public static final long FLASH_TOGGLE_INTERVAL_MS = 500;

    /**
     * Checks whether the current user is unlocked on the device.
     *
     * <p>This method returns {@code true} if the device is running Android 7.0 (API level 24)
     * or higher and the user has completed the unlock process (e.g., after device boot).</p>
     *
     * <p>Accessing certain data or services before the user is unlocked may cause
     * security exceptions or return null results, so this check is useful when working with
     * file-based encryption or user-specific resources.</p>
     *
     * @param context The context used to retrieve the {@link UserManager} system service.
     * @return {@code true} if the user is unlocked and the SDK version is at least Android 7.0;
     * {@code false} otherwise.
     */
    public static boolean isUserUnlocked(@NonNull Context context) {
        // Direct Boot doesn't exist before Android 7
        if (!SdkUtils.isAtLeastAndroid7()) {
            return true;
        }

        UserManager userManager = context.getApplicationContext().getSystemService(UserManager.class);
        // Can't determine, assume unlocked
        if (userManager == null) {
            return true;
        }

        try {
            return userManager.isUserUnlocked();
        } catch (RuntimeException e) {
            LogUtils.e("Error checking user unlocked state", e);
            return true;
        }
    }

    /**
     * Check if the device is running MIUI.
     * <p>
     * By default, HyperOS is excluded from verification.
     * If you want to include HyperOS in the verification, pass excludeHyperOS as false.
     *
     * @param excludeHyperOS Indicate whether to exclude HyperOS.
     * @return {@code true} if the device is running MIUI ; {@code false} otherwise.
     */
    public static boolean isMiui(boolean excludeHyperOS) {
        // Check if the device is from Xiaomi, Redmi or POCO.
        String brand = Build.BRAND.toLowerCase();
        Set<String> xiaomiBrands = new HashSet<>(Arrays.asList("xiaomi", "redmi", "poco"));
        if (!xiaomiBrands.contains(brand)) {
            return false;
        }

        // This feature is present in both MIUI and HyperOS.
        String miuiVersion = getProperty("ro.miui.ui.version.name");
        boolean isMiui = miuiVersion != null && !miuiVersion.trim().isEmpty();
        // This feature is exclusive to HyperOS and is not present in MIUI.
        String hyperOSVersion = getProperty("ro.mi.os.version.name");
        boolean isHyperOS = hyperOSVersion != null && !hyperOSVersion.trim().isEmpty();

        return isMiui && (!excludeHyperOS || !isHyperOS);
    }

    /**
     * Private method to get the value of a system property.
     */
    @Nullable
    private static String getProperty(@NonNull String property) {
        BufferedReader reader = null;
        try {
            Process process = Runtime.getRuntime().exec("getprop " + property);
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()), 1024);
            return reader.readLine();
        } catch (IOException ignored) {
            return null;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Overload of isMiui method with excludeHyperOS set to true by default.
     */
    public static boolean isMiui() {
        return isMiui(true);
    }

    /**
     * @return {@code true} if a vibrator is available on the device. {@code false} otherwise.
     */
    public static boolean hasVibrator(@NonNull Context context) {
        Vibrator vibrator = context.getApplicationContext().getSystemService(Vibrator.class);
        return vibrator != null && vibrator.hasVibrator();
    }

    /**
     * @return {@code true} if the device has a back flash. {@code false} otherwise.
     */
    public static boolean hasBackFlash(@NonNull Context context) {
        CameraManager cameraManager = context.getApplicationContext().getSystemService(CameraManager.class);
        try {
            for (String cameraId : cameraManager.getCameraIdList()) {
                CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(cameraId);
                Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
                Boolean hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);

                if (lensFacing != null && lensFacing == CameraCharacteristics.LENS_FACING_BACK && hasFlash != null && hasFlash) {
                    return true;
                }
            }
        } catch (CameraAccessException e) {
            LogUtils.e("Failed to access the flash unit", e);
        }
        return false;
    }

    /**
     * Returns the ID of the first rear-facing camera equipped with a flash unit, or {@code null} if unavailable.
     */
    @Nullable
    public static String getBackCameraId(@Nullable CameraManager cameraManager) {
        if (cameraManager == null) {
            return null;
        }

        try {
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(id);
                Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
                Boolean hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (lensFacing != null && lensFacing == CameraCharacteristics.LENS_FACING_BACK && Boolean.TRUE.equals(hasFlash)) {
                    return id;
                }
            }
        } catch (CameraAccessException e) {
            LogUtils.e("Failed to access the flash unit", e);
        }

        return null;
    }

    /**
     * Turns the camera flash torch mode on or off for the specified camera ID.
     */
    public static void toggleFlash(@Nullable CameraManager cameraManager, @Nullable String cameraId, boolean state) {
        if (cameraManager == null || cameraId == null) {
            return;
        }

        try {
            cameraManager.setTorchMode(cameraId, state);
        } catch (CameraAccessException e) {
            LogUtils.e("Failed to toggle the flash unit", e);
        }
    }

}
