package com.minis.sysline;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Restarts SysLine Smart Auto-Brightness after device reboot or app update.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String act = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(act)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(act)) {
            return;
        }
        try {
            SharedPreferences sp = context.getSharedPreferences(Widget.PREF, 0);
            if (sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false)
                    && AutoBrightnessService.canWriteSettings(context)) {
                AutoBrightnessService.start(context);
            }
        } catch (Throwable ignored) {
        }
    }
}
