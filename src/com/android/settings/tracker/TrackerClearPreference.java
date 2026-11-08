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
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/** The one destructive row, last on the page and in the error colour, never as a normal row. */
public class TrackerClearPreference extends Preference {

    public TrackerClearPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_clear_row);
        setPersistent(false);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final TextView title = (TextView) holder.findViewById(R.id.clear_title);
        if (title != null) {
            title.setText(getTitle());
        }
        final TextView summary = (TextView) holder.findViewById(R.id.clear_summary);
        if (summary != null) {
            final CharSequence text = getSummary();
            summary.setText(text);
            summary.setVisibility(text == null ? TextView.GONE : TextView.VISIBLE);
        }
    }
}
