package com.noslop.nightfilter;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Automatic schedule: off, sunset-to-sunrise (from a typed-in location; no GPS, no internet),
 * or fixed times. Also handles the snooze timer.
 */
final class Schedule {
    static final String ACTION_APPLY = "com.noslop.nightfilter.SCHEDULE_APPLY";
    static final String ACTION_SNOOZE_END = "com.noslop.nightfilter.SNOOZE_END";

    static final int MODE_OFF = 0, MODE_SUN = 1, MODE_FIXED = 2;
    private static final long SIX_HOURS = 6L * 60 * 60 * 1000;

    private Schedule() {}

    // ---------------- Sun maths ----------------

    /** Returns {sunriseMillis, sunsetMillis} for that calendar date, or null in polar day/night. */
    static long[] sunTimes(double lat, double lon, LocalDate date) {
        long noonUtc = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
        double n = Math.round(noonUtc / 86400000.0 + 2440587.5 - 2451545.0);
        double jStar = n - lon / 360.0;
        double m = mod(357.5291 + 0.98560028 * jStar, 360);
        double mr = Math.toRadians(m);
        double c = 1.9148 * Math.sin(mr) + 0.02 * Math.sin(2 * mr) + 0.0003 * Math.sin(3 * mr);
        double lr = Math.toRadians(mod(m + c + 180 + 102.9372, 360));
        double jTransit = 2451545.0 + jStar + 0.0053 * Math.sin(mr) - 0.0069 * Math.sin(2 * lr);
        double sinDec = Math.sin(lr) * Math.sin(Math.toRadians(23.4397));
        double cosDec = Math.cos(Math.asin(sinDec));
        double latR = Math.toRadians(lat);
        double cosW = (Math.sin(Math.toRadians(-0.833)) - Math.sin(latR) * sinDec) / (Math.cos(latR) * cosDec);
        if (cosW > 1 || cosW < -1) return null;
        double w = Math.toDegrees(Math.acos(cosW));
        return new long[]{jdToMillis(jTransit - w / 360), jdToMillis(jTransit + w / 360)};
    }

    static long[] today(Context c) {
        if (!Prefs.hasLocation(c)) return null;
        return sunTimes(Prefs.lat(c), Prefs.lon(c), LocalDate.now(ZoneId.systemDefault()));
    }

    // ---------------- Schedule ----------------

    private static PendingIntent schedulePi(Context c) {
        return PendingIntent.getBroadcast(c, 10,
                new Intent(c, ScheduleReceiver.class).setAction(ACTION_APPLY),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * Sets the alarm for the next on/off change. If applyState is true, also switches the
     * filter to match right now (used when the schedule changes, after a reboot, and when the
     * alarm fires). Tapping on/off yourself holds until the next scheduled change.
     */
    static void update(Context c, boolean applyState) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = schedulePi(c);
        am.cancel(pi);

        int mode = Prefs.scheduleMode(c);
        long now = System.currentTimeMillis();
        boolean night;
        long next;

        if (mode == MODE_SUN) {
            if (!Prefs.hasLocation(c)) return;
            double lat = Prefs.lat(c), lon = Prefs.lon(c);
            LocalDate today = LocalDate.now(ZoneId.systemDefault());
            long[] t = sunTimes(lat, lon, today);
            if (t == null) { // midnight sun / polar night: check again later
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + SIX_HOURS, pi);
                return;
            }
            if (now < t[0]) {
                night = true;
                next = t[0];
            } else if (now < t[1]) {
                night = false;
                next = t[1];
            } else {
                night = true;
                long[] tm = sunTimes(lat, lon, today.plusDays(1));
                next = tm != null ? tm[0] : now + SIX_HOURS;
            }
        } else if (mode == MODE_FIXED) {
            int onMin = Prefs.fixedOn(c), offMin = Prefs.fixedOff(c);
            if (onMin == offMin) return;
            LocalTime on = LocalTime.of(onMin / 60, onMin % 60);
            LocalTime off = LocalTime.of(offMin / 60, offMin % 60);
            ZonedDateTime z = ZonedDateTime.now(ZoneId.systemDefault());
            LocalTime t = z.toLocalTime();
            night = on.isBefore(off)
                    ? (!t.isBefore(on) && t.isBefore(off))
                    : (!t.isBefore(on) || t.isBefore(off));
            next = Math.min(nextOccurrence(z, on), nextOccurrence(z, off));
        } else {
            return;
        }

        if (applyState && night != Prefs.isOn(c)) {
            Snooze.clear(c);
            if (!night) {
                Prefs.setOn(c, false); // a running service reacts to this by itself
            } else if (FilterService.canFilter(c)) {
                Prefs.setOn(c, true);
                FilterService.start(c, null);
            }
        }

        setAlarm(am, next + 1000, pi); // land safely after the boundary
    }

    private static long nextOccurrence(ZonedDateTime now, LocalTime time) {
        ZonedDateTime candidate = now.with(time).withSecond(0).withNano(0);
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1);
        return candidate.toInstant().toEpochMilli();
    }

    static void setAlarm(AlarmManager am, long when, PendingIntent pi) {
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi); // may run a few minutes late
        }
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }

    private static long jdToMillis(double jd) {
        return (long) ((jd - 2440587.5) * 86400000L);
    }
}
