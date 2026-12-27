package com.minis.sysline;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Lightweight ambient-light auto-brightness controller.
 * - Listens to Sensor.TYPE_LIGHT ONLY while the screen is interactive (0% sensor drain when off).
 * - Disables broken OEM auto-brightness while active and writes smooth custom curve values.
 * - Respects manual brightness slider adjustments via ContentObserver until lighting shifts strongly
 *   or the screen turns off.
 */
public class AutoBrightnessService extends Service implements SensorEventListener {

    public static final String ACTION_START = "com.minis.sysline.AB_START";
    public static final String ACTION_APPLY_NOW = "com.minis.sysline.AB_APPLY_NOW";
    public static final String ACTION_STOP = "com.minis.sysline.AB_STOP";

    private static final String CHANNEL_ID = "sysline_auto_brightness";
    private static final int NOTIF_ID = 4801;
    private static final long RAMP_STEP_MS = 45L;
    private static final long SELF_WRITE_GRACE_MS = 450L;

    // Live telemetry for SettingsActivity
    private static volatile boolean running = false;
    private static volatile float liveLux = -1f;
    private static volatile int liveBrightness = -1;
    private static volatile int liveManualOffset = 0;

    private SharedPreferences sp;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean sensorRegistered = false;
    private boolean screenInteractive = true;
    private boolean awaitingInitialReading = true;

    private float anchorLux = -1f;
    private float latestLux = -1f;
    private float manualAnchorLux = -1f;
    private int manualOffset = 0;

    private int lastWrittenBrightness = -1;
    private long lastWriteUptimeMs = 0L;

    private Runnable pendingDebounce;
    private boolean pendingBrightening = false;
    private Runnable pendingRamp;
    private int rampStart = -1;
    private int rampTarget = -1;
    private long rampStartTimeMs = 0L;
    private long rampDurationMs = 420L;

    private BroadcastReceiver screenReceiver;
    private ContentObserver brightnessObserver;

    // ------------------------------------------------------------- static API

    public static boolean isRunning() {
        return running;
    }

    public static float getLiveLux() {
        return liveLux;
    }

    public static int getLiveBrightness() {
        return liveBrightness;
    }

    public static int getLiveManualOffset() {
        return liveManualOffset;
    }

    public static boolean hasLightSensor(Context ctx) {
        try {
            SensorManager sm = (SensorManager) ctx.getSystemService(SENSOR_SERVICE);
            return sm != null && sm.getDefaultSensor(Sensor.TYPE_LIGHT) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean canWriteSettings(Context ctx) {
        try {
            return Settings.System.canWrite(ctx);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void start(Context ctx) {
        if (!canWriteSettings(ctx)) return;
        Intent i = new Intent(ctx, AutoBrightnessService.class);
        i.setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void applyNow(Context ctx) {
        if (!canWriteSettings(ctx)) return;
        SharedPreferences prefs = ctx.getSharedPreferences(Widget.PREF, 0);
        if (!prefs.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false)) return;
        Intent i = new Intent(ctx, AutoBrightnessService.class);
        i.setAction(ACTION_APPLY_NOW);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stop(Context ctx) {
        try {
            ctx.stopService(new Intent(ctx, AutoBrightnessService.class));
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------- lifecycle

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sp = getSharedPreferences(Widget.PREF, 0);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        }

        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String act = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                    screenInteractive = false;
                    unregisterLightSensor();
                    cancelDebounce();
                    cancelRamp();
                    // Reset temporary manual offset when screen turns off
                    manualOffset = 0;
                    manualAnchorLux = -1f;
                    liveManualOffset = 0;
                } else if (Intent.ACTION_SCREEN_ON.equals(act)) {
                    screenInteractive = true;
                    awaitingInitialReading = true;
                    anchorLux = -1f;
                    ensureManualSystemMode();
                    registerLightSensor();
                }
            }
        };

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenReceiver, filter);
            }
        } catch (Throwable ignored) {
        }

        brightnessObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                onSystemBrightnessChanged();
            }
        };
        try {
            Uri uri = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS);
            getContentResolver().registerContentObserver(uri, false, brightnessObserver);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)
                || !sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false)
                || !canWriteSettings(this)
                || lightSensor == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startForegroundSafely();
        running = true;

        ensureManualSystemMode();

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        screenInteractive = pm == null || pm.isInteractive();

        if (ACTION_APPLY_NOW.equals(action)) {
            manualOffset = 0;
            manualAnchorLux = -1f;
            liveManualOffset = 0;
            if (screenInteractive) {
                if (!sensorRegistered) {
                    awaitingInitialReading = true;
                    registerLightSensor();
                } else if (latestLux >= 0f) {
                    anchorLux = latestLux;
                    cancelDebounce();
                    int target = AutoBrightnessCurve.computeBrightness(latestLux, sp, 0);
                    animateToBrightness(target, 180L);
                }
            }
        } else {
            if (screenInteractive) {
                awaitingInitialReading = true;
                registerLightSensor();
            } else {
                unregisterLightSensor();
            }
        }

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        liveManualOffset = 0;
        cancelDebounce();
        cancelRamp();
        unregisterLightSensor();

        try {
            if (screenReceiver != null) unregisterReceiver(screenReceiver);
        } catch (Throwable ignored) {
        }
        try {
            if (brightnessObserver != null) getContentResolver().unregisterContentObserver(brightnessObserver);
        } catch (Throwable ignored) {
        }

        // Restore previous system auto-brightness mode when explicitly disabled by user
        if (sp != null && !sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false)) {
            restorePreviousSystemMode();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------- foreground notification

    private void startForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) {
                    NotificationChannel ch = new NotificationChannel(
                            CHANNEL_ID,
                            getString(R.string.ab_notif_channel),
                            NotificationManager.IMPORTANCE_MIN);
                    ch.setShowBadge(false);
                    ch.setSound(null, null);
                    ch.enableVibration(false);
                    nm.createNotificationChannel(ch);
                }
            }

            Intent open = new Intent(this, SettingsActivity.class);
            open.putExtra("open_section", "brightness");
            open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);

            Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);
            nb.setSmallIcon(R.mipmap.ic_launcher_mono)
                    .setContentTitle(getString(R.string.ab_title))
                    .setContentText(getString(R.string.ab_notif_text))
                    .setContentIntent(pi)
                    .setOngoing(true);

            Notification notif = nb.build();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------- sensor & curve

    private void registerLightSensor() {
        if (sensorRegistered || sensorManager == null || lightSensor == null) return;
        try {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
            sensorRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    private void unregisterLightSensor() {
        if (!sensorRegistered || sensorManager == null) return;
        try {
            sensorManager.unregisterListener(this);
        } catch (Throwable ignored) {
        }
        sensorRegistered = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.sensor == null || event.sensor.getType() != Sensor.TYPE_LIGHT) return;
        if (!screenInteractive) return;

        float lux = event.values != null && event.values.length > 0 ? event.values[0] : 0f;
        if (lux < 0f || Float.isNaN(lux)) lux = 0f;

        latestLux = lux;
        liveLux = lux;

        // First reading right after screen turns on -> apply quickly without waiting 3s
        if (awaitingInitialReading) {
            awaitingInitialReading = false;
            anchorLux = lux;
            int target = AutoBrightnessCurve.computeBrightness(lux, sp, manualOffset);
            animateToBrightness(target, 220L);
            return;
        }

        // If user moved slider manually and light changed drastically, clear the temporary offset
        if (manualOffset != 0 && AutoBrightnessCurve.shouldResetManualOffset(manualAnchorLux, lux)) {
            manualOffset = 0;
            manualAnchorLux = -1f;
            liveManualOffset = 0;
        }

        if (!AutoBrightnessCurve.shouldTriggerChange(anchorLux, lux)) {
            // Ambient light drifted back inside hysteresis band -> cancel pending transition
            cancelDebounce();
            return;
        }

        boolean brightening = lux > anchorLux;
        if (pendingDebounce != null && pendingBrightening == brightening) {
            // Already counting down in this direction
            return;
        }

        cancelDebounce();
        pendingBrightening = brightening;
        String speed = sp.getString(AutoBrightnessCurve.KEY_SPEED, AutoBrightnessCurve.DEFAULT_SPEED);
        long delay = AutoBrightnessCurve.debounceMs(speed, brightening);
        final long rampMs = AutoBrightnessCurve.rampDurationMs(speed);

        pendingDebounce = new Runnable() {
            @Override
            public void run() {
                pendingDebounce = null;
                if (!screenInteractive || latestLux < 0f) return;
                anchorLux = latestLux;
                int target = AutoBrightnessCurve.computeBrightness(latestLux, sp, manualOffset);
                animateToBrightness(target, rampMs);
            }
        };
        handler.postDelayed(pendingDebounce, delay);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // ------------------------------------------------------------- manual override

    private void onSystemBrightnessChanged() {
        if (!running || !screenInteractive) return;
        if (!sp.getBoolean(AutoBrightnessCurve.KEY_RESPECT_MANUAL, AutoBrightnessCurve.DEFAULT_RESPECT_MANUAL)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (pendingRamp != null || (now - lastWriteUptimeMs) < SELF_WRITE_GRACE_MS) {
            return;
        }
        int cur = readSystemBrightness();
        if (cur < 0 || cur == lastWrittenBrightness) return;

        liveBrightness = cur;
        lastWrittenBrightness = cur;

        if (latestLux >= 0f) {
            int base = AutoBrightnessCurve.computeBaseBrightness(latestLux, sp);
            manualOffset = AutoBrightnessCurve.clampInt(cur - base, -120, 120);
            manualAnchorLux = latestLux;
            anchorLux = latestLux;
            liveManualOffset = manualOffset;
            cancelDebounce();
        }
    }

    // ------------------------------------------------------------- smooth ramp & system writes

    private void animateToBrightness(int target, long durationMs) {
        cancelRamp();
        int current = readSystemBrightness();
        if (current < 0) current = target;
        if (Math.abs(target - current) <= 1 || durationMs <= RAMP_STEP_MS) {
            writeSystemBrightness(target);
            return;
        }

        rampStart = current;
        rampTarget = target;
        rampStartTimeMs = SystemClock.uptimeMillis();
        rampDurationMs = durationMs;

        pendingRamp = new Runnable() {
            @Override
            public void run() {
                long elapsed = SystemClock.uptimeMillis() - rampStartTimeMs;
                if (elapsed >= rampDurationMs) {
                    pendingRamp = null;
                    writeSystemBrightness(rampTarget);
                    return;
                }
                float f = (float) elapsed / (float) rampDurationMs;
                // Smoothstep easing
                float eased = f * f * (3f - 2f * f);
                int val = Math.round(rampStart + (rampTarget - rampStart) * eased);
                writeSystemBrightness(val);
                handler.postDelayed(this, RAMP_STEP_MS);
            }
        };
        handler.post(pendingRamp);
    }

    private void writeSystemBrightness(int value) {
        if (!canWriteSettings(this)) return;
        int clamped = AutoBrightnessCurve.clampInt(value, 1, 255);
        try {
            ContentResolver cr = getContentResolver();
            lastWrittenBrightness = clamped;
            lastWriteUptimeMs = SystemClock.uptimeMillis();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, clamped);
            liveBrightness = clamped;
        } catch (Throwable ignored) {
        }
    }

    private int readSystemBrightness() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
        } catch (Throwable t) {
            return -1;
        }
    }

    private void ensureManualSystemMode() {
        if (!canWriteSettings(this)) return;
        try {
            ContentResolver cr = getContentResolver();
            int mode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            if (mode != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                if (sp.getInt(AutoBrightnessCurve.KEY_PREV_SYS_MODE, -1) == -1) {
                    sp.edit().putInt(AutoBrightnessCurve.KEY_PREV_SYS_MODE, mode).apply();
                }
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            }
        } catch (Throwable ignored) {
        }
    }

    private void restorePreviousSystemMode() {
        if (!canWriteSettings(this)) return;
        try {
            int prev = sp.getInt(AutoBrightnessCurve.KEY_PREV_SYS_MODE, -1);
            if (prev != -1) {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, prev);
                sp.edit().remove(AutoBrightnessCurve.KEY_PREV_SYS_MODE).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    private void cancelDebounce() {
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
    }

    private void cancelRamp() {
        if (pendingRamp != null) {
            handler.removeCallbacks(pendingRamp);
            pendingRamp = null;
        }
    }
}
