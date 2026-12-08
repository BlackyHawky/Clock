// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.api;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Process;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Stores which installed apps are authorized to access the public alarms API.
 * Default: no app is authorized.
 */
public final class AlarmApiAccessStore {

    private static final String PREFS_NAME = "alarm_api_access";
    private static final String KEY_ALLOWED_PACKAGES = "allowed_packages";

    private AlarmApiAccessStore() {
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static Set<String> getAllowedPackages(@NonNull Context context) {
        Set<String> stored = prefs(context).getStringSet(KEY_ALLOWED_PACKAGES, Collections.emptySet());
        return new HashSet<>(stored == null ? Collections.emptySet() : stored);
    }

    public static boolean isAllowed(@NonNull Context context, @NonNull String packageName) {
        return getAllowedPackages(context).contains(packageName);
    }

    public static void setAllowed(@NonNull Context context, @NonNull String packageName, boolean allowed) {
        Set<String> updated = getAllowedPackages(context);
        if (allowed) {
            updated.add(packageName);
        } else {
            updated.remove(packageName);
        }
        prefs(context).edit().putStringSet(KEY_ALLOWED_PACKAGES, updated).apply();
    }

    /**
     * Returns true when the calling process is authorized.
     * Same-UID (the clock app itself) is always allowed.
     */
    public static boolean isCallerAllowed(@NonNull Context context) {
        int callingUid = Binder.getCallingUid();
        if (callingUid == Process.myUid()) {
            return true;
        }

        PackageManager pm = context.getPackageManager();
        String[] packages = pm.getPackagesForUid(callingUid);
        if (packages == null || packages.length == 0) {
            return false;
        }

        Set<String> allowed = getAllowedPackages(context);
        for (String pkg : packages) {
            if (allowed.contains(pkg)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static String describeCaller(@NonNull Context context) {
        int callingUid = Binder.getCallingUid();
        PackageManager pm = context.getPackageManager();
        String[] packages = pm.getPackagesForUid(callingUid);
        if (packages == null || packages.length == 0) {
            return "uid=" + callingUid;
        }
        return String.join(",", packages) + " (uid=" + callingUid + ")";
    }
}
