package com.iyal.tv.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import java.util.Random;

/**
 * Shared TV home design tokens, easing curves, color/layout helpers,
 * and hardware-friendly custom drawables.
 */
final class HomeTheme {
    // Palette (neutral charcoal matching live TV screen)
    static final int BG_BASE = 0xFF121212;
    static final int GRAY_50 = 0xFFF0F0F0;
    static final int GRAY_300 = 0xFF8F8F8F;
    static final int GRAY_500 = 0xFF5A5A5A;
    static final int GRAY_700 = 0xFF2A2A2A;
    static final int NAV_ICON_CIRCLE = 0xFF000000;
    static final int BORDER_START = 0xFF56544F;
    static final int BORDER_END = 0xFFFFF0DA;
    static final int CARD_TITLE_TEXT = GRAY_50;
    static final int PROFILE_TEXT_UNFOCUSED = 0x99DADADA;
    static final int SETTINGS_CARD_TOP = 0xFF474747;
    static final int SETTINGS_CARD_BOT = 0xFF2B2B2B;
    static final int SPOTLIGHT_CENTER = 0x6EFFFFFF;
    static final int SPOTLIGHT_EDGE = 0x00121212;
    static final int SPOTLIGHT_CARD_CENTER = 0x40FFFFFF;
    static final int SPOTLIGHT_CARD_EDGE = 0x003C3614;

    // Layout metrics (dp)
    static final int SIDE_PAD_DP = 52;
    static final int NAV_ROW_H_DP = 55;
    static final int NAV_ITEM_SPACING_DP = 8;
    static final int NAV_CIRCLE_DP = 32;
    static final int DOCK_REST_Y_DP = 266;
    static final int DOCK_FLOAT_Y_DP = 22;
    static final int NAV_PILL_BOTTOM_DP = DOCK_FLOAT_Y_DP - 11 + 3 + NAV_ROW_H_DP;
    static final int DOCK_HEIGHT_DP = 40;
    static final int PINNED_W_DP = 72;
    static final int PINNED_H_DP = 40;
    static final int PINNED_GAP_DP = 4;
    static final int PINNED_COUNT = 6;
    static final int GRID_COLS = 5;
    static final int GRID_GAP_DP = 4;
    static final float PINNED_RADIUS_DP = 0.5f;
    static final float CARD_RADIUS_DP = 2.0f;
    static final float BEVEL_OUTER_RADIUS_DP = 4.0f;
    static final int HERO_DOTS_Y_DP = 218;
    static final int PROFILE_AVATAR_DP = 104;
    static final int PROFILE_PLATE_DP = 124;
    static final int PROFILE_TILE_W_DP = 126;
    static final int PROFILE_TILE_H_DP = 173;
    static final int PROFILE_ACTIVE_DOT_DP = 8;
    static final int SETTINGS_CARD_H_DP = 133;
    static final int INPUTS_CARD_H_DP = 91;
    static final int SETTINGS_ICON_DP = 48;
    static final int SETTINGS_ICON_TEXT_GAP_DP = 10;
    static final float REORDER_DOT_DP = 12f;
    static final float REORDER_DOT_OFFSET_DP = 9f;

    // Timings & motion curves
    static final long FOCUS_UP_MS = 250L;
    static final long FOCUS_DOWN_MS = 85L;
    static final PathInterpolator EASE = new PathInterpolator(0.04f, 0.89f, 0.18f, 0.99f);
    static final PathInterpolator DECELERATE_1 = new PathInterpolator(0f, 0.6f, 0.4f, 1f);
    static final PathInterpolator EASE_ACCEL_DECEL = new PathInterpolator(0.42f, 0f, 0.06f, 0.99f);
    static final PathInterpolator AUTO_EXPAND_EASE = new PathInterpolator(0.33f, 0f, 0.33f, 1f);

    final float d;
    final Typeface fontBold;
    final Typeface fontMedium;
    final Typeface fontRegular;
    final BitmapShader noiseShader;

    HomeTheme(Context context) {
        this.d = context.getResources().getDisplayMetrics().density;
        this.fontRegular = UiFont.get(context, R.string.font_regular);
        this.fontMedium = UiFont.get(context, R.string.font_medium);
        Typeface bold;
        try {
            bold = context.getResources().getFont(R.font.elvansans_bold_font);
        } catch (Exception e) {
            bold = Typeface.create(fontMedium, Typeface.BOLD);
        }
        this.fontBold = bold;
        this.noiseShader = createDitherNoiseShader();
    }

    int dp(float value) {
        return Math.round(value * d);
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    static GradientDrawable makeRadialGlow(int color, float radius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        gd.setGradientRadius(radius);
        gd.setColors(new int[]{color, color & 0x00FFFFFF});
        return gd;
    }

    static int darken(int color, float factor) {
        return Color.rgb(
                Math.min(255, Math.round(Color.red(color) * factor)),
                Math.min(255, Math.round(Color.green(color) * factor)),
                Math.min(255, Math.round(Color.blue(color) * factor)));
    }

    static String shortLabel(String name) {
        if (name == null) return "";
        String t = name.trim();
        if (t.length() <= 12) return t;
        int sp = t.indexOf(' ');
        return sp > 0 ? t.substring(0, sp) : t;
    }

    static int brandColor(String pkg, int rawAmbient) {
        if (pkg != null) {
            if (pkg.contains("youtube")) return 0xFFB00D1E;
            if (pkg.contains("netflix")) return 0xFF9E0B1A;
            if (pkg.contains("amazonvideo")) return 0xFF0066B8;
            if (pkg.contains("hotstar")) return 0xFF7B1FA2;
            if (pkg.contains("netmirror")) return 0xFF991B1B;
            if (pkg.contains("onizhal") || pkg.contains("camerinha")) return 0xFF334155;
            if (pkg.contains("vending")) return 0xFF0D7A6E;
            if (pkg.contains("sendfilestotv")) return 0xFF0E7490;
            if (pkg.contains("tamiltv")) return 0xFF991B1B;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(rawAmbient, hsv);
        hsv[1] = Math.max(0.45f, Math.min(0.82f, hsv[1]));
        hsv[2] = Math.max(0.42f, Math.min(0.68f, hsv[2]));
        return Color.HSVToColor(hsv);
    }

    private static BitmapShader createDitherNoiseShader() {
        int s = 64;
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Random rnd = new Random(42);
        int[] px = new int[s * s];
        for (int i = 0; i < px.length; i++) {
            int g = 128 + (rnd.nextInt(40) - 20);
            px[i] = Color.argb(6, g, g, g);
        }
        bmp.setPixels(px, 0, s, 0, 0, s, s);
        return new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    /** Full-screen dithered cinema hero panel ending cleanly flush at fadeEndY (the navbar spotlight seam). */
    static final class SeamlessHeroDrawable extends Drawable {
        private final int brand;
        private final int bg;
        private final float fadeEndY;
        private final Paint paint = new Paint(Paint.DITHER_FLAG);
        private final Paint fadePaint = new Paint(Paint.DITHER_FLAG);
        private final Paint panelPaint = new Paint();
        private final Paint grainPaint = new Paint();
        private Shader radial;
        private Shader bottomFade;

        SeamlessHeroDrawable(int brand, int bg, float fadeEndY, BitmapShader grain) {
            this.brand = brand & 0x00FFFFFF;
            this.bg = bg;
            this.fadeEndY = fadeEndY;
            panelPaint.setColor(0xFF1A1B1E);
            grainPaint.setShader(grain);
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            radial = new RadialGradient(
                    w * 0.72f, fadeEndY * 0.35f, w * 0.75f,
                    new int[]{(0x94 << 24) | brand, (0x4D << 24) | brand, (0x00 << 24) | brand},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP);
            // Keep the hero backdrop visibly alive all the way down to fadeEndY so it meets
            // the navbar overhead spotlight glow with ZERO dead black gap (matching Fire TV).
            bottomFade = new LinearGradient(
                    0, fadeEndY * 0.62f, 0, fadeEndY,
                    new int[]{
                            bg & 0x00FFFFFF,
                            (0x14 << 24) | (bg & 0x00FFFFFF),
                            (0x33 << 24) | (bg & 0x00FFFFFF)},
                    new float[]{0f, 0.60f, 1f},
                    Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.drawColor(bg);
            canvas.drawRect(b.left, b.top, b.right, fadeEndY, panelPaint);
            if (radial != null) {
                paint.setShader(radial);
                canvas.drawRect(b.left, b.top, b.right, fadeEndY, paint);
            }
            if (bottomFade != null) {
                fadePaint.setShader(bottomFade);
                canvas.drawRect(b.left, b.top, b.right, fadeEndY, fadePaint);
            }
            canvas.drawRect(b.left, b.top, b.right, fadeEndY, grainPaint);
        }

        @Override public void setAlpha(int alpha) {
            panelPaint.setAlpha(alpha);
            paint.setAlpha(alpha);
            fadePaint.setAlpha(alpha);
            grainPaint.setAlpha(alpha);
        }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Exact seam-anchored overhead spotlight: 168x55dp, RadialGradient(84dp, 0dp, 50dp), CLAMP. */
    static final class OverheadGlowDrawable extends Drawable {
        private final float d;
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final RectF box = new RectF();

        OverheadGlowDrawable(float d) {
            this.d = d;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            box.set(b);
            if (b.width() <= 0 || b.height() <= 0) return;
            glow.setShader(new RadialGradient(
                    b.exactCenterX(), b.top, 50f * d,
                    new int[]{SPOTLIGHT_CENTER, 0x26FFFFFF, SPOTLIGHT_EDGE},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRect(box, glow);
        }

        @Override public void setAlpha(int alpha) { glow.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { glow.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Elliptical radial spotlight behind focused grid cards (320x165dp). */
    static final class EllipticalSpotlightDrawable extends Drawable {
        private final int centerColor;
        private final int edgeColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private float rx, ry, cx, cy;

        EllipticalSpotlightDrawable(int centerColor, int edgeColor) {
            this.centerColor = centerColor;
            this.edgeColor = edgeColor;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            if (b.width() <= 0 || b.height() <= 0) return;
            cx = b.exactCenterX();
            cy = b.exactCenterY();
            rx = b.width() * 0.5f;
            ry = b.height() * 0.5f;
            paint.setShader(new RadialGradient(
                    cx, cy, rx,
                    new int[]{centerColor, edgeColor},
                    null,
                    Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            if (rx <= 0 || ry <= 0) return;
            int sc = canvas.save();
            canvas.scale(1f, ry / rx, cx, cy);
            canvas.drawCircle(cx, cy, rx, paint);
            canvas.restoreToCount(sc);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Brushed metallic bevel frame cached once into a Bitmap per card size. */
    static final class BevelFrameDrawable extends Drawable {
        private final float radius;
        private final float stroke;
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Bitmap cache;
        private int cw, ch;

        BevelFrameDrawable(float radius, float stroke) {
            this.radius = radius;
            this.stroke = stroke;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (cache != null && cw == w && ch == h) return;
            if (cache != null) cache.recycle();
            cw = w;
            ch = h;
            cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(cache);

            Paint sh1 = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh1.setStyle(Paint.Style.STROKE);
            sh1.setColor(0x2A000000);
            sh1.setStrokeWidth(stroke * 1.45f);
            Paint sh2 = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh2.setStyle(Paint.Style.STROKE);
            sh2.setColor(0x18000000);
            sh2.setStrokeWidth(stroke * 2.1f);
            Paint sh3 = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh3.setStyle(Paint.Style.STROKE);
            sh3.setColor(0x0B000000);
            sh3.setStrokeWidth(stroke * 2.8f);
            Paint bevel = new Paint(Paint.ANTI_ALIAS_FLAG);
            bevel.setStyle(Paint.Style.STROKE);
            bevel.setStrokeWidth(stroke);

            float half = stroke * 0.5f;
            float dy = stroke * 0.35f;
            RectF bevelR = new RectF(half, half, w - half, h - half);
            RectF r1 = new RectF(half, half + dy, w - half, h - half + dy);
            RectF r2 = new RectF(half, half + dy * 1.6f, w - half, h - half + dy * 1.6f);
            RectF r3 = new RectF(half, half + dy * 2.2f, w - half, h - half + dy * 2.2f);
            Path innerCut = new Path();
            innerCut.addRoundRect(
                    stroke * 0.9f, stroke * 0.9f,
                    w - stroke * 0.9f, h - stroke * 0.9f,
                    Math.max(1f, radius - stroke * 0.7f), Math.max(1f, radius - stroke * 0.7f),
                    Path.Direction.CW);
            bevel.setShader(new SweepGradient(
                    w * 0.5f, h * 0.5f,
                    new int[]{
                            BORDER_END, BORDER_START, 0xFFE3D5BE, BORDER_START,
                            BORDER_END, BORDER_START, 0xFFEBDDC7, 0xFF8A8378, BORDER_END
                    },
                    new float[]{0f, 0.12f, 0.26f, 0.40f, 0.50f, 0.62f, 0.78f, 0.89f, 1f}));

            int sc = c.save();
            c.clipOutPath(innerCut);
            c.drawRoundRect(r3, radius + stroke * 0.5f, radius + stroke * 0.5f, sh3);
            c.drawRoundRect(r2, radius + stroke * 0.35f, radius + stroke * 0.35f, sh2);
            c.drawRoundRect(r1, radius + stroke * 0.2f, radius + stroke * 0.2f, sh1);
            c.restoreToCount(sc);
            c.drawRoundRect(bevelR, radius, radius, bevel);
        }

        @Override
        public void draw(Canvas canvas) {
            if (cache != null) canvas.drawBitmap(cache, getBounds().left, getBounds().top, bmpPaint);
        }

        @Override public void setAlpha(int alpha) { bmpPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bmpPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
