package com.noslop.nightfilter;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional "accessibility mode". When the user enables it in Android's Accessibility settings,
 * the filter is drawn as an accessibility overlay instead of a normal one. That:
 *  - covers the status bar, notification shade and lock screen too,
 *  - can go past the 80% limit (accessibility overlays may let taps through at any strength),
 *  - avoids Android's "displaying over other apps" notice.
 * It does NOT read the screen or anything typed (no window content access, no events used).
 */
public class FilterAccessibilityService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    /** Strongest tint allowed in this mode. Not 100%, so the screen never goes fully black. */
    static final float MAX_OPACITY = 0.95f;

    private static FilterAccessibilityService instance;

    private WindowManager wm;
    private View overlay;
    private WindowManager.LayoutParams params;
    private boolean fadingOut;

    /**
     * Self-healing: the phone may stop the main service (and its notification) overnight to save
     * battery, while this accessibility service keeps the tint on screen. When the screen turns on,
     * bring the main service and its notification back. (Services bound by the system, like this
     * one, are allowed to start it from the background.)
     */
    private final android.content.BroadcastReceiver wakeReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, android.content.Intent i) {
            reviveMainService();
        }
    };

    private void reviveMainService() {
        if (!FilterService.isRunning()) FilterService.ensure(this);
        else FilterService.refresh();
    }

    static boolean isActive() {
        return instance != null;
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
        apply();
        FilterService.refresh(); // the normal overlay steps aside
        android.content.IntentFilter f = new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON);
        f.addAction(android.content.Intent.ACTION_USER_PRESENT);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(wakeReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(wakeReceiver, f);
        } catch (RuntimeException ignored) {
        }
        reviveMainService();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        apply();
    }

    private void apply() {
        if (Prefs.isOn(this) && !FilterService.pausedForApp) show(); else hide();
    }

    /** Re-applies the state (e.g. when a chosen app opens or closes). */
    static void refresh() {
        if (instance != null) instance.apply();
    }

    private void show() {
        ColorUtil.Result r = ColorUtil.compute(Prefs.temperature(this), Prefs.intensity(this),
                Prefs.dim(this), MAX_OPACITY);
        if (overlay == null) {
            overlay = new View(this);
            params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            if (Build.VERSION.SDK_INT >= 28) {
                params.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(0);
            size(params);
            overlay.setBackgroundColor(r.color);
            params.alpha = r.alpha;
            boolean fade = Prefs.fades(this);
            overlay.setAlpha(fade ? 0f : 1f);
            try {
                wm.addView(overlay, params);
                if (fade) overlay.animate().alpha(1f).setDuration(FilterService.FADE_MS).start(); // fade in
            } catch (RuntimeException e) {
                overlay = null;
            }
        } else {
            if (fadingOut) {
                fadingOut = false;
                overlay.animate().cancel();
                overlay.animate().alpha(1f).setDuration(FilterService.FADE_MS).start();
            }
            overlay.setBackgroundColor(r.color);
            params.alpha = r.alpha;
            size(params);
            try {
                wm.updateViewLayout(overlay, params);
            } catch (RuntimeException ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void size(WindowManager.LayoutParams p) {
        int w, h;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            w = b.width();
            h = b.height();
        } else {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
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

    private void hide() {
        if (overlay == null) return;
        if (!Prefs.fades(this)) {
            overlay.animate().cancel();
            removeNow(overlay);
            return;
        }
        if (fadingOut) return;
        fadingOut = true;
        final View v = overlay;
        v.animate().alpha(0f).setDuration(FilterService.FADE_MS).withEndAction(() -> {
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

    private void shutDown() {
        if (instance == this) instance = null;
        try {
            unregisterReceiver(wakeReceiver);
        } catch (RuntimeException ignored) {
        }
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);
        if (overlay != null) { // shutting down: remove immediately
            overlay.animate().cancel();
            removeNow(overlay);
        }
        FilterService.refresh(); // fall back to the normal overlay
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        shutDown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        shutDown();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not used: the filter doesn't need to know anything about what's on screen.
    }

    @Override
    public void onInterrupt() {
    }
}
