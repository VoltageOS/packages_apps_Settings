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

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.appwatch.AppWatchChange;
import android.app.appwatch.AppWatchComponent;
import android.app.appwatch.AppWatchManager;
import android.app.appwatch.AppWatchSnapshot;
import android.app.settings.SettingsEnums;
import android.app.trackershield.TrackerActivity;
import android.app.trackershield.TrackerBlocked;
import android.app.trackershield.TrackerEffectiveState;
import android.app.trackershield.TrackerMarker;
import android.app.trackershield.TrackerShieldManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;

import com.android.internal.util.voltage.VoltageUtils;
import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One app: what blocking does to it now, the trackers it was seen talking to, what it changed about
 * itself, and the few facts that identify the build. The name appears once, at the top.
 */
public class TrackerAppDetailSettings extends DashboardFragment {
    public static final String ARG_PACKAGE = "package";

    private static final String KEY_HEADER = "app_header";
    private static final String KEY_STATS = "stats";
    private static final String KEY_PROFILE = "profile";
    private static final String KEY_TRACKERS = "trackers";
    private static final String KEY_CHANGES = "changes";
    private static final String KEY_DETAILS = "details";
    private static final String KEY_VERSION = "version";
    private static final String KEY_SIGNING = "signing";
    private static final String KEY_COMPONENTS = "components";
    private static final String KEY_CLEAR = "action_clear";

    private static final int PROFILE_INHERIT = 0;
    private static final int PROFILE_OBSERVE = 1;
    private static final int PROFILE_BALANCED = 2;
    private static final int PROFILE_STRICT = 3;
    private static final int PROFILE_CUSTOM = 4;

    private static final long PAUSE_MILLIS = 60L * 60L * 1000L;
    private static final long PLAUSIBLE_EPOCH = 946684800000L;
    private static final long WEEK_MILLIS = 7L * 24L * 60L * 60L * 1000L;

    /** The window every number on this page uses. */
    private static final int DAYS = 14;
    private static final int CHANGE_LIMIT = 60;
    private static final int CHANGES_SHOWN = 3;
    private static final long APPLY_GRACE_MS = 3000L;
    private static final long APPLY_FOLLOW_UP_MS = 1500L;

    private final TrackerRefresh mWork = new TrackerRefresh();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private long mLastWriteAt;

    private TrackerActivity[] mActivity = new TrackerActivity[0];
    private int[] mAllowed = new int[0];
    private TrackerMarker[] mMarkers = new TrackerMarker[0];
    private boolean mBlocking;
    private boolean mPaused;
    private boolean mHasNetwork;
    private boolean mOff;
    private boolean mScanLoaded;
    private boolean mScanPartial;

    private String mPackageName;
    private Context mContext;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.PRIVACY_CONTROLS;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.tracker_app_settings;
    }

    @Override
    protected String getLogTag() {
        return "TrackerAppDetail";
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mContext = requireContext().getApplicationContext();
        mPackageName = requireArguments().getString(ARG_PACKAGE);
        bindProtection();
        bindDetails();
        bindClear();
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onDestroy() {
        mWork.shutdown();
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** One card holds the three choices and, while blocking applies, the way out of it. */
    private void bindProtection() {
        final Preference preference = findPreference(KEY_PROFILE);
        if (!(preference instanceof TrackerAppProtectionPreference)) {
            return;
        }
        final TrackerAppProtectionPreference protection =
                (TrackerAppProtectionPreference) preference;
        protection.setOnProfileSelectedListener(this::onProfileSelected);
        protection.setActions(this::togglePause, () -> {
            if (mPackageName != null) {
                VoltageUtils.restartApp(mPackageName, mContext);
            }
        });
    }

    private void togglePause() {
        final TrackerShieldManager manager = TrackerShieldManager.getInstance();
        if (manager == null || mPackageName == null) {
            return;
        }
        final String packageName = mPackageName;
        noteWrite();
        mWork.execute(() -> manager.setPauseUntil(packageName,
                manager.getPauseUntil(packageName) > System.currentTimeMillis()
                        ? 0 : System.currentTimeMillis() + PAUSE_MILLIS));
        refresh();
    }

    private void onProfileSelected(int choice) {
        final TrackerShieldManager manager = TrackerShieldManager.getInstance();
        if (manager == null || mPackageName == null) {
            return;
        }
        final String packageName = mPackageName;
        noteWrite();
        mWork.execute(() -> {
            switch (choice) {
                case TrackerAppProtectionPreference.PROFILE_NEVER:
                    manager.setProfile(packageName, PROFILE_OBSERVE, 0);
                    break;
                case TrackerAppProtectionPreference.PROFILE_BLOCK:
                    manager.setProfile(packageName, PROFILE_BALANCED, 0);
                    break;
                default:
                    manager.setProfile(packageName, PROFILE_INHERIT, 0);
                    break;
            }
        });
        refresh();
    }

    private void noteWrite() {
        mLastWriteAt = System.currentTimeMillis();
        scheduleFollowUp(APPLY_FOLLOW_UP_MS);
    }

    private void scheduleFollowUp(long delayMs) {
        mHandler.removeCallbacksAndMessages(null);
        mHandler.postDelayed(this::refresh, delayMs);
    }

    private boolean isApplying() {
        return System.currentTimeMillis() - mLastWriteAt < APPLY_GRACE_MS;
    }

    private void bindDetails() {
        final Preference version = findPreference(KEY_VERSION);
        if (version != null) {
            version.setOnPreferenceClickListener(preference -> {
                final PackageManager pm = mContext.getPackageManager();
                showMessage(getString(R.string.tracker_app_details_version),
                        getString(R.string.tracker_app_details_version_summary,
                                versionName(pm), mPackageName));
                return true;
            });
        }
        final Preference signing = findPreference(KEY_SIGNING);
        if (signing != null) {
            signing.setOnPreferenceClickListener(preference -> {
                final Activity activity = getActivity();
                mWork.execute(() -> {
                    if (TrackerRefresh.isGone(activity)) {
                        return;
                    }
                    final List<AppWatchSnapshot> snapshots = snapshots();
                    mWork.post(activity, () -> {
                        if (isAdded()) {
                            showSigningDialog(snapshots);
                        }
                    });
                });
                return true;
            });
        }
        final Preference components = findPreference(KEY_COMPONENTS);
        if (components != null) {
            components.setOnPreferenceClickListener(preference -> {
                final Activity activity = getActivity();
                mWork.execute(() -> {
                    if (TrackerRefresh.isGone(activity)) {
                        return;
                    }
                    final List<AppWatchComponent> componentRows = components();
                    mWork.post(activity, () -> {
                        if (isAdded()) {
                            showComponentsDialog(componentRows);
                        }
                    });
                });
                return true;
            });
        }
    }

    private void bindClear() {
        final Preference clear = findPreference(KEY_CLEAR);
        if (clear != null) {
            clear.setOnPreferenceClickListener(preference -> {
                confirmClear();
                return true;
            });
        }
    }

    private void confirmClear() {
        if (!isAdded()) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.tracker_app_clear_title)
                .setMessage(R.string.tracker_app_clear_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.tracker_app_clear_row, (dialog, which) -> {
                    final TrackerShieldManager manager = TrackerShieldManager.getInstance();
                    if (manager != null && mPackageName != null) {
                        final String packageName = mPackageName;
                        mWork.execute(() -> manager.clearHistory(packageName));
                        refresh();
                    }
                })
                .show();
    }

    private void refresh() {
        final TrackerShieldManager manager = TrackerShieldManager.getInstance();
        final Preference header = findPreference(KEY_HEADER);
        final Preference stats = findPreference(KEY_STATS);
        final PreferenceCategory trackers = findPreference(KEY_TRACKERS);
        final PreferenceCategory changes = findPreference(KEY_CHANGES);
        final PreferenceCategory details = findPreference(KEY_DETAILS);
        final Preference components = findPreference(KEY_COMPONENTS);
        if (manager == null || mPackageName == null || header == null || stats == null
                || trackers == null || changes == null || details == null || components == null) {
            return;
        }
        final PackageManager pm = mContext.getPackageManager();
        final String packageName = mPackageName;
        final boolean needScan = !mScanLoaded;
        final Activity activity = getActivity();
        final int generation = mWork.next();
        mWork.execute(() -> {
            if (TrackerRefresh.isGone(activity)) {
                return;
            }
            final TrackerEffectiveState state = manager.getEffectiveState();
            final int profile = manager.getProfile(packageName);
            final long pauseUntil = manager.getPauseUntil(packageName);
            final long now = System.currentTimeMillis();
            final boolean paused = pauseUntil > now;
            final boolean hasNetwork = pm.checkPermission(Manifest.permission.INTERNET,
                    packageName) == PackageManager.PERMISSION_GRANTED;
            final boolean blocking = state.mode == TrackerShieldManager.MODE_BLOCK
                    && profile != PROFILE_OBSERVE && !paused;

            final TrackerActivity[] activityRows = hasNetwork
                    ? manager.getActivity(packageName) : new TrackerActivity[0];
            final int[] allowed = manager.getAllowedTrackers(packageName);
            final long[] blockedTotal = {0};
            for (TrackerBlocked row : manager.getBlocked(packageName, DAYS)) {
                blockedTotal[0] += row.count;
            }
            final long blocked = blockedTotal[0];
            final List<ChangeGroup> changeGroups = changeGroups();
            final int componentCount = components().size();
            final Drawable icon = icon(pm);
            final CharSequence label = label(pm);
            final boolean off = state.mode == TrackerShieldManager.MODE_OFF;

            mWork.post(activity, generation, () -> {
                if (!isAdded()) {
                    return;
                }
                bindHeader(header, label, statusLine(state, profile, blocking, paused, off), icon,
                        blocking, off);
                bindStats(stats, activityRows, blocked);
                bindProfile(profile, paused, blocking, pauseUntil, now);
                mActivity = activityRows;
                mAllowed = allowed;
                mBlocking = blocking;
                mPaused = paused;
                mHasNetwork = hasNetwork;
                mOff = off;
                bindTrackers(trackers);
                bindChanges(changes, changeGroups);
                components.setTitle(getString(R.string.tracker_app_components_row,
                        count(componentCount)));
                details.setVisible(true);
                if (!state.applied && isApplying()) {
                    scheduleFollowUp(APPLY_GRACE_MS + 100L);
                }
            });
            if (needScan) {
                final TrackerMarker[] markers = manager.getStaticFindings(packageName);
                final boolean partial = manager.isStaticScanPartial(packageName);
                mWork.post(activity, generation, () -> {
                    if (!isAdded()) {
                        return;
                    }
                    mMarkers = markers;
                    mScanPartial = partial;
                    mScanLoaded = true;
                    bindTrackers(trackers);
                });
            }
        });
    }

    private CharSequence statusLine(TrackerEffectiveState state, int profile, boolean blocking,
            boolean paused, boolean off) {
        if (off) {
            return getString(R.string.tracker_app_status_off);
        }
        if (!state.applied) {
            return getString(isApplying() ? R.string.tracker_app_status_applying
                    : R.string.tracker_app_status_not_applied);
        }
        if (paused) {
            return getString(R.string.tracker_app_status_paused);
        }
        if (profile == PROFILE_OBSERVE) {
            return getString(R.string.tracker_app_status_never);
        }
        if (state.mode != TrackerShieldManager.MODE_BLOCK) {
            return getString(R.string.tracker_app_status_recording);
        }
        return getString(profile == PROFILE_INHERIT
                ? R.string.tracker_app_status_system : R.string.tracker_app_status_app);
    }

    private void bindHeader(Preference header, CharSequence label, CharSequence status,
            Drawable icon, boolean blocking, boolean off) {
        if (header instanceof TrackerAppHeaderPreference) {
            // The app bar already reserves the height of a title; leaving it empty is a blank
            // band above the first card, so the name goes there and the card states the mode.
            requireActivity().setTitle(label);
            ((TrackerAppHeaderPreference) header).setApp(label, status, icon, blocking, off);
        }
    }

    private void bindStats(Preference stats, TrackerActivity[] activity, long blocked) {
        long lookups = 0;
        for (TrackerActivity row : activity) {
            lookups += row.queries;
        }
        if (stats instanceof TrackerStatsPreference) {
            ((TrackerStatsPreference) stats).setStats(count(lookups),
                    getString(R.string.tracker_app_stats_lookups), null,
                    count(blocked), getString(R.string.tracker_app_stats_blocked),
                    getString(R.string.tracker_app_stats_lag));
        }
    }

    private void bindProfile(int profile, boolean paused, boolean blocking, long pauseUntil,
            long now) {
        final Preference preference = findPreference(KEY_PROFILE);
        if (!(preference instanceof TrackerAppProtectionPreference)) {
            return;
        }
        final int choice;
        switch (profile) {
            case PROFILE_OBSERVE:
                choice = TrackerAppProtectionPreference.PROFILE_NEVER;
                break;
            case PROFILE_BALANCED:
            case PROFILE_STRICT:
            case PROFILE_CUSTOM:
                choice = TrackerAppProtectionPreference.PROFILE_BLOCK;
                break;
            default:
                choice = TrackerAppProtectionPreference.PROFILE_SYSTEM;
                break;
        }
        ((TrackerAppProtectionPreference) preference).setChoice(choice);
        bindRecovery(paused, blocking, pauseUntil, now);
    }

    /**
     * The same card carries the recovery block, shown only while blocking applies: pausing
     * something that is not blocking would be a button that does nothing.
     */
    private void bindRecovery(boolean paused, boolean blocking, long pauseUntil, long now) {
        final Preference preference = findPreference(KEY_PROFILE);
        if (!(preference instanceof TrackerAppProtectionPreference)) {
            return;
        }
        final int minutes = Math.max(1, (int) Math.ceil((pauseUntil - now) / 60000d));
        ((TrackerAppProtectionPreference) preference).setRecovery(blocking || paused, paused,
                paused
                        ? getString(R.string.tracker_app_paused_for,
                                quantity(R.plurals.tracker_app_paused_minutes, minutes,
                                        count(minutes)))
                        : getString(R.string.tracker_app_recovery_state));
    }

    private void bindTrackers(PreferenceCategory category) {
        category.removeAll();
        if (mOff) {
            category.setVisible(true);
            category.setTitle(R.string.tracker_app_trackers_title);
            category.addPreference(note(getString(R.string.tracker_app_off)));
            return;
        }
        if (!mHasNetwork) {
            category.setVisible(true);
            category.setTitle(R.string.tracker_app_trackers_title);
            category.addPreference(note(getString(R.string.tracker_app_no_permission)));
            return;
        }

        final Map<Integer, long[]> byTracker = new LinkedHashMap<>();
        final Map<Integer, String> names = new LinkedHashMap<>();
        long lookups = 0;
        for (TrackerActivity row : mActivity) {
            lookups += row.queries;
            names.put(row.trackerId, TextUtils.isEmpty(row.trackerName)
                    ? getString(R.string.tracker_shield_unknown_tracker) : row.trackerName);
            final long[] aggregate = byTracker.get(row.trackerId);
            if (aggregate == null) {
                byTracker.put(row.trackerId, new long[] {row.queries, row.lastSeen});
            } else {
                aggregate[0] += row.queries;
                aggregate[1] = Math.max(aggregate[1], row.lastSeen);
            }
        }
        final List<String> declared = new ArrayList<>();
        for (TrackerMarker marker : mMarkers) {
            final String name = TextUtils.isEmpty(marker.trackerName)
                    ? getString(R.string.tracker_shield_unknown_tracker) : marker.trackerName;
            if (!declared.contains(name)) {
                declared.add(name);
            }
        }

        category.setVisible(true);
        category.setTitle(R.string.tracker_app_trackers_title);
        // Declared and observed are both labelled facts, never added up: the chip says which
        // one a row is about, and the subheader holds the ones with no traffic at all.
        category.addPreference(note(byTracker.isEmpty()
                ? getString(R.string.tracker_app_no_network)
                : getString(R.string.tracker_app_trackers_subtitle,
                        quantity(R.plurals.privacy_home_row_lookups, lookups),
                        quantity(R.plurals.tracker_app_tracker_count, byTracker.size(),
                                count(byTracker.size())))));
        if (mScanPartial) {
            category.addPreference(note(getString(R.string.tracker_app_partial_scan)));
        }

        final List<String> observedNames = new ArrayList<>(names.values());
        for (Map.Entry<Integer, long[]> entry : byTracker.entrySet()) {
            final int trackerId = entry.getKey();
            final long trackerLookups = entry.getValue()[0];
            final long lastSeen = entry.getValue()[1];
            final String name = names.get(trackerId);
            final boolean isAllowed = contains(mAllowed, trackerId);
            category.addPreference(trackerRow(trackerId, name,
                    declared.contains(name),
                    stateLabel(isAllowed, mBlocking, mPaused),
                    quantity(R.plurals.tracker_app_row_history, trackerLookups,
                            count(trackerLookups), day(lastSeen)),
                    true, !isAllowed, mBlocking));
        }
        if (!mScanLoaded) {
            category.addPreference(note(getString(R.string.tracker_app_scan_pending)));
            return;
        }
        final List<String> declaredOnly = new ArrayList<>();
        for (String name : declared) {
            if (!observedNames.contains(name)) {
                declaredOnly.add(name);
            }
        }
        if (!declaredOnly.isEmpty()) {
            category.addPreference(subheader(getString(R.string.tracker_app_declared_header)));
            for (String name : declaredOnly) {
                // The line below already says "Declared in the app", so no chip on these.
                category.addPreference(trackerRow(-1, name, false,
                        getString(R.string.tracker_app_declared_only), null, false, false,
                        mBlocking));
            }
        }
    }

    private CharSequence stateLabel(boolean allowed, boolean blocking, boolean paused) {
        if (allowed) {
            return getString(R.string.tracker_app_row_state_allowed);
        }
        if (!blocking) {
            return getString(R.string.tracker_app_row_state_recording);
        }
        return getString(R.string.tracker_app_row_state_blocking);
    }

    private Preference trackerRow(int trackerId, String name, boolean declared,
            CharSequence state, CharSequence history, boolean hasSwitch, boolean blocked,
            boolean blocking) {
        final TrackerTrackedRowPreference row =
                new TrackerTrackedRowPreference(getPrefContext(), null);
        row.setRow(name, state, history, declared, hasSwitch, blocked, newState -> {
            final TrackerShieldManager manager = TrackerShieldManager.getInstance();
            if (manager == null || mPackageName == null || trackerId < 0) {
                return;
            }
            final String packageName = mPackageName;
            noteWrite();
            mWork.execute(() -> manager.setTrackerAllowed(packageName, trackerId, !newState));
            refresh();
        });
        return row;
    }

    private void bindChanges(PreferenceCategory category, List<ChangeGroup> groups) {
        category.removeAll();
        category.setVisible(true);
        category.setTitle(R.string.tracker_app_changes_title);
        if (groups.isEmpty()) {
            category.addPreference(note(getString(R.string.app_watch_no_changes)));
            return;
        }
        final int shown = Math.min(CHANGES_SHOWN, groups.size());
        for (int i = 0; i < shown; i++) {
            final ChangeGroup group = groups.get(i);
            final Preference row = new Preference(getPrefContext());
            row.setTitle(group.label);
            row.setSummary(changeSummary(group));
            row.setSelectable(false);
            category.addPreference(row);
        }
        if (groups.size() > shown) {
            final Preference more = new Preference(getPrefContext());
            more.setTitle(getString(R.string.tracker_app_changes_see_all, groups.size()));
            more.setOnPreferenceClickListener(preference -> {
                showAllChanges(groups);
                return true;
            });
            category.addPreference(more);
        }
    }

    private CharSequence changeSummary(ChangeGroup group) {
        // Two is "twice" in the same breath as "once"; plurals cannot say that.
        final CharSequence times = group.count == 2
                ? getString(R.string.tracker_app_change_twice)
                : quantity(R.plurals.tracker_app_change_times, group.count, count(group.count));
        final boolean relative = System.currentTimeMillis() - group.newest < WEEK_MILLIS;
        if (relative) {
            // "changed twice yesterday" reads as a sentence; "on yesterday" does not.
            final String when = lower(day(group.newest));
            if (TextUtils.isEmpty(group.state)) {
                return getString(R.string.tracker_app_change_summary_relative, times, when);
            }
            return getString(R.string.tracker_app_change_summary_relative_state, times, when,
                    group.state);
        }
        if (TextUtils.isEmpty(group.state)) {
            return getString(R.string.tracker_app_change_summary, times, day(group.newest));
        }
        return getString(R.string.tracker_app_change_summary_state, times, day(group.newest),
                group.state);
    }

    private static String lower(CharSequence text) {
        if (text == null || text.length() == 0) {
            return "";
        }
        final String value = text.toString();
        return Character.toLowerCase(value.charAt(0)) + value.substring(1);
    }

    private void showAllChanges(List<ChangeGroup> groups) {
        final StringBuilder text = new StringBuilder();
        for (ChangeGroup group : groups) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(group.label).append(": ").append(changeSummary(group));
            if (!TextUtils.isEmpty(group.detail)) {
                text.append(" \u00b7 ").append(group.detail);
            }
        }
        showMessage(getString(R.string.tracker_app_changes_title), text);
    }

    /** One row per permission and day, so a grant flapping twice on a day reads as one event. */
    private List<ChangeGroup> changeGroups() {
        final List<ChangeGroup> groups = new ArrayList<>();
        final AppWatchManager watch = AppWatchManager.getInstance();
        if (watch == null) {
            return groups;
        }
        final Map<String, ChangeGroup> byKey = new LinkedHashMap<>();
        for (AppWatchChange event : watch.getChanges(mPackageName, CHANGE_LIMIT)) {
            final CharSequence kind = changeLabel(event.kind);
            if (kind == null) {
                continue;
            }
            final String label = permissionLabel(event);
            final String key = event.kind + "\\u0000" + label + "\\u0000" + dayOf(event.time);
            ChangeGroup group = byKey.get(key);
            if (group == null) {
                group = new ChangeGroup();
                group.label = label;
                group.detail = event.detail;
                group.newest = event.time;
                group.state = state(event.newValue);
                byKey.put(key, group);
                groups.add(group);
            }
            group.count++;
            if (event.time > group.newest) {
                group.newest = event.time;
                group.state = event.newValue == null ? group.state : state(event.newValue);
                group.detail = event.detail;
            }
        }
        return groups;
    }

    private static final class ChangeGroup {
        String label;
        String detail;
        CharSequence state;
        int count;
        long newest;
    }

    private List<AppWatchComponent> components() {
        final AppWatchManager watch = AppWatchManager.getInstance();
        return watch == null ? new ArrayList<>() : watch.getComponents(mPackageName);
    }

    private List<AppWatchSnapshot> snapshots() {
        final AppWatchManager watch = AppWatchManager.getInstance();
        return watch == null ? new ArrayList<>() : watch.getSnapshots(mPackageName);
    }

    /**
     * All of them, grouped by kind, with the name on the left and what is true about it in its own
     * column, so names line up instead of each line carrying its own suffix.
     */
    private void showComponentsDialog(List<AppWatchComponent> components) {
        if (components.isEmpty()) {
            showMessage(getString(R.string.tracker_app_components_row, 0),
                    getString(R.string.app_watch_no_components));
            return;
        }
        final Map<String, List<AppWatchComponent>> byKind = new LinkedHashMap<>();
        for (AppWatchComponent component : components) {
            final String kind = TextUtils.isEmpty(component.kind)
                    ? getString(R.string.tracker_app_component_kind_other) : component.kind;
            byKind.computeIfAbsent(kind, k -> new ArrayList<>()).add(component);
        }
        final List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, List<AppWatchComponent>> entry : byKind.entrySet()) {
            rows.add(Row.header(getString(R.string.tracker_app_component_header, entry.getKey(),
                    count(entry.getValue().size()))));
            for (AppWatchComponent component : entry.getValue()) {
                final int dot = component.name.lastIndexOf('.');
                // A zero-width space after "$" lets a long inner-class name break between the
                // parts instead of in the middle of a word.
                final String simple = dot > 0 ? component.name.substring(dot + 1)
                        : component.name;
                rows.add(Row.of(simple.replace("$", "$\u200b"),
                        getString(component.exported
                                ? R.string.app_watch_component_exported
                                : R.string.app_watch_component_not_exported)));
            }
        }
        showRows(getString(R.string.tracker_app_components_row, count(components.size())), rows);
    }

    private void showSigningDialog(List<AppWatchSnapshot> snapshots) {
        if (snapshots.isEmpty()) {
            showMessage(getString(R.string.tracker_app_signing_row),
                    getString(R.string.app_watch_never_snapshotted));
            return;
        }
        final AppWatchSnapshot newest = snapshots.get(0);
        final String[] signers = newest.signers == null || newest.signers.isEmpty()
                ? new String[0] : newest.signers.split(",");
        final StringBuilder text = new StringBuilder();
        text.append(getString(R.string.app_watch_signer)).append(": ")
                .append(signerText(newest.certStatus, signers))
                .append('\n')
                .append(getString(R.string.app_watch_installer)).append(": ")
                .append(TextUtils.isEmpty(newest.installer)
                        ? getString(R.string.app_watch_installer_sideloaded) : newest.installer)
                .append('\n')
                .append(getString(R.string.app_watch_snapshots_summary, snapshots.size(),
                        day(newest.collectedAt)));
        showMessage(getString(R.string.tracker_app_signing_row), text);
    }

    private CharSequence signerText(String certStatus, String[] signers) {
        if (signers.length == 0) {
            return getString(R.string.app_watch_signer_unknown);
        }
        if ("multiple-signers".equals(certStatus)) {
            final StringBuilder all = new StringBuilder();
            for (String digest : signers) {
                if (all.length() > 0) {
                    all.append(", ");
                }
                all.append(getString(R.string.app_watch_signer_summary,
                        shortDigest(digest)));
            }
            return all;
        }
        final String current = shortDigest(signers[signers.length - 1]);
        return signers.length > 1
                ? getString(R.string.app_watch_signer_summary_lineage, current,
                        signers.length - 1)
                : getString(R.string.app_watch_signer_summary, current);
    }

    /** One line of a dialog list: a header, or a name and the fact about it. */
    private static final class Row {
        final CharSequence text;
        final CharSequence flag;
        final boolean header;

        private Row(CharSequence text, CharSequence flag, boolean header) {
            this.text = text;
            this.flag = flag;
            this.header = header;
        }

        static Row header(CharSequence text) {
            return new Row(text, null, true);
        }

        static Row of(CharSequence text, CharSequence flag) {
            return new Row(text, flag, false);
        }
    }

    /**
     * A long text in a dialog whose title and button cannot move: the text becomes rows of a real
     * list, so it scrolls inside its own box instead of sliding up over the title.
     */
    private void showMessage(CharSequence title, CharSequence text) {
        final List<Row> rows = new ArrayList<>();
        for (String line : text.toString().split("\n", -1)) {
            rows.add(Row.of(line, null));
        }
        showRows(title, rows);
    }

    private void showRows(CharSequence title, List<Row> rows) {
        if (!isAdded()) {
            return;
        }
        final Context context = requireContext();
        final DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        final View view = getLayoutInflater().inflate(R.layout.tracker_dialog, null);
        final ListView list = (ListView) view.findViewById(R.id.dialog_list);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return rows.get(position).header ? 1 : 0;
            }

            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return false;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                final Row row = rows.get(position);
                final View rowView = convertView != null ? convertView
                        : getLayoutInflater().inflate(row.header
                                ? R.layout.tracker_dialog_header
                                : R.layout.tracker_dialog_row, parent, false);
                final TextView text = (TextView) rowView.findViewById(R.id.dialog_row_text);
                if (text != null) {
                    text.setText(row.text);
                }
                final TextView flag = (TextView) rowView.findViewById(R.id.dialog_row_flag);
                if (flag != null) {
                    flag.setText(row.flag);
                    flag.setVisibility(TextUtils.isEmpty(row.flag) ? View.GONE : View.VISIBLE);
                }
                return rowView;
            }
        };
        // A row scrolling out is clipped against this pad, so no glyph can reach the title.
        final int pad = Math.round(6 * metrics.density);
        list.setPadding(0, pad, 0, pad);
        list.setClipToPadding(true);
        list.setAdapter(adapter);
        final int chrome = (int) (150 * metrics.density);
        final int maxList = (int) (metrics.heightPixels * 0.80f) - chrome;
        final int minList = (int) (48 * metrics.density);
        list.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, minList));
        new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        // The list gets an exact height of its own, so it clips its rows and the button keeps its
        // place whatever the scroll position. Measured with the width the dialog really gives the
        // rows, because a narrower dialog makes the same text wrap onto more lines.
        list.post(() -> {
            final int width = list.getWidth() - list.getPaddingLeft() - list.getPaddingRight();
            if (width <= 0) {
                return;
            }
            int wanted = 0;
            for (int i = 0; i < rows.size(); i++) {
                final View rowView = adapter.getView(i, null, list);
                rowView.measure(View.MeasureSpec.makeMeasureSpec(width,
                                View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                wanted += rowView.getMeasuredHeight();
            }
            final boolean scrolls = wanted + 2 * pad > maxList;
            if (!scrolls) {
                // Nothing to scroll, so the list needs no room under its last row.
                list.setPadding(0, pad, 0, 0);
            }
            final int listHeight = Math.max(minList,
                    Math.min(wanted + pad + (scrolls ? pad : 0) + (int) metrics.density, maxList));
            list.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, listHeight));
        });
    }

    private static String shortDigest(String digest) {
        if (digest == null) {
            return "";
        }
        return digest.length() > 16 ? digest.substring(0, 16) : digest;
    }

    private static boolean contains(int[] ids, int id) {
        for (int value : ids) {
            if (value == id) {
                return true;
            }
        }
        return false;
    }

    private CharSequence changeLabel(String kind) {
        switch (kind) {
            case AppWatchChange.PERMISSION_ADDED:
                return getString(R.string.app_watch_perm_added);
            case AppWatchChange.PERMISSION_REMOVED:
                return getString(R.string.app_watch_perm_removed);
            case AppWatchChange.GRANT_CHANGED:
                return getString(R.string.app_watch_grant_changed);
            case AppWatchChange.SIGNER_CHANGED:
                return getString(R.string.app_watch_signer_changed);
            case AppWatchChange.SIGNER_ROTATED:
                return getString(R.string.app_watch_signer_rotated);
            case AppWatchChange.INSTALLER_CHANGED:
                return getString(R.string.app_watch_installer_changed);
            case AppWatchChange.COMPONENT_ADDED:
                return getString(R.string.app_watch_component_added);
            case AppWatchChange.COMPONENT_REMOVED:
                return getString(R.string.app_watch_component_removed);
            case AppWatchChange.COMPONENT_EXPORTED:
                return getString(R.string.app_watch_component_export_changed);
            case AppWatchChange.COMPONENT_PERMISSION_CHANGED:
                return getString(R.string.app_watch_component_permission);
            case AppWatchChange.TRACKER_ADDED:
                return getString(R.string.app_watch_tracker_added);
            case AppWatchChange.TRACKER_REMOVED:
                return getString(R.string.app_watch_tracker_removed);
            case AppWatchChange.REINSTALL:
                return getString(R.string.app_watch_reinstall);
            default:
                return null;
        }
    }

    /**
     * A change row is about one permission, so the permission leads: mapped to a plain label, with
     * the raw permission name kept as the detail. Other kinds keep the event's own wording.
     */
    private String permissionLabel(AppWatchChange event) {
        final boolean permissionChange = AppWatchChange.PERMISSION_ADDED.equals(event.kind)
                || AppWatchChange.PERMISSION_REMOVED.equals(event.kind)
                || AppWatchChange.GRANT_CHANGED.equals(event.kind);
        if (permissionChange && !TextUtils.isEmpty(event.detail)) {
            final String mapped = permissionName(event.detail);
            return mapped != null ? mapped : humanise(event.detail);
        }
        final CharSequence kind = changeLabel(event.kind);
        return kind == null ? "" : kind.toString();
    }

    private String permissionName(String permission) {
        switch (permission) {
            case Manifest.permission.BODY_SENSORS:
                return getString(R.string.tracker_shield_perm_body_sensors);
            case Manifest.permission.CAMERA:
                return getString(R.string.tracker_shield_perm_camera);
            case Manifest.permission.RECORD_AUDIO:
                return getString(R.string.tracker_shield_perm_microphone);
            case Manifest.permission.ACCESS_FINE_LOCATION:
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return getString(R.string.tracker_shield_perm_location);
            case Manifest.permission.READ_CONTACTS:
                return getString(R.string.tracker_shield_perm_contacts);
            case Manifest.permission.READ_CALL_LOG:
                return getString(R.string.tracker_shield_perm_call_log);
            case Manifest.permission.CALL_PHONE:
                return getString(R.string.tracker_shield_perm_phone);
            case Manifest.permission.READ_SMS:
                return getString(R.string.tracker_shield_perm_sms);
            case Manifest.permission.READ_CALENDAR:
                return getString(R.string.tracker_shield_perm_calendar);
            case Manifest.permission.POST_NOTIFICATIONS:
                return getString(R.string.tracker_shield_perm_notifications);
            case Manifest.permission.READ_MEDIA_IMAGES:
            case Manifest.permission.READ_MEDIA_VIDEO:
                return getString(R.string.tracker_shield_perm_photos);
            case Manifest.permission.BLUETOOTH_CONNECT:
                return getString(R.string.tracker_shield_perm_nearby);
            case Manifest.permission.READ_PHONE_STATE:
                return getString(R.string.tracker_shield_perm_phone_state);
            case Manifest.permission.ACTIVITY_RECOGNITION:
                return getString(R.string.tracker_shield_perm_activity);
            case Manifest.permission.ACCESS_BACKGROUND_LOCATION:
                return getString(R.string.tracker_shield_perm_background_location);
            default:
                return null;
        }
    }

    /** "android.permission.OTHER_SENSORS" becomes "Other sensors". */
    private static String humanise(String permission) {
        final String name = permission.substring(permission.lastIndexOf('.') + 1)
                .replace('_', ' ').toLowerCase(Locale.getDefault());
        return name.isEmpty() ? permission
                : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The stored words are stored as data; the page says them as a person would. */
    private CharSequence state(String value) {
        if (value == null) {
            return null;
        }
        if ("granted".equals(value)) {
            return getString(R.string.tracker_app_state_granted);
        }
        if ("denied".equals(value)) {
            return getString(R.string.tracker_app_state_denied);
        }
        return value;
    }

    private int dayOf(long time) {
        final Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time < PLAUSIBLE_EPOCH ? System.currentTimeMillis() : time);
        return calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR);
    }

    /** Relative inside the last week, a plain day and month outside it. */
    private CharSequence day(long time) {
        if (time < PLAUSIBLE_EPOCH) {
            return getString(R.string.tracker_shield_unknown_time);
        }
        final long now = System.currentTimeMillis();
        if (now - time < WEEK_MILLIS) {
            return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.DAY_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE);
        }
        return new SimpleDateFormat("d MMM", Locale.getDefault()).format(new Date(time));
    }

    private String quantity(int id, long value) {
        final int count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
        return mContext.getResources().getQuantityString(id, count, count(count));
    }

    /** Two numbers, one of which picks the plural form. */
    private String quantity(int id, long value, Object... args) {
        final int count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
        return mContext.getResources().getQuantityString(id, count, args);
    }

    private String count(long value) {
        return NumberFormat.getIntegerInstance(Locale.getDefault()).format(value);
    }

    private CharSequence label(PackageManager pm) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfoAsUser(mPackageName, 0,
                    UserHandle.myUserId()));
        } catch (PackageManager.NameNotFoundException e) {
            return mPackageName;
        }
    }

    private CharSequence versionName(PackageManager pm) {
        try {
            final PackageInfo info = pm.getPackageInfoAsUser(mPackageName, 0,
                    UserHandle.myUserId());
            return info.versionName == null ? "" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private Drawable icon(PackageManager pm) {
        try {
            return pm.getApplicationIcon(pm.getApplicationInfoAsUser(mPackageName, 0,
                    UserHandle.myUserId()));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return pm.getDefaultActivityIcon();
        }
    }

    /** A line of plain text: the title holds it, so the row has no blank title area. */
    private Preference note(CharSequence text) {
        final Preference preference = new Preference(getPrefContext());
        preference.setTitle(text);
        preference.setSelectable(false);
        return preference;
    }

    private Preference subheader(CharSequence text) {
        final Preference preference = note(text);
        preference.setLayoutResource(R.layout.tracker_subheader);
        return preference;
    }
}
