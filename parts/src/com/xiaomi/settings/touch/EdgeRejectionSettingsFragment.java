/*
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.content.Intent;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragment;

import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SegmentedButtonPreference;

import org.lineageos.settings.Constants;
import org.lineageos.settings.R;

public class EdgeRejectionSettingsFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_LEVEL_CATEGORY = "edge_rejection_level_category";
    private static final String KEY_LEVEL_SUMMARY = "edge_rejection_level_summary";
    private static final String KEY_SHOW = "edge_rejection_show";

    private static final int[] LEVEL_SUMMARIES = {
        R.string.edge_rejection_level_small_summary,
        R.string.edge_rejection_level_default_summary,
        R.string.edge_rejection_level_large_summary,
    };

    private PreferenceCategory mLevelCategory;
    private SegmentedButtonPreference mLevelPref;
    private Preference mLevelSummary;
    private GripZoneOverlay mOverlay;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.edge_rejection_settings);

        MainSwitchPreference mainSwitch = findPreference(Constants.KEY_EDGE_REJECTION);
        mainSwitch.setOnPreferenceChangeListener(this);

        mLevelCategory = findPreference(KEY_LEVEL_CATEGORY);
        mLevelSummary = findPreference(KEY_LEVEL_SUMMARY);
        mLevelPref = findPreference(Constants.KEY_EDGE_REJECTION_LEVEL);
        mLevelPref.setUpButton(TouchUtils.LEVEL_SMALL,
                getString(R.string.edge_rejection_level_small), R.drawable.ic_edge_rejection_small);
        mLevelPref.setUpButton(TouchUtils.LEVEL_DEFAULT,
                getString(R.string.edge_rejection_level_default),
                R.drawable.ic_edge_rejection_default);
        mLevelPref.setUpButton(TouchUtils.LEVEL_LARGE,
                getString(R.string.edge_rejection_level_large), R.drawable.ic_edge_rejection_large);
        // Buttons start hidden in the layout; only the first three are used.
        for (int i = TouchUtils.LEVEL_SMALL; i <= TouchUtils.LEVEL_LARGE; i++) {
            mLevelPref.setButtonVisibility(i, true);
        }
        mLevelPref.setButtonVisibility(3, false);
        mLevelPref.setCheckedIndex(TouchUtils.getEdgeRejectionLevel(getContext()));
        mLevelPref.setOnButtonClickListener((group, checkedId, fromClick) -> {
            if (!fromClick) return;
            int level = group.indexOfChild(group.findViewById(checkedId));
            if (level < TouchUtils.LEVEL_SMALL || level > TouchUtils.LEVEL_LARGE) return;
            TouchUtils.setEdgeRejectionLevel(getContext(), level);
            updateLevelSummary(level);
            showZones();
        });

        findPreference(KEY_SHOW).setOnPreferenceClickListener(p -> {
            showZones();
            return true;
        });

        updateLevelSummary(TouchUtils.getEdgeRejectionLevel(getContext()));
        updateEnabled(mainSwitch.isChecked());
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mOverlay != null) mOverlay.hide();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (!Constants.KEY_EDGE_REJECTION.equals(preference.getKey())) {
            return false;
        }
        boolean enabled = (Boolean) newValue;
        TouchUtils.setEdgeRejectionEnabled(enabled);

        Intent serviceIntent = new Intent(getContext(), TouchOrientationService.class);
        if (enabled) {
            getContext().startService(serviceIntent);
        } else {
            getContext().stopService(serviceIntent);
            if (mOverlay != null) mOverlay.hide();
        }
        updateEnabled(enabled);
        if (enabled) {
            // The preference is stored after this returns; let the driver settle first.
            getView().post(this::showZones);
        }
        return true;
    }

    private void updateEnabled(boolean enabled) {
        mLevelCategory.setEnabled(enabled);
        for (int i = TouchUtils.LEVEL_SMALL; i <= TouchUtils.LEVEL_LARGE; i++) {
            mLevelPref.setButtonEnabled(i, enabled);
        }
    }

    private void updateLevelSummary(int level) {
        mLevelSummary.setSummary(LEVEL_SUMMARIES[level]);
    }

    private void showZones() {
        if (getActivity() == null) return;
        if (mOverlay == null) mOverlay = new GripZoneOverlay(getActivity());
        mOverlay.show();
    }
}
