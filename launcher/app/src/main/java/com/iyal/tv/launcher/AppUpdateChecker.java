package com.iyal.tv.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Lightweight dual-channel update checker for Iyal TV Home modeled after Udukkai's AppUpdate.kt.
 * - Play Store build / com.android.vending installer: never calls GitHub.
 * - Direct GitHub build: checks GitHub Releases API (24h throttle / 1h retry on error).
 */
final class AppUpdateChecker {
    private static final String PREFS = "iyal_update";
    private static final String KEY_NEXT_CHECK = "next_check";
    private static final String KEY_LATEST = "latest_tag";
    private static final long CHECK_EVERY_MS = 24 * 60 * 60 * 1000L;
    private static final long RETRY_AFTER_MS = 60 * 60 * 1000L;

    static final class Result {
        final String versionName;
        final String apkUrl;
        final String notes;
        final boolean newer;

        Result(String versionName, String apkUrl, String notes, boolean newer) {
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.notes = notes == null ? "" : notes;
            this.newer = newer;
        }
    }

    private AppUpdateChecker() {}

    static boolean isPlayStoreChannel(Context ctx) {
        if (BuildConfig.IS_PLAY_STORE_BUILD) return true;
        try {
            String installer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? ctx.getPackageManager().getInstallSourceInfo(ctx.getPackageName()).getInstallingPackageName()
                    : ctx.getPackageManager().getInstallerPackageName(ctx.getPackageName());
            return "com.android.vending".equals(installer);
        } catch (Exception ignored) {
            return false;
        }
    }

    static String sourceLabel(Context ctx) {
        if (isPlayStoreChannel(ctx)) return "Google Play";
        return BuildConfig.UPDATE_REPO.isEmpty() ? "Direct APK" : "GitHub Releases";
    }

    static Result check(Context ctx) throws Exception {
        if (isPlayStoreChannel(ctx)) {
            throw new IllegalStateException("Managed by Google Play");
        }
        String repo = BuildConfig.UPDATE_REPO;
        if (repo == null || repo.trim().isEmpty()) {
            throw new IllegalStateException("Update repo not configured");
        }
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://api.github.com/repos/" + repo.replaceAll("^/+|/+$", "") + "/releases/latest"
        ).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(7000);
        conn.setRequestProperty("Accept", "application/vnd.github+json, application/json");
        conn.setRequestProperty("User-Agent", "IyalTVHome/" + BuildConfig.VERSION_NAME);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                prefs.edit().putLong(KEY_NEXT_CHECK, System.currentTimeMillis() + RETRY_AFTER_MS).apply();
                throw new IllegalStateException("HTTP " + code);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            }
            JSONObject json = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            String tag = json.optString("tag_name", "").replaceFirst("^v", "");
            String notes = json.optString("body", "").trim();
            String apkUrl = "";
            JSONArray assets = json.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a != null && a.optString("name", "").toLowerCase().endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url", "");
                        break;
                    }
                }
            }
            prefs.edit()
                    .putLong(KEY_NEXT_CHECK, System.currentTimeMillis() + CHECK_EVERY_MS)
                    .putString(KEY_LATEST, tag)
                    .apply();
            return new Result(tag, apkUrl, notes, isNewer(tag, BuildConfig.VERSION_NAME));
        } finally {
            conn.disconnect();
        }
    }

    static boolean isNewer(String remote, String local) {
        if (remote == null || remote.isEmpty()) return false;
        String[] r = remote.trim().replaceFirst("^v", "").split("\\.");
        String[] l = local.trim().replaceFirst("^v", "").split("\\.");
        int max = Math.max(r.length, l.length);
        for (int i = 0; i < max; i++) {
            int rv = i < r.length ? parsePart(r[i]) : 0;
            int lv = i < l.length ? parsePart(l[i]) : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    interface ProgressListener {
        void onProgress(int percent);
    }

    /**
     * Downloads the release APK into cache/updates/update.apk (following GitHub redirects)
     * and launches Android's package installer via FileProvider.
     */
    static boolean downloadAndInstall(Context ctx, String apkUrl, ProgressListener listener) throws Exception {
        if (isPlayStoreChannel(ctx)) {
            throw new IllegalStateException("Managed by Google Play");
        }
        if (apkUrl == null || !apkUrl.startsWith("https://")) {
            throw new IllegalStateException("No APK download URL found");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !ctx.getPackageManager().canRequestPackageInstalls()) {
            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + ctx.getPackageName()));
            perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(perm);
            return false;
        }
        File dir = new File(ctx.getCacheDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        File target = new File(dir, "update.apk");
        File tmp = new File(dir, "update.apk.part");

        String currentUrl = apkUrl;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop < 6; hop++) {
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "IyalTVHome/" + BuildConfig.VERSION_NAME);
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.isEmpty()) throw new IllegalStateException("Redirect without location");
                    currentUrl = loc;
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IllegalStateException("HTTP " + code);
                }
                break;
            }
            long total = conn.getContentLengthLong();
            long readTotal = 0;
            int lastPct = -1;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                    readTotal += n;
                    if (total > 0 && listener != null) {
                        int pct = (int) Math.min(100, (readTotal * 100L) / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            listener.onProgress(pct);
                        }
                    }
                }
            }
            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) throw new IllegalStateException("Could not save APK");

            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", target);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(install);
            return true;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static int parsePart(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception ignored) {
            return 0;
        }
    }
}
