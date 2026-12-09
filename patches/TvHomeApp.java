package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

/**
 * Application entry point for installing the crash-loop watchdog and priming lightweight
 * background services (synthesized UI click sounds, periodic Immich sync, weekly update check).
 */
public final class TvHomeApp extends Application {

    private static volatile Context appCtx;

    @androidx.annotation.Nullable
    static Context appContext() {
        return appCtx;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        appCtx = getApplicationContext();
        CrashWatchdog.install(this);
        UiClickSound.init(this);
        boolean safeMode = CrashWatchdog.isSafeModeActive(this);
        ExpressiveGlass.setGlassStyle(FeaturePrefs.resolveGlassStyle(this));
        ExpressiveGlass.setGlassOpacity(Config.load(this).dockOpacity);
        ExpressiveGlass.setHomeLiquidOpticsEnabled(!safeMode && FeaturePrefs.isHomeLiquidOpticsEnabled(this));
        ExpressiveGlass.setHomeBackdropBlurEnabled(FeaturePrefs.isHomeBackdropBlurEnabled(this));
        ExpressiveGlass.setNestedMenuBlurEnabled(FeaturePrefs.isNestedMenuBlurEnabled(this));
        ExpressiveGlass.setGlassFrostedFillEnabled(FeaturePrefs.isGlassFrostedFillEnabled(this));
        ExpressiveGlass.setSharpCornersEnabled(FeaturePrefs.isSharpCornersEnabled(this));
        Motion.setWindowAnimationStyle(FeaturePrefs.resolveWindowAnimationStyle(this));
        ExpressiveGlass.setLiveMotionRefractionEnabled(!safeMode && FeaturePrefs.isLiveMotionRefractionEnabled(this));
        ExpressiveGlass.setRefractResolutionTier(safeMode ? 0 : FeaturePrefs.refractResolutionTier(this));
        ExpressiveGlass.setRefractHomeHz(FeaturePrefs.refractHomeHz(this));
        ExpressiveGlass.setRefractModalHz(FeaturePrefs.refractModalHz(this));
        ExpressiveGlass.setRefractBasicHz(FeaturePrefs.refractBasicHz(this));
        ImmichSyncManager.scheduleIfEnabled(this);
        SelfUpdater.scheduleWeeklyIfEnabled(this);
        AmbientWeather.runAsync(() -> FeaturePrefs.syncFromWeatherAddon(this));
        registerActivityLifecycleCallbacks(new FontHook());
    }

    /**
     * Gives every activity's LayoutInflater the theme's font (UiFont.install) before its onCreate inflates
     * anything. onActivityPreCreated runs on Android 10+; UiFont installs nothing under the default font.
     */
    private static final class FontHook implements ActivityLifecycleCallbacks {
        @Override
        public void onActivityPreCreated(Activity activity, Bundle savedInstanceState) {
            UiFont.install(activity.getLayoutInflater(), activity);
        }

        @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
        @Override public void onActivityStarted(Activity activity) {}
        @Override public void onActivityResumed(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }
}
