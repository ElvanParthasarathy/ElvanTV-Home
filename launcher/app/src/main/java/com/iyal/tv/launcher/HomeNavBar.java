package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating dock navigation bar matching exact reference dimensions and timings:
 * - Solid borderless #2A2A2A pill (28dp radius, 55dp height)
 * - 168x60dp top-anchored radial spotlight (#80FFFFFF -> #003C3614, 30dp snap, 100ms slide)
 * - Fixed 40x40dp icon slots with 32dp #000000 focus circle (1.08->1.20 = 38.4dp, zero overlap)
 * - Icon graphic scales 0.75 (21dp) / 0.8929 (25dp) / 1.00 (28dp), #8F8F8F -> #F0F0F0
 * - Dynamic 12sp #F0F0F0 label snapped after 66ms delay beneath the focused dock icon
 */
final class HomeNavBar {
    private static final float ICON_BOX_DP = 28f;
    private static final float SCALE_UNFOCUSED = 0.75f;
    private static final float SCALE_SELECTED_UNFOCUSED = 25f / 28f;
    private static final float SCALE_FOCUSED = 1.0f;
    private static final float BG_SCALE_REST = 1.08f;
    private static final float BG_SCALE_FOCUS = 1.20f;
    private static final float RIGHT_BG_SCALE_REST = 1.00f;
    private static final float RIGHT_BG_SCALE_FOCUS = 1.12f;
    private static final float RIGHT_PLATE_DP = 38f;
    private static final long DELAY_MS = 66L;
    private static final long BG_FOCUS_DUR_MS = 233L;
    private static final long ICON_FOCUS_DUR_MS = 166L;
    private static final long UNFOCUS_DUR_MS = 66L;
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    interface Callbacks {
        boolean hasInputs();
        void onNetwork();
        void onInputs();
        void onTabFocused(String kind, String title, int color, int dotIndex, View btn);
        void onProfileClicked();
        void onHomeClicked();
        void onInputsClicked();
        void onMoreAppsClicked();
        void onSettingsClicked();
        void onPinnedFocused(int appIndex, View tile);
        void onPinnedClicked(int appIndex);
        void onPinnedLongClick(int appIndex);
    }

    private final Activity activity;
    private final HomeTheme theme;
    private final Callbacks callbacks;
    private final FrameLayout root;
    private final View pillBg;
    private final View spotlight;
    private final LinearLayout bar;
    private final LinearLayout pinnedRow;
    private final TextView navLabel;
    private final List<View> leftIcons = new ArrayList<>();
    private final List<View> pinnedViews = new ArrayList<>();

    private FrameLayout profileBtn;
    private View profileBgCircle;
    private ImageView profileImg;
    private FrameLayout homeBtn;
    private View homeBgCircle;
    private ImageView homeIcon;
    private FrameLayout inputsBtn;
    private FrameLayout moreAppsBtn;
    private View moreAppsPlate;
    private ImageView moreAppsIcon;
    private GradientDrawable moreAppsRest;
    private GradientDrawable moreAppsActive;
    private boolean moreAppsSelected = false;
    private boolean settingsSelected = false;
    private FrameLayout settingsBtn;
    private View settingsRestDisc;
    private View settingsFocusCircle;
    private ImageView settingsIcon;
    private View firstPinnedView;
    private View lastSpotlightTarget;
    private View activeLabelTarget;
    private int lastSlotIndex = 1;
    private boolean homeSelected = true;
    private boolean labelsEnabled = true;
    private float currentFloat = 0f;
    private float actionScroll = 0f;
    private final float dockDeltaY;
    private Runnable pendingLabelShow;

    HomeNavBar(Activity activity, HomeTheme theme, boolean isTamil, Callbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.callbacks = callbacks;
        this.dockDeltaY = theme.dp(HomeTheme.DOCK_FLOAT_Y_DP - HomeTheme.DOCK_REST_Y_DP);

        root = new FrameLayout(activity);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setTranslationZ(60f * theme.d);
        root.setElevation(60f * theme.d);

        pillBg = new View(activity);
        pillBg.setBackgroundResource(R.drawable.home_dock_pill);
        pillBg.setAlpha(0f);
        FrameLayout.LayoutParams dpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(HomeTheme.NAV_ROW_H_DP), Gravity.TOP);
        dpLp.topMargin = theme.dp(3);
        dpLp.setMarginStart(theme.dp(HomeTheme.SIDE_PAD_DP - 8));
        dpLp.setMarginEnd(theme.dp(HomeTheme.SIDE_PAD_DP - 8));
        root.addView(pillBg, dpLp);

        spotlight = new View(activity);
        spotlight.setBackground(new HomeTheme.OverheadGlowDrawable(theme.d));
        spotlight.setAlpha(0f);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(
                theme.dp(168), theme.dp(HomeTheme.NAV_ROW_H_DP), Gravity.TOP | Gravity.START);
        spLp.topMargin = theme.dp(3);
        root.addView(spotlight, spLp);

        bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(theme.dp(HomeTheme.SIDE_PAD_DP), 0, theme.dp(HomeTheme.SIDE_PAD_DP), 0);
        FrameLayout.LayoutParams dbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(HomeTheme.NAV_ROW_H_DP), Gravity.TOP);
        dbLp.topMargin = theme.dp(3);
        root.addView(bar, dbLp);

        profileBtn = makeProfileButton();
        profileBtn.setId(View.generateViewId());
        bar.addView(profileBtn);
        leftIcons.add(profileBtn);

        homeBtn = makeHomeButton();
        homeBtn.setId(View.generateViewId());
        bar.addView(homeBtn);
        leftIcons.add(homeBtn);

        // Remove Wi-Fi icon from navbar (Network remains inside Settings)
        if (callbacks.hasInputs()) {
            inputsBtn = makeQuickIcon(R.drawable.ic_inputs_nav,
                    isTamil ? "உள்ளீடுகள்" : "Inputs", 0xFF39414E, callbacks::onInputsClicked);
            inputsBtn.setId(View.generateViewId());
            bar.addView(inputsBtn);
            leftIcons.add(inputsBtn);
        }

        bar.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        pinnedRow = new LinearLayout(activity);
        pinnedRow.setOrientation(LinearLayout.HORIZONTAL);
        pinnedRow.setGravity(Gravity.CENTER_VERTICAL);
        pinnedRow.setClipChildren(false);
        pinnedRow.setClipToPadding(false);
        bar.addView(pinnedRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        moreAppsBtn = makeMoreAppsButton();
        moreAppsBtn.setId(View.generateViewId());
        bar.addView(moreAppsBtn);

        settingsBtn = makeSettingsButton();
        settingsBtn.setId(View.generateViewId());
        bar.addView(settingsBtn);

        navLabel = new TextView(activity);
        navLabel.setText(isTamil ? "முகப்பு" : "Home");
        navLabel.setTextColor(HomeTheme.GRAY_50);
        navLabel.setTextSize(12f);
        navLabel.setTypeface(theme.fontMedium);
        navLabel.setGravity(Gravity.CENTER);
        navLabel.setSingleLine(true);
        FrameLayout.LayoutParams hlLp = new FrameLayout.LayoutParams(
                theme.dp(150), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        hlLp.topMargin = theme.dp(HomeTheme.NAV_ROW_H_DP + 1);
        root.addView(navLabel, hlLp);
        activeLabelTarget = homeBtn;
    }

    FrameLayout view() { return root; }
    View profileBtn() { return profileBtn; }
    View homeBtn() { return homeBtn; }
    View inputsBtn() { return inputsBtn; }
    View moreAppsBtn() { return moreAppsBtn; }
    View settingsBtn() { return settingsBtn; }
    View firstPinnedView() { return firstPinnedView; }
    int leftCount() { return leftIcons.size(); }
    int dotCount() { return leftIcons.size() + pinnedViews.size() + 2; }

    boolean isDockView(View v) {
        return v == profileBtn || v == homeBtn || v == moreAppsBtn || v == settingsBtn
                || leftIcons.contains(v) || pinnedViews.contains(v);
    }

    int pinnedIndexOf(View v) {
        return pinnedViews.indexOf(v);
    }

    View pinnedViewAt(int idx) {
        return (idx >= 0 && idx < pinnedViews.size()) ? pinnedViews.get(idx) : null;
    }

    void syncLocale(boolean isTamil) {
        if (activeLabelTarget == homeBtn) navLabel.setText(isTamil ? "முகப்பு" : "Home");
        else if (activeLabelTarget == profileBtn) navLabel.setText(isTamil ? "சுயவிவரங்கள்" : "Profiles");
    }

    void refreshProfile() {
        Profiles.Profile p = Profiles.active(activity);
        if (p != null) {
            profileImg.setImageDrawable(Profiles.loadAvatarDrawable(activity, p, theme.dp(36)));
            profileImg.clearColorFilter();
        } else {
            profileImg.setImageResource(R.drawable.ic_profile_nav);
            profileImg.setColorFilter(HomeTheme.GRAY_300);
        }
    }

    void rebuildPinned(AppAdapter adapter) {
        pinnedRow.removeAllViews();
        pinnedViews.clear();
        firstPinnedView = null;

        int pinnedCount = Math.min(HomeTheme.PINNED_COUNT, adapter.appCount());
        int pW = theme.dp(HomeTheme.PINNED_W_DP);
        int pH = theme.dp(HomeTheme.PINNED_H_DP);
        int pGap = theme.dp(HomeTheme.PINNED_GAP_DP);
        for (int i = 0; i < pinnedCount; i++) {
            final int idx = i;
            FrameLayout card = HomeAppGrid.buildSharpBannerSurface(
                    activity, theme, adapter, idx, HomeTheme.PINNED_RADIUS_DP * theme.d, false);
            card.setFocusable(true);
            card.setClickable(true);
            card.setLongClickable(true);
            card.setOnFocusChangeListener((v, f) -> {
                v.animate().scaleX(f ? 1.20f : 1f).scaleY(f ? 1.20f : 1f)
                        .setDuration(f ? HomeTheme.FOCUS_UP_MS : HomeTheme.FOCUS_DOWN_MS)
                        .setInterpolator(HomeTheme.EASE).start();
                v.setTranslationZ(f ? 18 * theme.d : 0f);
                v.setElevation(f ? 14 * theme.d : 0f);
                if (f) {
                    hideLabelNow();
                    updateHomeVisual(false, currentFloat);
                    updateSettingsVisual(false);
                    slideSpotlightTo(null, 0f, true);
                    callbacks.onPinnedFocused(idx, v);
                }
            });
            card.setOnClickListener(v -> callbacks.onPinnedClicked(idx));
            card.setOnLongClickListener(v -> {
                callbacks.onPinnedLongClick(idx);
                return true;
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(pW, pH);
            if (i > 0) lp.setMarginStart(pGap);
            pinnedRow.addView(card, lp);
            pinnedViews.add(card);
            if (i == 0) firstPinnedView = card;
        }
    }

    void wireFocusGraph(View firstProfileAvatar, View firstSettingsTile, View firstHomeGridCard) {
        wireFocusGraph(firstProfileAvatar, firstSettingsTile, null, firstHomeGridCard);
    }

    void wireFocusGraph(View firstProfileAvatar, View firstSettingsTile,
                        View firstInputTile, View firstHomeGridCard) {
        List<View> all = new ArrayList<>(leftIcons);
        for (View pv : pinnedViews) {
            if (pv.getId() == View.NO_ID) pv.setId(View.generateViewId());
            all.add(pv);
        }
        all.add(moreAppsBtn);
        all.add(settingsBtn);

        int n = all.size();
        for (int i = 0; i < n; i++) {
            View v = all.get(i);
            v.setNextFocusLeftId(i > 0 ? all.get(i - 1).getId() : v.getId());
            v.setNextFocusRightId(i < n - 1 ? all.get(i + 1).getId() : v.getId());
            v.setNextFocusUpId(v.getId());
            if (v == settingsBtn) {
                v.setNextFocusDownId(firstSettingsTile != null ? firstSettingsTile.getId() : v.getId());
            } else if (v == profileBtn) {
                v.setNextFocusDownId(firstProfileAvatar != null ? firstProfileAvatar.getId() : v.getId());
            } else if (inputsBtn != null && v == inputsBtn && firstInputTile != null) {
                v.setNextFocusDownId(firstInputTile.getId());
            } else {
                v.setNextFocusDownId(firstHomeGridCard != null ? firstHomeGridCard.getId() : v.getId());
            }
        }
    }

    void applyFloat(float progress, boolean isHomeMode) {
        currentFloat = progress;
        float clamped = HomeTheme.clamp01(progress);
        updateNavTransform();
        pillBg.setAlpha(HomeTheme.clamp01((clamped - 0.30f) / 0.70f));
        if (!labelsEnabled || clamped > 0.25f || pendingLabelShow != null) {
            navLabel.setAlpha(0f);
        } else if (activeLabelTarget != null && activeLabelTarget.hasFocus()) {
            navLabel.setAlpha(1f - HomeTheme.clamp01(clamped / 0.25f));
        } else if (!isHomeMode) {
            navLabel.setAlpha(0f);
        }
    }

    void applyActionsScroll(float progress) {
        actionScroll = HomeTheme.clamp01(progress);
        updateNavTransform();
    }

    private void updateNavTransform() {
        root.setTranslationY(currentFloat * dockDeltaY - actionScroll * theme.dp(92));
        root.setAlpha(1f - HomeTheme.clamp01(actionScroll / 0.65f));
    }

    void fadeSpotlightOut() {
        spotlight.animate().alpha(0f).setDuration(100).start();
    }

    void slideSpotlightTo(View target, float alpha, boolean animate) {
        if (target == null) {
            spotlight.animate().alpha(0f).setDuration(100).start();
            lastSpotlightTarget = null;
            return;
        }
        int[] tLoc = new int[2];
        int[] wLoc = new int[2];
        target.getLocationInWindow(tLoc);
        root.getLocationInWindow(wLoc);
        float centerX = (tLoc[0] - wLoc[0]) + target.getWidth() * 0.5f;
        float endX = centerX - spotlight.getWidth() * 0.5f;

        int newSlot = slotOf(target);
        float dir = (newSlot >= lastSlotIndex) ? 1f : -1f;
        lastSlotIndex = newSlot;

        spotlight.animate().cancel();
        if (!animate || spotlight.getAlpha() < 0.05f || lastSpotlightTarget == null) {
            spotlight.setTranslationX(endX);
            spotlight.animate().alpha(alpha).setDuration(animate ? 100 : 0)
                    .setInterpolator(HomeTheme.EASE).start();
        } else {
            spotlight.setTranslationX(endX - dir * theme.dp(30));
            spotlight.setAlpha(alpha);
            spotlight.animate().translationX(endX).setDuration(100)
                    .setInterpolator(HomeTheme.EASE).start();
        }
        lastSpotlightTarget = target;
    }

    void updateHomeVisual(boolean focused, float floatTarget) {
        homeSelected = focused || (activeLabelTarget == homeBtn && floatTarget > 0.25f);
        animateCircle(homeBgCircle, focused);
        animateIconScale(homeIcon, focused, homeSelected);
        homeIcon.setColorFilter(focused ? HomeTheme.GRAY_50 : HomeTheme.GRAY_300);
        if (focused && floatTarget < 0.25f) {
            showLabelFor(homeBtn, isTamil() ? "முகப்பு" : "Home");
        } else if (!focused && activeLabelTarget == homeBtn) {
            hideLabelNow();
        }
    }

    void setSettingsSelected(boolean selected) {
        this.settingsSelected = selected;
        updateSettingsVisual(settingsBtn != null && settingsBtn.hasFocus());
    }

    void updateSettingsVisual(boolean focused) {
        boolean lit = focused || settingsSelected;
        settingsRestDisc.animate().cancel();
        settingsRestDisc.animate().alpha(lit ? 0f : 1f).setDuration(lit ? 66L : 100L).start();
        animateRightCircle(settingsFocusCircle, lit);
        animateIconScale(settingsIcon, lit, false);
        settingsIcon.setColorFilter(lit ? HomeTheme.GRAY_50 : HomeTheme.GRAY_300);
    }

    void setMoreAppsSelected(boolean selected) {
        this.moreAppsSelected = selected;
        updateMoreAppsVisual(moreAppsBtn != null && moreAppsBtn.hasFocus());
    }

    void updateMoreAppsVisual(boolean focused) {
        if (moreAppsPlate == null || moreAppsIcon == null) return;
        boolean lit = focused || moreAppsSelected;
        moreAppsPlate.animate().cancel();
        moreAppsPlate.setBackground(lit ? moreAppsActive : moreAppsRest);
        moreAppsPlate.animate()
                .scaleX(lit ? RIGHT_BG_SCALE_FOCUS : RIGHT_BG_SCALE_REST)
                .scaleY(lit ? RIGHT_BG_SCALE_FOCUS : RIGHT_BG_SCALE_REST)
                .setStartDelay(focused ? DELAY_MS : 0L)
                .setDuration(lit ? BG_FOCUS_DUR_MS : UNFOCUS_DUR_MS)
                .setInterpolator(lit ? HomeTheme.DECELERATE_1 : LINEAR).start();
        animateIconScale(moreAppsIcon, focused, moreAppsSelected);
        moreAppsIcon.setColorFilter(lit ? HomeTheme.GRAY_50 : 0xFFDADADA);
    }

    private void animateRightCircle(View circle, boolean focused) {
        circle.animate().cancel();
        if (focused) {
            circle.setAlpha(1f);
            circle.animate()
                    .scaleX(RIGHT_BG_SCALE_FOCUS).scaleY(RIGHT_BG_SCALE_FOCUS)
                    .setStartDelay(DELAY_MS)
                    .setDuration(BG_FOCUS_DUR_MS)
                    .setInterpolator(HomeTheme.DECELERATE_1)
                    .start();
        } else {
            circle.setAlpha(0f);
            circle.animate()
                    .scaleX(RIGHT_BG_SCALE_REST).scaleY(RIGHT_BG_SCALE_REST)
                    .setStartDelay(0L)
                    .setDuration(UNFOCUS_DUR_MS)
                    .setInterpolator(LINEAR)
                    .start();
        }
    }

    void setLabelsEnabled(boolean enabled) {
        this.labelsEnabled = enabled;
        if (!enabled) {
            hideLabelNow();
        } else if (activeLabelTarget != null && activeLabelTarget.hasFocus()) {
            alignLabelTo(activeLabelTarget);
        }
    }

    private void alignLabelTo(View target) {
        if (target == null) return;
        int[] tLoc = new int[2];
        int[] wLoc = new int[2];
        target.getLocationInWindow(tLoc);
        root.getLocationInWindow(wLoc);
        float centerX = (tLoc[0] - wLoc[0]) + target.getWidth() * 0.5f;
        navLabel.setTranslationX(centerX - navLabel.getWidth() * 0.5f);
    }

    private void showLabelFor(View target, String text) {
        activeLabelTarget = target;
        if (pendingLabelShow != null) navLabel.removeCallbacks(pendingLabelShow);
        navLabel.setText(text);
        alignLabelTo(target);
        if (!labelsEnabled || currentFloat > 0.25f) {
            navLabel.setAlpha(0f);
            return;
        }
        Runnable alignAndShow = () -> {
            pendingLabelShow = null;
            if (!labelsEnabled || activeLabelTarget != target || currentFloat > 0.25f) return;
            alignLabelTo(target);
            navLabel.setAlpha(1f);
        };
        pendingLabelShow = alignAndShow;
        navLabel.setAlpha(0f);
        navLabel.postDelayed(alignAndShow, DELAY_MS);
    }

    private void hideLabelNow() {
        if (pendingLabelShow != null) {
            navLabel.removeCallbacks(pendingLabelShow);
            pendingLabelShow = null;
        }
        navLabel.setAlpha(0f);
    }

    private int slotOf(View v) {
        int li = leftIcons.indexOf(v);
        if (li >= 0) return li;
        int pi = pinnedViews.indexOf(v);
        if (pi >= 0) return leftIcons.size() + pi;
        if (v == moreAppsBtn) return leftIcons.size() + pinnedViews.size();
        if (v == settingsBtn) return leftIcons.size() + pinnedViews.size() + 1;
        return lastSlotIndex;
    }

    private View makeBlackCircle(int fillColor) {
        View circle = new View(activity);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(fillColor);
        circle.setBackground(gd);
        circle.setScaleX(BG_SCALE_REST);
        circle.setScaleY(BG_SCALE_REST);
        circle.setAlpha(0f);
        circle.setElevation(2.5f * theme.d);
        return circle;
    }

    private void animateCircle(View circle, boolean focused) {
        circle.animate().cancel();
        if (focused) {
            circle.setAlpha(1f);
            circle.animate()
                    .scaleX(BG_SCALE_FOCUS).scaleY(BG_SCALE_FOCUS)
                    .setStartDelay(DELAY_MS)
                    .setDuration(BG_FOCUS_DUR_MS)
                    .setInterpolator(HomeTheme.DECELERATE_1)
                    .start();
        } else {
            circle.setAlpha(0f);
            circle.animate()
                    .scaleX(BG_SCALE_REST).scaleY(BG_SCALE_REST)
                    .setStartDelay(0L)
                    .setDuration(UNFOCUS_DUR_MS)
                    .setInterpolator(LINEAR)
                    .start();
        }
    }

    private void animateIconScale(View icon, boolean focused, boolean selected) {
        float targetScale = focused ? SCALE_FOCUSED : (selected ? SCALE_SELECTED_UNFOCUSED : SCALE_UNFOCUSED);
        icon.animate().cancel();
        icon.animate()
                .scaleX(targetScale).scaleY(targetScale)
                .setStartDelay(focused ? DELAY_MS : 0L)
                .setDuration(focused ? ICON_FOCUS_DUR_MS : UNFOCUS_DUR_MS)
                .setInterpolator(focused ? HomeTheme.DECELERATE_1 : LINEAR)
                .start();
    }

    private FrameLayout makeProfileButton() {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setClipChildren(false);
        int size = theme.dp(HomeTheme.DOCK_HEIGHT_DP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginEnd(theme.dp(HomeTheme.NAV_ITEM_SPACING_DP));
        wrap.setLayoutParams(lp);

        profileBgCircle = makeBlackCircle(HomeTheme.NAV_ICON_CIRCLE);
        int cSize = theme.dp(HomeTheme.NAV_CIRCLE_DP);
        wrap.addView(profileBgCircle, new FrameLayout.LayoutParams(cSize, cSize, Gravity.CENTER));

        profileImg = new ImageView(activity);
        profileImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        profileImg.setElevation(4f * theme.d);
        int avSize = theme.dp(34);
        profileImg.setScaleX(0.92f);
        profileImg.setScaleY(0.92f);
        wrap.addView(profileImg, new FrameLayout.LayoutParams(avSize, avSize, Gravity.CENTER));

        wrap.setOnFocusChangeListener((v, f) -> {
            animateCircle(profileBgCircle, f);
            profileImg.animate().cancel();
            profileImg.animate().scaleX(f ? 1.0f : 0.92f).scaleY(f ? 1.0f : 0.92f)
                    .setStartDelay(f ? DELAY_MS : 0L)
                    .setDuration(f ? ICON_FOCUS_DUR_MS : UNFOCUS_DUR_MS)
                    .setInterpolator(f ? HomeTheme.DECELERATE_1 : LINEAR).start();
            if (f) {
                updateHomeVisual(false, currentFloat);
                updateSettingsVisual(false);
                slideSpotlightTo(v, 1f, true);
                String label = isTamil() ? "சுயவிவரங்கள்" : "Profiles";
                showLabelFor(v, label);
                callbacks.onTabFocused("profile", label, 0xFF47335C, leftIcons.indexOf(v), v);
            } else if (activeLabelTarget == v) {
                hideLabelNow();
            }
        });
        wrap.setOnClickListener(v -> callbacks.onProfileClicked());
        return wrap;
    }

    private FrameLayout makeHomeButton() {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setClipChildren(false);
        int size = theme.dp(HomeTheme.DOCK_HEIGHT_DP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginEnd(theme.dp(HomeTheme.NAV_ITEM_SPACING_DP));
        wrap.setLayoutParams(lp);

        homeBgCircle = makeBlackCircle(HomeTheme.NAV_ICON_CIRCLE);
        int cSize = theme.dp(HomeTheme.NAV_CIRCLE_DP);
        wrap.addView(homeBgCircle, new FrameLayout.LayoutParams(cSize, cSize, Gravity.CENTER));

        homeIcon = new ImageView(activity);
        homeIcon.setImageResource(R.drawable.ic_home_nav);
        homeIcon.setColorFilter(HomeTheme.GRAY_50);
        homeIcon.setElevation(4f * theme.d);
        int iSize = theme.dp(ICON_BOX_DP);
        homeIcon.setScaleX(SCALE_SELECTED_UNFOCUSED);
        homeIcon.setScaleY(SCALE_SELECTED_UNFOCUSED);
        wrap.addView(homeIcon, new FrameLayout.LayoutParams(iSize, iSize, Gravity.CENTER));

        wrap.setOnFocusChangeListener((v, f) -> {
            if (f) {
                updateSettingsVisual(false);
                slideSpotlightTo(v, 1f, true);
                String label = isTamil() ? "முகப்பு" : "Home";
                callbacks.onTabFocused("home", label, 0xFF343B47, leftIcons.indexOf(v), v);
            }
            updateHomeVisual(f, currentFloat);
        });
        wrap.setOnClickListener(v -> callbacks.onHomeClicked());
        return wrap;
    }

    private FrameLayout makeQuickIcon(int iconRes, String title, int color, Runnable onClick) {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setClipChildren(false);
        int size = theme.dp(HomeTheme.DOCK_HEIGHT_DP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginEnd(theme.dp(HomeTheme.NAV_ITEM_SPACING_DP));
        wrap.setLayoutParams(lp);

        View bgCircle = makeBlackCircle(HomeTheme.NAV_ICON_CIRCLE);
        int cSize = theme.dp(HomeTheme.NAV_CIRCLE_DP);
        wrap.addView(bgCircle, new FrameLayout.LayoutParams(cSize, cSize, Gravity.CENTER));

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(HomeTheme.GRAY_300);
        icon.setElevation(4f * theme.d);
        int iSize = theme.dp(ICON_BOX_DP);
        icon.setScaleX(SCALE_UNFOCUSED);
        icon.setScaleY(SCALE_UNFOCUSED);
        wrap.addView(icon, new FrameLayout.LayoutParams(iSize, iSize, Gravity.CENTER));

        wrap.setOnFocusChangeListener((v, f) -> {
            animateCircle(bgCircle, f);
            animateIconScale(icon, f, false);
            icon.setColorFilter(f ? HomeTheme.GRAY_50 : HomeTheme.GRAY_300);
            if (f) {
                updateHomeVisual(false, currentFloat);
                updateSettingsVisual(false);
                slideSpotlightTo(v, 1f, true);
                showLabelFor(v, title);
                String tabKind = (title.equals("Inputs") || title.equals("உள்ளீடுகள்")) ? "inputs" : "quick";
                callbacks.onTabFocused(tabKind, title, color, leftIcons.indexOf(v), v);
            } else if (activeLabelTarget == v) {
                hideLabelNow();
            }
        });
        wrap.setOnClickListener(v -> onClick.run());
        return wrap;
    }

    private FrameLayout makeMoreAppsButton() {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setClipChildren(false);
        int size = theme.dp(HomeTheme.DOCK_HEIGHT_DP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(theme.dp(3));
        wrap.setLayoutParams(lp);

        moreAppsPlate = new View(activity);
        moreAppsRest = new GradientDrawable();
        moreAppsRest.setColor(0xCC5A5A5A);
        moreAppsRest.setCornerRadius(theme.dp(2f));
        moreAppsActive = new GradientDrawable();
        moreAppsActive.setColor(HomeTheme.NAV_ICON_CIRCLE);
        moreAppsActive.setCornerRadius(theme.dp(2f));
        moreAppsPlate.setBackground(moreAppsRest);
        moreAppsPlate.setElevation(2.5f * theme.d);
        int pSize = theme.dp(RIGHT_PLATE_DP);
        moreAppsPlate.setScaleX(RIGHT_BG_SCALE_REST);
        moreAppsPlate.setScaleY(RIGHT_BG_SCALE_REST);
        wrap.addView(moreAppsPlate, new FrameLayout.LayoutParams(pSize, pSize, Gravity.CENTER));

        moreAppsIcon = new ImageView(activity);
        moreAppsIcon.setImageResource(R.drawable.ic_apps_nav);
        moreAppsIcon.setColorFilter(0xFFDADADA);
        moreAppsIcon.setElevation(4f * theme.d);
        int iSize = theme.dp(30);
        moreAppsIcon.setScaleX(SCALE_UNFOCUSED);
        moreAppsIcon.setScaleY(SCALE_UNFOCUSED);
        wrap.addView(moreAppsIcon, new FrameLayout.LayoutParams(iSize, iSize, Gravity.CENTER));

        wrap.setOnFocusChangeListener((v, f) -> {
            updateMoreAppsVisual(f);
            if (f) {
                updateHomeVisual(false, currentFloat);
                updateSettingsVisual(false);
                hideLabelNow();
                slideSpotlightTo(v, 1f, true);
                String label = isTamil() ? "மேலும் செயலிகள்" : "More Apps";
                callbacks.onTabFocused("more", label, 0xFF363D4A, leftIcons.size() + pinnedViews.size(), v);
            }
        });
        wrap.setOnClickListener(v -> callbacks.onMoreAppsClicked());
        return wrap;
    }

    private FrameLayout makeSettingsButton() {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setClipChildren(false);
        int size = theme.dp(HomeTheme.DOCK_HEIGHT_DP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(theme.dp(2));
        wrap.setLayoutParams(lp);

        int cSize = theme.dp(RIGHT_PLATE_DP);
        settingsRestDisc = new View(activity);
        GradientDrawable sCircle = new GradientDrawable();
        sCircle.setShape(GradientDrawable.OVAL);
        sCircle.setColor(0xFF3A3A3A);
        settingsRestDisc.setBackground(sCircle);
        settingsRestDisc.setScaleX(RIGHT_BG_SCALE_REST);
        settingsRestDisc.setScaleY(RIGHT_BG_SCALE_REST);
        wrap.addView(settingsRestDisc, new FrameLayout.LayoutParams(cSize, cSize, Gravity.CENTER));

        settingsFocusCircle = makeBlackCircle(HomeTheme.NAV_ICON_CIRCLE);
        settingsFocusCircle.setScaleX(RIGHT_BG_SCALE_REST);
        settingsFocusCircle.setScaleY(RIGHT_BG_SCALE_REST);
        wrap.addView(settingsFocusCircle, new FrameLayout.LayoutParams(cSize, cSize, Gravity.CENTER));

        settingsIcon = new ImageView(activity);
        settingsIcon.setImageResource(R.drawable.ic_settings_nav);
        settingsIcon.setColorFilter(HomeTheme.GRAY_300);
        settingsIcon.setElevation(4f * theme.d);
        int iSize = theme.dp(32);
        settingsIcon.setScaleX(SCALE_UNFOCUSED);
        settingsIcon.setScaleY(SCALE_UNFOCUSED);
        wrap.addView(settingsIcon, new FrameLayout.LayoutParams(iSize, iSize, Gravity.CENTER));

        wrap.setOnFocusChangeListener((v, f) -> {
            if (f) {
                updateHomeVisual(false, currentFloat);
                hideLabelNow();
                slideSpotlightTo(v, 1f, true);
                String label = isTamil() ? "அமைப்புகள்" : "Settings";
                callbacks.onTabFocused("settings", label, 0xFF3A3F4B, leftIcons.size() + pinnedViews.size() + 1, v);
            }
            updateSettingsVisual(f);
        });
        wrap.setOnClickListener(v -> callbacks.onSettingsClicked());
        return wrap;
    }

    private boolean isTamil() {
        return activity.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ta");
    }
}
