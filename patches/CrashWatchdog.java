package com.gathin.tvhome;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Two-stage crash-loop safeguard with persistent crash diagnostics:
 * <ul>
 *   <li>Every uncaught crash saves a sanitized stack trace to {@code files/last-crash.txt} (capped at 16 KB)
 *       for inspection on TV (System Health &amp; Diagnostics) or on phone via QR setup ({@code /diagnostics}).</li>
 *   <li><b>Stage 1 (2 crashes within 5 min):</b> activates persisted <b>Safe Mode</b> ({@code files/safe-mode.flag})
 *       disabling AGSL Liquid Glass optics, live Aerial video, and custom wallpapers — works even when local
 *       TCP ADB is closed.</li>
 *   <li><b>Stage 2 (3 crashes within 5 min):</b> keeps Safe Mode active and also attempts a silent loopback ADB
 *       restore of the stock Google TV launcher (enabling {@code launcherx} BEFORE {@code setupwraith})
 *       so the user is never stuck on a black screen.</li>
 * </ul>
 */
final class CrashWatchdog {

    private static final String TAG = "CrashWatchdog";
    static final long WINDOW_MS = 5L * 60L * 1000L;
    static final int SAFE_MODE_THRESHOLD = 2;
    static final int CRASH_THRESHOLD = 3;
    static final int MAX_CRASH_LOG_CHARS = 16 * 1024;
    private static final String CRASH_FILE = "home-crashes.txt";
    private static final String CRASH_LOG_FILE = "last-crash.txt";
    private static final String SAFE_MODE_FILE = "safe-mode.flag";

    enum CrashAction {
        NONE,
        ENTER_SAFE_MODE,
        RESTORE_STOCK
    }

    private static volatile boolean installed;

    private CrashWatchdog() { }

    static synchronized void install(Context appCtx) {
        if (installed) return;
        installed = true;
        final Context app = appCtx.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                onUncaughtCrash(app, throwable);
            } catch (Throwable ignored) {
            } finally {
                if (previous != null) previous.uncaughtException(thread, throwable);
            }
        });
    }

    private static void onUncaughtCrash(Context app, @Nullable Throwable throwable) {
        File file = new File(app.getFilesDir(), CRASH_FILE);
        long now = System.currentTimeMillis();
        List<Long> recent = readTimestamps(file);
        CrashAction action = evaluateCrashAction(recent, now);
        writeTimestamps(file, recent);

        // Always persist the sanitized stack trace so the user can inspect it even if Watchdog recovery is off.
        writeCrashLog(app, throwable, now, recent.size());

        if (!FeaturePrefs.isCrashWatchdogEnabled(app)) return;
        Log.e(TAG, "Recorded launcher crash (" + recent.size() + "/" + CRASH_THRESHOLD + " in 5 min, action=" + action + ")", throwable);

        if (action == CrashAction.ENTER_SAFE_MODE || action == CrashAction.RESTORE_STOCK) {
            enterSafeMode(app);
        }
        if (action != CrashAction.RESTORE_STOCK) return;

        Log.e(TAG, "Crash-loop threshold reached — restoring stock Google TV launcher via loopback ADB");
        Thread recover = new Thread(() -> {
            boolean ok = LocalAdbClient.restoreStockLauncherSilent(app);
            if (ok) {
                clearHistory(app);
            }
        }, "crash-watchdog-recover");
        recover.start();
        try {
            recover.join(4500L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Pure-JVM helper: prunes entries outside the 5-minute window, appends {@code nowMs},
     * and determines whether to continue normally, activate Safe Mode ({@link #SAFE_MODE_THRESHOLD}),
     * or trigger the final loopback ADB stock-launcher restore ({@link #CRASH_THRESHOLD}).
     */
    static CrashAction evaluateCrashAction(List<Long> timestamps, long nowMs) {
        long cutoff = nowMs - WINDOW_MS;
        List<Long> kept = new ArrayList<>();
        for (Long ts : timestamps) {
            if (ts != null && ts >= cutoff && ts <= nowMs + 60_000L) {
                kept.add(ts);
            }
        }
        kept.add(nowMs);
        timestamps.clear();
        timestamps.addAll(kept);
        if (kept.size() >= CRASH_THRESHOLD) return CrashAction.RESTORE_STOCK;
        if (kept.size() >= SAFE_MODE_THRESHOLD) return CrashAction.ENTER_SAFE_MODE;
        return CrashAction.NONE;
    }

    /**
     * Pure-JVM compatibility helper: prunes entries outside the 5-minute window, appends {@code nowMs},
     * and returns true if {@link #CRASH_THRESHOLD} crashes occurred within {@link #WINDOW_MS}.
     */
    static boolean recordAndShouldRecover(List<Long> timestamps, long nowMs) {
        return evaluateCrashAction(timestamps, nowMs) == CrashAction.RESTORE_STOCK;
    }

    /** Pure-JVM formatter producing a sanitized, size-capped crash report for Diagnostics &amp; QR download. */
    static String formatCrashLog(@Nullable Throwable throwable, @Nullable String appVersion,
                                 @Nullable String deviceModel, int sdkInt, long nowMs, int recentCount) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        StringBuilder sb = new StringBuilder(1024);
        sb.append("Matcher Crash Report\n");
        sb.append("Timestamp: ").append(fmt.format(new Date(Math.max(0L, nowMs)))).append('\n');
        sb.append("Version: ").append(appVersion == null || appVersion.trim().isEmpty() ? "unknown" : appVersion.trim()).append('\n');
        sb.append("Device: ").append(deviceModel == null || deviceModel.trim().isEmpty() ? "unknown" : deviceModel.trim())
                .append(" (Android API ").append(sdkInt).append(")\n");
        sb.append("Recent crashes (5m): ").append(Math.max(1, recentCount)).append('\n');
        sb.append("---\n");
        if (throwable == null) {
            sb.append("(No exception details)\n");
        } else {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            throwable.printStackTrace(pw);
            pw.flush();
            sb.append(sw.toString());
        }
        if (sb.length() > MAX_CRASH_LOG_CHARS) {
            String suffix = "\n... (truncated)\n";
            return sb.substring(0, MAX_CRASH_LOG_CHARS - suffix.length()) + suffix;
        }
        return sb.toString();
    }

    static boolean isSafeModeActive(Context ctx) {
        try {
            return new File(ctx.getApplicationContext().getFilesDir(), SAFE_MODE_FILE).isFile();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static void enterSafeMode(Context ctx) {
        File flag = new File(ctx.getApplicationContext().getFilesDir(), SAFE_MODE_FILE);
        try (FileOutputStream fos = new FileOutputStream(flag, false)) {
            fos.write(Long.toString(System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        } catch (IOException ignored) {
        }
    }

    static void exitSafeMode(Context ctx) {
        File flag = new File(ctx.getApplicationContext().getFilesDir(), SAFE_MODE_FILE);
        //noinspection ResultOfMethodCallIgnored
        flag.delete();
        clearHistory(ctx);
    }

    static boolean hasCrashLog(Context ctx) {
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), CRASH_LOG_FILE);
            return f.isFile() && f.length() > 0L;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static String readLastCrashLog(Context ctx) {
        File f = new File(ctx.getApplicationContext().getFilesDir(), CRASH_LOG_FILE);
        if (!f.isFile() || f.length() <= 0L) return "";
        int maxBytes = Math.min((int) f.length(), MAX_CRASH_LOG_CHARS * 2);
        byte[] buf = new byte[maxBytes];
        try (FileInputStream fis = new FileInputStream(f)) {
            int off = 0;
            while (off < maxBytes) {
                int n = fis.read(buf, off, maxBytes - off);
                if (n <= 0) break;
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
    }

    static void clearLastCrashLog(Context ctx) {
        File f = new File(ctx.getApplicationContext().getFilesDir(), CRASH_LOG_FILE);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static void writeCrashLog(Context app, @Nullable Throwable throwable, long nowMs, int recentCount) {
        try {
            String ver = SelfUpdater.installedVersionName(app);
            String model = (Build.MANUFACTURER != null ? Build.MANUFACTURER + " " : "")
                    + (Build.MODEL != null ? Build.MODEL : "");
            String report = formatCrashLog(throwable, ver, model.trim(), Build.VERSION.SDK_INT, nowMs, recentCount);
            File logFile = new File(app.getFilesDir(), CRASH_LOG_FILE);
            try (FileOutputStream fos = new FileOutputStream(logFile, false)) {
                fos.write(report.getBytes(StandardCharsets.UTF_8));
                fos.getFD().sync();
            }
        } catch (Throwable ignored) {
        }
    }

    static void clearHistory(Context ctx) {
        File file = new File(ctx.getApplicationContext().getFilesDir(), CRASH_FILE);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    static int recentCrashCount(Context ctx) {
        File file = new File(ctx.getApplicationContext().getFilesDir(), CRASH_FILE);
        long now = System.currentTimeMillis();
        long cutoff = now - WINDOW_MS;
        int count = 0;
        for (Long ts : readTimestamps(file)) {
            if (ts != null && ts >= cutoff && ts <= now + 60_000L) count++;
        }
        return count;
    }

    private static List<Long> readTimestamps(File file) {
        List<Long> out = new ArrayList<>();
        if (!file.exists()) return out;
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    try {
                        out.add(Long.parseLong(trimmed));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    private static void writeTimestamps(File file, List<Long> list) {
        try (FileWriter fw = new FileWriter(file, false)) {
            for (Long ts : list) {
                fw.write(Long.toString(ts));
                fw.write('\n');
            }
        } catch (IOException ignored) {
        }
    }
}
