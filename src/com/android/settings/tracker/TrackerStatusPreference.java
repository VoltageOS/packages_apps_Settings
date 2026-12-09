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
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;

/**
 * One sentence about what is happening, in the tone that matches it: a tonal container when
 * blocking is on, a neutral one when only recording is on, an error container when the setting is
 * on but the policy has not been applied yet. The full resolver caveat lives in the footer.
 */
public class TrackerStatusPreference extends Preference {
    public static final int TONE_ACTIVE = 0;
    public static final int TONE_NEUTRAL = 1;
    public static final int TONE_ERROR = 2;

    private CharSequence mBody;
    private CharSequence mSummary;
    private int mTone = TONE_NEUTRAL;
    private int mMode = TrackerShieldManager.MODE_OBSERVE;
    private TrackerModeSelectorPreference.OnModeSelectedListener mListener;

    public TrackerStatusPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_status);
        setSelectable(false);
        setPersistent(false);
    }

    public void setStatus(CharSequence title, CharSequence body, int tone) {
        setTitle(title);
        mBody = body;
        mTone = tone;
        notifyChanged();
    }

    public void setMode(int mode) {
        if (mMode != mode) {
            mMode = mode;
            notifyChanged();
        }
    }

    public void setModeSummary(CharSequence summary) {
        mSummary = summary;
        notifyChanged();
    }

    public void setOnModeSelectedListener(
            TrackerModeSelectorPreference.OnModeSelectedListener listener) {
        mListener = listener;
    }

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

    private void bindModeButton(MaterialButtonToggleGroup group, PreferenceViewHolder holder,
            int id, int mode) {
        final MaterialButton button = (MaterialButton) holder.findViewById(id);
        if (button != null) {
            button.setOnClickListener(v -> {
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
        // The list binder resets the item view's id, so the root is itemView, not a lookup.
        final View root = holder.itemView;
        final View circle = holder.findViewById(R.id.tracker_status_icon_circle);
        final ImageView icon = (ImageView) holder.findViewById(R.id.tracker_status_icon);
        final TextView title = (TextView) holder.findViewById(R.id.tracker_status_title);
        if (title != null) {
            // This layout's title is not android:id/title, so bind it here, not by Preference.
            title.setText(getTitle());
            title.setVisibility(getTitle() == null ? TextView.GONE : TextView.VISIBLE);
        }
        final TextView body = (TextView) holder.findViewById(R.id.tracker_status_body);
        if (body != null) {
            body.setText(mBody);
            body.setVisibility(mBody == null ? TextView.GONE : TextView.VISIBLE);
        }
        if (root == null) {
            return;
        }
        final Context context = root.getContext();
        // Tints of the theme's own colours, so the banner follows the wallpaper palette.
        final int surface = context.getColor(com.android.settingslib.widget.theme.R.color
                .settingslib_materialColorSurface);
        final int accent = TrackerBarChartView.blockedColor(context);
        final int ink;
        final int fill;
        switch (mTone) {
            case TONE_ACTIVE:
                ink = accent;
                fill = MaterialColors.layer(surface, accent, 0.16f);
                break;
            case TONE_ERROR: {
                final int error = context.getColor(com.android.settingslib.widget.theme.R.color
                        .settingslib_materialColorError);
                ink = error;
                fill = MaterialColors.layer(surface, error, 0.16f);
                break;
            }
            default: {
                final int onSurface = context.getColor(com.android.settingslib.widget.theme.R.color
                        .settingslib_materialColorOnSurface);
                ink = onSurface;
                fill = MaterialColors.layer(surface, onSurface, 0.07f);
                break;
            }
        }
        if (icon != null) {
            icon.setImageResource(R.drawable.ic_privacy_shield_24dp);
            icon.setColorFilter(ink);
        }
        if (circle != null) {
            final GradientDrawable halo = new GradientDrawable();
            halo.setShape(GradientDrawable.OVAL);
            halo.setColor(MaterialColors.layer(surface, ink, 0.14f));
            circle.setBackground(halo);
        }
        final GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(fill);
        final float corner = getContext().getResources().getDimension(R.dimen.tracker_radius_card);
        background.setCornerRadius(corner);
        root.setBackground(background);

        final MaterialButtonToggleGroup group =
                (MaterialButtonToggleGroup) holder.findViewById(R.id.mode_group);
        if (group != null) {
            group.check(checkedId(mMode));
            bindModeButton(group, holder, R.id.mode_off, TrackerShieldManager.MODE_OFF);
            bindModeButton(group, holder, R.id.mode_record, TrackerShieldManager.MODE_OBSERVE);
            bindModeButton(group, holder, R.id.mode_block, TrackerShieldManager.MODE_BLOCK);
        }
        final TextView summary = (TextView) holder.findViewById(R.id.mode_summary);
        if (summary != null) {
            summary.setText(mSummary);
            summary.setVisibility(mSummary == null ? View.GONE : View.VISIBLE);
        }
    }
}
