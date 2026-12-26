package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Fire TV-style horizontal Home shelf (replaces the old 5-column Home grid):
 *  - Resting on Home: clean single horizontal row of 16:9 app banners peeking beneath the pill.
 *  - Scrolled down (DPAD_DOWN): floats right below the live pill with "Your apps & channels"
 *    header, horizontal scrolling banner strip, and "My Apps" / "Get More Apps" matte tiles.
 */
final class HomeAppGrid {
    interface CardCallbacks {
        void onCardFocused(int appIndex, View card, boolean isHomeGrid);
        void onCardClicked(int appIndex);
        void onCardLongClick(int appIndex);
        void onOpenMyApps();
        void onGetMoreApps();
    }

    private final Activity activity;
    private final HomeTheme theme;
    private final FrameLayout hostRoot;
    private final CardCallbacks callbacks;
    private final TextView gridTitle;
    private final View spotlight;
    private final ScrollView scroll;
    private final LinearLayout contentCol;
    private final TextView rowHeader;
    private final HorizontalScrollView hScroll;
    private final LinearLayout stripRow;
    private final LinearLayout actionRow;
    private View myAppsCard;
    private View getMoreCard;
    private final Map<Integer, View> tilesByIdx = new HashMap<>();
    private final int restOffset;
    private View firstCard;
    private View focusedCard;
    private boolean isTamil = false;

    HomeAppGrid(Activity activity, HomeTheme theme, FrameLayout hostRoot, CardCallbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.hostRoot = hostRoot;
        this.callbacks = callbacks;
        this.restOffset = theme.dp(HomeTheme.DOCK_REST_Y_DP + HomeTheme.DOCK_HEIGHT_DP + 16
                - (HomeTheme.DOCK_FLOAT_Y_DP + HomeTheme.DOCK_HEIGHT_DP + 74));
        int sidePad = theme.dp(HomeTheme.SIDE_PAD_DP);

        gridTitle = new TextView(activity);
        gridTitle.setTextColor(0xFFF5F5F7);
        gridTitle.setTextSize(30f);
        gridTitle.setTypeface(theme.fontRegular);
        gridTitle.setSingleLine(true);
        gridTitle.setEllipsize(TextUtils.TruncateAt.END);
        gridTitle.setAlpha(0f);

        spotlight = new View(activity);
        spotlight.setBackground(new HomeTheme.EllipticalSpotlightDrawable(
                HomeTheme.SPOTLIGHT_CARD_CENTER, HomeTheme.SPOTLIGHT_CARD_EDGE));
        spotlight.setAlpha(0f);
        spotlight.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        contentCol = new LinearLayout(activity);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setClipChildren(false);
        contentCol.setClipToPadding(false);
        scroll.addView(contentCol, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rowHeader = new TextView(activity);
        rowHeader.setText(isTamil ? "உங்கள் செயலிகள் & அலைவரிசைகள்" : "Your apps & channels");
        rowHeader.setTextColor(HomeTheme.GRAY_50);
        rowHeader.setTextSize(14f);
        rowHeader.setTypeface(theme.fontMedium);
        rowHeader.setPadding(sidePad, 0, sidePad, theme.dp(6));
        rowHeader.setAlpha(0f);
        contentCol.addView(rowHeader);

        hScroll = new HorizontalScrollView(activity);
        hScroll.setFocusable(false);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hScroll.setClipChildren(false);
        hScroll.setClipToPadding(false);
        hScroll.setPadding(sidePad, theme.dp(4), sidePad, theme.dp(10));

        stripRow = new LinearLayout(activity);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setClipChildren(false);
        stripRow.setClipToPadding(false);
        hScroll.addView(stripRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentCol.addView(hScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        actionRow = new LinearLayout(activity);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setClipChildren(false);
        actionRow.setClipToPadding(false);
        actionRow.setPadding(sidePad, theme.dp(16), sidePad, theme.dp(24));
        actionRow.setAlpha(0f);
        contentCol.addView(actionRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rebuildActionCards(isTamil);
    }

    TextView titleView() { return gridTitle; }
    View spotlightView() { return spotlight; }
    ScrollView scrollView() { return scroll; }
    View firstCard() { return firstCard; }
    View tileAt(int appIndex) { return tilesByIdx.get(appIndex); }

    void syncLocale(boolean isTamil) {
        this.isTamil = isTamil;
        rowHeader.setText(isTamil ? "உங்கள் செயலிகள் & அலைவரிசைகள்" : "Your apps & channels");
        rebuildActionCards(isTamil);
        if (myAppsCard != null && firstCard != null) {
            myAppsCard.setNextFocusUpId(firstCard.getId());
            for (int i = 0; i < stripRow.getChildCount(); i++) {
                stripRow.getChildAt(i).setNextFocusDownId(myAppsCard.getId());
            }
        }
        if (getMoreCard != null && firstCard != null) {
            getMoreCard.setNextFocusUpId(firstCard.getId());
        }
    }

    void setActive(boolean active) {
        scroll.setDescendantFocusability(active
                ? ViewGroup.FOCUS_AFTER_DESCENDANTS
                : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    boolean isTopRowCard(View v) {
        return v != null && v.getParent() == stripRow;
    }

    void clearSpotlight() {
        focusedCard = null;
        spotlight.animate().cancel();
        spotlight.setAlpha(0f);
    }

    void fadeSpotlightOut() {
        focusedCard = null;
        spotlight.animate().alpha(0f).setDuration(120).start();
    }

    void syncSpotlightPosition() {
        if (focusedCard == null) return;
        int[] cLoc = new int[2];
        int[] rLoc = new int[2];
        focusedCard.getLocationInWindow(cLoc);
        hostRoot.getLocationInWindow(rLoc);
        float cx = (cLoc[0] - rLoc[0]) + focusedCard.getWidth() * 0.5f;
        float cy = (cLoc[1] - rLoc[1]) + focusedCard.getHeight() * 0.5f;
        spotlight.setTranslationX(cx - spotlight.getWidth() * 0.5f);
        spotlight.setTranslationY(cy - spotlight.getHeight() * 0.5f);
    }

    void applyFloat(float progress, boolean isHomeMode) {
        float clamped = HomeTheme.clamp01(progress);
        if (isHomeMode) {
            // Pull row cleanly below the floated pill so header + strip + My Apps fit harmoniously
            scroll.setTranslationY((1f - progress) * restOffset + clamped * theme.dp(34) - (1f - clamped) * theme.dp(22));
            float ga = HomeTheme.clamp01((clamped - 0.35f) / 0.65f);
            gridTitle.setAlpha(ga);
            gridTitle.setTranslationY((1f - ga) * theme.dp(14));
            rowHeader.setAlpha(ga);
            actionRow.setAlpha(ga);
            if (focusedCard != null && spotlight.getAlpha() > 0.02f) {
                syncSpotlightPosition();
            }
        } else {
            gridTitle.setAlpha(0f);
            rowHeader.setAlpha(0f);
            actionRow.setAlpha(0f);
        }
    }

    void rebuild(AppAdapter adapter) {
        stripRow.removeAllViews();
        tilesByIdx.clear();
        firstCard = null;

        int total = adapter.appCount();
        int availW = activity.getResources().getDisplayMetrics().widthPixels - theme.dp(HomeTheme.SIDE_PAD_DP * 2);
        int gap = theme.dp(HomeTheme.GRID_GAP_DP);
        int cols = HomeTheme.GRID_COLS;
        int cardW = (availW - gap * (cols - 1)) / cols;
        int cardH = Math.round(cardW * 0.56f);

        int start = total > HomeTheme.PINNED_COUNT ? HomeTheme.PINNED_COUNT : 0;
        for (int i = start; i < total; i++) {
            View card = makeBannerCard(activity, theme, adapter, i, true, (idx, v, home) -> {
                if (home) {
                    focusedCard = v;
                    gridTitle.setText(adapter.labelAt(idx));
                    scrollStripTo(v);
                    spotlight.animate().cancel();
                    v.post(() -> {
                        if (focusedCard == v) {
                            syncSpotlightPosition();
                            spotlight.animate().alpha(1f).setDuration(160).setInterpolator(HomeTheme.EASE).start();
                        }
                    });
                }
                callbacks.onCardFocused(idx, v, home);
            }, callbacks::onCardClicked, callbacks::onCardLongClick);
            card.setId(View.generateViewId());
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i > start) clp.setMarginStart(gap);
            stripRow.addView(card, clp);
            tilesByIdx.put(i, card);
            if (firstCard == null) firstCard = card;
        }

        int n = stripRow.getChildCount();
        for (int i = 0; i < n; i++) {
            View v = stripRow.getChildAt(i);
            v.setNextFocusLeftId(i > 0 ? stripRow.getChildAt(i - 1).getId() : v.getId());
            v.setNextFocusRightId(i < n - 1 ? stripRow.getChildAt(i + 1).getId() : v.getId());
            if (myAppsCard != null) v.setNextFocusDownId(myAppsCard.getId());
        }
        if (myAppsCard != null && firstCard != null) myAppsCard.setNextFocusUpId(firstCard.getId());
        if (getMoreCard != null && firstCard != null) getMoreCard.setNextFocusUpId(firstCard.getId());
    }

    private void rebuildActionCards(boolean isTamil) {
        actionRow.removeAllViews();
        int fullW = activity.getResources().getDisplayMetrics().widthPixels - theme.dp(HomeTheme.SIDE_PAD_DP * 2);
        int gap = theme.dp(HomeTheme.GRID_GAP_DP);
        int cardW = (fullW - gap * (HomeTheme.GRID_COLS - 1)) / HomeTheme.GRID_COLS;
        int cardH = theme.dp(116);

        myAppsCard = makeActionCard(isTamil ? "எனது செயலிகள்" : "My Apps", callbacks::onOpenMyApps);
        myAppsCard.setId(View.generateViewId());
        actionRow.addView(myAppsCard, new LinearLayout.LayoutParams(cardW, cardH));

        getMoreCard = makeActionCard(isTamil ? "மேலும் செயலிகள் பெறு" : "Get More Apps", callbacks::onGetMoreApps);
        getMoreCard.setId(View.generateViewId());
        LinearLayout.LayoutParams gmLp = new LinearLayout.LayoutParams(cardW, cardH);
        gmLp.setMarginStart(gap);
        actionRow.addView(getMoreCard, gmLp);

        myAppsCard.setNextFocusLeftId(myAppsCard.getId());
        myAppsCard.setNextFocusRightId(getMoreCard.getId());
        myAppsCard.setNextFocusDownId(myAppsCard.getId());
        getMoreCard.setNextFocusLeftId(myAppsCard.getId());
        getMoreCard.setNextFocusRightId(getMoreCard.getId());
        getMoreCard.setNextFocusDownId(getMoreCard.getId());
    }

    private View makeActionCard(String label, Runnable onClick) {
        FrameLayout outer = new FrameLayout(activity);
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setClipChildren(false);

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

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(HomeTheme.GRAY_50);
        tv.setTextSize(14f);
        tv.setTypeface(theme.fontMedium);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(restBg);
        outer.addView(tv, HomeTheme.matchParent());

        View bevel = new View(activity);
        int bp = theme.dp(3.4f);
        bevel.setBackground(new HomeTheme.BevelFrameDrawable(
                HomeTheme.BEVEL_OUTER_RADIUS_DP * theme.d, 4.0f * theme.d));
        bevel.setAlpha(0f);
        FrameLayout.LayoutParams bLp = HomeTheme.matchParent();
        bLp.setMargins(-bp, -bp, -bp, -bp);
        outer.addView(bevel, bLp);

        LinearInterpolator linear = new LinearInterpolator();
        outer.setOnFocusChangeListener((v, f) -> {
            bevel.animate().cancel();
            bevel.setAlpha(f ? 1f : 0f);
            tv.setBackground(f ? focusBg : restBg);
            v.animate().cancel();
            v.animate()
                    .scaleX(f ? HomeSettingsPane.TILE_FOCUS_SCALE : 1f)
                    .scaleY(f ? HomeSettingsPane.TILE_FOCUS_SCALE : 1f)
                    .setDuration(HomeSettingsPane.TILE_FOCUS_MS)
                    .setInterpolator(HomeTheme.EASE).start();
            v.setTranslationZ(f ? 18 * theme.d : 0f);
            if (f) fadeSpotlightOut();
        });
        outer.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    v.animate().cancel();
                    v.animate().scaleX(HomeSettingsPane.TILE_PRESS_SCALE).scaleY(HomeSettingsPane.TILE_PRESS_SCALE)
                            .setDuration(HomeSettingsPane.TILE_KEYDOWN_MS).setInterpolator(linear).start();
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    float back = v.hasFocus() ? HomeSettingsPane.TILE_FOCUS_SCALE : 1f;
                    v.animate().cancel();
                    v.animate().scaleX(back).scaleY(back)
                            .setDuration(HomeSettingsPane.TILE_KEYUP_MS).setInterpolator(HomeTheme.EASE).start();
                }
            }
            return false;
        });
        outer.setOnClickListener(v -> onClick.run());
        return outer;
    }

    private void scrollStripTo(View card) {
        int targetX = Math.max(0, card.getLeft() - theme.dp(HomeTheme.SIDE_PAD_DP));
        hScroll.smoothScrollTo(targetX, 0);
    }

    static LinearLayout makeGridRow(HomeTheme theme, Activity activity, int bottomMargin) {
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

    static final float STRIP_FOCUS_SCALE = 1.20f;
    static final float YAG_FOCUS_SCALE = 1.32f;

    static View makeBannerCard(Activity activity, HomeTheme theme, AppAdapter adapter, int appIndex,
                               boolean isHomeGrid, CardFocusListener onFocus,
                               IntCallback onClick, IntCallback onLongClick) {
        return makeBannerCard(activity, theme, adapter, appIndex, isHomeGrid, false, 1.10f,
                onFocus, onClick, onLongClick);
    }

    static View makeBannerCard(Activity activity, HomeTheme theme, AppAdapter adapter, int appIndex,
                               boolean isHomeGrid, boolean anchorLeft, CardFocusListener onFocus,
                               IntCallback onClick, IntCallback onLongClick) {
        return makeBannerCard(activity, theme, adapter, appIndex, isHomeGrid, anchorLeft,
                anchorLeft ? STRIP_FOCUS_SCALE : 1.10f, true, onFocus, onClick, onLongClick);
    }

    static View makeBannerCard(Activity activity, HomeTheme theme, AppAdapter adapter, int appIndex,
                               boolean isHomeGrid, boolean anchorLeft, float centerFocusScale,
                               CardFocusListener onFocus,
                               IntCallback onClick, IntCallback onLongClick) {
        return makeBannerCard(activity, theme, adapter, appIndex, isHomeGrid, anchorLeft,
                centerFocusScale, true, onFocus, onClick, onLongClick);
    }

    static View makeBannerCard(Activity activity, HomeTheme theme, AppAdapter adapter, int appIndex,
                               boolean isHomeGrid, boolean anchorLeft, float centerFocusScale,
                               boolean showCardBevel,
                               CardFocusListener onFocus,
                               IntCallback onClick, IntCallback onLongClick) {
        FrameLayout outer = new FrameLayout(activity);
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setLongClickable(true);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        FrameLayout surface = buildSharpBannerSurface(
                activity, theme, adapter, appIndex, HomeTheme.CARD_RADIUS_DP * theme.d, true);
        outer.addView(surface, HomeTheme.matchParent());

        View bevel = new View(activity);
        int bp = theme.dp(3.4f);
        bevel.setBackground(new HomeTheme.BevelFrameDrawable(
                HomeTheme.BEVEL_OUTER_RADIUS_DP * theme.d, 4.0f * theme.d));
        bevel.setAlpha(0f);
        if (!showCardBevel) bevel.setVisibility(View.GONE);
        FrameLayout.LayoutParams bLp = HomeTheme.matchParent();
        bLp.setMargins(-bp, -bp, -bp, -bp);
        outer.addView(bevel, bLp);

        View reorderDot = new View(activity);
        reorderDot.setTag("reorder_dot");
        GradientDrawable rd = new GradientDrawable();
        rd.setShape(GradientDrawable.OVAL);
        rd.setColor(HomeTheme.BORDER_END);
        rd.setStroke(theme.dp(1.5f), HomeTheme.BG_BASE);
        reorderDot.setBackground(rd);
        reorderDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams rdLp = new FrameLayout.LayoutParams(
                theme.dp(HomeTheme.REORDER_DOT_DP), theme.dp(HomeTheme.REORDER_DOT_DP),
                Gravity.TOP | Gravity.END);
        rdLp.topMargin = theme.dp(HomeTheme.REORDER_DOT_OFFSET_DP);
        rdLp.setMarginEnd(theme.dp(HomeTheme.REORDER_DOT_OFFSET_DP));
        outer.addView(reorderDot, rdLp);

        final float fScale = anchorLeft ? STRIP_FOCUS_SCALE : centerFocusScale;
        final boolean pushSideways = anchorLeft || centerFocusScale < 1.2f;
        outer.setOnFocusChangeListener((v, f) -> {
            if (anchorLeft) {
                v.setPivotX(0f);
                v.setPivotY(v.getHeight() * 0.5f);
            }
            if (showCardBevel) {
                bevel.animate().cancel();
                bevel.animate().alpha(f ? 1f : 0f)
                        .setDuration(f ? HomeTheme.FOCUS_UP_MS : HomeTheme.FOCUS_DOWN_MS)
                        .setInterpolator(HomeTheme.DECELERATE_1).start();
            }
            v.animate().scaleX(f ? fScale : 1f).scaleY(f ? fScale : 1f)
                    .setDuration(f ? HomeTheme.FOCUS_UP_MS : HomeTheme.FOCUS_DOWN_MS)
                    .setInterpolator(HomeTheme.EASE).start();
            v.setTranslationZ(f ? 22 * theme.d : 0f);
            v.setElevation(f ? 16 * theme.d : 0f);
            if (v.getParent() instanceof ViewGroup) {
                ViewGroup row = (ViewGroup) v.getParent();
                row.setTranslationZ(f ? 22 * theme.d : 0f);
                if (pushSideways) {
                    if (f) {
                        if (anchorLeft) {
                            float growPx = v.getWidth() * (fScale - 1f);
                            float rightPush = bp + growPx + theme.dp(3.5f);
                            pushNeighborsLeftAnchored(row, v, bp, rightPush);
                        } else {
                            pushNeighbors(theme, row, v, 11f * theme.d);
                        }
                    } else {
                        v.post(() -> {
                            if (!row.hasFocus()) resetNeighbors(theme, row);
                        });
                    }
                }
            }
            if (f) onFocus.onFocus(appIndex, v, isHomeGrid);
        });
        outer.setOnClickListener(v -> onClick.call(appIndex));
        outer.setOnLongClickListener(v -> {
            onLongClick.call(appIndex);
            return true;
        });
        return outer;
    }

    static FrameLayout buildSharpBannerSurface(Activity activity, HomeTheme theme, AppAdapter adapter,
                                               int appIndex, float radius, boolean showFallbackLabel) {
        final int accent = HomeTheme.brandColor(adapter.packageAt(appIndex), adapter.ambientColorAt(appIndex));
        final String label = adapter.labelAt(appIndex);
        final Drawable banner = adapter.bannerAt(appIndex);
        final Drawable icon = adapter.iconAt(appIndex);

        FrameLayout card = new FrameLayout(activity);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{HomeTheme.darken(accent, 0.85f), HomeTheme.darken(accent, 0.42f)});
        bg.setCornerRadius(radius);
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });

        if (banner != null) {
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(banner);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(iv, HomeTheme.matchParent());
        } else {
            LinearLayout fallback = new LinearLayout(activity);
            fallback.setOrientation(LinearLayout.VERTICAL);
            fallback.setGravity(Gravity.CENTER);
            if (icon != null) {
                ImageView iv = new ImageView(activity);
                iv.setImageDrawable(icon);
                int isz = theme.dp(showFallbackLabel ? 42 : 24);
                fallback.addView(iv, new LinearLayout.LayoutParams(isz, isz));
            }
            if (showFallbackLabel && !label.isEmpty()) {
                TextView tv = new TextView(activity);
                tv.setText(label);
                tv.setTextColor(0xFFFFFFFF);
                tv.setTextSize(11.5f);
                tv.setTypeface(theme.fontMedium);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(theme.dp(8), theme.dp(4), theme.dp(8), 0);
                fallback.addView(tv);
            }
            card.addView(fallback, HomeTheme.matchParent());
        }
        return card;
    }

    private static void pushNeighborsLeftAnchored(ViewGroup row, View focusedChild,
                                                  float bevelPadPx, float rightPushPx) {
        int idx = row.indexOfChild(focusedChild);
        if (idx < 0) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            float tx = i < idx ? 0f : (i == idx ? bevelPadPx : rightPushPx);
            row.getChildAt(i).animate().translationX(tx).setDuration(280)
                    .setInterpolator(HomeTheme.AUTO_EXPAND_EASE).start();
        }
    }

    private static void pushNeighbors(HomeTheme theme, ViewGroup row, View focusedChild, float pushPx) {
        int idx = row.indexOfChild(focusedChild);
        if (idx < 0) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            float tx = i < idx ? -pushPx : (i > idx ? pushPx : 0f);
            row.getChildAt(i).animate().translationX(tx).setDuration(280)
                    .setInterpolator(HomeTheme.AUTO_EXPAND_EASE).start();
        }
    }

    private static void resetNeighbors(HomeTheme theme, ViewGroup row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            row.getChildAt(i).animate().translationX(0f).setDuration(280)
                    .setInterpolator(HomeTheme.AUTO_EXPAND_EASE).start();
        }
    }

    interface CardFocusListener {
        void onFocus(int appIndex, View card, boolean isHomeGrid);
    }

    interface IntCallback {
        void call(int appIndex);
    }
}
