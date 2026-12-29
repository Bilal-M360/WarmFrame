package com.noslop.nightfilter;

import android.app.Application;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Saves the details of any crash so the app can show them next time it opens. */
public class WarmFrameApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                error.printStackTrace(new PrintWriter(sw));
                String info = "WarmFrame " + versionName() + " \u00b7 Android " + android.os.Build.VERSION.RELEASE
                        + " \u00b7 " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n\n" + sw;
                // commit() (not apply()) so it's written before the app closes
                Prefs.get(this).edit().putString("last_crash", info).commit();
            } catch (Throwable ignored) {
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }
}
