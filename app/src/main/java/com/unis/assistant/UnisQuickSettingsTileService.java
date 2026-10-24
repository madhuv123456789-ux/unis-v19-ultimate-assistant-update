package com.unis.assistant;

import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Quick Settings entry point for UNIS Live Conversation. */
public final class UnisQuickSettingsTileService extends TileService {
    private static final String TAG = "UNIS-QuickTile";
    private static final String PREFS = "unis_prefs";
    private static final String LIVE_MODE = "quick_tile_live_mode";

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(LIVE_MODE, false));
    }

    @Override
    @SuppressLint("StartActivityAndCollapseDeprecated")
    public void onClick() {
        super.onClick();
        boolean active = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(LIVE_MODE, false);
        boolean next = !active;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(LIVE_MODE, next).apply();
        Log.i(TAG, "UNIS/LIVE: Quick Settings tile toggled active=" + next);
        updateTile(next);

        Intent request = new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP |
                Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra("quick_tile_live_mode", next);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    request,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapse(request);
            }
        } catch (Exception e) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(LIVE_MODE, active)
                .apply();
            updateTile(active);
            Log.w(TAG, "UNIS/LIVE: unable to start overlay assistant from Quick Settings", e);
        }
    }

    private void updateTile(boolean active) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel("UNIS Live");
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setIcon(Icon.createWithResource(this, R.drawable.app_logo));
        tile.updateTile();
    }
}