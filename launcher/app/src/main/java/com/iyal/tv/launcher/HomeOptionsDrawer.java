package com.iyal.tv.launcher;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Right-edge OPTIONS menu drawer pixel-matched to Amazon's original Jarvis ContextMenu XML:
 *  - jarvis_activity_context_menu.xml: root gravity end|bottom (0x800055)
 *  - Jarvis.View.ContextMenu: 558dp wide x match_parent, 44dp padding all sides
 *  - jarvis_context_menu_background_gradient.xml: L->R #001A1A1A -> #821A1A1A (15%) -> #FF1A1A1A
 *  - Jarvis.Dimens.ContextMenu.MenuWidth = 240dp, MenuHeaderHeight = 52dp, MenuItemHeight = 52dp
 *  - Header: 10dp uppercase #F0F0F0 alpha=0.4, lineSpacingExtra=2dp, letterSpacing=0
 *  - Items: 16sp Medium, right-edge pivot (240dp, 23dp), scale 0.90->1.00,
 *           focused #FFFFFF alpha=1.0 / unfocused #F0F0F0 alpha=0.4
 *  - Open anim: gradient fade 133ms, staggered item slide-up 70px->0 (433ms) + alpha 100ms (delay 0.1)
 */
final class HomeOptionsDrawer {
    interface Callbacks {
        void onOpen(int appIndex);
        void onMove(int appIndex);
        void onMoveToFront(int appIndex);
        void onMoreInfo(String pkg);
        void onUninstall(String pkg);
        void onRestoreFocus(int appIndex);
    }

    private static final float GRADIENT_W_DP = 558f;
    private static final float MENU_W_DP = 240f;
    private static final float HEADER_H_DP = 52f;
    private static final float ITEM_H_DP = 52f;
    private static final float PADDING_DP = 44f;
    private static final float PIVOT_Y_DP = 23f;
    private static final float UNFOCUSED_SCALE = 0.9f;
    private static final float UNFOCUSED_ALPHA = 0.4f;
    private static final long FADE_IN_MS = 100L;
    private static final long ITEM_FADE_MS = 85L;
    private static final long ITEM_SLIDE_MS = 240L;
    private static final long ITEM_STAGGER_MS = 24L;

    private final Activity activity;
    private final HomeTheme theme;
    private final Callbacks callbacks;
    private final FrameLayout root;
    private final LinearLayout container;
    private final TextView header;
    private final LinearLayout list;
    private View firstItem;
    private boolean open = false;
    private int appIndex = -1;

    HomeOptionsDrawer(Activity activity, HomeTheme theme, boolean isTamil, Callbacks callbacks) {
        this.activity = activity;
        this.theme = theme;
        this.callbacks = callbacks;

        root = new FrameLayout(activity);
        root.setClickable(true);
        root.setVisibility(View.GONE);
        root.setAlpha(0f);
        root.setTranslationZ(100f * theme.d);
        root.setElevation(100f * theme.d);

        // Dismiss area covering the left side (transparent so left/grid stays fully crisp)
        View dismiss = new View(activity);
        dismiss.setBackground(new ColorDrawable(0x00000000));
        dismiss.setOnClickListener(v -> close());
        root.addView(dismiss, HomeTheme.matchParent());

        // Exact 558dp wide full-height Jarvis gradient panel anchored END|BOTTOM with 44dp padding
        container = new LinearLayout(activity) {
            private final Paint gradPaint = new Paint();
            private int lastW = -1;

            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w > 0 && h > 0) {
                    if (w != lastW) {
                        lastW = w;
                        gradPaint.setShader(new LinearGradient(
                                0f, 0f, w, 0f,
                                new int[]{0x001A1A1A, 0x821A1A1A, 0xFF1A1A1A},
                                new float[]{0f, 0.15f, 1f},
                                Shader.TileMode.CLAMP));
                    }
                    canvas.drawRect(0f, 0f, w, h, gradPaint);
                }
                super.onDraw(canvas);
            }
        };
        container.setWillNotDraw(false);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.END | Gravity.BOTTOM);
        container.setClipChildren(false);
        container.setClipToPadding(false);
        int pad = theme.dp(PADDING_DP);
        container.setPadding(pad, pad, pad, pad);
        container.setOnClickListener(v -> {});
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                theme.dp(GRADIENT_W_DP), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END | Gravity.BOTTOM);
        root.addView(container, cLp);

        int menuW = theme.dp(MENU_W_DP);

        // Header: 52dp high, 10dp uppercase, #F0F0F0, alpha=0.4, letterSpacing=0, lineSpacingExtra=2dp
        header = new TextView(activity);
        header.setText(isTamil ? "விருப்பங்கள்" : "OPTIONS");
        header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f);
        header.setTextColor(HomeTheme.GRAY_50);
        header.setAlpha(UNFOCUSED_ALPHA);
        header.setAllCaps(true);
        header.setTypeface(theme.fontMedium);
        header.setLetterSpacing(0f);
        header.setLineSpacing(theme.dp(2), 1f);
        header.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        header.setIncludeFontPadding(false);
        container.addView(header, new LinearLayout.LayoutParams(menuW, theme.dp(HEADER_H_DP)));

        // Item list: exact 240dp width, zero divider
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.END);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        container.addView(list, new LinearLayout.LayoutParams(menuW, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    FrameLayout view() {
        return root;
    }

    boolean isOpen() {
        return open;
    }

    void syncLocale(boolean isTamil) {
        header.setText(isTamil ? "விருப்பங்கள்" : "OPTIONS");
    }

    void open(int idx, String pkg, boolean showMoveToFront, boolean showUninstall, boolean isTamil) {
        this.open = true;
        this.appIndex = idx;
        list.removeAllViews();
        firstItem = null;

        addOption(isTamil ? "நகர்த்து" : "Move", () -> {
            closeWithoutRestore();
            callbacks.onMove(idx);
        });
        if (showMoveToFront && idx > 0) {
            addOption(isTamil ? "முதலில் வை" : "Move to front", () -> {
                closeWithoutRestore();
                callbacks.onMoveToFront(idx);
            });
        }
        addOption(isTamil ? "திற" : "Open", () -> {
            closeWithoutRestore();
            callbacks.onOpen(idx);
        });
        if (pkg != null) {
            addOption(isTamil ? "மேலும் தகவல்" : "More Info", () -> {
                closeWithoutRestore();
                callbacks.onMoreInfo(pkg);
            });
            if (showUninstall) {
                addOption(isTamil ? "நீக்கு" : "Uninstall", () -> {
                    closeWithoutRestore();
                    callbacks.onUninstall(pkg);
                });
            }
        }

        // Strict focus trap inside the open menu (no escaping out top, bottom, left, or right)
        int n = list.getChildCount();
        for (int i = 0; i < n; i++) {
            View item = list.getChildAt(i);
            item.setNextFocusLeftId(item.getId());
            item.setNextFocusRightId(item.getId());
            item.setNextFocusUpId(i > 0 ? list.getChildAt(i - 1).getId() : item.getId());
            item.setNextFocusDownId(i < n - 1 ? list.getChildAt(i + 1).getId() : item.getId());
        }

        // Exact Jarvis open curve (decelerate_interpolator.xml = HomeTheme.EASE: 0.04, 0.89, 0.18, 0.99)
        root.animate().cancel();
        root.setAlpha(0f);
        root.setVisibility(View.VISIBLE);
        if (firstItem != null) firstItem.requestFocus();
        root.animate().alpha(1f).setDuration(FADE_IN_MS).setInterpolator(HomeTheme.EASE).start();

        float startY = 48f * (theme.d / 2f);
        for (int i = 0; i < n; i++) {
            View item = list.getChildAt(i);
            float targetAlpha = (i == 0) ? 1f : UNFOCUSED_ALPHA;
            item.animate().cancel();
            item.setTranslationY(startY);
            item.setAlpha(0f);
            item.animate()
                    .translationY(0f)
                    .setStartDelay(i * ITEM_STAGGER_MS)
                    .setDuration(ITEM_SLIDE_MS)
                    .setInterpolator(HomeTheme.EASE)
                    .start();
            item.animate()
                    .alpha(targetAlpha)
                    .setStartDelay(i * ITEM_STAGGER_MS)
                    .setDuration(ITEM_FADE_MS)
                    .start();
        }
    }

    boolean handleDpadKey(int keyCode, boolean down) {
        if (!open) return false;
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_MENU) {
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (!down) return true;
            int n = list.getChildCount();
            if (n <= 0) return true;
            View cur = root.findFocus();
            int curIdx = cur != null ? list.indexOfChild(cur) : -1;
            if (curIdx < 0) {
                list.getChildAt(0).requestFocus();
                return true;
            }
            int nextIdx = keyCode == KeyEvent.KEYCODE_DPAD_UP ? curIdx - 1 : curIdx + 1;
            if (nextIdx >= 0 && nextIdx < n) {
                root.playSoundEffect(keyCode == KeyEvent.KEYCODE_DPAD_UP
                        ? SoundEffectConstants.NAVIGATION_UP
                        : SoundEffectConstants.NAVIGATION_DOWN);
                list.getChildAt(nextIdx).requestFocus();
            }
            return true;
        }
        return false;
    }

    void close() {
        if (!open) return;
        int restoreIdx = appIndex;
        closeWithoutRestore();
        callbacks.onRestoreFocus(restoreIdx);
    }

    private void closeWithoutRestore() {
        open = false;
        root.animate().cancel();
        root.animate().alpha(0f).setDuration(120L).withEndAction(() -> {
            if (!open) root.setVisibility(View.GONE);
        }).start();
    }

    private void addOption(String label, Runnable onClick) {
        TextView tv = new TextView(activity);
        tv.setId(View.generateViewId());
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tv.setTypeface(theme.fontMedium);
        tv.setTextColor(HomeTheme.GRAY_50);
        tv.setAlpha(UNFOCUSED_ALPHA);
        tv.setScaleX(UNFOCUSED_SCALE);
        tv.setScaleY(UNFOCUSED_SCALE);
        tv.setPivotX(theme.dp(MENU_W_DP));
        tv.setPivotY(theme.dp(PIVOT_Y_DP));
        tv.setLetterSpacing(0f);
        tv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        tv.setIncludeFontPadding(false);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setOnFocusChangeListener((v, f) -> {
            TextView t = (TextView) v;
            t.setTextColor(f ? 0xFFFFFFFF : HomeTheme.GRAY_50);
            t.animate().cancel();
            t.animate()
                    .scaleX(f ? 1f : UNFOCUSED_SCALE)
                    .scaleY(f ? 1f : UNFOCUSED_SCALE)
                    .alpha(f ? 1f : UNFOCUSED_ALPHA)
                    .setDuration(120L)
                    .setInterpolator(HomeTheme.EASE)
                    .start();
        });
        tv.setOnClickListener(v -> onClick.run());
        list.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ITEM_H_DP)));
        if (firstItem == null) firstItem = tv;
    }
}
