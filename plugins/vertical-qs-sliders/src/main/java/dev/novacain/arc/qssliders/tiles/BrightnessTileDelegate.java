package dev.novacain.arc.qssliders.tiles;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.novacain.arc.sdk.components.PluginTileDelegate;

/**
 * Tile delegate for slot 0 (Brightness vertical slider).
 */
public final class BrightnessTileDelegate implements PluginTileDelegate {
    @Override
    public void onStartListening(TileService host) {
        Tile tile = host.getQsTile();
        if (tile == null) return;
        tile.setState(Tile.STATE_ACTIVE);
        tile.updateTile();
    }
}
