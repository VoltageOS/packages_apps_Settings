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

/** Two tonal stat tiles: the period's lookups and the share of them that was blocked. */
public class TrackerStatsPreference extends Preference {
    private CharSequence mObservedValue;
    private CharSequence mObservedCaption;
    private CharSequence mObservedSub;
    private CharSequence mBlockedValue;
    private CharSequence mBlockedCaption;
    private CharSequence mFootNote;

    public TrackerStatsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_stats);
        setSelectable(false);
        setPersistent(false);
    }

    public void setStats(CharSequence observedValue, CharSequence observedCaption,
            CharSequence observedSub, CharSequence blockedValue, CharSequence blockedCaption) {
        setStats(observedValue, observedCaption, observedSub, blockedValue, blockedCaption, null);
    }

    /** The same tiles with one small line under both of them. */
    public void setStats(CharSequence observedValue, CharSequence observedCaption,
            CharSequence observedSub, CharSequence blockedValue, CharSequence blockedCaption,
            CharSequence footNote) {
        mObservedValue = observedValue;
        mObservedCaption = observedCaption;
        mObservedSub = observedSub;
        mBlockedValue = blockedValue;
        mBlockedCaption = blockedCaption;
        mFootNote = footNote;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        setText(holder, R.id.stat_observed_value, mObservedValue);
        setText(holder, R.id.stat_observed_caption, mObservedCaption);
        setText(holder, R.id.stat_observed_sub, mObservedSub);
        final TextView sub = (TextView) holder.findViewById(R.id.stat_observed_sub);
        if (sub != null) {
            sub.setVisibility(mObservedSub == null ? TextView.GONE : TextView.VISIBLE);
        }
        setText(holder, R.id.stat_blocked_value, mBlockedValue);
        setText(holder, R.id.stat_blocked_caption, mBlockedCaption);
        final TextView footnote = (TextView) holder.findViewById(R.id.stat_footnote);
        if (footnote != null) {
            footnote.setText(mFootNote);
            footnote.setVisibility(mFootNote == null ? TextView.GONE : TextView.VISIBLE);
        }
    }

    private static void setText(PreferenceViewHolder holder, int id, CharSequence text) {
        final TextView view = (TextView) holder.findViewById(id);
        if (view != null) {
            view.setText(text);
        }
    }
}
