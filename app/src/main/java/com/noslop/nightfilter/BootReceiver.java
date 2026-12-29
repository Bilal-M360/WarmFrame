package com.noslop.nightfilter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores the notification, filter and schedule after a restart, update or clock/time-zone change. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            Schedule.update(c, true);
            FilterService.ensure(c);
        } else if (Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            Schedule.update(c, false);
        }
    }
}
