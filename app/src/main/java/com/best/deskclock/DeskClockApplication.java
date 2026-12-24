/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock;

import static com.best.deskclock.settings.PreferencesDefaultValues.DARK_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEBUG_LANGUAGE_CODE;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_SYSTEM_LANGUAGE_CODE;
import static com.best.deskclock.settings.PreferencesDefaultValues.LIGHT_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.PURPLE_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesDefaultValues.RED_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesDefaultValues.SYSTEM_THEME;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_LANGUAGE_CODE;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.preference.PreferenceManager;

import com.best.deskclock.controller.Controller;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.LogEventTracker;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.io.File;
import java.util.Locale;
import java.util.Objects;

public class DeskClockApplication extends Application implements Application.ActivityLifecycleCallbacks {

    private static DeskClockApplication sInstance;
    private DataModel mDataModel;

    private int mStartedActivities = 0;
    private boolean mIsChangingConfiguration = false;

    @Override
    public void onCreate() {
        super.onCreate();

        sInstance = this;

        SharedPreferences prefs = getDefaultSharedPreferences();

        initDebugAndNightlyDefaults(prefs);

        applySystemNightMode(SettingsDAO.getTheme(prefs));

        mDataModel = DataModel.getDataModel();
        mDataModel.init(prefs);

        UiDataModel.getUiDataModel().init(prefs);

        Controller controller = Controller.getController();
        controller.init(prefs);
        controller.addEventTracker(new LogEventTracker());
        controller.updateShortcuts();

        if (SdkUtils.isAtLeastAndroid8()) {
            NotificationUtils.updateNotificationChannels();
        }

        registerActivityLifecycleCallbacks(this);
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        if (mStartedActivities == 0 && !mIsChangingConfiguration) {
            mDataModel.setApplicationInForeground(true);
        }

        mIsChangingConfiguration = false;
        mStartedActivities++;
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        mStartedActivities--;

        if (mStartedActivities == 0) {
            if (!activity.isChangingConfigurations()) {
                mDataModel.setApplicationInForeground(false);
            } else {
                mIsChangingConfiguration = true;
            }
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}
    @Override public void onActivityResumed(@NonNull Activity activity) {}
    @Override public void onActivityPaused(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}

    private void initDebugAndNightlyDefaults(@NonNull SharedPreferences prefs) {
        if (!prefs.contains(KEY_ACCENT_COLOR)) {
            if (Utils.isDebugBuild()) {
                prefs.edit().putString(KEY_ACCENT_COLOR, RED_ACCENT_COLOR).apply();
            } else if (Utils.isNightlyBuild()) {
                prefs.edit().putString(KEY_ACCENT_COLOR, PURPLE_ACCENT_COLOR).apply();
            }
        }

        if (!prefs.contains(KEY_LANGUAGE_CODE)) {
            if (Utils.isDebugBuild() || Utils.isNightlyBuild()) {
                prefs.edit().putString(KEY_LANGUAGE_CODE, DEBUG_LANGUAGE_CODE).apply();
            }
        }
    }

    private void applySystemNightMode(@NonNull String theme) {
        switch (theme) {
            case SYSTEM_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            case LIGHT_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
            case DARK_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        }
    }

    public static Context getAppContext() {
        return Objects.requireNonNull(sInstance, "DeskClockApplication not initialized");
    }

    public static Context getProtectedStorageContext() {
        return getAppContext().createDeviceProtectedStorageContext();
    }

    /**
     * Creates and returns a {@link Context} configured with the user's preferred Locale.
     *
     * <p>If the user selected the system default language, the system Locale is used.
     * Otherwise, a Locale is built from the stored custom language code.</p>
     *
     * @return A new Context whose configuration applies the selected Locale.
     */
    @SuppressLint("AppBundleLocaleChanges")
    @NonNull
    public static Context getLocalizedContext() {
        final Context appContext = getAppContext();
        final String languageCode = SettingsDAO.getLanguageCode(getDefaultSharedPreferences());

        Locale locale = null;
        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();

        if (appLocales.isEmpty()) {
            if (languageCode != null
                && !DEFAULT_SYSTEM_LANGUAGE_CODE.equals(languageCode)
                && !languageCode.isEmpty()) {
                locale = Locale.forLanguageTag(languageCode);
            }
        } else {
            locale = appLocales.get(0);
        }

        if (locale == null) {
            return appContext;
        }

        // Normalize legacy JVM language codes to modern ISO standards
        String langOnly = locale.getLanguage();
        String normalizedLang = switch (langOnly) {
            case "iw" -> "he";
            case "in" -> "id";
            case "ji" -> "yi";
            default -> langOnly;
        };

        if (!normalizedLang.equals(langOnly)) {
            locale = new Locale.Builder()
                .setLocale(locale)
                .setLanguage(normalizedLang)
                .build();
        }

        Configuration config = new Configuration(appContext.getResources().getConfiguration());
        config.setLocale(locale);

        return appContext.createConfigurationContext(config);
    }

    /**
     * Returns the default {@link SharedPreferences} instance from the underlying storage context.
     */
    public static SharedPreferences getDefaultSharedPreferences() {
        final Context appContext = getAppContext();
        final Context storageContext = getProtectedStorageContext();

        final String name = appContext.getPackageName() + "_preferences";
        final File prefs = new File(storageContext.getDataDir(), "shared_prefs/" + name + ".xml");

        if (!prefs.exists()) {
            if (!storageContext.moveSharedPreferencesFrom(appContext, name)) {
                LogUtils.wtf("Failed to migrate shared preferences");
            }
        }

        return PreferenceManager.getDefaultSharedPreferences(storageContext);
    }

}
