package com.elvan.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Lightweight dual-channel update checker for Munnil TV modeled after Udukkai's AppUpdate.kt.
 * - Play Store build / com.android.vending installer: never calls GitHub.
 * - Direct GitHub build: checks GitHub Releases API (24h throttle / 1h retry on error).
 */
final class AppUpdateChecker {
    private static final String PREFS = "munnil_update";
    private static final String KEY_NEXT_CHECK = "next_check";
    private static final String KEY_LATEST = "latest_tag";
    private static final long CHECK_EVERY_MS = 24 * 60 * 60 * 1000L;
    private static final long RETRY_AFTER_MS = 60 * 60 * 1000L;

    static final class Result {
        final String versionName;
        final String apkUrl;
        final boolean newer;

        Result(String versionName, String apkUrl, boolean newer) {
            this.versionName = versionName;
            this.apkUrl = apkUrl;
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
        conn.setRequestProperty("User-Agent", "MunnilTV/" + BuildConfig.VERSION_NAME);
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
            return new Result(tag, apkUrl, isNewer(tag, BuildConfig.VERSION_NAME));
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

    private static int parsePart(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception ignored) {
            return 0;
        }
    }
}
