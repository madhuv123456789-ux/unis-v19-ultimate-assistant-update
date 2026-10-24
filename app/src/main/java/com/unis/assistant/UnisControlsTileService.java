package com.unis.assistant;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Opens the UNIS command overlay from the Android Quick Settings shade. */
public final class UnisControlsTileService extends TileService {
    private static final String TAG = "UNIS-ControlsTile";

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel("UNIS Controls");
        tile.setState(Tile.STATE_INACTIVE);
        tile.setIcon(Icon.createWithResource(this, R.drawable.app_logo));
        tile.updateTile();
    }

    @Override
    @SuppressLint("StartActivityAndCollapseDeprecated")
    public void onClick() {
        super.onClick();
        Intent request = new Intent(this, OverlayService.class)
                .putExtra("show_overlay", true)
                .putExtra("start_command", true)
                .putExtra("quick_tile_controls", true)
                .putExtra("voice_assist_source", "quick_settings");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(request);
            } else {
                startService(request);
            }
            Log.i(TAG, "UNIS system controls opened from Quick Settings via overlay service");
        } catch (Exception e) {
            Log.w(TAG, "Unable to open UNIS system controls via overlay", e);
        }
    }
}
