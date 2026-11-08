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
import android.app.AlertDialog;
import android.app.appwatch.AppWatchChange;
import android.app.appwatch.AppWatchManager;
import android.app.settings.SettingsEnums;
import android.app.trackershield.TrackerAppTotal;
import android.app.trackershield.TrackerDayTotal;
import android.app.trackershield.TrackerEffectiveState;
import android.app.trackershield.TrackerPermissionUse;
import android.app.trackershield.TrackerShieldManager;
import android.app.trackershield.TrackerTotals;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.text.format.DateUtils;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;

import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settingslib.widget.FooterPreference;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntConsumer;

/** What the network filter is doing, what it saw, and one list of apps. */
public class PrivacyHomeSettings extends DashboardFragment {
    private static final String KEY_STATUS = "status";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PERIOD = "period";
    private static final String KEY_STATS = "stats";
    private static final String KEY_CHART = "chart";
    private static final String KEY_FILTER = "filter";
    private static final String KEY_APPS = "apps";
    private static final String KEY_FOOTER = "footer";

    private static final int[] PERIOD_DAYS = {7, 30, 90};
    private static final int[] PERIOD_LABELS = {R.string.privacy_home_period_7,
            R.string.privacy_home_period_30, R.string.privacy_home_period_90};
    private static final int FILTER_ALL = 0;
    private static final int FILTER_BLOCKED = 1;
    private static final int FILTER_CHANGED = 2;
    private static final int FILTER_ACCESS = 3;
    private static final int[] FILTER_LABELS = {R.string.privacy_home_filter_all,
            R.string.privacy_home_filter_blocked, R.string.privacy_home_filter_changed,
            R.string.privacy_home_filter_access};
    private static final String ARG_PERIOD = "period";

    private static final int MAX_ROWS = 40;
    private static final int TOP_APPS_LIMIT = 50;
    private static final int COLLAPSED_ROWS = 5;
    private static final int CHANGED_DAYS = 30;
    private static final int ACCESS_DAYS = 7;
    private static final int WEEK_BUCKET_DAYS = 7;
    private static final int MIN_CHART_DAYS = 3;
    /** Stacked bars with flat bottoms; the pill style was rendered for review and dropped. */
    private static final int CHART_VARIANT = TrackerBarChartView.STYLE_STACKED;
    private static final long PLAUSIBLE_EPOCH = 946684800000L;
    private static final long DAY_MILLIS = 86400000L;
    private static final long APPLY_GRACE_MS = 3000L;
    private static final long APPLY_FOLLOW_UP_MS = 1500L;

    private final TrackerRefresh mWork = new TrackerRefresh();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private long mLastWriteAt;

    private int mPeriod = 1;
    private int mFilter = FILTER_ALL;
    private boolean mExpanded;
    private final List<Preference> mRowPreferences = new ArrayList<>();
    /** The worker thread reads strings after the fragment may have detached; use this, not getString. */
    private Context mContext;

    private SimpleDateFormat mBucketFormat;
    private SimpleDateFormat mAxisFormat;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.PRIVACY_CONTROLS;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.privacy_home;
    }

    @Override
    protected String getLogTag() {
        return "PrivacyHome";
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mBucketFormat = new SimpleDateFormat("EEE d MMM", Locale.getDefault());
        mAxisFormat = new SimpleDateFormat("d MMM", Locale.getDefault());
        if (icicle != null) {
            mPeriod = Math.max(0, Math.min(2, icicle.getInt(ARG_PERIOD, mPeriod)));
        }
        mContext = requireContext().getApplicationContext();
        bindSegments();
        bindMode();
    }

    @Override
    public void onDestroy() {
        mWork.shutdown();
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(ARG_PERIOD, mPeriod);
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void bindSegments() {
        final TrackerChartPreference chart = findPreference(KEY_CHART);
        if (chart != null) {
            chart.setPeriodListener(index -> {
                if (index >= 0 && index < PERIOD_DAYS.length && index != mPeriod) {
                    mPeriod = index;
                    refresh();
                }
            });
        }
        final TrackerFilterPreference filter = findPreference(KEY_FILTER);
        if (filter != null) {
            filter.setFilterListener(index -> {
                if (index >= 0 && index != mFilter) {
                    mFilter = index;
                    mExpanded = false;
                    filter.setFilter(index);
                    refresh();
                }
            });
        }
    }

    private void bindMode() {
        final Preference preference = findPreference(KEY_MODE);
        if (preference instanceof TrackerModeSelectorPreference) {
            ((TrackerModeSelectorPreference) preference)
                    .setOnModeSelectedListener(this::onModeSelected);
        }
    }

    private void onModeSelected(int mode) {
        if (mode == TrackerShieldManager.MODE_OFF) {
            confirmTurnOff();
        } else {
            applyMode(mode);
        }
    }

    private void confirmTurnOff() {
        if (!isAdded()) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.privacy_home_off_title)
                .setMessage(R.string.privacy_home_off_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.privacy_home_action_turn_off,
                        (dialog, which) -> applyMode(TrackerShieldManager.MODE_OFF))
                .show();
    }

    private void applyMode(int mode) {
        final TrackerShieldManager manager = TrackerShieldManager.getInstance();
        if (manager == null) {
            if (isAdded()) {
                Toast.makeText(getPrefContext(), R.string.privacy_home_status_unavailable,
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        mLastWriteAt = System.currentTimeMillis();
        scheduleFollowUp(APPLY_FOLLOW_UP_MS);
        mWork.execute(() -> manager.setMode(mode));
        refresh();
    }

    private void scheduleFollowUp(long delayMs) {
        mHandler.removeCallbacksAndMessages(null);
        mHandler.postDelayed(this::refresh, delayMs);
    }

    private boolean isApplying() {
        return System.currentTimeMillis() - mLastWriteAt < APPLY_GRACE_MS;
    }

    private void refresh() {
        final TrackerShieldManager manager = TrackerShieldManager.getInstance();
        final TrackerStatusPreference status = findPreference(KEY_STATUS);
        final TrackerStatsPreference stats = findPreference(KEY_STATS);
        final TrackerChartPreference chart = findPreference(KEY_CHART);
        final FooterPreference footer = findPreference(KEY_FOOTER);
        final PreferenceCategory apps = findPreference(KEY_APPS);
        if (status == null || stats == null || chart == null || apps == null) {
            return;
        }
        if (footer != null) {
            footer.setTitle(R.string.privacy_home_footer);
        }
        if (manager == null) {
            status.setStatus(getString(R.string.privacy_home_status_unavailable), null,
                    TrackerStatusPreference.TONE_ERROR);
            return;
        }
        final int periodDays = PERIOD_DAYS[mPeriod];
        final int filter = mFilter;
        final Activity activity = getActivity();
        final int generation = mWork.next();
        mWork.execute(() -> {
            if (TrackerRefresh.isGone(activity)) {
                return;
            }
            final TrackerEffectiveState state = manager.getEffectiveState();
            final TrackerTotals totals = manager.getTotals(periodDays);
            final TrackerDayTotal[] series = manager.getDailySeries(periodDays);
            final List<Row> rows = buildRows(manager, filter, periodDays);
            final CharSequence sectionTitle = sectionTitle(filter, periodDays);
            mWork.post(activity, generation, () -> {
                if (!isAdded()) {
                    return;
                }
                bindStatus(status, state);
                bindModeSelector(state);
                if (!state.applied && isApplying()) {
                    scheduleFollowUp(APPLY_GRACE_MS + 100L);
                }
                bindStats(stats, totals, state, periodDays);
                chart.setPeriodValue(mPeriod);
                bindChart(chart, series, totals, periodDays, state);
                apps.setTitle(sectionTitle);
                for (Preference row : mRowPreferences) {
                    apps.removePreference(row);
                }
                mRowPreferences.clear();
                if (rows.isEmpty()) {
                    addRow(apps, message(getString(emptyFor(filter))));
                } else {
                    // Rows without data are named only once the list is expanded, so the
                    // collapsed list is made of evidence and not of absences.
                    final List<Row> measured = new ArrayList<>();
                    final List<Row> silent = new ArrayList<>();
                    for (Row row : rows) {
                        (row.hasData ? measured : silent).add(row);
                    }
                    final List<Row> shownRows = new ArrayList<>();
                    shownRows.addAll(mExpanded ? measured
                            : measured.subList(0, Math.min(measured.size(), COLLAPSED_ROWS)));
                    if (mExpanded) {
                        shownRows.addAll(silent);
                    }
                    long largest = 0;
                    for (Row row : measured) {
                        largest = Math.max(largest, row.value);
                    }
                    for (Row row : shownRows) {
                        addRow(apps, appRow(row, largest));
                    }
                    if (!mExpanded && shownRows.size() < rows.size()) {
                        final Preference all = new Preference(getPrefContext());
                        all.setTitle(getString(R.string.privacy_home_show_all_apps,
                                count(rows.size())));
                        all.setPersistent(false);
                        all.setOnPreferenceClickListener(preference -> {
                            mExpanded = true;
                            refresh();
                            return true;
                        });
                        addRow(apps, all);
                    }
                }
            });
        });
    }

    private void bindStatus(TrackerStatusPreference status, TrackerEffectiveState state) {
        final int mode = state.mode;
        final int title;
        final int body;
        final int tone;
        if (mode == TrackerShieldManager.MODE_OFF) {
            title = R.string.privacy_home_status_off;
            body = R.string.privacy_home_status_off_summary;
            tone = TrackerStatusPreference.TONE_NEUTRAL;
        } else if (!state.applied && isApplying()) {
            title = R.string.privacy_home_status_applying;
            body = R.string.privacy_home_status_applying_summary;
            tone = TrackerStatusPreference.TONE_NEUTRAL;
        } else if (!state.applied) {
            title = R.string.privacy_home_status_not_applied;
            body = R.string.privacy_home_status_not_applied_summary;
            tone = TrackerStatusPreference.TONE_ERROR;
        } else if (mode == TrackerShieldManager.MODE_BLOCK) {
            title = R.string.privacy_home_status_blocking;
            body = R.string.privacy_home_status_blocking_summary;
            tone = TrackerStatusPreference.TONE_ACTIVE;
        } else {
            title = R.string.privacy_home_status_observing;
            body = R.string.privacy_home_status_observing_summary;
            tone = TrackerStatusPreference.TONE_NEUTRAL;
        }
        status.setStatus(getString(title), getString(body), tone);
    }

    private void bindModeSelector(TrackerEffectiveState state) {
        final Preference preference = findPreference(KEY_MODE);
        if (preference instanceof TrackerModeSelectorPreference) {
            // The banner already says what the current mode does, so the selector only holds
            // the choice and no second sentence.
            ((TrackerModeSelectorPreference) preference).setMode(state.mode);
            ((TrackerModeSelectorPreference) preference).setSummaryVisible(false);
        }
    }

    private void bindStats(TrackerStatsPreference stats, TrackerTotals totals,
            TrackerEffectiveState state, int periodDays) {
        final CharSequence caption = getString(R.string.privacy_home_stats_observed,
                String.valueOf(periodDays));
        // "from 4 apps" belongs under the lookups tile: it describes who, not how many.
        final CharSequence apps = totals.observed > 0
                ? quantity(R.plurals.privacy_home_from_apps, totals.apps) : null;
        stats.setStats(count(totals.observed), caption, apps, count(totals.blocked),
                getString(R.string.privacy_home_stats_blocked));
    }

    private void bindChart(TrackerChartPreference chart, TrackerDayTotal[] series,
            TrackerTotals totals, int periodDays, TrackerEffectiveState state) {
        final int bucketDays = periodDays == 90 ? WEEK_BUCKET_DAYS : 1;
        final int buckets = (periodDays + bucketDays - 1) / bucketDays;
        final long[] observed = new long[buckets];
        final long[] blocked = new long[buckets];
        final int today = dayOf(System.currentTimeMillis());
        final int oldest = today - periodDays + 1;
        final Set<Integer> seen = new HashSet<>();
        int first = buckets;
        for (TrackerDayTotal day : series) {
            seen.add(day.day);
            final int bucket = Math.max(0, Math.min(buckets - 1, (day.day - oldest) / bucketDays));
            observed[bucket] += day.observed;
            blocked[bucket] += day.blocked;
            first = Math.min(first, bucket);
        }

        final int count = first >= buckets ? 0 : buckets - first;
        final long[] shownObserved = new long[count];
        final long[] shownBlocked = new long[count];
        if (count > 0) {
            System.arraycopy(observed, first, shownObserved, 0, count);
            System.arraycopy(blocked, first, shownBlocked, 0, count);
        }

        // One tick per bar is impossible at seven characters per label; the axis thins itself.
        final String[] axis = new String[count];
        final SimpleDateFormat dayMonth = new SimpleDateFormat("d MMM", Locale.getDefault());
        final SimpleDateFormat weekday = new SimpleDateFormat("EEE", Locale.getDefault());
        final SimpleDateFormat month = new SimpleDateFormat("MMM", Locale.getDefault());
        final SimpleDateFormat touched = new SimpleDateFormat("EEE d MMM", Locale.getDefault());
        final Calendar calendar = Calendar.getInstance();
        int lastMonth = -1;
        for (int i = 0; i < count; i++) {
            final int day = oldest + (first + i) * bucketDays;
            calendar.setTimeInMillis(millisOfDay(day));
            if (periodDays == 7) {
                axis[i] = weekday.format(calendar.getTime());
            } else if (periodDays == 90) {
                final int current = calendar.get(Calendar.MONTH);
                if (i == 0 || current != lastMonth) {
                    axis[i] = month.format(calendar.getTime());
                    lastMonth = current;
                }
            } else if ((count - 1 - i) % labelStep(count) == 0) {
                axis[i] = dayMonth.format(calendar.getTime());
            }
        }

        final CharSequence[] readouts = new CharSequence[count];
        long peakValue = 0;
        int peakIndex = 0;
        for (int i = 0; i < count; i++) {
            final int day = oldest + (first + i) * bucketDays;
            final String label = bucketDays == 1
                    ? touched.format(millisOfDay(day))
                    : getString(R.string.privacy_home_chart_week_of,
                            dayMonth.format(millisOfDay(day)));
            if (shownObserved[i] == 0) {
                readouts[i] = getString(R.string.privacy_home_chart_bucket_empty, label);
            } else if (bucketDays == 1) {
                readouts[i] = quantityPlural(R.plurals.privacy_home_chart_bucket,
                        shownObserved[i], label, count(shownObserved[i]), count(shownBlocked[i]));
            } else {
                readouts[i] = quantityPlural(R.plurals.privacy_home_chart_week,
                        shownObserved[i], getString(R.string.privacy_home_chart_week_of,
                                dayMonth.format(millisOfDay(day))),
                        count(shownObserved[i]), count(shownBlocked[i]));
            }
            if (shownObserved[i] > peakValue) {
                peakValue = shownObserved[i];
                peakIndex = i;
            }
        }

        final CharSequence peak = peakValue > 0
                ? quantityPlural(R.plurals.privacy_home_chart_peak, peakValue,
                        touched.format(millisOfDay(oldest + (first + peakIndex) * bucketDays)),
                        count(peakValue))
                : getString(R.string.privacy_home_empty);
        // The range lives in the caption, so the axis can stay short.
        final CharSequence history;
        if (count == 0) {
            history = null;
        } else {
            final String from = dayMonth.format(millisOfDay(oldest + first * bucketDays));
            final String to = dayMonth.format(millisOfDay(oldest + (buckets - 1) * bucketDays));
            history = first > 0
                    ? getString(R.string.privacy_home_chart_range_since, from, to, from)
                    : getString(R.string.privacy_home_chart_range, from, to);
        }

        final int recordedDays = seen.size();
        final boolean chartable = recordedDays >= MIN_CHART_DAYS && count > 0;
        final CharSequence tooEarly = chartable ? null
                : quantityPlural(R.plurals.privacy_home_chart_too_early, recordedDays,
                        count(recordedDays));
        final CharSequence talkBack = getString(R.string.privacy_home_chart_talkback,
                String.valueOf(periodDays), count(totals.observed), count(totals.blocked),
                count(totals.apps), count(totals.trackers),
                state.mode == TrackerShieldManager.MODE_OFF
                        ? getString(R.string.privacy_home_chart_talkback_off)
                        : getString(R.string.privacy_home_chart_talkback_on));
        chart.setChartStyle(CHART_VARIANT, widthRatio(periodDays),
                periodDays == 7 ? Math.max(0, count - 1) : -1);
        chart.setData(peak, readouts, axis, shownObserved, shownBlocked, history, tooEarly,
                talkBack, chartable);
    }

    /** Denser than weekly when the recorded range is short, so the axis is never bare. */
    private static int labelStep(int count) {
        return count <= 10 ? 3 : count <= 20 ? 5 : 7;
    }

    private static float widthRatio(int periodDays) {
        if (CHART_VARIANT == TrackerBarChartView.STYLE_PILL) {
            return 0.50f;
        }
        switch (periodDays) {
            case 7:
                return 0.72f;
            case 90:
                return 0.60f;
            default:
                return 0.68f;
        }
    }

    private CharSequence quantityPlural(int id, long value, Object... args) {
        final int count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
        return mContext.getResources().getQuantityString(id, count, args);
    }

    private List<Row> buildRows(TrackerShieldManager manager, int filter, int periodDays) {
        final PackageManager pm = getPrefContext().getPackageManager();
        switch (filter) {
            case FILTER_BLOCKED:
                return blockedRows(manager, pm, periodDays);
            case FILTER_CHANGED:
                return changedRows(pm);
            case FILTER_ACCESS:
                return accessRows(manager, pm);
            default:
                return allRows(manager, pm, periodDays);
        }
    }

    private List<Row> allRows(TrackerShieldManager manager, PackageManager pm, int periodDays) {
        final List<Row> rows = new ArrayList<>();
        final Set<String> known = new HashSet<>();
        for (TrackerAppTotal app : manager.getTopApps(periodDays, MAX_ROWS)) {
            if (app.packageName == null || app.observed <= 0) {
                continue;
            }
            known.add(app.packageName);
            rows.add(new Row(app.packageName, label(pm, app.packageName), icon(pm, app.packageName),
                    quantity(R.plurals.privacy_home_row_lookups, app.observed))
                    .measured(app.observed));
        }
        final Map<String, Row> rest = new TreeMap<>();
        final List<String> candidates = new ArrayList<>();
        final AppWatchManager watch = AppWatchManager.getInstance();
        if (watch != null) {
            candidates.addAll(watch.getPackages());
        }
        Collections.addAll(candidates, manager.getStaticPackages());
        for (String packageName : candidates) {
            if (packageName == null || known.contains(packageName) || rest.containsKey(packageName)) {
                continue;
            }
            if (pm.getLaunchIntentForPackage(packageName) == null) {
                continue;
            }
            final CharSequence title = label(pm, packageName);
            rest.put(title + "\u0000" + packageName,
                    new Row(packageName, title, icon(pm, packageName),
                            text(R.string.privacy_home_no_lookups_row)));
        }
        rows.addAll(rest.values());
        return rows;
    }

    private List<Row> blockedRows(TrackerShieldManager manager, PackageManager pm, int periodDays) {
        // topApps ranks by lookups and clamps the limit, so the largest limit it accepts is the
        // only way to see an app that blocks a lot and resolves almost nothing.
        final List<TrackerAppTotal> totals =
                new ArrayList<>(List.of(manager.getTopApps(periodDays, TOP_APPS_LIMIT)));
        totals.removeIf(app -> app.packageName == null || app.blocked <= 0);
        totals.sort((left, right) -> left.blocked != right.blocked
                ? right.blocked - left.blocked
                : left.packageName.compareTo(right.packageName));
        final List<Row> rows = new ArrayList<>();
        for (TrackerAppTotal app : totals) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            rows.add(new Row(app.packageName, label(pm, app.packageName), icon(pm, app.packageName),
                    quantity(R.plurals.privacy_home_row_blocked, app.blocked))
                    .measured(app.blocked));
        }
        return rows;
    }

    private List<Row> changedRows(PackageManager pm) {
        final List<Row> rows = new ArrayList<>();
        final AppWatchManager watch = AppWatchManager.getInstance();
        if (watch == null) {
            return rows;
        }
        final List<Changed> changed = new ArrayList<>();
        for (String packageName : watch.getChangedPackages(CHANGED_DAYS)) {
            final List<AppWatchChange> events = watch.getChanges(packageName, 50);
            if (events.isEmpty()) {
                continue;
            }
            changed.add(new Changed(events.get(0).time, packageName, events.size()));
        }
        // Newest first, and the package name breaks ties: two packages changed in the same
        // millisecond, or by a clock that has never been set, must both survive the sort.
        changed.sort((left, right) -> left.time != right.time
                ? Long.compare(right.time, left.time)
                : left.packageName.compareTo(right.packageName));
        for (Changed row : changed) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            rows.add(new Row(row.packageName, label(pm, row.packageName),
                    icon(pm, row.packageName),
                    quantityPlural(R.plurals.privacy_home_row_changed, row.count,
                            count(row.count), relative(row.time)))
                    .measured(row.count));
        }
        return rows;
    }

    private static final class Changed {
        final long time;
        final String packageName;
        final int count;

        Changed(long time, String packageName, int count) {
            this.time = time;
            this.packageName = packageName;
            this.count = count;
        }
    }

    private List<Row> accessRows(TrackerShieldManager manager, PackageManager pm) {
        final Map<String, int[]> totals = new HashMap<>();
        final Map<String, Map<String, Integer>> byLabel = new LinkedHashMap<>();
        for (TrackerPermissionUse use : manager.getPermissionUsage(ACCESS_DAYS)) {
            if (use.packageName == null || use.opName == null || use.count <= 0) {
                continue;
            }
            final String label = permissionLabel(use.opName);
            if (label == null) {
                continue;
            }
            final int[] sum = totals.get(use.packageName);
            if (sum == null) {
                totals.put(use.packageName, new int[] {use.count});
            } else {
                sum[0] += use.count;
            }
            final Map<String, Integer> labels = byLabel.get(use.packageName);
            if (labels == null) {
                byLabel.put(use.packageName, new HashMap<>(Map.of(label, use.count)));
            } else {
                labels.merge(label, use.count, Integer::sum);
            }
        }
        final List<String> packages = new ArrayList<>(totals.keySet());
        packages.sort((left, right) -> totals.get(right)[0] - totals.get(left)[0]);
        final List<Row> rows = new ArrayList<>();
        for (String packageName : packages) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            final Map<String, Integer> labels = byLabel.get(packageName);
            final StringBuilder summary = new StringBuilder();
            if (labels != null) {
                final List<Map.Entry<String, Integer>> sorted =
                        new ArrayList<>(labels.entrySet());
                sorted.sort((left, right) -> right.getValue() - left.getValue());
                for (int i = 0; i < sorted.size() && i < 2; i++) {
                    if (summary.length() > 0) {
                        summary.append(" \u00b7 ");
                    }
                    summary.append(sorted.get(i).getKey()).append(' ')
                            .append(count(sorted.get(i).getValue()));
                }
            }
            rows.add(new Row(packageName, label(pm, packageName), icon(pm, packageName), summary)
                    .measured(totals.get(packageName)[0]));
        }
        return rows;
    }

    private CharSequence sectionTitle(int filter, int periodDays) {
        // Each tab states the window it actually reads, which is not the chart period.
        final String days = String.valueOf(filter == FILTER_CHANGED ? CHANGED_DAYS
                : filter == FILTER_ACCESS ? ACCESS_DAYS : periodDays);
        switch (filter) {
            case FILTER_BLOCKED:
                return text(R.string.privacy_home_list_blocked, days);
            case FILTER_CHANGED:
                return text(R.string.privacy_home_list_changed, days);
            case FILTER_ACCESS:
                return text(R.string.privacy_home_list_access, days);
            default:
                return text(R.string.privacy_home_list_all, days);
        }
    }

    private int emptyFor(int filter) {
        switch (filter) {
            case FILTER_BLOCKED:
                return R.string.privacy_home_no_blocked;
            case FILTER_CHANGED:
                return R.string.privacy_home_no_changed;
            case FILTER_ACCESS:
                return R.string.privacy_home_no_access;
            default:
                return R.string.privacy_home_empty;
        }
    }

    private void addRow(PreferenceCategory apps, Preference preference) {
        // The chips carry order 0; rows must sort after them, not by insertion accident.
        preference.setOrder(mRowPreferences.size() + 1);
        apps.addPreference(preference);
        mRowPreferences.add(preference);
    }

    private Preference appRow(Row row, long largest) {
        final TrackerAppRowPreference preference =
                new TrackerAppRowPreference(getPrefContext(), null);
        preference.setRow(row.title, row.summary,
                row.hasData && largest > 0 ? (float) row.value / largest : -1f, row.icon);
        preference.setOnPreferenceClickListener(pref -> {
            openApp(row.packageName);
            return true;
        });
        return preference;
    }

    private void openApp(String packageName) {
        final Bundle args = new Bundle();
        args.putString(TrackerAppDetailSettings.ARG_PACKAGE, packageName);
        new SubSettingLauncher(getContext())
                .setDestination(TrackerAppDetailSettings.class.getName())
                .setArguments(args)
                .setTitleText(label(getPrefContext().getPackageManager(), packageName))
                .setSourceMetricsCategory(getMetricsCategory())
                .launch();
    }

    private Preference message(String summary) {
        final Preference preference = new Preference(getPrefContext());
        preference.setSummary(summary);
        preference.setSelectable(false);
        return preference;
    }

    private String permissionLabel(String opName) {
        switch (opName) {
            case "android:camera":
                return text(R.string.tracker_shield_perm_camera);
            case "android:record_audio":
                return text(R.string.tracker_shield_perm_microphone);
            case "android:fine_location":
            case "android:coarse_location":
                return text(R.string.tracker_shield_perm_location);
            case "android:read_contacts":
                return text(R.string.tracker_shield_perm_contacts);
            case "android:read_call_log":
                return text(R.string.tracker_shield_perm_call_log);
            case "android:call_phone":
                return text(R.string.tracker_shield_perm_phone);
            case "android:read_sms":
                return text(R.string.tracker_shield_perm_sms);
            case "android:body_sensors":
                return text(R.string.tracker_shield_perm_body_sensors);
            case "android:read_calendar":
                return text(R.string.tracker_shield_perm_calendar);
            default:
                return null;
        }
    }

    private String count(long value) {
        return NumberFormat.getIntegerInstance(Locale.getDefault()).format(value);
    }

    private String quantity(int id, long value) {
        final int count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
        return mContext.getResources().getQuantityString(id, count, count(count));
    }

    private String text(int id, Object... args) {
        return args.length == 0 ? mContext.getString(id) : mContext.getString(id, args);
    }

    private CharSequence relative(long time) {
        if (time < PLAUSIBLE_EPOCH) {
            return text(R.string.tracker_shield_unknown_time);
        }
        return DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS);
    }

    private static int dayOf(long time) {
        return (int) ((time + java.util.TimeZone.getDefault().getOffset(time)) / DAY_MILLIS);
    }

    private static long millisOfDay(int day) {
        return day * DAY_MILLIS - java.util.TimeZone.getDefault().getOffset(day * DAY_MILLIS);
    }

    private CharSequence label(PackageManager pm, String packageName) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfoAsUser(packageName, 0,
                    UserHandle.myUserId()));
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    private Drawable icon(PackageManager pm, String packageName) {
        try {
            return pm.getApplicationIcon(pm.getApplicationInfoAsUser(packageName, 0,
                    UserHandle.myUserId()));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return pm.getDefaultActivityIcon();
        }
    }

    private static final class Row {
        final String packageName;
        final CharSequence title;
        final Drawable icon;
        final CharSequence summary;
        long value;
        boolean hasData;

        Row(String packageName, CharSequence title, Drawable icon, CharSequence summary) {
            this.packageName = packageName;
            this.title = title;
            this.icon = icon;
            this.summary = summary;
        }

        Row measured(long value) {
            this.value = value;
            this.hasData = true;
            return this;
        }
    }
}
