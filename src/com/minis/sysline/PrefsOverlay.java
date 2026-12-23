package com.minis.sysline;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Обёртка над SharedPreferences с временными перекрытиями значений.
 * Нужна для живого предпросмотра: пока пользователь тянет слайдер, значения
 * НЕ пишутся в prefs (запись и refreshAll — только на отпускание).
 */
class PrefsOverlay implements SharedPreferences {

    private final SharedPreferences base;
    private final Map<String, Object> overrides = new HashMap<String, Object>();

    PrefsOverlay(SharedPreferences base) {
        this.base = base;
    }

    PrefsOverlay putInt(String key, int value) {
        overrides.put(key, Integer.valueOf(value));
        return this;
    }

    PrefsOverlay putString(String key, String value) {
        overrides.put(key, value);
        return this;
    }

    PrefsOverlay putBoolean(String key, boolean value) {
        overrides.put(key, Boolean.valueOf(value));
        return this;
    }

    PrefsOverlay remove(String key) {
        overrides.remove(key);
        return this;
    }

    PrefsOverlay clearOverrides() {
        overrides.clear();
        return this;
    }

    @Override
    public Map<String, ?> getAll() {
        return base.getAll();
    }

    @Override
    public String getString(String key, String defValue) {
        Object o = overrides.get(key);
        if (o instanceof String) {
            return (String) o;
        }
        return base.getString(key, defValue);
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defValues) {
        Object o = overrides.get(key);
        if (o instanceof Set) {
            Set<String> copy = new HashSet<String>();
            for (Object e : (Set<?>) o) {
                if (e instanceof String) {
                    copy.add((String) e);
                }
            }
            return copy;
        }
        return base.getStringSet(key, defValues);
    }

    @Override
    public int getInt(String key, int defValue) {
        Object o = overrides.get(key);
        if (o instanceof Integer) {
            return ((Integer) o).intValue();
        }
        return base.getInt(key, defValue);
    }

    @Override
    public long getLong(String key, long defValue) {
        Object o = overrides.get(key);
        if (o instanceof Long) {
            return ((Long) o).longValue();
        }
        return base.getLong(key, defValue);
    }

    @Override
    public float getFloat(String key, float defValue) {
        Object o = overrides.get(key);
        if (o instanceof Float) {
            return ((Float) o).floatValue();
        }
        return base.getFloat(key, defValue);
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        Object o = overrides.get(key);
        if (o instanceof Boolean) {
            return ((Boolean) o).booleanValue();
        }
        return base.getBoolean(key, defValue);
    }

    @Override
    public boolean contains(String key) {
        return overrides.containsKey(key) || base.contains(key);
    }

    @Override
    public Editor edit() {
        return base.edit();
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }
}
