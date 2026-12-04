package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/**
 * Application entry point for installing the crash-loop watchdog and priming lightweight
 * background services (synthesized UI click sounds, periodic Immich sync, weekly update check).
 */
public final class TvHomeApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        CrashWatchdog.install(this);
        UiClickSound.init(this);
        boolean safeMode = CrashWatchdog.isSafeModeActive(this);
        ExpressiveGlass.setHomeLiquidOpticsEnabled(!safeMode && FeaturePrefs.isHomeLiquidOpticsEnabled(this));
        ExpressiveGlass.setLiveMotionRefractionEnabled(!safeMode && FeaturePrefs.isLiveMotionRefractionEnabled(this));
        ImmichSyncManager.scheduleIfEnabled(this);
        SelfUpdater.scheduleWeeklyIfEnabled(this);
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
