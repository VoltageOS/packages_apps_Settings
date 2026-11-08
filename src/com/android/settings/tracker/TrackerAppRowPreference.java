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
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/**
 * One app in the ranked list. The bar under the text is that app's share of the largest row, so
 * the ranking is visible as a shape and not only as a number.
 */
public class TrackerAppRowPreference extends Preference {
    private CharSequence mSummary;
    private float mFraction = -1f;
    private android.graphics.drawable.Drawable mIcon;

    public TrackerAppRowPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_app_row);
        setPersistent(false);
    }

    public void setRow(CharSequence title, CharSequence summary, float fraction,
            android.graphics.drawable.Drawable icon) {
        setTitle(title);
        mIcon = icon;
        mSummary = summary;
        mFraction = fraction;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final TextView title = (TextView) holder.findViewById(R.id.app_row_title);
        final TextView summary = (TextView) holder.findViewById(R.id.app_row_summary);
        final View bar = holder.findViewById(R.id.app_row_bar);
        final ImageView icon = (ImageView) holder.findViewById(R.id.app_row_icon);
        if (icon != null) {
            Drawable drawable = mIcon;
            if (drawable == null) {
                drawable = icon.getContext().getDrawable(android.R.drawable.sym_def_app_icon);
            }
            icon.setImageDrawable(drawable);
            icon.setVisibility(View.VISIBLE);
        }
        if (title != null) {
            title.setText(getTitle());
        }
        if (summary != null) {
            summary.setText(mSummary);
            summary.setVisibility(mSummary == null ? TextView.GONE : TextView.VISIBLE);
        }
        if (bar != null) {
            bar.setVisibility(mFraction < 0f ? View.GONE : View.VISIBLE);
            if (mFraction >= 0f) {
                ((TrackerShareBarView) bar).setFraction(mFraction);
            }
        }
    }
}
