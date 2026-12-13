// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.utils.FormattedTextUtils;

import java.text.DateFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A search query read as an alarm time, used to filter the alarms by their time.
 *
 * <p>Built by {@link #parse(String, TimeWords)}. The beginning of the time is compared with the time as displayed:
 * "10", "10:3", "10h30" and "1030" all match 10:30. Minutes alone never match, so "10" does not match 22:10.</p>
 *
 * <p>The query may also contain a day period ("am", "pm", "a.m.", or the marker of the locale), possibly partially
 * typed ("p"), alone or after a time ("10 pm"). A day period implies a 12-hour reading, whatever the display mode:
 * "pm" matches every alarm from 12:00 to 23:59, and "10 pm" matches the alarms at 22:xx.</p>
 *
 * @param time   the beginning of the time, made of digits and ':' (empty if only a day period was typed)
 * @param period the day period typed by the user, or {@link DayPeriod#ANY} if there is none
 */
record AlarmTimeQuery(@NonNull String time, @NonNull DayPeriod period) {

    enum DayPeriod { ANY, AM, PM }

    record TimeWords(@NonNull Locale locale, @NonNull List<String> hours, @NonNull List<String> am, @NonNull List<String> pm) {

        /**
         * Creates the localized time markers.
         *
         * <p>Includes the localized hours abbreviation and the Latin abbreviations ("h", "hr"), as well as the AM/PM markers
         * provided by the locale and their Latin abbreviations ("am", "pm"). All markers are normalized for matching.</p>
         */
        static TimeWords of(@NonNull Locale locale, @NonNull String hoursName) {
            final String[] amPm = DateFormatSymbols.getInstance(locale).getAmPmStrings();

            return new TimeWords(
                locale,
                words(locale, hoursName, "h", "hr"),
                words(locale, "am", amPm[0]),
                words(locale, "pm", amPm[1])
            );
        }

        /**
         * The normalized markers built from the candidates, without duplicates.
         */
        private static List<String> words(@NonNull Locale locale, @NonNull String... candidates) {
            final List<String> result = new ArrayList<>(candidates.length);

            for (String candidate : candidates) {
                final String normalized = FormattedTextUtils.normalizeWord(candidate, locale);

                if (!TextUtils.isEmpty(normalized) && !result.contains(normalized)) {
                    result.add(normalized);
                }
            }

            return result;
        }
    }

    /**
     * Reads the query as a time, or returns {@code null} if it cannot be one.
     *
     * <p>Accepts digits (of any script), ':' or a localized hours marker as a separator ("10h30"), and a day period
     * ("am", "pm", or a localized marker) that may be partially typed ("p"). Spaces and dots are ignored.</p>
     *
     * <p>Digits are normalized to ASCII, and matching is case-insensitive according to the locale.</p>
     */
    @Nullable
    static AlarmTimeQuery parse(@NonNull String query, @NonNull TimeWords words) {
        final String text = FormattedTextUtils.normalizeWord(query, words.locale());

        final StringBuilder time = new StringBuilder();
        final StringBuilder marker = new StringBuilder();

        for (int i = 0; i < text.length();) {
            final int c = text.codePointAt(i);
            final int charCount = Character.charCount(c);

            if (!TextUtils.isEmpty(marker)) {
                if (Character.isDigit(c) || c == ':') {
                    return null;
                }

                marker.appendCodePoint(c);
                i += charCount;
            } else if (Character.isDigit(c)) {
                time.append((char) ('0' + Character.digit(c, 10)));
                i += charCount;
            } else if (c == ':') {
                if (time.indexOf(":") >= 0) {
                    return null;
                }

                time.append(':');
                i += charCount;
            } else {
                final int hoursLength = matchingMarkerLength(text, i, words.hours());

                if (hoursLength > 0
                    && !TextUtils.isEmpty(time)
                    && time.indexOf(":") < 0
                    && Character.isDigit(time.charAt(time.length() - 1))) {

                    time.append(':');
                    i += hoursLength;
                } else {
                    marker.appendCodePoint(c);
                    i += charCount;
                }
            }
        }

        DayPeriod period = DayPeriod.ANY;

        if (!TextUtils.isEmpty(marker)) {
            final String typed = marker.toString();

            final boolean isAm = isMarkerPrefix(typed, words.am());
            final boolean isPm = isMarkerPrefix(typed, words.pm());

            if (!isAm && !isPm) {
                return null;
            }

            if (isAm != isPm) {
                period = isAm ? DayPeriod.AM : DayPeriod.PM;
            }
        }

        if (TextUtils.isEmpty(time) && period == DayPeriod.ANY) {
            return null;
        }

        return new AlarmTimeQuery(time.toString(), period);
    }

    /**
     * Returns the length of the longest candidate matching the text at the given offset, or {@code 0} if none matches.
     */
    private static int matchingMarkerLength(@NonNull String text, int offset, @NonNull List<String> candidates) {
        int length = 0;

        for (String candidate : candidates) {
            if (candidate.length() > length && text.startsWith(candidate, offset)) {
                length = candidate.length();
            }
        }

        return length;
    }

    /**
     * Checks whether {@code typed} is a prefix of any candidate.
     *
     * <p>Both {@code typed} and the candidates must already be normalized, with spaces and dots removed and case
     * converted according to the locale.</p>
     */
    private static boolean isMarkerPrefix(@NonNull String typed, @NonNull List<String> candidates) {
        for (String candidate : candidates) {
            if (candidate.startsWith(typed)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether the alarm time, as displayed, begins with the query: "10", "10:3", "10h30" and "1030" all match 10:30,
     * and "pm" matches every alarm from 12:00 to 23:59. Minutes alone never match, so "10" does not match 22:10.
     */
    boolean matchesTime(int hourOfDay, int minutes, boolean is24HourMode) {
        final boolean isPm = hourOfDay >= 12;

        if ((period() == DayPeriod.AM && isPm) || (period() == DayPeriod.PM && !isPm)) {
            return false;
        }

        final String timeQuery = time();

        if (TextUtils.isEmpty(timeQuery)) {
            return true;
        }

        // Digits alone are compared with the displayed hour. A day period typed by the user implies a 12-hour reading,
        // whatever the display mode ("10 pm" is 22:xx).
        int hour = hourOfDay;
        if (!is24HourMode || period() != DayPeriod.ANY) {
            hour = hour % 12 == 0 ? 12 : hour % 12;
        }

        final String h = String.valueOf(hour);
        final String hh = hour < 10 ? "0" + hour : h;
        final String mm = minutes < 10 ? "0" + minutes : String.valueOf(minutes);

        if (timeQuery.indexOf(':') >= 0) {
            return (hh + ":" + mm).startsWith(timeQuery) || (h + ":" + mm).startsWith(timeQuery);
        }

        // Digits only: "1030", "930".
        return (hh + mm).startsWith(timeQuery) || (h + mm).startsWith(timeQuery);
    }

}
