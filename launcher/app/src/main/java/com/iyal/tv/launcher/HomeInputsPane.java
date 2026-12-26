package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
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
 * Inline HDMI & TV Inputs pane styled to match {@link HomeAppsOverlay} ("Your apps & channels"):
 *  - MiniDetails hero (title + category/connection hint on left, blended input graphic +
 *    color-matched radial ambient glow on right)
 *  - Elliptical spotlight tracking the focused compact input tile (91dp reference height)
 *  - Per-type icons (HDMI / AV / Live TV) and TV-provided TvInputInfo artwork when available
 *  - Only shown on TVs where {@link HomeShell.Actions#hasInputs()} is true
 */
final class HomeInputsPane {
    static final class InputEntry {
        final String label;
        final String subtitle;
        final int iconRes;
        final Drawable artwork;
        final int accentColor;
        final String categoryLabel;
        final Runnable action;

        InputEntry(String label, String subtitle, int iconRes, Drawable artwork,
                   int accentColor, String categoryLabel, Runnable action) {
            this.label = label;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.artwork = artwork;
            this.accentColor = accentColor;
            this.categoryLabel = categoryLabel;
            this.action = action;
        }
    }

    interface Callbacks {
        List<InputEntry> listInputs();
        void onTileFocused();
    }

    private final Activity activity;
    private final HomeTheme theme;
    private final Callbacks callbacks;
    private final FrameLayout root;
    private final View backdropBg;
    private final FrameLayout artWrap;
    private final ImageView artPreview;
    private final FrameLayout glowLayer;
    private final View ambientGlowA;
    private final View ambientGlowB;
    private final LinearLayout metaCol;
    private final TextView miniTitle;
    private final TextView miniHint;
    private final View spotlight;
    private final LinearLayout contentCol;
    private final TextView rowHeader;
    private final ScrollView scroll;
    private final LinearLayout rows;
    private final List<View> tiles = new ArrayList<>();
    private final int restOffset;
    private boolean useGlowA = true;
    private boolean isTamil = false;
    private int lastIndex = -1;
    private View firstTile;
    private View focusedTile;

    HomeInputsPane(Activity activity, HomeTheme theme, Callbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.callbacks = callbacks;
        this.restOffset = theme.dp(72);
        int sidePad = theme.dp(HomeTheme.SIDE_PAD_DP);

        root = new FrameLayout(activity);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setVisibility(View.GONE);
        root.setAlpha(0f);

        // Solid #121212 backdrop fading in seamlessly as Home hero fades out
        backdropBg = new View(activity);
        backdropBg.setBackgroundColor(HomeTheme.BG_BASE);
        backdropBg.setAlpha(0f);
        root.addView(backdropBg, HomeTheme.matchParent());

        // Right-side blended input artwork / icon graphic (matching HomeAppsOverlay)
        artWrap = new FrameLayout(activity);
        artWrap.setAlpha(0f);
        artPreview = new ImageView(activity);
        artPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artPreview.setPadding(theme.dp(120), theme.dp(56), theme.dp(72), theme.dp(68));
        artPreview.setAlpha(0.24f);
        artWrap.addView(artPreview, HomeTheme.matchParent());

        View fadeL = new View(activity);
        fadeL.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{HomeTheme.BG_BASE, 0xF0121212, 0x99121212, 0x33121212, 0x00121212}));
        artWrap.addView(fadeL, new FrameLayout.LayoutParams(
                theme.dp(320), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

        View fadeR = new View(activity);
        fadeR.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{0xAA121212, 0x40121212, 0x00121212}));
        artWrap.addView(fadeR, new FrameLayout.LayoutParams(
                theme.dp(80), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

        View fadeT = new View(activity);
        fadeT.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xEE121212, 0x80121212, 0x22121212, 0x00121212}));
        artWrap.addView(fadeT, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(120), Gravity.TOP));

        View fadeB = new View(activity);
        fadeB.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{HomeTheme.BG_BASE, 0xDD121212, 0x66121212, 0x00121212}));
        artWrap.addView(fadeB, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(150), Gravity.BOTTOM));

        View artVignette = new View(activity);
        GradientDrawable vig = new GradientDrawable();
        vig.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        vig.setGradientCenter(0.62f, 0.44f);
        vig.setGradientRadius(theme.dp(360));
        vig.setColors(new int[]{0x00121212, 0x55121212, HomeTheme.BG_BASE});
        artVignette.setBackground(vig);
        artWrap.addView(artVignette, HomeTheme.matchParent());

        FrameLayout.LayoutParams artLp = new FrameLayout.LayoutParams(
                theme.dp(620), theme.dp(360), Gravity.TOP | Gravity.END);
        artLp.topMargin = 0;
        root.addView(artWrap, artLp);

        // Ambient color-matched radial glow container
        glowLayer = new FrameLayout(activity);
        glowLayer.setAlpha(0f);
        ambientGlowA = new View(activity);
        ambientGlowB = new View(activity);
        ambientGlowB.setAlpha(0f);
        glowLayer.addView(ambientGlowA, HomeTheme.matchParent());
        glowLayer.addView(ambientGlowB, HomeTheme.matchParent());
        root.addView(glowLayer, HomeTheme.matchParent());

        // Left-side MiniDetails title & connection/category hint
        metaCol = new LinearLayout(activity);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        metaCol.setAlpha(0f);

        miniTitle = new TextView(activity);
        miniTitle.setTextColor(HomeTheme.GRAY_50);
        miniTitle.setTextSize(30f);
        miniTitle.setTypeface(theme.fontRegular);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(miniTitle);

        miniHint = new TextView(activity);
        miniHint.setTextColor(0xB3DADADA);
        miniHint.setTextSize(12.5f);
        miniHint.setTypeface(theme.fontRegular);
        miniHint.setSingleLine(true);
        miniHint.setEllipsize(TextUtils.TruncateAt.END);
        miniHint.setPadding(0, theme.dp(4), 0, 0);
        metaCol.addView(miniHint);

        FrameLayout.LayoutParams mcLp = new FrameLayout.LayoutParams(
                theme.dp(460), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        mcLp.setMarginStart(sidePad);
        mcLp.topMargin = theme.dp(106);
        root.addView(metaCol, mcLp);

        // Elliptical radial spotlight behind focused input tile
        spotlight = new View(activity);
        spotlight.setBackground(new HomeTheme.EllipticalSpotlightDrawable(
                HomeTheme.SPOTLIGHT_CARD_CENTER, HomeTheme.SPOTLIGHT_CARD_EDGE));
        spotlight.setAlpha(0f);
        spotlight.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(spotlight, new FrameLayout.LayoutParams(
                theme.dp(320), theme.dp(165), Gravity.TOP | Gravity.START));

        // Vertical stack: section header + compact 5-column input tiles
        contentCol = new LinearLayout(activity);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setClipChildren(false);
        contentCol.setClipToPadding(false);
        FrameLayout.LayoutParams ccLp = HomeTheme.matchParent();
        ccLp.topMargin = theme.dp(234);
        root.addView(contentCol, ccLp);

        rowHeader = new TextView(activity);
        rowHeader.setText(isTamil ? "உள்ளீடுகள்" : "Inputs");
        rowHeader.setTextColor(HomeTheme.GRAY_50);
        rowHeader.setTextSize(14f);
        rowHeader.setTypeface(theme.fontMedium);
        rowHeader.setPadding(sidePad, 0, sidePad, theme.dp(6));
        rowHeader.setAlpha(0f);
        contentCol.addView(rowHeader);

        scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(sidePad, theme.dp(6), sidePad, theme.dp(15));

        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        scroll.addView(rows, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentCol.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    FrameLayout view() { return root; }
    ScrollView scrollView() { return scroll; }
    View firstTile() { return firstTile; }

    void syncLocale(boolean isTamil) {
        this.isTamil = isTamil;
        rowHeader.setText(isTamil ? "உள்ளீடுகள்" : "Inputs");
    }

    void setActive(boolean active) {
        root.setDescendantFocusability(active
                ? ViewGroup.FOCUS_AFTER_DESCENDANTS
                : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    void clearSpotlight() {
        focusedTile = null;
        spotlight.animate().cancel();
        spotlight.setAlpha(0f);
    }

    void applyFloat(float progress) {
        float clamped = HomeTheme.clamp01(progress);
        float bgAlpha = HomeTheme.clamp01(clamped / 0.55f);
        float detailsAlpha = HomeTheme.clamp01((clamped - 0.16f) / 0.64f);

        backdropBg.setAlpha(bgAlpha);
        artWrap.setAlpha(detailsAlpha);
        glowLayer.setAlpha(detailsAlpha);
        metaCol.setAlpha(detailsAlpha);
        metaCol.setTranslationY((1f - detailsAlpha) * theme.dp(16));
        rowHeader.setAlpha(detailsAlpha);
        contentCol.setTranslationY((1f - progress) * restOffset);
        if (focusedTile != null && spotlight.getAlpha() > 0.02f) {
            syncSpotlightPosition();
        }
        if (scroll.getScrollY() != 0 && clamped < 0.1f) scroll.scrollTo(0, 0);
    }

    boolean isTopRowTile(View v) {
        return rows.getChildCount() > 0 && v.getParent() == rows.getChildAt(0);
    }

    void rebuild(View inputsDockBtn, boolean isTamil) {
        this.isTamil = isTamil;
        rowHeader.setText(isTamil ? "உள்ளீடுகள்" : "Inputs");
        rows.removeAllViews();
        tiles.clear();
        firstTile = null;
        focusedTile = null;
        lastIndex = -1;

        List<InputEntry> items = callbacks.listInputs();
        if (items == null || items.isEmpty()) return;

        int availW = activity.getResources().getDisplayMetrics().widthPixels - theme.dp(HomeTheme.SIDE_PAD_DP * 2);
        int gap = theme.dp(HomeSettingsPane.TILE_GAP_DP);
        int cols = HomeTheme.GRID_COLS;
        int tileW = (availW - gap * (cols - 1)) / cols;
        int tileH = theme.dp(HomeTheme.INPUTS_CARD_H_DP);

        LinearLayout row = null;
        int col = 0;
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final InputEntry entry = items.get(i);
            if (col == 0) {
                row = HomeSettingsPane.makeRow(activity, gap);
                rows.addView(row);
            }
            final View[] tileRef = new View[1];
            View tile = HomeSettingsPane.makeTile(activity, theme,
                    entry.iconRes, entry.label, entry.subtitle, true,
                    entry.action, () -> {
                        focusedTile = tileRef[0];
                        updateMiniDetails(entry, idx, true);
                        moveSpotlightTo(tileRef[0]);
                        callbacks.onTileFocused();
                    });
            tileRef[0] = tile;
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
        HomeSettingsPane.wireGridGraph(tiles, inputsDockBtn);
        updateMiniDetails(items.get(0), 0, false);
    }

    private void updateMiniDetails(InputEntry entry, int index, boolean animate) {
        if (index == lastIndex && animate) return;
        lastIndex = index;

        String hint = buildHint(entry);
        int color = entry.accentColor != 0 ? entry.accentColor : 0xFF39414E;
        boolean hasCustomArt = entry.artwork != null;
        final float targetArtAlpha = hasCustomArt ? 0.42f : 0.20f;

        if (animate) {
            miniTitle.animate().cancel();
            miniTitle.animate().alpha(0f).setDuration(80).withEndAction(() -> {
                miniTitle.setText(entry.label);
                miniTitle.animate().alpha(1f).setDuration(180).setInterpolator(HomeTheme.EASE).start();
            }).start();
            miniHint.animate().cancel();
            miniHint.animate().alpha(0f).setDuration(80).withEndAction(() -> {
                miniHint.setText(hint);
                miniHint.animate().alpha(1f).setDuration(180).setInterpolator(HomeTheme.EASE).start();
            }).start();
            artPreview.animate().cancel();
            artPreview.animate().alpha(0f).setDuration(80).withEndAction(() -> {
                applyArtwork(entry);
                artPreview.animate().alpha(targetArtAlpha).setDuration(220).setInterpolator(HomeTheme.EASE).start();
            }).start();
        } else {
            miniTitle.setText(entry.label);
            miniTitle.setAlpha(1f);
            miniHint.setText(hint);
            miniHint.setAlpha(1f);
            applyArtwork(entry);
            artPreview.setAlpha(targetArtAlpha);
        }

        int glowColor = (0xA8 << 24) | (color & 0x00FFFFFF);
        GradientDrawable grad = new GradientDrawable();
        grad.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        grad.setGradientCenter(0.76f, 0.28f);
        grad.setGradientRadius(theme.dp(480));
        grad.setColors(new int[]{glowColor, (0x44 << 24) | (color & 0x00FFFFFF), Color.TRANSPARENT});

        if (!animate) {
            ambientGlowA.setBackground(grad);
            ambientGlowA.setAlpha(1f);
            ambientGlowB.setAlpha(0f);
            useGlowA = true;
            return;
        }
        View inc = useGlowA ? ambientGlowB : ambientGlowA;
        View out = useGlowA ? ambientGlowA : ambientGlowB;
        useGlowA = !useGlowA;
        inc.setBackground(grad);
        inc.animate().cancel();
        out.animate().cancel();
        inc.animate().alpha(1f).setDuration(260).setInterpolator(new LinearInterpolator()).start();
        out.animate().alpha(0f).setDuration(260).setInterpolator(new LinearInterpolator()).start();
    }

    private void applyArtwork(InputEntry entry) {
        if (entry.artwork != null) {
            artPreview.clearColorFilter();
            artPreview.setImageDrawable(entry.artwork);
        } else {
            artPreview.setImageResource(entry.iconRes);
            artPreview.setColorFilter(HomeTheme.GRAY_50);
        }
    }

    private String buildHint(InputEntry entry) {
        String switchHint = isTamil ? "மாற்ற OK அழுத்தவும்" : "Press OK to switch";
        if (entry.categoryLabel != null && !entry.categoryLabel.isEmpty()) {
            if (entry.subtitle != null && !entry.subtitle.isEmpty()) {
                return entry.categoryLabel + " \u00B7 " + entry.subtitle + " \u00B7 " + switchHint;
            }
            return entry.categoryLabel + " \u00B7 " + switchHint;
        }
        if (entry.subtitle != null && !entry.subtitle.isEmpty()) {
            return entry.subtitle + " \u00B7 " + switchHint;
        }
        return switchHint;
    }

    private void syncSpotlightPosition() {
        if (focusedTile == null) return;
        int[] cLoc = new int[2];
        int[] rLoc = new int[2];
        focusedTile.getLocationInWindow(cLoc);
        root.getLocationInWindow(rLoc);
        float cx = (cLoc[0] - rLoc[0]) + focusedTile.getWidth() * 0.5f;
        float cy = (cLoc[1] - rLoc[1]) + focusedTile.getHeight() * 0.5f;
        spotlight.setTranslationX(cx - spotlight.getWidth() * 0.5f);
        spotlight.setTranslationY(cy - spotlight.getHeight() * 0.5f);
    }

    private void moveSpotlightTo(View card) {
        if (card == null) return;
        card.post(() -> {
            if (focusedTile != card) return;
            int[] cLoc = new int[2];
            int[] rLoc = new int[2];
            card.getLocationInWindow(cLoc);
            root.getLocationInWindow(rLoc);
            float cx = (cLoc[0] - rLoc[0]) + card.getWidth() * 0.5f;
            float cy = (cLoc[1] - rLoc[1]) + card.getHeight() * 0.5f;
            float tx = cx - spotlight.getWidth() * 0.5f;
            float ty = cy - spotlight.getHeight() * 0.5f;
            spotlight.animate().cancel();
            if (spotlight.getAlpha() < 0.05f) {
                spotlight.setTranslationX(tx);
                spotlight.setTranslationY(ty);
                spotlight.animate().alpha(1f).setDuration(160).setInterpolator(HomeTheme.EASE).start();
            } else {
                spotlight.animate().translationX(tx).translationY(ty).alpha(1f)
                        .setDuration(180).setInterpolator(HomeTheme.EASE).start();
            }
        });
    }
}
