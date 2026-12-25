package com.minis.sysline;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * Шрифт из Minis Launcher (v4.2).
 *
 * Контракт провайдера лончера:
 *   content://io.github.agaruppa.minislauncher.theme/v1/font       — строка: font_id, font_name, font_hash, updated_at
 *   content://io.github.agaruppa.minislauncher.theme/v1/font/file  — поток TTF (openFileDescriptor, "r");
 *                                                                    для system/ошибки — FileNotFoundException
 *   notifyChange на корне провайдера (content://io.github.agaruppa.minislauncher.theme),
 *   а также на .../v1/theme и .../v1/font.
 *
 * SysLine держит копию TTF в filesDir/launcher_font.ttf и сверяет font_hash.
 * font_id="system" (или пустой hash) — системный шрифт по умолчанию.
 * Лончера нет / провайдер не ответил / файл не скопирован — шрифт лончера не активен,
 * остаётся собственный шрифт приложения (res/font, выбор в настройках).
 */
public final class LauncherFont {

    public static final String AUTHORITY = "io.github.agaruppa.minislauncher.theme";
    /**
     * v4.5: корень провайдера — БЕЗ сегмента "/theme". Ошибка 4.2–4.4: BASE был
     * "content://" + AUTHORITY + "/theme", из-за чего FONT_URI/FILE_URI/THEME_URI
     * указывали на .../theme/v1/... и провайдер лончера отвечал пустым курсором.
     * Проверено на устройстве (лончер 1.0.26):
     *   content://io.github.agaruppa.minislauncher.theme/v1/theme -> preset=dynamic, dark=1, ...
     *   content://io.github.agaruppa.minislauncher.theme/v1/font  -> font_id=inter, ...
     * Наблюдатель на этом корне с notifyForDescendants=true ловит и .../v1/theme, и .../v1/font.
     */
    public static final String BASE = "content://" + AUTHORITY;
    public static final Uri FONT_URI = Uri.parse(BASE + "/v1/font");
    public static final Uri FILE_URI = Uri.parse(BASE + "/v1/font/file");
    public static final String SYSTEM_ID = "system";

    static final String FILE_NAME = "launcher_font.ttf";
    static final String K_OK = "lfont_ok";       // лончер ответил и его шрифт активен
    static final String K_ID = "lfont_id";
    static final String K_NAME = "lfont_name";
    static final String K_HASH = "lfont_hash";

    /** v4.3: не чаще одного binder-запроса к провайдеру лончера в секунду. */
    static final long MIN_INTERVAL_MS = 1000L;

    private static String tfHash;
    private static Typeface tfCache;
    private static long lastSyncAt;

    private LauncherFont() {
    }

    /**
     * Сверяет шрифт лончера с кэшем; при изменении копирует TTF в filesDir.
     * v4.3: троттлинг — если предыдущая проверка была меньше секунды назад, запрос не повторяем.
     * @return true, если состояние шрифта изменилось (нужно перерисовать виджет и настройки).
     */
    public static synchronized boolean sync(Context context) {
        return sync(context, false);
    }

    /**
     * То же, но с явным разрешением обойти троттлинг (ContentObserver лончера — там важна реакция сразу).
     */
    public static synchronized boolean sync(Context context, boolean force) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!force && lastSyncAt != 0L && now - lastSyncAt < MIN_INTERVAL_MS) {
            return false;
        }
        lastSyncAt = now;
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(Widget.PREF, 0);
        String oldId = sp.getString(K_ID, "");
        String oldHash = sp.getString(K_HASH, "");
        boolean oldOk = sp.getBoolean(K_OK, false);

        String id = null;
        String name = "";
        String hash = "";
        try {
            ContentResolver cr = app.getContentResolver();
            Cursor c = cr.query(FONT_URI, new String[]{"font_id", "font_name", "font_hash"}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        id = c.isNull(0) ? null : c.getString(0);
                        name = c.isNull(1) ? "" : c.getString(1);
                        hash = c.isNull(2) ? "" : c.getString(2);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Throwable t) {
            id = null; // лончера нет или провайдер закрыт
        }
        if (hash == null) {
            hash = "";
        }
        if (name == null) {
            name = "";
        }

        if (id == null || id.length() == 0) {
            // Провайдер не ответил — шрифт лончера не активен, кэш не трогаем.
            if (oldOk) {
                sp.edit().putBoolean(K_OK, false).apply();
                tfCache = null;
                tfHash = null;
                return true;
            }
            return false;
        }

        if (SYSTEM_ID.equals(id) || hash.length() == 0) {
            // Явный системный шрифт: копию убираем.
            deleteCache(app);
            boolean changed = !(oldOk && SYSTEM_ID.equals(oldId) && hash.equals(oldHash));
            sp.edit().putBoolean(K_OK, true).putString(K_ID, id)
                    .putString(K_NAME, name).putString(K_HASH, hash).apply();
            if (changed) {
                tfCache = null;
                tfHash = null;
            }
            return changed;
        }

        File dst = new File(app.getFilesDir(), FILE_NAME);
        boolean fresh = oldOk && hash.equals(oldHash) && dst.exists() && dst.length() > 0;
        if (fresh) {
            if (!id.equals(oldId) || !name.equals(sp.getString(K_NAME, ""))) {
                sp.edit().putString(K_ID, id).putString(K_NAME, name).apply();
            }
            return false;
        }
        if (copyFile(app, dst, hash)) {
            sp.edit().putBoolean(K_OK, true).putString(K_ID, id)
                    .putString(K_NAME, name).putString(K_HASH, hash).apply();
            tfCache = null;
            tfHash = null;
            return true;
        }
        // Файл недоступен/битый — системный шрифт по умолчанию (шрифт лончера не применяем).
        deleteCache(app);
        boolean changed = !(oldOk && id.equals(oldId) && "".equals(oldHash));
        sp.edit().putBoolean(K_OK, true).putString(K_ID, id)
                .putString(K_NAME, name).putString(K_HASH, "").apply();
        if (changed) {
            tfCache = null;
            tfHash = null;
        }
        return changed;
    }

    /**
     * @return Typeface лончера (или системный sans-serif, если лончер выбрал system);
     *         null — лончера нет/ошибка, вызывающий код берёт собственный шрифт приложения.
     */
    public static Typeface typeface(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(Widget.PREF, 0);
        if (!sp.getBoolean(K_OK, false)) {
            return null;
        }
        String id = sp.getString(K_ID, "");
        if (id == null || id.length() == 0) {
            return null;
        }
        if (SYSTEM_ID.equals(id)) {
            return Typeface.create("sans-serif", Typeface.NORMAL);
        }
        String hash = sp.getString(K_HASH, "");
        if (hash == null || hash.length() == 0) {
            return null;
        }
        if (tfCache != null && hash.equals(tfHash)) {
            return tfCache;
        }
        File f = new File(app.getFilesDir(), FILE_NAME);
        if (!f.exists() || f.length() == 0) {
            return null;
        }
        try {
            Typeface tf = Typeface.createFromFile(f);
            tfCache = tf;
            tfHash = hash;
            return tf;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Имя шрифта лончера (для отладки/логов), пусто — если лончера нет. */
    public static String fontName(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(Widget.PREF, 0);
        return sp.getBoolean(K_OK, false) ? sp.getString(K_NAME, "") : "";
    }

    private static void deleteCache(Context app) {
        File f = new File(app.getFilesDir(), FILE_NAME);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static boolean copyFile(Context app, File dst, String expectHash) {
        File tmp = new File(dst.getParentFile(), FILE_NAME + ".tmp");
        InputStream in = null;
        FileOutputStream out = null;
        try {
            ParcelFileDescriptor pfd = app.getContentResolver().openFileDescriptor(FILE_URI, "r");
            if (pfd == null) {
                return false;
            }
            in = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
            out = new FileOutputStream(tmp);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                md.update(buf, 0, n);
            }
            out.flush();
            out.close();
            out = null;
            if (tmp.length() == 0) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            if (expectHash != null && expectHash.length() > 0) {
                String got = hex(md.digest());
                if (!expectHash.equalsIgnoreCase(got)) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                    return false;
                }
            }
            if (dst.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dst.delete();
            }
            if (!tmp.renameTo(dst)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            return true;
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            sb.append(Character.forDigit((x >> 4) & 0xf, 16));
            sb.append(Character.forDigit(x & 0xf, 16));
        }
        return sb.toString();
    }
}
