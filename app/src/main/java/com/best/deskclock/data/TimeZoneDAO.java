// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static android.text.format.DateUtils.HOUR_IN_MILLIS;
import static android.text.format.DateUtils.MINUTE_IN_MILLIS;

import android.content.Context;
import android.icu.text.TimeZoneNames;

import androidx.annotation.NonNull;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.utils.Utils;

import java.util.Arrays;
import java.util.Locale;
import java.util.TimeZone;

final class TimeZoneDAO {

    /**
     * These descriptors have a natural order from the furthest behind of GMT to the furthest ahead GMT.
     */
    record TimeZoneDescriptor(int offset, @NonNull String timeZoneId, @NonNull String timeZoneName)
        implements Comparable<TimeZoneDescriptor> {

        @NonNull
        public static TimeZoneDescriptor create(@NonNull String id, long currentTime, boolean isFlagEnabled, @NonNull Context context,
                                                @NonNull TimeZoneNames tzNames) {

            final TimeZone tz = TimeZone.getTimeZone(id);
            final int currentOffset = tz.getOffset(currentTime);

            final char sign = currentOffset < 0 ? '-' : '+';
            final int absoluteGMTOffset = Math.abs(currentOffset);
            final long hour = absoluteGMTOffset / HOUR_IN_MILLIS;
            final long minute = (absoluteGMTOffset / MINUTE_IN_MILLIS) % 60;

            final String locationName;

            // Edge case: UTC-12 covers only Baker Island and Howland Island.
            // Since they are uninhabited, the IANA database does not provide a specific
            // geographic identifier (like "Pacific/Baker") and strictly uses the generic "Etc/GMT+12".
            // We manually map it to a translatable string to avoid displaying the confusing
            // fallback name "GMT-12:00 GMT+12".
            switch (id) {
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
                    String name = tzNames.getExemplarLocationName(id);

                    if (name == null) {
                        final int lastSlashIndex = id.lastIndexOf('/');

                        if (lastSlashIndex >= 0 && lastSlashIndex < id.length() - 1) {
                            name = id.substring(lastSlashIndex + 1).replace('_', ' ');
                        } else {
                            // Last resort
                            name = id;
                        }
                    }

                    locationName = name;
                }
            }

            final String flagPrefix = isFlagEnabled ? Utils.getCountryFlag(id) + " " : "";

            final StringBuilder name = new StringBuilder(48);

            name.append("(UTC")
                .append(sign)
                .append(hour)
                .append(':');

            if (minute < 10) {
                name.append('0');
            }

            name.append(minute)
                .append(") ")
                .append(flagPrefix)
                .append(locationName);

            return new TimeZoneDescriptor(currentOffset, id, name.toString());
        }

        @Override
        public int compareTo(@NonNull TimeZoneDescriptor other) {
            return Integer.compare(this.offset, other.offset);
        }
    }

    /**
     * @param currentTime timezone offsets created relative to this time
     * @return a description of the time zones available for selection
     */
    @NonNull
    static TimeZones getTimeZones(long currentTime, boolean isFlagEnabled) {
        final Context localizedContext = DeskClockApplication.getLocalizedContext();
        final Locale locale = Utils.getLocaleFromContext(localizedContext);
        final TimeZoneNames tzNames = TimeZoneNames.getInstance(locale);

        final String[] timeZoneIds = localizedContext.getResources().getStringArray(R.array.timezone_values);

        // Create TimeZoneDescriptors for each TimeZone so they can be sorted.
        final TimeZoneDescriptor[] descriptors = new TimeZoneDescriptor[timeZoneIds.length];

        for (int i = 0; i < timeZoneIds.length; i++) {
            // Pass only the ID; the name will be generated automatically.
            descriptors[i] = TimeZoneDescriptor.create(timeZoneIds[i], currentTime, isFlagEnabled, localizedContext, tzNames);
        }

        Arrays.sort(descriptors);

        // Transfer the TimeZoneDescriptors into parallel arrays for easy consumption by the caller.
        final CharSequence[] tzIds = new CharSequence[descriptors.length];
        final CharSequence[] tzDisplayNames = new CharSequence[descriptors.length];
        final int[] tzOffsets = new int[descriptors.length];

        for (int i = 0; i < descriptors.length; i++) {
            final TimeZoneDescriptor descriptor = descriptors[i];
            tzIds[i] = descriptor.timeZoneId();
            tzDisplayNames[i] = descriptor.timeZoneName();
            tzOffsets[i] = descriptor.offset();
        }

        return new TimeZones(tzIds, tzDisplayNames, tzOffsets);
    }

}
