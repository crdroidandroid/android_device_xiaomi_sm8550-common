/*
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.hypercharge;

import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragment;
import androidx.preference.PreferenceManager;

import com.android.settingslib.widget.MainSwitchPreference;

import org.lineageos.settings.Constants;
import org.lineageos.settings.R;

public class HyperChargeSettingsFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener {

    private MainSwitchPreference mMainSwitch;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        HyperChargeUtils.removeLegacyPreferences(getContext());
        addPreferencesFromResource(R.xml.hypercharge_settings);

        mMainSwitch = findPreference(Constants.KEY_HYPERCHARGE_STATUS);
        mMainSwitch.setChecked(HyperChargeUtils.isBoostEnabled(getContext()));
        mMainSwitch.setOnPreferenceChangeListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        // The tile may have changed the mode while the page was in the background
        mMainSwitch.setChecked(HyperChargeUtils.isBoostEnabled(getContext()));
        PreferenceManager.getDefaultSharedPreferences(getContext())
                .registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        PreferenceManager.getDefaultSharedPreferences(getContext())
                .unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        HyperChargeUtils.setBoostEnabled(getContext(), (Boolean) newValue);
        return true;
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (Constants.KEY_HYPERCHARGE_STATUS.equals(key)) {
            mMainSwitch.setChecked(HyperChargeUtils.isBoostEnabled(getContext()));
        }
    }
}
