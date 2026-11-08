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

import android.app.trackershield.ITrackerDexScanner;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class TrackerDexScanner {
    static final int MAX_DEX_ENTRIES = 32;
    static final int MAX_STRINGS = 400_000;
    static final long TIME_BUDGET_NS = 10_000_000_000L;

    private static final int MIN_DEX_LENGTH = 112;
    private static final int STRING_IDS_SIZE_OFFSET = 0x38;
    private static final int STRING_IDS_OFF_OFFSET = 0x3C;
    private static final String DEX_PREFIX = "classes";
    private static final String DEX_SUFFIX = ".dex";

    private TrackerDexScanner() {
    }

    static String[] findMarkers(FileDescriptor apk, String[] prefixes, int maxBytes) {
        final Set<String> found = new LinkedHashSet<>();
        boolean incomplete = false;
        if (apk != null && prefixes != null && prefixes.length > 0 && maxBytes > 0) {
            final byte[][] needles = new byte[prefixes.length][];
            final boolean[] done = new boolean[prefixes.length];
            for (int i = 0; i < prefixes.length; i++) {
                needles[i] = prefixes[i] == null ? null
                        : prefixes[i].getBytes(StandardCharsets.UTF_8);
            }
            final long deadline = System.nanoTime() + TIME_BUDGET_NS;
            long remaining = maxBytes;
            int entries = 0;
            int seen = 0;
            try (InputStream raw = new FileInputStream(apk);
                    ZipInputStream zip = new ZipInputStream(raw)) {
                while (true) {
                    if (System.nanoTime() - deadline > 0) {
                        incomplete = true;
                        break;
                    }
                    final ZipEntry entry = zip.getNextEntry();
                    if (entry == null) {
                        break;
                    }
                    seen++;
                    final String name = entry.getName();
                    if (name == null || !name.startsWith(DEX_PREFIX)
                            || !name.endsWith(DEX_SUFFIX)) {
                        continue;
                    }
                    if (entries >= MAX_DEX_ENTRIES) {
                        incomplete = true;
                        break;
                    }
                    entries++;
                    final long size = entry.getSize();
                    if (size > remaining) {
                        incomplete = true;
                        continue;
                    }
                    final byte[] dex;
                    if (size > 0) {
                        dex = readExactly(zip, (int) size);
                    } else {
                        dex = readBounded(zip, remaining);
                    }
                    if (dex == null) {
                        incomplete = true;
                        continue;
                    }
                    remaining -= dex.length;
                    if (!scan(dex, prefixes, needles, done, found, deadline)) {
                        incomplete = true;
                    }
                }
                if (seen == 0) {
                    incomplete = true;
                }
            } catch (Throwable t) {
                incomplete = true;
            }
        } else {
            incomplete = true;
        }
        final String[] markers = new String[found.size() + (incomplete ? 1 : 0)];
        int index = 0;
        for (String marker : found) {
            markers[index++] = marker;
        }
        if (incomplete) {
            markers[index] = ITrackerDexScanner.INCOMPLETE_MARKER;
        }
        return markers;
    }

    private static boolean scan(byte[] dex, String[] prefixes, byte[][] needles, boolean[] done,
            Set<String> found, long deadline) {
        if (dex.length < MIN_DEX_LENGTH || dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x'
                || dex[3] != '\n') {
            return false;
        }
        final int strings = readInt(dex, STRING_IDS_SIZE_OFFSET);
        final int table = readInt(dex, STRING_IDS_OFF_OFFSET);
        if (strings < 0 || table <= 0 || table + 4L * strings > dex.length) {
            return false;
        }
        for (int p = 0; p < needles.length; p++) {
            final byte[] needle = needles[p];
            if (done[p] || needle == null || needle.length == 0) {
                continue;
            }
            if (System.nanoTime() - deadline > 0) {
                return false;
            }
            final int at = lowerBound(dex, strings, table, needle);
            if (at < strings && compare(dex, readInt(dex, table + 4 * at), needle) == 0) {
                done[p] = true;
                found.add(prefixes[p]);
            }
        }
        return strings <= MAX_STRINGS;
    }

    private static int lowerBound(byte[] dex, int strings, int table, byte[] needle) {
        int low = 0;
        int high = strings;
        while (low < high) {
            final int middle = (low + high) >>> 1;
            if (compare(dex, readInt(dex, table + 4 * middle), needle) < 0) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private static int compare(byte[] dex, int offset, byte[] needle) {
        if (offset <= 0 || offset >= dex.length) {
            return 1;
        }
        int position = offset;
        int length = 0;
        int shift = 0;
        while (position < dex.length) {
            final int value = dex[position++] & 0xff;
            length |= (value & 0x7f) << shift;
            if ((value & 0x80) == 0) {
                break;
            }
            shift += 7;
            if (shift > 28) {
                return 1;
            }
        }
        if (length < 0 || position + length > dex.length) {
            return 1;
        }
        final int shared = Math.min(length, needle.length);
        for (int i = 0; i < shared; i++) {
            final int value = dex[position + i] & 0xff;
            if (value != (needle[i] & 0xff)) {
                return value - (needle[i] & 0xff);
            }
        }
        return shared == needle.length ? 0 : -1;
    }

    private static int readInt(byte[] data, int offset) {
        if (offset < 0 || offset + 4 > data.length) {
            return -1;
        }
        return (data[offset] & 0xff)
                | ((data[offset + 1] & 0xff) << 8)
                | ((data[offset + 2] & 0xff) << 16)
                | ((data[offset + 3] & 0xff) << 24);
    }

    private static byte[] readExactly(InputStream in, int size) throws IOException {
        final byte[] data = new byte[size];
        int length = 0;
        while (length < size) {
            final int read = in.read(data, length, size - length);
            if (read <= 0) {
                return null;
            }
            length += read;
        }
        return data;
    }

    private static byte[] readBounded(InputStream in, long limit) throws IOException {
        final int cap = (int) Math.min(limit, Integer.MAX_VALUE - 8);
        byte[] data = new byte[Math.min(cap, 1 << 16)];
        int length = 0;
        while (length < cap) {
            if (length == data.length) {
                data = Arrays.copyOf(data, (int) Math.min(cap, length * 2L));
            }
            final int read = in.read(data, length, data.length - length);
            if (read <= 0) {
                break;
            }
            length += read;
        }
        if (length >= cap) {
            return null;
        }
        return length == data.length ? data : Arrays.copyOf(data, length);
    }
}
