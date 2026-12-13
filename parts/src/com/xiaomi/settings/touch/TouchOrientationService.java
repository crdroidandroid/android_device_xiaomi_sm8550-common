/*
 * Copyright (C) 2023 Paranoid Android
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import android.view.Display;
import android.view.IRotationWatcher;
import android.view.IWindowManager;
import android.view.WindowManagerGlobal;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.Constants;
import org.lineageos.settings.utils.FileUtils;

/**
 * Tells the touch driver the display rotation, which selects the grip
 * rejection zones. Only rotation changes wake it: no display, refresh rate
 * or screen state events.
 */
public class TouchOrientationService extends Service {

    private static final String TAG = "XiaomiPartsTouchOrientationService";
    private static final boolean DEBUG = false;

    private IWindowManager mWindowManager;
    private boolean mWatching;

    private final IRotationWatcher mRotationWatcher = new IRotationWatcher.Stub() {
        @Override
        public void onRotationChanged(int rotation) {
            updateOrientation(rotation);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mWindowManager = WindowManagerGlobal.getWindowManagerService();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        if (!prefs.getBoolean(Constants.KEY_EDGE_REJECTION, true)) {
            if (DEBUG) Log.d(TAG, "Edge rejection is disabled, stopping service.");
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!mWatching && mWindowManager != null) {
            try {
                // Returns the current rotation, so this also syncs the driver.
                updateOrientation(mWindowManager.watchRotation(mRotationWatcher,
                        Display.DEFAULT_DISPLAY));
                mWatching = true;
            } catch (RemoteException e) {
                Log.e(TAG, "Failed to watch display rotation", e);
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mWatching) {
            try {
                mWindowManager.removeRotationWatcher(mRotationWatcher);
            } catch (RemoteException e) {
                // system_server is gone; nothing left to unregister from.
            }
            mWatching = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /*
     * Compare against the driver rather than a cached value: the driver
     * starts in portrait again whenever it is reloaded.
     */
    private synchronized void updateOrientation(int rotation) {
        String current = FileUtils.readOneLine(Constants.NODE_PANEL_ORIENTATION);
        if (current != null && current.trim().equals(Integer.toString(rotation))) {
            return;
        }
        if (DEBUG) Log.d(TAG, "Rotation " + rotation + ", driver had " + current);
        if (!FileUtils.writeLine(Constants.NODE_PANEL_ORIENTATION, rotation)) {
            Log.e(TAG, "Failed to write orientation " + rotation);
        }
    }
}
