/*
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hypercharge;

import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.lineageos.settings.R;

public class HyperChargeTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        HyperChargeUtils.setBoostEnabled(this, !HyperChargeUtils.isBoostEnabled(this));
        updateTile();
    }

    private void updateTile() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        final boolean boost = HyperChargeUtils.isBoostEnabled(this);
        tile.setLabel(getString(R.string.hypercharge_tile_label));
        tile.setSubtitle(getString(boost ? R.string.hypercharge_mode_boost
                : R.string.hypercharge_mode_standard));
        tile.setStateDescription(tile.getSubtitle());
        tile.setIcon(Icon.createWithResource(this, boost ? R.drawable.ic_qs_charging_boost
                : R.drawable.ic_qs_charging_standard));
        tile.setState(boost ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
