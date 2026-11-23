/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.data;

import static android.text.format.DateUtils.HOUR_IN_MILLIS;
import static android.text.format.DateUtils.MINUTE_IN_MILLIS;
import static com.best.deskclock.data.Weekdays.Order.MON_TO_SUN;
import static com.best.deskclock.data.Weekdays.Order.SAT_TO_FRI;
import static com.best.deskclock.data.Weekdays.Order.SUN_TO_SAT;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;
import static com.best.deskclock.settings.PreferencesKeys.*;
import static java.util.Calendar.MONDAY;
import static java.util.Calendar.SATURDAY;
import static java.util.Calendar.SUNDAY;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.icu.text.TimeZoneNames;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel.CitySort;
import com.best.deskclock.data.DataModel.ClockStyle;
import com.best.deskclock.data.DataModel.HeadphonesButtonBehavior;
import com.best.deskclock.data.DataModel.PowerButtonBehavior;
import com.best.deskclock.data.DataModel.VolumeButtonBehavior;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * This class encapsulates the storage of application preferences in {@link SharedPreferences}.
 */
public final class SettingsDAO {

    /**
     * Key to a preference that stores the preferred sort order of world cities.
     */
    private static final String KEY_SORT_PREFERENCE = "sort_preference";

    /**
     * Key to a preference that stores the ringtone of an existing alarm.
     */
    public static final String KEY_SELECTED_ALARM_RINGTONE_URI = "selected_alarm_ringtone_uri";

    /**
     * Key to a preference that stores the global broadcast id.
     */
    private static final String KEY_ALARM_GLOBAL_ID = "intent.extra.alarm.global.id";

    /**
     * @return the id used to discriminate relevant AlarmManager callbacks from defunct ones
     */
    public static int getGlobalIntentId(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_ALARM_GLOBAL_ID, -1);
    }

    /**
     * Update the id used to discriminate relevant AlarmManager callbacks from defunct ones
     */
    public static void updateGlobalIntentId(@NonNull SharedPreferences prefs) {
        final int globalId = prefs.getInt(KEY_ALARM_GLOBAL_ID, -1) + 1;
        prefs.edit().putInt(KEY_ALARM_GLOBAL_ID, globalId).apply();
    }

    /**
     * @return {@code true} if the foreground service is enabled to display a persistent notification.
     * {@code false} otherwise.
     */
    public static boolean isForegroundServiceEnabled(@NonNull SharedPreferences prefs) {
        return prefs.getBoolean(KEY_ENABLE_FOREGROUND_SERVICE, DEFAULT_ENABLE_FOREGROUND_SERVICE);
    }

    /**
     * @return an enumerated value indicating the order in which cities are ordered
     */
    public static CitySort getCitySort(@NonNull SharedPreferences prefs) {
        final int defaultSortOrdinal = CitySort.NAME.ordinal();
        final int citySortOrdinal = prefs.getInt(KEY_SORT_PREFERENCE, defaultSortOrdinal);
        return CitySort.values()[citySortOrdinal];
    }

    /**
     * Adjust the sort order of cities.
     */
    static void toggleCitySort(@NonNull SharedPreferences prefs) {
        final CitySort oldSort = getCitySort(prefs);
        final CitySort newSort = oldSort == CitySort.NAME ? CitySort.UTC_OFFSET : CitySort.NAME;
        prefs.edit().putInt(KEY_SORT_PREFERENCE, newSort.ordinal()).apply();
    }

    /**
     * @return sorting of cities by time zone in ascending order, by name or manually.
     */
    public static String getCitySorting(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getString(KEY_SORT_CITIES, DEFAULT_SORT_CITIES_BY_ASCENDING_TIME_ZONE);
    }

    /**
     * @return {@code true} if a flag should be displayed next to the city name; {@code false} otherwise.
     */
    public static boolean isCityFlagEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_ENABLE_CITY_FLAG, DEFAULT_ENABLE_CITY_FLAG);
    }

    /**
     * @return {@code true} if a note can be added to the cities; {@code false} otherwise.
     */
    public static boolean isCityNoteEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_ENABLE_CITY_NOTE, DEFAULT_ENABLE_CITY_NOTE);
    }

    /**
     * @return {@code true} if a clock for the user's home timezone should be automatically
     * displayed when it doesn't match the current timezone
     */
    public static boolean getAutoShowHomeClock(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_AUTO_HOME_CLOCK, DEFAULT_AUTO_HOME_CLOCK);
    }

    /**
     * @return {@code true} if the users wants to automatically show a clock for their home timezone
     * when they have traveled outside of that timezone
     */
    public static boolean getShowHomeClock(@NonNull Context context, @NonNull SharedPreferences prefs) {
        if (!getAutoShowHomeClock(prefs)) {
            return false;
        }

        // Show the home clock if the current time and home time differ.
        // (By using UTC offset for this comparison the various DST rules are considered)
        final TimeZone defaultTZ = TimeZone.getDefault();
        final TimeZone homeTimeZone = SettingsDAO.getHomeTimeZone(context, prefs, defaultTZ);
        final long now = Utils.currentTimeMillis();
        return homeTimeZone.getOffset(now) != defaultTZ.getOffset(now);
    }

    /**
     * @return the user's home timezone
     */
    public static TimeZone getHomeTimeZone(@NonNull Context context, @NonNull SharedPreferences prefs, @NonNull TimeZone defaultTZ) {
        String timeZoneId = prefs.getString(KEY_HOME_TIME_ZONE, DEFAULT_HOME_TIME_ZONE);

        // If the recorded home timezone is legal, use it.
        final TimeZones timeZones = getTimeZones(context, Utils.currentTimeMillis(), isCityFlagEnabled(prefs));
        if (timeZones.contains(timeZoneId)) {
            return TimeZone.getTimeZone(timeZoneId);
        }

        // No legal home timezone has yet been recorded, attempt to record the default.
        timeZoneId = defaultTZ.getID();
        if (timeZones.contains(timeZoneId)) {
            prefs.edit().putString(KEY_HOME_TIME_ZONE, timeZoneId).apply();
        }

        // The timezone returned here may be valid or invalid. When it matches TimeZone.getDefault()
        // the Home city will not show, regardless of its validity.
        return defaultTZ;
    }

    /**
     * @param currentTime timezone offsets created relative to this time
     * @return a description of the time zones available for selection
     */
    @NonNull
    public static TimeZones getTimeZones(@NonNull Context context, long currentTime, boolean isFlagEnabled) {
        final String[] timeZoneIds = context.getResources().getStringArray(R.array.timezone_values);

        // Create TimeZoneDescriptors for each TimeZone so they can be sorted.
        final TimeZoneDescriptor[] descriptors = new TimeZoneDescriptor[timeZoneIds.length];
        final Locale appLocale = Utils.getLocaleFromContext(context);

        for (int i = 0; i < timeZoneIds.length; i++) {
            // Pass only the ID; the name will be generated automatically.
            descriptors[i] = TimeZoneDescriptor.create(context, appLocale, timeZoneIds[i], currentTime, isFlagEnabled);
        }

        Arrays.sort(descriptors);

        // Transfer the TimeZoneDescriptors into parallel arrays for easy consumption by the caller.
        final CharSequence[] tzIds = new CharSequence[descriptors.length];
        final CharSequence[] tzNames = new CharSequence[descriptors.length];
        for (int i = 0; i < descriptors.length; i++) {
            final TimeZoneDescriptor descriptor = descriptors[i];
            tzIds[i] = descriptor.timeZoneId();
            tzNames[i] = descriptor.timeZoneName();
        }

        return new TimeZones(tzIds, tzNames);
    }

    /**
     * @return {@code true} if the Debug settings are displayed for release versions. {@code false} otherwise.
     */
    public static boolean isDebugSettingsDisplayed(@NonNull SharedPreferences prefs) {
        return prefs.getBoolean(KEY_DISPLAY_DEBUG_SETTINGS, DEFAULT_DISPLAY_DEBUG_SETTINGS);
    }

    /**
     * @return {@code true} if a ringtone is played automatically after being selected in the ringtone picker;
     * {@code false} otherwise.
     */
    public static boolean isAutoPlayEnabled(@NonNull SharedPreferences prefs) {
        return prefs.getBoolean(KEY_IS_AUTO_PLAY_ENABLED, true);
    }

    /**
     * Enables automatic ringtone playback after selecting it in the ringtone picker.
     */
    public static void setAutoPlayEnabled(@NonNull SharedPreferences prefs, boolean isEnabled) {
        prefs.edit().putBoolean(KEY_IS_AUTO_PLAY_ENABLED, isEnabled).apply();
    }

    /**
     * @return a value indicating whether analog or digital clocks are displayed in the app
     */
    public static ClockStyle getClockStyle(@NonNull SharedPreferences prefs) {
        return getClockStyle(prefs, KEY_CLOCK_STYLE);
    }

    /**
     * @return the clock dial applied in the Clock tab.
     */
    public static String getClockDial(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getString(KEY_CLOCK_DIAL, DEFAULT_CLOCK_DIAL);
    }

    /**
     * @return the material clock dial applied in the Clock tab.
     */
    public static String getClockDialMaterial(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getString(KEY_CLOCK_DIAL_MATERIAL, DEFAULT_CLOCK_DIAL_MATERIAL);
    }

    /**
     * @return the analog clock size applied in the Clock tab.
     */
    public static int getAnalogClockSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_ANALOG_CLOCK_SIZE, DEFAULT_ANALOG_CLOCK_SIZE);
    }

    /**
     * @return the clock second hand applied in the Clock tab.
     */
    public static String getClockSecondHand(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getString(KEY_CLOCK_SECOND_HAND, DEFAULT_CLOCK_SECOND_HAND);
    }

    /**
     * @return {@code true} if the next alarm is displayed in the clock tab; {@code false} otherwise.
     */
    public static boolean isNextAlarmDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_DISPLAY_NEXT_ALARM, DEFAULT_DISPLAY_NEXT_ALARM);
    }

    /**
     * @return the font applied to the digital clock in the Clock tab.
     */
    public static String getDigitalClockFont(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_DIGITAL_CLOCK_FONT, null);
    }


    /**
     * @return the font size applied in the Clock tab.
     */
    public static int getDigitalClockFontSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_DIGITAL_CLOCK_FONT_SIZE, DEFAULT_DIGITAL_CLOCK_FONT_SIZE);
    }
    /**
     * @return {@code true} if the text is displayed in uppercase in the clock tab; {@code false} otherwise.
     */
    public static boolean isTextUppercaseDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_DISPLAY_TEXT_UPPERCASE, DEFAULT_TEXT_UPPERCASE_DISPLAYED);
    }

    /**
     * @return the font size applied to the date and next alarm in the Clock tab.
     */
    public static int getDateSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_DATE_AND_NEXT_ALARM_SIZE, DEFAULT_CLOCK_TAB_TEXT_SIZE);
    }

    /**
     * @return the font size applied to the city name in the Clock tab.
     */
    public static int getCityNameSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_CITY_NAME_SIZE, DEFAULT_CITY_NAME_SIZE);
    }

    /**
     * @return the font size applied to the city time difference in the Clock tab.
     */
    public static int getCityTimeDifferenceSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_CITY_TIME_DIFFERENCE_SIZE, DEFAULT_CLOCK_TAB_TEXT_SIZE);
    }

    /**
     * @return the font size applied to the city note in the Clock tab.
     */
    public static int getCityNoteSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_CITY_NOTE_SIZE, DEFAULT_CLOCK_TAB_TEXT_SIZE);
    }

    /**
     * @return the font size applied to the city digital clock in the Clock tab.
     */
    public static int getCityDigitalClockSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_CITY_DIGITAL_CLOCK_SIZE, DEFAULT_CITY_DIGITAL_CLOCK_SIZE);
    }

    /**
     * @return the font size applied to the city analog clock in the Clock tab.
     */
    public static int getCityAnalogClockSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getInt(KEY_CITY_ANALOG_CLOCK_SIZE, DEFAULT_ANALOG_CLOCK_SIZE);
    }

    /**
     * @return the theme applied.
     */
    public static String getTheme(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_THEME, SYSTEM_THEME);
    }

    /**
     * @return the accent color applied.
     */
    public static String getAccentColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_ACCENT_COLOR, DEFAULT_ACCENT_COLOR);
    }

    /**
     * @return {@code true} if auto night accent color is enabled. {@code false} otherwise.
     */
    public static boolean isAutoNightAccentColorEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_AUTO_NIGHT_ACCENT_COLOR, DEFAULT_AUTO_NIGHT_ACCENT_COLOR);
    }

    /**
     * @return the night accent color applied.
     */
    public static String getNightAccentColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_NIGHT_ACCENT_COLOR, DEFAULT_NIGHT_ACCENT_COLOR);
    }

    /**
     * @return the dark mode of the applied theme.
     */
    public static String getDarkMode(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_DARK_MODE, DEFAULT_DARK_MODE);
    }

    /**
     * @return the font applied to the app.
     */
    public static String getGeneralFont(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_GENERAL_FONT, null);
    }

    /**
     * @return {@code true} if the background should be displayed in a view. {@code false} otherwise.
     */
    public static boolean isCardBackgroundDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_CARD_BACKGROUND, DEFAULT_CARD_BACKGROUND);
    }

    /**
     * @return {@code true} if the border should be displayed in a view. {@code false} otherwise.
     */
    public static boolean isCardBorderDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_CARD_BORDER, DEFAULT_CARD_BORDER);
    }

    /**
     * @return the custom language code.
     */
    public static String getLanguageCode(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_LANGUAGE_CODE, DEFAULT_SYSTEM_LANGUAGE_CODE);
    }

    /**
     * @return the set of currently visible tabs.
     */
    public static Set<String> getVisibleTabs(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getStringSet(KEY_VISIBLE_TABS, DEFAULT_VISIBLE_TABS);
    }

    /**
     * @return {@code true} if the Alarm tab is visible in the bottom navigation menu. {@code false} otherwise.
     */
    public static boolean isAlarmTabVisible(@NonNull SharedPreferences prefs) {
        return getVisibleTabs(prefs).contains(VISIBLE_TAB_ALARM);
    }

    /**
     * @return {@code true} if the Clock tab is visible in the bottom navigation menu. {@code false} otherwise.
     */
    public static boolean isClockTabVisible(@NonNull SharedPreferences prefs) {
        return getVisibleTabs(prefs).contains(VISIBLE_TAB_CLOCK);
    }

    /**
     * @return {@code true} if the Timer tab is visible in the bottom navigation menu. {@code false} otherwise.
     */
    public static boolean isTimerTabVisible(@NonNull SharedPreferences prefs) {
        return getVisibleTabs(prefs).contains(VISIBLE_TAB_TIMER);
    }

    /**
     * @return {@code true} if the Stopwatch tab is visible in the bottom navigation menu. {@code false} otherwise.
     */
    public static boolean isStopwatchTabVisible(@NonNull SharedPreferences prefs) {
        return getVisibleTabs(prefs).contains(VISIBLE_TAB_STOPWATCH);
    }

    /**
     * @return the tab to be displayed once the application has launched.
     */
    public static int getTabToDisplay(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        final String tabToDisplay = prefs.getString(KEY_TAB_TO_DISPLAY, DEFAULT_TAB_TO_DISPLAY);
        return Integer.parseInt(tabToDisplay);
    }

    /**
     * @return {@code true} if the vibrations are enabled for the buttons. {@code false} otherwise.
     */
    public static boolean isVibrationsEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_VIBRATIONS, DEFAULT_VIBRATIONS);
    }

    /**
     * @return {@code true} if the toolbar title is displayed. {@code false} otherwise.
     */
    public static boolean isToolbarTitleDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_TOOLBAR_TITLE, DEFAULT_TOOLBAR_TITLE);
    }

    /**
     * @return the size of the central FAB.
     */
    public static int getCentralFabSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getInt(KEY_CENTRAL_FAB_SIZE, DEFAULT_CENTRAL_FAB_SIZE);
    }

    /**
     * @return the size of the side FAB.
     */
    public static int getSideFabSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getInt(KEY_SIDE_FAB_SIZE, DEFAULT_SIDE_FAB_SIZE);
    }

    /**
     * @return the tab title visibility.
     */
    public static String getTabTitleVisibility(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_TAB_TITLE_VISIBILITY, DEFAULT_TAB_TITLE_VISIBILITY);
    }

    /**
     * @return {@code true} if the tab indicator is displayed in the bottom navigation menu.
     * {@code false} otherwise.
     */
    public static boolean isTabIndicatorDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_TAB_INDICATOR, DEFAULT_TAB_INDICATOR);
    }

    /**
     * @return the animation when switching tabs.
     */
    public static String getTabAnimation(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getString(KEY_TAB_ANIMATION, DEFAULT_TAB_ANIMATION);
    }

    /**
     * @return {@code true} if the fade transitions are enabled. {@code false} otherwise.
     */
    public static boolean isFadeTransitionsEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_FADE_TRANSITIONS, DEFAULT_FADE_TRANSITIONS);
    }

    /**
     * @return {@code true} if the screen should remain on. {@code false} otherwise.
     */
    public static boolean shouldScreenRemainOn(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_interface_customization.xml
        return prefs.getBoolean(KEY_KEEP_SCREEN_ON, DEFAULT_KEEP_SCREEN_ON);
    }

    /**
     * @return {@code true} if the seconds are displayed on the analog or digital clock.
     * {@code false} otherwise.
     */
    public static boolean areClockSecondsDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_clock.xml
        return prefs.getBoolean(KEY_DISPLAY_CLOCK_SECONDS, DEFAULT_DISPLAY_CLOCK_SECONDS);
    }

    /**
     * @return a value indicating whether analog or digital clocks are displayed on the screensaver.
     */
    public static ClockStyle getScreensaverClockStyle(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return getClockStyle(prefs, KEY_SCREENSAVER_CLOCK_STYLE);
    }

    /**
     * @return the clock dial applied for the screensaver.
     */
    public static String getScreensaverClockDial(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getString(KEY_SCREENSAVER_CLOCK_DIAL, DEFAULT_CLOCK_DIAL);
    }

    /**
     * @return the material clock dial applied for the screensaver.
     */
    public static String getScreensaverClockDialMaterial(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getString(KEY_SCREENSAVER_CLOCK_DIAL_MATERIAL, DEFAULT_CLOCK_DIAL_MATERIAL);
    }

    /**
     * @return the font applied to the digital clock in the screensaver.
     */
    public static String getScreensaverDigitalClockFont(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getString(KEY_SCREENSAVER_DIGITAL_CLOCK_FONT, null);
    }

    /**
     * @return the clock second hand applied for the screensaver.
     */
    public static String getScreensaverClockSecondHand(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getString(KEY_SCREENSAVER_CLOCK_SECOND_HAND, DEFAULT_CLOCK_SECOND_HAND);
    }

    /**
     * @return {@code true} if the next alarm is displayed in the screensaver; {@code false} otherwise.
     */
    public static boolean isScreensaverNextAlarmDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DISPLAY_NEXT_ALARM, DEFAULT_DISPLAY_NEXT_ALARM);
    }

    /**
     * @return {@code true} if the screensaver battery level is displayed.
     * {@code false} otherwise.
     */
    public static boolean isScreensaverBatteryDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_DISPLAY_SCREENSAVER_BATTERY, DEFAULT_DISPLAY_SCREENSAVER_BATTERY);
    }

    /**
     * @return {@code true} if dynamic colors are applied to analog or digital clock.
     * {@code false} otherwise.
     */
    public static boolean areScreensaverClockDynamicColors(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_CLOCK_DYNAMIC_COLORS, DEFAULT_SCREENSAVER_CLOCK_DYNAMIC_COLORS);
    }

    /**
     * @return a value indicating the screensaver clock color.
     */
    public static int getScreensaverClockColorPicker(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_CLOCK_COLOR_PICKER, DEFAULT_SCREENSAVER_CUSTOM_COLOR);
    }

    /**
     * @return a value indicating the screensaver battery level color.
     */
    public static int getScreensaverBatteryColorPicker(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_BATTERY_COLOR_PICKER, DEFAULT_SCREENSAVER_CUSTOM_COLOR);
    }

    /**
     * @return a value indicating the screensaver date color.
     */
    public static int getScreensaverDateColorPicker(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_DATE_COLOR_PICKER, DEFAULT_SCREENSAVER_CUSTOM_COLOR);
    }

    /**
     * @return a value indicating the screensaver next alarm color.
     */
    public static int getScreensaverNextAlarmColorPicker(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_NEXT_ALARM_COLOR_PICKER, DEFAULT_SCREENSAVER_CUSTOM_COLOR);
    }

    /**
     * @return {@code int} the screensaver brightness level at night
     */
    public static int getScreensaverBrightness(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_BRIGHTNESS, DEFAULT_SCREENSAVER_BRIGHTNESS);
    }

    /**
     * @return the analog clock size applied to the screensaver.
     */
    public static int getScreensaverAnalogClockSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_ANALOG_CLOCK_SIZE, DEFAULT_ANALOG_CLOCK_SIZE);
    }

    /**
     * @return {@code true} if the seconds are displayed on the analog or digital clock in the screensaver.
     * {@code false} otherwise.
     */
    public static boolean areScreensaverClockSecondsDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_DISPLAY_SCREENSAVER_CLOCK_SECONDS, DEFAULT_DISPLAY_SCREENSAVER_CLOCK_SECONDS);
    }

    /**
     * @return the font size applied to the alarm digital clock.
     */
    public static int getScreensaverDigitalClockFontSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getInt(KEY_SCREENSAVER_DIGITAL_CLOCK_FONT_SIZE, DEFAULT_DIGITAL_CLOCK_FONT_SIZE);
    }

    /**
     * @return {@code true} if the text is displayed in uppercase in the screensaver;
     * {@code false} otherwise.
     */
    public static boolean isScreensaverTextUppercaseDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DISPLAY_TEXT_UPPERCASE, DEFAULT_SCREENSAVER_TEXT_UPPERCASE_DISPLAYED);
    }

    /**
     * @return {@code true} if the screensaver should show the clock in bold. {@code false} otherwise.
     */
    public static boolean isScreensaverDigitalClockInBold(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DIGITAL_CLOCK_IN_BOLD, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the clock in italic. {@code false} otherwise.
     */
    public static boolean isScreensaverDigitalClockInItalic(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DIGITAL_CLOCK_IN_ITALIC, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the battery level in bold.
     * {@code false} otherwise.
     */
    public static boolean isScreensaverBatteryInBold(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_BATTERY_IN_BOLD, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the battery level in italic.
     * {@code false} otherwise.
     */
    public static boolean isScreensaverBatteryInItalic(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_BATTERY_IN_ITALIC, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the date in bold. {@code false} otherwise.
     */
    public static boolean isScreensaverDateInBold(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DATE_IN_BOLD, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the date in italics. {@code false} otherwise.
     */
    public static boolean isScreensaverDateInItalic(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_DATE_IN_ITALIC, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the next alarm in bold. {@code false} otherwise.
     */
    public static boolean isScreensaverNextAlarmInBold(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_NEXT_ALARM_IN_BOLD, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver should show the next alarm in italic. {@code false} otherwise.
     */
    public static boolean isScreensaverNextAlarmInItalic(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_NEXT_ALARM_IN_ITALIC, DEFAULT_SCREENSAVER_FORMATTING);
    }

    /**
     * @return {@code true} if the screensaver screen should remain on. {@code false} otherwise.
     */
    public static boolean shouldScreensaverScreenRemainOn(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_screensaver.xml
        return prefs.getBoolean(KEY_SCREENSAVER_KEEP_SCREEN_ON, DEFAULT_SCREENSAVER_KEEP_SCREEN_ON);
    }

    /**
     * @return the URI of the image to be displayed in the screensaver.
     */
    public static String getScreensaverBackgroundImage(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_SCREENSAVER_BACKGROUND_IMAGE, null);
    }

    /**
     * @return the blur intensity applied to the screensaver image.
     */
    public static int getScreensaverBlurIntensity(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SCREENSAVER_BLUR_INTENSITY, DEFAULT_BLUR_INTENSITY);
    }

    /**
     * @return the uri of the selected ringtone or the {@code defaultUri} if no explicit selection
     * has yet been made.
     */
    public static Uri getTimerRingtoneUri(@NonNull SharedPreferences prefs, Uri defaultUri) {
        final String uriString = prefs.getString(KEY_TIMER_RINGTONE, null);
        return uriString == null ? defaultUri : Uri.parse(uriString);
    }

    /**
     * @return the duration for which a timer can ring before expiring and being reset.
     */
    public static int getTimerAutoSilenceDuration(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_TIMER_AUTO_SILENCE_DURATION, DEFAULT_TIMER_AUTO_SILENCE_DURATION);
    }

    /**
     * @return {@code true} if the timer vibrations are enabled. {@code false} otherwise.
     */
    public static boolean isTimerVibrate(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_VIBRATE, DEFAULT_TIMER_VIBRATE);
    }

    /**
     * @return the vibration pattern applied to timers.
     */
    public static String getTimerVibrationPattern(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_TIMER_VIBRATION_PATTERN, DEFAULT_VIBRATION_PATTERN);
    }

    /**
     * @return {@code true} if the ringtone title should be displayed on the lock screen
     * when the timer is expired. {@code false} otherwise.
     */
    public static boolean isTimerRingtoneTitleDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_DISPLAY_TIMER_RINGTONE_TITLE, DEFAULT_DISPLAY_RINGTONE_TITLE);
    }

    /**
     * @return a value indicating the timer ringtone title color.
     */
    public static int getTimerRingtoneTitleColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getInt(KEY_TIMER_RINGTONE_TITLE_COLOR, DEFAULT_TIMER_RINGTONE_TITLE_COLOR);
    }

    /**
     * @return {@code true} if a shadow is displayed on the texts of the expired timer.
     * {@code false} otherwise.
     */
    public static boolean isTimerTextShadowDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_DISPLAY_TEXT_SHADOW, DEFAULT_DISPLAY_TEXT_SHADOW);
    }

    /**
     * @return a value indicating the shadow color displayed on the expired timer texts.
     */
    public static int getTimerShadowColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_TIMER_SHADOW_COLOR, DEFAULT_TIMER_SHADOW_COLOR);
    }

    /**
     * @return a value indicating the shadow offset for the expired timer texts.
     */
    public static int getTimerShadowOffset(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_TIMER_SHADOW_OFFSET, DEFAULT_SHADOW_OFFSET);
    }

    /**
     * @return the URI of the image to be displayed on the lock screen when the timer is expired.
     */
    public static String getTimerBackgroundImage(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_TIMER_BACKGROUND_IMAGE, null);
    }

    /**
     * @return the blur intensity applied to the image when the timer is expired.
     */
    public static int getTimerBlurIntensity(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_TIMER_BLUR_INTENSITY, DEFAULT_BLUR_INTENSITY);
    }

    /**
     * @return {@code true} if the expired timer is reset with the volume buttons. {@code false} otherwise.
     */
    public static boolean isExpiredTimerResetWithVolumeButtons(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_VOLUME_BUTTONS_ACTION, DEFAULT_TIMER_VOLUME_BUTTONS_ACTION);
    }

    /**
     * @return {@code true} if the expired timer is reset with the power button. {@code false} otherwise.
     */
    public static boolean isExpiredTimerResetWithPowerButton(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_POWER_BUTTON_ACTION, DEFAULT_TIMER_POWER_BUTTON_ACTION);
    }

    /**
     * @return {@code true} if the expired timer is reset with the headphones Play/Pause button. {@code false} otherwise.
     */
    public static boolean isExpiredTimerResetWithHeadphonesButton(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_HEADPHONES_BUTTON_ACTION, DEFAULT_TIMER_HEADPHONES_BUTTON_ACTION);
    }

    /**
     * @return {@code true} if the flip action for timers is enabled. {@code false} otherwise.
     */
    public static boolean isFlipActionForTimersEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_FLIP_ACTION, DEFAULT_TIMER_FLIP_ACTION);
    }

    /**
     * @return {@code true} if the shake action for timers is enabled. {@code false} otherwise.
     */
    public static boolean isShakeActionForTimersEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_TIMER_SHAKE_ACTION, DEFAULT_TIMER_SHAKE_ACTION);
    }

    /**
     * @return the shake intensity value for timers.
     */
    public static int getTimerShakeIntensity(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getInt(KEY_TIMER_SHAKE_INTENSITY, DEFAULT_TIMER_SHAKE_INTENSITY);
    }

    /**
     * @return the set of the timer features to be displayed in the timer editing panel.
     */
    public static Set<String> getTimerFeaturesToDisplay(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getStringSet(KEY_TIMER_FEATURES_TO_DISPLAY, DEFAULT_TIMER_FEATURES_TO_DISPLAY);
    }

    /**
     * @return {@code true} if the "Single timer mode" is enabled. {@code false} otherwise.
     */
    public static boolean isSingleTimerModeEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_SINGLE_TIMER_MODE, DEFAULT_SINGLE_TIMER_MODE);
    }

    /**
     * @return the timer sorting manually, in ascending order of duration, in descending order of duration or by name
     */
    public static String getTimerSortingPreference(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getString(KEY_SORT_TIMER, DEFAULT_SORT_TIMER_MANUALLY);
    }

    /**
     * @return {@code true} if timers are sorted by category; {@code false} otherwise.
     */
    public static boolean areTimersSortedByCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_ENABLE_TIMER_SORTING_BY_CATEGORY, DEFAULT_ENABLE_SORTING_BY_CATEGORY);
    }

    /**
     * @return the ID of the category tab that should be selected by default upon opening the app.
     */
    public static long getDefaultTimerCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        String defaultCategoryIdStr = String.valueOf(CategoryUtils.DEFAULT_CATEGORY_ID);
        final String categoryIdString = prefs.getString(KEY_DEFAULT_TIMER_CATEGORY, defaultCategoryIdStr);
        return Long.parseLong(categoryIdString);
    }

    /**
     * Sets the ID of the category tab that should be selected by default upon opening the app.
     */
    public static void setDefaultTimerCategory(@NonNull SharedPreferences prefs, long categoryId) {
        prefs.edit().putString(KEY_DEFAULT_TIMER_CATEGORY, String.valueOf(categoryId)).apply();
    }

    /**
     * @return {@code true} if the app should automatically switch to a newly created category tab; {@code false} otherwise.
     */
    public static boolean shouldSwitchToNewTimerCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_SWITCH_TO_NEW_TIMER_CATEGORY, DEFAULT_SWITCH_TO_NEW_CATEGORY);
    }

    /**
     * @return {@code true} if a badge is displayed when timers are active; {@code false} otherwise.
     */
    public static boolean isActiveTimerBadgeDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_DISPLAY_ACTIVE_TIMER_BADGE, DEFAULT_DISPLAY_ITEM_BADGE);
    }

    /**
     * @return {@code true} if timers inside a category should be deleted when the category is deleted; {@code false} otherwise.
     */
    public static boolean areTimersDeletedWithCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_DELETE_TIMERS_WITH_CATEGORY, DEFAULT_DELETE_ITEMS_WITH_CATEGORY);
    }

    /**
     * @return {@code true} if floating action buttons to navigate between categories are displayed; {@code false} otherwise.
     */
    public static boolean areTimerCategoryNavigationButtonsDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getBoolean(KEY_DISPLAY_TIMER_CATEGORY_NAVIGATION_BUTTONS, DEFAULT_DISPLAY_CATEGORY_NAVIGATION_BUTTONS);
    }

    /**
     * @return the default duration in seconds to add to timer when the "Add Time" button is clicked.
     */
    public static int getDefaultTimeToAddToTimer(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_TIMER_ADD_TIME_BUTTON_VALUE, DEFAULT_TIMER_TIME_BUTTON_VALUE);
    }

    /**
     * @return the default duration in seconds to subtract from timer when the "Remove Time" button is clicked.
     */
    public static int getDefaultTimeToRemoveToTimer(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_TIMER_REMOVE_TIME_BUTTON_VALUE, DEFAULT_TIMER_TIME_BUTTON_VALUE);
    }

    /**
     * @return {@code true} if the back flash should turn on when the timer is expired. {@code false} otherwise.
     */
    public static boolean shouldTurnOnBackFlashForExpiredTimer(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER, DEFAULT_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER);
    }

    /**
     * @return {@code true} if the buttons should be locked when the proximity sensor is covered in the expired timer view.
     * {@code false} otherwise.
     */
    public static boolean shouldLockTimerButtonsWithProximitySensor(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_ENABLE_TIMER_PROXIMITY_SENSOR, DEFAULT_PROXIMITY_SENSOR);
    }

    /**
     * @return {@code true} if live update notifications are enabled for timers. {@code false} otherwise.
     */
    public static boolean areTimerLiveUpdateNotificationsEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_TIMER_LIVE_UPDATE_NOTIFICATIONS, DEFAULT_LIVE_UPDATE_NOTIFICATIONS);
    }

    /**
     * @return {@code true} if live update notifications are enabled for timers. {@code false} otherwise.
     */
    public static boolean areTimerMetricNotificationsEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_TIMER_METRIC_NOTIFICATIONS, DEFAULT_METRIC_NOTIFICATIONS);
    }

    /**
     * @return the timer creation view style.
     */
    public static String getTimerCreationViewStyle(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getString(KEY_TIMER_CREATION_VIEW_STYLE, DEFAULT_TIMER_CREATION_VIEW_STYLE);
    }

    /**
     * @return the font applied to the timer duration.
     */
    public static String getTimerDurationFont(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_TIMER_DURATION_FONT, null);
    }

    /**
     * @return {@code true} if active timers should remain compact. {@code false} otherwise.
     */
    public static boolean isCompactTimersDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_DISPLAY_COMPACT_TIMERS, DEFAULT_DISPLAY_COMPACT_TIMERS);
    }

    /**
     * @return {@code true} if the "Delete" button is displayed on the timer card. {@code false} otherwise.
     */
    public static boolean isTimerDeleteButtonDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_DISPLAY_TIMER_DELETE_BUTTON, DEFAULT_DISPLAY_TIMER_DELETE_BUTTON);
    }

    /**
     * @return {@code true} if the timer end time is displayed. {@code false} otherwise.
     */
    public static boolean isTimerEndTimeDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_DISPLAY_TIMER_END_TIME, DEFAULT_DISPLAY_TIMER_END_TIME);
    }

    /**
     * @return {@code true} if the position of the timer buttons are inverted. {@code false} otherwise.
     */
    public static boolean areTimerButtonPositionsInverted(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_INVERT_TIMER_BUTTON_POSITIONS, DEFAULT_INVERT_TIMER_BUTTON_POSITIONS);
    }

    /**
     * @return {@code true} if the timer background must be transparent. {@code false} otherwise.
     */
    public static boolean isTimerBackgroundTransparent(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_TRANSPARENT_BACKGROUND_FOR_EXPIRED_TIMER, DEFAULT_TRANSPARENT_BACKGROUND_FOR_EXPIRED_TIMER);
    }

    /**
     * @return {@code true} if the vertical scrollbar is displayed in the timer list.
     * {@code false} otherwise.
     */
    public static boolean isTimerStateIndicatorDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getBoolean(KEY_DISPLAY_TIMER_STATE_INDICATOR, DEFAULT_DISPLAY_TIMER_STATE_INDICATOR);
    }

    /**
     * @return a value indicating the running timer indicator color.
     */
    public static int getRunningTimerIndicatorColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_RUNNING_TIMER_INDICATOR_COLOR, DEFAULT_RUNNING_TIMER_INDICATOR_COLOR);
    }

    /**
     * @return a value indicating the paused timer indicator color.
     */
    public static int getPausedTimerIndicatorColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_PAUSED_TIMER_INDICATOR_COLOR, DEFAULT_PAUSED_TIMER_INDICATOR_COLOR);
    }

    /**
     * @return a value indicating the expired timer indicator color.
     */
    public static int getExpiredTimerIndicatorColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_EXPIRED_TIMER_INDICATOR_COLOR, DEFAULT_EXPIRED_TIMER_INDICATOR_COLOR);
    }

    /**
     * @return a value indicating the missed timer indicator color.
     */
    public static int getMissedTimerIndicatorColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer_display.xml
        return prefs.getInt(KEY_MISSED_TIMER_INDICATOR_COLOR, DEFAULT_MISSED_TIMER_INDICATOR_COLOR);
    }

    /**
     * @param uri the uri of the ringtone to play for all timers
     */
    public static void setTimerRingtoneUri(@NonNull SharedPreferences prefs, @NonNull Uri uri) {
        prefs.edit().putString(KEY_TIMER_RINGTONE, uri.toString()).apply();
    }

    /**
     * @return the uri of the ringtone from the settings to play for all alarms
     */
    public static Uri getAlarmRingtoneUriFromSettings(@NonNull SharedPreferences prefs, Uri defaultUri) {
        final String uriString = prefs.getString(KEY_DEFAULT_ALARM_RINGTONE, null);
        return uriString == null ? defaultUri : Uri.parse(uriString);
    }

    /**
     * @param uri the uri of the ringtone from the settings to play for all alarms
     */
    public static void setAlarmRingtoneUriFromSettings(@NonNull SharedPreferences prefs, @NonNull Uri uri) {
        prefs.edit().putString(KEY_DEFAULT_ALARM_RINGTONE, uri.toString()).apply();
    }

    /**
     * @return the duration, in seconds, of the crescendo to apply to alarm ringtone playback;
     * {@code 0} implies no crescendo should be applied.
     */
    public static int getAlarmVolumeCrescendoDuration(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_ALARM_VOLUME_CRESCENDO_DURATION, DEFAULT_VOLUME_CRESCENDO_DURATION);
    }

    /**
     * @return {@code true} if advanced audio playback is enabled for the ringtone.
     * {@code false} otherwise.
     */
    public static boolean isAdvancedAudioPlaybackEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_ADVANCED_AUDIO_PLAYBACK, DEFAULT_ADVANCED_AUDIO_PLAYBACK);
    }

    /**
     * @return {@code true} if the ringtone should be automatically routed to external audio devices
     * (Bluetooth A2DP/SCO or wired headphones/headset). {@code false} otherwise.
     */
    public static boolean isAutoRoutingToExternalAudioDevice(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return isAdvancedAudioPlaybackEnabled(prefs)
            && prefs.getBoolean(KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE, DEFAULT_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE);
    }

    /**
     * @return {@code true} if a custom media volume should be applied instead of the
     * system media volume. {@code false} otherwise.
     */
    public static boolean shouldUseCustomMediaVolume(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return isAutoRoutingToExternalAudioDevice(prefs)
            && !prefs.getBoolean(KEY_SYSTEM_MEDIA_VOLUME, DEFAULT_SYSTEM_MEDIA_VOLUME);
    }

    /**
     * @return the volume applied to the ringtone when an external audio device is connected.
     */
    public static int getExternalAudioDeviceVolumeValue(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getInt(KEY_EXTERNAL_AUDIO_DEVICE_VOLUME, DEFAULT_EXTERNAL_AUDIO_DEVICE_VOLUME);
    }

    /**
     * @return the duration, in seconds, of the crescendo to apply to timer ringtone playback;
     * {@code 0} implies no crescendo should be applied.
     */
    public static int getTimerVolumeCrescendoDuration(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_TIMER_VOLUME_CRESCENDO_DURATION, DEFAULT_VOLUME_CRESCENDO_DURATION);
    }

    /**
     * @return {@code true} if swipe action is enabled to dismiss or snooze alarms. {@code false} otherwise.
     */
    public static boolean isSwipeActionEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return pref.getBoolean(KEY_SWIPE_ACTION, DEFAULT_SWIPE_ACTION);
    }

    /**
     * @return the slide zone height on the triggered alarm view.
     */
    public static int getSlideZoneHeight(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SLIDE_ZONE_HEIGHT, DEFAULT_SLIDE_ZONE_HEIGHT);
    }

    /**
     * @return the math hardness level applied to alarms.
     */
    public static String getAlarmMathHardnessLevel(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_MATH_HARDNESS_LEVEL, DEFAULT_MATH_HARDNESS_LEVEL);
    }

    /**
     * @return the alarm sorting by time, by time of next alarm and by name.
     */
    public static String getAlarmSorting(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_timer.xml
        return prefs.getString(KEY_SORT_ALARM, DEFAULT_SORT_BY_ALARM_TIME);
    }

    /**
     * @return {@code true} if the enabled alarms are displayed first; {@code false} otherwise.
     */
    public static boolean areEnabledAlarmsDisplayedFirst(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_DISPLAY_ENABLED_ALARMS_FIRST, DEFAULT_DISPLAY_ENABLED_ALARMS_FIRST);
    }

    /**
     * @return {@code true} if the locked alarms are displayed first; {@code false} otherwise.
     */
    public static boolean areLockedAlarmsDisplayedFirst(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_DISPLAY_LOCKED_ALARMS_FIRST, DEFAULT_DISPLAY_LOCKED_ALARMS_FIRST);
    }

    /**
     * @return {@code true} if alarms are sorted by category; {@code false} otherwise.
     */
    public static boolean areAlarmsSortedByCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_ENABLE_ALARM_SORTING_BY_CATEGORY, DEFAULT_ENABLE_SORTING_BY_CATEGORY);
    }

    /**
     * @return the ID of the category tab that should be selected by default upon opening the app.
     */
    public static long getDefaultAlarmCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        String defaultCategoryIdStr = String.valueOf(CategoryUtils.DEFAULT_CATEGORY_ID);
        final String categoryIdString = prefs.getString(KEY_DEFAULT_ALARM_CATEGORY, defaultCategoryIdStr);
        return Long.parseLong(categoryIdString);
    }

    /**
     * @return {@code true} if the app should automatically switch to a newly created category tab; {@code false} otherwise.
     */
    public static boolean shouldSwitchToNewCategory(@NonNull SharedPreferences prefs) {
        return prefs.getBoolean(KEY_SWITCH_TO_NEW_CATEGORY, DEFAULT_SWITCH_TO_NEW_CATEGORY);
    }

    /**
     * @return {@code true} if a badge is displayed when alarms are enabled; {@code false} otherwise.
     */
    public static boolean isEnabledAlarmBadgeDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_DISPLAY_ENABLED_ALARM_BADGE, DEFAULT_DISPLAY_ITEM_BADGE);
    }

    /**
     * @return {@code true} if alarms inside a category should be deleted when the category is deleted; {@code false} otherwise.
     */
    public static boolean areAlarmsDeletedWithCategory(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_DELETE_ALARMS_WITH_CATEGORY, DEFAULT_DELETE_ITEMS_WITH_CATEGORY);
    }

    /**
     * @return {@code true} if floating action buttons to navigate between categories are displayed; {@code false} otherwise.
     */
    public static boolean areCategoryNavigationButtonsDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_DISPLAY_CATEGORY_NAVIGATION_BUTTONS, DEFAULT_DISPLAY_CATEGORY_NAVIGATION_BUTTONS);
    }

    /**
     * @return the set of the alarm features to be displayed in the alarm editing panel.
     */
    public static Set<String> getAlarmFeaturesToDisplay(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getStringSet(KEY_ALARM_FEATURES_TO_DISPLAY, DEFAULT_ALARM_FEATURES_TO_DISPLAY);
    }

    /**
     * @return the set of the status icons to be displayed in the alarm cards.
     */
    public static Set<String> getStatusIconsToDisplay(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getStringSet(KEY_STATUS_ICONS_TO_DISPLAY, DEFAULT_STATUS_ICONS_TO_DISPLAY);
    }

    /**
     * @return {@code true} if the long press on the alarm FAB is enabled; {@code false} otherwise.
     */
    public static boolean isAlarmFabLongPressEnabled(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getBoolean(KEY_ENABLE_ALARM_FAB_LONG_PRESS, DEFAULT_ENABLE_ALARM_FAB_LONG_PRESS);
    }

    /**
     * @return the display order of the weekdays, which can start with {@link Calendar#SATURDAY},
     * {@link Calendar#SUNDAY} or {@link Calendar#MONDAY}
     */
    public static Weekdays.Order getWeekdayOrder(@NonNull SharedPreferences prefs) {
        final String value = prefs.getString(KEY_WEEK_START, DEFAULT_WEEK_START);
        final int firstCalendarDay = Integer.parseInt(value);
        return switch (firstCalendarDay) {
            case SATURDAY -> SAT_TO_FRI;
            case SUNDAY -> SUN_TO_SAT;
            case MONDAY -> MON_TO_SUN;
            default -> throw new IllegalArgumentException("Unknown weekday: " + firstCalendarDay);
        };
    }

    /**
     * @return The first day of the week as a Calendar constant (e.g., Calendar.SUNDAY).
     */
    public static int getFirstDayOfWeek(@NonNull SharedPreferences prefs) {
        String weekStartPref = prefs.getString(KEY_WEEK_START, DEFAULT_WEEK_START);
        try {
            return Integer.parseInt(weekStartPref);
        } catch (NumberFormatException e) {
            return Calendar.getInstance().getFirstDayOfWeek();
        }
    }

    /**
     * @return the behavior to execute when volume button is pressed while firing an alarm
     */
    public static VolumeButtonBehavior getAlarmVolumeButtonBehavior(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String value = prefs.getString(KEY_VOLUME_BUTTONS, DEFAULT_VOLUME_BEHAVIOR);
        return switch (value) {
            case DEFAULT_VOLUME_BEHAVIOR -> VolumeButtonBehavior.NOTHING;
            case VOLUME_BEHAVIOR_CHANGE_VOLUME -> VolumeButtonBehavior.CHANGE_VOLUME;
            case VOLUME_BEHAVIOR_SNOOZE -> VolumeButtonBehavior.SNOOZE;
            case VOLUME_BEHAVIOR_DISMISS -> VolumeButtonBehavior.DISMISS;
            case VOLUME_BEHAVIOR_MUTE -> VolumeButtonBehavior.MUTE;
            default -> throw new IllegalArgumentException("Unknown volume button behavior: " + value);
        };
    }

    /**
     * @return the behavior to execute when power button is pressed while firing an alarm
     */
    public static PowerButtonBehavior getAlarmPowerButtonBehavior(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String value = prefs.getString(KEY_POWER_BUTTON, DEFAULT_POWER_BEHAVIOR);
        return switch (value) {
            case DEFAULT_POWER_BEHAVIOR -> PowerButtonBehavior.NOTHING;
            case POWER_BEHAVIOR_SNOOZE -> PowerButtonBehavior.SNOOZE;
            case POWER_BEHAVIOR_DISMISS -> PowerButtonBehavior.DISMISS;
            case POWER_BEHAVIOR_MUTE -> PowerButtonBehavior.MUTE;
            default -> throw new IllegalArgumentException("Unknown power button behavior: " + value);
        };
    }

    /**
     * @return the behavior to execute when headphones button is pressed while firing an alarm
     */
    public static HeadphonesButtonBehavior getHeadphonesButtonBehavior(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String value = prefs.getString(KEY_HEADPHONES_BUTTON, DEFAULT_HEADPHONES_BUTTON_BEHAVIOR);
        return switch (value) {
            case DEFAULT_HEADPHONES_BUTTON_BEHAVIOR -> HeadphonesButtonBehavior.NOTHING;
            case HEADPHONES_BUTTON_BEHAVIOR_SNOOZE -> HeadphonesButtonBehavior.SNOOZE;
            case HEADPHONES_BUTTON_BEHAVIOR_DISMISS -> HeadphonesButtonBehavior.DISMISS;
            case HEADPHONES_BUTTON_BEHAVIOR_MUTE -> HeadphonesButtonBehavior.MUTE;
            default -> throw new IllegalArgumentException("Unknown media button behavior: " + value);
        };
    }

    /**
     * @return the number of minutes an alarm may ring before it has timed out
     */
    public static int getAlarmTimeout(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_AUTO_SILENCE_DURATION, DEFAULT_AUTO_SILENCE_DURATION);
    }

    /**
     * @return the number of minutes an alarm will remain snoozed before it rings again
     */
    public static int getSnoozeLength(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_ALARM_SNOOZE_DURATION, DEFAULT_ALARM_SNOOZE_DURATION);
    }

    /**
     * @return the number of times an alarm can ring before being missed.
     */
    public static int getMissedAlarmRepeatLimit(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String string = prefs.getString(KEY_REPEAT_MISSED_ALARM, DEFAULT_MISSED_ALARM_REPEAT_LIMIT);
        return Integer.parseInt(string);
    }

    /**
     * @return the action to be performed after flipping the device.
     */
    public static int getFlipAction(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String string = prefs.getString(KEY_FLIP_ACTION, DEFAULT_FLIP_ACTION);
        return Integer.parseInt(string);
    }

    /**
     * @return the action to be performed after shaking the device.
     */
    public static int getShakeAction(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        final String string = prefs.getString(KEY_SHAKE_ACTION, DEFAULT_SHAKE_ACTION);
        return Integer.parseInt(string);
    }

    /**
     * @return the shake intensity value.
     */
    public static int getShakeIntensity(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getInt(KEY_SHAKE_INTENSITY, DEFAULT_SHAKE_INTENSITY);
    }

    /**
     * @return {@code true} if the Dismiss button should appear as soon as the alarm is enabled.
     * {@code false} otherwise.
     */
    public static boolean isDismissButtonDisplayedWhenAlarmEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_DISPLAY_DISMISS_BUTTON, DEFAULT_DISPLAY_DISMISS_BUTTON);
    }

    /**
     * @return the number of minutes before the upcoming alarm notification appears.
     */
    public static int getAlarmNotificationReminderTime(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getInt(KEY_ALARM_NOTIFICATION_REMINDER, DEFAULT_ALARM_NOTIFICATION_REMINDER);
    }

    /**
     * @return {@code true} if the time remaining until the next alarm is displayed. {@code false} otherwise.
     */
    public static boolean isTimeRemainingUntilNextAlarmDisplayed(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_DISPLAY_TIME_REMAINING_UNTIL_NEXT_ALARM, DEFAULT_DISPLAY_TIME_REMAINING_UNTIL_NEXT_ALARM);
    }

    /**
     * @return the vibration pattern applied to alarms.
     */
    public static String getVibrationPattern(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_VIBRATION_PATTERN, DEFAULT_VIBRATION_PATTERN);
    }

    /**
     * @return the vibration start delay applied to alarms.
     */
    public static int getVibrationStartDelay(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_VIBRATION_START_DELAY, DEFAULT_VIBRATION_START_DELAY);
    }

    /**
     * @return {@code true} if alarm vibrations are enabled when creating alarms. {@code false} otherwise.
     */
    public static boolean areAlarmVibrationsEnabledByDefault(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_ENABLE_ALARM_VIBRATIONS_BY_DEFAULT, DEFAULT_ENABLE_ALARM_VIBRATIONS_BY_DEFAULT);
    }

    /**
     * @return {@code true} if vibrations are enabled to indicate whether the alarm is snoozed or dismissed.
     * {@code false} otherwise.
     */
    public static boolean areSnoozedOrDismissedAlarmVibrationsEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_ENABLE_SNOOZED_OR_DISMISSED_ALARM_VIBRATIONS, DEFAULT_ENABLE_SNOOZED_OR_DISMISSED_ALARM_VIBRATIONS);
    }

    /**
     * @return {@code true} if the buttons should be locked when the proximity sensor is covered in the triggered alarm view.
     * {@code false} otherwise.
     */
    public static boolean shouldLockAlarmButtonsWithProximitySensor(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_ENABLE_ALARM_PROXIMITY_SENSOR, DEFAULT_PROXIMITY_SENSOR);
    }

    /**
     * @return {@code true} if the "Do Not Disturb" mode should be disabled when the alarm is triggered.
     * {@code false} otherwise.
     */
    public static boolean shouldDisableDNDForTriggeredAlarm(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_DISABLE_DND_FOR_TRIGGERED_ALARM, DEFAULT_DISABLE_DND_FOR_TRIGGERED_ALARM);
    }

    /**
     * @return {@code true} if the back flash should turn on when the alarm is triggered.
     * {@code false} otherwise.
     */
    public static boolean shouldTurnOnBackFlashForTriggeredAlarm(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_TURN_ON_BACK_FLASH_FOR_TRIGGERED_ALARM, DEFAULT_TURN_ON_BACK_FLASH_FOR_TRIGGERED_ALARM);
    }

    /**
     * @return {@code true} if occasional alarm should be deleted by default. {@code false} otherwise.
     */
    public static boolean isOccasionalAlarmDeletedByDefault(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_ENABLE_DELETE_OCCASIONAL_ALARM_BY_DEFAULT, DEFAULT_ENABLE_DELETE_OCCASIONAL_ALARM_BY_DEFAULT);
    }

    /**
     * @return {@code true} true if a warning is displayed when the volume is set to the minimum. {@code false} otherwise.
     */
    public static boolean isLowAlarmVolumeWarningDisplayed(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return pref.getBoolean(KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING, DEFAULT_DISPLAY_LOW_ALARM_VOLUME_WARNING);
    }

    /**
     * @return {@code true} if the styled repeat day display is enabled for a specific alarm. {@code false} otherwise.
     */
    public static boolean isRepeatDayStyleEnabled(@NonNull SharedPreferences prefs, long alarmId) {
        return prefs.getBoolean(KEY_SHOW_STYLED_REPEAT_DAY + alarmId, false);
    }

    /**
     * Enables the styled repeat day display for this alarm only if all days are selected.
     */
    public static void enableRepeatDayStyleIfAllDaysSelected(@NonNull SharedPreferences prefs, long alarmId) {
        prefs.edit().putBoolean(KEY_SHOW_STYLED_REPEAT_DAY + alarmId, true).apply();
    }

    /**
     * Removes the styled repeat day display for a specific alarm.
     */
    public static void removeRepeatDayStyle(@NonNull SharedPreferences prefs, long alarmId) {
        prefs.edit().remove(KEY_SHOW_STYLED_REPEAT_DAY + alarmId).apply();
    }

    /**
     * @return the time picker style.
     */
    public static String getMaterialTimePickerStyle(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        return prefs.getString(KEY_MATERIAL_TIME_PICKER_STYLE, DEFAULT_TIME_PICKER_STYLE);
    }

    /**
     * @return the date picker style.
     */
    public static String getMaterialDatePickerStyle(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm.xml
        String style = prefs.getString(KEY_MATERIAL_DATE_PICKER_STYLE, DEFAULT_DATE_PICKER_STYLE);
        return TEXT_DATE_PICKER_STYLE.equals(style) ? TEXT_DATE_PICKER_STYLE : SPINNER_DATE_PICKER_STYLE;
    }

    /**
     * @return a value indicating whether analog or digital clocks are displayed on the alarm.
     */
    public static ClockStyle getAlarmClockStyle(@NonNull SharedPreferences prefs) {
        return getClockStyle(prefs, KEY_ALARM_CLOCK_STYLE);
    }

    /**
     * @return the clock dial applied for alarms.
     */
    public static String getAlarmClockDial(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_CLOCK_DIAL, DEFAULT_CLOCK_DIAL);
    }

    /**
     * @return the clock second hand applied for alarms.
     */
    public static String getAlarmClockSecondHand(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_CLOCK_SECOND_HAND, DEFAULT_CLOCK_SECOND_HAND);
    }

    /**
     * @return the material clock dial applied for alarms.
     */
    public static String getAlarmClockDialMaterial(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_CLOCK_DIAL_MATERIAL, DEFAULT_CLOCK_DIAL_MATERIAL);
    }

    /**
     * @return the analog clock size for alarms.
     */
    public static int getAlarmAnalogClockSize(@NonNull SharedPreferences prefs) {
        return prefs.getInt(KEY_ALARM_ANALOG_CLOCK_SIZE, DEFAULT_ANALOG_CLOCK_SIZE);
    }

    /**
     * @return {@code true} if the second hand is displayed on analog clock for the alarm.
     * {@code false} otherwise.
     */
    public static boolean isAlarmSecondHandDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getBoolean(KEY_DISPLAY_ALARM_SECOND_HAND, DEFAULT_DISPLAY_ALARM_SECOND_HAND);
    }

    /**
     * @return {@code true} if the snooze selector is displayed on the triggered alarm view.
     * {@code false} otherwise.
     */
    public static boolean isSnoozeSelectorDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getBoolean(KEY_DISPLAY_SNOOZE_SELECTOR, DEFAULT_DISPLAY_SNOOZE_SELECTOR);
    }

    /**
     * @return the font applied to the alarm.
     */
    public static String getAlarmFont(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_FONT, null);
    }

    /**
     * @return a value indicating the alarm background color.
     */
    public static int getAlarmBackgroundColor(@NonNull SharedPreferences prefs, @NonNull Context context) {
        if (prefs.contains(KEY_ALARM_BACKGROUND_COLOR)) {
            return prefs.getInt(KEY_ALARM_BACKGROUND_COLOR, Color.WHITE);
        }

        String activeAccentColor = ThemeUtils.getActiveAccentColor(
            context, isAutoNightAccentColorEnabled(prefs), getNightAccentColor(prefs), getAccentColor(prefs));

        return ThemeUtils.getNightBackgroundColor(context, activeAccentColor);
    }

    /**
     * @return a value indicating the alarm background AMOLED color.
     */
    public static int getAlarmBackgroundAmoledColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_BACKGROUND_AMOLED_COLOR, DEFAULT_ALARM_BACKGROUND_AMOLED_COLOR);
    }

    /**
     * @return a value indicating the alarm clock color.
     */
    public static int getAlarmClockColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_CLOCK_COLOR, DEFAULT_ALARM_CLOCK_COLOR);
    }

    /**
     * @return a value indicating the alarm second hand color.
     */
    public static int getAlarmSecondHandColor(@NonNull SharedPreferences prefs, @NonNull Context context) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_SECOND_HAND_COLOR, getDefaultAlarmInversePrimaryColor(context));
    }

    /**
     * @return a value indicating the alarm title color.
     */
    public static int getAlarmTitleColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_TITLE_COLOR, DEFAULT_ALARM_TITLE_COLOR);
    }

    /**
     * @return a value indicating the slide zone color.
     */
    public static int getSlideZoneColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SLIDE_ZONE_COLOR, DEFAULT_SLIDE_ZONE_COLOR);
    }

    /**
     * @return a value indicating the alarm button color.
     */
    public static int getAlarmButtonColor(@NonNull SharedPreferences prefs, @NonNull Context context) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_BUTTON_COLOR, getDefaultAlarmInversePrimaryColor(context));
    }

    /**
     * @return a value indicating the color of "Snooze" title.
     */
    public static int getSnoozeTitleColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_TITLE_COLOR, DEFAULT_SNOOZE_TITLE_COLOR);
    }

    /**
     * @return a value indicating the snooze button color.
     */
    public static int getSnoozeButtonColor(@NonNull SharedPreferences prefs, @NonNull Context context) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_BUTTON_COLOR, getDefaultAlarmInversePrimaryColor(context));
    }

    /**
     * @return a value indicating the color of "Dismiss" title.
     */
    public static int getDismissTitleColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_DISMISS_TITLE_COLOR, DEFAULT_DISMISS_TITLE_COLOR);
    }

    /**
     * @return a value indicating the dismiss button color.
     */
    public static int getDismissButtonColor(@NonNull SharedPreferences prefs, @NonNull Context context) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_DISMISS_BUTTON_COLOR, getDefaultAlarmInversePrimaryColor(context));
    }

    /**
     * @return a value indicating the snooze zone color.
     */
    public static int getSnoozeZoneColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_ZONE_COLOR, DEFAULT_SNOOZE_ZONE_COLOR);
    }

    /**
     * @return a value indicating the snooze minus button color.
     */
    public static int getSnoozeMinusButtonColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_MINUS_BUTTON_COLOR, DEFAULT_SNOOZE_BUTTON_COLOR);
    }

    /**
     * @return a value indicating the snooze plus button color.
     */
    public static int getSnoozePlusButtonColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_PLUS_BUTTON_COLOR, DEFAULT_SNOOZE_BUTTON_COLOR);
    }

    /**
     * @return a value indicating the snooze selector text color.
     */
    public static int getSnoozeSelectorTextColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_SELECTOR_TEXT_COLOR, DEFAULT_SNOOZE_TEXT_COLOR);
    }

    /**
     * @return a value indicating the snooze minus symbol color.
     */
    public static int getSnoozeMinusSymbolColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_MINUS_SYMBOL_COLOR, DEFAULT_SNOOZE_TEXT_COLOR);
    }

    /**
     * @return a value indicating the snooze plus symbol color.
     */
    public static int getSnoozePlusSymbolColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_SNOOZE_PLUS_SYMBOL_COLOR, DEFAULT_SNOOZE_TEXT_COLOR);
    }

    /**
     * @return the font size applied to the alarm digital clock.
     */
    public static int getAlarmDigitalClockFontSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_DIGITAL_CLOCK_FONT_SIZE, DEFAULT_DIGITAL_CLOCK_FONT_SIZE);
    }

    /**
     * @return the font size applied to the alarm title.
     */
    public static int getAlarmTitleFontSize(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_TITLE_FONT_SIZE_PREF, DEFAULT_ALARM_TITLE_FONT_SIZE_PREF);
    }

    /**
     * @return {@code true} if a shadow is displayed on the texts of the triggered alarm.
     * {@code false} otherwise.
     */
    public static boolean isAlarmTextShadowDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getBoolean(KEY_ALARM_DISPLAY_TEXT_SHADOW, DEFAULT_DISPLAY_TEXT_SHADOW);
    }

    /**
     * @return a value indicating the shadow color displayed on the triggered alarm texts.
     */
    public static int getAlarmShadowColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_SHADOW_COLOR, DEFAULT_ALARM_SHADOW_COLOR);
    }

    /**
     * @return a value indicating the shadow offset for the triggered alarm texts.
     */
    public static int getAlarmShadowOffset(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_SHADOW_OFFSET, DEFAULT_SHADOW_OFFSET);
    }

    /**
     * @return {@code true} if the alarm action message is hidden after snoozing or dismissing the alarm. {@code false} otherwise.
     */
    public static boolean isAlarmActionMessageHidden(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return !prefs.getBoolean(KEY_DISPLAY_ALARM_ACTION_MESSAGE, DEFAULT_DISPLAY_ALARM_ACTION_MESSAGE);
    }

    /**
     * @return {@code true} if the alarm title is displayed on a single line. {@code false} otherwise.
     */
    public static boolean isAlarmTitleDisplayedOnSingleLine(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getBoolean(KEY_DISPLAY_ALARM_TITLE_ON_SINGLE_LINE, DEFAULT_DISPLAY_ALARM_TITLE_ON_SINGLE_LINE);
    }

    /**
     * @return {@code true} if the ringtone title should be displayed on the lock screen when the alarm is triggered.
     * {@code false} otherwise.
     */
    public static boolean isRingtoneTitleDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getBoolean(KEY_DISPLAY_RINGTONE_TITLE, DEFAULT_DISPLAY_RINGTONE_TITLE);
    }

    /**
     * @return a value indicating the ringtone title color.
     */
    public static int getRingtoneTitleColor(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_RINGTONE_TITLE_COLOR, DEFAULT_RINGTONE_TITLE_COLOR);
    }

    /**
     * @return the URI of the image to be displayed on the lock screen when the alarm is triggered.
     */
    public static String getAlarmBackgroundImage(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_ALARM_BACKGROUND_IMAGE, DEFAULT_ALARM_BACKGROUND_IMAGE);
    }

    /**
     * @return the blur intensity applied to the image when the alarm is triggered.
     */
    public static int getAlarmBlurIntensity(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_alarm_display.xml
        return prefs.getInt(KEY_ALARM_BLUR_INTENSITY, DEFAULT_BLUR_INTENSITY);
    }

    private static ClockStyle getClockStyle(@NonNull SharedPreferences prefs, String key) {
        final String clockStyle = prefs.getString(key, DEFAULT_CLOCK_STYLE);
        // Use hardcoded locale to perform toUpperCase, because in some languages toUpperCase adds
        // accent to character, which breaks the enum conversion.
        return ClockStyle.valueOf(clockStyle.toUpperCase(Locale.US));
    }

    /**
     * @return the font applied to the stopwatch.
     */
    public static String getStopwatchFont(@NonNull SharedPreferences prefs) {
        return prefs.getString(KEY_SW_FONT, null);
    }

    /**
     * @return {@code true} if milliseconds are displayed for the stopwatch. {@code false} otherwise.
     */
    public static boolean areMillisecondsDisplayed(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_stopwatch.xml
        return prefs.getBoolean(KEY_SW_DISPLAY_MILLISECONDS, DEFAULT_SW_DISPLAY_MILLISECONDS);
    }

    /**
     * @return the action to execute when volume up button is pressed for the stopwatch
     */
    public static String getVolumeUpActionForStopwatch(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_stopwatch.xml
        return prefs.getString(KEY_SW_VOLUME_UP_ACTION, DEFAULT_SW_ACTION);
    }

    /**
     * @return the action to execute when volume up button is long pressed for the stopwatch
     */
    public static String getVolumeUpActionAfterLongPressForStopwatch(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_stopwatch.xml
        return prefs.getString(KEY_SW_VOLUME_UP_ACTION_AFTER_LONG_PRESS, DEFAULT_SW_ACTION);
    }

    /**
     * @return the action to execute when volume down button is pressed for the stopwatch
     */
    public static String getVolumeDownActionForStopwatch(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_stopwatch.xml
        return prefs.getString(KEY_SW_VOLUME_DOWN_ACTION, DEFAULT_SW_ACTION);
    }

    /**
     * @return the action to execute when volume down button is long pressed for the stopwatch
     */
    public static String getVolumeDownActionAfterLongPressForStopwatch(@NonNull SharedPreferences prefs) {
        // Default value must match the one in res/xml/settings_stopwatch.xml
        return prefs.getString(KEY_SW_VOLUME_DOWN_ACTION_AFTER_LONG_PRESS, DEFAULT_SW_ACTION);
    }

    /**
     * @return {@code true} if live update notifications are enabled for the stopwatch. {@code false} otherwise.
     */
    public static boolean areStopwatchLiveUpdateNotificationsEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_SW_LIVE_UPDATE_NOTIFICATIONS, DEFAULT_LIVE_UPDATE_NOTIFICATIONS);
    }

    /**
     * @return {@code true} if metric style notifications are enabled for the stopwatch. {@code false} otherwise.
     */
    public static boolean areStopwatchMetricNotificationsEnabled(@NonNull SharedPreferences pref) {
        // Default value must match the one in res/xml/settings_timer.xml
        return pref.getBoolean(KEY_SW_METRIC_NOTIFICATIONS, DEFAULT_METRIC_NOTIFICATIONS);
    }

    public static boolean isKeepAndroidOpenDialogDisplayed(@NonNull SharedPreferences prefs) {
        return prefs.getBoolean(KEY_DISPLAY_KEEP_ANDROID_OPEN_DIALOG, true);
    }

    public static void setKeepAndroidOpenDialogDisplayed(@NonNull SharedPreferences prefs) {
        if (prefs.getBoolean(KEY_DISPLAY_KEEP_ANDROID_OPEN_DIALOG, true)) {
            prefs.edit().putBoolean(KEY_DISPLAY_KEEP_ANDROID_OPEN_DIALOG, false).apply();
        }
    }

    /**
     * These descriptors have a natural order from the furthest behind of GMT to the furthest ahead GMT.
     */
    public record TimeZoneDescriptor(int offset, @NonNull String timeZoneId, @NonNull String timeZoneName)
        implements Comparable<TimeZoneDescriptor> {

        @NonNull
        public static TimeZoneDescriptor create(@NonNull Context context, @NonNull Locale locale, @NonNull String id, long currentTime,
                                                boolean isFlagEnabled) {

            final TimeZone tz = TimeZone.getTimeZone(id);
            final int currentOffset = tz.getOffset(currentTime);

            final char sign = currentOffset < 0 ? '-' : '+';
            final int absoluteGMTOffset = Math.abs(currentOffset);
            final long hour = absoluteGMTOffset / HOUR_IN_MILLIS;
            final long minute = (absoluteGMTOffset / MINUTE_IN_MILLIS) % 60;

            String locationName = null;

            // Edge case: UTC-12 covers only Baker Island and Howland Island.
            // Since they are uninhabited, the IANA database does not provide a specific
            // geographic identifier (like "Pacific/Baker") and strictly uses the generic "Etc/GMT+12".
            // We manually map it to a translatable string to avoid displaying the confusing
            // fallback name "GMT-12:00 GMT+12".
            switch (id) {
                // Islands
                case "Etc/GMT+12" -> locationName = context.getString(R.string.timezone_baker_howland);
                case "Pacific/Marquesas" -> locationName = context.getString(R.string.timezone_marquesas);
                case "Pacific/Chatham" -> locationName = context.getString(R.string.timezone_chatham);
                case "Pacific/Gambier" -> locationName = context.getString(R.string.timezone_gambier);
                case "Pacific/Pitcairn" -> locationName = context.getString(R.string.timezone_pitcairn);
                case "Chile/EasterIsland" -> locationName = context.getString(R.string.timezone_easter_island);
                case "America/Miquelon" -> locationName = context.getString(R.string.timezone_miquelon);
                case "America/Noronha" -> locationName = context.getString(R.string.timezone_noronha);
                case "Australia/Lord_Howe" -> locationName = context.getString(R.string.timezone_lord_howe);
                case "Pacific/Norfolk" -> locationName = context.getString(R.string.timezone_norfolk);
                case "Antarctica/Macquarie" -> locationName = context.getString(R.string.timezone_macquarie);
                default -> {
                    // For all other time zones, retrieve the city name automatically
                    if (SdkUtils.isAtLeastAndroid7()) {
                        TimeZoneNames tzNames = TimeZoneNames.getInstance(locale);
                        locationName = tzNames.getExemplarLocationName(id);
                    }

                    // Fallback API < 24
                    // Note: the city name will be in English regardless of the device language.
                    if (locationName == null) {
                        // Manually extract the city from the ID
                        // (e.g., “America/Buenos_Aires” -> “Buenos Aires”)
                        int lastSlashIndex = id.lastIndexOf('/');
                        if (lastSlashIndex >= 0 && lastSlashIndex < id.length() - 1) {
                            locationName = id.substring(lastSlashIndex + 1).replace('_', ' ');
                        } else {
                            // Last resort
                            locationName = id;
                        }
                    }
                }
            }

            final String flagPrefix = isFlagEnabled ? Utils.getCountryFlag(id) + " " : "";
            final String generatedName = String.format(locale, "(UTC%s%d:%02d) %s%s", sign, hour, minute, flagPrefix, locationName);

            return new TimeZoneDescriptor(currentOffset, id, generatedName);
        }

        @Override
        public int compareTo(@NonNull TimeZoneDescriptor other) {
            return Integer.compare(this.offset, other.offset);
        }
    }

}
