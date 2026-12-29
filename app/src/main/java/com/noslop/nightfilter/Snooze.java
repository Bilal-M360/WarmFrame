package com.noslop.nightfilter;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** Turns the filter off for a while, then back on automatically. */
final class Snooze {
    private Snooze() {}

    private static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 11,
                new Intent(c, ScheduleReceiver.class).setAction(Schedule.ACTION_SNOOZE_END),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static boolean isSnoozed(Context c) {
        return Prefs.snoozeUntil(c) > System.currentTimeMillis();
    }

    static void start(Context c, int minutes) {
        long until = System.currentTimeMillis() + minutes * 60_000L;
        Prefs.setSnoozeUntil(c, until);
        Prefs.setOn(c, false);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am != null) Schedule.setAlarm(am, until, pi(c));
    }

    /** Ends the snooze early and turns the filter back on. */
    static void resume(Context c) {
        clear(c);
        if (FilterService.canFilter(c)) {
            Prefs.setOn(c, true);
            FilterService.start(c, null);
        }
    }

    /** Called when the snooze time is up. */
    static void onTimeUp(Context c) {
        if (Prefs.snoozeUntil(c) == 0) return; // cancelled in the meantime
        resume(c);
    }

    /** Forgets any snooze (e.g. when you turn the filter on or off yourself). */
    static void clear(Context c) {
        if (Prefs.snoozeUntil(c) == 0) return;
        Prefs.setSnoozeUntil(c, 0);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am != null) am.cancel(pi(c));
    }
}
