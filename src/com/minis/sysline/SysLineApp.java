package com.minis.sysline;

import android.app.Application;
import android.content.ContentResolver;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/**
 * Процесс SysLine: держит ContentObserver на провайдер темы Minis Launcher.
 * Как только лончер меняет шрифт (notifyChange на корне провайдера или .../v1/font),
 * SysLine сверяет font_hash, копирует TTF и перерисовывает виджет.
 * v4.4: то же для дня/ночи — колонка dark из .../v1/theme (режим theme=auto);
 * смена системной ночи (onConfigurationChanged) сбрасывает кэш флага и перечитывает
 * провайдер лончера, а если он недоступен — остаётся системная ночь.
 */
public class SysLineApp extends Application {

    private ContentObserver observer;

    @Override
    public void onCreate() {
        super.onCreate();
        LauncherFont.sync(this);
        LauncherTheme.sync(this);
        observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                try {
                    // v4.3: уведомление лончера — проверяем сразу, мимо троттлинга
                    boolean changed = LauncherFont.sync(SysLineApp.this, true);
                    // v4.4: тема лончера (день/ночь)
                    if (LauncherTheme.sync(SysLineApp.this, true)) {
                        changed = true;
                    }
                    if (changed) {
                        Widget.refreshAll(SysLineApp.this);
                    }
                } catch (Throwable ignored) {
                }
            }
        };
        try {
            ContentResolver cr = getContentResolver();
            cr.registerContentObserver(LauncherFont.FONT_URI, true, observer);
            cr.registerContentObserver(LauncherTheme.THEME_URI, true, observer);
            cr.registerContentObserver(Uri.parse(LauncherFont.BASE), true, observer);
        } catch (Throwable ignored) {
        }
        try {
            if (getSharedPreferences(Widget.PREF, 0).getBoolean(AutoBrightnessCurve.KEY_ENABLED, false)
                    && AutoBrightnessService.canWriteSettings(this)) {
                AutoBrightnessService.start(this);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * v4.4: система переключила день/ночь. В лончере режим «как в системе», поэтому
     * сбрасываем кэш флага и перечитываем колонку dark из провайдера лончера;
     * провайдер недоступен — остаётся системная ночь. Виджет перерисовываем всегда.
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            LauncherTheme.invalidate(this);
            LauncherTheme.sync(this, true);
            Widget.refreshAll(this);
        } catch (Throwable ignored) {
        }
    }
}
