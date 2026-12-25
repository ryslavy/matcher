package com.gathin.tvhome;

import android.Manifest;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.os.StatFs;
import android.provider.Settings;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Live health inspector for Matcher launcher, Accessibility services, core permissions,
 * official modular add-ons, RAM/storage pressure, Safe Mode state, and persisted crash logs.
 * Used by both the on-TV Diagnostics modal and the Phone QR {@code /diagnostics} endpoint.
 */
final class SystemDiagnostics {

    enum Severity {
        OK,
        WARN,
        ERROR
    }

    static final class CheckItem {
        final String title;
        final String detail;
        final Severity severity;

        CheckItem(String title, String detail, Severity severity) {
            this.title = title;
            this.detail = detail;
            this.severity = severity;
        }
    }

    static final class AddonSpec {
        final String id;
        final String packageName;
        final String defaultName;
        final boolean needsBluetoothConnect;
        final boolean needsSleepService;

        AddonSpec(String id, String packageName, String defaultName,
                  boolean needsBluetoothConnect, boolean needsSleepService) {
            this.id = id;
            this.packageName = packageName;
            this.defaultName = defaultName;
            this.needsBluetoothConnect = needsBluetoothConnect;
            this.needsSleepService = needsSleepService;
        }
    }

    static final AddonSpec[] OFFICIAL_ADDONS = {
            new AddonSpec("headphones", LocalAdbClient.ADDON_HEADPHONES_PKG, "Headphones", true, false),
            new AddonSpec("bluetooth-connect", LocalAdbClient.ADDON_BT_CONNECT_PKG, "Bluetooth Connect", true, false),
            new AddonSpec("sleep-timer", LocalAdbClient.ADDON_SLEEP_TIMER_PKG, "Sleep Timer", false, true),
            new AddonSpec("quiet-hours", LocalAdbClient.ADDON_QUIET_HOURS_PKG, "Quiet Hours", false, false),
            new AddonSpec("brightness", LocalAdbClient.ADDON_BRIGHTNESS_PKG, "Brightness", false, false),
            new AddonSpec("weather", "io.github.sumyabazar1.weather", "Weather", false, false),
            new AddonSpec("world-clock", "io.github.savioronezero.worldclock", "World Clock", false, false),
            new AddonSpec("capacity-stats", "com.lionlev.tv.capacity", "Capacity Stats", false, false),
            new AddonSpec("radio", LocalAdbClient.ADDON_RADIO_PKG, "Radio", false, false),
    };

    static final class Report {
        final String versionName;
        final long versionCode;
        final String deviceModel;
        final int sdkInt;
        final long availMemMb;
        final long totalMemMb;
        final long freeStorageMb;
        final boolean safeModeActive;
        final boolean hasCrashLog;
        final int recentCrashCount;
        final boolean needsAttention;
        final boolean needsPermissionRepair;
        final List<CheckItem> items;

        Report(String versionName, long versionCode, String deviceModel, int sdkInt,
               long availMemMb, long totalMemMb, long freeStorageMb,
               boolean safeModeActive, boolean hasCrashLog, int recentCrashCount,
               boolean needsAttention, boolean needsPermissionRepair, List<CheckItem> items) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.deviceModel = deviceModel;
            this.sdkInt = sdkInt;
            this.availMemMb = availMemMb;
            this.totalMemMb = totalMemMb;
            this.freeStorageMb = freeStorageMb;
            this.safeModeActive = safeModeActive;
            this.hasCrashLog = hasCrashLog;
            this.recentCrashCount = recentCrashCount;
            this.needsAttention = needsAttention;
            this.needsPermissionRepair = needsPermissionRepair;
            this.items = Collections.unmodifiableList(items);
        }
    }

    private SystemDiagnostics() { }

    /** Fast lightweight check for showing a warning dot on Settings tabs without heavy queries. */
    static boolean hasAttentionNeeded(Context ctx) {
        if (CrashWatchdog.isSafeModeActive(ctx)) return true;
        if (!HomeKeyService.isServiceRunning()) {
            String enabled = readEnabledAccessibility(ctx);
            if (containsService(enabled, ctx.getPackageName() + "/.HomeKeyService")
                    || FeaturePrefs.isHomeRedirectEnabled(ctx)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    static Report inspect(Context ctx) {
        Context app = ctx.getApplicationContext();
        PackageManager pm = app.getPackageManager();
        String versionName = SelfUpdater.installedVersionName(app);
        long versionCode = 0L;
        try {
            PackageInfo pi = pm.getPackageInfo(app.getPackageName(), 0);
            versionCode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception ignored) {
        }
        String model = ((Build.MANUFACTURER != null ? Build.MANUFACTURER + " " : "")
                + (Build.MODEL != null ? Build.MODEL : "")).trim();

        long availMemMb = -1L;
        long totalMemMb = 0L;
        try {
            ActivityManager am = app.getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                availMemMb = mi.availMem / (1024L * 1024L);
                totalMemMb = mi.totalMem / (1024L * 1024L);
            }
        } catch (RuntimeException ignored) {
        }

        long freeStorageMb = -1L;
        try {
            StatFs sf = new StatFs(app.getFilesDir().getAbsolutePath());
            freeStorageMb = sf.getAvailableBytes() / (1024L * 1024L);
        } catch (RuntimeException ignored) {
        }

        boolean safeMode = CrashWatchdog.isSafeModeActive(app);
        boolean hasLog = CrashWatchdog.hasCrashLog(app);
        int recentCrashes = CrashWatchdog.recentCrashCount(app);
        boolean isDefaultHome = FeaturePrefs.isMatcherDefaultHome(app);
        boolean redirectOn = FeaturePrefs.isHomeRedirectEnabled(app);
        boolean homeKeyRunning = HomeKeyService.isServiceRunning();
        String enabledA11y = readEnabledAccessibility(app);
        boolean homeKeyListed = containsService(enabledA11y, app.getPackageName() + "/.HomeKeyService");

        List<CheckItem> items = new ArrayList<>();
        boolean needsRepair = false;

        // 1. Default Home / Home Redirect
        if (isDefaultHome) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_home),
                    ctx.getString(R.string.diag_home_default),
                    Severity.OK));
        } else if (redirectOn && homeKeyRunning) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_home),
                    ctx.getString(R.string.diag_home_redirect),
                    Severity.OK));
        } else {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_home),
                    ctx.getString(R.string.diag_home_not_set),
                    Severity.WARN));
        }

        // 2. HomeKeyService Accessibility
        if (homeKeyRunning) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_homekey),
                    ctx.getString(R.string.diag_service_bound),
                    Severity.OK));
        } else if (homeKeyListed) {
            needsRepair = true;
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_homekey),
                    ctx.getString(R.string.diag_service_stale),
                    Severity.ERROR));
        } else {
            needsRepair = true;
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_homekey),
                    ctx.getString(R.string.diag_service_off),
                    Severity.WARN));
        }

        // 3. Core launcher permissions
        List<String> missingCore = new ArrayList<>();
        if (app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            missingCore.add("WRITE_SECURE_SETTINGS");
        }
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            missingCore.add("LOCATION");
        }
        if (!WatchNextRepository.hasPermission(app)) {
            missingCore.add("TV_LISTINGS");
        }
        if (!hasUsageStatsPermission(app)) {
            missingCore.add("USAGE_STATS");
        }
        if (missingCore.isEmpty()) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_core_perms),
                    ctx.getString(R.string.diag_all_granted),
                    Severity.OK));
        } else {
            needsRepair = true;
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_core_perms),
                    ctx.getString(R.string.diag_missing_list, joinComma(missingCore)),
                    Severity.WARN));
        }

        // 4. Installed Matcher add-ons & their verifiable permissions / services
        int installedCount = 0;
        List<String> addonIssues = new ArrayList<>();
        for (AddonSpec spec : OFFICIAL_ADDONS) {
            if (!isInstalled(pm, spec.packageName)) continue;
            installedCount++;
            if (spec.needsBluetoothConnect && Build.VERSION.SDK_INT >= 31) {
                if (pm.checkPermission(Manifest.permission.BLUETOOTH_CONNECT, spec.packageName)
                        != PackageManager.PERMISSION_GRANTED) {
                    addonIssues.add(spec.defaultName + " (BT)");
                }
            }
            if (spec.needsSleepService) {
                if (!containsService(enabledA11y, LocalAdbClient.ADDON_SLEEP_SERVICE)) {
                    addonIssues.add(spec.defaultName + " (A11y)");
                }
            }
        }
        if (installedCount == 0) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_addons),
                    ctx.getString(R.string.diag_addons_none),
                    Severity.OK));
        } else if (addonIssues.isEmpty()) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_addons),
                    ctx.getString(R.string.diag_addons_ok, installedCount),
                    Severity.OK));
        } else {
            needsRepair = true;
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_addons),
                    ctx.getString(R.string.diag_missing_list, joinComma(addonIssues)),
                    Severity.WARN));
        }

        // 5. Safe Mode & Crash Watchdog
        if (safeMode) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_watchdog),
                    ctx.getString(R.string.diag_safe_mode_active),
                    Severity.ERROR));
        } else if (recentCrashes > 0) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_watchdog),
                    ctx.getString(R.string.diag_crash_logged, recentCrashes),
                    Severity.WARN));
        } else if (hasLog) {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_watchdog),
                    ctx.getString(R.string.diag_view_crash_log),
                    Severity.WARN));
        } else {
            items.add(new CheckItem(
                    ctx.getString(R.string.diag_item_watchdog),
                    ctx.getString(FeaturePrefs.isCrashWatchdogEnabled(app)
                            ? R.string.diag_watchdog_ok : R.string.cc_off),
                    Severity.OK));
        }

        // 6. RAM & Free Storage
        Severity resSev = resourceSeverity(availMemMb, freeStorageMb);
        long displayAvailMem = Math.max(0L, availMemMb);
        long displayFreeStorage = Math.max(0L, freeStorageMb);
        items.add(new CheckItem(
                ctx.getString(R.string.diag_item_resources),
                ctx.getString(R.string.diag_resources_fmt, displayAvailMem, totalMemMb, displayFreeStorage),
                resSev));

        boolean attention = safeMode || needsRepair || resSev == Severity.ERROR;
        return new Report(versionName, versionCode, model, Build.VERSION.SDK_INT,
                displayAvailMem, totalMemMb, displayFreeStorage,
                safeMode, hasLog, recentCrashes, attention, needsRepair, items);
    }

    /** Formats a human-readable diagnostics + crash log report for Phone QR download. */
    static String formatPlainTextReport(Context ctx) {
        Report r = inspect(ctx);
        StringBuilder sb = new StringBuilder(2048);
        sb.append("Matcher System Diagnostics\n");
        sb.append("Version: v").append(r.versionName).append(" (code ").append(r.versionCode).append(")\n");
        sb.append("Device: ").append(r.deviceModel).append(" (Android API ").append(r.sdkInt).append(")\n");
        sb.append("Memory: ").append(r.availMemMb).append(" / ").append(r.totalMemMb).append(" MB free\n");
        sb.append("Storage: ").append(r.freeStorageMb).append(" MB free\n");
        sb.append("Safe Mode: ").append(r.safeModeActive ? "ACTIVE" : "off").append("\n\n");
        sb.append("Checks:\n");
        for (CheckItem item : r.items) {
            sb.append("  [").append(item.severity.name()).append("] ")
                    .append(item.title).append(": ").append(item.detail).append('\n');
        }
        String crashLog = CrashWatchdog.readLastCrashLog(ctx);
        if (!crashLog.isEmpty()) {
            sb.append("\n================ LAST CRASH LOG ================\n");
            sb.append(crashLog);
            if (!crashLog.endsWith("\n")) sb.append('\n');
        } else {
            sb.append("\nNo crash log recorded.\n");
        }
        return sb.toString();
    }

    /** Pure-JVM helper determining RAM / storage health severity (-1L = unknown/unavailable). */
    static Severity resourceSeverity(long availMemMb, long freeStorageMb) {
        if ((availMemMb >= 0L && availMemMb < 140L) || (freeStorageMb >= 0L && freeStorageMb < 120L)) {
            return Severity.ERROR;
        }
        if ((availMemMb >= 0L && availMemMb < 220L) || (freeStorageMb >= 0L && freeStorageMb < 250L)) {
            return Severity.WARN;
        }
        return Severity.OK;
    }

    /** Pure-JVM check whether an Accessibility component string is present in the colon-delimited setting. */
    static boolean containsService(@Nullable String enabledList, @Nullable String component) {
        if (enabledList == null || enabledList.trim().isEmpty() || component == null || component.isEmpty()) {
            return false;
        }
        String simpleClass = component.contains(".") ? component.substring(component.lastIndexOf('.') + 1) : component;
        String pkg = component.contains("/") ? component.substring(0, component.indexOf('/')) : "";
        for (String raw : enabledList.split(":")) {
            String e = raw.trim();
            if (e.equals(component)) return true;
            if (!pkg.isEmpty() && !simpleClass.isEmpty()
                    && e.startsWith(pkg + "/") && e.endsWith("." + simpleClass)) {
                return true;
            }
        }
        return false;
    }

    private static String readEnabledAccessibility(Context ctx) {
        try {
            String s = Settings.Secure.getString(
                    ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s == null ? "" : s;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean hasUsageStatsPermission(Context app) {
        try {
            AppOpsManager ops = app.getSystemService(AppOpsManager.class);
            if (ops == null) return false;
            int mode = Build.VERSION.SDK_INT >= 29
                    ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.getPackageName())
                    : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String joinComma(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
