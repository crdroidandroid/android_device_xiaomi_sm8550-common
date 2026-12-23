/*
 * Copyright (C) 2024 The LineageOS Project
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

package org.lineageos.settings.thermal;

import android.app.ActivityTaskManager;
import android.app.TaskStackListener;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.RemoteException;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;

public class ThermalService extends Service {

    private static final String TAG = "ThermalService";

    private volatile boolean mPerAppEnabled = false;
    private volatile boolean mInCall = false;
    private volatile boolean mScreenOn = true;
    private volatile String mCurrentApp = "";
    private ThermalUtils mThermalUtils;

    private BroadcastReceiver mIntentReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            switch (intent.getAction()) {
                case Intent.ACTION_SCREEN_OFF:
                    mScreenOn = false;
                    setThermalProfile();
                    break;
                case Intent.ACTION_SCREEN_ON:
                    mScreenOn = true;
                    setThermalProfile();
                    break;
            }
        }
    };

    @Override
    public void onCreate() {
        dlog("Creating service");
        mThermalUtils = ThermalUtils.getInstance(this);
        getSystemService(TelephonyManager.class)
                .registerTelephonyCallback(getMainExecutor(), mCallStateCallback);
        super.onCreate();
    }

    @Override
    public void onDestroy() {
        dlog("Destroying service");
        getSystemService(TelephonyManager.class).unregisterTelephonyCallback(mCallStateCallback);
        setPerAppEnabled(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        dlog("Starting service");
        setPerAppEnabled(mThermalUtils.isEnabled());
        setThermalProfile();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void registerReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        this.registerReceiver(mIntentReceiver, filter);
    }

    private void setPerAppEnabled(boolean enabled) {
        if (enabled == mPerAppEnabled) {
            return;
        }
        mPerAppEnabled = enabled;
        try {
            if (enabled) {
                mScreenOn = getSystemService(PowerManager.class).isInteractive();
                registerReceiver();
                ActivityTaskManager.getService().registerTaskStackListener(mTaskListener);
                updateCurrentApp();
            } else {
                unregisterReceiver(mIntentReceiver);
                ActivityTaskManager.getService().unregisterTaskStackListener(mTaskListener);
            }
        } catch (RemoteException e) {
            // Do nothing
        }
    }

    // Called from the main thread and from the binder threads of mTaskListener
    private synchronized void setThermalProfile() {
        if (mInCall) {
            mThermalUtils.setCallThermalProfile();
        } else if (mPerAppEnabled && mScreenOn) {
            mThermalUtils.setThermalProfile(mCurrentApp);
        } else {
            mThermalUtils.setDefaultThermalProfile();
        }
    }

    private boolean updateCurrentApp() {
        try {
            final ActivityTaskManager.RootTaskInfo focusedTask =
                    ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (focusedTask != null && focusedTask.topActivity != null) {
                ComponentName taskComponentName = focusedTask.topActivity;
                String foregroundApp = taskComponentName.getPackageName();
                if (!foregroundApp.equals(mCurrentApp)) {
                    mCurrentApp = foregroundApp;
                    return true;
                }
            }
        } catch (Exception e) {}
        return false;
    }

    private final TaskStackListener mTaskListener = new TaskStackListener() {
        @Override
        public void onTaskStackChanged() {
            if (updateCurrentApp()) {
                setThermalProfile();
            }
        }
    };

    private class CallStateCallback extends TelephonyCallback
            implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            // A second call ringing during a call does not end the first one
            if (state == TelephonyManager.CALL_STATE_RINGING) {
                return;
            }
            final boolean inCall = state == TelephonyManager.CALL_STATE_OFFHOOK;
            if (inCall != mInCall) {
                mInCall = inCall;
                setThermalProfile();
            }
        }
    }

    private final CallStateCallback mCallStateCallback = new CallStateCallback();

    private static void dlog(String msg) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, msg);
        }
    }
}
