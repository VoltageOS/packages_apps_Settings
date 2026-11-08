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
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.android.settingslib.Utils;
import com.google.android.material.color.MaterialColors;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Lookups per day (or per week), over the days that were actually recorded. The bottom of a bar
 * is what blocking refused, the rest is what was let through.
 *
 * Two styles are rendered for review; the stacked one is the shippable default. Only a baseline
 * hairline and one dashed line at the maximum carry the scale, so the bars are the loudest thing
 * in the card.
 */
public class TrackerBarChartView extends View {
    public static final int STYLE_STACKED = 0;
    public static final int STYLE_PILL = 1;

    public interface OnBucketSelectedListener {
        void onBucketSelected(int index);
    }

    private final Paint mBlocked = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAllowed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHairline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mMaxLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mAxisText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mValueText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();
    private final NumberFormat mFormat = NumberFormat.getIntegerInstance(Locale.getDefault());

    private long[] mObservedValues = new long[0];
    private long[] mBlockedValues = new long[0];
    private String[] mAxisLabels = new String[0];
    private int mStyle = STYLE_STACKED;
    private float mWidthRatio = 0.68f;
    private int mTodayIndex = -1;
    private int mSelected = -1;
    private OnBucketSelectedListener mListener;

    public TrackerBarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        final int accent = blockedColor(context);
        final int surface = surfaceColor(context);
        final int ink = Utils.getColorAttrDefaultColor(context, android.R.attr.textColorSecondary);
        mBlocked.setColor(accent);
        mAllowed.setColor(MaterialColors.layer(surface, accent, 0.30f));
        mGap.setColor(surface);
        mTick.setColor(ink);
        mTick.setAlpha(0x40);
        mTick.setStrokeWidth(dp(2f));
        mTick.setStrokeCap(Paint.Cap.ROUND);
        mHairline.setColor(ink);
        mHairline.setAlpha(0x33);
        mHairline.setStrokeWidth(dp(1f));
        mMaxLine.setColor(ink);
        mMaxLine.setAlpha(0x40);
        mMaxLine.setStrokeWidth(dp(1f));
        mMaxLine.setPathEffect(new DashPathEffect(new float[] {dp(4f), dp(4f)}, 0f));
        mAxisText.setColor(ink);
        mAxisText.setTextSize(dp(10f));
        mAxisText.setTextAlign(Paint.Align.CENTER);
        mValueText.setColor(ink);
        mValueText.setTextSize(dp(10f));
        mValueText.setTextAlign(Paint.Align.RIGHT);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Touch events only keep coming when the down event is consumed.
        setClickable(true);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    public static int recordedColor(Context context) {
        return blockedColor(context);
    }

    public static int recordedFillColor(Context context) {
        return (recordedColor(context) & 0x00FFFFFF) | 0x40000000;
    }

    public static int blockedColor(Context context) {
        return context.getColor(
                com.android.settingslib.widget.theme.R.color.settingslib_materialColorPrimary);
    }

    public static int surfaceColor(Context context) {
        return context.getColor(
                com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurface);
    }

    /** @param widthRatio bar width as a fraction of its slot; the caller picks it per period. */
    public void setStyle(int style, float widthRatio) {
        mStyle = style;
        mWidthRatio = widthRatio;
        invalidate();
    }

    public void setSeries(long[] observed, long[] blocked, String[] axisLabels) {
        mObservedValues = observed == null ? new long[0] : observed;
        mBlockedValues = blocked == null ? new long[0] : blocked;
        mAxisLabels = axisLabels == null ? new String[0] : axisLabels;
        mSelected = -1;
        invalidate();
    }

    /** The last bucket is today; a one-week chart marks it. */
    public void setTodayIndex(int index) {
        mTodayIndex = index;
        invalidate();
    }

    public void setOnBucketSelectedListener(OnBucketSelectedListener listener) {
        mListener = listener;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int count = mObservedValues.length;
        final float left = getPaddingLeft();
        final float width = getWidth() - getPaddingLeft() - getPaddingRight();
        final float labelRow = mAxisText.descent() - mAxisText.ascent() + dp(2f);
        final float baseline = getHeight() - getPaddingBottom() - labelRow;
        final float top = getPaddingTop() + dp(10f);
        if (count == 0 || width <= 0 || baseline <= top) {
            return;
        }
        final float plot = baseline - top;
        long peak = 0;
        for (long value : mObservedValues) {
            peak = Math.max(peak, value);
        }
        if (peak <= 0) {
            return;
        }

        canvas.drawLine(left, baseline, left + width, baseline, mHairline);
        final float maxY = baseline - plot;
        canvas.drawLine(left, maxY, left + width, maxY, mMaxLine);
        canvas.drawText(mFormat.format(peak), left + width, maxY - dp(3f), mValueText);

        final float slot = width / count;
        final float barWidth = Math.min(dp(40f), Math.max(dp(4f), slot * mWidthRatio));
        final float radius = mStyle == STYLE_PILL ? barWidth / 2f : Math.min(dp(6f), barWidth / 2f);
        final int alpha = mSelected >= 0 ? 0x66 : 0xFF;

        for (int i = 0; i < count; i++) {
            final float center = left + slot * i + slot / 2f;
            final long observed = mObservedValues[i];
            if (observed <= 0) {
                canvas.drawLine(center, baseline - dp(2f), center, baseline, mTick);
            } else {
                final float height = Math.max(dp(4f), plot * observed / peak);
                final float barLeft = center - barWidth / 2f;
                final float barTop = baseline - height;
                final boolean dim = i != mSelected;
                final int barAlpha = dim ? alpha : 0xFF;
                mRect.set(barLeft, barTop, barLeft + barWidth, baseline);
                roundedBar(canvas, mRect, radius, mAllowed, barAlpha);
                final long blocked = Math.min(observed, mBlockedValues[i]);
                if (blocked > 0) {
                    final float blockedHeight = Math.max(dp(3f), plot * blocked / peak);
                    final float split = baseline - blockedHeight;
                    if (blockedHeight < height - dp(1.5f)) {
                        // A hair of surface between the two parts, so they read as two facts.
                        canvas.drawRect(barLeft, split - dp(1.5f), barLeft + barWidth, split,
                                mGap);
                    }
                    mRect.set(barLeft, split, barLeft + barWidth, baseline);
                    roundedBar(canvas, mRect, radius, mBlocked, barAlpha);
                }
            }
            if (i < mAxisLabels.length && mAxisLabels[i] != null && !mAxisLabels[i].isEmpty()) {
                mAxisText.setFakeBoldText(i == mTodayIndex);
                mAxisText.setAlpha(i == mTodayIndex ? 0xFF : 0xCC);
                canvas.drawText(mAxisLabels[i], center, baseline - mAxisText.ascent(), mAxisText);
            }
        }
    }

    /** Flat bottom on the baseline, rounded top; a pill rounds both ends. */
    private void roundedBar(Canvas canvas, RectF rect, float radius, Paint paint, int alpha) {
        final int previous = paint.getAlpha();
        paint.setAlpha(alpha);
        if (mStyle == STYLE_PILL) {
            canvas.drawRoundRect(rect, radius, radius, paint);
        } else {
            mPath.reset();
            final float r = Math.min(radius, rect.width() / 2f);
            mPath.addRoundRect(rect, new float[] {r, r, r, r, 0f, 0f, 0f, 0f},
                    Path.Direction.CW);
            canvas.drawPath(mPath, paint);
        }
        paint.setAlpha(previous);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && mObservedValues.length > 0) {
            final float width = getWidth() - getPaddingLeft() - getPaddingRight();
            final int index = (int) ((event.getX() - getPaddingLeft())
                    / (width / mObservedValues.length));
            if (index >= 0 && index < mObservedValues.length) {
                mSelected = index;
                invalidate();
                if (mListener != null) {
                    mListener.onBucketSelected(index);
                }
                performClick();
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
