package com.elvan.tvhome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Log;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight, zero-service reader for Android TV's Watch Next (Continue Watching)
 * and OTT app preview_program shelves (Hotstar, Netflix, Prime Video, YouTube, etc.).
 * Uses only android.permission.READ_TV_LISTINGS; never touches tvrecommendations or EPG.
 */
final class WatchNextLoader {
    private static final String TAG = "MunnilChannels";
    private static final Uri WATCH_NEXT_URI = Uri.parse("content://android.media.tv/watch_next_program");
    private static final Uri CHANNEL_URI = Uri.parse("content://android.media.tv/channel");
    private static final Uri PREVIEW_URI = Uri.parse("content://android.media.tv/preview_program");
    private static final int MAX_WATCH_NEXT = 12;
    private static final int MAX_CHANNELS = 8;
    private static final int MAX_PER_CHANNEL = 10;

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

    static final class Shelf {
        final String title;
        final String packageName;
        final List<Item> items;

        Shelf(String title, String packageName, List<Item> items) {
            this.title = title;
            this.packageName = packageName;
            this.items = items;
        }
    }

    static final class Snapshot {
        final List<Item> watchNext;
        final List<Shelf> channels;

        Snapshot(List<Item> watchNext, List<Shelf> channels) {
            this.watchNext = watchNext;
            this.channels = channels;
        }

        boolean isEmpty() {
            return watchNext.isEmpty() && channels.isEmpty();
        }
    }

    private WatchNextLoader() {}

    static Snapshot loadAll(Context ctx) {
        List<Item> watchNext = queryWatchNext(ctx);
        List<Shelf> channels = queryChannels(ctx);
        Log.i(TAG, "loaded watchNext=" + watchNext.size() + " channelShelves=" + channels.size());
        return new Snapshot(watchNext, channels);
    }

    static List<Item> queryWatchNext(Context ctx) {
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

            while (c.moveToNext() && out.size() < MAX_WATCH_NEXT) {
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
        } catch (Exception e) {
            Log.w(TAG, "watch_next error: " + e.getMessage());
            return Collections.emptyList();
        }
        return out;
    }

    static List<Shelf> queryChannels(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Map<Long, String[]> channelMeta = new LinkedHashMap<>();
        try (Cursor ch = ctx.getContentResolver().query(
                CHANNEL_URI,
                new String[]{"_id", "package_name", "display_name", "type"},
                null, null, null)) {
            if (ch != null) {
                int iId = ch.getColumnIndex("_id");
                int iPkg = ch.getColumnIndex("package_name");
                int iName = ch.getColumnIndex("display_name");
                int iType = ch.getColumnIndex("type");
                while (ch.moveToNext()) {
                    String type = iType >= 0 ? ch.getString(iType) : null;
                    if (type != null && !type.isEmpty() && !"TYPE_PREVIEW".equals(type)) continue;
                    long id = iId >= 0 ? ch.getLong(iId) : -1;
                    String pkg = iPkg >= 0 ? ch.getString(iPkg) : "";
                    String name = iName >= 0 ? ch.getString(iName) : "";
                    if (id >= 0) {
                        channelMeta.put(id, new String[]{pkg == null ? "" : pkg, name == null ? "" : name});
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "channel query error: " + e.getMessage());
        }

        if (channelMeta.isEmpty()) {
            Log.i(TAG, "no TYPE_PREVIEW channels published");
            return Collections.emptyList();
        }

        List<Shelf> shelves = new ArrayList<>();
        String[] proj = {
                "channel_id",
                "package_name",
                "title",
                "poster_art_uri",
                "thumbnail_uri",
                "intent_uri",
                "duration_millis",
                "last_playback_position_millis",
        };
        for (Map.Entry<Long, String[]> entry : channelMeta.entrySet()) {
            if (shelves.size() >= MAX_CHANNELS) break;
            long channelId = entry.getKey();
            String pkg = entry.getValue()[0];
            String channelName = entry.getValue()[1];
            String appName = appLabel(pm, pkg);
            List<Item> items = new ArrayList<>();
            try (Cursor p = ctx.getContentResolver().query(
                    PREVIEW_URI, proj, "channel_id=?", new String[]{String.valueOf(channelId)}, null)) {
                if (p == null) continue;
                int iTitle = p.getColumnIndex("title");
                int iPoster = p.getColumnIndex("poster_art_uri");
                int iThumb = p.getColumnIndex("thumbnail_uri");
                int iIntent = p.getColumnIndex("intent_uri");
                int iDur = p.getColumnIndex("duration_millis");
                int iPos = p.getColumnIndex("last_playback_position_millis");
                while (p.moveToNext() && items.size() < MAX_PER_CHANNEL) {
                    String title = iTitle >= 0 ? p.getString(iTitle) : null;
                    String intent = iIntent >= 0 ? p.getString(iIntent) : null;
                    if (title == null || title.trim().isEmpty() || intent == null || intent.trim().isEmpty()) {
                        continue;
                    }
                    String poster = iThumb >= 0 ? p.getString(iThumb) : null;
                    if (poster == null || poster.isEmpty()) {
                        poster = iPoster >= 0 ? p.getString(iPoster) : null;
                    }
                    int dur = iDur >= 0 ? p.getInt(iDur) : 0;
                    int pos = iPos >= 0 ? p.getInt(iPos) : 0;
                    items.add(new Item(pkg, appName, title.trim(),
                            poster == null ? "" : poster, intent.trim(), dur, pos));
                }
            } catch (Exception e) {
                Log.w(TAG, "preview error for " + pkg + ": " + e.getMessage());
            }
            if (!items.isEmpty()) {
                String shelfTitle;
                if (!appName.isEmpty() && !channelName.isEmpty() && !channelName.equalsIgnoreCase(appName)) {
                    shelfTitle = appName + " · " + channelName;
                } else {
                    shelfTitle = !channelName.isEmpty() ? channelName : appName;
                }
                shelves.add(new Shelf(shelfTitle, pkg, items));
                Log.i(TAG, "shelf=" + shelfTitle + " pkg=" + pkg + " items=" + items.size());
            }
        }
        return shelves;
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
