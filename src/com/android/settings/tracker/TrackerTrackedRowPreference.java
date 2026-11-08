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
import android.view.View;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/**
 * One tracker of one app. The name is the title, the switch decides whether the tracker is blocked,
 * and the two lines below are separate facts: what blocking does, and what the app was seen doing.
 * A declared-but-unseen tracker has no switch, because there is nothing to observe yet.
 */
public class TrackerTrackedRowPreference extends Preference {

    /** Called with the new "blocked" state of the tracker. */
    public interface OnBlockedChangedListener {
        void onBlockedChanged(boolean blocked);
    }

    private CharSequence mName;
    private CharSequence mState;
    private CharSequence mHistory;
    private boolean mDeclared;
    private boolean mHasSwitch;
    private boolean mBlocked;
    private OnBlockedChangedListener mListener;

    public TrackerTrackedRowPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_tracker_row);
        setSelectable(false);
        setPersistent(false);
    }

    public void setRow(CharSequence name, CharSequence state, CharSequence history,
            boolean declared, boolean hasSwitch, boolean blocked,
            OnBlockedChangedListener listener) {
        mName = name;
        mState = state;
        mHistory = history;
        mDeclared = declared;
        mHasSwitch = hasSwitch;
        mBlocked = blocked;
        mListener = listener;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        setText(holder, R.id.tracker_row_name, mName);
        setText(holder, R.id.tracker_row_state, mState);
        final TextView history = setText(holder, R.id.tracker_row_history, mHistory);
        if (history != null) {
            history.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        }
        final TextView chip = (TextView) holder.findViewById(R.id.tracker_row_chip);
        if (chip != null) {
            chip.setVisibility(mDeclared ? View.VISIBLE : View.GONE);
            // The surface-variant fill disappears into the card in dark; a tonal blend of the
            // page surface and the accent reads the same weight in both themes.
            final android.content.Context context = chip.getContext();
            if (chip.getBackground() != null) {
                chip.getBackground().mutate();
                chip.getBackground().setTint(com.google.android.material.color.MaterialColors.layer(
                        TrackerBarChartView.surfaceColor(context),
                        TrackerBarChartView.blockedColor(context), 0.18f));
            }
        }
        final CompoundButton toggle =
                (CompoundButton) holder.findViewById(R.id.tracker_row_switch);
        if (toggle != null) {
            toggle.setVisibility(mHasSwitch ? View.VISIBLE : View.GONE);
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(mBlocked);
            if (mHasSwitch) {
                toggle.setContentDescription(mName);
                toggle.setOnCheckedChangeListener((button, checked) -> {
                    if (mListener != null) {
                        mListener.onBlockedChanged(checked);
                    }
                });
            }
        }
    }

    private static TextView setText(PreferenceViewHolder holder, int id, CharSequence text) {
        final TextView view = (TextView) holder.findViewById(id);
        if (view != null) {
            view.setText(text);
        }
        return view;
    }
}
