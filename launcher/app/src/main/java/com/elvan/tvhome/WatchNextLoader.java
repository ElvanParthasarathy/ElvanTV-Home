package com.elvan.tvhome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lightweight, zero-service reader for Android TV's Watch Next (Continue Watching) rows.
 * Uses only android.permission.READ_TV_LISTINGS; never touches tvrecommendations or EPG.
 */
final class WatchNextLoader {
    private static final Uri WATCH_NEXT_URI = Uri.parse("content://android.media.tv/watch_next_program");
    private static final int MAX_ITEMS = 12;

    static final class Item {
        final String packageName;
        final String appLabel;
        final String title;
        final String posterUri;
        final String intentUri;
        final int durationMs;
        final int positionMs;

        Item(String packageName, String appLabel, String title, String posterUri,
             String intentUri, int durationMs, int positionMs) {
            this.packageName = packageName;
            this.appLabel = appLabel;
            this.title = title;
            this.posterUri = posterUri;
            this.intentUri = intentUri;
            this.durationMs = durationMs;
            this.positionMs = positionMs;
        }
    }

    private WatchNextLoader() {}

    static List<Item> query(Context ctx) {
        String[] projection = {
                "package_name",
                "title",
                "poster_art_uri",
                "thumbnail_uri",
                "intent_uri",
                "duration_millis",
                "last_playback_position_millis",
                "last_engagement_time_utc_millis",
        };
        List<Item> out = new ArrayList<>();
        PackageManager pm = ctx.getPackageManager();
        try (Cursor c = ctx.getContentResolver().query(
                WATCH_NEXT_URI, projection, null, null,
                "last_engagement_time_utc_millis DESC")) {
            if (c == null) return Collections.emptyList();
            int iPkg = c.getColumnIndex("package_name");
            int iTitle = c.getColumnIndex("title");
            int iPoster = c.getColumnIndex("poster_art_uri");
            int iThumb = c.getColumnIndex("thumbnail_uri");
            int iIntent = c.getColumnIndex("intent_uri");
            int iDur = c.getColumnIndex("duration_millis");
            int iPos = c.getColumnIndex("last_playback_position_millis");

            while (c.moveToNext() && out.size() < MAX_ITEMS) {
                String pkg = iPkg >= 0 ? c.getString(iPkg) : null;
                String title = iTitle >= 0 ? c.getString(iTitle) : null;
                String intent = iIntent >= 0 ? c.getString(iIntent) : null;
                if (title == null || title.trim().isEmpty() || intent == null || intent.trim().isEmpty()) {
                    continue;
                }
                String poster = iThumb >= 0 ? c.getString(iThumb) : null;
                if (poster == null || poster.isEmpty()) {
                    poster = iPoster >= 0 ? c.getString(iPoster) : null;
                }
                int dur = iDur >= 0 ? c.getInt(iDur) : 0;
                int pos = iPos >= 0 ? c.getInt(iPos) : 0;
                out.add(new Item(pkg == null ? "" : pkg, appLabel(pm, pkg), title.trim(),
                        poster == null ? "" : poster, intent.trim(), dur, pos));
            }
        } catch (SecurityException | IllegalArgumentException ignored) {
            return Collections.emptyList();
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
        return out;
    }

    static Bitmap loadThumb(Context ctx, String uriStr) {
        if (uriStr == null || uriStr.isEmpty()) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 2;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                HttpURLConnection conn = (HttpURLConnection) new URL(uriStr).openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(5000);
                try (InputStream in = conn.getInputStream()) {
                    return BitmapFactory.decodeStream(in, null, opts);
                } finally {
                    conn.disconnect();
                }
            }
            try (InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(uriStr))) {
                if (in == null) return null;
                return BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String appLabel(PackageManager pm, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            CharSequence l = pm.getApplicationLabel(info);
            return l == null ? "" : l.toString();
        } catch (Exception ignored) {
            return "";
        }
    }
}
