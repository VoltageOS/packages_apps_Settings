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

import android.app.Service;
import android.app.trackershield.ITrackerDexScanner;
import android.content.Intent;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs in an isolated process: no permissions, no network, no data. It is handed a descriptor and a
 * list of class prefixes and answers which prefixes the APK's dex contains. Everything is bounded -
 * bytes read, entries opened, strings visited, time spent - and a bound that is hit is part of the
 * answer, because a scan that cannot see everything must never turn into a "clean" verdict.
 */
public class TrackerDexScanService extends Service {

    private static final String TAG = "TrackerDexScan";

    private final ITrackerDexScanner.Stub mBinder = new ITrackerDexScanner.Stub() {
        @Override
        public String[] findMarkers(ParcelFileDescriptor apk, String[] prefixes, int maxBytes) {
            final List<String> found = new ArrayList<>();
            try {
                found.addAll(java.util.Arrays.asList(TrackerDexScanner.findMarkers(
                        apk == null ? null : apk.getFileDescriptor(), prefixes, maxBytes)));
            } catch (Throwable t) {
                Log.w(TAG, "scan failed, reporting an incomplete answer", t);
                found.clear();
                found.add(ITrackerDexScanner.INCOMPLETE_MARKER);
            }
            return found.toArray(new String[0]);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
