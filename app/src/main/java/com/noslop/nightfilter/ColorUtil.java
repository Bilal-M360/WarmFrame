package com.noslop.nightfilter;

import android.graphics.Color;

/**
 * Works out the single overlay colour + opacity that is equivalent to
 * stacking a colour layer (temperature + intensity) under a black dim layer.
 */
final class ColorUtil {
    /**
     * Android 12+ only lets touches pass through an overlay whose opacity is at
     * most 0.8. Above that the phone would stop responding to taps, so every
     * filter app is held to this limit.
     */
    static final float MAX_OPACITY = 0.8f;

    private ColorUtil() {}

    /** Returns {rgbColor, alphaBitsAsFloat} packed as a small holder. */
    static final class Result {
        final int color;
        final float alpha;
        Result(int color, float alpha) { this.color = color; this.alpha = alpha; }
    }

    static Result compute(int kelvin, int intensityPct, int dimPct) {
        return compute(kelvin, intensityPct, dimPct, MAX_OPACITY);
    }

    static Result compute(int kelvin, int intensityPct, int dimPct, float maxOpacity) {
        int base = kelvinToRgb(kelvin);
        double a1 = intensityPct / 100.0;  // colour layer opacity
        double a2 = dimPct / 100.0;        // black layer opacity

        // Combined result of colour layer then black layer, as one layer:
        // out = (1-a1)(1-a2)*screen + a1(1-a2)*colour
        double total = 1.0 - (1.0 - a1) * (1.0 - a2);
        if (total <= 0.0001) return new Result(Color.BLACK, 0f);

        double colourWeight = a1 * (1.0 - a2) / total;
        int r = (int) Math.round(Color.red(base) * colourWeight);
        int g = (int) Math.round(Color.green(base) * colourWeight);
        int b = (int) Math.round(Color.blue(base) * colourWeight);

        float alpha = (float) Math.min(total, maxOpacity);
        return new Result(Color.rgb(r, g, b), alpha);
    }

    /** Share of the screen's blue light the filter removes (0-80, since Android caps opacity at 80%). */
    static int blueBlockedPercent(int kelvin, int intensityPct, int dimPct) {
        float cap = FilterAccessibilityService.isActive() ? FilterAccessibilityService.MAX_OPACITY : MAX_OPACITY;
        Result r = compute(kelvin, intensityPct, dimPct, cap);
        double remaining = (1.0 - r.alpha) + r.alpha * (Color.blue(r.color) / 255.0);
        return (int) Math.round((1.0 - remaining) * 100);
    }

    /** Colour temperature to RGB (Tanner Helland approximation). Blue is 0 below ~1900K. */
    static int kelvinToRgb(int kelvin) {
        if (kelvin < Prefs.TEMP_MIN) return Color.rgb(255, 0, 0); // pure red: no blue, no green
        double t = kelvin / 100.0;
        double r, g, b;
        if (t <= 66) {
            r = 255;
            g = 99.4708025861 * Math.log(t) - 161.1195681661;
            b = (t <= 19) ? 0 : 138.5177312231 * Math.log(t - 10) - 305.0447927307;
        } else {
            r = 329.698727446 * Math.pow(t - 60, -0.1332047592);
            g = 288.1221695283 * Math.pow(t - 60, -0.0755148492);
            b = 255;
        }
        return Color.rgb(c(r), c(g), c(b));
    }

    private static int c(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

    static String tempLabel(int kelvin) {
        return kelvin < Prefs.TEMP_MIN ? "Pure red" : kelvin + "K";
    }
}
