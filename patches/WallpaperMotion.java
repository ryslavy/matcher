package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

/**
 * Ambient slow Ken Burns zoom &amp; pan motion controller for static full-bleed wallpapers
 * (Home and Ambient Screensaver).
 *
 * <p>Strictly operates on GPU RenderNode transform properties ({@code scaleX}, {@code scaleY},
 * {@code translationX}, {@code translationY}) — zero bitmap reallocation, zero layout passes,
 * and strictly disabled for video wallpapers (Aerial / Local &amp; USB videos), portrait
 * {@code FIT_CENTER} photos, disabled wallpapers, and Reduced Motion mode.
 *
 * <p>Mathematically edge-safe: horizontal and vertical translation magnitudes are always
 * bounded by {@code PAN_SAFETY_RATIO * maxSafePanPx(dim, scale)} so no black border can ever
 * be exposed at any screen resolution or animation timestamp.
 */
final class WallpaperMotion {

    static final float MIN_SCALE = 1.035f;
    static final float MAX_SCALE = 1.115f;
    static final float PAN_SAFETY_RATIO_X = 0.80f;
    static final float PAN_SAFETY_RATIO_Y = 0.72f;
    static final double ZOOM_PERIOD_MS = 34_000.0;
    static final double PAN_X_PERIOD_MS = 46_000.0;
    static final double PAN_Y_PERIOD_MS = 58_000.0;
    private static final long RAMP_IN_MS = 1_400L;
    private static final long RESET_DURATION_MS = 320L;

    /** Listener notified on every transform update so Liquid Glass shaders stay locked to the moving wallpaper. */
    interface OnTransformListener {
        void onTransform(float scale, float tx, float ty);
    }

    @Nullable
    private View target;
    @Nullable
    private OnTransformListener listener;
    @Nullable
    private ValueAnimator animator;
    @Nullable
    private ValueAnimator resetAnimator;
    private boolean running;
    private float currentScale = 1f;
    private float currentTx;
    private float currentTy;
    private long startUptimeMs;
    private long pausedElapsedMs;
    private long yieldStartedMs;
    private long rampStartUptimeMs;
    private float rampFromScale = 1f;
    private float rampFromTx;
    private float rampFromTy;
    private long minFrameIntervalMs;
    private long lastViewFrameMs;
    @Nullable
    private java.util.function.BooleanSupplier yieldCheck;
    private double phaseSeed;
    private final float[] scratch = new float[3];

    WallpaperMotion() {
        this((SystemClock.uptimeMillis() % 6283L) / 1000.0);
    }

    WallpaperMotion(double initialPhaseSeed) {
        this.phaseSeed = initialPhaseSeed;
    }

    /** Pure-JVM gate: only animate full-bleed static wallpapers when opted in and motion is allowed. */
    static boolean shouldAnimate(boolean prefEnabled, boolean wallpaperEnabled,
                                 boolean liveVideo, boolean reducedMotion, boolean centerCrop) {
        return prefEnabled && wallpaperEnabled && !liveVideo && !reducedMotion && centerCrop;
    }

    /** Exact maximum translation (px) from center before a centered scaled view exposes an edge. */
    static float maxSafePanPx(int dimensionPx, float scale) {
        if (dimensionPx <= 0 || scale <= 1f) return 0f;
        return dimensionPx * (scale - 1f) * 0.5f;
    }

    /**
     * Pure-JVM deterministic transform generator.
     * Writes {@code [scale, translationX, translationY]} into {@code out} (length &ge; 3).
     */
    static void computeTransform(long elapsedMs, int widthPx, int heightPx, double phaseSeed, float[] out) {
        if (out == null || out.length < 3) return;
        if (widthPx <= 0 || heightPx <= 0) {
            out[0] = 1f;
            out[1] = 0f;
            out[2] = 0f;
            return;
        }
        double t = Math.max(0L, elapsedMs);
        double zoomAngle = (2.0 * Math.PI * (t / ZOOM_PERIOD_MS)) + phaseSeed;
        double panXAngle = (2.0 * Math.PI * (t / PAN_X_PERIOD_MS)) + phaseSeed * 1.37 + 0.65;
        double panYAngle = (2.0 * Math.PI * (t / PAN_Y_PERIOD_MS)) + phaseSeed * 0.79 + 1.90;

        // Smooth cosine wave in [0, 1] -> [MIN_SCALE, MAX_SCALE]
        double zoomWave = 0.5 - 0.5 * Math.cos(zoomAngle);
        float scale = (float) (MIN_SCALE + (MAX_SCALE - MIN_SCALE) * zoomWave);

        float maxPanX = maxSafePanPx(widthPx, scale) * PAN_SAFETY_RATIO_X;
        float maxPanY = maxSafePanPx(heightPx, scale) * PAN_SAFETY_RATIO_Y;
        float tx = (float) (Math.sin(panXAngle) * maxPanX);
        float ty = (float) (Math.sin(panYAngle) * maxPanY);

        out[0] = scale;
        out[1] = tx;
        out[2] = ty;
    }

    void attach(@Nullable View view) {
        if (target == view) return;
        stopImmediate();
        target = view;
    }

    void setOnTransformListener(@Nullable OnTransformListener listener) {
        this.listener = listener;
    }

    /** Optional frame interval floor (ms) so background wallpaper drops to calm cadence behind large menus. */
    void setMinFrameIntervalMs(long intervalMs) {
        this.minFrameIntervalMs = Math.max(0L, intervalMs);
    }

    /** Optional gate yielding background wallpaper draws during active D-pad/scroll bursts inside open modals. */
    void setYieldCheck(@Nullable java.util.function.BooleanSupplier check) {
        this.yieldCheck = check;
    }

    float currentScale() { return currentScale; }
    float currentTx() { return currentTx; }
    float currentTy() { return currentTy; }
    long startUptimeMs() { return startUptimeMs; }
    double phaseSeed() { return phaseSeed; }

    boolean isRunning() {
        return running;
    }

    /** Shifts to a gentle fresh phase when a brand-new static photo is chosen while idle. */
    void randomizePhase() {
        phaseSeed = (phaseSeed + 1.6180339887) % (2.0 * Math.PI);
    }

    /** Shifts {@code startUptimeMs} forward by the paused yield interval so motion resumes with zero skip. */
    static long adjustStartForYield(long startUptimeMs, long yieldStartedMs, long nowMs) {
        if (yieldStartedMs <= 0L || nowMs <= yieldStartedMs) return startUptimeMs;
        return startUptimeMs + (nowMs - yieldStartedMs);
    }

    /**
     * Pure-JVM frame clock step: returns {@code -1L} while yielded (capturing {@code yieldStartedMs})
     * and compensates {@code startUptimeMs} &amp; {@code rampStartUptimeMs} on resume so the wallpaper
     * continues from the exact paused sub-pixel without skipping ahead.
     */
    long advanceClockForFrame(long nowMs, boolean yielded) {
        if (yielded) {
            if (yieldStartedMs == 0L) yieldStartedMs = nowMs;
            return -1L;
        }
        if (yieldStartedMs > 0L) {
            long yieldedMs = Math.max(0L, nowMs - yieldStartedMs);
            startUptimeMs = adjustStartForYield(startUptimeMs, yieldStartedMs, nowMs);
            rampStartUptimeMs += yieldedMs;
            yieldStartedMs = 0L;
            lastViewFrameMs = 0L;
        }
        if (minFrameIntervalMs > 0L && lastViewFrameMs != 0L && (nowMs - lastViewFrameMs) < minFrameIntervalMs) {
            return -1L;
        }
        lastViewFrameMs = nowMs;
        return Math.max(0L, nowMs - startUptimeMs);
    }

    /** Package-private test hook for initializing the pure-JVM motion clock without an Android View. */
    void resetClockForTest(long startMs) {
        startUptimeMs = startMs;
        rampStartUptimeMs = startMs;
        pausedElapsedMs = 0L;
        yieldStartedMs = 0L;
        lastViewFrameMs = 0L;
    }

    /** Starts or resumes slow Ken Burns motion on the attached view. */
    void start() {
        View v = target;
        if (v == null) return;
        if (running && animator != null && animator.isRunning()) return;
        cancelResetAnimator();
        long now = SystemClock.uptimeMillis();
        startUptimeMs = now - pausedElapsedMs;
        yieldStartedMs = 0L;
        lastViewFrameMs = 0L;
        rampStartUptimeMs = now;
        rampFromScale = v.getScaleX() > 0f ? v.getScaleX() : 1f;
        rampFromTx = v.getTranslationX();
        rampFromTy = v.getTranslationY();
        running = true;

        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(60_000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> applyCurrentFrame());
        }
        if (!animator.isRunning()) {
            animator.start();
        }
        applyCurrentFrame();
    }

    /** Pauses the ticker while keeping elapsed phase (e.g. when Home goes behind an app). */
    void pause() {
        if (running) {
            long refNow = yieldStartedMs > 0L ? yieldStartedMs : SystemClock.uptimeMillis();
            pausedElapsedMs = Math.max(0L, refNow - startUptimeMs);
            yieldStartedMs = 0L;
            running = false;
        }
        if (animator != null) {
            animator.cancel();
        }
    }

    /** Smoothly stops motion and eases the view back to neutral scale=1, tx=0, ty=0. */
    void stopAndReset() {
        pause();
        pausedElapsedMs = 0L;
        cancelResetAnimator();
        final View v = target;
        if (v == null) return;
        final float fromScale = v.getScaleX() > 0f ? v.getScaleX() : 1f;
        final float fromTx = v.getTranslationX();
        final float fromTy = v.getTranslationY();
        if (Math.abs(fromScale - 1f) < 0.001f
                && Math.abs(fromTx) < 0.5f
                && Math.abs(fromTy) < 0.5f) {
            resetImmediate(v);
            return;
        }
        resetAnimator = ValueAnimator.ofFloat(0f, 1f);
        resetAnimator.setDuration(RESET_DURATION_MS);
        resetAnimator.setInterpolator(Motion.easeOutExpo());
        resetAnimator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            float s = fromScale + (1f - fromScale) * f;
            float nx = fromTx * (1f - f);
            float ny = fromTy * (1f - f);
            v.setScaleX(s);
            v.setScaleY(s);
            v.setTranslationX(nx);
            v.setTranslationY(ny);
            dispatchTransform(s, nx, ny);
        });
        resetAnimator.start();
    }

    /** Immediately halts the animator and resets transform to identity without running an animation. */
    void stopImmediate() {
        running = false;
        pausedElapsedMs = 0L;
        yieldStartedMs = 0L;
        lastViewFrameMs = 0L;
        cancelResetAnimator();
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
        }
        if (target != null) {
            resetImmediate(target);
        }
        dispatchTransform(1f, 0f, 0f);
    }

    private void cancelResetAnimator() {
        if (resetAnimator != null) {
            resetAnimator.cancel();
            resetAnimator.removeAllUpdateListeners();
            resetAnimator = null;
        }
    }

    /** Copies the current GPU transform from {@code src} onto {@code dst} for seamless crossfades. */
    static void copyTransform(@Nullable View src, @Nullable View dst) {
        if (src == null || dst == null) return;
        dst.setPivotX(src.getPivotX());
        dst.setPivotY(src.getPivotY());
        dst.setScaleX(src.getScaleX());
        dst.setScaleY(src.getScaleY());
        dst.setTranslationX(src.getTranslationX());
        dst.setTranslationY(src.getTranslationY());
    }

    private void applyCurrentFrame() {
        View v = target;
        if (!running || v == null) return;
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.uptimeMillis();
        boolean yielded = yieldCheck != null && yieldCheck.getAsBoolean();
        long elapsed = advanceClockForFrame(now, yielded);
        if (elapsed < 0L) {
            return;
        }
        computeTransform(elapsed, w, h, phaseSeed, scratch);

        float ramp = Math.min(1f, Math.max(0f, (now - rampStartUptimeMs) / (float) RAMP_IN_MS));
        // Smooth cubic ease-out ramp from current transform so starting or resuming never snaps
        float blend = 1f - (1f - ramp) * (1f - ramp) * (1f - ramp);
        float scale = rampFromScale + (scratch[0] - rampFromScale) * blend;
        float tx = rampFromTx + (scratch[1] - rampFromTx) * blend;
        float ty = rampFromTy + (scratch[2] - rampFromTy) * blend;

        v.setPivotX(w * 0.5f);
        v.setPivotY(h * 0.5f);
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setTranslationX(tx);
        v.setTranslationY(ty);
        dispatchTransform(scale, tx, ty);
    }

    private void dispatchTransform(float scale, float tx, float ty) {
        currentScale = scale;
        currentTx = tx;
        currentTy = ty;
        OnTransformListener cb = listener;
        if (cb != null) cb.onTransform(scale, tx, ty);
    }

    private static void resetImmediate(View v) {
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
    }
}
