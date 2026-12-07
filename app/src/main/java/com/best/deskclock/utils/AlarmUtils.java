/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MATH_HARDNESS_LEVEL;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ArrayRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.ViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.uicomponents.toast.SnackbarManager;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Formatter;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * Static utility methods for Alarms.
 */
public class AlarmUtils {


    /**
     * Key to pass the temporary alarm hour (int) to the preview screen.
     */
    public static final String EXTRA_PREVIEW_HOUR = "extra_preview_hour";

    /**
     * Key to pass the temporary alarm minute (int) to the preview screen.
     */
    public static final String EXTRA_PREVIEW_MINUTE = "extra_preview_minute";

    /**
     * Key to pass the temporary alarm label (String) to the preview screen.
     */
    public static final String EXTRA_PREVIEW_LABEL = "extra_preview_label";

    /**
     * Key to pass the snooze length to the preview screen.
     */
    public static final String EXTRA_PREVIEW_SNOOZE_LENGTH = "extra_preview_snooze_length";

    /**
     * Key to pass the temporary ringtone URI (String) to the preview screen.
     * An empty string represents a silent ringtone.
     */
    public static final String EXTRA_PREVIEW_RINGTONE = "extra_preview_ringtone";

    /**
     * Key to pass the temporary vibrations to the preview screen.
     */
    public static final String EXTRA_PREVIEW_VIBRATE = "extra_preview_vibrate";

    /**
     * Key to pass the temporary vibration pattern to the preview screen.
     */
    public static final String EXTRA_PREVIEW_VIBRATION_PATTERN = "extra_preview_vibration_pattern";

    /**
     * Key to pass the temporary flash to the preview screen.
     */
    public static final String EXTRA_PREVIEW_FLASH = "extra_preview_flash";

    /**
     * Key to pass the temporary "Delete after use" to the preview screen.
     */
    public static final String EXTRA_PREVIEW_DELETE_AFTER_USE = "extra_preview_delete_after_use";

    /**
     * Key to pass the temporary background image path (String) to the preview screen.
     */
    public static final String EXTRA_PREVIEW_BACKGROUND_IMAGE = "extra_preview_background_image";

    /**
     * Key to pass the temporary blur intensity value (int) to the preview screen.
     */
    public static final String EXTRA_PREVIEW_BLUR_INTENSITY = "extra_preview_blur_intensity";

    /**
     * Key to pass the temporary math hardness level to the preview screen.
     */
    public static final String EXTRA_PREVIEW_MATH_HARDNESS_LEVEL = "extra_preview_math_hardness_level";

    /**
     * Intent action sent when the alarm has been either created or updated in the Clock app.
     * <p>
     * This action will display the next alarm of this app only in the clock tab and screensaver.
     */
    public static final String ACTION_NEXT_ALARM_CHANGED_BY_CLOCK = "com.best.deskclock.NEXT_ALARM_CHANGED_BY_CLOCK";

    public static void showDismissToast(@NonNull Context context, @Nullable String customLanguageCode, int accentStyle,
                                        @Nullable Typeface font, @NonNull Alarm alarm, @NonNull AlarmInstance instance) {

        final Context localizedContext = Utils.getLocalizedContext(context, customLanguageCode);

        final java.text.DateFormat timeFormat = android.text.format.DateFormat.getTimeFormat(localizedContext);
        timeFormat.setTimeZone(instance.getTimeZone());

        final String time = timeFormat.format(instance.getAlarmTime().getTime());
        final Calendar nextTime = alarm.getNextAlarmTime(instance.getAlarmTime());
        final String date = getDateFormat(localizedContext, nextTime);

        final String text;
        if (alarm.isDeleteAfterUse()) {
            text = localizedContext.getString(R.string.alarm_is_dismissed_and_deleted, time);
        } else if (alarm.daysOfWeek.isRepeating()) {
            text = localizedContext.getString(R.string.repetitive_alarm_is_dismissed, date);
        } else {
            text = localizedContext.getString(R.string.alarm_is_dismissed, time);
        }

        if (DataModel.getDataModel().isApplicationInForeground()) {
            CustomToast.showLongWithManager(context, accentStyle, font, text);
        } else {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Returns a localized string representing the given date.
     *
     * @param calendar The {@link Calendar} instance representing the date to format.
     * @return A formatted date string (e.g., "Tue, Oct 21" in en-US locale).
     */
    @NonNull
    private static String getDateFormat(@NonNull Context context, @NonNull Calendar calendar) {
        Locale locale = Utils.getLocaleFromContext(context);
        final String skeleton = context.getString(R.string.full_wday_month_day_no_year);
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale);
        simpleDateFormat.setTimeZone(calendar.getTimeZone());

        return simpleDateFormat.format(new Date(calendar.getTimeInMillis()));
    }

    /**
     * Formats the date of the given alarm into a localized string.
     * The year is automatically omitted if the alarm is scheduled for the current year.
     *
     * @param alarm The alarm containing the date to be formatted.
     * @return A localized string representing the alarm's date.
     */
    @NonNull
    public static String formatAlarmDate(@NonNull Context context, @NonNull Alarm alarm) {
        TimeZone timeZone = alarm.getTimeZone();
        Calendar calendar = Calendar.getInstance(timeZone);
        boolean isCurrentYear = alarm.year == calendar.get(Calendar.YEAR);
        calendar.set(alarm.year, alarm.month, alarm.day);

        final Locale locale = Utils.getLocaleFromContext(context);
        String skeleton = context.getString(isCurrentYear
            ? R.string.full_month_day_no_year
            : R.string.full_month_day_with_year);

        String pattern = DateFormat.getBestDateTimePattern(locale, skeleton);

        SimpleDateFormat simpleDateFormat = new SimpleDateFormat(pattern, locale);
        simpleDateFormat.setTimeZone(timeZone);

        return simpleDateFormat.format(calendar.getTime());
    }

    /**
     * @return The text of the next alarm including the time zone.
     */
    @Nullable
    public static String getNextAlarm(@NonNull Context context) {
        return getNextAlarm(context, true);
    }

    /**
     * @param includeTimeZoneSuffix {@code true} if the time zone suffix should be displayed, {@code fale} otherwise
     * @return The text of the next alarm and the time zone if it differs from the device's current time zone.
     */
    @Nullable
    public static String getNextAlarm(@NonNull Context context, boolean includeTimeZoneSuffix) {
        AlarmInstance instance = AlarmInstance.getNextFiringAlarm(context);
        if (instance != null) {
            Calendar alarmCalendar = Calendar.getInstance(instance.getTimeZone());
            long alarmTime = instance.getAlarmTime().getTimeInMillis();
            alarmCalendar.setTimeInMillis(alarmTime);
            return getFormattedTime(context, alarmCalendar, includeTimeZoneSuffix);
        }

        return null;
    }

    /**
     * @return the time zone of the next alarm if it differs from the device's current time zone.
     */
    @NonNull
    public static String getNextAlarmTimeZoneSuffix(@NonNull Context context) {
        AlarmInstance instance = AlarmInstance.getNextFiringAlarm(context);
        if (instance != null) {
            Calendar alarmCalendar = Calendar.getInstance(instance.getTimeZone());
            alarmCalendar.setTimeInMillis(instance.getAlarmTime().getTimeInMillis());
            return getAlarmTimeZoneSuffix(context, alarmCalendar);
        }

        return "";
    }

    /**
     * @return The next alarm title.
     */
    @Nullable
    public static String getNextAlarmTitle(@NonNull Context context) {
        AlarmInstance instance = AlarmInstance.getNextFiringAlarm(context);
        if (instance != null) {
            return instance.mLabel.isEmpty() ? "" : instance.mLabel;
        }
        return null;
    }

    /**
     * Clock views can call this to refresh their alarm to the next upcoming value.
     *
     * @param clock                    The view containing the alarm elements.
     * @param isUppercase              {@code true} if the alarm text should be displayed in uppercase; {@code false} otherwise.
     * @param isScreensaver            {@code true} if the calling view is the screensaver; {@code false} otherwise.
     * @param isScreensaverDateItalic  {@code true} if the screensaver date is in italics; {@code false} otherwise.
     * @param isScreensaverAlarmItalic {@code true} if the next alarm of the screensaver is in italics; {@code false} otherwise.
     * @return True if an upcoming alarm is active and currently displayed; false otherwise.
     */
    public static boolean refreshAlarm(@NonNull View clock, int dateSize, boolean isUppercase, boolean isScreensaver,
                                       boolean isScreensaverDateItalic, boolean isScreensaverAlarmItalic) {

        final Context context = clock.getContext();
        final View alarmInfoGroup = clock.findViewById(R.id.alarm_info_group);
        final TextView nextAlarmIconView = clock.findViewById(R.id.nextAlarmIcon);
        final TextView nextAlarmView = clock.findViewById(R.id.nextAlarm);

        if (alarmInfoGroup == null || nextAlarmIconView == null || nextAlarmView == null) {
            return false;
        }

        AlarmInstance instance = AlarmInstance.getNextFiringAlarm(context);
        if (instance == null) {
            alarmInfoGroup.setVisibility(View.GONE);
            return false;
        }

        Calendar alarmCalendar = Calendar.getInstance(instance.getTimeZone());
        long alarmTime = instance.getAlarmTime().getTimeInMillis();
        alarmCalendar.setTimeInMillis(alarmTime);
        String alarmFormattedTime = isScreensaver
            ? ScreensaverUtils.getScreensaverFormattedTime(context, alarmCalendar, isScreensaverDateItalic, isScreensaverAlarmItalic)
            : getFormattedTime(context, alarmCalendar);

        if (TextUtils.isEmpty(alarmFormattedTime)) {
            alarmInfoGroup.setVisibility(View.GONE);
            return false;
        } else {
            String description = context.getString(R.string.next_alarm_description, alarmFormattedTime);
            CharSequence nextAlarmText = "\u2009" + alarmFormattedTime + "\u2009";

            nextAlarmView.setAllCaps(isUppercase);
            nextAlarmView.setText(nextAlarmText);
            nextAlarmView.setTextSize(TypedValue.COMPLEX_UNIT_SP, dateSize);
            nextAlarmView.setContentDescription(description);

            nextAlarmIconView.setTextSize(TypedValue.COMPLEX_UNIT_SP, dateSize * 1.4f);

            alarmInfoGroup.setVisibility(View.VISIBLE);
            return true;
        }
    }

    /**
     * Applies a custom bold font to the next alarm.
     */
    public static void applyBoldNextAlarmTypeface(@NonNull View clock, @NonNull Typeface boldTypeface) {
        final TextView nextAlarm = clock.findViewById(R.id.nextAlarm);

        if (nextAlarm == null) {
            return;
        }

        nextAlarm.setTypeface(boldTypeface);
    }

    /**
     * Returns a human‑readable string representing the time of the next alarm including the time zone
     * if it differs from the device's current time zone.
     *
     * @return a formatted string describing when the alarm will ring including the time zone
     */
    @NonNull
    public static String getFormattedTime(@NonNull Context context, @NonNull Calendar alarmTime) {
        return getFormattedTime(context, alarmTime, true);
    }

    /**
     * Returns a human‑readable string representing the time of the next alarm.
     * <p>
     * The returned text adapts to the user's 12/24‑hour preference and includes
     * contextual prefixes such as "Today" or "Tomorrow" when appropriate.
     * For alarms scheduled further in the future, the formatted output expands
     * to include the weekday or full date depending on the distance in days.
     *
     * @param context               the context used to access locale and time format settings
     * @param alarmTime             the time of the next scheduled alarm
     * @param includeTimeZoneSuffix {@code true} if the time zone suffix should be displayed, {@code fale} otherwise
     * @return a formatted string describing when the alarm will ring
     */
    @NonNull
    public static String getFormattedTime(@NonNull Context context, @NonNull Calendar alarmTime, boolean includeTimeZoneSuffix) {
        final TimeZone timeZone = alarmTime.getTimeZone();
        final Calendar now = Calendar.getInstance(timeZone);
        final Calendar today = (Calendar) now.clone();
        final Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);

        final boolean is24HourFormat = DateFormat.is24HourFormat(context);
        final Locale locale = Utils.getLocaleFromContext(context);

        String prefix = "";
        String skeleton;

        if (isSameDayAndTimeZone(alarmTime, today)) {
            prefix = context.getString(R.string.alarm_today) + " ";
            skeleton = context.getString(is24HourFormat ? R.string.time_24_hour : R.string.time_12_hour);
        } else if (isSameDayAndTimeZone(alarmTime, tomorrow)) {
            prefix = context.getString(R.string.alarm_tomorrow) + " ";
            skeleton = context.getString(is24HourFormat ? R.string.time_24_hour : R.string.time_12_hour);
        } else {
            // Beyond tomorrow: show day or full date if distant
            Calendar todayMidnight = (Calendar) now.clone();
            todayMidnight.set(Calendar.HOUR_OF_DAY, 0);
            todayMidnight.set(Calendar.MINUTE, 0);
            todayMidnight.set(Calendar.SECOND, 0);
            todayMidnight.set(Calendar.MILLISECOND, 0);

            Calendar targetMidnight = (Calendar) alarmTime.clone();
            targetMidnight.set(Calendar.HOUR_OF_DAY, 0);
            targetMidnight.set(Calendar.MINUTE, 0);
            targetMidnight.set(Calendar.SECOND, 0);
            targetMidnight.set(Calendar.MILLISECOND, 0);

            long diffInMillis = targetMidnight.getTimeInMillis() - todayMidnight.getTimeInMillis();
            long diffInDays = Math.round((double) diffInMillis / DateUtils.DAY_IN_MILLIS);

            if (diffInDays >= 6) {
                final boolean isDifferentYear = now.get(Calendar.YEAR) != alarmTime.get(Calendar.YEAR);
                skeleton = context.getString(getFullDateSkeletonResId(is24HourFormat, isDifferentYear));
            } else {
                // e.g., "Wed 20:30"
                skeleton = context.getString(is24HourFormat ? R.string.abbrev_wday_24_hour : R.string.abbrev_wday_12_hour);
            }
        }

        String pattern = DateFormat.getBestDateTimePattern(locale, skeleton);
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat(pattern, locale);
        simpleDateFormat.setTimeZone(timeZone);

        String timeZoneSuffix = "";
        if (includeTimeZoneSuffix) {
            String rawSuffix = getAlarmTimeZoneSuffix(context, alarmTime);
            if (!TextUtils.isEmpty(rawSuffix)) {
                timeZoneSuffix = rawSuffix;
            }
        }

        String formattedTime = prefix + simpleDateFormat.format(alarmTime.getTime()) + timeZoneSuffix;

        return FormattedTextUtils.capitalizeFirstLetter(formattedTime, locale);
    }

    /**
     * Helper method to determine the correct string resource ID for a full date skeleton.
     */
    @StringRes
    private static int getFullDateSkeletonResId(boolean is24HourFormat, boolean isDifferentYear) {
        if (isDifferentYear) {
            return is24HourFormat
                ? R.string.abbrev_wday_month_day_with_year_24_hour
                : R.string.abbrev_wday_month_day_with_year_12_hour;
        } else {
            return is24HourFormat
                ? R.string.abbrev_wday_month_day_no_year_24_hour
                : R.string.abbrev_wday_month_day_no_year_12_hour;
        }
    }

    /**
     * Returns the alarm's time zone suffix (e.g., "UTC+9:00") only if it differs from the device's current time zone.
     *
     * @return The formatted suffix, or an empty string if the time zones are identical.
     */
    @NonNull
    public static String getAlarmTimeZoneSuffix(@NonNull Context context, @NonNull Calendar alarmTime) {
        TimeZone timeZone = alarmTime.getTimeZone();
        TimeZone defaultTimeZone = TimeZone.getDefault();

        long timeInMillis = alarmTime.getTimeInMillis();
        int alarmOffset = timeZone.getOffset(timeInMillis);
        int defaultOffset = defaultTimeZone.getOffset(timeInMillis);

        if (alarmOffset == defaultOffset) {
            return "";
        }

        int absoluteOffset = Math.abs(alarmOffset);
        long hour = absoluteOffset / DateUtils.HOUR_IN_MILLIS;
        long minute = (absoluteOffset / DateUtils.MINUTE_IN_MILLIS) % 60;
        char sign = alarmOffset < 0 ? '-' : '+';

        Locale locale = Utils.getLocaleFromContext(context);
        String shortName = String.format(locale, "UTC%c%d:%02d", sign, hour, minute);

        return " (" + shortName + ")";
    }

    /**
     * Formats the start and end dates of a pause into a readable, localized string.
     *
     * @param context     The context used to access formatting resources.
     * @param startMillis The start date of the pause in milliseconds (UTC).
     * @param endMillis   The end date of the pause in milliseconds (UTC).
     * @return A formatted date range string with the first letter capitalized, or an empty string if the provided dates are invalid.
     */
    @NonNull
    public static String formatPauseDateRange(@NonNull Context context, long startMillis, long endMillis) {
        if (startMillis <= 0 || endMillis <= 0) {
            return "";
        }

        // FORMAT_SHOW_DATE : Displays the day and month (and the year if it is a different year than the current one).
        // FORMAT_ABBREV_MONTH : Displays "Dec" instead of "December" to save space.
        int flags = DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH;

        // The MaterialDatePicker returns the end date as 00:00:00.
        // To ensure that DateUtils includes this last day in the display, we artificially shift this date to
        // the very end of the day (11:59:59 p.m.).
        long adjustedEndMillis = endMillis + TimeUnit.DAYS.toMillis(1) - 1;

        Locale locale = Utils.getLocaleFromContext(context);
        Formatter formatter = new Formatter(new StringBuilder(), locale);
        String dateRange = DateUtils.formatDateRange(context, formatter, startMillis, adjustedEndMillis, flags, "UTC").toString();

        return FormattedTextUtils.capitalizeFirstLetter(dateRange, locale);
    }

    /**
     * Converts the calendar's date (year, month, day) to midnight UTC in milliseconds.
     *
     * @param calendar The calendar whose local date fields will be converted.
     * @return The UTC midnight timestamp in milliseconds.
     */
    public static long toUtcMidnightMillis(@NonNull Calendar calendar) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        );

        return utc.getTimeInMillis();
    }

    /**
     * Checks whether an alarm pause period has expired based on the given time zone.
     *
     * @param endMillis The pause end date in milliseconds (midnight UTC).
     * @param timeZone  The time zone used to determine the current date.
     * @return {@code true} if the current date in the given time zone is past {@code endMillis};
     *         {@code false} otherwise or if {@code endMillis} is not set.
     */
    public static boolean isPauseExpired(long endMillis, @NonNull TimeZone timeZone) {
        if (endMillis <= 0) {
            return false;
        }

        Calendar now = Calendar.getInstance(timeZone);
        return toUtcMidnightMillis(now) > endMillis;
    }

    /**
     * Checks if two Calendar instances represent the same calendar day, taking into account their
     * respective time zones.
     * <p>
     * This method returns false if the two calendars use different time zones, even if the year
     * and day of year fields are numerically equal.</p>
     *
     * @param cal1 the first calendar instance
     * @param cal2 the second calendar instance
     * @return {@code true} if both calendars are in the same time zone and represent the same day;
     * {@code false} otherwise.
     */
    public static boolean isSameDayAndTimeZone(@NonNull Calendar cal1, @NonNull Calendar cal2) {
        // Normalize both calendars to their respective time zones
        if (!cal1.getTimeZone().equals(cal2.getTimeZone())) {
            return false;
        }

        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) && cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR);
    }

    @NonNull
    public static String getFormattedTime(@NonNull Context context, long timeInMillis) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeInMillis);
        return getFormattedTime(context, c);
    }

    public static String formatElapsedTimeUntilAlarm(@NonNull Context context, long delta) {
        return formatTimeRemaining(context, delta, R.array.alarm_set);
    }

    public static String formatTimeRemainingUntilNextAlarm(@NonNull Context context, long delta) {
        return formatTimeRemaining(context, delta, R.array.time_remaining_until_next_alarm_set);
    }

    @VisibleForTesting
    private static String formatTimeRemaining(@NonNull Context context, long delta, @ArrayRes int arrayResId) {
        final String[] formats = context.getResources().getStringArray(arrayResId);

        if (delta < DateUtils.MINUTE_IN_MILLIS) {
            return formats[0];
        }

        final long remainder = delta % DateUtils.MINUTE_IN_MILLIS;
        delta += remainder == 0 ? 0 : (DateUtils.MINUTE_IN_MILLIS - remainder);

        long days = delta / DateUtils.DAY_IN_MILLIS;
        long remainingMillis = delta % DateUtils.DAY_IN_MILLIS;

        long hours = remainingMillis / DateUtils.HOUR_IN_MILLIS;
        remainingMillis %= DateUtils.HOUR_IN_MILLIS;

        long minutes = remainingMillis / DateUtils.MINUTE_IN_MILLIS;

        String daySeq = FormattedTextUtils.getNumberFormattedQuantityString(context, R.plurals.days, (int) days);
        String hourSeq = FormattedTextUtils.getNumberFormattedQuantityString(context, R.plurals.hours, (int) hours);
        String minSeq = FormattedTextUtils.getNumberFormattedQuantityString(context, R.plurals.minutes, (int) minutes);

        final boolean showDays = days > 0;
        final boolean showHours = hours > 0;
        final boolean showMinutes = minutes > 0;

        final int index = (showDays ? 1 : 0) | (showHours ? 2 : 0) | (showMinutes ? 4 : 0);

        return String.format(formats[index], daySeq, hourSeq, minSeq);
    }

    /**
     * Formats a snooze duration in minutes into a readable text string containing days, hours, and minutes.
     *
     * @param context        The context used to access string resources.
     * @param duration       The total snooze duration in minutes.
     * @param useShortFormat {@code true} to use abbreviated time units (e.g., "1 d 2 hr"),
     *                       {@code false} to use full words (e.g., "1 day 2 hours").
     * @return A localized string representing the formatted snooze duration.
     */
    @NonNull
    public static String getSnoozeText(@NonNull Context context, int duration, boolean useShortFormat) {
        int d = duration / 1440;
        int h = (duration % 1440) / 60;
        int m = duration % 60;

        List<String> parts = new ArrayList<>();

        if (d > 0) {
            parts.add(context.getResources().getQuantityString(useShortFormat ? R.plurals.days_short : R.plurals.days, d, d));
        }

        if (h > 0) {
            parts.add(context.getResources().getQuantityString(useShortFormat ? R.plurals.hours_short : R.plurals.hours, h, h));
        }

        if (m > 0) {
            parts.add(context.getResources().getQuantityString(useShortFormat ? R.plurals.minutes_short : R.plurals.minutes, m, m));
        }

        if (parts.isEmpty()) {
            return context.getResources().getQuantityString(useShortFormat ? R.plurals.minutes_short : R.plurals.minutes, 0, 0);
        }

        return TextUtils.join(" ", parts);
    }

    public static void popAlarmSetToast(@NonNull Context context, int accentStyle, @Nullable Typeface font, long alarmTime) {
        final long alarmTimeDelta = alarmTime - Utils.currentTimeMillis();
        final String text = formatElapsedTimeUntilAlarm(context, alarmTimeDelta);
        CustomToast.showLongWithManager(context, accentStyle, font, text);
    }

    public static void popAlarmSetSnackbar(@NonNull View snackbarAnchor, @NonNull Typeface font,  long alarmTime) {
        final long alarmTimeDelta = alarmTime - Utils.currentTimeMillis();
        final String text = formatElapsedTimeUntilAlarm(snackbarAnchor.getContext(), alarmTimeDelta);
        SnackbarManager.show(Snackbar.make(snackbarAnchor, text, Snackbar.LENGTH_SHORT), font);
        ViewCompat.setStateDescription(snackbarAnchor, text);
    }

    /**
     * @return the math hardness level that applies to the given alarm: the global level when
     * per-alarm levels are disabled (or the alarm is unknown), otherwise the alarm's own level.
     */
    @NonNull
    public static String getEffectiveMathHardnessLevel(@Nullable Alarm alarm, @NonNull String mathHardnessLevel,
                                                       boolean isPerAlarmMathHardnessLevelDisabled) {

        return isPerAlarmMathHardnessLevelDisabled || alarm == null
            ? mathHardnessLevel
            : alarm.mathHardnessLevel;
    }

    /**
     * @return {@code true} if a math challenge must be solved to snooze or dismiss the given alarm.
     */
    public static boolean hasMathMission(@Nullable Alarm alarm, @NonNull String mathHardnessLevel,
                                         boolean isPerAlarmMathHardnessLevelDisabled) {

        return !DEFAULT_MATH_HARDNESS_LEVEL.equals(getEffectiveMathHardnessLevel(
            alarm, mathHardnessLevel, isPerAlarmMathHardnessLevelDisabled)
        );
    }

    /**
     * @return {@code true} if a math challenge must be solved to snooze or dismiss the given alarm instance.
     */
    public static boolean hasMathMission(@NonNull Context context, @Nullable AlarmInstance instance, @NonNull String mathHardnessLevel,
                                         boolean isPerAlarmMathHardnessLevelDisabled) {

        final Alarm alarm = instance == null || instance.mAlarmId == null
            ? null
            : Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);

        return hasMathMission(alarm, mathHardnessLevel, isPerAlarmMathHardnessLevelDisabled);
    }

    /**
     * Opens the website or launches the application associated with the alarm's task.
     *
     * <p>Does nothing if the task URL is empty, if the application is not installed,
     * or if the device is currently locked.</p>
     *
     * @param context the context used to start the activity
     * @param alarm   the alarm containing the task URL or application package name
     */
    public static void launchTask(@NonNull Context context, @Nullable Alarm alarm) {
        if (alarm == null || TextUtils.isEmpty(alarm.taskUrl) || !DeviceUtils.isUserUnlocked(context)) {
            return;
        }

        String url = alarm.taskUrl.trim();

        try {
            if (url.startsWith("app://")) {
                String packageName = url.substring(6);
                PackageManager pm = context.getPackageManager();
                Intent launchIntent = pm.getLaunchIntentForPackage(packageName);

                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(launchIntent);
                    Events.sendAlarmEvent(R.string.action_launch_alarm_app, R.string.label_deskclock);
                } else {
                    LogUtils.e("Application not found: " + packageName);
                }
            } else {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                Events.sendAlarmEvent(R.string.action_launch_alarm_task, R.string.label_deskclock);
            }
        } catch (ActivityNotFoundException e) {
            LogUtils.e("No application can open this: " + url, e);
        } catch (Exception e) {
            LogUtils.e("Unexpected error", e);
        }
    }

}
