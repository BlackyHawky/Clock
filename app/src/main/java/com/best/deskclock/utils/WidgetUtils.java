/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import static android.appwidget.AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY;
import static android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD;
import static android.graphics.Bitmap.Config.ARGB_8888;
import static androidx.core.util.TypedValueCompat.dpToPx;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextClock;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.City;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.widgets.AnalogAppWidgetProvider;
import com.best.deskclock.widgets.DigitalAppWidgetProvider;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;
import com.best.deskclock.widgets.VerticalAppWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class WidgetUtils {

    public static final String EXTRA_UPDATE_WIDGETS = "EXTRA_UPDATE_WIDGETS";

    public static final String KEY_LAUNCHED_FROM_WIDGET = "launched_from_widget";

    private static final String METHOD_UPDATE_APP_WIDGET = "updateAppWidget";
    private static final String METHOD_SET_FORMAT_24 = "setFormat24Hour";
    private static final String METHOD_SET_FORMAT_12 = "setFormat12Hour";
    public static final String METHOD_SET_TIME_ZONE = "setTimeZone";
    public static final String METHOD_SET_IMAGE_ICON = "setImageIcon";

    public static final String EXTRA_CITY_INDEX = "city_index";
    public static final String EXTRA_WIDGET_ID = "widget_id";

    /**
     * Helper method to know if the fragment displayed comes from the widget or from the settings.
     */
    public static boolean isLaunchedFromWidget(@Nullable Bundle args) {
        return args != null && args.getBoolean(KEY_LAUNCHED_FROM_WIDGET, false);
    }

    /**
     * Adds a back-press callback that finishes the activity if the fragment was launched from a widget.
     *
     * @param fragment The fragment in which to add the back-press behavior.
     */
    public static void addFinishOnBackPressedIfLaunchedFromWidget(@NonNull Fragment fragment) {
        if (isLaunchedFromWidget(fragment.getArguments())) {
            fragment.requireActivity()
                .getOnBackPressedDispatcher()
                .addCallback(fragment, new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        fragment.requireActivity().finish();
                    }
                });
        }
    }

    /**
     * Calculate the scale factor of the fonts in the widget
     */
    public static float getScaleRatio(@NonNull DisplayMetrics displayMetrics, @Nullable Bundle options, int id, int cityCount) {
        if (options == null) {
            AppWidgetManager widgetManager = AppWidgetManager.getInstance(DeskClockApplication.getAppContext());
            if (widgetManager == null) {
                // no manager , do no scaling
                return 1f;
            }
            options = widgetManager.getAppWidgetOptions(id);
        }
        if (options != null) {
            int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            if (minWidth == 0) {
                // No data , do no scaling
                return 1f;
            }

            float density = displayMetrics.density;
            final int minDigitalWidgetWidth = (int) dpToPx(ThemeUtils.isTablet() ? 300 : 206, displayMetrics);
            float ratio = (density * minWidth) / minDigitalWidgetWidth;
            ratio = Math.min(ratio, getHeightScaleRatio(displayMetrics, options, id));
            ratio *= .83f;

            if (cityCount > 0) {
                return Math.min(ratio, 1f);
            }

            ratio = Math.min(ratio, 1.6f);
            if (ThemeUtils.isPortrait()) {
                ratio = Math.max(ratio, .71f);
            } else {
                ratio = Math.max(ratio, .45f);
            }
            return ratio;
        }
        return 1f;
    }

    /**
     * Calculate the scale factor of the fonts in the list of  the widget using the widget height
     */
    private static float getHeightScaleRatio(@NonNull DisplayMetrics displayMetrics, @Nullable Bundle options, int id) {
        if (options == null) {
            AppWidgetManager widgetManager = AppWidgetManager.getInstance(DeskClockApplication.getAppContext());
            if (widgetManager == null) {
                // no manager , do no scaling
                return 1f;
            }
            options = widgetManager.getAppWidgetOptions(id);
        }
        if (options != null) {
            int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
            if (minHeight == 0) {
                // No data , do no scaling
                return 1f;
            }

            float density = displayMetrics.density;
            final int minDigitalWidgetHeight = (int) dpToPx(ThemeUtils.isTablet() ? 170 : 129, displayMetrics);
            float ratio = density * minHeight / minDigitalWidgetHeight;
            if (ThemeUtils.isPortrait()) {
                return ratio * 1.75f;
            }
            return ratio;
        }
        return 1;
    }

    /**
     * Combine two 32-bit stable ids into a single 64-bit stable id.
     *
     * <p>The inputs are treated as unsigned 32-bit values: `a` occupies the high 32 bits
     * (bits 63..32) and `b` the low 32 bits (bits 31..0). If the combined result equals 0L
     * (reserved/fallback), the method returns 1L to avoid using 0 as a valid id.
     *
     * @param a stable 32-bit id (placed in the high part of the long)
     * @param b stable 32-bit id (placed in the low part of the long)
     * @return a non-zero 64-bit combined id (returns 1L if the combined value would be 0L)
     */
    public static long combineStableIds(long a, long b) {
        long combined = ((a & 0xffffffffL) << 32) | (b & 0xffffffffL);
        return combined == 0L ? 1L : combined;
    }

    /**
     * Returns a stable identifier for a city based on its internal id.
     *
     * <p>Assumes city IDs follow the "C<number>" pattern (e.g. "C1", "C2").
     * Extracts the numeric part of the id and converts it to a long. If the city
     * object is null or the id is missing, the method returns 1L.
     *
     * @param city the City object to derive the stable id from (can be null)
     * @return a long representing the stable id extracted from the city id (or 1L as fallback)
     */
    public static long getStableIdForCity(@Nullable City city) {
        if (city == null) {
            return 1L;
        }

        String id = city.getId();
        // City IDs are in the format C1, C2, C3, etc., so remove everything that is not a number
        String digits = id.replaceAll("\\D+", "");
        return Long.parseLong(digits);
    }

    /**
     * @param delta           the difference between the new and old widget count
     * @param eventCategoryId identifies the category of event to send
     */
    public static void updateWidgetCount(int delta, @StringRes int eventCategoryId) {
        for (; delta > 0; delta--) {
            Events.sendEvent(eventCategoryId, R.string.action_create, 0);
        }
        for (; delta < 0; delta++) {
            Events.sendEvent(eventCategoryId, R.string.action_delete, 0);
        }
    }

    /**
     * @return {@code true} if the widget is being hosted in a container where tapping is allowed
     */
    public static boolean isWidgetClickable(@NonNull AppWidgetManager widgetManager, int widgetId) {
        final Bundle wo = widgetManager.getAppWidgetOptions(widgetId);
        return wo != null && wo.getInt(OPTION_APPWIDGET_HOST_CATEGORY, -1) != WIDGET_CATEGORY_KEYGUARD;
    }

    /**
     * This method assumes the given {@code view} has already been layed out.
     *
     * @return a Bitmap containing an image of the {@code view} at its current size
     */
    @NonNull
    public static Bitmap createBitmap(@NonNull View view) {
        final Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        view.draw(canvas);
        return bitmap;
    }

    /**
     * Creates a rounded icon with the specified dimensions, color, and corner radius.
     * <p>
     * This method generates a {@link Bitmap} with rounded corners using the given width,
     * height, fill color, and corner radius, then wraps it into an {@link Icon} object.
     * It is useful for dynamically creating background visuals for widgets.
     *
     * @param width  the width of the bitmap in pixels
     * @param height the height of the bitmap in pixels
     * @param color  the fill color of the rounded rectangle
     * @param radius the corner radius in pixels to apply to all four corners
     * @return an {@link Icon} containing the rounded bitmap
     */
    @NonNull
    public static Icon createRoundedIcon(int width, int height, int color, int radius) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);

        RectF rect = new RectF(0, 0, width, height);
        canvas.drawRoundRect(rect, radius, radius, paint);

        return Icon.createWithBitmap(bitmap);
    }

    /**
     * @return the default background color for day mode.
     */
    public static int getBackgroundColorDay() {
        return SdkUtils.isAtLeastAndroid12()
            ? ContextCompat.getColor(DeskClockApplication.getAppContext(), android.R.color.system_accent2_50)
            : Color.TRANSPARENT;
    }

    /**
     * @return the default background color for night mode.
     */
    public static int getBackgroundColorNight() {
        return SdkUtils.isAtLeastAndroid12()
            ? ContextCompat.getColor(DeskClockApplication.getAppContext(), android.R.color.system_accent2_800)
            : Color.TRANSPARENT;
    }

    /**
     * @return "11:59" or "23:59" in the current locale
     */
    public static CharSequence getLongestTimeString(@NonNull TextClock clock, boolean includeSeconds, boolean isAmPmHidden) {
        float amPmRatio = isAmPmHidden ? 0 : 0.4f;
        final CharSequence format = clock.is24HourModeEnabled()
            ? ClockUtils.get24ModeFormat(includeSeconds, false)
            : ClockUtils.get12ModeFormat(includeSeconds, amPmRatio, null, "sans-serif", Typeface.BOLD, false);
        final Calendar longestPMTime = Calendar.getInstance();

        longestPMTime.set(0, 0, 0, 23, 59);

        return DateFormat.format(format, longestPMTime);
    }

    /**
     * Configure the TextClock format on a RemoteViews instance.
     *
     * @param rv          {@link RemoteViews} to update
     * @param clockViewId the TextClock view id
     * @param amPmRatio   am/pm ratio for 12h format
     * @param showSeconds whether seconds should be shown
     */
    public static void applyClockFormat(@Nullable RemoteViews rv, int clockViewId, float amPmRatio, boolean showSeconds) {
        if (rv == null || clockViewId == 0) {
            return;
        }

        if (DataModel.getDataModel().is24HourFormat()) {
            rv.setCharSequence(clockViewId, METHOD_SET_FORMAT_24, ClockUtils.get24ModeFormat(showSeconds, false));
        } else {
            rv.setCharSequence(clockViewId, METHOD_SET_FORMAT_12, ClockUtils.get12ModeFormat(
                showSeconds, amPmRatio, null, "sans-serif", Typeface.BOLD, false)
            );
        }
    }

    /**
     * @return The locale-specific date pattern.
     */
    @NonNull
    public static String getDateFormat(boolean isAlarmVisible) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();
        final Locale locale = Utils.getLocaleFromContext(localizedContext);
        final String skeleton = localizedContext.getString(isAlarmVisible
            ? R.string.abbrev_wday_month_day_no_year
            : R.string.full_wday_month_day_no_year
        );
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale);
        String formattedDate = simpleDateFormat.format(new Date());

        return FormattedTextUtils.capitalizeFirstLetter(formattedDate, locale);
    }

    /**
     * @return The text of the next alarm, written across multiple lines.
     */
    @Nullable
    public static String getMultiLineNextAlarm() {
        AlarmInstance instance = AlarmInstance.getNextFiringAlarm();
        if (instance != null) {
            Calendar alarmCalendar = Calendar.getInstance(instance.getTimeZone());
            alarmCalendar.setTimeInMillis(instance.getAlarmTime().getTimeInMillis());
            return getMultiLineFormattedTime(alarmCalendar);
        }
        return null;
    }

    /**
     * @return the date and time of the next alarm formatted on two lines.
     */
    @NonNull
    public static String getMultiLineFormattedTime(@NonNull Calendar alarmTime) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();
        final TimeZone timeZone = alarmTime.getTimeZone();
        final Calendar now = Calendar.getInstance(timeZone);
        final Calendar today = (Calendar) now.clone();
        final Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);

        final boolean is24HourFormat = DateFormat.is24HourFormat(localizedContext);
        final Locale locale = Utils.getLocaleFromContext(localizedContext);

        String timeSkeleton = localizedContext.getString(is24HourFormat ? R.string.time_24_hour : R.string.time_12_hour);
        String timePattern = DateFormat.getBestDateTimePattern(locale, timeSkeleton);
        SimpleDateFormat timeFormat = new SimpleDateFormat(timePattern, locale);
        timeFormat.setTimeZone(timeZone);

        String timeZoneSuffix = "";
        String rawSuffix = AlarmUtils.getAlarmTimeZoneSuffix(alarmTime);
        if (!TextUtils.isEmpty(rawSuffix)) {
            timeZoneSuffix = " (" + rawSuffix + ")";
        }

        String timeStr = timeFormat.format(alarmTime.getTime()) + timeZoneSuffix;

        String result;

        if (AlarmUtils.isSameDayAndTimeZone(alarmTime, today)) {
            // Returns:  "Today
            //           8:30 AM"
            result = localizedContext.getString(R.string.alarm_today) + "\n" + timeStr;
        } else if (AlarmUtils.isSameDayAndTimeZone(alarmTime, tomorrow)) {
            // Returns: "Tomorrow
            //           8:30 AM"
            result = localizedContext.getString(R.string.alarm_tomorrow) + "\n" + timeStr;
        } else {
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
                // Returns: "Sat, Oct 28
                //             8:30 AM"
                boolean isDifferentYear = now.get(Calendar.YEAR) != alarmTime.get(Calendar.YEAR);
                String dateSkeleton = localizedContext.getString(isDifferentYear
                    ? R.string.abbrev_wday_month_day_with_year
                    : R.string.abbrev_wday_month_day_no_year);

                String datePattern = DateFormat.getBestDateTimePattern(locale, dateSkeleton);
                SimpleDateFormat dateFormat = new SimpleDateFormat(datePattern, locale);
                dateFormat.setTimeZone(timeZone);
                String dateStr = dateFormat.format(alarmTime.getTime());
                result = dateStr + "\n" + timeStr;
            } else {
                // Returns: "Wed 8:30 AM"
                String skeleton = localizedContext.getString(is24HourFormat ? R.string.abbrev_wday_24_hour : R.string.abbrev_wday_12_hour);
                String pattern = DateFormat.getBestDateTimePattern(locale, skeleton);
                SimpleDateFormat shortFormat = new SimpleDateFormat(pattern, locale);
                shortFormat.setTimeZone(timeZone);
                result = shortFormat.format(alarmTime.getTime()) + timeZoneSuffix;
            }
        }

        return FormattedTextUtils.capitalizeFirstLetter(result, locale);
    }

    /**
     * Schedule alarm for daily widget update at midnight.
     */
    public static void scheduleDailyWidgetUpdate(@NonNull Class<? extends BroadcastReceiver> receiverClass) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        if (calendar.getTimeInMillis() <= Utils.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1);
        }

        final Context appContext = DeskClockApplication.getAppContext();
        Intent intent = new Intent(appContext, receiverClass);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(appContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        getAlarmManager().setExact(AlarmManager.RTC_WAKEUP, calendar.getTimeInMillis(), pendingIntent);

        LogUtils.i("Alarm scheduled for widget receiver: " + receiverClass.getSimpleName());
    }

    /**
     * Helper method to cancel daily widget update.
     */
    public static void cancelDailyWidgetUpdate(@NonNull Class<? extends BroadcastReceiver> receiverClass) {
        final Context appContext = DeskClockApplication.getAppContext();
        Intent intent = new Intent(appContext, receiverClass);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(appContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        if (getAlarmManager() != null && pendingIntent != null) {
            getAlarmManager().cancel(pendingIntent);
            pendingIntent.cancel();
        }

        LogUtils.i("Alarm cancelled for widget receiver: " + receiverClass.getSimpleName());
    }

    /**
     * Retrieves the system AlarmManager service, which allows scheduling and managing alarms.
     *
     * @return The AlarmManager system service instance, which can be used to set, cancel, or query alarms.
     */
    public static AlarmManager getAlarmManager() {
        return DeskClockApplication.getAppContext().getSystemService(AlarmManager.class);
    }

    /**
     * Helper method to update a widget.
     * <p>Note: The widget provider class must declare a public static method named
     * {@code updateAppWidget(AppWidgetManager, int)}.</p>
     */
    public static void updateWidget(@NonNull Class<?> widgetProviderClass) {
        Context appContext = DeskClockApplication.getAppContext();
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(appContext);
        ComponentName widget = new ComponentName(appContext, widgetProviderClass);
        int[] widgetIds = appWidgetManager.getAppWidgetIds(widget);

        for (int widgetId : widgetIds) {
            try {
                // Use the static "updateAppWidget()" method on the appropriate provider
                widgetProviderClass.getMethod(METHOD_UPDATE_APP_WIDGET, AppWidgetManager.class, int.class)
                    .invoke(null, appWidgetManager, widgetId);
            } catch (Exception e) {
                LogUtils.e("Error updating widget " + widgetProviderClass.getSimpleName(), e);
            }
        }
    }

    /**
     * Helper method to update a specific widget with a 600ms delay.
     */
    public static void scheduleWidgetUpdate(@NonNull Class<?> widgetProviderClass) {
        AppExecutors.getMainThread().postDelayed(() ->
            updateWidget(widgetProviderClass), Utils.UI_SETTLE_LONG_DELAY_MS);
    }

    /**
     * Helper method to update all widgets.
     */
    public static void updateAllWidgets() {
        Class<?>[] widgetProviders = {
            AnalogAppWidgetProvider.class,
            DigitalAppWidgetProvider.class,
            NextAlarmAppWidgetProvider.class,
            VerticalAppWidgetProvider.class
        };

        for (Class<?> provider : widgetProviders) {
            updateWidget(provider);
        }
    }

    /**
     * Helper method to update all digital widgets.
     */
    public static void updateAllDigitalWidgets() {
        Class<?>[] widgetProviders = {
            DigitalAppWidgetProvider.class,
            NextAlarmAppWidgetProvider.class,
            VerticalAppWidgetProvider.class
        };

        for (Class<?> provider : widgetProviders) {
            updateWidget(provider);
        }
    }
}
