package com.iyal.tv.launcher;

import android.view.Choreographer;

/**
 * Critically-damped Choreographer spring driver (~320ms smooth glide, instant reversal, zero bounce).
 */
final class HomeSpring {
    interface Listener {
        void onUpdate(float progress);
        void onSettled(float target);
    }

    // Critically damped (~480ms silky Fire TV-style glide, zero bounce, instant reversal).
    private static final float STIFFNESS = 200f;
    private static final float DAMPING = 28.3f;

    private final Listener listener;
    private float value = 0f;
    private float velocity = 0f;
    private float target = 0f;
    private long lastFrameNs = 0L;
    private boolean running = false;

    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (lastFrameNs == 0L) lastFrameNs = frameTimeNanos;
            float dt = Math.min(0.050f, (frameTimeNanos - lastFrameNs) / 1_000_000_000f);
            lastFrameNs = frameTimeNanos;

            float force = -STIFFNESS * (value - target) - DAMPING * velocity;
            velocity += force * dt;
            value += velocity * dt;

            if (Math.abs(value - target) < 0.0025f && Math.abs(velocity) < 0.012f) {
                value = target;
                velocity = 0f;
                running = false;
                lastFrameNs = 0L;
                listener.onUpdate(value);
                listener.onSettled(target);
                return;
            }
            listener.onUpdate(value);
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    HomeSpring(Listener listener) {
        this.listener = listener;
    }

    float target() {
        return target;
    }

    void cancel() {
        running = false;
        velocity = 0f;
        lastFrameNs = 0L;
        Choreographer.getInstance().removeFrameCallback(tick);
    }

    void snapTo(float v) {
        cancel();
        value = target = v;
        listener.onUpdate(v);
    }

    void animateTo(float nextTarget) {
        this.target = nextTarget;
        if (!running) {
            running = true;
            lastFrameNs = 0L;
            Choreographer.getInstance().postFrameCallback(tick);
        }
    }
}
