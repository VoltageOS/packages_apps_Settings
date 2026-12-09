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
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.function.IntConsumer;

/**
 * The period control, the readout, the bars, the legend and the two captions.
 *
 * The readout states the period until a bar is touched, so the line is never empty and never a
 * floating number without a subject.
 */
public class TrackerChartPreference extends Preference {
    private static final int[] BUTTON_IDS = {R.id.chart_period_7, R.id.chart_period_30,
            R.id.chart_period_90};

    private CharSequence mObservedValue;
    private CharSequence mObservedCaption;
    private CharSequence mObservedSub;
    private CharSequence mBlockedValue;
    private CharSequence mBlockedCaption;
    private CharSequence mReadout;
    private CharSequence mHistory;
    private CharSequence mState;
    private CharSequence mTalkBack;
    private CharSequence[] mReadouts = new CharSequence[0];
    private String[] mAxisLabels = new String[0];
    private long[] mObserved = new long[0];
    private long[] mBlocked = new long[0];
    private int mPeriod;
    private boolean mChartable;
    private int mStyle = TrackerBarChartView.STYLE_STACKED;
    private float mWidthRatio = 0.68f;
    private int mTodayIndex = -1;
    private IntConsumer mPeriodListener;
    private boolean mBinding;

    public TrackerChartPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.tracker_chart);
        setSelectable(false);
        setPersistent(false);
    }

    public void setStats(CharSequence observedValue, CharSequence observedCaption,
            CharSequence observedSub, CharSequence blockedValue, CharSequence blockedCaption) {
        mObservedValue = observedValue;
        mObservedCaption = observedCaption;
        mObservedSub = observedSub;
        mBlockedValue = blockedValue;
        mBlockedCaption = blockedCaption;
        notifyChanged();
    }

    public void setChartStyle(int style, float widthRatio, int todayIndex) {
        mStyle = style;
        mWidthRatio = widthRatio;
        mTodayIndex = todayIndex;
    }

    /** The fragment owns the period; this only moves the mark. */
    public void setPeriodValue(int period) {
        final int next = Math.max(0, Math.min(BUTTON_IDS.length - 1, period));
        if (next != mPeriod) {
            mPeriod = next;
            notifyChanged();
        }
    }

    public void setPeriodListener(IntConsumer listener) {
        mPeriodListener = listener;
    }

    /**
     * @param readouts one line per bucket, stated for the touched bar
     * @param chartable false when there is too little history for a chart to mean anything
     */
    public void setData(CharSequence readout, CharSequence[] readouts, String[] axisLabels,
            long[] observed, long[] blocked, CharSequence history, CharSequence state,
            CharSequence talkBack, boolean chartable) {
        mReadout = readout;
        mReadouts = readouts == null ? new CharSequence[0] : readouts;
        mAxisLabels = axisLabels == null ? new String[0] : axisLabels;
        mObserved = observed == null ? new long[0] : observed;
        mBlocked = blocked == null ? new long[0] : blocked;
        mHistory = history;
        mState = state;
        mTalkBack = talkBack;
        mChartable = chartable;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        bindPeriod(holder);
        bindStatText(holder, R.id.stat_observed_value, mObservedValue);
        bindStatText(holder, R.id.stat_observed_caption, mObservedCaption);
        bindStatText(holder, R.id.stat_observed_sub, mObservedSub);
        final TextView sub = (TextView) holder.findViewById(R.id.stat_observed_sub);
        if (sub != null) {
            sub.setVisibility(mObservedSub == null ? View.GONE : View.VISIBLE);
        }
        bindStatText(holder, R.id.stat_blocked_value, mBlockedValue);
        bindStatText(holder, R.id.stat_blocked_caption, mBlockedCaption);

        final TrackerBarChartView bars =
                (TrackerBarChartView) holder.findViewById(R.id.chart_bars);
        final View skeleton = holder.findViewById(R.id.chart_skeleton);
        final View readoutRow = holder.findViewById(R.id.chart_readout_row);
        final View container = holder.findViewById(R.id.chart_container);
        final TextView readout = (TextView) holder.findViewById(R.id.chart_readout);
        final TextView state = (TextView) holder.findViewById(R.id.chart_state);
        final TextView history = (TextView) holder.findViewById(R.id.chart_history);
        final View legend = holder.findViewById(R.id.chart_legend);

        if (readoutRow != null) {
            readoutRow.setVisibility(mChartable || mReadout != null ? View.VISIBLE : View.GONE);
        }
        if (container != null
                && container.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            final LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) container.getLayoutParams();
            lp.topMargin = getContext().getResources().getDimensionPixelSize(
                    mChartable || mReadout != null
                            ? R.dimen.tracker_space_sm
                            : R.dimen.tracker_space_lg);
            container.setLayoutParams(lp);
        }
        if (readout != null) {
            readout.setText(mReadout);
            readout.setVisibility(mReadout == null ? View.GONE : View.VISIBLE);
        }
        if (history != null) {
            history.setText(mHistory);
            history.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        }
        if (state != null) {
            state.setText(mState);
        }
        if (skeleton != null) {
            skeleton.setVisibility(mChartable ? View.GONE : View.VISIBLE);
        }
        if (legend != null) {
            legend.setVisibility(mChartable ? View.VISIBLE : View.GONE);
            stackLegendWhenLarge(holder, legend);
        }
        tintLegendDot(holder.findViewById(R.id.legend_blocked_dot),
                TrackerBarChartView.blockedColor(getContext()), true);
        tintLegendDot(holder.findViewById(R.id.legend_recorded_dot),
                TrackerBarChartView.recordedColor(getContext()), false);
        if (bars == null) {
            return;
        }
        bars.setVisibility(mChartable ? View.VISIBLE : View.GONE);
        if (!mChartable) {
            return;
        }
        bars.setStyle(mStyle, mWidthRatio);
        bars.setTodayIndex(mTodayIndex);
        bars.setSeries(mObserved, mBlocked, mAxisLabels);
        bars.setContentDescription(mTalkBack);
        bars.setOnBucketSelectedListener(index -> {
            if (readout != null && index < mReadouts.length) {
                readout.setText(mReadouts[index]);
                readout.announceForAccessibility(mReadouts[index]);
            }
        });
    }

    /** At 200% text the readout needs the full width, so the legend moves under it. */
    private static void stackLegendWhenLarge(PreferenceViewHolder holder, View legend) {
        final View row = holder.findViewById(R.id.chart_readout_row);
        if (row == null || !(row instanceof LinearLayout) || legend.getLayoutParams() == null) {
            return;
        }
        final boolean large = row.getResources().getConfiguration().fontScale >= 1.3f;
        final LinearLayout line = (LinearLayout) row;
        final View readout = line.findViewById(R.id.chart_readout);
        if (readout != null) {
            final LinearLayout.LayoutParams readoutParams =
                    (LinearLayout.LayoutParams) readout.getLayoutParams();
            if (large) {
                readoutParams.width = LinearLayout.LayoutParams.MATCH_PARENT;
                readoutParams.weight = 0f;
            } else {
                readoutParams.width = 0;
                readoutParams.weight = 1f;
            }
            readout.setLayoutParams(readoutParams);
        }
        final int orientation = large ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        if (line.getOrientation() != orientation) {
            line.setOrientation(orientation);
        }
        final LinearLayout.LayoutParams params =
                (LinearLayout.LayoutParams) legend.getLayoutParams();
        if (large) {
            params.width = LinearLayout.LayoutParams.WRAP_CONTENT;
            params.weight = 0f;
            params.gravity = Gravity.START;
            params.setMarginStart(0);
            params.topMargin = Math.round(4f * legend.getResources()
                    .getDisplayMetrics().density);
        } else {
            params.width = LinearLayout.LayoutParams.WRAP_CONTENT;
            params.weight = 0f;
            params.gravity = Gravity.CENTER_VERTICAL;
            params.topMargin = 0;
            params.setMarginStart(Math.round(8f * legend.getResources()
                    .getDisplayMetrics().density));
        }
        legend.setLayoutParams(params);
    }

    private void tintLegendDot(View view, int color, boolean solid) {
        if (view == null) {
            return;
        }
        final GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        if (solid) {
            dot.setColor(color);
        } else {
            dot.setColor((color & 0x00FFFFFF) | 0x40000000);
            dot.setStroke((int) (1.5f * view.getResources().getDisplayMetrics().density), color);
        }
        view.setBackground(dot);
    }

    private void bindPeriod(PreferenceViewHolder holder) {
        final MaterialButtonToggleGroup group =
                (MaterialButtonToggleGroup) holder.findViewById(R.id.chart_period_group);
        if (group == null) {
            return;
        }
        for (int id : BUTTON_IDS) {
            final MaterialButton button = group.findViewById(id);
            if (button != null) {
                button.setContentDescription(button.getText());
            }
        }
        group.removeOnButtonCheckedListener(mCheckedListener);
        group.addOnButtonCheckedListener(mCheckedListener);
        final MaterialButton checked = group.findViewById(BUTTON_IDS[
                Math.max(0, Math.min(BUTTON_IDS.length - 1, mPeriod))]);
        if (checked != null && !checked.isChecked()) {
            mBinding = true;
            group.check(checked.getId());
            mBinding = false;
        }
    }

    private final MaterialButtonToggleGroup.OnButtonCheckedListener mCheckedListener =
            (group, checkedId, isChecked) -> {
                if (!isChecked || mBinding || mPeriodListener == null) {
                    return;
                }
                for (int i = 0; i < BUTTON_IDS.length; i++) {
                    if (BUTTON_IDS[i] == checkedId) {
                        mPeriodListener.accept(i);
                        return;
                    }
                }
            };

    private static void bindStatText(PreferenceViewHolder holder, int id, CharSequence text) {
        final TextView view = (TextView) holder.findViewById(id);
        if (view != null) {
            view.setText(text);
        }
    }
}
