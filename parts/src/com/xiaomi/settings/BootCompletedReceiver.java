/*
 * Copyright (C) 2023 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.UserHandle;
import android.util.Log;
import android.view.Display;
import android.view.Display.HdrCapabilities;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.autohbm.AutoHbmFragment;
import org.lineageos.settings.hypercharge.HyperChargeUtils;
import org.lineageos.settings.thermal.ThermalService;
import org.lineageos.settings.thermal.ThermalUtils;
import org.lineageos.settings.touch.TouchOrientationService;
import org.lineageos.settings.touch.TouchUtils;

public class BootCompletedReceiver extends BroadcastReceiver {
    private static final String TAG = "XiaomiParts";
    private static final boolean DEBUG = false;

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (!intent.getAction().equals(Intent.ACTION_BOOT_COMPLETED)) {
            return;
        }
        if (DEBUG) Log.d(TAG, "Received boot completed intent");
            
        PreferenceManager.setDefaultValues(context, R.xml.hypercharge_settings, false);
        try {
            ThermalUtils thermalUtils = ThermalUtils.getInstance(context);
            if (thermalUtils.isEnabled()) {
                Intent thermalServiceIntent = new Intent(context, ThermalService.class);
                context.startService(thermalServiceIntent);
                if (DEBUG) Log.d(TAG, "Started ThermalService");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to start ThermalService", e);
        }

        try {
            AutoHbmFragment.toggleAutoHbmService(context);
        } catch (Exception e) {
            Log.e(TAG, "Failed to start the Auto HBM service", e);
        }

        try {
            HyperChargeUtils.removeLegacyPreferences(context);
            HyperChargeUtils.apply(context);
        } catch (Exception e) {
            Log.e(TAG, "Failed to restore Boost charging", e);
        }

        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            boolean isEdgeRejectionEnabled = prefs.getBoolean(Constants.KEY_EDGE_REJECTION, true);
            if (DEBUG) Log.d(TAG, "Setting initial edge rejection state to: " + isEdgeRejectionEnabled);
            TouchUtils.applyEdgeRejectionLevel(TouchUtils.getEdgeRejectionLevel(context));
            TouchUtils.setEdgeRejectionEnabled(isEdgeRejectionEnabled);

            if (isEdgeRejectionEnabled) {
                if (DEBUG) Log.d(TAG, "Edge rejection is enabled, starting TouchOrientationService.");
                context.startServiceAsUser(new Intent(context, TouchOrientationService.class), UserHandle.CURRENT);
            } else {
                if (DEBUG) Log.d(TAG, "Edge rejection is disabled, TouchOrientationService will not be started.");
            }

        } catch (Exception e) {
            Log.e(TAG, "Failed to set initial edge rejection state or start service", e);
        }

        // The panel supports Dolby Vision, but the display HAL does not report it
        final DisplayManager displayManager = context.getSystemService(DisplayManager.class);
        displayManager.overrideHdrTypes(Display.DEFAULT_DISPLAY,
                new int[] {HdrCapabilities.HDR_TYPE_DOLBY_VISION, HdrCapabilities.HDR_TYPE_HDR10,
                        HdrCapabilities.HDR_TYPE_HLG, HdrCapabilities.HDR_TYPE_HDR10_PLUS});
    }
}