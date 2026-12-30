/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VOLUME_CRESCENDO_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_END_OF_RINGTONE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;

import android.content.Context;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;

import java.text.Normalizer;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * Utilities for formatting strings.
 */
public class FormattedTextUtils {

    /**
     * Applies a span over the length of the given text.
     *
     * @param text the {@link CharSequence} to be formatted
     * @param span the span to apply
     * @return the text with the span applied
     */
    public static CharSequence formatText(@Nullable CharSequence text, @NonNull Object span) {
        if (text == null) {
            return null;
        }

        final SpannableString formattedText = SpannableString.valueOf(text);
        formattedText.setSpan(span, 0, formattedText.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return formattedText;
    }

    /**
     * Formats the auto-silence duration into a human-readable string.
     * Handles special cases like "Never" or "End of ringtone", and formats the rest into minutes and/or seconds.
     *
     * @param duration The auto-silence duration in seconds, or a special constant (e.g., TIMEOUT_NEVER).
     * @return A formatted string representing the auto-silence duration.
     */
    @NonNull
    public static String formatAutoSilenceDurationText(int duration) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();

        if (duration == TIMEOUT_NEVER) {
            return localizedContext.getString(R.string.label_never);
        }
        if (duration == TIMEOUT_END_OF_RINGTONE) {
            return localizedContext.getString(R.string.auto_silence_end_of_ringtone);
        }

        int m = duration / 60;
        int s = duration % 60;
        String secondsString = s + " " + localizedContext.getString(R.string.seconds_label);

        if (m > 0 && s > 0) {
            String minutesString = localizedContext.getResources().getQuantityString(R.plurals.minutes_short, m, m);
            return String.format("%s %s", minutesString, secondsString);
        } else if (m > 0) {
            return localizedContext.getResources().getQuantityString(R.plurals.minutes_short, m, m);
        } else {
            return secondsString;
        }
    }

    /**
     * Formats the crescendo duration into a human-readable string.
     * Handles the "Off" state, and formats the rest into minutes and/or seconds.
     *
     * @param duration The crescendo duration in seconds, or DEFAULT_VOLUME_CRESCENDO_DURATION for "Off".
     * @return A formatted string representing the crescendo duration.
     */
    @NonNull
    public static String formatCrescendoDurationText(int duration) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();

        if (duration == DEFAULT_VOLUME_CRESCENDO_DURATION) {
            return localizedContext.getString(R.string.label_off);
        }

        int m = duration / 60;
        int s = duration % 60;
        String secondsString = s + " " + localizedContext.getString(R.string.seconds_label);

        if (m > 0 && s > 0) {
            String minutesString = localizedContext.getResources().getQuantityString(R.plurals.minutes_short, m, m);
            return String.format("%s %s", minutesString, secondsString);
        } else if (m > 0) {
            return localizedContext.getResources().getQuantityString(R.plurals.minutes_short, m, m);
        } else {
            return secondsString;
        }
    }

    /**
     * Builds the default label for a timer based on its duration.
     *
     * @param millis  the timer duration in milliseconds.
     * @return the timer's default label.
     */
    @NonNull
    @SuppressWarnings("SizeReplaceableByIsEmpty")
    public static String buildDefaultTimerLabel(long millis) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();

        long seconds = (millis / DateUtils.SECOND_IN_MILLIS) % 60;
        long minutes = (millis / DateUtils.MINUTE_IN_MILLIS) % 60;
        long hours = millis / DateUtils.HOUR_IN_MILLIS;

        StringBuilder timeBuilder = new StringBuilder();

        if (hours > 0) {
            timeBuilder.append(hours).append(localizedContext.getString(R.string.hours_label));
        }

        if (minutes > 0) {
            if (timeBuilder.length() > 0) {
                timeBuilder.append(" ");
            }

            timeBuilder.append(minutes).append(localizedContext.getString(R.string.minutes_label));
        }

        if (seconds > 0) {
            if (timeBuilder.length() > 0) {
                timeBuilder.append(" ");
            }

            timeBuilder.append(seconds).append(localizedContext.getString(R.string.seconds_label));
        }

        if (timeBuilder.length() == 0) {
            timeBuilder.append("0").append(localizedContext.getString(R.string.seconds_label));
        }

        return localizedContext.getString(R.string.timer_label_default, timeBuilder.toString());
    }

    /**
     * Capitalizes the first letter of a string of characters according to the locale.
     */
    @NonNull
    public static String capitalizeFirstLetter(@Nullable String text, @NonNull Locale locale) {
        if (text == null || text.isEmpty()) {
            return text != null ? text : "";
        }

        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetter(text.charAt(i))) {
                return text.substring(0, i)
                    + text.substring(i, i + 1).toUpperCase(locale)
                    + text.substring(i + 1);
            }
        }

        return text;
    }

    /**
     * Normalizes text for locale-aware matching.
     *
     * <p>Applies Unicode NFC normalization and locale-specific lowercasing, removes spaces and dots, and converts
     * decimal digits from any supported script to ASCII.</p>
     */
    @NonNull
    public static String normalizeWord(@NonNull String value, @NonNull Locale locale) {
        final String normalized = Normalizer.normalize(
            Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(locale),
            Normalizer.Form.NFC
        );

        final StringBuilder sb = new StringBuilder(normalized.length());

        for (int i = 0; i < normalized.length();) {
            final int c = normalized.codePointAt(i);
            i += Character.charCount(c);

            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '.') {
                continue;
            }

            if (Character.isDigit(c)) {
                sb.append((char) ('0' + Character.digit(c, 10)));
            } else {
                sb.appendCodePoint(c);
            }
        }

        return Normalizer.normalize(sb, Normalizer.Form.NFC);
    }

    /**
     * Retrieves a localized plural string resource and formats the injected quantity
     * according to the user's current locale.
     *
     * @param id       the resource ID of the plural string (e.g., R.plurals.alarm_alert)
     * @param quantity the number used to evaluate the plural rule and to format into the string
     * @return the fully resolved and formatted plural string
     */
    @NonNull
    public static String getNumberFormattedQuantityString(int id, int quantity) {
        final String localizedQuantity = NumberFormat.getInstance().format(quantity);
        return DeskClockApplication.getLocalizedContext().getResources().getQuantityString(id, quantity, localizedQuantity);
    }

    /**
     * @param hours   Hours to display (if any)
     * @param minutes Minutes to display (if any)
     * @param seconds Seconds to display
     * @return Provided time formatted as a String
     */
    @NonNull
    public static String getTimeString(int hours, int minutes, int seconds) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();

        if (hours != 0) {
            return localizedContext.getString(R.string.hours_minutes_seconds, hours, minutes, seconds);
        }
        if (minutes != 0) {
            return localizedContext.getString(R.string.minutes_seconds, minutes, seconds);
        }
        return localizedContext.getString(R.string.seconds_only, seconds);
    }
}
