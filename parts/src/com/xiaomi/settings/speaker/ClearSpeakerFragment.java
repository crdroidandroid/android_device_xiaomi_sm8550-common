/*
 * Copyright (C) 2020 Paranoid Android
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

package org.lineageos.settings.speaker;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.preference.PreferenceFragment;

import com.android.settingslib.widget.ButtonPreference;

import org.lineageos.settings.R;

import java.io.IOException;

public class ClearSpeakerFragment extends PreferenceFragment {

    private static final String TAG = ClearSpeakerFragment.class.getSimpleName();

    private static final String PREF_CLEAR_SPEAKER = "clear_speaker_button";
    private static final long PLAY_DURATION_MS = 30000;

    private AudioManager mAudioManager;
    private Handler mHandler;
    private MediaPlayer mMediaPlayer;
    private ButtonPreference mClearSpeakerPref;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.clear_speaker_settings);

        mHandler = new Handler(Looper.getMainLooper());
        mAudioManager = getContext().getSystemService(AudioManager.class);

        mClearSpeakerPref = findPreference(PREF_CLEAR_SPEAKER);
        mClearSpeakerPref.setOnClickListener(v -> {
            if (mMediaPlayer != null) {
                stopPlaying();
            } else if (startPlaying()) {
                mHandler.postDelayed(this::stopPlaying, PLAY_DURATION_MS);
            }
        });
    }

    @Override
    public void onStop() {
        super.onStop();
        stopPlaying();
    }

    private boolean startPlaying() {
        releasePlayer();
        mAudioManager.setParameters("status_earpiece_clean=on");
        getActivity().setVolumeControlStream(AudioManager.STREAM_MUSIC);
        mMediaPlayer = new MediaPlayer();
        mMediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        mMediaPlayer.setLooping(true);
        try (AssetFileDescriptor file = getResources().openRawResourceFd(R.raw.clear_speaker_sound)) {
            mMediaPlayer.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            mMediaPlayer.setVolume(1.0f, 1.0f);
            mMediaPlayer.prepare();
            mMediaPlayer.start();
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Failed to play speaker clean sound!", e);
            releasePlayer();
            mAudioManager.setParameters("status_earpiece_clean=off");
            return false;
        }
        mClearSpeakerPref.setTitle(getString(R.string.clear_speaker_stop));
        return true;
    }

    private void stopPlaying() {
        mHandler.removeCallbacksAndMessages(null);
        if (mMediaPlayer == null) {
            return;
        }
        releasePlayer();
        mAudioManager.setParameters("status_earpiece_clean=off");
        mClearSpeakerPref.setTitle(getString(R.string.clear_speaker_start));
    }

    private void releasePlayer() {
        if (mMediaPlayer == null) {
            return;
        }
        // Release even when playback never started or already stopped
        try {
            mMediaPlayer.stop();
        } catch (IllegalStateException e) {
            // Not started; nothing to stop
        }
        mMediaPlayer.release();
        mMediaPlayer = null;
    }
}
