package com.minis.sysline;

import android.content.SharedPreferences;

/**
 * Pure math for SysLine Smart Auto-Brightness:
 * logarithmic lux -> brightness [1..255] curve with configurable dark floor,
 * sunlight cap, bias, hysteresis and manual-slider offset.
 */
public final class AutoBrightnessCurve {

    public static final String KEY_ENABLED = "ab_enabled";
    public static final String KEY_MIN_PCT = "ab_min_pct";
    public static final String KEY_MAX_PCT = "ab_max_pct";
    public static final String KEY_BIAS = "ab_bias";
    public static final String KEY_SPEED = "ab_speed";
    public static final String KEY_RESPECT_MANUAL = "ab_respect_manual";
    public static final String KEY_PREV_SYS_MODE = "ab_prev_sys_mode";

    public static final int DEFAULT_MIN_PCT = 8;
    public static final int DEFAULT_MAX_PCT = 100;
    public static final int DEFAULT_BIAS = 0;
    public static final String DEFAULT_SPEED = "normal";
    public static final boolean DEFAULT_RESPECT_MANUAL = true;

    public static final int MIN_FLOOR_PCT = 2;
    public static final int MAX_FLOOR_PCT = 40;
    public static final int MIN_CEIL_PCT = 60;
    public static final int MAX_CEIL_PCT = 100;
    public static final int MIN_BIAS = -20;
    public static final int MAX_BIAS = 20;

    private static final double MAX_LUX_REF = 4000.0;
    private static final double LOG_MAX = Math.log10(1.0 + MAX_LUX_REF);
    private static final double CURVE_GAMMA = 1.35;

    private AutoBrightnessCurve() {
    }

    /**
     * Computes target Android system brightness in [1..255] for a given ambient lux.
     */
    public static int computeBrightness(float lux, int minPct, int maxPct, int biasPct, int manualOffset255) {
        int safeMin = clampInt(minPct, MIN_FLOOR_PCT, MAX_FLOOR_PCT);
        int safeMax = clampInt(maxPct, Math.max(MIN_CEIL_PCT, safeMin + 10), MAX_CEIL_PCT);
        int safeBias = clampInt(biasPct, MIN_BIAS, MAX_BIAS);

        float clampedLux = lux < 0f || Float.isNaN(lux) ? 0f : lux;
        double norm = Math.log10(1.0 + clampedLux) / LOG_MAX;
        if (norm < 0.0) norm = 0.0;
        if (norm > 1.0) norm = 1.0;

        double shaped = Math.pow(norm, CURVE_GAMMA);
        double pct = safeMin + (safeMax - safeMin) * shaped + safeBias;
        if (pct < safeMin) pct = safeMin;
        if (pct > safeMax) pct = safeMax;

        int base255 = (int) Math.round(pct * 255.0 / 100.0);
        int min255 = Math.max(1, (int) Math.round(safeMin * 255.0 / 100.0));
        int max255 = Math.min(255, (int) Math.round(safeMax * 255.0 / 100.0));

        int total = base255 + manualOffset255;
        return clampInt(total, min255, max255);
    }

    /**
     * Computes base curve brightness without manual slider offset.
     */
    public static int computeBaseBrightness(float lux, SharedPreferences sp) {
        int minPct = sp.getInt(KEY_MIN_PCT, DEFAULT_MIN_PCT);
        int maxPct = sp.getInt(KEY_MAX_PCT, DEFAULT_MAX_PCT);
        int bias = sp.getInt(KEY_BIAS, DEFAULT_BIAS);
        return computeBrightness(lux, minPct, maxPct, bias, 0);
    }

    /**
     * Computes target brightness using current preferences and optional manual offset.
     */
    public static int computeBrightness(float lux, SharedPreferences sp, int manualOffset255) {
        int minPct = sp.getInt(KEY_MIN_PCT, DEFAULT_MIN_PCT);
        int maxPct = sp.getInt(KEY_MAX_PCT, DEFAULT_MAX_PCT);
        int bias = sp.getInt(KEY_BIAS, DEFAULT_BIAS);
        return computeBrightness(lux, minPct, maxPct, bias, manualOffset255);
    }

    /**
     * Returns true if ambient lux has moved outside the hysteresis band around anchorLux.
     */
    public static boolean shouldTriggerChange(float anchorLux, float currentLux) {
        if (anchorLux < 0f || Float.isNaN(anchorLux)) return true;
        if (currentLux < 0f || Float.isNaN(currentLux)) return false;

        if (currentLux > anchorLux) {
            float upThreshold = Math.max(anchorLux * 1.18f, anchorLux + 3.0f);
            return currentLux >= upThreshold;
        } else if (currentLux < anchorLux) {
            if (anchorLux <= 3.0f) {
                return currentLux <= anchorLux * 0.5f && (anchorLux - currentLux) >= 1.0f;
            }
            float downThreshold = Math.min(anchorLux * 0.78f, anchorLux - 3.0f);
            return currentLux <= Math.max(0f, downThreshold);
        }
        return false;
    }

    /**
     * Returns true if ambient light changed drastically enough to clear the temporary manual offset.
     */
    public static boolean shouldResetManualOffset(float manualAnchorLux, float currentLux) {
        if (manualAnchorLux < 0f || Float.isNaN(manualAnchorLux)) return false;
        if (currentLux < 0f || Float.isNaN(currentLux)) return false;
        float a = Math.max(manualAnchorLux, 4.0f);
        float c = Math.max(currentLux, 4.0f);
        return c >= a * 3.0f || c <= a / 3.0f;
    }

    /**
     * Debounce delay (ms) before applying a brightness change.
     */
    public static long debounceMs(String speed, boolean brightening) {
        if ("fast".equals(speed)) {
            return brightening ? 600L : 1600L;
        }
        if ("slow".equals(speed)) {
            return brightening ? 2400L : 5000L;
        }
        return brightening ? 1400L : 3200L;
    }

    /**
     * Smooth ramp duration (ms) for transitioning between brightness levels.
     */
    public static long rampDurationMs(String speed) {
        if ("fast".equals(speed)) return 240L;
        if ("slow".equals(speed)) return 700L;
        return 420L;
    }

    /**
     * Converts Android 0..255 brightness integer to percentage 0..100.
     */
    public static int toPercent(int brightness255) {
        return clampInt((int) Math.round(brightness255 * 100.0 / 255.0), 0, 100);
    }

    public static int clampInt(int v, int lo, int hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }
}
