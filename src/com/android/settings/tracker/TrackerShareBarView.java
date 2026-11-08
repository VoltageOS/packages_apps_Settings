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
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;


/** A proportion of the largest row in the list, as a single quiet bar. */
public class TrackerShareBarView extends View {
    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private float mFraction;

    public TrackerShareBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTrack.setColor(TrackerBarChartView.recordedColor(context));
        mTrack.setAlpha(0x1A);
        // A neutral meter, not the blocking colour: this counts lookups, not refusals.
        mFill.setColor(TrackerBarChartView.recordedFillColor(context));
    }

    public void setFraction(float fraction) {
        mFraction = Math.max(0f, Math.min(1f, fraction));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float height = getHeight();
        final float radius = height / 2f;
        final float width = getWidth();
        mRect.set(0f, 0f, width, height);
        canvas.drawRoundRect(mRect, radius, radius, mTrack);
        if (mFraction <= 0f) {
            return;
        }
        mRect.set(0f, 0f, Math.max(height, width * mFraction), height);
        canvas.drawRoundRect(mRect, radius, radius, mFill);
    }
}
