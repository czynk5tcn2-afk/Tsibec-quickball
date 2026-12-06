package com.tsibec.quickball;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class BallTileService extends TileService {
    private BallPrefs prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (values, key) -> {
        if (BallPrefs.VISIBLE.equals(key)) refresh();
    };

    static void requestRefresh(Context context) {
        requestListeningState(context, new ComponentName(context, BallTileService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new BallPrefs(this);
        prefs.values.registerOnSharedPreferenceChangeListener(listener);
    }

    @Override public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override public void onTileAdded() {
        super.onTileAdded();
        requestRefresh(this);
    }

    @Override public void onClick() {
        super.onClick();
        if (BallService.connected() == null) {
            Intent settings = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 0, settings, PendingIntent.FLAG_IMMUTABLE));
                } else {
                    startActivityAndCollapse(settings);
                }
            } catch (RuntimeException e) {
                Ui.toast(this, "Unable to open Accessibility settings");
            }
            return;
        }
        prefs.set(BallPrefs.VISIBLE, !prefs.visible());
        refresh();
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean connected = BallService.connected() != null;
        tile.setState(connected && prefs.visible() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setSubtitle(connected ? (prefs.visible() ? "Visible" : "Hidden") : "Enable Accessibility");
        tile.updateTile();
    }

    @Override public void onDestroy() {
        prefs.values.unregisterOnSharedPreferenceChangeListener(listener);
        super.onDestroy();
    }
}
