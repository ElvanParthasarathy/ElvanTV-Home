package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 5x2 Settings card grid matching reference GridTile dimensions, bold vector icons,
 * 12dp alignment spacing, 15dp vertical padding, and exact GridTileScaleEvent motion:
 * - FOCUS:   1.099x, 400ms DECELERATE
 * - UNFOCUS: 1.000x, 400ms DECELERATE
 * - KEYDOWN: 0.940x,  67ms LINEAR
 * - KEYUP:   1.099x (or 1.0x), 267ms DECELERATE
 */
final class HomeSettingsPane {
    static final float TILE_FOCUS_SCALE = 1.099f;
    static final float TILE_PRESS_SCALE = 0.94f;
    static final long TILE_FOCUS_MS = 400L;
    static final long TILE_KEYDOWN_MS = 67L;
    static final long TILE_KEYUP_MS = 267L;
    static final int TILE_GAP_DP = 4;
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    interface Callbacks {
        void onSystemAction(String settingsAction);
        void onSettingsSubpage(int page);
        void onAllSettings();
        void onTileFocused();
    }

    private final Activity activity;
    private final HomeTheme theme;
    private final Callbacks callbacks;
    private final ScrollView scroll;
    private final LinearLayout rows;
    private final List<View> tiles = new ArrayList<>();
    private final int restOffset;
    private View firstTile;

    HomeSettingsPane(Activity activity, HomeTheme theme, Callbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.callbacks = callbacks;
        this.restOffset = theme.dp(HomeTheme.DOCK_REST_Y_DP - HomeTheme.DOCK_FLOAT_Y_DP);
        int sidePad = theme.dp(HomeTheme.SIDE_PAD_DP);

        scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(sidePad, theme.dp(22), sidePad, theme.dp(15));
        scroll.setVisibility(View.GONE);
        scroll.setAlpha(0f);

        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        scroll.addView(rows, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    ScrollView view() { return scroll; }
    View firstTile() { return firstTile; }

    void setActive(boolean active) {
        scroll.setDescendantFocusability(active
                ? ViewGroup.FOCUS_AFTER_DESCENDANTS
                : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    void applyFloat(float progress) {
        scroll.setTranslationY((1f - progress) * restOffset);
        scroll.setAlpha(1f);
        if (scroll.getScrollY() != 0) scroll.scrollTo(0, 0);
    }

    boolean isTopRowTile(View v) {
        return rows.getChildCount() > 0 && v.getParent() == rows.getChildAt(0);
    }

    void rebuild(boolean isTamil, View settingsDockBtn) {
        rows.removeAllViews();
        tiles.clear();
        firstTile = null;

        Object[][] items = new Object[][]{
                {R.drawable.ic_tile_system, activity.getString(R.string.settings_system),
                        (Runnable) () -> callbacks.onSystemAction(Settings.ACTION_SETTINGS)},
                {R.drawable.ic_tile_network, isTamil ? "பிணையம்" : "Network",
                        (Runnable) () -> callbacks.onSystemAction(Settings.ACTION_WIFI_SETTINGS)},
                {R.drawable.ic_tile_audio, activity.getString(R.string.audio_output),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_AUDIO)},
                {R.drawable.ic_tile_remote, activity.getString(R.string.remap_title),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_REMAP)},
                {R.drawable.ic_tile_account, activity.getString(R.string.profile_title),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_PROFILES)},
                {R.drawable.ic_tile_globe, activity.getString(R.string.language_label),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_LANGUAGE)},
                {R.drawable.ic_tile_apps, isTamil ? "செயலிகள்" : "Applications",
                        (Runnable) () -> callbacks.onSystemAction(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)},
                {R.drawable.ic_tile_update, activity.getString(R.string.about_update_title),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_UPDATE)},
                {R.drawable.ic_tile_about, activity.getString(R.string.about_title),
                        (Runnable) () -> callbacks.onSettingsSubpage(HomeShell.SUB_ABOUT)},
                {R.drawable.ic_tile_prefs, isTamil ? "அனைத்து அமைப்புகள்" : "All Settings",
                        (Runnable) callbacks::onAllSettings}
        };

        int availW = activity.getResources().getDisplayMetrics().widthPixels - theme.dp(HomeTheme.SIDE_PAD_DP * 2);
        int gap = theme.dp(TILE_GAP_DP);
        int cols = HomeTheme.GRID_COLS;
        int tileW = (availW - gap * (cols - 1)) / cols;
        int tileH = theme.dp(HomeTheme.SETTINGS_CARD_H_DP);

        LinearLayout row = null;
        int col = 0;
        for (int i = 0; i < items.length; i++) {
            if (col == 0) {
                row = makeRow(activity, gap);
                rows.addView(row);
            }
            View tile = makeTile(activity, theme, (int) items[i][0], (String) items[i][1],
                    null, (Runnable) items[i][2], callbacks::onTileFocused);
            tile.setId(View.generateViewId());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileW, tileH);
            if (col > 0) lp.setMarginStart(gap);
            row.addView(tile, lp);
            tiles.add(tile);
            if (i == 0) firstTile = tile;
            col = (col + 1) % cols;
        }
        if (row != null && col > 0) {
            while (col < cols) {
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(tileW, tileH);
                sp.setMarginStart(gap);
                row.addView(new View(activity), sp);
                col++;
            }
        }
        wireFocusGraph(settingsDockBtn);
    }

    void wireFocusGraph(View settingsDockBtn) {
        wireGridGraph(tiles, settingsDockBtn);
    }

    static void wireGridGraph(List<View> tiles, View upDockBtn) {
        int n = tiles.size();
        int cols = HomeTheme.GRID_COLS;
        if (n > 0 && upDockBtn != null) {
            upDockBtn.setNextFocusDownId(tiles.get(0).getId());
        }
        for (int i = 0; i < n; i++) {
            View t = tiles.get(i);
            int row = i / cols;
            int col = i % cols;
            int upId = row == 0
                    ? (upDockBtn != null ? upDockBtn.getId() : t.getId())
                    : tiles.get(i - cols).getId();
            int downIdx = i + cols;
            int downId = downIdx < n ? tiles.get(downIdx).getId() : t.getId();
            int leftId = col > 0 ? tiles.get(i - 1).getId() : t.getId();
            int rightId = (col < cols - 1 && i + 1 < n) ? tiles.get(i + 1).getId() : t.getId();
            t.setNextFocusUpId(upId);
            t.setNextFocusDownId(downId);
            t.setNextFocusLeftId(leftId);
            t.setNextFocusRightId(rightId);
        }
    }

    static LinearLayout makeRow(Activity activity, int bottomMargin) {
        LinearLayout r = new LinearLayout(activity);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = bottomMargin;
        r.setLayoutParams(lp);
        return r;
    }

    static View makeTile(Activity activity, HomeTheme theme, int iconRes, String label,
                         String subtitle, Runnable onClick, Runnable onFocus) {
        return makeTile(activity, theme, iconRes, label, subtitle, false, onClick, onFocus);
    }

    static View makeTile(Activity activity, HomeTheme theme, int iconRes, String label,
                         String subtitle, boolean compact, Runnable onClick, Runnable onFocus) {
        FrameLayout outer = new FrameLayout(activity);
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        LinearLayout inner = new LinearLayout(activity);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setPadding(theme.dp(10), theme.dp(compact ? 12 : 20), theme.dp(10), theme.dp(compact ? 8 : 8));

        GradientDrawable restBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{HomeTheme.SETTINGS_CARD_TOP, HomeTheme.SETTINGS_CARD_BOT});
        restBg.setCornerRadius(HomeTheme.CARD_RADIUS_DP * theme.d);
        restBg.setStroke(Math.max(1, theme.dp(0.8f)), 0x16FFFFFF);
        GradientDrawable focusBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF525252, 0xFF333333});
        focusBg.setCornerRadius(HomeTheme.CARD_RADIUS_DP * theme.d);
        focusBg.setStroke(Math.max(1, theme.dp(0.8f)), 0x2AFFFFFF);
        inner.setBackground(restBg);
        outer.addView(inner, HomeTheme.matchParent());

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(HomeTheme.PROFILE_TEXT_UNFOCUSED);
        int iconDp = compact ? 30 : HomeTheme.SETTINGS_ICON_DP;
        inner.addView(icon, new LinearLayout.LayoutParams(
                theme.dp(iconDp), theme.dp(iconDp)));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(HomeTheme.PROFILE_TEXT_UNFOCUSED);
        tv.setTextSize(compact ? 13f : 14f);
        tv.setTypeface(theme.fontMedium);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(0, 1.1f);
        tv.setPadding(0, theme.dp(compact ? 6 : HomeTheme.SETTINGS_ICON_TEXT_GAP_DP), 0, 0);
        inner.addView(tv);

        TextView sub = null;
        if (subtitle != null && !subtitle.isEmpty()) {
            sub = new TextView(activity);
            sub.setText(subtitle);
            sub.setTextColor(0x88DADADA);
            sub.setTextSize(11.5f);
            sub.setTypeface(theme.fontRegular);
            sub.setGravity(Gravity.CENTER);
            sub.setPadding(0, theme.dp(3), 0, 0);
            inner.addView(sub);
        }

        View bevel = new View(activity);
        int bp = theme.dp(3.4f);
        bevel.setBackground(new HomeTheme.BevelFrameDrawable(
                HomeTheme.BEVEL_OUTER_RADIUS_DP * theme.d, 4.0f * theme.d));
        bevel.setAlpha(0f);
        FrameLayout.LayoutParams bLp = HomeTheme.matchParent();
        bLp.setMargins(-bp, -bp, -bp, -bp);
        outer.addView(bevel, bLp);

        final TextView subRef = sub;
        outer.setOnFocusChangeListener((v, f) -> {
            bevel.animate().cancel();
            bevel.setAlpha(f ? 1f : 0f);
            v.animate().cancel();
            v.animate()
                    .scaleX(f ? TILE_FOCUS_SCALE : 1f)
                    .scaleY(f ? TILE_FOCUS_SCALE : 1f)
                    .setDuration(TILE_FOCUS_MS)
                    .setInterpolator(HomeTheme.EASE)
                    .start();
            v.setTranslationZ(f ? 24 * theme.d : 0f);
            v.setElevation(f ? 18 * theme.d : 0f);
            if (v.getParent() instanceof View) {
                ((View) v.getParent()).setTranslationZ(f ? 22 * theme.d : 0f);
            }
            inner.setBackground(f ? focusBg : restBg);
            icon.setColorFilter(f ? HomeTheme.CARD_TITLE_TEXT : HomeTheme.PROFILE_TEXT_UNFOCUSED);
            tv.setTextColor(f ? HomeTheme.CARD_TITLE_TEXT : HomeTheme.PROFILE_TEXT_UNFOCUSED);
            if (subRef != null) subRef.setTextColor(f ? 0xCCF0F0F0 : 0x88DADADA);
            if (f && onFocus != null) onFocus.run();
        });

        outer.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    v.animate().cancel();
                    v.animate().scaleX(TILE_PRESS_SCALE).scaleY(TILE_PRESS_SCALE)
                            .setDuration(TILE_KEYDOWN_MS).setInterpolator(LINEAR).start();
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    float back = v.hasFocus() ? TILE_FOCUS_SCALE : 1f;
                    v.animate().cancel();
                    v.animate().scaleX(back).scaleY(back)
                            .setDuration(TILE_KEYUP_MS).setInterpolator(HomeTheme.EASE).start();
                }
            }
            return false;
        });

        outer.setOnClickListener(v -> onClick.run());
        return outer;
    }
}
