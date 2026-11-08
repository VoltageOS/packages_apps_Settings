/*
 * Copyright (C) 2026 VoltageOS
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

package com.android.settings.tracker;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

/**
 * Everything that changes what happens to this app, in one card: the three choices (follow the
 * system setting, never block, block) and, only while blocking applies, the two ways out of a
 * broken app. Strict is not offered here — it is the only profile that can break an app, and it
 * stays in the hub.
 */
public class TrackerAppProtectionPreference extends Preference {

    public static final int PROFILE_SYSTEM = 0;
    public static final int PROFILE_NEVER = 1;
    public static final int PROFILE_BLOCK = 2;

    /** Receives one of the three constants above. */
    public interface OnProfileSelectedListener {
        void onProfileSelected(int choice);
    }

    private int mChoice = PROFILE_SYSTEM;
    private OnProfileSelectedListener mListener;
    private boolean mPaused;
    private boolean mRecoveryVisible;
    private CharSequence mRecoveryState;
    private Runnable mOnPause;
    private Runnable mOnRestart;

    public TrackerAppProtectionPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_app_protection);
        setSelectable(false);
        setPersistent(false);
    }

    public void setChoice(int choice) {
        mChoice = choice;
        notifyChanged();
    }

    public void setOnProfileSelectedListener(OnProfileSelectedListener listener) {
        mListener = listener;
    }

    public void setActions(Runnable onPause, Runnable onRestart) {
        mOnPause = onPause;
        mOnRestart = onRestart;
        notifyChanged();
    }

    /** @param state the pause countdown, or null when the pause is not in force. */
    public void setRecovery(boolean visible, boolean paused, CharSequence state) {
        mRecoveryVisible = visible;
        mPaused = paused;
        mRecoveryState = state;
        notifyChanged();
    }

    private static int buttonId(int choice) {
        switch (choice) {
            case PROFILE_NEVER:
                return R.id.protection_never;
            case PROFILE_BLOCK:
                return R.id.protection_block;
            default:
                return R.id.protection_system;
        }
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final MaterialButtonToggleGroup group =
                (MaterialButtonToggleGroup) holder.findViewById(R.id.protection_group);
        if (group == null) {
            return;
        }
        final int checked = buttonId(mChoice);
        if (group.getCheckedButtonId() != checked) {
            group.check(checked);
        }
        bindButton(group, holder, R.id.protection_system, PROFILE_SYSTEM);
        bindButton(group, holder, R.id.protection_never, PROFILE_NEVER);
        bindButton(group, holder, R.id.protection_block, PROFILE_BLOCK);

        final View recovery = holder.findViewById(R.id.protection_recovery);
        if (recovery != null) {
            recovery.setVisibility(mRecoveryVisible ? View.VISIBLE : View.GONE);
        }
        if (!mRecoveryVisible) {
            return;
        }
        final TextView state = (TextView) holder.findViewById(R.id.protection_recovery_state);
        if (state != null) {
            state.setText(mRecoveryState);
            state.setVisibility(mRecoveryState == null ? View.GONE : View.VISIBLE);
        }
        final MaterialButton pause = (MaterialButton) holder.findViewById(R.id.protection_pause);
        if (pause != null) {
            pause.setText(mPaused ? R.string.tracker_app_resume_button
                    : R.string.tracker_app_pause_button);
            pause.setOnClickListener(mOnPause == null ? null : v -> mOnPause.run());
        }
        final MaterialButton restart =
                (MaterialButton) holder.findViewById(R.id.protection_restart);
        if (restart != null) {
            restart.setOnClickListener(mOnRestart == null ? null : v -> mOnRestart.run());
        }
    }

    private void bindButton(MaterialButtonToggleGroup group, PreferenceViewHolder holder,
            int id, int choice) {
        final MaterialButton button = (MaterialButton) holder.findViewById(id);
        if (button == null) {
            return;
        }
        // MaterialButton truncates at one line by default; at 200% text it needs two.
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setEllipsize(null);
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(v -> {
            // The group moved the segment already; only a stored change keeps it there.
            group.check(buttonId(mChoice));
            if (mListener != null) {
                mListener.onProfileSelected(choice);
            }
        });
    }
}
