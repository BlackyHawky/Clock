// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_HOME_TIME_ZONE;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ENABLE_CITY_FLAG;
import static com.best.deskclock.settings.PreferencesKeys.KEY_HOME_TIME_ZONE;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.util.Locale;
import java.util.TimeZone;

final class TimeZoneModel {

    private final SharedPreferences mPrefs;

    private TimeZones mCachedTimeZones;

    private String mCachedLocaleTag;

    /**
     * Retain a hard reference to the shared preference observer to prevent it from being garbage
     * collected. See {@link SharedPreferences#registerOnSharedPreferenceChangeListener} for detail.
     */
    @SuppressWarnings("FieldCanBeLocal")
    private final SharedPreferences.OnSharedPreferenceChangeListener mPreferenceListener = new PreferenceListener();

    /**
     * Clears data structures containing data that is locale-sensitive.
     */
    @SuppressWarnings("FieldCanBeLocal")
    private final BroadcastReceiver mLocaleChangedReceiver = new LocaleChangedReceiver();

    TimeZoneModel(@NonNull Context context, @NonNull SharedPreferences prefs) {
        mPrefs = prefs;

        // Clear caches affected by locale when locale changes.
        final IntentFilter localeBroadcastFilter = new IntentFilter();
        localeBroadcastFilter.addAction(Intent.ACTION_LOCALE_CHANGED);

        if (SdkUtils.isAtLeastAndroid13()) {
            localeBroadcastFilter.addAction(Intent.ACTION_APPLICATION_LOCALE_CHANGED);
        }

        if (SdkUtils.isAtLeastAndroid13()) {
            context.registerReceiver(mLocaleChangedReceiver, localeBroadcastFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(mLocaleChangedReceiver, localeBroadcastFilter);
        }

        // Clear caches affected by preferences when preferences change.
        prefs.registerOnSharedPreferenceChangeListener(mPreferenceListener);
    }

    /**
     * @return a description of the time zones available for selection
     */
    @NonNull
    synchronized TimeZones getTimeZones() {
        checkLocaleCache();

        final long currentTime = Utils.currentTimeMillis();

        if (mCachedTimeZones == null || hasOffsetChanged(currentTime)) {
            mCachedTimeZones = TimeZoneDAO.getTimeZones(currentTime, SettingsDAO.isCityFlagEnabled(mPrefs));
        }

        return mCachedTimeZones;
    }

    /**
     * @param timeZoneId identifies the timezone to locate.
     * @return the timezone name with the {@code timeZoneId}; {@code null} if it does not exist.
     */
    @Nullable
    CharSequence getTimeZoneDisplayName(@NonNull String timeZoneId) {
        return getTimeZones().getTimeZoneName(timeZoneId);
    }

    /**
     * @return {@code true} if the users wants to automatically show a clock for their home timezone
     * when they have traveled outside of that timezone.
     */
    boolean getShowHomeClock() {
        if (!SettingsDAO.getAutoShowHomeClock(mPrefs)) {
            return false;
        }

        // Show the home clock if the current time and home time differ.
        // (By using UTC offset for this comparison the various DST rules are considered)
        final TimeZone defaultTZ = TimeZone.getDefault();
        final TimeZone homeTimeZone = getHomeTimeZone(defaultTZ);
        final long now = Utils.currentTimeMillis();
        return homeTimeZone.getOffset(now) != defaultTZ.getOffset(now);
    }

    /**
     * @return the user's home timezone.
     */
    TimeZone getHomeTimeZone(@NonNull TimeZone defaultTZ) {
        String timeZoneId = mPrefs.getString(KEY_HOME_TIME_ZONE, DEFAULT_HOME_TIME_ZONE);

        final TimeZones timeZones = getTimeZones();

        // If the recorded home timezone is legal, use it.

        if (timeZones.contains(timeZoneId)) {
            return TimeZone.getTimeZone(timeZoneId);
        }

        // No legal home timezone has yet been recorded, attempt to record the default.
        timeZoneId = defaultTZ.getID();

        if (timeZones.contains(timeZoneId)) {
            mPrefs.edit().putString(KEY_HOME_TIME_ZONE, timeZoneId).apply();
        }

        // The timezone returned here may be valid or invalid. When it matches TimeZone.getDefault()
        // the Home city will not show, regardless of its validity.
        return defaultTZ;
    }

    private void checkLocaleCache() {
        String currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags();

        if (currentTag.isEmpty()) {
            currentTag = Locale.getDefault().toLanguageTag();
        }

        if (mCachedLocaleTag == null) {
            mCachedLocaleTag = currentTag;
        } else if (!mCachedLocaleTag.equals(currentTag)) {
            mCachedLocaleTag = currentTag;
            mCachedTimeZones = null;
        }
    }

    private boolean hasOffsetChanged(long currentTime) {
        if (mCachedTimeZones == null) {
            return true;
        }

        final CharSequence[] ids = mCachedTimeZones.timeZoneIds();
        final int[] offsets = mCachedTimeZones.timeZoneOffsets();

        for (int i = 0; i < ids.length; i++) {
            final int currentOffset = TimeZone.getTimeZone(ids[i].toString()).getOffset(currentTime);

            if (currentOffset != offsets[i]) {
                return true;
            }
        }

        return false;
    }

    /**
     * Cached information that is locale-sensitive must be cleared in response to locale changes.
     */
    private final class LocaleChangedReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            mCachedTimeZones = null;
        }
    }

    /**
     * This receiver is notified when shared preferences change. Cached information built on preferences must be cleared.
     */
    private final class PreferenceListener implements SharedPreferences.OnSharedPreferenceChangeListener {
        @Override
        public void onSharedPreferenceChanged(@NonNull SharedPreferences prefs, @Nullable String key) {
            if (KEY_ENABLE_CITY_FLAG.equals(key)) {
                mCachedTimeZones = null;
            }
        }
    }

}
