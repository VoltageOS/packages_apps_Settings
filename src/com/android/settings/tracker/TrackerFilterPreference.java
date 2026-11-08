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

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.button.MaterialButton;

import java.util.function.IntConsumer;

/**
 * One of four lists, as small chips inside the list card. A different shape from the period
 * control on purpose: this filters the list under it, it does not change the window of evidence.
 */
public class TrackerFilterPreference extends Preference {
    private static final int[] BUTTON_IDS = {R.id.chip_all, R.id.chip_blocked,
            R.id.chip_changed, R.id.chip_access};

    private int mFilter;
    private IntConsumer mListener;

    public TrackerFilterPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_filter_chips);
        setSelectable(false);
        setPersistent(false);
    }

    public void setFilterListener(IntConsumer listener) {
        mListener = listener;
    }

    public void setFilter(int filter) {
        if (filter != mFilter) {
            mFilter = filter;
            notifyChanged();
        }
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        for (int i = 0; i < BUTTON_IDS.length; i++) {
            final MaterialButton button = (MaterialButton) holder.findViewById(BUTTON_IDS[i]);
            if (button == null) {
                continue;
            }
            final int index = i;
            button.setSelected(i == mFilter);
            button.setContentDescription(button.getText());
            button.setOnClickListener(view -> {
                if (mListener != null && index != mFilter) {
                    mListener.accept(index);
                }
            });
        }
    }
}
