package com.iyal.tv.launcher;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The people who use this TV: a name and a vector avatar each (a shape on a colour). Kept in the launcher's preferences. */
final class Profiles {
    static final class Profile {
        final String id;
        String name;
        int shape, color;

        Profile(String id, String name, int shape, int color) {
            this.id = id;
            this.name = name;
            this.shape = shape;
            this.color = color;
        }
    }

    static final int MAX_NAME = 32;
    static final String DEFAULT_ID = "default";
    private static final String PREFS = "profiles", LIST = "list", ACTIVE = "active";

    private Profiles() {
    }

    static List<Profile> list(Context ctx) {
        List<Profile> out = rawList(ctx);
        if (out.isEmpty() && !BuildConfig.GOOGLE_ACCOUNTS_ENABLED) {
            out.add(createAndSaveDefault(ctx));
        }
        return out;
    }

    private static List<Profile> rawList(Context ctx) {
        List<Profile> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(ctx).getString(LIST, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Profile(o.getString("id"), o.optString("n"), o.optInt("s"), o.optInt("c")));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static Profile createAndSaveDefault(Context ctx) {
        boolean tamil = ctx.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ta");
        Profile fallback = new Profile(DEFAULT_ID, tamil ? "இல்லம்" : "Home", 0, 4);
        List<Profile> one = new ArrayList<>();
        one.add(fallback);
        save(ctx, one);
        if (prefs(ctx).getString(ACTIVE, "").isEmpty()) {
            setActive(ctx, fallback.id);
        }
        return fallback;
    }

    /** Seeds a local fallback profile only when no Google account or saved profile exists. */
    static void ensureFallbackIfEmpty(Context ctx) {
        if (rawList(ctx).isEmpty()) {
            createAndSaveDefault(ctx);
        }
    }

    private static void save(Context ctx, List<Profile> all) {
        JSONArray a = new JSONArray();
        try {
            for (Profile p : all) a.put(new JSONObject().put("id", p.id).put("n", p.name).put("s", p.shape).put("c", p.color));
        } catch (JSONException ignored) {
        }
        prefs(ctx).edit().putString(LIST, a.toString()).commit();   // on disk now: a kill or a power cut right after must not lose it
    }

    /** The profile in use, or null before the first one is made. */
    static Profile active(Context ctx) {
        List<Profile> all = list(ctx);
        String id = prefs(ctx).getString(ACTIVE, "");
        for (Profile p : all) if (p.id.equals(id)) return p;
        return all.isEmpty() ? null : all.get(0);
    }

    static String activeName(Context ctx) {
        Profile p = active(ctx);
        return p == null ? "" : p.name;
    }

    static void setActive(Context ctx, String id) {
        prefs(ctx).edit().putString(ACTIVE, id).commit();
    }

    static Profile add(Context ctx, String name, int shape, int color) {
        List<Profile> all = list(ctx);
        Profile p = new Profile(UUID.randomUUID().toString().substring(0, 8), clean(name), shape, color);
        all.add(p);
        save(ctx, all);
        return p;
    }

    static void update(Context ctx, String id, String name, int shape, int color) {
        List<Profile> all = list(ctx);
        for (Profile p : all) {
            if (!p.id.equals(id)) continue;
            p.name = clean(name);
            p.shape = shape;
            p.color = color;
        }
        save(ctx, all);
    }

    /** Removes a profile; the last one cannot be removed. */
    static void delete(Context ctx, String id) {
        List<Profile> all = list(ctx);
        if (all.size() <= 1) return;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(id)) all.remove(i--);
        save(ctx, all);
        if (id.equals(prefs(ctx).getString(ACTIVE, ""))) setActive(ctx, all.get(0).id);
    }

    /** What to add to a per-person file name: nothing for the first profile (it keeps the files that were there before
     *  profiles existed), "_id" for the others, so each person has their own app arrangement. */
    static String fileSuffix(Context ctx) {
        List<Profile> all = list(ctx);
        Profile p = active(ctx);
        return p == null || all.isEmpty() || all.get(0).id.equals(p.id) ? "" : "_" + p.id;
    }

    /**
     * The profile screen is for a start of the TV, not for every start of the launcher: Android kills the launcher when it
     * needs memory, and asking again then would be a nuisance. So the choice is remembered with the boot it was made in.
     */
    static boolean chosenThisBoot(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p.getInt("boot", -1) == bootCount(ctx)
                && android.os.SystemClock.elapsedRealtime() >= p.getLong("boot_at", Long.MAX_VALUE);
    }

    static void markChosen(Context ctx) {
        prefs(ctx).edit().putInt("boot", bootCount(ctx)).putLong("boot_at", android.os.SystemClock.elapsedRealtime()).apply();
    }

    private static int bootCount(Context ctx) {
        return android.provider.Settings.Global.getInt(ctx.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, 0);
    }

    /** The first profile is the main one: it has every app. The others can hide the ones they do not need. */
    static boolean isMain(Context ctx, String id) {
        List<Profile> all = list(ctx);
        return all.isEmpty() || all.get(0).id.equals(id);
    }

    /** The apps this person does not want on Home (empty for the main profile). */
    static java.util.Set<String> hidden(Context ctx, String id) {
        if (id == null || isMain(ctx, id)) return new java.util.HashSet<>();
        return new java.util.HashSet<>(prefs(ctx).getStringSet("hidden_" + id, new java.util.HashSet<>()));
    }

    static void setHidden(Context ctx, String id, String pkg, boolean hide) {
        java.util.Set<String> now = hidden(ctx, id);
        if (hide) now.add(pkg); else now.remove(pkg);
        prefs(ctx).edit().putStringSet("hidden_" + id, now).apply();
    }

    static String clean(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_NAME) n = n.substring(0, MAX_NAME).trim();
        return n;
    }

    /**
     * Replaces local profiles with signed-in Google accounts from AccountManager (zero cloud calls).
     * Each Google account becomes a switchable profile keyed by its email address.
     */
    static boolean syncGoogleAccounts(Context ctx) {
        if (!BuildConfig.GOOGLE_ACCOUNTS_ENABLED) return false;
        Account[] accounts;
        try {
            accounts = AccountManager.get(ctx).getAccountsByType("com.google");
        } catch (RuntimeException ignored) {
            return false;
        }
        if (accounts == null || accounts.length == 0) return false;
        List<Profile> existing = rawList(ctx);
        List<Profile> synced = new ArrayList<>();
        for (int i = 0; i < accounts.length; i++) {
            String email = accounts[i].name == null ? "" : accounts[i].name.trim();
            if (email.isEmpty()) continue;
            String id = "google:" + email.toLowerCase(java.util.Locale.ROOT);
            Profile found = null;
            for (Profile p : existing) {
                if (id.equals(p.id)) {
                    found = p;
                    break;
                }
            }
            if (found != null) {
                synced.add(found);
            } else {
                String label = displayNameFromEmail(email);
                synced.add(new Profile(id, label, i % 8, i % 8));
            }
        }
        if (synced.isEmpty()) return false;
        boolean changed = synced.size() != existing.size();
        if (!changed) {
            for (int i = 0; i < synced.size(); i++) {
                if (!synced.get(i).id.equals(existing.get(i).id)) {
                    changed = true;
                    break;
                }
            }
        }
        if (changed) save(ctx, synced);
        String activeId = prefs(ctx).getString(ACTIVE, "");
        boolean activeValid = false;
        for (Profile p : synced) {
            if (p.id.equals(activeId)) {
                activeValid = true;
                break;
            }
        }
        if (!activeValid) {
            setActive(ctx, synced.get(0).id);
            markChosen(ctx);
            changed = true;
        }
        return changed;
    }

    private static String displayNameFromEmail(String email) {
        int at = email.indexOf('@');
        String local = (at > 0 ? email.substring(0, at) : email)
                .replaceAll("[._+-]+", " ")
                .trim();
        if (local.isEmpty()) return clean(email);
        StringBuilder sb = new StringBuilder();
        for (String part : local.split("\\s+")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1));
        }
        return clean(sb.toString());
    }

    /** Saves a Google Sign-In profile (full name + email) and caches its photo locally on disk. */
    static Profile saveGoogleProfile(Context ctx, String email, String displayName, String photoUrl, Runnable onPhotoSaved) {
        String cleanEmail = email == null ? "" : email.trim();
        String id = "google:" + cleanEmail.toLowerCase(java.util.Locale.ROOT);
        String name = (displayName == null || displayName.trim().isEmpty())
                ? displayNameFromEmail(cleanEmail) : clean(displayName);
        List<Profile> all = list(ctx);
        Profile saved = null;
        for (int i = 0; i < all.size(); i++) {
            if (id.equals(all.get(i).id)) {
                Profile old = all.get(i);
                saved = new Profile(id, name, old.shape, old.color);
                all.set(i, saved);
                break;
            }
        }
        if (saved == null) {
            saved = new Profile(id, name, all.size() % 8, all.size() % 8);
            all.add(saved);
        }
        save(ctx, all);
        setActive(ctx, id);
        markChosen(ctx);
        if (photoUrl != null && photoUrl.startsWith("https://")) {
            final java.io.File out = photoFile(ctx, id);
            new Thread(() -> {
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(photoUrl).openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(8000);
                    try (java.io.InputStream in = conn.getInputStream();
                         java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) >= 0) fos.write(buf, 0, n);
                    } finally {
                        conn.disconnect();
                    }
                    if (onPhotoSaved != null) onPhotoSaved.run();
                } catch (Exception ignored) {}
            }).start();
        }
        return saved;
    }

    static java.io.File photoFile(Context ctx, String id) {
        return new java.io.File(ctx.getFilesDir(), "avatar_" + Math.abs(id.hashCode()) + ".img");
    }

    /** Returns circular-cropped cached Google profile photo when present, else the vector ProfileAvatar. */
    static android.graphics.drawable.Drawable loadAvatarDrawable(Context ctx, Profile p, int sizePx) {
        java.io.File f = photoFile(ctx, p.id);
        if (f.exists() && f.length() > 0) {
            try {
                android.graphics.Bitmap raw = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                if (raw != null) {
                    android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas c = new android.graphics.Canvas(out);
                    android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    c.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint);
                    paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
                    android.graphics.Rect dst = new android.graphics.Rect(0, 0, sizePx, sizePx);
                    c.drawBitmap(raw, null, dst, paint);
                    raw.recycle();
                    return new android.graphics.drawable.BitmapDrawable(ctx.getResources(), out);
                }
            } catch (Exception ignored) {}
        }
        return new ProfileAvatar(ctx, p.shape, p.color, sizePx);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
