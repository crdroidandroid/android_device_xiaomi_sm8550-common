/*
 * Copyright (C) 2026 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hypercharge;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.Constants;
import org.lineageos.settings.utils.FileUtils;

/**
 * Boost charging, as on stock.
 *
 * mi_thermald limits the charge current from the skin temperature through the
 * tables of the active thermal profile. The value in charger_temp, in degrees,
 * is a margin on the table's first target temperature: steps with a target
 * inside it keep the current of the step before. Stock writes 8 while Boost
 * charging is on and 0 otherwise. The trigger temperatures do not move, so the
 * last steps still apply. Most profiles ignore the margin while the screen is on.
 *
 * mi_thermald watches the node itself, so a write on change and one at boot
 * are all it takes; nothing runs while charging.
 */
public final class HyperChargeUtils {
    private static final String TAG = "HyperChargeUtils";

    private static final String NODE_CHARGER_TEMP =
            "/sys/class/thermal/thermal_message/charger_temp";
    private static final String OFFSET_BOOST = "8";
    private static final String OFFSET_STANDARD = "0";
    // Charging speed limit of older versions; it never took effect
    private static final String KEY_LEGACY_LIMIT = "hypercharge_limit";

    private HyperChargeUtils() {}

    public static boolean isBoostEnabled(Context context) {
        try {
            return PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(Constants.KEY_HYPERCHARGE_STATUS, false);
        } catch (ClassCastException e) {
            return false;
        }
    }

    public static void setBoostEnabled(Context context, boolean enabled) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean(Constants.KEY_HYPERCHARGE_STATUS, enabled).apply();
        apply(enabled);
    }

    /** Write the saved mode to mi_thermald, at boot or if the node lost it. */
    public static void apply(Context context) {
        boolean enabled = isBoostEnabled(context);
        String current = FileUtils.readOneLine(NODE_CHARGER_TEMP);
        if (current == null || !current.trim().equals(offset(enabled))) {
            apply(enabled);
        }
    }

    private static void apply(boolean enabled) {
        if (!FileUtils.writeLine(NODE_CHARGER_TEMP, offset(enabled))) {
            Log.e(TAG, "Failed to set Boost charging " + (enabled ? "on" : "off"));
        }
    }

    private static String offset(boolean enabled) {
        return enabled ? OFFSET_BOOST : OFFSET_STANDARD;
    }

    /** Drop the charging speed limit preference of older versions. */
    public static void removeLegacyPreferences(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.contains(KEY_LEGACY_LIMIT)) {
            prefs.edit().remove(KEY_LEGACY_LIMIT).apply();
        }
    }
}
