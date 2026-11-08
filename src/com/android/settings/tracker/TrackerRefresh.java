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

import android.app.Activity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

final class TrackerRefresh {
    interface Work {
        void run();
    }

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "tracker-page");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicInteger mGeneration = new AtomicInteger();

    int next() {
        return mGeneration.incrementAndGet();
    }

    void execute(Work work) {
        try {
            mExecutor.execute(work::run);
        } catch (RejectedExecutionException e) {
            return;
        }
    }

    void post(Activity activity, Work apply) {
        if (activity == null) {
            return;
        }
        activity.runOnUiThread(apply::run);
    }

    void post(Activity activity, int generation, Work apply) {
        if (activity == null) {
            return;
        }
        activity.runOnUiThread(() -> {
            if (mGeneration.get() == generation) {
                apply.run();
            }
        });
    }

    void shutdown() {
        mExecutor.shutdownNow();
    }

    static boolean isGone(Activity activity) {
        return activity == null || activity.isFinishing() || activity.isDestroyed();
    }
}
