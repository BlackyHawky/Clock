// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.uidata;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.DisplayMetrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.best.deskclock.R;

import java.util.Locale;

/**
 * A container class that groups UI-related configurations.
 * This helps avoid "Long Parameter List" code smells in Adapters and ViewHolders by bundling related variables together
 * (Parameter Object Pattern).
 */
public class UiConfig {

    /**
     * Groups typeface configurations used across the application.
     *
     * @param general        The standard regular typeface.
     * @param bold           The bold version of the general typeface.
     * @param alarmClockFont The specific digital font used for alarm clocks (can be null if not needed).
     * @param timerFont      The specific font used for timers (can be null if not needed).
     */
    public record Fonts(
        @NonNull Typeface general,
        @NonNull Typeface bold,
        @Nullable Typeface alarmClockFont,
        @Nullable Typeface timerFont,
        @Nullable Typeface clockFont,
        @Nullable Typeface clockBoldFont
    ) {}

    /**
     * Groups date localization and formatting patterns.
     *
     * @param locale          The current locale of the device.
     * @param pattern         The standard date format pattern (e.g., without year).
     * @param patternWithYear The date format pattern including the year.
     */
    public record DateFormat(
        @NonNull Locale locale,
        @NonNull String pattern,
        @NonNull String patternWithYear
    ) {}

    /**
     * Groups time formatting patterns, typically used for clocks and timers.
     *
     * @param locale        The current locale of the device.
     * @param pattern12     The time format pattern for 12-hour mode (AM/PM).
     * @param pattern24     The time format pattern for 24-hour mode.
     * @param is24HoursMode {@code true} if the time is in 24-hour format; 12-hour mode otherwise.
     */
    public record TimeFormat(
        @NonNull Locale locale,
        @NonNull String pattern12,
        @NonNull String pattern24,
        boolean is24HoursMode
    ) {}

    /**
     * Groups display metrics and layout state flags.
     *
     * @param metrics     The display metrics containing screen size and density.
     * @param isTablet    {@code true} if the device is currently using a tablet layout; {@code false} otherwise.
     * @param isPortrait  {@code true} if the device is in portrait orientation; {@code false} otherwise.
     * @param isLandscape {@code true} if the device is in landscape orientation; {@code false} otherwise.
     * @param isRtl       {@code true} if the layout direction is Right-To-Left (RTL); {@code false} otherwise.
     */
    public record Screen(
        @NonNull DisplayMetrics metrics,
        boolean isTablet,
        boolean isPortrait,
        boolean isLandscape,
        boolean isRtl
    ) {}

    /**
     * Groups theme and card styling configurations used across the application.
     *
     * @param isBackgroundDisplayed  {@code true} if the card background color should be displayed.
     * @param isBorderDisplayed      {@code true} if a border stroke should be drawn around the cards.
     * @param isAmoledDarkMode       {@code true} if the pure black AMOLED dark mode is currently active.
     * @param smallRadius            the small corner radius of the card.
     * @param largeRadius            the large corner radius of the card.
     * @param surfaceBackgroundColor the card color when the card background is displayed.
     * @param dayBackgroundColor     the card color when the card background is hidden in day mode.
     * @param nightBackgroundcolor   the card color when the card background is hidden in AMOLED mode.
     * @param rippleColorPrimary     the color of the ripple effect.
     * @param strokeWidth            the stroke width around the card.
     * @param strokeColor            the stroke color around the card.
     */
    public record CardStyle(
        boolean isBackgroundDisplayed,
        boolean isBorderDisplayed,
        boolean isAmoledDarkMode,
        float smallRadius,
        float largeRadius,
        int surfaceBackgroundColor,
        int dayBackgroundColor,
        int nightBackgroundcolor,
        @NonNull ColorStateList rippleColorPrimary,
        int strokeWidth,
        int strokeColor
    ) {}

    /**
     * Groups global user haptics settings.
     *
     * @param isVibrationsEnabled {@code true} if haptic feedback is allowed globally.
     */
    public record Haptics(
        boolean isVibrationsEnabled
    ) {}

    /**
     * Helper class to hold formatted button string data.
     */
    public record ButtonTimeConfig(
        boolean isZero,
        @NonNull String text,
        @NonNull String contentDescription
    ) {}

    /**
     * Formats total seconds into a ButtonTimeConfig object containing text and content description.
     */
    @NonNull
    public static ButtonTimeConfig formatButtonTime(
        @NonNull Context context,
        @NonNull Locale locale,
        long totalSeconds,
        boolean isRemoveType,
        @StringRes int descMinutesResId,
        @StringRes int descMinutesSecsResId) {

        boolean isZero = totalSeconds == 0;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;

        String buttonTimeFormatted = String.format(
            locale,
            minutes < 10 ? "%d:%02d" : "%02d:%02d",
            minutes,
            seconds
        );

        String prefix = isRemoveType ? "- " : "+ ";
        String text = prefix + context.getString(R.string.timer_add_remove_custom_time, buttonTimeFormatted);

        String contentDescription = (descMinutesResId == 0)
            ? ""
            : (seconds == 0
               ? context.getString(descMinutesResId, String.valueOf(minutes))
               : context.getString(descMinutesSecsResId, String.valueOf(minutes), String.valueOf(seconds))
        );

        return new ButtonTimeConfig(isZero, text, contentDescription);
    }

}
