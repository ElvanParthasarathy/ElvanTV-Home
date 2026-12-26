package com.iyal.tv.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/**
 * Full-screen seamless cinema hero backdrop, directional title slide, clock/date,
 * and smooth sliding 5-dot morphing carousel indicator.
 */
final class HomeHeroView {
    private final HomeTheme theme;
    private final FrameLayout root;
    private final View gradA;
    private final View gradB;
    private final TextView title;
    private final CarouselIndicatorView indicator;
    private final int fadeEndY;

    private boolean useA = true;
    private int lastAppIndex = -1;
    private int pendingAppIndex = -1;
    private int lastDotIndex = 1;
    private String lastSection = null;

    HomeHeroView(Activity activity, HomeTheme theme) {
        this.theme = theme;
        // End hero backdrop EXACTLY at navBar's top seam (DOCK_REST_Y_DP - 11 + 3 = 258dp)
        this.fadeEndY = theme.dp(HomeTheme.DOCK_REST_Y_DP - 8);
        int sidePad = theme.dp(HomeTheme.SIDE_PAD_DP);

        root = new FrameLayout(activity);
        root.setClipChildren(false);

        gradA = new View(activity);
        gradB = new View(activity);
        gradB.setAlpha(0f);
        root.addView(gradA, HomeTheme.matchParent());
        root.addView(gradB, HomeTheme.matchParent());

        LinearLayout clockBox = new LinearLayout(activity);
        clockBox.setOrientation(LinearLayout.HORIZONTAL);
        clockBox.setGravity(Gravity.CENTER_VERTICAL);
        TextClock clock = new TextClock(activity);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(0xE6FFFFFF);
        clock.setTextSize(21.5f);
        clock.setTypeface(theme.fontMedium);
        TextClock date = new TextClock(activity);
        date.setFormat12Hour("  ·  EEE, d MMM");
        date.setFormat24Hour("  ·  EEE, d MMM");
        date.setTextColor(0xB3FFFFFF);
        date.setTextSize(17f);
        date.setTypeface(theme.fontRegular);
        clockBox.addView(clock);
        clockBox.addView(date);
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        cLp.topMargin = theme.dp(34);
        cLp.setMarginEnd(sidePad);
        root.addView(clockBox, cLp);

        title = new TextView(activity);
        title.setTextColor(0xFFF5F5F7);
        title.setTextSize(38f);
        title.setTypeface(theme.fontBold);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(theme.dp(10), 0, theme.dp(2), 0x55000000);
        FrameLayout.LayoutParams htLp = new FrameLayout.LayoutParams(
                theme.dp(580), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        htLp.setMarginStart(sidePad);
        htLp.topMargin = theme.dp(156);
        root.addView(title, htLp);

        indicator = new CarouselIndicatorView(activity, theme.d);
        FrameLayout.LayoutParams hdLp = new FrameLayout.LayoutParams(
                theme.dp(96), theme.dp(12), Gravity.TOP | Gravity.START);
        // Align leftmost visible dot (centerX=35, w=7 -> left=31.5 units = 15.75dp) flush with title sidePad
        hdLp.setMarginStart(sidePad - Math.round(15.75f * theme.d));
        hdLp.topMargin = theme.dp(HomeTheme.HERO_DOTS_Y_DP);
        root.addView(indicator, hdLp);
    }

    FrameLayout view() { return root; }
    boolean isVisibleEnoughForSwap() { return root.getAlpha() > 0.1f; }
    void deferApp(int index) { pendingAppIndex = index; }

    void flushPending(AppAdapter adapter) {
        if (pendingAppIndex >= 0 && pendingAppIndex != lastAppIndex) {
            int idx = pendingAppIndex;
            pendingAppIndex = -1;
            showApp(adapter, idx, 0, -1, false);
        }
    }

    boolean hasSection() { return lastSection != null; }
    int lastDotIndex() { return lastDotIndex; }
    void setFallbackTitle(int resId) { title.setText(resId); }

    void applyFloat(float clamped) {
        float heroAlpha = 1f - HomeTheme.clamp01(clamped / 0.55f);
        root.setAlpha(heroAlpha);
        root.setTranslationY(-clamped * theme.dp(28));
    }

    void showApp(AppAdapter adapter, int index, int dotCount, int activeDot, boolean animate) {
        if (index < 0 || index >= adapter.appCount()) return;
        String label = adapter.labelAt(index);
        int color = HomeTheme.brandColor(adapter.packageAt(index), adapter.ambientColorAt(index));

        if (index == lastAppIndex && lastSection == null && animate) return;
        float dir = (lastAppIndex < 0 || index >= lastAppIndex) ? 1f : -1f;
        lastAppIndex = index;
        lastSection = null;
        if (dotCount > 0 && activeDot >= 0) {
            lastDotIndex = activeDot;
            indicator.update(dotCount, activeDot, false, animate);
        } else if (dotCount > 0) {
            indicator.setCount(dotCount);
        }
        render(label, color, dir, animate, 16f, 20f, 260, 32f, 22f, 400);
    }

    void showSection(String text, int color, int dotCount, int dotIndex, boolean animate) {
        if (text.equals(lastSection) && dotIndex == lastDotIndex && animate) return;
        float dir = (lastDotIndex < 0 || dotIndex >= lastDotIndex) ? 1f : -1f;
        lastSection = text;
        lastAppIndex = -1;
        lastDotIndex = dotIndex;
        indicator.update(dotCount, dotIndex, false, animate);
        render(text, color, dir, animate, 12f, 16f, 220, 22f, 16f, 400);
    }

    void rebuildDots(int count, int active) {
        if (active >= 0) lastDotIndex = active;
        indicator.update(count, Math.max(0, lastDotIndex), false, false);
    }

    private void render(String text, int color, float dir, boolean animate,
                        float titleOutDp, float titleInDp, long titleInMs,
                        float gradInDp, float gradOutDp, long gradMs) {
        indicator.animate().cancel();
        indicator.setAlpha(1f);

        if (animate) {
            title.animate().cancel();
            title.animate().alpha(0f).translationX(-dir * theme.dp(titleOutDp)).setDuration(90).withEndAction(() -> {
                title.setText(text);
                title.setTranslationX(dir * theme.dp(titleInDp));
                title.animate().alpha(1f).translationX(0f).setDuration(titleInMs).setInterpolator(HomeTheme.EASE).start();
            }).start();
        } else {
            title.setText(text);
            title.setAlpha(1f);
            title.setTranslationX(0f);
        }

        Drawable grad = new HomeTheme.SeamlessHeroDrawable(color, HomeTheme.BG_BASE, fadeEndY, theme.noiseShader);
        if (!animate) {
            gradA.setBackground(grad);
            gradA.setAlpha(1f);
            gradA.setTranslationX(0f);
            gradB.setAlpha(0f);
            useA = true;
            return;
        }
        View incoming = useA ? gradB : gradA;
        View outgoing = useA ? gradA : gradB;
        useA = !useA;
        incoming.setBackground(grad);
        incoming.setTranslationX(dir * theme.dp(gradInDp));
        incoming.animate().cancel();
        outgoing.animate().cancel();
        incoming.animate().alpha(1f).translationX(0f).setDuration(gradMs).setInterpolator(HomeTheme.DECELERATE_1).start();
        outgoing.animate().alpha(0f).translationX(-dir * theme.dp(gradOutDp)).setDuration(gradMs).setInterpolator(HomeTheme.DECELERATE_1).start();
    }

    /**
     * Exact sliding 5-dot window morphing indicator:
     * spacing 31, active 28x12 (#F0F0F0), inactive 10x10 (#5A5A5A), corner 6,
     * edge fade <40 and >86, culled <0.01, manual 450ms / auto-rotate 600ms linear.
     */
    private static final class CarouselIndicatorView extends View {
        private static final float UNIT_TO_DP = 0.5f;
        private static final float SPACING = 23f;
        private static final float CENTER_OFFSET = 58f;
        private static final float ACTIVE_W = 20f;
        private static final float ACTIVE_H = 8f;
        private static final float INACTIVE_SZ = 7f;
        private static final float CORNER = 4f;
        private static final float CANVAS_H_UNITS = 18f;
        private static final int COLOR_SELECTED = 0x8CF0F0F0;
        private static final int COLOR_UNSELECTED = 0x2EF0F0F0;

        private final float unit;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final PathInterpolator manualEasing = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
        private final LinearInterpolator linearEasing = new LinearInterpolator();

        private int count = 0;
        private float currentPos = 0f;
        private int targetIndex = 0;
        private ValueAnimator anim;

        CarouselIndicatorView(Activity activity, float density) {
            super(activity);
            this.unit = UNIT_TO_DP * density;
        }

        void setCount(int n) {
            if (this.count != n) {
                this.count = Math.max(0, n);
                invalidate();
            }
        }

        void update(int n, int index, boolean autoRotate, boolean animate) {
            this.count = Math.max(0, n);
            if (count < 2) {
                invalidate();
                return;
            }
            int clamped = Math.max(0, Math.min(count - 1, index));
            if (anim != null) anim.cancel();
            if (!animate || Math.abs(currentPos - clamped) < 0.001f) {
                targetIndex = clamped;
                currentPos = clamped;
                invalidate();
                return;
            }
            targetIndex = clamped;
            anim = ValueAnimator.ofFloat(currentPos, clamped);
            anim.setDuration(autoRotate ? 600L : 450L);
            anim.setInterpolator(autoRotate ? linearEasing : manualEasing);
            anim.addUpdateListener(a -> {
                currentPos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (count < 2) return;
            float f2 = currentPos * SPACING;
            int minI = Math.max(0, ((int) Math.floor(currentPos)) - 2);
            int maxI = Math.min(count - 1, ((int) Math.ceil(currentPos)) + 2);
            for (int i = minI; i <= maxI; i++) {
                float f3 = i * SPACING;
                float fAbs = Math.abs(f2 - f3) / SPACING;
                float ratio = HomeTheme.clamp01(fAbs);
                float centerX = (f3 - f2) + CENTER_OFFSET;

                float edgeAlpha = 0f;
                if (centerX >= 10f) {
                    if (centerX < 28f) {
                        edgeAlpha = centerX / 28f;
                    } else if (centerX > 88f) {
                        edgeAlpha = HomeTheme.clamp01(1f - (centerX - 88f) / 22f);
                    } else {
                        edgeAlpha = 1f;
                    }
                }
                if (edgeAlpha < 0.01f) continue;

                float inv = 1f - ratio;
                float w = (INACTIVE_SZ * ratio) + (ACTIVE_W * inv);
                float h = (INACTIVE_SZ * ratio) + (ACTIVE_H * inv);
                float left = centerX - (0.5f * w);
                float top = (CANVAS_H_UNITS - h) * 0.5f;
                float radius = CORNER * unit;

                int c = blendRgb(COLOR_SELECTED, COLOR_UNSELECTED, ratio);
                paint.setColor((Math.round(Color.alpha(c) * edgeAlpha) << 24) | (c & 0x00FFFFFF));
                canvas.drawRoundRect(
                        left * unit, top * unit,
                        (left + w) * unit, (top + h) * unit,
                        radius, radius, paint);
            }
        }

        private static int blendRgb(int from, int to, float t) {
            int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
            int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
            int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
            int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
            return Color.argb(a, r, g, b);
        }
    }
}
