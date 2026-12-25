package com.gathin.tvhome;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Auto-hiding directional overflow indicator for the horizontally scrollable Dock:
 * <ul>
 *   <li>Completely hidden at rest so the Liquid Glass Dock stays clean and uncluttered.</li>
 *   <li>Appears smoothly on every horizontal move inside the Dock (D-pad Left/Right or mouse wheel)
 *       and fades out smoothly once horizontal movement stops or focus leaves the Dock.</li>
 *   <li>Shows ONLY the single crisp glass chevron ({@code ‹} or {@code ›}) matching the active
 *       travel direction when more apps exist in that direction (zero background white shadow).</li>
 *   <li>Draws a sleek bottom-rim liquid scrollbar tinted dynamically with the focused app's vivid
 *       accent color, illuminating its leading edge in the travel direction on every step.</li>
 * </ul>
 */
final class DockOverflowIndicatorView extends View {

    interface ChevronClickListener {
        /** Called when the user clicks a side chevron with a mouse ({@code -1} left, {@code +1} right). */
        void onChevronClick(int direction);
    }

    private static final long IDLE_HIDE_DELAY_MS = 900L;
    private static final long SHOW_MS = 150L;
    private static final long HIDE_MS = 320L;
    private static final ArgbEvaluator COLOR_EVAL = new ArgbEvaluator();

    private final float density;
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF workRect = new RectF();
    private final RectF leftHitRect = new RectF();
    private final RectF rightHitRect = new RectF();
    private final Path chevronPath = new Path();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private float cardTopPx;
    private float cardBottomPx;
    private float dockLeftPx;
    private float dockRightPx;
    private float barCenterYPx;

    private float scrollFraction;
    private float visibleRatio = 1f;
    private float leftOverflowAlpha;
    private float rightOverflowAlpha;
    /** Overall auto-hide visibility [0..1] (0 at rest, 1 while moving horizontally in the Dock). */
    private float visibilityAlpha;
    /** Per-step pulse energy [0..1] triggered on every Left/Right press or scroll tick. */
    private float pulseEnergy;
    /** Active travel direction: -1 = moving left, +1 = moving right, 0 = none. */
    private int activeDirection;
    private int currentAccentColor = 0xFF38BDF8;
    private int targetAccentColor = 0xFF38BDF8;
    private boolean rtl;
    private boolean reducedMotion;
    @Nullable
    private LinearGradient cachedThumbGrad;
    private float cachedGradLeft = Float.NaN;
    private float cachedGradRight = Float.NaN;
    private int cachedGradLCol;
    private int cachedGradMCol;
    private int cachedGradRCol;

    @Nullable
    private ChevronClickListener chevronClickListener;
    @Nullable
    private ValueAnimator visAnim;
    @Nullable
    private ValueAnimator pulseAnim;
    @Nullable
    private ValueAnimator colorAnim;

    private final Runnable hideAfterIdle = () -> animateVisibility(0f, HIDE_MS);

    DockOverflowIndicatorView(Context ctx) {
        super(ctx);
        this.density = ctx.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeWidth(Math.max(1.8f, 2.2f * density));
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setRtl(boolean rtl) {
        this.rtl = rtl;
    }

    void setReducedMotion(boolean reduced) {
        this.reducedMotion = reduced;
    }

    void setChevronClickListener(@Nullable ChevronClickListener listener) {
        this.chevronClickListener = listener;
    }

    /** Smoothly transitions the indicator's accent color to match the newly focused Dock app. */
    void setAccentColor(int color) {
        int rgb = color & 0x00FFFFFF;
        int next = rgb == 0 ? 0xFF38BDF8 : (0xFF000000 | rgb);
        if (next == targetAccentColor) return;
        targetAccentColor = next;
        if (colorAnim != null) colorAnim.cancel();
        if (visibilityAlpha <= 0.01f || reducedMotion) {
            currentAccentColor = next;
            if (visibilityAlpha > 0.01f) invalidate();
            return;
        }
        int start = currentAccentColor;
        colorAnim = ValueAnimator.ofObject(COLOR_EVAL, start, next);
        colorAnim.setDuration(220L);
        colorAnim.setInterpolator(Motion.easeOutExpo());
        colorAnim.addUpdateListener(va -> {
            currentAccentColor = (int) va.getAnimatedValue();
            invalidate();
        });
        colorAnim.start();
    }

    /** Configures exact card-band and bottom-rim anchor coordinates so indicators never collide with tile names. */
    void setGeometry(float dockLeftPx, float dockRightPx, float cardTopPx, float cardBottomPx, float barCenterYPx) {
        boolean changed = Math.abs(this.dockLeftPx - dockLeftPx) > 0.5f
                || Math.abs(this.dockRightPx - dockRightPx) > 0.5f
                || Math.abs(this.cardTopPx - cardTopPx) > 0.5f
                || Math.abs(this.cardBottomPx - cardBottomPx) > 0.5f
                || Math.abs(this.barCenterYPx - barCenterYPx) > 0.5f;
        this.dockLeftPx = dockLeftPx;
        this.dockRightPx = dockRightPx;
        this.cardTopPx = cardTopPx;
        this.cardBottomPx = cardBottomPx;
        this.barCenterYPx = barCenterYPx;
        if (changed && visibilityAlpha > 0.01f) invalidate();
    }

    /**
     * Called on every horizontal navigation step inside the Dock ({@code dir = -1} left, {@code +1} right)
     * so BOTH the single directional chevron and the color-reactive bottom bar respond to every single press.
     */
    void onHorizontalMove(int dir, int accentColor) {
        if (dir == 0) return;
        activeDirection = dir > 0 ? 1 : -1;
        if (accentColor != 0) setAccentColor(accentColor);
        wakeAndPulse();
    }

    /** Updates scroll state from the horizontal Dock RecyclerView (passive updates keep indicator hidden when idle). */
    void updateScroll(int offsetPx, int rangePx, int extentPx, int dx) {
        int maxScroll = Math.max(0, rangePx - extentPx);
        float nextFrac = computeScrollFraction(offsetPx, rangePx, extentPx);
        float nextVis = computeVisibleRatio(rangePx, extentPx);
        float[] edges = computeEdgeAlphas(offsetPx, maxScroll, 24f * density);
        boolean activeMove = Math.abs(dx) > 0;
        if (activeMove) {
            int visualDir = dx > 0 ? 1 : -1;
            activeDirection = rtl ? -visualDir : visualDir;
            wakeAndPulse();
        }
        boolean changed = activeMove
                || Math.abs(scrollFraction - nextFrac) > 0.002f
                || Math.abs(visibleRatio - nextVis) > 0.002f
                || Math.abs(leftOverflowAlpha - edges[0]) > 0.01f
                || Math.abs(rightOverflowAlpha - edges[1]) > 0.01f;
        scrollFraction = nextFrac;
        visibleRatio = nextVis;
        leftOverflowAlpha = edges[0];
        rightOverflowAlpha = edges[1];
        if (changed && visibilityAlpha > 0.005f) invalidate();
    }

    /** Fades out immediately when focus leaves the Dock (e.g. moving to Row 1 or Top Bar). */
    void hideSmoothly() {
        handler.removeCallbacks(hideAfterIdle);
        animateVisibility(0f, 220L);
    }

    private void wakeAndPulse() {
        handler.removeCallbacks(hideAfterIdle);
        handler.postDelayed(hideAfterIdle, IDLE_HIDE_DELAY_MS);
        animateVisibility(1f, reducedMotion ? 0L : SHOW_MS);
        if (pulseAnim != null) pulseAnim.cancel();
        if (reducedMotion) {
            pulseEnergy = 0f;
            invalidate();
            return;
        }
        pulseEnergy = 1f;
        pulseAnim = ValueAnimator.ofFloat(1f, 0f);
        pulseAnim.setDuration(280L);
        pulseAnim.setInterpolator(Motion.easeOutExpo());
        pulseAnim.addUpdateListener(va -> {
            pulseEnergy = (float) va.getAnimatedValue();
            invalidate();
        });
        pulseAnim.start();
        invalidate();
    }

    private void animateVisibility(float target, long durationMs) {
        if (visAnim != null) visAnim.cancel();
        if (reducedMotion || durationMs <= 0L || Math.abs(visibilityAlpha - target) < 0.01f) {
            visibilityAlpha = target;
            if (target == 0f) activeDirection = 0;
            invalidate();
            return;
        }
        float start = visibilityAlpha;
        visAnim = ValueAnimator.ofFloat(start, target);
        visAnim.setDuration(durationMs);
        visAnim.setInterpolator(target > start ? Motion.easeOutExpo() : Motion.smoothDecel());
        visAnim.addUpdateListener(va -> {
            visibilityAlpha = (float) va.getAnimatedValue();
            if (visibilityAlpha <= 0.005f && target == 0f) {
                visibilityAlpha = 0f;
                activeDirection = 0;
            }
            invalidate();
        });
        visAnim.start();
    }

    // ---- Pure testable geometry math ------------------------------------------------------------

    static float computeScrollFraction(int offsetPx, int rangePx, int extentPx) {
        int maxScroll = Math.max(0, rangePx - extentPx);
        if (maxScroll <= 0) return 0f;
        return Math.max(0f, Math.min(1f, offsetPx / (float) maxScroll));
    }

    static float computeVisibleRatio(int rangePx, int extentPx) {
        if (rangePx <= 0 || extentPx <= 0) return 1f;
        return Math.max(0.14f, Math.min(1f, extentPx / (float) rangePx));
    }

    /** Returns {@code {leftAlpha, rightAlpha}} each smoothly ramping {@code 0..1} across {@code fadePx}. */
    static float[] computeEdgeAlphas(int offsetPx, int maxScrollPx, float fadePx) {
        if (maxScrollPx <= 1) return new float[]{0f, 0f};
        float fade = Math.max(1f, fadePx);
        float left = Math.max(0f, Math.min(1f, offsetPx / fade));
        float right = Math.max(0f, Math.min(1f, (maxScrollPx - offsetPx) / fade));
        return new float[]{left, right};
    }

    /** Computes {@code {thumbLeft, thumbRight}} inside {@code [trackLeft, trackRight]}. */
    static float[] computeThumbBounds(float trackLeft, float trackRight, float visibleRatio,
                                      float scrollFraction, float minThumbPx) {
        float trackW = Math.max(1f, trackRight - trackLeft);
        float thumbW = Math.max(Math.min(minThumbPx, trackW), Math.min(trackW, trackW * visibleRatio));
        float travel = Math.max(0f, trackW - thumbW);
        float left = trackLeft + travel * Math.max(0f, Math.min(1f, scrollFraction));
        return new float[]{left, left + thumbW};
    }

    /** Returns true when the chevron on {@code isLeft} should be drawn for {@code activeDirection}. */
    static boolean shouldShowSingleChevron(boolean isLeft, int activeDirection, float sideOverflowAlpha) {
        if (sideOverflowAlpha <= 0.01f) return false;
        return isLeft ? activeDirection < 0 : activeDirection > 0;
    }

    // ---- Mouse click on active side chevron -----------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (chevronClickListener == null || visibilityAlpha < 0.08f) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();
        boolean inLeft = !leftHitRect.isEmpty() && leftHitRect.contains(x, y);
        boolean inRight = !rightHitRect.isEmpty() && rightHitRect.contains(x, y);
        if (!inLeft && !inRight) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            int dir = inLeft ? -1 : 1;
            chevronClickListener.onChevronClick(dir);
            onHorizontalMove(dir, 0);
        }
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(hideAfterIdle);
        if (visAnim != null) { visAnim.cancel(); visAnim = null; }
        if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
        if (colorAnim != null) { colorAnim.cancel(); colorAnim = null; }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (visibilityAlpha <= 0.005f || visibleRatio >= 0.995f) {
            leftHitRect.setEmpty();
            rightHitRect.setEmpty();
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float dLeft = dockRightPx > dockLeftPx ? dockLeftPx : 0f;
        float dRight = dockRightPx > dockLeftPx ? dockRightPx : w;
        float cTop = cardBottomPx > cardTopPx ? cardTopPx : 0f;
        float cBot = cardBottomPx > cardTopPx ? cardBottomPx : (h - 14f * density);
        float cMidY = (cTop + cBot) * 0.5f;
        boolean lightGlass = ExpressiveGlass.isLightGlass();
        int accentRgb = currentAccentColor & 0x00FFFFFF;

        // 1. Single directional chevron ONLY in the current travel direction (when more apps exist there, zero white shadow).
        float visLeftAlpha = rtl ? rightOverflowAlpha : leftOverflowAlpha;
        float visRightAlpha = rtl ? leftOverflowAlpha : rightOverflowAlpha;
        if (shouldShowSingleChevron(true, activeDirection, visLeftAlpha)) {
            drawSideChevron(canvas, true, dLeft, cMidY, visLeftAlpha * visibilityAlpha, pulseEnergy, lightGlass, accentRgb);
        } else {
            leftHitRect.setEmpty();
        }
        if (shouldShowSingleChevron(false, activeDirection, visRightAlpha)) {
            drawSideChevron(canvas, false, dRight, cMidY, visRightAlpha * visibilityAlpha, pulseEnergy, lightGlass, accentRgb);
        } else {
            rightHitRect.setEmpty();
        }

        // 2. Bottom-rim sleek color-reactive liquid scrollbar (auto-hidden when idle, clear of tile names & Row 1).
        float dockW = Math.max(1f, dRight - dLeft);
        float trackW = Math.min(276f * density, Math.max(110f * density, dockW * 0.34f));
        float trackH = (3.4f + 1.1f * pulseEnergy) * density;
        float trackLeft = (dLeft + dRight - trackW) * 0.5f;
        float trackRight = trackLeft + trackW;
        float barY = barCenterYPx > 0f ? barCenterYPx : (h - 4f * density);
        float trackTop = barY - trackH * 0.5f;
        float trackBot = barY + trackH * 0.5f;
        float trackR = trackH * 0.5f;

        int trackA = Math.round((lightGlass ? 46f : 44f) * visibilityAlpha);
        trackPaint.setColor((trackA << 24) | (lightGlass ? 0x0F172A : 0xFFFFFF));
        workRect.set(trackLeft, trackTop, trackRight, trackBot);
        canvas.drawRoundRect(workRect, trackR, trackR, trackPaint);

        float visualFraction = rtl ? (1f - scrollFraction) : scrollFraction;
        float[] thumb = computeThumbBounds(trackLeft, trackRight, visibleRatio, visualFraction, 28f * density);
        float tLeft = thumb[0];
        float tRight = thumb[1];

        // Soft accent glow halo under the thumb reacting to the active app's color on every move.
        int haloA = Math.round((46f + 62f * pulseEnergy) * visibilityAlpha);
        thumbGlowPaint.setColor((haloA << 24) | accentRgb);
        float haloPad = (1.6f + 1.6f * pulseEnergy) * density;
        workRect.set(tLeft - haloPad, trackTop - haloPad, tRight + haloPad, trackBot + haloPad);
        canvas.drawRoundRect(workRect, trackR + haloPad, trackR + haloPad, thumbGlowPaint);

        // Luminous directional gradient thumb: bright leading tip + vivid active app color across the body.
        int leadA = Math.round(248f * visibilityAlpha);
        int midA = Math.round((210f + 35f * pulseEnergy) * visibilityAlpha);
        int trailA = Math.round((155f + 50f * pulseEnergy) * visibilityAlpha);
        int leadCol = (leadA << 24) | (lightGlass ? accentRgb : blendWithWhite(accentRgb, 0.58f));
        int midCol = (midA << 24) | accentRgb;
        int trailCol = (trailA << 24) | (lightGlass ? 0x0F172A : blendWithWhite(accentRgb, 0.18f));
        if (activeDirection != 0) {
            int leftCol = activeDirection < 0 ? leadCol : trailCol;
            int rightCol = activeDirection > 0 ? leadCol : trailCol;
            if (cachedThumbGrad == null
                    || Math.abs(cachedGradLeft - tLeft) > 0.5f
                    || Math.abs(cachedGradRight - tRight) > 0.5f
                    || cachedGradLCol != leftCol
                    || cachedGradMCol != midCol
                    || cachedGradRCol != rightCol) {
                cachedThumbGrad = new LinearGradient(tLeft, 0f, tRight, 0f,
                        new int[]{leftCol, midCol, rightCol},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                cachedGradLeft = tLeft;
                cachedGradRight = tRight;
                cachedGradLCol = leftCol;
                cachedGradMCol = midCol;
                cachedGradRCol = rightCol;
            }
            thumbPaint.setShader(cachedThumbGrad);
        } else {
            thumbPaint.setShader(null);
            thumbPaint.setColor(midCol);
        }
        workRect.set(tLeft, trackTop, tRight, trackBot);
        canvas.drawRoundRect(workRect, trackR, trackR, thumbPaint);
        thumbPaint.setShader(null);
    }

    private static int blendWithWhite(int rgb, float whiteFraction) {
        float keep = 1f - whiteFraction;
        int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * keep + 255f * whiteFraction));
        int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * keep + 255f * whiteFraction));
        int b = Math.min(255, Math.round((rgb & 0xFF) * keep + 255f * whiteFraction));
        return (r << 16) | (g << 8) | b;
    }

    private void drawSideChevron(Canvas canvas, boolean left, float edgeX, float midY,
                                 float alpha, float pulse, boolean lightGlass, int accentRgb) {
        // Whisper-subtle bare vector chevron etched directly onto the Liquid Glass rim (no box, no shadow).
        float nudge = (left ? -1f : 1f) * 3.5f * density * pulse;
        float cx = (left ? (edgeX + 10f * density) : (edgeX - 10f * density)) + nudge;
        int baseA = lightGlass ? 110 : 108;
        int boostA = lightGlass ? 82 : 98;
        int chevA = Math.round((baseA + boostA * pulse) * alpha);
        int chevRgb = lightGlass ? 0x0F172A : (pulse > 0.15f ? blendWithWhite(accentRgb, 0.72f) : 0xFFFFFF);
        chevronPaint.setColor((chevA << 24) | chevRgb);
        chevronPaint.setStrokeWidth((1.75f + 0.35f * pulse) * density);
        float cw = 4.2f * density;
        float ch = 6.8f * density;
        chevronPath.reset();
        if (left) {
            chevronPath.moveTo(cx + cw * 0.45f, midY - ch);
            chevronPath.lineTo(cx - cw * 0.55f, midY);
            chevronPath.lineTo(cx + cw * 0.45f, midY + ch);
        } else {
            chevronPath.moveTo(cx - cw * 0.45f, midY - ch);
            chevronPath.lineTo(cx + cw * 0.55f, midY);
            chevronPath.lineTo(cx - cw * 0.45f, midY + ch);
        }
        canvas.drawPath(chevronPath, chevronPaint);

        RectF hit = left ? leftHitRect : rightHitRect;
        float hitPad = 16f * density;
        hit.set(cx - hitPad, midY - hitPad, cx + hitPad, midY + hitPad);
    }
}
