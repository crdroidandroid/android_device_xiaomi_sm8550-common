/*
 * Copyright (C) 2025 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lineageos.settings.autohbm;

import android.app.KeyguardManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.preference.PreferenceManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.lineageos.settings.Constants;
import org.lineageos.settings.utils.FileUtils;

public class AutoHbmService extends Service {

    // Full scale of the backlight node; the panel's normal range ends at 2047
    // and everything above it is HBM.
    private static final String NODE_MAX_BRIGHTNESS =
            "/sys/class/backlight/panel0-backlight/max_brightness";
    private static final int DEFAULT_MAX_BRIGHTNESS = 4095;
    private static final int FALLBACK_BRIGHTNESS = 200;
    private static boolean mAutoHbmActive = false;
    private ExecutorService mExecutorService;

    private SensorManager mSensorManager;
    private Sensor mLightSensor;
    private KeyguardManager mKeyguardManager;

    private SharedPreferences mSharedPrefs;
    private int mMaxBrightness = DEFAULT_MAX_BRIGHTNESS;
    // Backlight value the framework had set before HBM was forced
    private int mBrightnessBeforeHbm = FALLBACK_BRIGHTNESS;

    public void activateLightSensorRead() {
        submit(() -> {
            mSensorManager = (SensorManager) getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
            mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
            mSensorManager.registerListener(mSensorEventListener, mLightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        });
    }

    public void deactivateLightSensorRead() {
        if (mSensorManager != null) {
            mSensorManager.unregisterListener(mSensorEventListener);
        }
        // Only undo HBM if we actually enabled it; otherwise this would write a stale
        // fallback brightness to the panel in the middle of the screen-off transition.
        if (mAutoHbmActive) {
            mAutoHbmActive = false;
            restoreBrightness();
        }
    }

    private void setBrightnessDirectly(int brightness) {
        FileUtils.writeLine(Constants.NODE_BRIGHTNESS, String.valueOf(brightness));
    }

    /*
     * The framework only writes the backlight when its own brightness changes, so
     * put back the value it had set, in both manual and automatic mode. If it
     * changed the brightness while HBM was forced, the node already holds its new
     * value and HBM was re-armed from that value.
     */
    private void restoreBrightness() {
        setBrightnessDirectly(mBrightnessBeforeHbm > 0 ? mBrightnessBeforeHbm : FALLBACK_BRIGHTNESS);
    }

    private static int readInt(String node, int fallback) {
        String value = FileUtils.readOneLine(node);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private boolean isCurrentlyEnabled() {
        return readInt(Constants.NODE_BRIGHTNESS, 0) == mMaxBrightness;
    }

    SensorEventListener mSensorEventListener = new SensorEventListener() {
        private boolean mCrossedThreshold = false;
        private long mCrossedThresholdTime = 0;
        private long mLastTriggerTime = 0;

        @Override
        public void onSensorChanged(SensorEvent event) {
            float lux = event.values[0];
            boolean keyguardShowing = mKeyguardManager.isKeyguardLocked();
            int luxThreshold = mSharedPrefs.getInt(Constants.KEY_AUTO_HBM_THRESHOLD, 20000);
            int timeToEnableHbm = mSharedPrefs.getInt(Constants.KEY_AUTO_HBM_ENABLE_TIME, 0);
            int timeToDisableHbm = mSharedPrefs.getInt(Constants.KEY_AUTO_HBM_DISABLE_TIME, 1);

            if (lux > luxThreshold) {
                if (!mCrossedThreshold) {
                    mCrossedThreshold = true;
                    mCrossedThresholdTime = System.currentTimeMillis();
                } else {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - mCrossedThresholdTime >= timeToEnableHbm * 1000 && (!mAutoHbmActive || !isCurrentlyEnabled()) && !keyguardShowing) {
                        mAutoHbmActive = true;
                        saveCurrentBrightness();
                        setBrightnessDirectly(mMaxBrightness);
                        mLastTriggerTime = currentTime;
                    }
                }
            } else {
                mCrossedThreshold = false;

                if (mAutoHbmActive) {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - mLastTriggerTime >= timeToDisableHbm * 1000) {
                        mAutoHbmActive = false;
                        restoreBrightness();
                    }
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // do nothing
        }
    };

    private void saveCurrentBrightness() {
        int brightness = readInt(Constants.NODE_BRIGHTNESS, FALLBACK_BRIGHTNESS);
        // Never remember the forced HBM level itself as the value to go back to
        if (brightness != mMaxBrightness) {
            mBrightnessBeforeHbm = brightness;
        }
    }

    private BroadcastReceiver mScreenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getAction().equals(Intent.ACTION_SCREEN_ON)) {
                activateLightSensorRead();
            } else if (intent.getAction().equals(Intent.ACTION_SCREEN_OFF)) {
                deactivateLightSensorRead();
            }
        }
    };

    @Override
    public void onCreate() {
        mExecutorService = Executors.newSingleThreadExecutor();
        IntentFilter screenStateFilter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screenStateFilter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(mScreenStateReceiver, screenStateFilter);
        mSharedPrefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        mKeyguardManager = getSystemService(KeyguardManager.class);
        mMaxBrightness = readInt(NODE_MAX_BRIGHTNESS, DEFAULT_MAX_BRIGHTNESS);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm.isInteractive()) {
            activateLightSensorRead();
        }
    }

    private Future<?> submit(Runnable runnable) {
        return mExecutorService.submit(runnable);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        unregisterReceiver(mScreenStateReceiver);
        deactivateLightSensorRead();
        if (mExecutorService != null) {
            mExecutorService.shutdownNow();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
