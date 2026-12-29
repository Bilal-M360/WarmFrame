package com.noslop.nightfilter;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/**
 * Real app icons, the same way banking apps do it: each icon is a separate launcher entry
 * (activity-alias) and the app switches which one is enabled. Android only allows icons
 * that are built into the app, and only you can place the icon on your home screen.
 */
final class AppIcons {
    static final String[] NAMES = {"Amber", "Red", "Mono", "Ember", "Midnight", "Rose", "Gold", "Paper"};
    static final int[] RES = {
            R.mipmap.ic_launcher, R.mipmap.ic_launcher_red, R.mipmap.ic_launcher_mono,
            R.mipmap.ic_launcher_ember, R.mipmap.ic_launcher_midnight, R.mipmap.ic_launcher_rose,
            R.mipmap.ic_launcher_gold, R.mipmap.ic_launcher_paper};
    private static final String[] ALIASES = {"IconAmber", "IconRed", "IconMono", "IconEmber",
            "IconMidnight", "IconRose", "IconGold", "IconPaper"};
    /** Mono (white moon on black) is the default icon. */
    static final int DEFAULT_ICON = 2;

    private AppIcons() {}

    private static ComponentName alias(Context c, int i) {
        return new ComponentName(c.getPackageName(), c.getPackageName() + "." + ALIASES[i]);
    }

    /** Which icon is currently in use. */
    static int current(Context c) {
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < ALIASES.length; i++) {
            if (pm.getComponentEnabledSetting(alias(c, i)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return i;
            }
        }
        return DEFAULT_ICON; // the manifest default
    }

    /** Switches the real app icon. */
    static void set(Context c, int index) {
        PackageManager pm = c.getPackageManager();
        // Enable the new one first so the app always has a launcher entry.
        pm.setComponentEnabledSetting(alias(c, index),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (int i = 0; i < ALIASES.length; i++) {
            if (i == index) continue;
            pm.setComponentEnabledSetting(alias(c, i),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }
}
