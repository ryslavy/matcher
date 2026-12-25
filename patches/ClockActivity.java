package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * Ambient screensaver shown by Home idle timer, Control Center, or remote shortcut (hold Apps).
 * Uses a translucent overlay window with 100% in-process GPU cross-dissolve enter/exit so waking back
 * to Home (or any running app) never triggers an opaque-surface hitch or WindowManagerShell jump.
 * Delegates all remote, media-key, and mouse interactions to {@link ClockInputController} for 100%
 * parity with {@link ClockDream}.
 */
public class ClockActivity extends Activity implements ClockInputController.Host {

    private ClockScene scene;
    private View sceneRoot;
    private boolean reducedMotion;
    private boolean exiting;
    private final ClockInputController input = new ClockInputController(this);

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Suppress Android 14 WindowManagerShell default slide/jump transitions; we drive enter/exit in-process.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        UiFont.install(getLayoutInflater(), this);
        setContentView(R.layout.dream_clock);
        getWindow().setBackgroundDrawable(null);
        Config cfg = Config.load(this);
        reducedMotion = cfg.reducedMotion || !cfg.animations;
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
        ViewGroup content = findViewById(android.R.id.content);
        sceneRoot = content != null && content.getChildCount() > 0 ? content.getChildAt(0) : getWindow().getDecorView();
        scene = new ClockScene(sceneRoot);
        scene.useHomeWallpaper(this, true, cfg);

        sceneRoot.setAlpha(0f);
        sceneRoot.animate()
                .alpha(1f)
                .setDuration(reducedMotion ? Motion.REDUCED_MS : 260L)
                .setInterpolator(Motion.easeOutExpo())
                .start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (exiting) return;
        input.resetOnResume();
        scene.start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        dismissAnimated();
    }

    @Override
    protected void onPause() {
        input.cancelPending();
        if (scene != null) scene.pauseForExit();
        super.onPause();
        if (!exiting && !isFinishing()) {
            exiting = true;
            if (sceneRoot != null) sceneRoot.animate().cancel();
            finishSilently();
        }
    }

    @Override
    protected void onDestroy() {
        input.cancelPending();
        if (sceneRoot != null) sceneRoot.animate().cancel();
        if (scene != null) scene.releaseResources();
        super.onDestroy();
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
        finishSilently();
    }

    @Override
    public void dismissAnimated() {
        if (exiting || isFinishing()) return;
        exiting = true;
        input.cancelPending();
        if (scene != null) scene.pauseForExit();
        if (sceneRoot == null) {
            finishSilently();
            return;
        }
        sceneRoot.animate().cancel();
        sceneRoot.animate()
                .alpha(0f)
                .setDuration(reducedMotion ? Motion.REDUCED_MS : 250L)
                .setInterpolator(reducedMotion ? Motion.smoothDecel() : Motion.easeOutExpo())
                .withEndAction(this::finishSilently)
                .start();
    }

    @SuppressWarnings("deprecation")
    private void finishSilently() {
        if (!isFinishing()) super.finish();
        overridePendingTransition(0, 0);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        dismissAnimated();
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

    static boolean isMediaControlKey(int keyCode) {
        return ClockInputController.isMediaControlKey(keyCode);
    }
}
