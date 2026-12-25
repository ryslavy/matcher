package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Shared Apple tvOS-inspired motion language and reduced-motion rules.
 * Every interpolator is lazily instantiated once (zero per-event allocations, JVM unit-test safe).
 */
final class Motion {

    /** The longest any reduced-motion animation runs, in milliseconds. */
    static final int REDUCED_MS = 90;
    /** Critically damped (no bounce) and stiff enough that any move, even across the screen, settles in 5 frames. */
    static final float REDUCED_STIFFNESS = 15000f;
    /** The spring stops once it is within this many pixels of its target. */
    static final float REDUCED_MIN_CHANGE = 2f;

    /** User-selectable GPU-accelerated window reveal/dismiss animation styles (mirrored in add-on GlassKit). */
    static final int WINDOW_ANIM_LIQUID_RISE = 0;
    static final int WINDOW_ANIM_DEPTH_ZOOM = 1;
    static final int WINDOW_ANIM_SIDE_SLIDE = 2;
    static final int WINDOW_ANIM_ELASTIC_POP = 3;
    static final int WINDOW_ANIM_SOFT_FADE = 4;
    static final int WINDOW_ANIM_INSTANT_FADE = 5;

    private static volatile int windowAnimStyle = WINDOW_ANIM_LIQUID_RISE;

    static int windowAnimationStyle() {
        return windowAnimStyle;
    }

    static void setWindowAnimationStyle(int style) {
        windowAnimStyle = (style >= WINDOW_ANIM_LIQUID_RISE && style <= WINDOW_ANIM_INSTANT_FADE)
                ? style : WINDOW_ANIM_LIQUID_RISE;
    }

    static int windowAnimFromKey(String key) {
        if (key == null) return WINDOW_ANIM_LIQUID_RISE;
        switch (key.toLowerCase(java.util.Locale.US)) {
            case FeaturePrefs.ANIM_DEPTH_ZOOM:
                return WINDOW_ANIM_DEPTH_ZOOM;
            case FeaturePrefs.ANIM_SIDE_SLIDE:
                return WINDOW_ANIM_SIDE_SLIDE;
            case FeaturePrefs.ANIM_ELASTIC_POP:
                return WINDOW_ANIM_ELASTIC_POP;
            case FeaturePrefs.ANIM_SOFT_FADE:
                return WINDOW_ANIM_SOFT_FADE;
            case FeaturePrefs.ANIM_INSTANT_FADE:
                return WINDOW_ANIM_INSTANT_FADE;
            default:
                return WINDOW_ANIM_LIQUID_RISE;
        }
    }

    static String keyFromWindowAnim(int style) {
        switch (style) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                return FeaturePrefs.ANIM_DEPTH_ZOOM;
            case WINDOW_ANIM_SIDE_SLIDE:
                return FeaturePrefs.ANIM_SIDE_SLIDE;
            case WINDOW_ANIM_ELASTIC_POP:
                return FeaturePrefs.ANIM_ELASTIC_POP;
            case WINDOW_ANIM_SOFT_FADE:
                return FeaturePrefs.ANIM_SOFT_FADE;
            case WINDOW_ANIM_INSTANT_FADE:
                return FeaturePrefs.ANIM_INSTANT_FADE;
            default:
                return FeaturePrefs.ANIM_LIQUID_RISE;
        }
    }

    /** Lazy holder prevents Android framework Interpolator construction during pure JVM unit tests. */
    private static final class Curves {
        static final Interpolator EASE_OUT_EXPO = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
        static final Interpolator SPRING_POP = new PathInterpolator(0.20f, 1.12f, 0.34f, 1f);
        static final Interpolator EASE_IN_EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);
        static final Interpolator TACTILE_FOCUS = new OvershootInterpolator(1.05f);
        // Subtle 1% elastic settle that stays tightly aligned inside GlassView's rounded selection frame.
        static final Interpolator TILE_FOCUS = new OvershootInterpolator(0.35f);
        static final Interpolator TILE_FOCUS_PLAIN = new OvershootInterpolator(0.85f);
        static final Interpolator SMOOTH_DECEL = new DecelerateInterpolator(1.6f);
    }

    private Motion() {
    }

    /**
     * Safely updates spring stiffness &amp; damping without replacing an in-flight {@link SpringForce}
     * (replacing a running spring resets {@code mFinalPosition} to UNSET and throws IllegalStateException
     * on the next Choreographer frame).
     */
    static void configureSpring(SpringAnimation spring, float stiffness, float dampingRatio) {
        if (spring == null) return;
        SpringForce existing = spring.getSpring();
        if (existing != null) {
            existing.setStiffness(stiffness).setDampingRatio(dampingRatio);
        } else {
            if (spring.isRunning()) spring.cancel();
            spring.setSpring(new SpringForce().setStiffness(stiffness).setDampingRatio(dampingRatio));
        }
    }

    static void reduce(SpringAnimation spring) {
        configureSpring(spring, REDUCED_STIFFNESS, SpringForce.DAMPING_RATIO_NO_BOUNCY);
        spring.setMinimumVisibleChange(REDUCED_MIN_CHANGE);
    }

    static Interpolator easeOutExpo() { return Curves.EASE_OUT_EXPO; }
    static Interpolator springPop() { return Curves.SPRING_POP; }
    static Interpolator easeInExit() { return Curves.EASE_IN_EXIT; }
    static Interpolator tactileFocus() { return Curves.TACTILE_FOCUS; }
    static Interpolator tileFocus() { return Curves.TILE_FOCUS; }
    static Interpolator tileFocusPlain() { return Curves.TILE_FOCUS_PLAIN; }
    static Interpolator smoothDecel() { return Curves.SMOOTH_DECEL; }

    private static final WeakHashMap<View, ValueAnimator> PANEL_ANIMS = new WeakHashMap<>();

    static void cancelPanelAnim(View panel) {
        if (panel == null) return;
        panel.animate().cancel();
        ValueAnimator prev = PANEL_ANIMS.remove(panel);
        if (prev != null) prev.cancel();
    }

    /** Returns the active display refresh rate in Hz (e.g. 50, 60, 90, 120, 144) with zero hardcoded caps. */
    static float displayRefreshRate(View view) {
        if (view != null) {
            Display d = view.getDisplay();
            if (d != null) {
                float hz = d.getRefreshRate();
                if (hz >= 20f && hz <= 480f) return hz;
            }
        }
        return 60f;
    }

    private static void invalidateCached(List<View> targets) {
        for (int i = 0, n = targets.size(); i < n; i++) {
            View v = targets.get(i);
            if (v.getBackground() != null) v.getBackground().invalidateSelf();
            v.invalidate();
        }
    }

    /**
     * Explicit vsync-locked glass panel glide animator (runs natively at any active display refresh rate):
     * caches the sliding/scaling panel in a hardware GPU texture for the duration of the glide so every
     * enter and exit frame executes as a single ~1.5ms hardware quad blit (zero per-frame saveLayerAlpha,
     * zero 30-child redraws, and zero AGSL re-execution competing with Home's backdrop blur fade). On enter,
     * {@code PanelDrawable} samples resting screen coordinates on Frame 0 so releasing the hardware layer
     * at animation end is pixel-identical with zero visual pop.
     */
    static void glidePanel(View panel,
                           float fromTx, float toTx,
                           float fromTy, float toTy,
                           float fromScaleX, float toScaleX,
                           float fromScaleY, float toScaleY,
                           boolean entering,
                           long durationMs,
                           Interpolator motionCurve,
                           Runnable onEnd) {
        glidePanel(panel, fromTx, toTx, fromTy, toTy, fromScaleX, toScaleX, fromScaleY, toScaleY,
                entering, durationMs, motionCurve, onEnd,
                !ExpressiveGlass.shouldUseLiveMotionRefraction(false));
    }

    static void glidePanel(View panel,
                           float fromTx, float toTx,
                           float fromTy, float toTy,
                           float fromScaleX, float toScaleX,
                           float fromScaleY, float toScaleY,
                           boolean entering,
                           long durationMs,
                           Interpolator motionCurve,
                           Runnable onEnd,
                           boolean allowHwLayer) {
        glidePanel(panel, fromTx, toTx, fromTy, toTy, fromScaleX, toScaleX, fromScaleY, toScaleY,
                entering, durationMs, motionCurve, onEnd, allowHwLayer, false);
    }

    static void glidePanel(View panel,
                           float fromTx, float toTx,
                           float fromTy, float toTy,
                           float fromScaleX, float toScaleX,
                           float fromScaleY, float toScaleY,
                           boolean entering,
                           long durationMs,
                           Interpolator motionCurve,
                           Runnable onEnd,
                           boolean allowHwLayer,
                           boolean fullAlphaFade) {
        cancelPanelAnim(panel);
        final List<View> liquidTargets = new ArrayList<>(2);
        ExpressiveGlass.collectLiquidPanels(panel, liquidTargets);
        final int prevLayer = panel.getLayerType();
        final boolean useHwLayer = allowHwLayer && panel.getWidth() <= 4096 && panel.getHeight() <= 4096;
        final boolean pausedAerialSample = ExpressiveGlass.hasHomeAerialLiveBackdrop();
        if (pausedAerialSample) {
            ExpressiveGlass.beginModalMotion(durationMs);
        }
        final android.util.DisplayMetrics dm = panel.getResources().getDisplayMetrics();
        int panelW = panel.getWidth() > 0 ? panel.getWidth() : panel.getMeasuredWidth();
        int panelH = panel.getHeight() > 0 ? panel.getHeight() : panel.getMeasuredHeight();
        final long liveRefractIntervalMs = ExpressiveGlass.liveMotionRefractionIntervalMs(
                panelW, panelH, dm.widthPixels, dm.heightPixels, !allowHwLayer);
        if (useHwLayer) {
            if (entering && !liquidTargets.isEmpty()) {
                ExpressiveGlass.setLiquidRestingCoords(liquidTargets, true);
            }
            if (prevLayer != View.LAYER_TYPE_HARDWARE) {
                panel.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }
        } else if (!liquidTargets.isEmpty()) {
            ExpressiveGlass.setLiquidRestingCoords(liquidTargets, false);
            ExpressiveGlass.setLiquidLiveAnimating(liquidTargets, true, liveRefractIntervalMs);
        }
        panel.setTranslationX(fromTx);
        panel.setTranslationY(fromTy);
        panel.setScaleX(fromScaleX);
        panel.setScaleY(fromScaleY);
        panel.setAlpha(entering ? 0f : 1f);
        // Always invalidate liquid panels on Frame 0 (even with LAYER_TYPE_HARDWARE!) so nested context menus
        // and dialogs NEVER reuse a pre-reveal RenderNode that drew before nestedRefraction or resting coords were set.
        if (entering || !useHwLayer) {
            invalidateCached(liquidTargets);
        }

        final long[] lastRefractMs = {android.os.SystemClock.uptimeMillis()};
        final float[] lastGeom = {fromTx, fromTy, fromScaleX, fromScaleY};
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(durationMs);
        anim.setInterpolator(null); // linear raw progress; motion & alpha use separate curves
        anim.addUpdateListener(a -> {
            float raw = (float) a.getAnimatedValue();
            float k = motionCurve.getInterpolation(raw);
            float tx = fromTx + (toTx - fromTx) * k;
            float ty = fromTy + (toTy - fromTy) * k;
            float sx = fromScaleX + (toScaleX - fromScaleX) * k;
            float sy = fromScaleY + (toScaleY - fromScaleY) * k;
            panel.setTranslationX(tx);
            panel.setTranslationY(ty);
            panel.setScaleX(sx);
            panel.setScaleY(sy);
            if (entering) {
                if (fullAlphaFade) {
                    panel.setAlpha(motionCurve.getInterpolation(raw));
                } else {
                    // Ramp glass opacity smoothly; for Tier 2/3 live-refracting windows finish alpha ramp
                    // in the first ~20% so HWUI skips offscreen saveLayerAlpha across 80% of the 60 FPS glide!
                    float ramp = useHwLayer ? 0.42f : (liveRefractIntervalMs > 16L ? 0.20f : 0.30f);
                    float alphaK = Math.min(1f, raw / ramp);
                    panel.setAlpha(alphaK * (2f - alphaK));
                }
            } else {
                if (fullAlphaFade) {
                    panel.setAlpha(Math.max(0f, 1f - motionCurve.getInterpolation(raw)));
                } else {
                    // Keep glass solidly visible across the first ~35% of exit glide, then fade cleanly at the end.
                    float fadeT = Math.max(0f, (raw - 0.35f) / 0.65f);
                    panel.setAlpha(1f - fadeT * fadeT);
                }
            }
            if (!useHwLayer && !liquidTargets.isEmpty()) {
                long nowMs = android.os.SystemClock.uptimeMillis();
                float deltaPx = Math.abs(tx - lastGeom[0]) + Math.abs(ty - lastGeom[1])
                        + (Math.abs(sx - lastGeom[2]) + Math.abs(sy - lastGeom[3])) * 420f;
                float minDelta = liveRefractIntervalMs <= 16L ? 0.6f : 1.5f;
                if ((nowMs - lastRefractMs[0]) >= liveRefractIntervalMs && deltaPx >= minDelta) {
                    lastRefractMs[0] = nowMs;
                    lastGeom[0] = tx;
                    lastGeom[1] = ty;
                    lastGeom[2] = sx;
                    lastGeom[3] = sy;
                    invalidateCached(liquidTargets);
                }
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;
            private boolean restored;

            private void restoreLayer() {
                if (restored) return;
                restored = true;
                if (pausedAerialSample) {
                    ExpressiveGlass.endModalMotion();
                }
                if (useHwLayer) {
                    if (entering && !liquidTargets.isEmpty()) {
                        ExpressiveGlass.setLiquidRestingCoords(liquidTargets, false);
                    }
                    if (panel.getLayerType() != prevLayer) {
                        panel.setLayerType(prevLayer, null);
                    }
                } else if (!liquidTargets.isEmpty()) {
                    ExpressiveGlass.setLiquidLiveAnimating(liquidTargets, false);
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
                restoreLayer();
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (PANEL_ANIMS.get(panel) == anim) PANEL_ANIMS.remove(panel);
                restoreLayer();
                if (!canceled) {
                    panel.setTranslationX(toTx);
                    panel.setTranslationY(toTy);
                    panel.setScaleX(toScaleX);
                    panel.setScaleY(toScaleY);
                    panel.setAlpha(entering ? 1f : 0f);
                    if (!useHwLayer) invalidateCached(liquidTargets);
                    if (onEnd != null) onEnd.run();
                }
            }
        });
        PANEL_ANIMS.put(panel, anim);
        anim.start();
    }

    private static boolean isRtlLayout(View v) {
        return v != null && v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /** Center frosted modal emergence honoring the user's selected 60 FPS window animation preset. */
    static void revealModal(View panel, float density, boolean reducedMotion) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(1f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
            ExpressiveGlass.invalidateLiquidPanels(panel);
            return;
        }
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(false);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.87f, 1f, 0.87f, 1f,
                        true, 310L, easeOutExpo(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(panel) ? -140f : 140f) * density;
                glidePanel(panel, dx, 0f, 0f, 0f, 0.97f, 1f, 0.97f, 1f,
                        true, 300L, easeOutExpo(), null, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, 0f, 0f, 32f * density, 0f, 0.86f, 1f, 0.86f, 1f,
                        true, 360L, springPop(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.985f, 1f, 0.985f, 1f,
                        true, 280L, smoothDecel(), null, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f,
                        true, 95L, smoothDecel(), null, true, true);
                break;
            default:
                glidePanel(panel, 0f, 0f, 84f * density, 0f, 0.94f, 1f, 0.94f, 1f,
                        true, 330L, easeOutExpo(), null, allowHw, false);
                break;
        }
    }

    /** Smooth modal exit glide matching the user's selected 60 FPS window animation preset. */
    static void dismissModal(View panel, float density, boolean reducedMotion, Runnable onEnd) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(false);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.89f, panel.getScaleY(), 0.89f,
                        false, 210L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(panel) ? -120f : 120f) * density;
                glidePanel(panel, panel.getTranslationX(), dx, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.97f, panel.getScaleY(), 0.97f,
                        false, 210L, easeInExit(), onEnd, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 26f * density,
                        panel.getScaleX(), 0.88f, panel.getScaleY(), 0.88f,
                        false, 200L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.985f, panel.getScaleY(), 0.985f,
                        false, 200L, smoothDecel(), onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 1f, panel.getScaleY(), 1f,
                        false, 80L, smoothDecel(), onEnd, true, true);
                break;
            default:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 72f * density,
                        panel.getScaleX(), 0.94f, panel.getScaleY(), 0.94f,
                        false, 220L, easeInExit(), onEnd, allowHw, false);
                break;
        }
    }

    /** Anchored frosted dropdown bloom (from top or bottom edge) honoring the active window animation preset. */
    static void revealDropdown(View panel, float density, boolean fromBottom, float pivotY, boolean reducedMotion) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(1f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
            ExpressiveGlass.invalidateLiquidPanels(panel);
            return;
        }
        panel.setPivotY(pivotY);
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(true);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.88f, 1f, 0.88f, 1f,
                        true, 250L, easeOutExpo(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(panel) ? -64f : 64f) * density;
                glidePanel(panel, dx, 0f, 0f, 0f, 0.97f, 1f, 0.97f, 1f,
                        true, 240L, easeOutExpo(), null, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, 0f, 0f, (fromBottom ? 24f : -24f) * density, 0f, 0.88f, 1f, 0.86f, 1f,
                        true, 300L, springPop(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.985f, 1f, 0.985f, 1f,
                        true, 230L, smoothDecel(), null, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f,
                        true, 85L, smoothDecel(), null, true, true);
                break;
            default:
                glidePanel(panel, 0f, 0f, (fromBottom ? 44f : -44f) * density, 0f,
                        0.94f, 1f, 0.90f, 1f,
                        true, 260L, easeOutExpo(), null, allowHw, false);
                break;
        }
    }

    /** Smooth frosted dropdown exit collapsing back toward its anchor honoring the active window animation preset. */
    static void dismissDropdown(View panel, float density, boolean fromBottom, float pivotY,
                                boolean reducedMotion, Runnable onEnd) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        panel.setPivotY(pivotY);
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(true);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.90f, panel.getScaleY(), 0.90f,
                        false, 170L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(panel) ? -54f : 54f) * density;
                glidePanel(panel, panel.getTranslationX(), dx, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.97f, panel.getScaleY(), 0.97f,
                        false, 170L, easeInExit(), onEnd, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), (fromBottom ? 20f : -20f) * density,
                        panel.getScaleX(), 0.89f, panel.getScaleY(), 0.88f,
                        false, 165L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.985f, panel.getScaleY(), 0.985f,
                        false, 170L, smoothDecel(), onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 1f, panel.getScaleY(), 1f,
                        false, 75L, smoothDecel(), onEnd, true, true);
                break;
            default:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), (fromBottom ? 34f : -34f) * density,
                        panel.getScaleX(), 0.94f, panel.getScaleY(), 0.90f,
                        false, 175L, easeInExit(), onEnd, allowHw, false);
                break;
        }
    }

    /** Top-corner card bloom (Media Mini-Player) honoring the active window animation preset. */
    static void revealTopCornerCard(View panel, float density, boolean rtl, int widthPx, boolean reducedMotion) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(1f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
            ExpressiveGlass.invalidateLiquidPanels(panel);
            return;
        }
        panel.setPivotX(rtl ? widthPx * 0.15f : widthPx * 0.85f);
        panel.setPivotY(0f);
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(true);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.86f, 1f, 0.86f, 1f,
                        true, 260L, easeOutExpo(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (rtl ? -96f : 96f) * density;
                glidePanel(panel, dx, 0f, 0f, 0f, 0.97f, 1f, 0.97f, 1f,
                        true, 250L, easeOutExpo(), null, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, 0f, 0f, -22f * density, 0f, 0.86f, 1f, 0.86f, 1f,
                        true, 310L, springPop(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.985f, 1f, 0.985f, 1f,
                        true, 240L, smoothDecel(), null, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f,
                        true, 85L, smoothDecel(), null, true, true);
                break;
            default:
                glidePanel(panel, 0f, 0f, -44f * density, 0f, 0.90f, 1f, 0.90f, 1f,
                        true, 260L, easeOutExpo(), null, allowHw, false);
                break;
        }
    }

    /** Smooth top-corner card exit collapsing back up toward the Vinyl pill honoring the active preset. */
    static void dismissTopCornerCard(View panel, float density, boolean rtl, int widthPx,
                                     boolean reducedMotion, Runnable onEnd) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        panel.setPivotX(rtl ? widthPx * 0.15f : widthPx * 0.85f);
        panel.setPivotY(0f);
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(true);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.88f, panel.getScaleY(), 0.88f,
                        false, 175L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (rtl ? -80f : 80f) * density;
                glidePanel(panel, panel.getTranslationX(), dx, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.97f, panel.getScaleY(), 0.97f,
                        false, 175L, easeInExit(), onEnd, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), -18f * density,
                        panel.getScaleX(), 0.88f, panel.getScaleY(), 0.88f,
                        false, 170L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.985f, panel.getScaleY(), 0.985f,
                        false, 175L, smoothDecel(), onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 1f, panel.getScaleY(), 1f,
                        false, 75L, smoothDecel(), onEnd, true, true);
                break;
            default:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), -34f * density,
                        panel.getScaleX(), 0.90f, panel.getScaleY(), 0.90f,
                        false, 180L, easeInExit(), onEnd, allowHw, false);
                break;
        }
    }

    /** Side drawer sheet (Control Center) emergence honoring the active window animation preset. */
    static void revealSideSheet(View panel, float startX, float density, boolean reducedMotion) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(1f);
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            ExpressiveGlass.invalidateLiquidPanels(panel);
            return;
        }
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(false);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.89f, 1f, 0.89f, 1f,
                        true, 300L, easeOutExpo(), null, allowHw, false);
                break;
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, startX * 0.45f, 0f, 0f, 0f, 0.92f, 1f, 0.92f, 1f,
                        true, 360L, springPop(), null, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 0.985f, 1f, 0.985f, 1f,
                        true, 260L, smoothDecel(), null, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f,
                        true, 95L, smoothDecel(), null, true, true);
                break;
            default:
                glidePanel(panel, startX, 0f, 0f, 0f, 0.96f, 1f, 0.97f, 1f,
                        true, 360L, easeOutExpo(), null, allowHw, false);
                break;
        }
    }

    /** Side drawer sheet exit honoring the active window animation preset. */
    static void dismissSideSheet(View panel, float endX, float density, boolean reducedMotion, Runnable onEnd) {
        cancelPanelAnim(panel);
        if (reducedMotion) {
            panel.animate().cancel();
            panel.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        boolean allowHw = !ExpressiveGlass.shouldUseLiveMotionRefraction(false);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.90f, panel.getScaleY(), 0.90f,
                        false, 200L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(panel, panel.getTranslationX(), endX * 0.45f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.92f, panel.getScaleY(), 0.92f,
                        false, 200L, easeInExit(), onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.985f, panel.getScaleY(), 0.985f,
                        false, 195L, smoothDecel(), onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(panel, panel.getTranslationX(), 0f, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 1f, panel.getScaleY(), 1f,
                        false, 80L, smoothDecel(), onEnd, true, true);
                break;
            default:
                glidePanel(panel, panel.getTranslationX(), endX, panel.getTranslationY(), 0f,
                        panel.getScaleX(), 0.96f, panel.getScaleY(), 0.97f,
                        false, 240L, easeInExit(), onEnd, allowHw, false);
                break;
        }
    }

    /** Gently cascades visible children upward into place (translation-only inside fading parents avoids nested alpha layers). */
    static void staggerChildren(ViewGroup container, float density, boolean reducedMotion, int maxCount) {
        if (reducedMotion || container == null) return;
        int visible = 0;
        for (int i = 0; i < container.getChildCount() && visible < maxCount; i++) {
            View child = container.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isFocused()) {
                child.setTranslationY(0f);
                visible++;
                continue;
            }
            child.animate().cancel();
            child.setTranslationY(8f * density);
            child.animate()
                    .translationY(0f)
                    .setStartDelay(16L + visible * 22L)
                    .setDuration(200L)
                    .setInterpolator(easeOutExpo())
                    .withEndAction(() -> child.animate().setStartDelay(0L))
                    .start();
            visible++;
        }
    }

    /** Slides visible children horizontally into place (Control Center rows; no nested alpha layer so rounded corners stay razor-crisp). */
    static void staggerChildrenHorizontal(ViewGroup container, float density, float fromDxDp,
                                          boolean reducedMotion, int maxCount) {
        if (reducedMotion || container == null) return;
        int visible = 0;
        for (int i = 0; i < container.getChildCount() && visible < maxCount; i++) {
            View child = container.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            child.animate().cancel();
            child.setTranslationX(fromDxDp * density);
            child.animate()
                    .translationX(0f)
                    .setStartDelay(18L + visible * 26L)
                    .setDuration(240L)
                    .setInterpolator(easeOutExpo())
                    .withEndAction(() -> child.animate().setStartDelay(0L))
                    .start();
            visible++;
        }
    }

    /** Crisp spring focus scale + subtle lift for pills, tiles, and transport buttons (no rectangular elevation shadow artifacts). */
    static void animateFocus(View v, boolean focused, float focusScale, float liftDp,
                             float density, boolean reducedMotion) {
        v.animate().cancel();
        if (reducedMotion) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            if (v.getBackground() instanceof FrostedPillDrawable) v.invalidate();
            return;
        }
        if (focused && v.getTranslationY() > 0f) v.setTranslationY(0f);
        float s = focused ? focusScale : 1f;
        float ty = focused ? -liftDp * density : 0f;
        v.animate()
                .setStartDelay(0L)
                .scaleX(s).scaleY(s)
                .translationX(0f)
                .translationY(ty)
                .setDuration(focused ? 170L : 125L)
                .setInterpolator(focused ? tactileFocus() : easeOutExpo())
                .setUpdateListener(v.getBackground() instanceof FrostedPillDrawable ? a -> v.invalidate() : null)
                .start();
    }

    /** Tactile row focus for frosted dropdown menus and picker lists. */
    static void attachRowFocus(View row, float density, boolean reducedMotion) {
        FocusRingController.configure(row, 1.015f, 0f, 16f, 0);
        row.setOnFocusChangeListener((v, focused) -> {
            v.animate().cancel();
            if (reducedMotion) {
                v.setScaleX(1f);
                v.setScaleY(1f);
                v.setTranslationX(0f);
                v.setTranslationY(0f);
                return;
            }
            if (focused && v.getTranslationY() > 0f) v.setTranslationY(0f);
            float s = focused ? 1.015f : 1f;
            v.animate()
                    .setStartDelay(0L)
                    .scaleX(s).scaleY(s).translationX(0f).translationY(0f)
                    .setDuration(focused ? 150L : 115L)
                    .setInterpolator(focused ? tactileFocus() : easeOutExpo())
                    .start();
        });
    }

    /** Tactile pill focus for rounded glass buttons. */
    static void attachPillFocus(View pill, float focusScale, float liftDp, float density, boolean reducedMotion) {
        FocusRingController.configure(pill, focusScale, liftDp, FocusRingController.RADIUS_CAPSULE, 0);
        pill.setOnFocusChangeListener((v, focused) ->
                animateFocus(v, focused, focusScale, liftDp, density, reducedMotion));
    }

    /** Immediate tactile click-dip bounce (feels physical on toggle switches & media buttons). */
    static void pulseClick(View v, float restScale, boolean reducedMotion) {
        if (reducedMotion || v == null) return;
        v.animate().cancel();
        float dip = restScale * 0.93f;
        v.animate()
                .setStartDelay(0L)
                .scaleX(dip).scaleY(dip)
                .setDuration(60L)
                .setInterpolator(easeInExit())
                .withEndAction(() -> {
                    if (!v.isAttachedToWindow()) return;
                    v.animate()
                            .setStartDelay(0L)
                            .scaleX(restScale).scaleY(restScale)
                            .setDuration(165L)
                            .setInterpolator(tactileFocus())
                            .start();
                })
                .start();
    }
}
