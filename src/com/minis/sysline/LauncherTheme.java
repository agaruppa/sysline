package com.minis.sysline;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;

/**
 * День/ночь из Minis Launcher (v4.4).
 *
 * Контракт провайдера лончера (см. THEME_CONTRACT.md):
 *   content://io.github.agaruppa.minislauncher.theme/v1/theme — одна строка,
 *   колонка dark (1/0) — тёмная ли тема лончера; notifyChange на корне провайдера
 *   (content://io.github.agaruppa.minislauncher.theme) и на .../v1/theme.
 *
 * Режим prefs "theme" = auto следует лончеру; ручные light/dark его не спрашивают.
 * Лончера нет / провайдер не ответил / колонки нет — фолбэк на системную ночь
 * (Configuration.UI_MODE_NIGHT_MASK).
 *
 * Флаг кэшируется в prefs (ltheme_ok / ltheme_dark): render виджета не делает
 * binder-запрос чаще раза в секунду (MIN_INTERVAL_MS), ContentObserver лончера
 * и смена конфигурации зовут sync(..., true) мимо троттлинга.
 */
public final class LauncherTheme {

    public static final Uri THEME_URI = Uri.parse(LauncherFont.BASE + "/v1/theme");

    static final String K_OK = "ltheme_ok";       // лончер ответил, его тема активна
    static final String K_DARK = "ltheme_dark";   // 1 — тёмная, 0 — светлая

    /** v4.4: не чаще одного binder-запроса к провайдеру лончера в секунду. */
    static final long MIN_INTERVAL_MS = 1000L;

    private static long lastSyncAt;

    private LauncherTheme() {
    }

    /**
     * Сверяет тему лончера с кэшем.
     * v4.4: троттлинг — если предыдущая проверка была меньше секунды назад, запрос не повторяем.
     * @return true, если состояние изменилось (нужно перерисовать виджет и настройки).
     */
    public static synchronized boolean sync(Context context) {
        return sync(context, false);
    }

    /**
     * То же, но с явным разрешением обойти троттлинг (ContentObserver лончера,
     * onConfigurationChanged — там важна реакция сразу).
     */
    public static synchronized boolean sync(Context context, boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!force && lastSyncAt != 0L && now - lastSyncAt < MIN_INTERVAL_MS) {
            return false;
        }
        lastSyncAt = now;
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(Widget.PREF, 0);
        boolean oldOk = sp.getBoolean(K_OK, false);
        boolean oldDark = sp.getBoolean(K_DARK, false);

        Boolean dark = query(app);
        if (dark == null) {
            // Провайдер не ответил (лончера нет / ошибка) — работаем по системной ночи.
            if (oldOk) {
                sp.edit().putBoolean(K_OK, false).apply();
                return true;
            }
            return false;
        }
        boolean changed = !oldOk || oldDark != dark.booleanValue();
        if (changed) {
            sp.edit().putBoolean(K_OK, true).putBoolean(K_DARK, dark.booleanValue()).apply();
        }
        return changed;
    }

    /**
     * Сброс кэша флага (v4.4): смена системной ночи. Следующий sync перечитает
     * провайдер лончера; если он недоступен — работаем по системной ночи.
     */
    public static synchronized void invalidate(Context context) {
        lastSyncAt = 0L;
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(Widget.PREF, 0);
        sp.edit().remove(K_OK).remove(K_DARK).apply();
    }

    /**
     * @return TRUE — лончер диктует тёмную тему, FALSE — светлую,
     *         NULL — лончера нет/ошибка (вызывающий берёт системную ночь).
     */
    public static Boolean launcherDark(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(Widget.PREF, 0);
        if (!sp.getBoolean(K_OK, false)) {
            return null;
        }
        return Boolean.valueOf(sp.getBoolean(K_DARK, false));
    }

    /** Системная ночь: Configuration.UI_MODE_NIGHT_MASK. */
    public static boolean systemDark(Context context) {
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Итог для режима auto: день/ночь лончера, а если его нет — системная ночь.
     * Только чтение prefs/конфигурации, без binder-запроса.
     */
    public static boolean isDark(Context context) {
        Boolean dark = launcherDark(context);
        if (dark != null) {
            return dark.booleanValue();
        }
        return systemDark(context);
    }

    /**
     * Запрос к провайдеру лончера: колонка dark (1/0).
     * Любая ошибка/отсутствие провайдера/колонки → null.
     */
    static Boolean query(Context context) {
        Cursor c = null;
        try {
            ContentResolver cr = context.getContentResolver();
            try {
                c = cr.query(THEME_URI, new String[]{"dark"}, null, null, null);
            } catch (Throwable t) {
                // провайдер не знает проекцию — читаем строку целиком
                c = cr.query(THEME_URI, null, null, null, null);
            }
            if (c == null || !c.moveToFirst()) {
                return null;
            }
            int idx = -1;
            try {
                idx = c.getColumnIndex("dark");
            } catch (Throwable ignored) {
            }
            if (idx < 0) {
                for (int i = 0; i < c.getColumnCount(); i++) {
                    String name = c.getColumnName(i);
                    if (name == null) {
                        continue;
                    }
                    name = name.toLowerCase();
                    if ("dark".equals(name) || "is_dark".equals(name) || "isdark".equals(name)) {
                        idx = i;
                        break;
                    }
                }
            }
            if (idx < 0) {
                return null;
            }
            String v = c.getString(idx);
            if (v == null) {
                return null;
            }
            v = v.trim();
            if ("1".equals(v) || "true".equalsIgnoreCase(v)) {
                return Boolean.TRUE;
            }
            if ("0".equals(v) || "false".equalsIgnoreCase(v)) {
                return Boolean.FALSE;
            }
            return null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
