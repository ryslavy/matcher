package com.gathin.tvhome;

import android.app.ActivityManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.util.DisplayMetrics;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads recently opened TV apps in exact MRU order using Android's UsageStatsManager (GET_USAGE_STATS),
 * enriched with live MediaSession playback badges and local launch history fallback, plus background closing.
 */
final class RecentApps {

    private static final String PREFS_DISMISSED = "recents_dismissed";
    private static final String PREFS_LAUNCHED = "recents_launched";
    private static final long WINDOW_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_ITEMS = 16;
    private static final java.util.concurrent.ExecutorService FORCE_STOP_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "recents-force-stop");
                t.setDaemon(true);
                return t;
            });

    static final class Item {
        final String pkg;
        final String label;
        final long lastUsedMs;
        final Drawable banner;
        final Drawable icon;
        final int accent;
        final boolean playing;
        @Nullable
        final String mediaTrack;

        Item(String pkg, String label, long lastUsedMs, Drawable banner, Drawable icon,
             int accent, boolean playing, @Nullable String mediaTrack) {
            this.pkg = pkg;
            this.label = label;
            this.lastUsedMs = lastUsedMs;
            this.banner = banner;
            this.icon = icon;
            this.accent = accent;
            this.playing = playing;
            this.mediaTrack = mediaTrack;
        }
    }

    private RecentApps() { }

    /** Records an app launch from Home so Recents stays populated immediately even without UsageStats. */
    static void recordLaunch(Context ctx, @Nullable String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(ctx.getPackageName())) return;
        Context app = ctx.getApplicationContext();
        app.getSharedPreferences(PREFS_LAUNCHED, Context.MODE_PRIVATE)
                .edit().putLong(pkg, System.currentTimeMillis()).apply();
        app.getSharedPreferences(PREFS_DISMISSED, Context.MODE_PRIVATE)
                .edit().remove(pkg).apply();
    }

    /** Suppresses synthetic UsageStats entries caused by automated AppForceStopper Settings opens. */
    static void suppressAutoSettingsEntry(Context ctx, @Nullable String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        ctx.getApplicationContext().getSharedPreferences(PREFS_DISMISSED, Context.MODE_PRIVATE)
                .edit().putLong(pkg, System.currentTimeMillis() + 4000L).apply();
    }

    private static void markDismissed(Context ctx, List<String> packages) {
        if (packages == null || packages.isEmpty()) return;
        long now = System.currentTimeMillis();
        SharedPreferences.Editor ed = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_DISMISSED, Context.MODE_PRIVATE).edit();
        for (String pkg : packages) {
            if (pkg != null && !pkg.isEmpty()) ed.putLong(pkg, now);
        }
        ed.apply();
    }

    private static List<String> collectForceStopTargets(Context ctx, List<String> packages) {
        List<String> targets = new ArrayList<>();
        String selfPkg = ctx.getPackageName();
        for (String pkg : packages) {
            if (!LocalAdbClient.isSafeForceStopPackageName(pkg, selfPkg)) continue;
            if (AppForceStopper.isProtectedAccessibilityPackage(ctx, pkg)) continue;
            if (AppForceStopper.isAlreadyStopped(ctx, pkg)) continue;
            if (!targets.contains(pkg)) targets.add(pkg);
        }
        return targets;
    }

    /** Closes {@code pkg} (stopping active media and genuinely force-stopping via silent ADB or Accessibility). */
    static boolean closeApp(Context ctx, String pkg, @Nullable MediaSessionTracker mediaTracker,
                            boolean returnToRecents) {
        return closeApp(ctx, pkg, mediaTracker, returnToRecents, null, null);
    }

    /**
     * Closes a single recent app asynchronously:
     *  - First tries silent loopback ADB ({@code am force-stop}) with zero Settings flash, then runs
     *    {@code onSilentComplete} on the main thread (e.g. to refresh live Free RAM).
     *  - Only if silent ADB is unavailable and {@link AppForceStopper} can drive system Settings does
     *    it invoke {@code onWillOpenSettings} (so Recents closes cleanly first) and queue Settings UI automation.
     */
    static boolean closeApp(Context ctx, String pkg, @Nullable MediaSessionTracker mediaTracker,
                            boolean returnToRecents,
                            @Nullable Runnable onSilentComplete,
                            @Nullable Runnable onWillOpenSettings) {
        if (pkg == null || pkg.isEmpty()) return false;
        final Context app = ctx.getApplicationContext();
        final List<String> single = Collections.singletonList(pkg);
        markDismissed(app, single);

        boolean safeToTerminate = LocalAdbClient.isSafeForceStopPackageName(pkg, app.getPackageName())
                && !AppForceStopper.isProtectedAccessibilityPackage(app, pkg);
        if (safeToTerminate) {
            List<MediaController> controllers = mediaTracker != null ? mediaTracker.controllers() : null;
            terminatePackage(app.getSystemService(ActivityManager.class), pkg, controllers);
        }

        final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        if (!safeToTerminate || AppForceStopper.isAlreadyStopped(app, pkg)) {
            if (onSilentComplete != null) mainHandler.post(onSilentComplete);
            return false;
        }

        FORCE_STOP_EXECUTOR.execute(() -> {
            boolean silentOk = LocalAdbClient.forceStopSilent(app, pkg);
            if (silentOk) {
                // Re-stamp dismissal after kill so any transient ACTIVITY_RESUMED cannot revive the card.
                markDismissed(app, single);
                if (onSilentComplete != null) mainHandler.post(onSilentComplete);
                return;
            }
            mainHandler.post(() -> {
                if (AppForceStopper.isAvailable() && !AppForceStopper.isAlreadyStopped(app, pkg)) {
                    if (onWillOpenSettings != null) onWillOpenSettings.run();
                    AppForceStopper.forceStop(app, single, returnToRecents, null);
                } else if (onSilentComplete != null) {
                    onSilentComplete.run();
                }
            });
        });
        return true;
    }

    /**
     * Closes all listed recent apps: tries one silent batched loopback ADB connection first (zero
     * Settings flash), falling back to {@link AppForceStopper} only when loopback ADB is unavailable.
     * Returns {@code true} when {@code onComplete} will be delivered asynchronously by this method.
     */
    static boolean closeAll(Context ctx, List<String> packages, @Nullable MediaSessionTracker mediaTracker,
                            @Nullable Runnable onComplete) {
        if (packages == null || packages.isEmpty()) return false;
        final Context app = ctx.getApplicationContext();
        final List<String> allCopy = new ArrayList<>(packages);
        markDismissed(app, allCopy);

        ActivityManager am = app.getSystemService(ActivityManager.class);
        List<MediaController> controllers = mediaTracker != null ? mediaTracker.controllers() : null;
        String selfPkg = app.getPackageName();
        for (String pkg : allCopy) {
            if (LocalAdbClient.isSafeForceStopPackageName(pkg, selfPkg)
                    && !AppForceStopper.isProtectedAccessibilityPackage(app, pkg)) {
                terminatePackage(am, pkg, controllers);
            }
        }

        final List<String> targets = collectForceStopTargets(app, allCopy);
        if (targets.isEmpty()) {
            return false;
        }

        final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        FORCE_STOP_EXECUTOR.execute(() -> {
            boolean silentOk = LocalAdbClient.forceStopBatchSilent(app, targets);
            if (silentOk) {
                // Re-stamp dismissal after batch kill so closing OverlayActivity over a running app
                // cannot leave a transient ACTIVITY_RESUMED timestamp newer than dismissedAt.
                markDismissed(app, allCopy);
                if (onComplete != null) mainHandler.post(onComplete);
                return;
            }
            mainHandler.post(() -> {
                if (!AppForceStopper.forceStop(app, targets, false, onComplete) && onComplete != null) {
                    onComplete.run();
                }
            });
        });
        return true;
    }

    private static void terminatePackage(@Nullable ActivityManager am, @Nullable String pkg,
                                         @Nullable List<MediaController> controllers) {
        if (pkg == null || pkg.isEmpty()) return;
        if (controllers != null) {
            for (MediaController c : controllers) {
                if (pkg.equals(c.getPackageName())) {
                    try {
                        c.getTransportControls().stop();
                    } catch (RuntimeException ignored) {
                        try {
                            c.getTransportControls().pause();
                        } catch (RuntimeException ignored2) {
                        }
                    }
                }
            }
        }
        if (am != null) {
            try {
                am.killBackgroundProcesses(pkg);
            } catch (RuntimeException ignored) {
            }
        }
    }

    static long freeRamMb(Context ctx) {
        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        if (am == null) return 0L;
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi.availMem / (1024L * 1024L);
    }

    static boolean switchToApp(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        PackageManager pm = ctx.getPackageManager();
        Intent launch = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null) launch = pm.getLaunchIntentForPackage(pkg);
        if (launch == null) return false;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        boolean isAddon = MainActivity.isGlassAddon(pkg);
        boolean overHome = MainActivity.isHomeVisible();
        if (isAddon) {
            if (overHome) MainActivity.setAddonModalOpen(true);
            MainActivity.attachAddonBackdropExtras(launch, overHome);
        }
        try {
            recordLaunch(ctx, pkg);
            ctx.startActivity(launch);
            return true;
        } catch (RuntimeException ignored) {
            if (isAddon && overHome) MainActivity.setAddonModalOpen(false);
            return false;
        }
    }

    /** Loads up to {@link #MAX_ITEMS} recent user apps sorted newest-first. Safe to call off the UI thread. */
    static List<Item> load(Context ctx, Map<String, String> appLabels,
                           @Nullable List<MediaController> mediaControllers) {
        long now = System.currentTimeMillis();
        String selfPkg = ctx.getPackageName();
        SharedPreferences dismissedPrefs = ctx.getSharedPreferences(PREFS_DISMISSED, Context.MODE_PRIVATE);
        SharedPreferences launchedPrefs = ctx.getSharedPreferences(PREFS_LAUNCHED, Context.MODE_PRIVATE);

        Map<String, Long> lastUsedByPkg = new HashMap<>();

        // 1. System UsageStatsManager events (most accurate: catches remote buttons, voice, cross-app launches).
        UsageStatsManager usm = ctx.getSystemService(UsageStatsManager.class);
        if (usm != null) {
            try {
                UsageEvents events = usm.queryEvents(now - WINDOW_MS, now);
                if (events != null) {
                    UsageEvents.Event ev = new UsageEvents.Event();
                    while (events.hasNextEvent()) {
                        events.getNextEvent(ev);
                        int type = ev.getEventType();
                        if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                            String pkg = ev.getPackageName();
                            long ts = ev.getTimeStamp();
                            if (pkg != null && ts > 0L) {
                                Long prev = lastUsedByPkg.get(pkg);
                                if (prev == null || ts > prev) lastUsedByPkg.put(pkg, ts);
                            }
                        }
                    }
                }
                if (lastUsedByPkg.isEmpty()) {
                    List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - WINDOW_MS, now);
                    if (stats != null) {
                        for (UsageStats s : stats) {
                            String pkg = s.getPackageName();
                            long ts = s.getLastTimeUsed();
                            if (pkg != null && ts > now - WINDOW_MS) {
                                Long prev = lastUsedByPkg.get(pkg);
                                if (prev == null || ts > prev) lastUsedByPkg.put(pkg, ts);
                            }
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }

        // 2. Merge local launcher launch history (guarantees instant update right after launching from Home).
        for (Map.Entry<String, ?> entry : launchedPrefs.getAll().entrySet()) {
            if (!(entry.getValue() instanceof Long)) continue;
            long ts = (Long) entry.getValue();
            if (ts <= now - WINDOW_MS) continue;
            String pkg = entry.getKey();
            Long prev = lastUsedByPkg.get(pkg);
            if (prev == null || ts > prev) lastUsedByPkg.put(pkg, ts);
        }

        // 3. Merge live media sessions (so an app actively playing audio is always surfaced and tagged).
        Map<String, Boolean> mediaPlaying = new HashMap<>();
        Map<String, String> mediaTracks = new HashMap<>();
        if (mediaControllers != null) {
            for (MediaController mc : mediaControllers) {
                String pkg = mc.getPackageName();
                if (pkg == null) continue;
                PlaybackState ps = mc.getPlaybackState();
                boolean playing = ps != null && MediaSessionTracker.isPlayingState(ps.getState());
                MediaMetadata md = mc.getMetadata();
                String track = MediaSessionTracker.extractTitle(md);
                mediaPlaying.put(pkg, playing);
                if (!TextUtils.isEmpty(track)) mediaTracks.put(pkg, track);
                if (playing) {
                    Long prev = lastUsedByPkg.get(pkg);
                    if (prev == null || now > prev) lastUsedByPkg.put(pkg, now);
                } else if (!lastUsedByPkg.containsKey(pkg)) {
                    lastUsedByPkg.put(pkg, now - 60_000L);
                }
            }
        }

        // Build filtered & sorted candidate list.
        PackageManager pm = ctx.getPackageManager();
        Map<String, ResolveInfo> leanbackByPkg = queryLeanbackMap(pm);
        Set<String> excluded = buildExcludedSet(selfPkg);
        String addonsMode = FeaturePrefs.recentsAddonsMode(ctx);
        if (!FeaturePrefs.RECENTS_ADDONS_ALL.equals(addonsMode)) {
            Set<String> installedAddons = queryAddonPackages(pm);
            for (String pkg : lastUsedByPkg.keySet()) {
                if (MainActivity.isGlassAddon(pkg)) installedAddons.add(pkg);
            }
            Set<String> hiddenCardPkgs = FeaturePrefs.RECENTS_ADDONS_CARDS.equals(addonsMode)
                    ? queryHiddenModuleCards(ctx)
                    : Collections.emptySet();
            excluded.addAll(excludedAddonsForMode(addonsMode, installedAddons, hiddenCardPkgs));
        }
        List<Map.Entry<String, Long>> candidates = new ArrayList<>();
        for (Map.Entry<String, Long> e : lastUsedByPkg.entrySet()) {
            String pkg = e.getKey();
            long usedMs = e.getValue();
            long dismissedAt = dismissedPrefs.getLong(pkg, 0L);
            // Ignore stale MediaSession playing state briefly lingering during async force-stop teardown.
            boolean recentlyDismissed = dismissedAt > 0L && (now - dismissedAt) >= 0L && (now - dismissedAt) < 5_000L;
            boolean isPlaying = !recentlyDismissed && Boolean.TRUE.equals(mediaPlaying.get(pkg));
            if (!shouldInclude(pkg, excluded, usedMs, dismissedAt, isPlaying)) continue;
            if (!leanbackByPkg.containsKey(pkg) && !isLaunchableUserApp(pm, pkg)) continue;
            candidates.add(e);
        }

        candidates.sort((a, b) -> {
            boolean pa = Boolean.TRUE.equals(mediaPlaying.get(a.getKey()));
            boolean pb = Boolean.TRUE.equals(mediaPlaying.get(b.getKey()));
            return compareEntries(pa, a.getValue(), pb, b.getValue());
        });

        List<Item> result = new ArrayList<>();
        for (Map.Entry<String, Long> e : candidates) {
            if (result.size() >= MAX_ITEMS) break;
            String pkg = e.getKey();
            String label = resolveLabel(pm, pkg, appLabels);
            Drawable banner = loadBanner(ctx, pm, pkg, leanbackByPkg.get(pkg));
            Drawable icon = banner == null ? loadIcon(pm, pkg) : null;
            int accent = AppAdapter.vividColor(banner != null ? banner : icon);
            boolean playing = Boolean.TRUE.equals(mediaPlaying.get(pkg));
            result.add(new Item(pkg, label, e.getValue(), banner, icon, accent, playing, mediaTracks.get(pkg)));
        }
        return result;
    }

    static Set<String> buildExcludedSet(String selfPkg) {
        Set<String> set = new HashSet<>();
        if (selfPkg != null) set.add(selfPkg);
        set.add("com.google.android.apps.tv.launcherx");
        set.add("com.google.android.tungsten.setupwraith");
        set.add("com.google.android.apps.tv.dreamx");
        set.add("com.android.systemui");
        set.add("com.google.android.packageinstaller");
        set.add("com.android.packageinstaller");
        return set;
    }

    /** Pure helper for unit tests: extracts packages explicitly marked Hidden in Module Cards. */
    static Set<String> hiddenPackagesFromCardRecords(@Nullable Map<String, Cards.Record> records) {
        Set<String> hidden = new HashSet<>();
        if (records == null || records.isEmpty()) return hidden;
        for (Map.Entry<String, Cards.Record> e : records.entrySet()) {
            Cards.Record rec = e.getValue();
            if (rec != null && Cards.DECISION_HIDE.equals(rec.decision)) {
                hidden.add(e.getKey());
            }
        }
        return hidden;
    }

    /** Pure helper for unit tests: computes which add-on packages to hide from Recents for a mode. */
    static Set<String> excludedAddonsForMode(@Nullable String mode,
                                             @Nullable Set<String> allAddons,
                                             @Nullable Set<String> hiddenCardAddons) {
        String normalized = FeaturePrefs.normalizeRecentsAddonsMode(mode);
        if (FeaturePrefs.RECENTS_ADDONS_ALL.equals(normalized)) {
            return Collections.emptySet();
        }
        if (FeaturePrefs.RECENTS_ADDONS_CARDS.equals(normalized)) {
            return hiddenCardAddons == null ? Collections.emptySet() : new HashSet<>(hiddenCardAddons);
        }
        Set<String> out = new HashSet<>();
        if (allAddons != null) out.addAll(allAddons);
        if (hiddenCardAddons != null) out.addAll(hiddenCardAddons);
        return out;
    }

    private static Set<String> queryAddonPackages(PackageManager pm) {
        Set<String> addons = new HashSet<>();
        try {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Cards.CATEGORY);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                    addons.add(ri.activityInfo.packageName);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return addons;
    }

    private static Set<String> queryHiddenModuleCards(Context ctx) {
        Map<String, Cards.Record> records = CardFeature.run(
                () -> Cards.load(Cards.storeFile(ctx)), Collections.emptyMap());
        return hiddenPackagesFromCardRecords(records);
    }

    /** Pure filter helper for unit tests. */
    static boolean shouldInclude(@Nullable String pkg, Set<String> excluded,
                                 long lastUsedMs, long dismissedAtMs, boolean playing) {
        if (pkg == null || pkg.isEmpty() || excluded.contains(pkg)) return false;
        if (playing) return true;
        return lastUsedMs > 0L && lastUsedMs > dismissedAtMs;
    }

    /** Pure MRU sort helper: currently playing apps bubble first, then newest timestamp first. */
    static int compareEntries(boolean playingA, long lastUsedA, boolean playingB, long lastUsedB) {
        if (playingA != playingB) return playingA ? -1 : 1;
        return Long.compare(lastUsedB, lastUsedA);
    }

    /** Pure relative-time label ("Právě teď", "Před 4 min", "Před 2 hod", etc.). */
    static String formatRelativeTime(Context ctx, long lastUsedMs, long nowMs) {
        long diffSec = Math.max(0L, (nowMs - lastUsedMs) / 1000L);
        if (diffSec < 60L) return ctx.getString(R.string.recents_just_now);
        long mins = diffSec / 60L;
        if (mins < 60L) return ctx.getString(R.string.recents_minutes_ago, (int) mins);
        long hours = mins / 60L;
        return ctx.getString(R.string.recents_hours_ago, (int) hours);
    }

    private static boolean isLaunchableUserApp(PackageManager pm, String pkg) {
        try {
            if (pm.getLeanbackLaunchIntentForPackage(pkg) != null) return true;
            return pm.getLaunchIntentForPackage(pkg) != null;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static Map<String, ResolveInfo> queryLeanbackMap(PackageManager pm) {
        Map<String, ResolveInfo> map = new LinkedHashMap<>();
        try {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                if (ri.activityInfo != null && !map.containsKey(ri.activityInfo.packageName)) {
                    map.put(ri.activityInfo.packageName, ri);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return map;
    }

    private static String resolveLabel(PackageManager pm, String pkg, @Nullable Map<String, String> custom) {
        if (custom != null) {
            String over = custom.get(pkg);
            if (!TextUtils.isEmpty(over)) return over;
        }
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence l = ai.loadLabel(pm);
            if (!TextUtils.isEmpty(l)) return Cards.cleanLabel(l.toString(), pkg);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        return pkg;
    }

    @Nullable
    private static Drawable loadBanner(Context ctx, PackageManager pm, String pkg, @Nullable ResolveInfo ri) {
        Drawable banner = null;
        try {
            int bannerId = 0;
            ApplicationInfo appInfo = null;
            if (ri != null && ri.activityInfo != null) {
                bannerId = ri.activityInfo.banner != 0 ? ri.activityInfo.banner : ri.activityInfo.applicationInfo.banner;
                appInfo = ri.activityInfo.applicationInfo;
            } else {
                appInfo = pm.getApplicationInfo(pkg, 0);
                bannerId = appInfo.banner;
            }
            if (bannerId != 0 && appInfo != null) {
                Resources res = pm.getResourcesForApplication(appInfo);
                int dpi = Math.max(DisplayMetrics.DENSITY_XHIGH, ctx.getResources().getDisplayMetrics().densityDpi);
                banner = res.getDrawableForDensity(bannerId, dpi, null);
            }
            if (banner == null && ri != null && ri.activityInfo != null) {
                banner = ri.activityInfo.loadBanner(pm);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        return banner != null && AppAdapter.isBannerShaped(banner.getIntrinsicWidth(), banner.getIntrinsicHeight())
                ? banner : null;
    }

    @Nullable
    private static Drawable loadIcon(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return null;
        }
    }
}
