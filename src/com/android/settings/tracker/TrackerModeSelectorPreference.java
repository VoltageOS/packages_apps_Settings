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

import android.app.trackershield.TrackerShieldManager;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

/**
 * The alternative to the two switches: one exclusive choice of Off, Record only or Block. Every
 * mode is reachable in one tap and the current mode is impossible to misread.
 */
public class TrackerModeSelectorPreference extends Preference {

    /** Receives {@link com.android.app.trackershield.TrackerShieldManager} mode values. */
    public interface OnModeSelectedListener {
        void onModeSelected(int mode);
    }

    private int mMode = TrackerShieldManager.MODE_OBSERVE;
    private boolean mSummaryVisible = true;
    private OnModeSelectedListener mListener;

    public TrackerModeSelectorPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_mode_selector);
        setSelectable(false);
        setPersistent(false);
    }

    /** The hub banner already states the result, so the page hides the second sentence. */
    public void setSummaryVisible(boolean visible) {
        mSummaryVisible = visible;
        notifyChanged();
    }

    public void setMode(int mode) {
        mMode = mode;
        notifyChanged();
    }

    public void setOnModeSelectedListener(OnModeSelectedListener listener) {
        mListener = listener;
    }

    /** The segment that stands for a mode; the group only ever shows the mode in force. */
    private static int checkedId(int mode) {
        switch (mode) {
            case TrackerShieldManager.MODE_OFF:
                return R.id.mode_off;
            case TrackerShieldManager.MODE_BLOCK:
                return R.id.mode_block;
            default:
                return R.id.mode_record;
        }
    }

    private void bindButton(MaterialButtonToggleGroup group, PreferenceViewHolder holder,
            int id, int mode) {
        final MaterialButton button = (MaterialButton) holder.findViewById(id);
        if (button != null) {
            button.setOnClickListener(v -> {
                // The group already moved the segment; a cancelled confirmation changes nothing,
                // so put the segment back on the mode that is still in force.
                group.check(checkedId(mMode));
                if (mListener != null) {
                    mListener.onModeSelected(mode);
                }
            });
        }
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final MaterialButtonToggleGroup group =
                (MaterialButtonToggleGroup) holder.findViewById(R.id.mode_group);
        final TextView summary = (TextView) holder.findViewById(R.id.mode_summary);
        if (group != null) {
            final int checked = checkedId(mMode);
            if (group.getCheckedButtonId() != checked) {
                group.check(checked);
            }
            bindButton(group, holder, R.id.mode_off, TrackerShieldManager.MODE_OFF);
            bindButton(group, holder, R.id.mode_record, TrackerShieldManager.MODE_OBSERVE);
            bindButton(group, holder, R.id.mode_block, TrackerShieldManager.MODE_BLOCK);
        }
        if (summary != null && !mSummaryVisible) {
            summary.setVisibility(View.GONE);
        } else if (summary != null) {
            summary.setVisibility(View.VISIBLE);
            summary.setText(mMode == TrackerShieldManager.MODE_OFF
                    ? R.string.privacy_home_mode_summary_off
                    : mMode == TrackerShieldManager.MODE_BLOCK
                    ? R.string.privacy_home_mode_summary_block
                    : R.string.privacy_home_mode_summary_record);
        }
    }
}
