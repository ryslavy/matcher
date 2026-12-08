package com.gathin.tvhome;

import android.content.Context;
import android.service.dreams.DreamService;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * Android TV &amp; Google TV system screensaver ({@link DreamService}): runs Matcher's full
 * interactive ambient {@link ClockScene} (4K Aerials, Immich photos, wallpapers, weather, live
 * Now Playing media card with full remote/mouse control, and OLED drift) whenever the TV goes idle.
 * Behaves identically to {@link ClockActivity} via {@link ClockInputController}.
 */
public class ClockDream extends DreamService implements ClockInputController.Host {

    private ClockScene scene;
    private View sceneRoot;
    private boolean reducedMotion;
    private boolean exiting;
    private final ClockInputController input = new ClockInputController(this);

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Interactive dream: remote media keys (skip track, play/pause, open player), Aerial skip/pin,
        // and mouse clicks on the Now Playing widget work identically to the manual screensaver.
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);   // full brightness for Aerial videos & photos (OLED drift prevents burn-in)
        UiFont.install(getWindow().getLayoutInflater(), this);
        setContentView(R.layout.dream_clock);
        Config cfg = Config.load(this);
        reducedMotion = cfg.reducedMotion;
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
        ViewGroup content = findViewById(android.R.id.content);
        sceneRoot = content != null && content.getChildCount() > 0 ? content.getChildAt(0) : getWindow().getDecorView();
        scene = new ClockScene(sceneRoot);
        scene.useHomeWallpaper(this, true, cfg);
        sceneRoot.setAlpha(0f);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        exiting = false;
        input.resetOnResume();
        if (sceneRoot != null) {
            sceneRoot.animate().cancel();
            sceneRoot.animate()
                    .alpha(1f)
                    .setDuration(reducedMotion ? Motion.REDUCED_MS : 260L)
                    .setInterpolator(Motion.easeOutExpo())
                    .start();
        }
        if (scene != null) scene.start();
    }

    @Override
    public void onDreamingStopped() {
        input.cancelPending();
        if (sceneRoot != null) sceneRoot.animate().cancel();
        if (scene != null) scene.pauseForExit();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        input.cancelPending();
        if (sceneRoot != null) sceneRoot.animate().cancel();
        if (scene != null) scene.releaseResources();
        super.onDetachedFromWindow();
    }

    @Override
    public Context getContext() {
        return this;
    }

    @Override
    @Nullable
    public ClockScene getScene() {
        return scene;
    }

    @Override
    public boolean isExiting() {
        return exiting;
    }

    @Override
    public void exitImmediatelyForAppLaunch() {
        exiting = true;
        input.cancelPending();
        if (scene != null) scene.pauseForExit();
        finish();
    }

    @Override
    public void dismissAnimated() {
        if (exiting) return;
        exiting = true;
        input.cancelPending();
        if (scene != null) scene.pauseForExit();
        if (sceneRoot == null) {
            finish();
            return;
        }
        sceneRoot.animate().cancel();
        sceneRoot.animate()
                .alpha(0f)
                .setDuration(reducedMotion ? Motion.REDUCED_MS : 250L)
                .setInterpolator(reducedMotion ? Motion.smoothDecel() : Motion.easeOutExpo())
                .withEndAction(this::finish)
                .start();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (input.dispatchKeyEvent(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return input.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return input.dispatchGenericMotionEvent(event);
    }
}
