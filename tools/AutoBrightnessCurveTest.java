package com.minis.sysline;

/**
 * Pure JVM unit tests for AutoBrightnessCurve (no Android runtime required).
 */
public final class AutoBrightnessCurveTest {

    private static int passed = 0;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAILED: " + msg);
        }
        passed++;
    }

    public static void main(String[] args) {
        // 1. Dark floor at 0 lux
        int b0Default = AutoBrightnessCurve.computeBrightness(0f, 8, 100, 0, 0);
        check(b0Default == 20, "0 lux with 8% floor expected 20, got " + b0Default);

        int b0Higher = AutoBrightnessCurve.computeBrightness(0f, 15, 100, 0, 0);
        check(b0Higher == 38, "0 lux with 15% floor expected 38, got " + b0Higher);

        // 2. Monotonic curve from 0 to 10000 lux
        float[] luxes = {0f, 1f, 5f, 10f, 25f, 50f, 100f, 300f, 1000f, 4000f, 10000f};
        int prev = -1;
        for (float lux : luxes) {
            int b = AutoBrightnessCurve.computeBrightness(lux, 8, 100, 0, 0);
            check(b >= prev, "Curve must be monotonic at lux=" + lux + " (" + b + " < " + prev + ")");
            prev = b;
        }
        check(prev == 255, "Bright sunlight expected 255, got " + prev);

        // 3. Max cap respected
        int capped = AutoBrightnessCurve.computeBrightness(10000f, 8, 80, 0, 0);
        check(capped == 204, "80% ceiling expected 204, got " + capped);

        // 4. Bias shifts curve within [min..max]
        int base50 = AutoBrightnessCurve.computeBrightness(50f, 8, 100, 0, 0);
        int biasUp = AutoBrightnessCurve.computeBrightness(50f, 8, 100, 10, 0);
        int biasDn = AutoBrightnessCurve.computeBrightness(50f, 8, 100, -10, 0);
        check(biasUp > base50, "Positive bias should increase brightness");
        check(biasDn < base50, "Negative bias should decrease brightness");
        check(AutoBrightnessCurve.computeBrightness(0f, 10, 100, -20, 0) == 26,
                "Negative bias must not drop below dark floor");

        // 5. Manual offset respected and clamped
        int manualUp = AutoBrightnessCurve.computeBrightness(10f, 8, 100, 0, 30);
        int base10 = AutoBrightnessCurve.computeBrightness(10f, 8, 100, 0, 0);
        check(manualUp == base10 + 30, "Manual offset +30 expected " + (base10 + 30) + ", got " + manualUp);
        check(AutoBrightnessCurve.computeBrightness(0f, 10, 100, 0, -100) == 26,
                "Negative manual offset must respect dark floor");

        // 6. Negative and NaN lux safety
        check(AutoBrightnessCurve.computeBrightness(-5f, 8, 100, 0, 0) == b0Default, "Negative lux should clamp to 0");
        check(AutoBrightnessCurve.computeBrightness(Float.NaN, 8, 100, 0, 0) == b0Default, "NaN lux should clamp to 0");

        // 7. Hysteresis checks
        check(AutoBrightnessCurve.shouldTriggerChange(-1f, 5f), "Initial anchor -1 must trigger");
        check(!AutoBrightnessCurve.shouldTriggerChange(10f, 11f), "Small +1 lux noise should not trigger");
        check(!AutoBrightnessCurve.shouldTriggerChange(10f, 9f), "Small -1 lux noise should not trigger");
        check(AutoBrightnessCurve.shouldTriggerChange(10f, 14f), "+4 lux from 10 should trigger");
        check(AutoBrightnessCurve.shouldTriggerChange(10f, 6f), "-4 lux from 10 should trigger");
        check(!AutoBrightnessCurve.shouldTriggerChange(100f, 110f), "+10% at 100 lux inside 18% band");
        check(AutoBrightnessCurve.shouldTriggerChange(100f, 120f), "+20% at 100 lux outside 18% band");
        check(!AutoBrightnessCurve.shouldTriggerChange(100f, 85f), "-15% at 100 lux inside 22% band");
        check(AutoBrightnessCurve.shouldTriggerChange(100f, 75f), "-25% at 100 lux outside 22% band");

        // 8. Manual offset reset checks
        check(!AutoBrightnessCurve.shouldResetManualOffset(20f, 35f), "Moderate change should keep manual offset");
        check(AutoBrightnessCurve.shouldResetManualOffset(20f, 80f), "4x brighter should reset manual offset");
        check(AutoBrightnessCurve.shouldResetManualOffset(100f, 20f), "5x darker should reset manual offset");

        // 9. Debounce timing
        check(AutoBrightnessCurve.debounceMs("normal", true) < AutoBrightnessCurve.debounceMs("normal", false),
                "Brightening should be faster than darkening");

        System.out.println("AutoBrightnessCurveTest: ALL " + passed + " CHECKS PASSED");
    }
}
