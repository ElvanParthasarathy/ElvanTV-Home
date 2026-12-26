package com.iyal.tv.launcher;

import android.animation.ValueAnimator;
import android.view.Choreographer;
import android.view.KeyEvent;

/**
 * Shared scroll motion controller modeled on Amazon's decompiled Fire TV
 * {@code GridScrollModifierNode}, {@code DPadDebounceModifierNode}, and {@code JarvisEasing}:
 *  - Single tap (repeatCount == 0): smooth 400ms curve (0.33, 0, 0.33, 1.0)
 *  - Long jump (> 600dp): 550ms glide using HomeTheme.EASE (0.04, 0.89, 0.18, 0.99)
 *  - Continuous hold (repeatCount > 0): single persistent Choreographer frame loop
 *    at Fire TV's Jarvis velocity (37px/frame horizontal, 32px/frame vertical on 1080p),
 *    updating targetOffset in place without cancelling or restarting mid-glide.
 *  - Distance-based key throttle: consumes extra arrow presses along the scroll axis
 *    when the scroll lags beyond 150dp/75dp (held) or 225dp/112.5dp (tap).
 */
final class HomeScrollEngine {
    interface Sink {
        int getOffset();
        void setOffset(int offset);
    }

    private static final long SINGLE_TAP_DURATION_MS = 400L;
    private static final long LONG_JUMP_DURATION_MS = 550L;
    private static final float HORIZ_PX_PER_FRAME_1080 = 37f;
    private static final float VERT_PX_PER_FRAME_1080 = 32f;
    private static final float HORIZ_THROTTLE_DP = 150f;
    private static final float VERT_THROTTLE_DP = 75f;
    private static final float LONG_JUMP_DP = 600f;

    private final HomeTheme theme;
    private final boolean isVertical;
    private final Sink sink;
    private final Choreographer choreographer = Choreographer.getInstance();

    private ValueAnimator tapAnim;
    private boolean continuousMode = false;
    private boolean loopRunning = false;
    private float currentOffsetF = 0f;
    private int targetOffset = 0;
    private long lastFrameNs = 0L;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!loopRunning) return;
            float dtFrames;
            if (lastFrameNs == 0L) {
                dtFrames = 1f;
            } else {
                float dtMs = (frameTimeNanos - lastFrameNs) / 1_000_000f;
                // Clamp frame delta to avoid jumps after GC or brief stall.
                dtFrames = Math.max(0.25f, Math.min(3f, dtMs / 16.667f));
            }
            lastFrameNs = frameTimeNanos;

            float remaining = targetOffset - currentOffsetF;
            if (Math.abs(remaining) <= 0.6f) {
                currentOffsetF = targetOffset;
                sink.setOffset(targetOffset);
                stopLoop();
                return;
            }

            float speed = (isVertical ? VERT_PX_PER_FRAME_1080 : HORIZ_PX_PER_FRAME_1080)
                    * (theme.d / 2f) * dtFrames;
            float step;
            float softZone = speed * 2.5f;
            if (Math.abs(remaining) < softZone) {
                // Smooth deceleration as the continuous glide settles onto the final card.
                step = remaining * Math.min(1f, 0.36f * dtFrames);
                if (Math.abs(step) < 0.75f) step = Math.copySign(Math.min(Math.abs(remaining), 0.75f), remaining);
            } else {
                step = Math.copySign(speed, remaining);
            }
            currentOffsetF += step;
            sink.setOffset(Math.round(currentOffsetF));
            choreographer.postFrameCallback(this);
        }
    };

    HomeScrollEngine(HomeTheme theme, boolean isVertical, Sink sink) {
        this.theme = theme;
        this.isVertical = isVertical;
        this.sink = sink;
    }

    int target() {
        return targetOffset;
    }

    void setContinuous(boolean continuous) {
        this.continuousMode = continuous;
    }

    /**
     * Mirrors Fire TV GridScrollModifierNode.onKeyEvent-ZmokQxo:
     * returns true when an arrow key should be consumed so fast repeats cannot
     * queue far ahead of the visible scroll position.
     */
    boolean shouldConsumeKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        int code = event.getKeyCode();
        int dir = 0;
        if (isVertical) {
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) dir = 1;
            else if (code == KeyEvent.KEYCODE_DPAD_UP) dir = -1;
        } else {
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) dir = 1;
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT) dir = -1;
        }
        if (dir == 0) return false;

        boolean held = event.getRepeatCount() > 0;
        this.continuousMode = held;

        float baseDp = isVertical ? VERT_THROTTLE_DP : HORIZ_THROTTLE_DP;
        float mult = held ? 1.0f : 1.5f;
        float thresholdPx = baseDp * mult * theme.d;
        int cur = sink.getOffset();
        int dist = targetOffset - cur;
        return dir * dist > thresholdPx;
    }

    void scrollTo(int target, boolean animate) {
        this.targetOffset = target;
        int cur = sink.getOffset();
        if (!animate || Math.abs(target - cur) < 2) {
            snapTo(target);
            return;
        }
        if (continuousMode) {
            cancelTapAnim();
            if (!loopRunning) {
                currentOffsetF = cur;
                lastFrameNs = 0L;
                loopRunning = true;
                choreographer.postFrameCallback(frameCallback);
            }
            return;
        }
        stopLoop();
        cancelTapAnim();
        boolean longJump = Math.abs(target - cur) > theme.dp(LONG_JUMP_DP);
        tapAnim = ValueAnimator.ofInt(cur, target);
        tapAnim.setDuration(longJump ? LONG_JUMP_DURATION_MS : SINGLE_TAP_DURATION_MS);
        tapAnim.setInterpolator(longJump ? HomeTheme.EASE : HomeTheme.AUTO_EXPAND_EASE);
        tapAnim.addUpdateListener(a -> {
            int val = (int) a.getAnimatedValue();
            currentOffsetF = val;
            sink.setOffset(val);
        });
        tapAnim.start();
    }

    void snapTo(int target) {
        cancel();
        this.targetOffset = target;
        this.currentOffsetF = target;
        sink.setOffset(target);
    }

    void cancel() {
        cancelTapAnim();
        stopLoop();
    }

    private void cancelTapAnim() {
        if (tapAnim != null) {
            tapAnim.cancel();
            tapAnim = null;
        }
    }

    private void stopLoop() {
        if (loopRunning) {
            loopRunning = false;
            lastFrameNs = 0L;
            choreographer.removeFrameCallback(frameCallback);
        }
    }
}
