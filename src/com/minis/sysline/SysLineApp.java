package com.minis.sysline;

import android.app.Application;
import android.content.ContentResolver;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/**
 * Процесс SysLine: держит ContentObserver на провайдер темы Minis Launcher.
 * Как только лончер меняет шрифт (notifyChange на .../theme или .../v1/font),
 * SysLine сверяет font_hash, копирует TTF и перерисовывает виджет.
 */
public class SysLineApp extends Application {

    private ContentObserver observer;

    @Override
    public void onCreate() {
        super.onCreate();
        LauncherFont.sync(this);
        observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                try {
                    // v4.3: уведомление лончера — проверяем сразу, мимо троттлинга
                    if (LauncherFont.sync(SysLineApp.this, true)) {
                        Widget.refreshAll(SysLineApp.this);
                    }
                } catch (Throwable ignored) {
                }
            }
        };
        try {
            ContentResolver cr = getContentResolver();
            cr.registerContentObserver(LauncherFont.FONT_URI, true, observer);
            cr.registerContentObserver(Uri.parse(LauncherFont.BASE), true, observer);
        } catch (Throwable ignored) {
        }
    }
}
