/*
**  Command & Conquer Generals Zero Hour(tm)
**  Copyright 2025 Electronic Arts Inc.
**
**  This program is free software: you can redistribute it and/or modify
**  it under the terms of the GNU General Public License as published by
**  the Free Software Foundation, either version 3 of the License, or
**  (at your option) any later version.
*/

package com.generalsx.zerohour;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GenLauncher-style online mod catalog client and downloader.
 *
 * Supports:
 * 1) Real GenLauncher catalog YAML (ReposModificationDataZH4.yaml): lists ModName + ModLink
 *    manifest YAML, which is resolved on tap via resolveManifest() to get Version &
 *    SimpleDownloadLink / ModDBLink.
 * 2) Direct JSON catalogs (array or {"mods":[...]}) with name + download URL.
 * 3) Direct .zip / .big / .gib URLs.
 */
final class GenLauncherCatalog {

    static final String PREFS_NAME = "generalszh_setup";
    static final String PREF_CATALOG_URL = "genlauncher_catalog_url";
    static final String DEFAULT_CATALOG_URL =
        "https://raw.githubusercontent.com/p0ls3r/GenLauncherModsData/master/ReposModificationDataZH4.yaml";

    static final class Entry {
        String name = "";
        String version = "";
        String description = "";
        String author = "";
        String manifestUrl = "";
        String downloadUrl = "";
        String modDbUrl = "";
        String game = "zh";
    }

    interface ProgressCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
    }

    private GenLauncherCatalog() {}

    static String getCatalogUrl(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(PREF_CATALOG_URL, "");
        if (saved == null || saved.trim().isEmpty()) {
            return DEFAULT_CATALOG_URL;
        }
        return saved.trim();
    }

    static void setCatalogUrl(Context ctx, String url) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_CATALOG_URL, url == null ? "" : url.trim())
            .apply();
    }

    static List<Entry> fetchCatalog(String catalogUrl) throws IOException {
        String raw = downloadText(catalogUrl);
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return parseJson(trimmed);
        }
        return parseYaml(trimmed);
    }

    /**
     * Resolves a GenLauncher per-mod manifest YAML (ModLink) to fill version,
     * SimpleDownloadLink, and ModDBLink.
     */
    static Entry resolveManifest(Entry entry) throws IOException {
        if (entry == null || entry.manifestUrl == null || entry.manifestUrl.isEmpty()) {
            return entry;
        }
        String raw = downloadText(entry.manifestUrl);
        Entry resolved = new Entry();
        resolved.name = entry.name;
        resolved.manifestUrl = entry.manifestUrl;
        resolved.game = entry.game;
        for (String line : raw.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            int colon = t.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = t.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String val = stripQuotes(t.substring(colon + 1).trim());
            switch (key) {
                case "name":
                    if (!val.isEmpty()) {
                        resolved.name = val;
                    }
                    break;
                case "version":
                    resolved.version = val;
                    break;
                case "simpledownloadlink":
                case "downloadlink":
                case "download_url":
                case "downloadurl":
                case "url":
                    if (val.startsWith("http://") || val.startsWith("https://")) {
                        if (resolved.downloadUrl.isEmpty() || key.equals("simpledownloadlink")) {
                            resolved.downloadUrl = val;
                        }
                    }
                    break;
                case "moddblink":
                    if (val.startsWith("http://") || val.startsWith("https://")) {
                        resolved.modDbUrl = val;
                    }
                    break;
                default:
                    break;
            }
        }
        return resolved;
    }

    static boolean isDirectArchiveUrl(String urlStr) {
        if (urlStr == null || urlStr.isEmpty()) {
            return false;
        }
        try {
            String path = new URL(urlStr).getPath().toLowerCase(Locale.ROOT);
            return path.endsWith(".zip") || path.endsWith(".big") || path.endsWith(".gib");
        } catch (Exception e) {
            return false;
        }
    }

    static File downloadArchive(Context ctx, String urlStr, String fallbackName,
                                ModImportService.CancellationSignal cancel,
                                ProgressCallback progress) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "GeneralsZH-Android-GenLauncher/1.0");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code + " from " + url.getHost());
            }

            long total = conn.getContentLengthLong();
            String fileName = pickFileName(urlStr, fallbackName);
            File out = new File(ctx.getCacheDir(),
                "genlauncher_" + System.currentTimeMillis() + "_" + fileName);

            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                long done = 0;
                int lastPct = -1;
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancel != null && cancel.isCancelled()) {
                        out.delete();
                        throw new ModImportService.ImportCancelledException();
                    }
                    fos.write(buf, 0, n);
                    done += n;
                    if (progress != null) {
                        int pct = total > 0 ? (int) Math.min(100, (done * 100L) / total) : -1;
                        if (pct != lastPct || pct < 0) {
                            lastPct = pct;
                            progress.onProgress(pct, done, total);
                        }
                    }
                }
            }
            return out;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String pickFileName(String urlStr, String fallbackName) {
        String candidate = "";
        try {
            String path = new URL(urlStr).getPath();
            int slash = path.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < path.length()) {
                candidate = path.substring(slash + 1);
            }
        } catch (Exception ignored) {
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        if (candidate.isEmpty() || (!lower.endsWith(".zip") && !lower.endsWith(".big")
                && !lower.endsWith(".gib"))) {
            String safe = (fallbackName == null || fallbackName.trim().isEmpty())
                ? "mod" : fallbackName.trim().replaceAll("[^A-Za-z0-9._-]", "_");
            candidate = safe + ".zip";
        }
        return candidate.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String downloadText(String urlStr) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "GeneralsZH-Android-GenLauncher/1.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    if (out.size() > 2 * 1024 * 1024) {
                        throw new IOException("Catalog file too large");
                    }
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static List<Entry> parseJson(String raw) throws IOException {
        List<Entry> result = new ArrayList<>();
        try {
            JSONArray arr;
            if (raw.startsWith("[")) {
                arr = new JSONArray(raw);
            } else {
                JSONObject root = new JSONObject(raw);
                arr = root.optJSONArray("mods");
                if (arr == null) {
                    arr = root.optJSONArray("items");
                }
            }
            if (arr == null) {
                return result;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                Entry e = new Entry();
                e.name = obj.optString("name", obj.optString("title", "")).trim();
                e.version = obj.optString("version", "").trim();
                e.description = obj.optString("description", "").trim();
                e.author = obj.optString("author", "").trim();
                e.manifestUrl = obj.optString("manifestUrl", obj.optString("ModLink", "")).trim();
                e.downloadUrl = obj.optString("url", obj.optString("downloadUrl",
                    obj.optString("download_url", obj.optString("SimpleDownloadLink", "")))).trim();
                e.game = obj.optString("game", "zh").trim();
                if (!e.name.isEmpty() && (!e.downloadUrl.isEmpty() || !e.manifestUrl.isEmpty())) {
                    result.add(e);
                }
            }
        } catch (Exception ex) {
            throw new IOException("Invalid JSON catalog: " + ex.getMessage(), ex);
        }
        return result;
    }

    /**
     * Parses both real GenLauncher ReposModificationDataZH*.yaml (ModName + ModLink)
     * and flat per-mod YAML lists (Name + SimpleDownloadLink / Url).
     */
    private static List<Entry> parseYaml(String raw) {
        List<Entry> result = new ArrayList<>();
        Entry current = null;
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            if (t.startsWith("- ")) {
                String rest = t.substring(2).trim();
                // Ignore list items inside ModPatches/ModAddons (bare URLs).
                if (rest.startsWith("http://") || rest.startsWith("https://")) {
                    continue;
                }
                if (current != null && !current.name.isEmpty()
                        && (!current.downloadUrl.isEmpty() || !current.manifestUrl.isEmpty())) {
                    result.add(current);
                }
                current = new Entry();
                t = rest;
            }
            if (current == null) {
                continue;
            }
            int colon = t.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = t.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String val = stripQuotes(t.substring(colon + 1).trim());
            switch (key) {
                case "modname":
                case "name":
                case "title":
                    if (current.name.isEmpty() || key.equals("modname")) {
                        current.name = val;
                    }
                    break;
                case "modlink":
                    if (val.startsWith("http://") || val.startsWith("https://")) {
                        current.manifestUrl = val;
                    }
                    break;
                case "version":
                    current.version = val;
                    break;
                case "description":
                case "info":
                    current.description = val;
                    break;
                case "author":
                    current.author = val;
                    break;
                case "simpledownloadlink":
                case "downloadlink":
                case "download_url":
                case "downloadurl":
                case "url":
                    if (val.startsWith("http://") || val.startsWith("https://")) {
                        if (current.downloadUrl.isEmpty() || key.equals("simpledownloadlink")) {
                            current.downloadUrl = val;
                        }
                    }
                    break;
                case "moddblink":
                    if (val.startsWith("http://") || val.startsWith("https://")) {
                        current.modDbUrl = val;
                    }
                    break;
                case "game":
                    current.game = val;
                    break;
                default:
                    break;
            }
        }
        if (current != null && !current.name.isEmpty()
                && (!current.downloadUrl.isEmpty() || !current.manifestUrl.isEmpty())) {
            result.add(current);
        }
        return result;
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\""))
                || (s.startsWith("'") && s.endsWith("'")))) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }
}
