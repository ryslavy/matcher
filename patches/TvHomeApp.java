package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application entry point for installing the crash-loop watchdog and priming lightweight
 * background services (synthesized UI click sounds, periodic Immich sync, weekly update check).
 */
public final class TvHomeApp extends Application {

    private static volatile Context appCtx;
    private static final AtomicBoolean unlockedInitDone = new AtomicBoolean(false);

    @androidx.annotation.Nullable
    static Context appContext() {
        return appCtx;
    }

    private static boolean isUserUnlockedSafe(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true;
        try {
            UserManager um = ctx.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    private void initCredentialEncryptedState() {
        if (!unlockedInitDone.compareAndSet(false, true)) return;
        CrashWatchdog.install(this);
        UiClickSound.init(this);
        boolean safeMode = CrashWatchdog.isSafeModeActive(this);
        Config cfg = Config.load(this);
        boolean suppressMotion = safeMode || cfg.reducedMotion || !cfg.animations;
        ExpressiveGlass.setGlassStyle(FeaturePrefs.resolveGlassStyle(this));
        ExpressiveGlass.setGlassOpacity(cfg.dockOpacity);
        ExpressiveGlass.setHomeLiquidOpticsEnabled(!safeMode && FeaturePrefs.isHomeLiquidOpticsEnabled(this));
        ExpressiveGlass.setHomeBackdropBlurEnabled(!safeMode && FeaturePrefs.isHomeBackdropBlurEnabled(this));
        ExpressiveGlass.setNestedMenuBlurEnabled(!safeMode && FeaturePrefs.isNestedMenuBlurEnabled(this));
        ExpressiveGlass.setGlassFrostedFillEnabled(FeaturePrefs.isGlassFrostedFillEnabled(this));
        ExpressiveGlass.setSharpCornersEnabled(FeaturePrefs.isSharpCornersEnabled(this));
        Motion.setWindowAnimationStyle(FeaturePrefs.resolveWindowAnimationStyle(this));
        ExpressiveGlass.setLiveMotionRefractionEnabled(!suppressMotion && FeaturePrefs.isLiveMotionRefractionEnabled(this));
        ExpressiveGlass.setRefractResolutionTier(safeMode ? 0 : FeaturePrefs.refractResolutionTier(this));
        ExpressiveGlass.setRefractHomeHz(FeaturePrefs.refractHomeHz(this));
        ExpressiveGlass.setRefractModalHz(FeaturePrefs.refractModalHz(this));
        ExpressiveGlass.setRefractBehindHz(FeaturePrefs.refractBehindHz(this));
        ExpressiveGlass.setRefractBasicHz(FeaturePrefs.refractBasicHz(this));
        ImmichSyncManager.scheduleIfEnabled(this);
        SelfUpdater.scheduleWeeklyIfEnabled(this);
        AmbientWeather.runAsync(() -> FeaturePrefs.syncFromWeatherAddon(this));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        appCtx = getApplicationContext();
        registerActivityLifecycleCallbacks(new FontHook());
        if (isUserUnlockedSafe(this)) {
            initCredentialEncryptedState();
        } else {
            BroadcastReceiver unlockReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    try {
                        unregisterReceiver(this);
                    } catch (RuntimeException ignored) {
                    }
                    initCredentialEncryptedState();
                }
            };
            IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(unlockReceiver, filter);
            }
            if (isUserUnlockedSafe(this)) {
                try {
                    unregisterReceiver(unlockReceiver);
                } catch (RuntimeException ignored) {
                }
                initCredentialEncryptedState();
            }
        }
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
