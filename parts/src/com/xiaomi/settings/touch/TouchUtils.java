/*
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.Constants;
import org.lineageos.settings.utils.FileUtils;

public class TouchUtils {

    private static final String TAG = "XiaomiTouchUtils";
    private static final boolean DEBUG = false;

    public static final int LEVEL_SMALL = 0;
    public static final int LEVEL_DEFAULT = 1;
    public static final int LEVEL_LARGE = 2;

    /* Zone size per level, in percent of the device's default zones. */
    private static final int[] LEVEL_SIZE_PERCENT = {50, 100, 170};

    /**
     * Toggles the grip rejection feature by writing to its sysfs node.
     * @param enabled true to enable grip rejection, false to disable.
     */
    public static void setEdgeRejectionEnabled(boolean enabled) {
        String value = enabled ? "1" : "0";
        if (DEBUG) Log.d(TAG, "Setting edge rejection to: " + value);

        if (FileUtils.fileExists(Constants.NODE_GRIP_REJECTION)) {
            FileUtils.writeLine(Constants.NODE_GRIP_REJECTION, value);
        } else {
            Log.e(TAG, "Sysfs node for grip rejection not found at: " + Constants.NODE_GRIP_REJECTION);
        }
    }

    public static int getEdgeRejectionLevel(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int level = prefs.getInt(Constants.KEY_EDGE_REJECTION_LEVEL, LEVEL_DEFAULT);
        return level >= LEVEL_SMALL && level <= LEVEL_LARGE ? level : LEVEL_DEFAULT;
    }

    /** Stores the rejection area size and applies it to the touchscreen. */
    public static void setEdgeRejectionLevel(Context context, int level) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(Constants.KEY_EDGE_REJECTION_LEVEL, level).apply();
        applyEdgeRejectionLevel(level);
    }

    /** Writes the zone sizes for a level; the driver ignores unchanged values. */
    public static void applyEdgeRejectionLevel(int level) {
        if (level < LEVEL_SMALL || level > LEVEL_LARGE) level = LEVEL_DEFAULT;
        int percent = LEVEL_SIZE_PERCENT[level];
        if (DEBUG) Log.d(TAG, "Setting edge rejection size to " + percent + "%");

        if (!FileUtils.fileExists(Constants.NODE_GRIP_EDGE_SIZE)) {
            Log.w(TAG, "Touch driver does not support edge rejection sizes");
            return;
        }
        FileUtils.writeLine(Constants.NODE_GRIP_EDGE_SIZE, percent);
        FileUtils.writeLine(Constants.NODE_GRIP_CORNER_SIZE, percent);
    }
}
