package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Inline Profile Switcher pane matched to Fire TV's decompiled ProfilePickerFragment.java,
 * ProfileGroup.java, profile_picker_fragment.xml, and dimens.xml:
 *  - Full-screen FrameLayout (topMargin=0) so every dp matches Fire TV's XML 1:1
 *  - "Who's watching?" heading: 32sp Regular, #F0F0F0, top=140dp (hidden in peek mode)
 *  - Avatar row: 104dp -> 116dp focused, 124dp champagne ring, top=216dp (peeks below navbar at p=0)
 *  - "Profile Settings" / "Manage accounts": 228x32dp pill, 14sp, top=436dp, gray_500/gray_200 text
 *  - Exact ProfilePickerFragment peek fade: BOTH heading & button fade OUT 200ms in peek, IN 300ms focused
 */
final class HomeProfilePane {
    interface Callbacks {
        void onProfileSelected(Profiles.Profile profile);
        void onAddAccount();
        void onManageAccounts();
        void onItemFocused();
    }

    private final Activity activity;
    private final HomeTheme theme;
    private final Callbacks callbacks;
    private final FrameLayout root;
    private TextView heading;
    private LinearLayout row;
    private TextView manageBtn;
    private View firstAvatar;
    private final int peekShiftPx;
    private boolean lastPeekMode = true;

    HomeProfilePane(Activity activity, HomeTheme theme, Callbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.callbacks = callbacks;
        // At p=0 (hovering Profile icon), row peeks cleanly below the 266dp navbar (y ~ 318dp -> 216dp at p=1)
        this.peekShiftPx = theme.dp(102);

        root = new FrameLayout(activity);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setVisibility(View.GONE);
        root.setAlpha(0f);
    }

    FrameLayout view() {
        return root;
    }

    View firstAvatar() {
        return firstAvatar;
    }

    void setActive(boolean active) {
        root.setDescendantFocusability(active
                ? ViewGroup.FOCUS_AFTER_DESCENDANTS
                : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    void applyFloat(float progress) {
        float clamped = HomeTheme.clamp01(progress);
        if (row != null) {
            row.setTranslationY((1f - clamped) * peekShiftPx);
        }
        boolean isPeek = clamped < 0.20f;
        if (isPeek != lastPeekMode) {
            lastPeekMode = isPeek;
            if (isPeek) {
                fadeChrome(heading, false, 200L);
                fadeChrome(manageBtn, false, 200L);
                if (manageBtn != null) manageBtn.setFocusable(false);
            } else {
                fadeChrome(heading, true, 300L);
                fadeChrome(manageBtn, true, 300L);
                if (manageBtn != null) manageBtn.setFocusable(true);
            }
        }
    }

    private void fadeChrome(View v, boolean show, long durationMs) {
        if (v == null) return;
        v.animate().cancel();
        if (show) {
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(durationMs).setInterpolator(HomeTheme.EASE).start();
        } else {
            v.animate().alpha(0f).setDuration(durationMs).withEndAction(() -> {
                if (lastPeekMode) v.setVisibility(View.INVISIBLE);
            }).start();
        }
    }

    boolean isAvatar(View v) {
        return row != null && v != null && v.getParent() == row;
    }

    boolean isManageBtn(View v) {
        return manageBtn != null && v == manageBtn;
    }

    void rebuild(View profileDockBtn, boolean isTamil) {
        root.removeAllViews();
        firstAvatar = null;
        heading = null;
        manageBtn = null;
        lastPeekMode = true;

        // 1. Exact Fire TV "Who's Watching...?" heading (32sp, #F0F0F0, top=140dp)
        heading = new TextView(activity);
        heading.setText(isTamil ? "யார் பார்க்கிறார்கள்?" : "Who's watching?");
        heading.setTextColor(HomeTheme.GRAY_50);
        heading.setTextSize(32f);
        heading.setTypeface(theme.fontRegular);
        heading.setGravity(Gravity.CENTER);
        heading.setIncludeFontPadding(false);
        heading.setAlpha(0f);
        heading.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams hLp = new FrameLayout.LayoutParams(
                theme.dp(640), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hLp.topMargin = theme.dp(140);
        root.addView(heading, hLp);

        // 2. Centered horizontal avatar row (top=216dp -> exact match to ftv_vlc_strip.png 217dp)
        row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setTranslationY(peekShiftPx);

        List<Profiles.Profile> all = Profiles.list(activity);
        Profiles.Profile active = Profiles.active(activity);
        int size = theme.dp(HomeTheme.PROFILE_AVATAR_DP);
        int gap = theme.dp(17.5f);

        for (int i = 0; i < all.size(); i++) {
            final Profiles.Profile p = all.get(i);
            boolean isActive = active != null && active.id.equals(p.id);
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(Profiles.loadAvatarDrawable(activity, p, size));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            View item = makeCircleItem(iv, HomeTheme.shortLabel(p.name), size,
                    () -> callbacks.onProfileSelected(p));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    theme.dp(HomeTheme.PROFILE_TILE_W_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(gap);
            row.addView(item, lp);
            if (i == 0) firstAvatar = item;
        }

        // Exact Fire TV add_button_circle.xml (#2A2A2A -> #4A4A4A vertical gradient)
        FrameLayout plusCircle = new FrameLayout(activity);
        GradientDrawable plusBg = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFF2A2A2A, 0xFF4A4A4A});
        plusBg.setShape(GradientDrawable.OVAL);
        plusCircle.setBackground(plusBg);
        ImageView plus = new ImageView(activity);
        plus.setImageResource(R.drawable.ic_add_nav);
        plus.setColorFilter(0xFFC2C2C2);
        int plusSz = theme.dp(36);
        plusCircle.addView(plus, new FrameLayout.LayoutParams(plusSz, plusSz, Gravity.CENTER));

        View addItem = makeCircleItem(
                plusCircle,
                isTamil ? "கணக்கைச் சேர்" : "Add Profile",
                size,
                callbacks::onAddAccount);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                theme.dp(HomeTheme.PROFILE_TILE_W_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!all.isEmpty()) aLp.setMarginStart(gap);
        row.addView(addItem, aLp);
        if (firstAvatar == null) firstAvatar = addItem;

        FrameLayout.LayoutParams rLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        rLp.topMargin = theme.dp(216);
        root.addView(row, rLp);

        // 3. Exact Fire TV Profile Settings button (228x32dp, 14sp, top=436dp, gray_500 focused / gray_200 unfocused)
        manageBtn = new TextView(activity);
        manageBtn.setText(isTamil ? "கணக்குகளை நிர்வகி" : "Manage accounts");
        manageBtn.setTextColor(0xFFC2C2C2);
        manageBtn.setTextSize(14f);
        manageBtn.setTypeface(theme.fontRegular);
        manageBtn.setGravity(Gravity.CENTER);
        manageBtn.setSingleLine(true);
        manageBtn.setIncludeFontPadding(false);
        manageBtn.setFocusable(false);
        manageBtn.setClickable(true);
        manageBtn.setAlpha(0f);
        manageBtn.setVisibility(View.INVISIBLE);
        manageBtn.setBackground(makeFireTvButtonBg(theme));
        manageBtn.setOnFocusChangeListener((v, f) -> {
            ((TextView) v).setTextColor(f ? 0xFF5A5A5A : 0xFFC2C2C2);
            if (f) callbacks.onItemFocused();
        });
        manageBtn.setOnClickListener(v -> callbacks.onManageAccounts());
        manageBtn.setId(View.generateViewId());
        FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(
                theme.dp(228), theme.dp(32), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        mLp.topMargin = theme.dp(436);
        root.addView(manageBtn, mLp);

        int upId = profileDockBtn != null ? profileDockBtn.getId() : View.NO_ID;
        if (firstAvatar != null) {
            if (firstAvatar.getId() == View.NO_ID) firstAvatar.setId(View.generateViewId());
            if (profileDockBtn != null) profileDockBtn.setNextFocusDownId(firstAvatar.getId());
            manageBtn.setNextFocusUpId(firstAvatar.getId());
        }
        manageBtn.setNextFocusDownId(manageBtn.getId());
        manageBtn.setNextFocusLeftId(manageBtn.getId());
        manageBtn.setNextFocusRightId(manageBtn.getId());
        for (int i = 0; i < row.getChildCount(); i++) {
            View av = row.getChildAt(i);
            if (av.getId() == View.NO_ID) av.setId(View.generateViewId());
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            View av = row.getChildAt(i);
            if (upId != View.NO_ID) av.setNextFocusUpId(upId);
            av.setNextFocusDownId(manageBtn.getId());
            av.setNextFocusLeftId(i > 0 ? row.getChildAt(i - 1).getId() : av.getId());
            av.setNextFocusRightId(i < row.getChildCount() - 1 ? row.getChildAt(i + 1).getId() : av.getId());
        }
    }

    static StateListDrawable makeFireTvButtonBg(HomeTheme theme) {
        GradientDrawable focused = new GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{0xFFDADADA, 0xFFFFFFFF});
        focused.setCornerRadius(theme.dp(20));
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xFF3A3A3A);
        normal.setCornerRadius(theme.dp(20));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    private View makeCircleItem(View inner, String name, int size, Runnable onClick) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setFocusable(true);
        col.setClickable(true);
        col.setClipChildren(false);
        col.setClipToPadding(false);

        int plateSize = theme.dp(HomeTheme.PROFILE_PLATE_DP);
        FrameLayout frame = new FrameLayout(activity);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        col.addView(frame, new LinearLayout.LayoutParams(plateSize, plateSize));

        // Exact Fire TV focus_plate.xml oval ring (NO ambient radial glow)
        View focusPlate = new View(activity);
        GradientDrawable plate = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFFFFFFFF, 0xFFFFF0DA, 0xFFB4AEA2});
        plate.setShape(GradientDrawable.OVAL);
        focusPlate.setBackground(plate);
        focusPlate.setAlpha(0f);
        frame.addView(focusPlate, HomeTheme.matchParent());

        inner.setElevation(4f * theme.d);
        frame.addView(inner, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));

        TextView tv = new TextView(activity);
        tv.setText(name);
        tv.setTextColor(0xFFC2C2C2);
        tv.setTextSize(14f);
        tv.setTypeface(theme.fontRegular);
        tv.setMaxWidth(theme.dp(108));
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.topMargin = theme.dp(8);
        col.addView(tv, tvLp);

        float focusScale = 116f / HomeTheme.PROFILE_AVATAR_DP;
        col.setOnFocusChangeListener((v, f) -> {
            focusPlate.animate().cancel();
            focusPlate.animate().alpha(f ? 1f : 0f)
                    .setDuration(f ? HomeTheme.FOCUS_UP_MS : HomeTheme.FOCUS_DOWN_MS)
                    .setInterpolator(HomeTheme.EASE).start();
            inner.animate().scaleX(f ? focusScale : 1f).scaleY(f ? focusScale : 1f)
                    .setDuration(f ? HomeTheme.FOCUS_UP_MS : HomeTheme.FOCUS_DOWN_MS)
                    .setInterpolator(HomeTheme.EASE).start();
            tv.setTextColor(f ? HomeTheme.GRAY_50 : 0xFFC2C2C2);
            if (f) callbacks.onItemFocused();
        });
        col.setOnClickListener(v -> onClick.run());
        return col;
    }
}
