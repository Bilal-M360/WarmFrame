package com.noslop.nightfilter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Keeps the overlay on screen and keeps the control notification in the shade
 * permanently (even while the filter is off), so it can be toggled from there.
 */
public class FilterService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {

    static final String ACTION_TOGGLE = "com.noslop.nightfilter.TOGGLE";
    static final String ACTION_STRONGER = "com.noslop.nightfilter.STRONGER";
    static final String ACTION_WEAKER = "com.noslop.nightfilter.WEAKER";
    static final String ACTION_REPOST = "com.noslop.nightfilter.REPOST";
    static final String ACTION_SNOOZE = "com.noslop.nightfilter.SNOOZE";
    static final String ACTION_RESUME = "com.noslop.nightfilter.RESUME";

    private static FilterService instance;

    /** True while a chosen app is open and "Pause in apps" is on: both overlays step aside. */
    static volatile boolean pausedForApp;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private String lastForeground;
    private long lastQuery;
    private boolean screenOn = true;
    private boolean monitoring;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!monitoring) return;
            checkForegroundApp();
            if (monitoring) handler.postDelayed(this, 1500);
        }
    };
    private final android.content.BroadcastReceiver screenReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            screenOn = !Intent.ACTION_SCREEN_OFF.equals(a);
            if (screenOn) {
                // Waking the phone: re-post the notification in case the system cleared it overnight.
                apply();
            } else {
                updateMonitor();
            }
        }
    };

    /** Has the user granted Usage Access (needed only for "Pause in apps")? */
    @SuppressWarnings("deprecation")
    static boolean hasUsageAccess(Context c) {
        android.app.AppOpsManager ops = c.getSystemService(android.app.AppOpsManager.class);
        if (ops == null) return false;
        int mode = Build.VERSION.SDK_INT >= 29
                ? ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                        android.os.Process.myUid(), c.getPackageName())
                : ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                        android.os.Process.myUid(), c.getPackageName());
        return mode == android.app.AppOpsManager.MODE_ALLOWED;
    }

    /** Can the filter be shown at all (normal overlay permission, or accessibility mode)? */
    static boolean canFilter(Context c) {
        return Settings.canDrawOverlays(c) || FilterAccessibilityService.isActive();
    }

    static boolean isRunning() {
        return instance != null;
    }

    /** Re-applies the current state if the service is running (e.g. accessibility mode changed). */
    static void refresh() {
        if (instance != null) instance.apply();
    }

    private static final String CHANNEL_ID = "control";
    /** Quieter channel used while the filter is on, when "keep notification" is switched off. */
    private static final String CHANNEL_MIN_ID = "running_min";
    private static final int NOTIF_ID = 1;

    private WindowManager wm;
    private View overlay;
    private WindowManager.LayoutParams params;
    /** Length of the fade when the tint turns on or off. */
    static final int FADE_MS = 500;
    private boolean fadingOut;

    static void start(Context c, String action) {
        Intent i = new Intent(c, FilterService.class);
        if (action != null) i.setAction(action);
        try {
            c.startForegroundService(i);
        } catch (RuntimeException ignored) {
            // Android may refuse a start from the background; the next app/tile/notification tap retries.
        }
    }

    /** Starts the service only if it should be running (avoids a notification flicker). */
    static void ensure(Context c) {
        if (Prefs.keepNotification(c) || Prefs.isOn(c)) start(c, null);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        wm = getSystemService(WindowManager.class);
        createChannel();
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver, f);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!goForeground()) { // Android refused (e.g. a restart in the background): stop quietly instead of crashing
            stopSelf();
            return START_NOT_STICKY;
        }
        String a = intent == null ? null : intent.getAction();
        if (ACTION_TOGGLE.equals(a)) {
            Snooze.clear(this);
            Prefs.setOn(this, !Prefs.isOn(this));
        } else if (ACTION_SNOOZE.equals(a)) {
            Snooze.start(this, 15);
        } else if (ACTION_RESUME.equals(a)) {
            Snooze.resume(this);
        } else if (ACTION_STRONGER.equals(a)) {
            Prefs.setIntensity(this, Prefs.intensity(this) + 10);
        } else if (ACTION_WEAKER.equals(a)) {
            Prefs.setIntensity(this, Prefs.intensity(this) - 10);
        }
        apply();
        return START_STICKY;
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        apply();
    }

    private void apply() {
        boolean on = Prefs.isOn(this);
        if (on && !canFilter(this)) {
            on = false;
            Prefs.setOn(this, false);
        }
        if (!on && !Prefs.keepNotification(this) && !Snooze.isSnoozed(this)) {
            // User chose not to keep the notification: shut down completely while off
            // (after the fade-out has finished, unless it was switched back on meanwhile).
            hideOverlay();
            stopForeground(STOP_FOREGROUND_REMOVE);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (!Prefs.isOn(this) && !Prefs.keepNotification(this) && !Snooze.isSnoozed(this)) stopSelf();
            }, FADE_MS + 100);
            FilterTileService.requestUpdate(this);
            return;
        }
        // In accessibility mode the accessibility service draws the filter instead.
        // While a chosen app is open ("Pause in apps"), the tint steps aside.
        if (on && !FilterAccessibilityService.isActive() && !pausedForApp) showOverlay(); else hideOverlay();
        updateMonitor();

        scheduleNotificationUpdate();
        FilterTileService.requestUpdate(this);
    }

    /*
     * Android silently drops notification updates when an app posts too many in a short time
     * (about 5 a second). Importing presets or switching on changes several settings at once, so
     * the final "ON" update could be dropped, leaving the notification saying OFF. Instead, wait
     * until the changes settle, post once, then post again a moment later as a safety net.
     */
    private final Runnable postNotification = this::postNotificationNow;

    private void scheduleNotificationUpdate() {
        handler.removeCallbacks(postNotification);
        handler.postDelayed(postNotification, 250);
        handler.postDelayed(postNotification, 1600);
    }

    private void postNotificationNow() {
        if (!Prefs.isOn(this) && !Prefs.keepNotification(this) && !Snooze.isSnoozed(this)) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        try {
            nm.notify(NOTIF_ID, buildNotification());
        } catch (RuntimeException ignored) {
        }
    }

    // ---------------- Pause in chosen apps ----------------

    /** Watches which app is open, but only while it's needed (filter on, feature on, screen on). */
    private void updateMonitor() {
        boolean want = Prefs.isOn(this) && Prefs.pauseApps(this) && screenOn
                && !Prefs.pausedPackages(this).isEmpty() && hasUsageAccess(this);
        if (want && !monitoring) {
            monitoring = true;
            handler.post(poll);
        } else if (!want && monitoring) {
            monitoring = false;
            handler.removeCallbacks(poll);
        }
        if (!want && pausedForApp) {
            pausedForApp = false;
            lastForeground = null;
            apply();
            FilterAccessibilityService.refresh();
        }
    }

    private void checkForegroundApp() {
        android.app.usage.UsageStatsManager usm = getSystemService(android.app.usage.UsageStatsManager.class);
        if (usm == null) return;
        long now = System.currentTimeMillis();
        long from = lastQuery == 0 ? now - 30 * 60 * 1000L : lastQuery - 1000;
        lastQuery = now;
        try {
            android.app.usage.UsageEvents events = usm.queryEvents(from, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            while (events.hasNextEvent()) {
                events.getNextEvent(e);
                if (e.getEventType() == 1) lastForeground = e.getPackageName(); // an app came to the front
            }
        } catch (RuntimeException ignored) {
            return;
        }
        boolean paused = lastForeground != null && Prefs.pausedPackages(this).contains(lastForeground);
        if (paused != pausedForApp) {
            pausedForApp = paused;
            apply();
            FilterAccessibilityService.refresh();
        }
    }

    // ---------------- Overlay ----------------

    private void showOverlay() {
        ColorUtil.Result r = ColorUtil.compute(
                Prefs.temperature(this), Prefs.intensity(this), Prefs.dim(this));
        if (overlay == null) {
            overlay = new View(this);
            params = buildParams();
            overlay.setBackgroundColor(r.color);
            params.alpha = r.alpha;
            boolean fade = Prefs.fades(this);
            overlay.setAlpha(fade ? 0f : 1f);
            try {
                wm.addView(overlay, params);
                if (fade) overlay.animate().alpha(1f).setDuration(FADE_MS).start(); // fade in
            } catch (RuntimeException e) {
                overlay = null;
            }
        } else {
            if (fadingOut) { // switched back on mid fade-out: fade back in
                fadingOut = false;
                overlay.animate().cancel();
                overlay.animate().alpha(1f).setDuration(FADE_MS).start();
            }
            overlay.setBackgroundColor(r.color);
            params.alpha = r.alpha;
            sizeParams(params);
            try {
                wm.updateViewLayout(overlay, params);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void hideOverlay() {
        hideOverlay(Prefs.fades(this));
    }

    /** Removes the tint, fading it out first unless the service is being destroyed. */
    private void hideOverlay(boolean fade) {
        if (overlay == null) return;
        final View v = overlay;
        if (!fade) {
            v.animate().cancel();
            removeNow(v);
            return;
        }
        if (fadingOut) return;
        fadingOut = true;
        v.animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
            if (fadingOut && overlay == v) removeNow(v);
        }).start();
    }

    private void removeNow(View v) {
        try {
            wm.removeView(v);
        } catch (RuntimeException ignored) {
        }
        if (overlay == v) overlay = null;
        fadingOut = false;
    }

    private WindowManager.LayoutParams buildParams() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            p.setFitInsetsTypes(0);
        }
        sizeParams(p);
        return p;
    }

    /** A square larger than the screen, so it still covers everything after rotating. */
    @SuppressWarnings("deprecation")
    private void sizeParams(WindowManager.LayoutParams p) {
        int w, h;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            w = b.width();
            h = b.height();
        } else {
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            w = dm.widthPixels;
            h = dm.heightPixels;
        }
        int extra = 300;
        int side = Math.max(w, h) + extra * 2;
        p.width = side;
        p.height = side;
        p.x = -extra;
        p.y = -extra;
    }

    // ---------------- Notification ----------------

    private void createChannel() {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Filter control", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Always-on switch for WarmFrame");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.enableLights(false);
        ch.setShowBadge(false);
        NotificationChannel min = new NotificationChannel(
                CHANNEL_MIN_ID, "Filter running (minimal)", NotificationManager.IMPORTANCE_MIN);
        min.setDescription("Shown only while the filter is on, when the permanent switch is turned off");
        min.setSound(null, null);
        min.enableVibration(false);
        min.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(ch);
        nm.createNotificationChannel(min);
    }

    private boolean goForeground() {
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Notification buildNotification() {
        boolean on = Prefs.isOn(this);
        boolean snoozed = Snooze.isSnoozed(this);
        String detail = "Tap to open \u00b7 " + ColorUtil.tempLabel(Prefs.temperature(this))
                + " \u00b7 intensity " + Prefs.intensity(this) + "%"
                + " \u00b7 dim " + Prefs.dim(this) + "%";
        String title;
        if (snoozed) {
            title = "WarmFrame snoozed until "
                    + android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(Prefs.snoozeUntil(this)));
        } else {
            title = !on ? "WarmFrame OFF" : pausedForApp ? "WarmFrame paused in this app" : "WarmFrame ON";
        }

        Icon icon = Icon.createWithResource(this, R.drawable.ic_moon);
        Notification.Builder b = new Notification.Builder(this,
                Prefs.keepNotification(this) ? CHANNEL_ID : CHANNEL_MIN_ID)
                .setSmallIcon(R.drawable.ic_moon)
                .setContentTitle(title)
                .setContentText(detail)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                // If it's ever swiped away (Android 14+ allows that), put it straight back.
                .setDeleteIntent(servicePi(ACTION_REPOST, 4));
        if (snoozed) {
            b.addAction(new Notification.Action.Builder(icon, "Resume now", servicePi(ACTION_RESUME, 6)).build());
        } else if (on) {
            // Standard buttons only (Android shows up to 3). Custom layouts crashed on some phones
            // (e.g. Xiaomi) when the notification shade couldn't load them. Tap the text to open the app.
            b.addAction(new Notification.Action.Builder(icon, "Off", servicePi(ACTION_TOGGLE, 1)).build());
            b.addAction(new Notification.Action.Builder(icon, "Weaker", servicePi(ACTION_WEAKER, 2)).build());
            b.addAction(new Notification.Action.Builder(icon, "Stronger", servicePi(ACTION_STRONGER, 3)).build());
        } else {
            b.addAction(new Notification.Action.Builder(icon, "Turn ON", servicePi(ACTION_TOGGLE, 1)).build());
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private PendingIntent servicePi(String action, int requestCode) {
        Intent i = new Intent(this, FilterService.class).setAction(action);
        return PendingIntent.getForegroundService(this, requestCode, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(postNotification);
        if (instance == this) instance = null;
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);
        monitoring = false;
        handler.removeCallbacks(poll);
        try {
            unregisterReceiver(screenReceiver);
        } catch (RuntimeException ignored) {
        }
        pausedForApp = false;
        hideOverlay(false);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
