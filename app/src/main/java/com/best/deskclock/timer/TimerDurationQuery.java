// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.utils.FormattedTextUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A search query read as a timer duration, used to filter the timers by their length.
 *
 * <p>Built by {@link #parse(String, UnitWords)}, which accepts three forms:</p>
 *
 * <ul>
 *     <li>a number alone ("12", "90"): the beginning of the digits of the duration written without separators,
 *     where 1 h 20 min is "12000" and 12 min 45 s is "1245" ("12" matches both), or a number of minutes
 *     ("90" also matches 1 h 30);</li>
 *     <li>numbers with units ("10m", "1h30", "2m30s"): the units not given are free, so "10m" matches 10:00 to 10:59;</li>
 *     <li>the clock forms "m:ss" and "h:mm:ss" ("10:30", "1:30:00"), where a trailing colon ("10:") closes the
 *     last field. Digits typed without separators ("120") are also read as a clock: 1 min 20 s or 1 h 20 min.</li>
 * </ul>
 *
 * <p>A single digit that ends the query after a unit or a colon may also start a longer number: "1h3" matches
 * 1 h 03 and 1 h 30 to 1 h 39.</p>
 *
 * @param ranges       the half-open ranges of durations that match the query
 * @param digitsPrefix the digits typed, to compare with the beginning of the digits of a duration, or {@code null}
 *                     if the query is not a number alone
 */
record TimerDurationQuery(@NonNull List<Range> ranges, @Nullable String digitsPrefix) {

    private static final int MAX_DIGITS = 7;

    /**
     * A half-open range of durations, in milliseconds.
     */
    record Range(long startMillis, long endMillis) {
        boolean contains(long millis) {
            return millis >= startMillis && millis < endMillis;
        }
    }

    /**
     * The words designating each unit in the current language, normalized (lower case, no spaces or dots).
     */
    record UnitWords(@NonNull Locale locale, @NonNull List<String> hours, @NonNull List<String> minutes, @NonNull List<String> seconds) {

        /**
         * Builds the words from the localized strings: the name and the abbreviation of each unit. The Latin
         * abbreviations ("h", "hr", "m", "min", "s", "sec") are always accepted, whatever the language.
         */
        static UnitWords of(@NonNull Locale locale, @NonNull String hoursName, @NonNull String hoursAbbreviation,
                            @NonNull String minutesName, @NonNull String minutesAbbreviation,
                            @NonNull String secondsName, @NonNull String secondsAbbreviation) {

            return new UnitWords(locale,
                words(locale, hoursName, hoursAbbreviation, "h", "hr"),
                words(locale, minutesName, minutesAbbreviation, "m", "min"),
                words(locale, secondsName, secondsAbbreviation, "s", "sec")
            );
        }

        /**
         * The localized words designating each duration unit, normalized for matching.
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
     * One part of the query: "1h" gives (1, HOUR). {@code mayBePrefix} is true for a single digit that ends the query
     * with no unit after it, as it may be the first digit of a longer number.
     */
    private record Part(long value, @NonNull Unit unit, boolean mayBePrefix, boolean bare) {
    }

    /**
     * Reads the query as a duration, or returns {@code null} if it cannot be one.
     *
     * <p>Accepts digits (of any script), localized unit names and abbreviations, and the clock forms "m:ss" and
     * "h:mm:ss". Latin abbreviations ("h", "hr", "m", "min", "s", "sec") are always accepted. Digits typed without
     * separators ("120") are also read as a clock: 1 min 20 s or 1 h 20 min. A number without a unit is in minutes,
     * or in hours when it is the first number displayed for a timer of one hour or more.</p>
     *
     * <p>Matching is case-insensitive according to the locale. Unicode letters and combining marks are supported.
     * Spaces are ignored, and dots are allowed in unit abbreviations ("min.").</p>
     */
    @Nullable
    static TimerDurationQuery parse(@NonNull String query, @NonNull UnitWords words) {
        final String normalized = Normalizer.normalize(
            Normalizer.normalize(query, Normalizer.Form.NFC).toLowerCase(words.locale()),
            Normalizer.Form.NFC
        );

        final StringBuilder sb = new StringBuilder(normalized.length());
        boolean afterLetter = false;

        for (int i = 0; i < normalized.length();) {
            final int c = normalized.codePointAt(i);
            i += Character.charCount(c);

            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                continue;
            }

            if (Character.isDigit(c)) {
                sb.append((char) ('0' + Character.digit(c, 10)));
                afterLetter = false;
            } else if (c == ':') {
                sb.append(':');
                afterLetter = false;
            } else if (isWordChar(c)) {
                sb.appendCodePoint(c);
                afterLetter = true;
            } else if (c == '.') {
                if (!afterLetter) {
                    return null;
                }
            } else {
                return null;
            }
        }

        final String text = sb.toString();

        if (TextUtils.isEmpty(text)) {
            return null;
        }

        final List<Part> parts = text.indexOf(':') >= 0 ? parseClock(text) : parseUnits(text, words);

        return parts != null ? fromParts(parts) : null;
    }

    /**
     * "1h30m", "10", "90s", "2m30": numbers followed by a unit, the last one possibly without.
     */
    @Nullable
    private static List<Part> parseUnits(@NonNull String text, @NonNull UnitWords words) {
        final List<Part> parts = new ArrayList<>();
        final int length = text.length();
        Unit previous = null;
        int i = 0;

        while (i < length) {
            final int numberStart = i;
            while (i < length && Character.isDigit(text.charAt(i))) {
                i++;
            }

            final int digits = i - numberStart;
            if (digits == 0 || digits > MAX_DIGITS) {
                return null;
            }

            final long value = Long.parseLong(text.substring(numberStart, i));

            final int unitStart = i;
            while (i < length && !Character.isDigit(text.charAt(i))) {
                i++;
            }

            // A number without unit can only end the query: it is minutes, or the unit below the previous one.
            final String unitText = text.substring(unitStart, i);
            final boolean bare = TextUtils.isEmpty(unitText);
            final Unit unit = bare ? (previous == null ? Unit.MINUTE : previous.finer()) : unitOf(unitText, words);

            // Units must go from the largest to the smallest, each at most once.
            if (unit == null || (previous != null && unit.ordinal() <= previous.ordinal())) {
                return null;
            }

            parts.add(new Part(value, unit, bare && digits == 1, bare));
            previous = unit;
        }

        return parts;
    }

    /**
     * "10:30" is 10 min 30 s, "1:30:00" is 1 h 30, and a trailing colon ("10:") closes the last field.
     */
    @Nullable
    private static List<Part> parseClock(@NonNull String text) {
        final boolean trailingColon = text.endsWith(":");
        final String[] fields = (trailingColon ? text.substring(0, text.length() - 1) : text).split(":", -1);

        final Unit[] layout = switch (fields.length + (trailingColon ? 1 : 0)) {
            case 2 -> new Unit[]{Unit.MINUTE, Unit.SECOND};
            case 3 -> new Unit[]{Unit.HOUR, Unit.MINUTE, Unit.SECOND};
            default -> null;
        };

        if (layout == null) {
            return null;
        }

        final List<Part> parts = new ArrayList<>(fields.length);

        for (int i = 0; i < fields.length; i++) {
            final String field = fields[i];

            if (TextUtils.isEmpty(field) || field.length() > MAX_DIGITS || !isAllDigits(field)) {
                return null;
            }

            final long value = Long.parseLong(field);

            // After the first field, values are minutes or seconds: "10:75" cannot be a duration.
            if (i > 0 && value >= 60) {
                return null;
            }

            final boolean last = i == fields.length - 1;
            parts.add(new Part(value, layout[i], last && !trailingColon && field.length() == 1, false));
        }

        return parts;
    }

    @Nullable
    private static TimerDurationQuery fromParts(@NonNull List<Part> parts) {
        if (parts.isEmpty()) {
            return null;
        }

        final Part last = parts.get(parts.size() - 1);
        final boolean leading = parts.size() == 1;

        if (leading && last.bare()) {
            // A number alone has two readings: the beginning of the digits of the duration written without separators
            // ("1" for 1 s, 10 min, 1 h, 100 h; "12" for 12 min 45 s and 1 h 20), and a number of minutes ("90" for 1 h 30).
            final long start = last.value() * Unit.MINUTE.millis;
            final Range minutes = new Range(start, start + Unit.MINUTE.millis);

            return new TimerDurationQuery(Collections.singletonList(minutes), String.valueOf(last.value()));
        }

        long base = 0;
        for (int i = 0; i < parts.size() - 1; i++) {
            base += parts.get(i).value() * parts.get(i).unit().millis;
        }

        final List<Range> ranges = new ArrayList<>(2);
        addRanges(ranges, base, last.value(), last.unit(), last.mayBePrefix(), leading);

        return new TimerDurationQuery(ranges, null);
    }

    /**
     * Adds the range of the exact value and, for a single digit, the range of the numbers it may start: "1" is also 10
     * to 19. Only the leading part may exceed 59 ("6" is also 60 to 69 minutes); after a larger unit, "1h7" cannot
     * mean 70 minutes.
     */
    private static void addRanges(@NonNull List<Range> ranges, long base, long value, @NonNull Unit unit, boolean mayBePrefix,
                                  boolean leading) {

        final long unitMillis = unit.millis;
        final long exactStart = base + value * unitMillis;
        ranges.add(new Range(exactStart, exactStart + unitMillis));

        if (mayBePrefix) {
            final long tens = value * 10;

            if (leading || tens < 60) {
                final long start = base + tens * unitMillis;
                ranges.add(new Range(start, start + 10 * unitMillis));
            }
        }
    }

    /**
     * Finds the unit designated by the text. An exact word wins; otherwise the text must be the beginning of the words
     * of one unit only, so that "10mi" works while typing and an ambiguous beginning is rejected.
     */
    @Nullable
    private static Unit unitOf(@NonNull String text, @NonNull UnitWords words) {
        final Unit[] units = Unit.values(); // HOUR, MINUTE, SECOND: same order as the lists below
        final List<List<String>> wordsByUnit = Arrays.asList(words.hours(), words.minutes(), words.seconds());

        Unit exact = null;
        int exactCount = 0;
        Unit prefix = null;
        int prefixCount = 0;

        for (int i = 0; i < units.length; i++) {
            final List<String> unitWords = wordsByUnit.get(i);

            if (unitWords.contains(text)) {
                exact = units[i];
                exactCount++;
            }

            for (String word : unitWords) {
                if (word.startsWith(text)) {
                    prefix = units[i];
                    prefixCount++;
                    break;
                }
            }
        }

        if (exactCount == 1) {
            return exact;
        }

        return prefixCount == 1 ? prefix : null;
    }

    /**
     * Letters and combining marks used in many writing systems.
     */
    private static boolean isWordChar(int c) {
        if (Character.isLetter(c)) {
            return true;
        }

        final int type = Character.getType(c);

        return type == Character.NON_SPACING_MARK
            || type == Character.COMBINING_SPACING_MARK
            || type == Character.ENCLOSING_MARK;
    }

    private static boolean isAllDigits(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }

        return true;
    }

    boolean matches(long lengthMillis) {
        for (Range range : ranges) {
            if (range.contains(lengthMillis)) {
                return true;
            }
        }

        return digitsPrefix != null && clockDigits(lengthMillis).startsWith(digitsPrefix);
    }

    /**
     * The digits of a duration written without separators: the first number as it is, then the next ones on two digits.
     * 1 h 20 min is "12000", 1 min 20 s is "120", 12 min 45 s is "1245" and 12 s is "12".
     */
    @NonNull
    private static String clockDigits(long lengthMillis) {
        final long hours = lengthMillis / Unit.HOUR.millis;
        final long minutes = (lengthMillis / Unit.MINUTE.millis) % 60;
        final long seconds = (lengthMillis / Unit.SECOND.millis) % 60;

        final StringBuilder sb = new StringBuilder(8);

        if (hours > 0) {
            sb.append(hours);
            appendTwoDigits(sb, minutes);
            appendTwoDigits(sb, seconds);
        } else if (minutes > 0) {
            sb.append(minutes);
            appendTwoDigits(sb, seconds);
        } else {
            sb.append(seconds);
        }

        return sb.toString();
    }

    private static void appendTwoDigits(@NonNull StringBuilder sb, long value) {
        if (value < 10) {
            sb.append('0');
        }

        sb.append(value);
    }

    private enum Unit {
        HOUR(3_600_000L),
        MINUTE(60_000L),
        SECOND(1_000L);

        private final long millis;

        Unit(long millis) {
            this.millis = millis;
        }

        /**
         * The next smaller unit, or null for seconds.
         */
        @Nullable
        Unit finer() {
            final Unit[] units = values();
            return ordinal() + 1 < units.length ? units[ordinal() + 1] : null;
        }
    }

}
