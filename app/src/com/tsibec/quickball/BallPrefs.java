package com.tsibec.quickball;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class BallPrefs {
    static final String VISIBLE = "visible";
    static final String KEYBOARD = "keyboard";
    static final String IDLE = "idle";
    static final String HIDE_RECENTS = "hideRecents";
    static final String HIDDEN_APPS = "hiddenApps";
    static final String POWER_DONE = "powerDone";
    static final String RECENTS_DONE = "recentsDone";
    private static final String LEFT = "left";
    private static final String POSITION = "position";
    final SharedPreferences values;

    BallPrefs(Context context) {
        values = context.getSharedPreferences("quickball", Context.MODE_PRIVATE);
    }

    boolean visible() { return values.getBoolean(VISIBLE, true); }
    boolean keyboard() { return values.getBoolean(KEYBOARD, true); }
    boolean idle() { return values.getBoolean(IDLE, true); }
    boolean hideRecents() { return values.getBoolean(HIDE_RECENTS, true); }
    boolean left() { return values.getBoolean(LEFT, false); }
    float position() { return Math.max(0, Math.min(1, values.getFloat(POSITION, .43f))); }

    Set<String> hiddenApps() {
        return new HashSet<>(values.getStringSet(HIDDEN_APPS, Collections.emptySet()));
    }

    void setHidden(String packageName, boolean hidden) {
        Set<String> packages = hiddenApps();
        if (hidden) packages.add(packageName);
        else packages.remove(packageName);
        values.edit().putStringSet(HIDDEN_APPS, packages).apply();
    }

    void setPosition(boolean left, float position) {
        values.edit().putBoolean(LEFT, left).putFloat(POSITION, position).apply();
    }

    void set(String key, boolean value) { values.edit().putBoolean(key, value).apply(); }

    static boolean accessibilityEnabled(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName service = new ComponentName(context, BallService.class);
        for (String entry : enabled.split(":")) {
            if (service.equals(ComponentName.unflattenFromString(entry))) return true;
        }
        return false;
    }
}
