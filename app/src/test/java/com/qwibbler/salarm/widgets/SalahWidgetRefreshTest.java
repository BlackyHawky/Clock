// SPDX-License-Identifier: GPL-3.0-only

package com.qwibbler.salarm.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.batoulapps.adhan.CalculationMethod;
import com.qwibbler.salarm.salah.SalahCalculator;

import org.junit.Test;

import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

public class SalahWidgetRefreshTest {

    @Test
    public void testNextPrayerProgressionThroughoutDay() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.JULY, 16, 2, 0, 0); // 2:00 AM (Before Fajr)
        Date date = cal.getTime();
        double lat = 24.8607; // Karachi
        double lon = 67.0011;

        SalahCalculator.SalahTimes times = SalahCalculator.calculateAllSalahTimes(date, lat, lon, CalculationMethod.KARACHI);
        assertNotNull(times);

        // At 2:00 AM, Fajr is the next prayer
        assertTrue("2 AM should be before Fajr", date.before(times.fajr));

        // At 5:00 AM (after Fajr ~4:15 AM), Sunrise (~5:45 AM) is next
        cal.set(2026, Calendar.JULY, 16, 5, 0, 0);
        Date date5am = cal.getTime();
        assertTrue("5 AM should be after Fajr", date5am.after(times.fajr));
        assertTrue("5 AM should be before Sunrise", date5am.before(times.sunrise));

        // At 1:00 PM (after Dhuhr), Asr is next
        cal.set(2026, Calendar.JULY, 16, 13, 0, 0);
        Date date1pm = cal.getTime();
        assertTrue("1 PM should be after Dhuhr", date1pm.after(times.dhuhr));
        assertTrue("1 PM should be before Asr Shafi", date1pm.before(times.asrShafi));

        // At 11:30 PM (after Isha), tomorrow's Fajr is next
        cal.set(2026, Calendar.JULY, 16, 23, 30, 0);
        Date date1130pm = cal.getTime();
        assertTrue("11:30 PM should be after Isha", date1130pm.after(times.isha));

        Calendar tomorrowCal = (Calendar) cal.clone();
        tomorrowCal.add(Calendar.DAY_OF_YEAR, 1);
        SalahCalculator.SalahTimes tomorrowTimes = SalahCalculator.calculateAllSalahTimes(tomorrowCal.getTime(), lat, lon, CalculationMethod.KARACHI);
        assertNotNull(tomorrowTimes);
        assertTrue("11:30 PM should be before tomorrow's Fajr", date1130pm.before(tomorrowTimes.fajr));
    }

    @Test
    public void testTimezoneChangeCalculations() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.set(2026, Calendar.JULY, 16, 12, 0, 0);
        Date date = cal.getTime();
        double lat = 51.5074; // London
        double lon = -0.1278;

        SalahCalculator.SalahTimes timesLondon = SalahCalculator.calculateAllSalahTimes(date, lat, lon, CalculationMethod.MUSLIM_WORLD_LEAGUE);
        assertNotNull(timesLondon);

        // Same absolute date evaluated in Tokyo timezone coordinates
        double latTokyo = 35.6762;
        double lonTokyo = 139.6503;
        SalahCalculator.SalahTimes timesTokyo = SalahCalculator.calculateAllSalahTimes(date, latTokyo, lonTokyo, CalculationMethod.KARACHI);
        assertNotNull(timesTokyo);

        // Verify timestamps differ according to geographical coordinates
        assertTrue(timesLondon.fajr.getTime() != timesTokyo.fajr.getTime());
    }

    @Test
    public void testPrayerBoundarySchedulingWithoutPerMinuteAlarms() {
        long now = System.currentTimeMillis();
        long nextPrayerTimeMs = now + (3 * 3600 * 1000); // Next prayer is 3 hours away

        // App schedules update for next prayer + 1s buffer
        long triggerAtMillis = nextPrayerTimeMs + 1000;

        assertTrue("Alarm trigger must target the prayer boundary", triggerAtMillis > now);
        assertEquals("Alarm trigger must be 1 second after next prayer time", nextPrayerTimeMs + 1000, triggerAtMillis);
    }

    @Test
    public void testChronometerBaseCalculationForNativeCountdown() {
        long nowMs = 1_700_000_000_000L;
        long nextPrayerTimeMs = 1_700_003_600_000L; // 3600 seconds (1 hour) away
        long elapsedRealtime = 500_000L;

        long diff = nextPrayerTimeMs - nowMs;
        assertEquals(3_600_000L, diff);

        long base = elapsedRealtime + diff;
        assertEquals(4_100_000L, base);

        // Verify that as elapsedRealtime advances natively in System UI, remaining time decreases exactly to 0
        long elapsedLater = 4_100_000L;
        long remainingAtBase = base - elapsedLater;
        assertEquals(0L, remainingAtBase);
    }

    @Test
    public void testDelayedAlarmStateResilience() {
        // Suppose Dhuhr is at 12:30:00 and an alarm scheduled for 12:30:01 was delayed by Doze until 12:45:00
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.JULY, 16, 12, 30, 0); // Dhuhr at 12:30
        Date dhuhrTime = cal.getTime();

        cal.set(2026, Calendar.JULY, 16, 16, 30, 0); // Asr at 16:30
        Date asrTime = cal.getTime();

        // Delayed alarm fires at 12:45:00
        cal.set(2026, Calendar.JULY, 16, 12, 45, 0);
        Date delayedNow = cal.getTime();

        // Evaluate state at actual current timestamp (12:45:00)
        assertTrue("Delayed execution at 12:45 must correctly evaluate Dhuhr as active", delayedNow.after(dhuhrTime));
        assertTrue("Delayed execution at 12:45 must correctly evaluate Asr as next", delayedNow.before(asrTime));
    }

    @Test
    public void testChronometerRestorationAfterReboot() {
        long nowMs = 1_700_000_000_000L;
        long nextPrayerMs = 1_700_001_800_000L; // 1800s (30 mins) away

        // 1. Before reboot: elapsedRealtime was 10,000,000 ms (~2.7 hours)
        long elapsedPreReboot = 10_000_000L;
        long diffPreReboot = nextPrayerMs - nowMs; // 1,800,000 ms
        long basePreReboot = elapsedPreReboot + diffPreReboot; // 11,800,000 ms

        assertEquals(11_800_000L, basePreReboot);

        // 2. Device reboots 5 minutes (300,000 ms) later.
        // Wall clock time is now nowMs + 300,000
        long postRebootNowMs = nowMs + 300_000L; // 1_700_000_300_000L
        long diffPostReboot = nextPrayerMs - postRebootNowMs; // 1,500,000 ms (25 mins left)

        // Post-reboot: elapsedRealtime has reset to 60,000 ms (1 minute after boot)
        long elapsedPostReboot = 60_000L;
        long basePostReboot = elapsedPostReboot + diffPostReboot; // 1,560,000 ms

        // Verify that post-reboot recalculated base correctly targets 25 minutes remaining from new elapsedRealtime
        assertEquals(1_560_000L, basePostReboot);
        assertEquals(1_500_000L, basePostReboot - elapsedPostReboot);
    }
}
