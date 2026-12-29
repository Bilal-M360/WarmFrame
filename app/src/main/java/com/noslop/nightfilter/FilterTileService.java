package com.noslop.nightfilter;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Optional one-tap Quick Settings tile (pull down the shade twice). */
public class FilterTileService extends TileService {

    static void requestUpdate(Context c) {
        try {
            TileService.requestListeningState(c, new ComponentName(c, FilterTileService.class));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onStartListening() {
        refresh();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onClick() {
        if (!FilterService.canFilter(this)) {
            Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
            } else {
                startActivityAndCollapse(i);
            }
            return;
        }
        FilterService.start(this, FilterService.ACTION_TOGGLE);
        // Show the expected state immediately; the service confirms it a moment later.
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Prefs.isOn(this) ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
            t.updateTile();
        }
    }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Prefs.isOn(this);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(getString(R.string.tile_label));
        if (Build.VERSION.SDK_INT >= 29) {
            t.setSubtitle(on ? Prefs.intensity(this) + "%" : "Off");
        }
        t.updateTile();
    }
}
