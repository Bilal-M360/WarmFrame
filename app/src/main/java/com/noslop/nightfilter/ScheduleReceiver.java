package com.noslop.nightfilter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fired by the alarms: scheduled on/off changes and the end of a snooze. */
public class ScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Schedule.ACTION_APPLY.equals(a)) {
            Schedule.update(c, true);
        } else if (Schedule.ACTION_SNOOZE_END.equals(a)) {
            Snooze.onTimeUp(c);
        }
    }
}
