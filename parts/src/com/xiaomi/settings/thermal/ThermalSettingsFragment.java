/**
 * Copyright (C) 2020 The LineageOS Project
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lineageos.settings.thermal;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragment;

import com.android.settingslib.applications.AppUtils;
import com.android.settingslib.applications.ApplicationsState;
import com.android.settingslib.widget.MainSwitchPreference;

import org.lineageos.settings.R;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ThermalSettingsFragment extends PreferenceFragment
        implements ApplicationsState.Callbacks {

    private static final String THERMAL_ENABLE_KEY = "thermal_enable";
    private static final String THERMAL_APPS_KEY = "thermal_apps";

    // Indexed by the ThermalUtils.STATE_* values
    private static final int[] STATE_LABELS = {
            R.string.thermal_default,
            R.string.thermal_benchmark,
            R.string.thermal_browser,
            R.string.thermal_camera,
            R.string.thermal_dialer,
            R.string.thermal_gaming,
            R.string.thermal_navigation,
            R.string.thermal_streaming,
            R.string.thermal_video,
    };

    private ApplicationsState mApplicationsState;
    private ApplicationsState.Session mSession;
    private LauncherAppFilter mAppFilter;

    private ThermalUtils mThermalUtils;
    private PreferenceCategory mAppsCategory;
    private CharSequence[] mStateEntries;
    private CharSequence[] mStateValues;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mIconLoader = Executors.newSingleThreadExecutor();

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.thermal_settings);

        mThermalUtils = ThermalUtils.getInstance(getActivity());
        mAppsCategory = findPreference(THERMAL_APPS_KEY);

        mStateEntries = new CharSequence[STATE_LABELS.length];
        mStateValues = new CharSequence[STATE_LABELS.length];
        for (int i = 0; i < STATE_LABELS.length; i++) {
            mStateEntries[i] = getString(STATE_LABELS[i]);
            mStateValues[i] = String.valueOf(i);
        }

        MainSwitchPreference mainSwitch = findPreference(THERMAL_ENABLE_KEY);
        mainSwitch.setChecked(mThermalUtils.isEnabled());
        mainSwitch.addOnSwitchChangeListener((switchView, isChecked) -> {
            mThermalUtils.setEnabled(isChecked);
            mAppsCategory.setVisible(isChecked);
        });
        mAppsCategory.setVisible(mThermalUtils.isEnabled());
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mApplicationsState = ApplicationsState.getInstance(getActivity().getApplication());
        mSession = mApplicationsState.newSession(this);
        mAppFilter = new LauncherAppFilter(getActivity().getPackageManager());
    }

    @Override
    public void onResume() {
        super.onResume();
        mSession.onResume();
        rebuild();
    }

    @Override
    public void onPause() {
        mSession.onPause();
        super.onPause();
    }

    @Override
    public void onDestroy() {
        mIconLoader.shutdownNow();
        mMainHandler.removeCallbacksAndMessages(null);
        mSession.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onPackageListChanged() {
        mAppFilter.update();
        rebuild();
    }

    @Override
    public void onRebuildComplete(ArrayList<ApplicationsState.AppEntry> entries) {
        if (entries != null) {
            showApps(entries);
        }
    }

    @Override
    public void onLoadEntriesCompleted() {
        rebuild();
    }

    @Override
    public void onPackageIconChanged() {
    }

    @Override
    public void onPackageSizeChanged(String packageName) {
    }

    @Override
    public void onAllSizesComputed() {
    }

    @Override
    public void onLauncherInfoChanged() {
    }

    @Override
    public void onRunningStateChanged(boolean running) {
    }

    /** Loads the icon off the main thread; SettingsLib caches it for the next visit. */
    private void loadIcon(ListPreference pref, ApplicationsState.AppEntry entry) {
        final Context context = getContext().getApplicationContext();
        mIconLoader.execute(() -> {
            final Drawable icon = AppUtils.getIcon(context, entry);
            mMainHandler.post(() -> pref.setIcon(icon));
        });
    }

    private void rebuild() {
        mSession.rebuild(mAppFilter, ApplicationsState.ALPHA_COMPARATOR);
    }

    private void showApps(List<ApplicationsState.AppEntry> entries) {
        final Context context = getPreferenceManager().getContext();
        final Set<String> listed = new HashSet<>();

        for (int i = 0; i < entries.size(); i++) {
            final ApplicationsState.AppEntry entry = entries.get(i);
            final String packageName = entry.info.packageName;
            listed.add(packageName);

            ListPreference pref = mAppsCategory.findPreference(packageName);
            if (pref == null) {
                pref = new ListPreference(context);
                pref.setKey(packageName);
                pref.setIconSpaceReserved(true);
                pref.setPersistent(false);
                pref.setTitle(entry.label);
                pref.setDialogTitle(entry.label);
                pref.setEntries(mStateEntries);
                pref.setEntryValues(mStateValues);
                pref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
                pref.setOnPreferenceChangeListener((preference, newValue) -> {
                    mThermalUtils.writePackage(packageName,
                            Integer.parseInt((String) newValue));
                    return true;
                });
                mAppsCategory.addPreference(pref);
                loadIcon(pref, entry);
            }
            pref.setOrder(i);
            pref.setValue(String.valueOf(mThermalUtils.getStateForPackage(packageName)));
        }

        // Drop apps that were uninstalled or lost their launcher entry
        for (int i = mAppsCategory.getPreferenceCount() - 1; i >= 0; i--) {
            if (!listed.contains(mAppsCategory.getPreference(i).getKey())) {
                mAppsCategory.removePreference(mAppsCategory.getPreference(i));
            }
        }
    }

    /** Lists apps with a launcher entry, which are the ones that come to the foreground. */
    private static class LauncherAppFilter implements ApplicationsState.AppFilter {
        private final PackageManager mPackageManager;
        private final Set<String> mLauncherPackages = new HashSet<>();

        LauncherAppFilter(PackageManager packageManager) {
            mPackageManager = packageManager;
            update();
        }

        void update() {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolveInfos = mPackageManager.queryIntentActivities(intent, 0);
            synchronized (mLauncherPackages) {
                mLauncherPackages.clear();
                for (ResolveInfo info : resolveInfos) {
                    mLauncherPackages.add(info.activityInfo.packageName);
                }
            }
        }

        @Override
        public void init() {
        }

        @Override
        public boolean filterApp(ApplicationsState.AppEntry entry) {
            synchronized (mLauncherPackages) {
                return mLauncherPackages.contains(entry.info.packageName);
            }
        }
    }
}
