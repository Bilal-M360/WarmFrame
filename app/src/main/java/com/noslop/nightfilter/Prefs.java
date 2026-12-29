package com.noslop.nightfilter;

import android.content.Context;
import android.content.SharedPreferences;

/** All settings live here. Stored privately on the phone; nothing leaves the device. */
final class Prefs {
    static final String KEY_ON = "on";
    static final String KEY_TEMP = "temp";
    static final String KEY_INTENSITY = "intensity";
    static final String KEY_DIM = "dim";

    /** Kelvin range for the slider. Anything below TEMP_MIN means "pure red". */
    static final int TEMP_MAX = 4500;
    static final int TEMP_MIN = 1000;
    static final int TEMP_RED = 900;

    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean isOn(Context c) { return get(c).getBoolean(KEY_ON, false); }
    static void setOn(Context c, boolean v) { get(c).edit().putBoolean(KEY_ON, v).apply(); }

    /** Colour temperature in Kelvin (900 = pure red). */
    static int temperature(Context c) { return get(c).getInt(KEY_TEMP, 1800); }
    static void setTemperature(Context c, int k) {
        get(c).edit().putInt(KEY_TEMP, clamp(k, TEMP_RED, TEMP_MAX)).apply();
    }

    /** Colour intensity 0-100 %. */
    static int intensity(Context c) { return get(c).getInt(KEY_INTENSITY, 60); }
    static void setIntensity(Context c, int v) {
        get(c).edit().putInt(KEY_INTENSITY, clamp(v, 0, 100)).apply();
    }

    /** Screen dim 0-100 % (separate from the phone's own brightness). */
    static int dim(Context c) { return get(c).getInt(KEY_DIM, 20); }
    static void setDim(Context c, int v) {
        get(c).edit().putInt(KEY_DIM, clamp(v, 0, 100)).apply();
    }

    static void setAll(Context c, int temp, int intensity, int dim) {
        get(c).edit()
                .putInt(KEY_TEMP, clamp(temp, TEMP_RED, TEMP_MAX))
                .putInt(KEY_INTENSITY, clamp(intensity, 0, 100))
                .putInt(KEY_DIM, clamp(dim, 0, 100))
                .apply();
    }

    /** Keep the on/off notification in the shade even while the filter is off. On by default. */
    static boolean keepNotification(Context c) { return get(c).getBoolean("keep_notif", true); }
    static void setKeepNotification(Context c, boolean v) { get(c).edit().putBoolean("keep_notif", v).apply(); }

    /** Schedule mode: 0 off, 1 sunset-to-sunrise, 2 fixed times. */
    static int scheduleMode(Context c) {
        SharedPreferences p = get(c);
        if (p.contains("sched_mode")) return p.getInt("sched_mode", 0);
        return p.getBoolean("schedule", false) ? 1 : 0; // older versions had an on/off switch
    }
    static void setScheduleMode(Context c, int m) { get(c).edit().putInt("sched_mode", m).apply(); }
    static boolean scheduleOn(Context c) { return scheduleMode(c) != 0; }

    /** Fixed schedule times, in minutes after midnight. */
    static int fixedOn(Context c) { return get(c).getInt("fixed_on", 21 * 60); }
    static int fixedOff(Context c) { return get(c).getInt("fixed_off", 7 * 60); }
    static void setFixedOn(Context c, int m) { get(c).edit().putInt("fixed_on", m).apply(); }
    static void setFixedOff(Context c, int m) { get(c).edit().putInt("fixed_off", m).apply(); }

    /** Snooze end time (0 = not snoozed). */
    static long snoozeUntil(Context c) { return get(c).getLong("snooze_until", 0); }
    static void setSnoozeUntil(Context c, long t) { get(c).edit().putLong("snooze_until", t).apply(); }

    /** Location typed in by the user (never from GPS). */
    static boolean hasLocation(Context c) { return get(c).contains("lat"); }
    static double lat(Context c) { return Double.longBitsToDouble(get(c).getLong("lat", 0)); }
    static double lon(Context c) { return Double.longBitsToDouble(get(c).getLong("lon", 0)); }
    static String placeName(Context c) { return get(c).getString("place", ""); }
    static void setLocation(Context c, String name, double lat, double lon) {
        get(c).edit()
                .putString("place", name)
                .putLong("lat", Double.doubleToRawLongBits(lat))
                .putLong("lon", Double.doubleToRawLongBits(lon))
                .apply();
    }

    // ----- Custom presets (slots 1 and 2) -----
    static boolean customIsSet(Context c, int slot) { return get(c).getBoolean("c" + slot + "_set", false); }
    static String customName(Context c, int slot) { return get(c).getString("c" + slot + "_name", "Custom " + slot); }
    static int customTemp(Context c, int slot) { return get(c).getInt("c" + slot + "_temp", 1800); }
    static int customIntensity(Context c, int slot) { return get(c).getInt("c" + slot + "_int", 100); }
    static int customDim(Context c, int slot) { return get(c).getInt("c" + slot + "_dim", 0); }
    static void setCustomName(Context c, int slot, String name) {
        get(c).edit().putString("c" + slot + "_name", name).apply();
    }
    static void saveCustom(Context c, int slot, String name, int temp, int intensity, int dim) {
        get(c).edit()
                .putBoolean("c" + slot + "_set", true)
                .putString("c" + slot + "_name", name)
                .putInt("c" + slot + "_temp", temp)
                .putInt("c" + slot + "_int", intensity)
                .putInt("c" + slot + "_dim", dim)
                .apply();
    }
    static void clearCustom(Context c, int slot) {
        get(c).edit()
                .remove("c" + slot + "_set").remove("c" + slot + "_name")
                .remove("c" + slot + "_temp").remove("c" + slot + "_int").remove("c" + slot + "_dim")
                .apply();
    }

    // ----- First-run setup and tips -----
    static boolean setupDone(Context c) { return get(c).getBoolean("setup_done", false); }
    static void setSetupDone(Context c, boolean v) { get(c).edit().putBoolean("setup_done", v).apply(); }
    static boolean everOn(Context c) { return get(c).getBoolean("ever_on", false); }
    static void setEverOn(Context c, boolean v) { get(c).edit().putBoolean("ever_on", v).apply(); }
    static int tipIndex(Context c) { return get(c).getInt("tip", 0); }
    static void setTipIndex(Context c, int v) { get(c).edit().putInt("tip", v).apply(); }

    // ----- Custom home-screen icon -----
    static boolean customIcon(Context c) { return get(c).getBoolean("cicon", false); }
    static int customIconBg(Context c) { return get(c).getInt("cicon_bg", 0xFF1B1530); }
    static int customIconFg(Context c) { return get(c).getInt("cicon_fg", 0xFFE53935); }
    static void setCustomIcon(Context c, boolean on, int bg, int fg) {
        get(c).edit().putBoolean("cicon", on).putInt("cicon_bg", bg).putInt("cicon_fg", fg).apply();
    }
    static void setCustomIconOn(Context c, boolean on) { get(c).edit().putBoolean("cicon", on).apply(); }

    // ----- Removed (hidden) built-in presets -----
    private static final String[] BUILT_IN = {"Evening", "Night", "Bedtime", "Max block"};
    static boolean presetHidden(Context c, String name) { return get(c).getBoolean("hide_" + name, false); }
    static void setPresetHidden(Context c, String name, boolean v) {
        get(c).edit().putBoolean("hide_" + name, v).apply();
    }
    static boolean anyPresetHidden(Context c) {
        for (String n : BUILT_IN) if (presetHidden(c, n)) return true;
        return false;
    }
    static String hiddenSignature(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String n : BUILT_IN) sb.append(presetHidden(c, n) ? '1' : '0');
        return sb.toString();
    }
    /** Brings back removed built-in presets only; custom presets are left untouched. */
    static void restoreBuiltInPresets(Context c) {
        SharedPreferences.Editor e = get(c).edit();
        for (String n : BUILT_IN) e.remove("hide_" + n);
        e.apply();
    }

    /** Light vibration when tapping presets and the main button. On by default. */
    static boolean haptics(Context c) { return get(c).getBoolean("haptics", true); }
    static void setHaptics(Context c, boolean v) { get(c).edit().putBoolean("haptics", v).apply(); }

    /** Vibration strength 1-100 %. Default 30 (a light tick). */
    static int hapticStrength(Context c) { return get(c).getInt("haptic_strength", 30); }
    static void setHapticStrength(Context c, int v) {
        get(c).edit().putInt("haptic_strength", clamp(v, 1, 100)).apply();
    }

    /** Half-second fade when the tint turns on or off. On by default. */
    static boolean fades(Context c) { return get(c).getBoolean("fades", true); }
    static void setFades(Context c, boolean v) { get(c).edit().putBoolean("fades", v).apply(); }

    /** App accent colour (buttons, highlights). Default pink. */
    /** 0 = match the wallpaper (Material You, Android 12+); otherwise a fixed colour. */
    static final int ACCENT_WALLPAPER = 0;
    static final int ACCENT_PINK = 0xFFD81B60;
    static int accent(Context c) {
        int a = get(c).getInt("accent", ACCENT_PINK);
        return (a == ACCENT_WALLPAPER && android.os.Build.VERSION.SDK_INT < 31) ? ACCENT_PINK : a;
    }
    static void setAccent(Context c, int colour) { get(c).edit().putInt("accent", colour).apply(); }

    /** Pure black background for AMOLED screens (black pixels switch off). Default off. */
    static boolean pureBlack(Context c) { return get(c).getBoolean("pure_black", false); }
    static void setPureBlack(Context c, boolean on) { get(c).edit().putBoolean("pure_black", on).apply(); }

    /** Saved preset order: comma-separated keys like "b:Night" (built-in) or "c:2" (custom slot). */
    static String presetOrder(Context c) { return get(c).getString("preset_order", ""); }
    static void setPresetOrder(Context c, String v) { get(c).edit().putString("preset_order", v).apply(); }

    /** Orders the given keys by the saved order; keys not saved yet go at the end in their given order. */
    static java.util.List<String> ordered(Context c, java.util.List<String> keys) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String k : presetOrder(c).split(",")) {
            if (!k.isEmpty() && keys.contains(k) && !out.contains(k)) out.add(k);
        }
        for (String k : keys) if (!out.contains(k)) out.add(k);
        return out;
    }

    static void removeFromOrder(Context c, String key) {
        StringBuilder sb = new StringBuilder();
        for (String k : presetOrder(c).split(",")) {
            if (k.isEmpty() || k.equals(key)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(k);
        }
        setPresetOrder(c, sb.toString());
    }

    /** Pause the filter while chosen apps are open. Off by default (needs Usage Access). */
    static boolean pauseApps(Context c) { return get(c).getBoolean("pause_apps", false); }
    static void setPauseApps(Context c, boolean v) { get(c).edit().putBoolean("pause_apps", v).apply(); }
    static java.util.Set<String> pausedPackages(Context c) {
        return new java.util.HashSet<>(get(c).getStringSet("paused_pkgs", new java.util.HashSet<>()));
    }
    static void setPausedPackages(Context c, java.util.Set<String> pkgs) {
        get(c).edit().putStringSet("paused_pkgs", new java.util.HashSet<>(pkgs)).apply();
    }

    /** Presets per row on the Colour tab: 2 (default) or 3. */
    static int presetColumns(Context c) { return get(c).getInt("preset_cols", 2); }
    static void setPresetColumns(Context c, int v) { get(c).edit().putInt("preset_cols", v == 3 ? 3 : 2).apply(); }

    /** Sliders locked so settings can't be changed by accident. */
    static boolean locked(Context c) { return get(c).getBoolean("locked", false); }
    static void setLocked(Context c, boolean v) { get(c).edit().putBoolean("locked", v).apply(); }

    /** The custom preset last tapped (0 = none), which the Save button updates. */
    static int activeCustom(Context c) { return get(c).getInt("active_custom", 0); }
    static void setActiveCustom(Context c, int slot) { get(c).edit().putInt("active_custom", slot).apply(); }

    /** Up to this many custom presets (slots 1..MAX_CUSTOM). */
    static final int MAX_CUSTOM = 8;
    static int nextFreeCustomSlot(Context c) {
        for (int i = 1; i <= MAX_CUSTOM; i++) if (!customIsSet(c, i)) return i;
        return -1;
    }
    /** Changes whenever a custom preset is added, renamed, updated or deleted. */
    static String customSignature(Context c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= MAX_CUSTOM; i++) {
            if (customIsSet(c, i)) {
                sb.append(i).append(customName(c, i)).append(customTemp(c, i)).append(',')
                        .append(customIntensity(c, i)).append(',').append(customDim(c, i)).append(';');
            }
        }
        return sb.toString();
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
