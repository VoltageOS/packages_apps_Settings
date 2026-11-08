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
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.color.MaterialColors;

/**
 * The app's name once, with one line about what is happening to it, tinted like the hub banner so
 * the two pages read as one surface.
 */
public class TrackerAppHeaderPreference extends Preference {

    private CharSequence mName;
    private CharSequence mStatus;
    private android.graphics.drawable.Drawable mAppIcon;
    private boolean mActive;
    private boolean mOff;

    public TrackerAppHeaderPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_app_header);
        setSelectable(false);
        setPersistent(false);
    }

    /**
     * @param active blocking applies to this app right now
     * @param off    tracker shield is off altogether, so nothing is recorded either
     */
    public void setApp(CharSequence name, CharSequence status, android.graphics.drawable.Drawable icon,
            boolean active, boolean off) {
        mName = name;
        mStatus = status;
        mAppIcon = icon;
        mActive = active;
        mOff = off;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final View root = holder.itemView;
        final ImageView icon = (ImageView) holder.findViewById(R.id.app_header_icon);
        if (icon != null) {
            icon.setImageDrawable(mAppIcon);
        }
        final TextView status = (TextView) holder.findViewById(R.id.app_header_status);
        if (status != null) {
            status.setText(mStatus);
        }
        if (root == null) {
            return;
        }
        final Context context = root.getContext();
        final int surface = TrackerBarChartView.surfaceColor(context);
        final int tint = mActive ? TrackerBarChartView.blockedColor(context)
                : context.getColor(com.android.settingslib.widget.theme.R.color
                        .settingslib_materialColorOnSurface);
        final float weight = mActive ? 0.16f : mOff ? 0.07f : 0.10f;
        final GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(MaterialColors.layer(surface, tint, weight));
        background.setCornerRadius(
                getContext().getResources().getDimension(R.dimen.tracker_card_corner));
        root.setBackground(background);
    }
}
