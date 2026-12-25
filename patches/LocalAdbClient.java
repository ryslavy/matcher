package com.gathin.tvhome;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.crypto.Cipher;

/**
 * Pure-Java loopback ADB client talking strictly to {@code 127.0.0.1:5555} with a locally generated
 * RSA-2048 keypair stored in private app files. Only executes strictly whitelisted maintenance
 * commands (grant {@code READ_TV_LISTINGS}, safe force-stop of non-protected apps, and safe MiTV
 * stock-launcher restore following {@code launcherx} -> {@code setupwraith} -> {@code sync} order).
 */
final class LocalAdbClient implements Closeable {

    private static final String TAG = "LocalAdbClient";
    private static final String LOOPBACK = "127.0.0.1";
    private static final int PORT = 5555;
    private static final int CNXN = 0x4e584e43;
    private static final int AUTH = 0x48545541;
    private static final int OPEN = 0x4e45504f;
    private static final int OKAY = 0x59414b4f;
    private static final int CLSE = 0x45534c43;
    private static final int WRTE = 0x45545257;
    private static final int STLS = 0x534c5453;
    private static final int VERSION = 0x01000001;
    private static final int MAX_DATA = 256 * 1024;
    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_RSAPUBLICKEY = 3;
    private static final byte[] SHA1_PREFIX = {
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    };
    private static final Pattern SAFE_PACKAGE = Pattern.compile("^[a-zA-Z0-9._]{2,120}$");

    private static final String STOCK_LAUNCHER_PKG = "com.google.android.apps.tv.launcherx";
    private static final String STOCK_LAUNCHER_ACT = "com.google.android.apps.tv.launcherx/.MainActivity";
    private static final String SETUPWRAITH_PKG = "com.google.android.tungsten.setupwraith";
    static final String SKYWORTH_KEY_SERVICE_PKG = "com.smartdevice.global.service";
    private static final String HOME_QUERY =
            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME";

    static final String[] KNOWN_STOCK_LAUNCHERS = {
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
            "com.mitv.tvhome",
            "com.droidlogic.mboxlauncher",
            "com.coocaa.tvhome",
    };

    static final String ADDON_HEADPHONES_PKG = "io.github.maxhayim.headphones";
    static final String ADDON_BT_CONNECT_PKG = "com.gathin.btconnect";
    static final String ADDON_SLEEP_TIMER_PKG = "io.github.luyzfernando08.sleeptimer";
    static final String ADDON_SLEEP_SERVICE = "io.github.luyzfernando08.sleeptimer/.SleepService";
    static final String ADDON_QUIET_HOURS_PKG = "io.github.maxhayim.quiethours";
    static final String ADDON_BRIGHTNESS_PKG = "io.github.maxhayim.brightness";
    static final String ADDON_RADIO_PKG = "com.ryslavy.matcher.radio";

    static final class RepairSummary {
        final int addonsRepaired;
        final boolean sleepServiceBound;

        RepairSummary(int addonsRepaired, boolean sleepServiceBound) {
            this.addonsRepaired = addonsRepaired;
            this.sleepServiceBound = sleepServiceBound;
        }
    }

    enum DefaultHomeResult {
        SUCCESS,
        ALREADY_DEFAULT,
        WIFI_OWNED_BY_SETUPWRAITH,
        BLOCKED_USE_ACCESSIBILITY
    }

    interface ApprovalListener {
        void onWaitingForApproval();
    }

    private static final class Message {
        int command;
        int arg0;
        int arg1;
        byte[] data;
    }

    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;
    private int nextLocalId = 1;

    private LocalAdbClient(Socket socket) throws IOException {
        this.socket = socket;
        this.in = new DataInputStream(socket.getInputStream());
        this.out = socket.getOutputStream();
    }

    // ---- Whitelisted safe high-level actions ----------------------------------------------------

    /** Grants READ_TV_LISTINGS + GET_USAGE_STATS to this launcher via loopback ADB. */
    static String grantTvPermissions(Context ctx, @Nullable ApprovalListener approval) throws IOException {
        String pkg = ctx.getPackageName();
        try (LocalAdbClient adb = connect(ctx, 45_000, approval)) {
            StringBuilder out = new StringBuilder();
            out.append(adb.shell("pm grant " + pkg + " android.permission.READ_TV_LISTINGS"));
            out.append(adb.shell("appops set " + pkg + " GET_USAGE_STATS allow"));
            adb.shell("sync");
            return out.toString().trim();
        }
    }

    /**
     * Silently force-stops a single non-protected user package over loopback ADB if already
     * authorized (never pops an ADB approval dialog mid-Recents). Returns true on success.
     */
    static boolean forceStopSilent(Context ctx, String pkg) {
        if (!isSafeForceStopPackage(ctx, pkg)) return false;
        if (AppForceStopper.isAlreadyStopped(ctx, pkg)) return true;
        LocalAdbClient adb = connectSilent(ctx);
        if (adb == null) return false;
        try (LocalAdbClient c = adb) {
            c.shell("am force-stop " + pkg);
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Silent force-stop failed for " + pkg + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Silently force-stops a batch of safe running packages over a single loopback ADB socket
     * (never pops an ADB approval dialog). Returns true if every running target was handled
     * silently (or none needed stopping), or false if silent loopback ADB is unavailable.
     */
    static boolean forceStopBatchSilent(Context ctx, @Nullable List<String> packages) {
        if (packages == null || packages.isEmpty()) return true;
        List<String> targets = new ArrayList<>();
        for (String pkg : packages) {
            if (isSafeForceStopPackage(ctx, pkg) && !AppForceStopper.isAlreadyStopped(ctx, pkg)
                    && !targets.contains(pkg)) {
                targets.add(pkg);
            }
        }
        if (targets.isEmpty()) return true;
        LocalAdbClient adb = connectSilent(ctx);
        if (adb == null) return false;
        try (LocalAdbClient c = adb) {
            final int chunkSize = 16;
            for (int i = 0; i < targets.size(); i += chunkSize) {
                List<String> chunk = targets.subList(i, Math.min(i + chunkSize, targets.size()));
                String cmd = buildBatchForceStopShell(chunk);
                if (!cmd.isEmpty()) c.shell(cmd);
            }
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Silent batch force-stop failed: " + e.getMessage());
            return false;
        }
    }

    /** Pure-JVM helper building a single shell command for safe force-stop packages. */
    static String buildBatchForceStopShell(@Nullable List<String> packages) {
        if (packages == null || packages.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (String pkg : packages) {
            if (!isSafeForceStopPackageName(pkg, null)) continue;
            if (!seen.add(pkg)) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append("am force-stop ").append(pkg);
        }
        return sb.toString();
    }

    /**
     * One-click ADB repair: grants all Matcher core permissions &amp; appops, grants required
     * Bluetooth / Overlay / Exact-Alarm / Auto-Start permissions to all installed Matcher add-ons,
     * and atomically re-binds {@code HomeKeyService} (plus {@code SleepService} if installed).
     */
    static RepairSummary repairAllPermissionsAndAddons(Context ctx, @Nullable ApprovalListener approval)
            throws IOException {
        String myPkg = ctx.getPackageName();
        String myService = myPkg + "/.HomeKeyService";
        java.util.List<String> installedAddons = detectInstalledPermissionAddons(ctx);
        try (LocalAdbClient adb = connect(ctx, 45_000, approval)) {
            return grantMatcherCorePermissionsAndService(adb, myPkg, myService, installedAddons);
        }
    }

    /** Detects which permission-needing Matcher add-ons are currently installed on the TV. */
    static java.util.List<String> detectInstalledPermissionAddons(Context ctx) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String[] candidates = {
                ADDON_HEADPHONES_PKG, ADDON_BT_CONNECT_PKG, ADDON_SLEEP_TIMER_PKG,
                ADDON_QUIET_HOURS_PKG, ADDON_BRIGHTNESS_PKG, ADDON_RADIO_PKG
        };
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        for (String pkg : candidates) {
            try {
                pm.getPackageInfo(pkg, 0);
                out.add(pkg);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** Pure-JVM helper building whitelisted permission/appops shell commands for installed add-ons. */
    static String buildAddonPermissionsShell(@Nullable java.util.List<String> installedAddons) {
        if (installedAddons == null || installedAddons.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String pkg : installedAddons) {
            if (ADDON_HEADPHONES_PKG.equals(pkg)) {
                sb.append("pm grant ").append(pkg).append(" android.permission.BLUETOOTH_CONNECT 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" APP_AUTO_START allow 2>/dev/null; ");
            } else if (ADDON_BT_CONNECT_PKG.equals(pkg)) {
                sb.append("pm grant ").append(pkg).append(" android.permission.BLUETOOTH_CONNECT 2>/dev/null; ");
            } else if (ADDON_SLEEP_TIMER_PKG.equals(pkg)) {
                sb.append("cmd appops set ").append(pkg).append(" SYSTEM_ALERT_WINDOW allow 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" SCHEDULE_EXACT_ALARM allow 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" AUTO_START allow 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" APP_AUTO_START allow 2>/dev/null; ");
            } else if (ADDON_QUIET_HOURS_PKG.equals(pkg)) {
                sb.append("cmd appops set ").append(pkg).append(" APP_AUTO_START allow 2>/dev/null; ");
            } else if (ADDON_BRIGHTNESS_PKG.equals(pkg)) {
                sb.append("cmd appops set ").append(pkg).append(" SYSTEM_ALERT_WINDOW allow 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" APP_AUTO_START allow 2>/dev/null; ");
            } else if (ADDON_RADIO_PKG.equals(pkg)) {
                sb.append("cmd appops set ").append(pkg).append(" APP_AUTO_START allow 2>/dev/null; ");
            }
        }
        return sb.toString();
    }

    /**
     * Safely sets Matcher as the TV's default Home launcher via loopback ADB:
     * enforces the Android 14 SetupWraith Wi-Fi ownership guard, disables SetupWraith BEFORE
     * the stock launcher, verifies the handover (rolling back automatically if blocked by firmware),
     * grants key runtime permissions, binds {@link HomeKeyService}, and syncs disk.
     */
    static DefaultHomeResult setAsDefaultLauncher(Context ctx, @Nullable ApprovalListener approval) throws IOException {
        String myPkg = ctx.getPackageName();
        String myHome = myPkg + "/.MainActivity";
        String myService = myPkg + "/.HomeKeyService";
        try (LocalAdbClient adb = connect(ctx, 45_000, approval)) {
            String currentHome = parseResolvedHomePackage(adb.shell(HOME_QUERY));
            java.util.List<String> installedAddons = detectInstalledPermissionAddons(ctx);
            if (myPkg.equals(currentHome)) {
                grantMatcherCorePermissionsAndService(adb, myPkg, myService, installedAddons);
                return DefaultHomeResult.ALREADY_DEFAULT;
            }

            String stockPkg = "";
            if (isKnownStockLauncher(currentHome)) {
                stockPkg = currentHome;
            } else if ("android".equals(currentHome)) {
                String claimants = adb.shell(
                        "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME");
                for (String known : KNOWN_STOCK_LAUNCHERS) {
                    if (claimants.contains(known + "/")) {
                        stockPkg = known;
                        break;
                    }
                }
            }

            // Skyworth/Coocaa safety guard (CleanYourTV #2973 / PR #4132): disabling launcherx when
            // com.smartdevice.global.service is present and 2+ Android users exist causes remote app
            // buttons to crash the persistent key service until RescueParty resets settings.
            if (STOCK_LAUNCHER_PKG.equals(stockPkg)) {
                String keySvc = adb.shell("pm path " + SKYWORTH_KEY_SERVICE_PKG + " 2>/dev/null");
                if (keySvc.contains("package:")) {
                    String usersOut = adb.shell("pm list users 2>/dev/null");
                    if (isSkyworthMultiUserBlocked(stockPkg, keySvc, usersOut)) {
                        Log.w(TAG, "Skyworth/Coocaa multi-user guard (#2973): keeping launcherx; use Accessibility redirect");
                        return DefaultHomeResult.BLOCKED_USE_ACCESSIBILITY;
                    }
                }
            }

            boolean disabledSetupWraith = false;
            String swEnabled = adb.shell("pm list packages -e " + SETUPWRAITH_PKG);
            boolean setupWraithActive = swEnabled.contains("package:" + SETUPWRAITH_PKG);
            if (setupWraithActive && (STOCK_LAUNCHER_PKG.equals(stockPkg) || stockPkg.isEmpty())) {
                String wifiOut = adb.shell("dumpsys wifi | grep -E 'cname=|creatorName' 2>/dev/null");
                if (wifiOwnedBySetupWraith(wifiOut)) {
                    return DefaultHomeResult.WIFI_OWNED_BY_SETUPWRAITH;
                }
                adb.shell("pm disable-user --user 0 " + SETUPWRAITH_PKG);
                disabledSetupWraith = true;
            }

            if (!stockPkg.isEmpty()) {
                FeaturePrefs.setLastStockLauncher(ctx, stockPkg);
                adb.shell("pm disable-user --user 0 " + stockPkg);
            }

            String setHomeOut = adb.shell("cmd package set-home-activity --user 0 " + myHome);
            String nowHome = parseResolvedHomePackage(adb.shell(HOME_QUERY));
            boolean handedOver = myPkg.equals(nowHome)
                    || ("android".equals(nowHome) && setHomeOut.contains("Success"));

            if (!handedOver) {
                // Safe rollback in exact reverse order: stock launcher FIRST, SetupWraith SECOND.
                if (!stockPkg.isEmpty()) {
                    adb.shell("pm enable --user 0 " + stockPkg);
                    String rbComp = parseResolvedComponent(adb.shell(
                            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME "
                                    + stockPkg));
                    if (rbComp.isEmpty() && STOCK_LAUNCHER_PKG.equals(stockPkg)) {
                        rbComp = STOCK_LAUNCHER_ACT;
                    }
                    if (!rbComp.isEmpty() && SAFE_COMPONENT.matcher(rbComp).matches()) {
                        adb.shell("cmd package set-home-activity --user 0 " + rbComp);
                    }
                }
                if (disabledSetupWraith) {
                    adb.shell("pm enable --user 0 " + SETUPWRAITH_PKG);
                }
                adb.shell("sync");
                return DefaultHomeResult.BLOCKED_USE_ACCESSIBILITY;
            }

            grantMatcherCorePermissionsAndService(adb, myPkg, myService, installedAddons);
            return DefaultHomeResult.SUCCESS;
        }
    }

    private static RepairSummary grantMatcherCorePermissionsAndService(
            LocalAdbClient adb, String myPkg, String myService,
            @Nullable java.util.List<String> installedAddons) throws IOException {
        String addonCmds = buildAddonPermissionsShell(installedAddons);
        adb.shell("pm grant " + myPkg + " android.permission.WRITE_SECURE_SETTINGS 2>/dev/null; "
                + "pm grant " + myPkg + " android.permission.ACCESS_FINE_LOCATION 2>/dev/null; "
                + "pm grant " + myPkg + " android.permission.READ_TV_LISTINGS 2>/dev/null; "
                + "cmd appops set " + myPkg + " GET_USAGE_STATS allow 2>/dev/null; "
                + "cmd appops set " + myPkg + " AUTO_START allow 2>/dev/null; "
                + "cmd appops set " + myPkg + " APP_AUTO_START allow 2>/dev/null; "
                + addonCmds
                + "appops write-settings 2>/dev/null; "
                + "cmd notification allow_listener " + myPkg + "/.GuardRevival 2>/dev/null; true");
        String prev = sanitizeAccessibilityList(adb.shell("settings get secure enabled_accessibility_services"));
        String merged = mergeAccessibilityService(prev, myService);
        boolean hasSleep = installedAddons != null && installedAddons.contains(ADDON_SLEEP_TIMER_PKG);
        if (hasSleep) {
            merged = mergeAccessibilityService(merged, ADDON_SLEEP_SERVICE);
        }
        adb.shell("settings put secure enabled_accessibility_services ''; settings put secure accessibility_enabled 0");
        SystemClock.sleep(800);
        adb.shell("settings put secure enabled_accessibility_services '" + merged
                + "'; settings put secure accessibility_enabled 1; sync");
        return new RepairSummary(installedAddons == null ? 0 : installedAddons.size(), hasSleep);
    }

    /**
     * Restores the stock TV launcher safely, strictly obeying the Android 14 re-enable order:
     * stock launcher FIRST, set HOME, THEN {@code setupwraith}, then {@code sync}.
     */
    static void restoreStockLauncher(Context ctx, @Nullable ApprovalListener approval) throws IOException {
        try (LocalAdbClient adb = connect(ctx, 45_000, approval)) {
            runStockRestoreCommands(ctx, adb);
        }
    }

    /** Silent variant used by {@link CrashWatchdog} when no UI approval can be shown. */
    static boolean restoreStockLauncherSilent(Context ctx) {
        LocalAdbClient adb = connectSilent(ctx);
        if (adb == null) return false;
        try (LocalAdbClient c = adb) {
            runStockRestoreCommands(ctx, c);
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Watchdog silent restore failed", e);
            return false;
        }
    }

    private static void runStockRestoreCommands(Context ctx, LocalAdbClient adb) throws IOException {
        // Order matters on Android 14 Google TV: enable stock launcher BEFORE setupwraith!
        String saved = FeaturePrefs.lastStockLauncher(ctx);
        String stockPkg = (!saved.isEmpty() && SAFE_PACKAGE.matcher(saved).matches()) ? saved : STOCK_LAUNCHER_PKG;
        String enableOut = adb.shell("pm enable --user 0 " + stockPkg);
        String resolved = adb.shell(
                "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME "
                        + stockPkg).trim();
        String component = parseResolvedComponent(resolved);
        if (component.isEmpty() && STOCK_LAUNCHER_PKG.equals(stockPkg)) {
            component = STOCK_LAUNCHER_ACT;
        }
        boolean stockEnabledOk = enableOut != null
                && !enableOut.toLowerCase(java.util.Locale.US).contains("exception")
                && !enableOut.toLowerCase(java.util.Locale.US).contains("error")
                && (!component.isEmpty() && SAFE_COMPONENT.matcher(component).matches());
        if (!stockEnabledOk) {
            throw new IOException("Refusing to re-enable setupwraith because stock launcher could not be enabled: "
                    + (enableOut != null ? enableOut.trim() : ""));
        }
        adb.shell("cmd package set-home-activity --user 0 " + component);
        adb.shell("pm enable --user 0 " + SETUPWRAITH_PKG);
        adb.shell("sync");
    }

    static final String DEFAULT_GOOGLE_DREAM = "com.google.android.apps.tv.dreamx/.service.Backdrop";
    private static final Pattern SAFE_COMPONENT = Pattern.compile("^[a-zA-Z0-9._]{2,120}/[a-zA-Z0-9._$]{2,120}$");

    static final class ScreensaverOption {
        final String component;
        final String label;
        final String packageName;
        final boolean isMatcher;

        ScreensaverOption(String component, String label, String packageName, boolean isMatcher) {
            this.component = component;
            this.label = label;
            this.packageName = packageName;
            this.isMatcher = isMatcher;
        }
    }

    static boolean isMatcherScreensaverComponent(@Nullable String active, @Nullable String myPkg) {
        if (active == null || myPkg == null || myPkg.isEmpty()) return false;
        String t = active.trim();
        return t.equals(myPkg + "/.ClockDream")
                || t.equals(myPkg + "/" + myPkg + ".ClockDream")
                || t.contains(myPkg + "/.ClockDream")
                || t.contains(myPkg + "/" + myPkg + ".ClockDream");
    }

    static boolean matchesScreensaverComponent(@Nullable String active, @Nullable String candidate) {
        if (active == null || candidate == null) return false;
        String a = active.trim();
        String c = candidate.trim();
        if (a.isEmpty() || c.isEmpty()) return false;
        if (a.equals(c)) return true;
        // Compare normalized flattened ComponentName (handles short pkg/.Cls vs full pkg/pkg.Cls)
        String na = normalizeComponentString(a);
        String nc = normalizeComponentString(c);
        return !na.isEmpty() && na.equals(nc);
    }

    static String normalizeComponentString(@Nullable String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        int comma = t.indexOf(',');
        if (comma >= 0) t = t.substring(0, comma).trim();
        int slash = t.indexOf('/');
        if (slash <= 0 || slash >= t.length() - 1) return t;
        String pkg = t.substring(0, slash);
        String cls = t.substring(slash + 1);
        if (cls.startsWith(".")) cls = pkg + cls;
        return pkg + "/" + cls;
    }

    static String activeSystemScreensaverComponent(Context ctx) {
        try {
            String cur = android.provider.Settings.Secure.getString(
                    ctx.getContentResolver(), "screensaver_components");
            return cur == null ? "" : cur.trim();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    static boolean isMatcherDefaultScreensaver(Context ctx) {
        return isMatcherScreensaverComponent(activeSystemScreensaverComponent(ctx), ctx.getPackageName());
    }

    /** Lists every installed Android TV / Google TV DreamService screensaver (Matcher, Google Ambient, user apps). */
    static List<ScreensaverOption> listInstalledScreensavers(Context ctx) {
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        String myPkg = ctx.getPackageName();
        List<android.content.pm.ResolveInfo> services = pm.queryIntentServices(
                new android.content.Intent("android.service.dreams.DreamService"),
                android.content.pm.PackageManager.GET_META_DATA);
        List<ScreensaverOption> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (services != null) {
            for (android.content.pm.ResolveInfo ri : services) {
                if (ri == null || ri.serviceInfo == null) continue;
                String pkg = ri.serviceInfo.packageName;
                String cls = ri.serviceInfo.name;
                if (pkg == null || cls == null || pkg.isEmpty() || cls.isEmpty()) continue;
                android.content.ComponentName cn = new android.content.ComponentName(pkg, cls);
                String norm = normalizeComponentString(cn.flattenToString());
                if (!seen.add(norm)) continue;
                String flat = cn.flattenToShortString();
                boolean isMatcher = myPkg.equals(pkg);
                String label = "";
                try {
                    CharSequence svcLabel = ri.loadLabel(pm);
                    if (svcLabel != null) label = svcLabel.toString().trim();
                } catch (RuntimeException ignored) {
                }
                if (label.isEmpty() || label.equals(cls)) {
                    try {
                        CharSequence appLabel = pm.getApplicationLabel(ri.serviceInfo.applicationInfo);
                        if (appLabel != null) label = appLabel.toString().trim();
                    } catch (RuntimeException ignored) {
                    }
                }
                if (label.isEmpty()) label = pkg;
                out.add(new ScreensaverOption(flat, label, pkg, isMatcher));
            }
        }
        out.sort((a, b) -> {
            if (a.isMatcher != b.isMatcher) return a.isMatcher ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return out;
    }

    /** Human-readable name of the currently active system screensaver (or null if unknown). */
    @Nullable
    static String activeScreensaverLabel(Context ctx) {
        String active = activeSystemScreensaverComponent(ctx);
        if (active.isEmpty()) return null;
        for (ScreensaverOption opt : listInstalledScreensavers(ctx)) {
            if (matchesScreensaverComponent(active, opt.component)) {
                return opt.label;
            }
        }
        return null;
    }

    /**
     * Launches the user's configured screensaver from manual triggers (Back on Home, Control Center,
     * remote button, or Home idle timer). Respects any third-party or custom DreamService chosen in
     * Android System Settings or Matcher's screensaver picker unless the user explicitly selected
     * "Always Matcher".
     */
    static boolean launchConfiguredScreensaver(Context ctx) {
        boolean forceMatcher = FeaturePrefs.SAVER_LAUNCH_MATCHER.equals(FeaturePrefs.screensaverLaunchMode(ctx));
        if (!forceMatcher && !isMatcherDefaultScreensaver(ctx)) {
            String active = activeSystemScreensaverComponent(ctx);
            if (!active.isEmpty()) {
                android.content.Intent somn = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .setClassName("com.android.systemui", "com.android.systemui.Somnambulator")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (tryStartActivity(ctx, somn)) return true;
                android.content.Intent sleep = new android.content.Intent("com.google.android.pano.action.SLEEP")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (tryStartActivity(ctx, sleep)) return true;
            }
        }
        android.content.Intent clock = new android.content.Intent(ctx, ClockActivity.class);
        if (!(ctx instanceof android.app.Activity)) {
            clock.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return tryStartActivity(ctx, clock);
    }

    private static boolean tryStartActivity(Context ctx, android.content.Intent intent) {
        try {
            ctx.startActivity(intent);
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            return false;
        }
    }

    static String buildSetScreensaverShellCommand(String component) {
        String safe = (component != null && SAFE_COMPONENT.matcher(component.trim()).matches())
                ? component.trim() : DEFAULT_GOOGLE_DREAM;
        return "settings put secure screensaver_components '" + safe + "'; "
                + "settings put secure screensaver_enabled 1; "
                + "settings put secure screensaver_activate_on_sleep 1; "
                + "settings put secure screensaver_activate_on_dock 1; sync";
    }

    /**
     * Sets Matcher's {@link ClockDream} as the system screensaver (or restores the previous/Google Ambient
     * screensaver). Uses instant {@code WRITE_SECURE_SETTINGS} when already granted, seamlessly falling back
     * to loopback ADB on boxes where the permission has not been granted yet.
     */
    static void setDefaultScreensaver(Context ctx, boolean useMatcher, @Nullable ApprovalListener approval)
            throws IOException {
        String myPkg = ctx.getPackageName();
        String target;
        if (useMatcher) {
            target = myPkg + "/.ClockDream";
        } else {
            String saved = FeaturePrefs.lastSystemScreensaver(ctx);
            target = (!saved.isEmpty() && SAFE_COMPONENT.matcher(saved).matches())
                    ? saved : DEFAULT_GOOGLE_DREAM;
        }
        setSystemScreensaverComponent(ctx, target, approval);
    }

    /** Sets any installed {@link android.service.dreams.DreamService} component as the system screensaver. */
    static void setSystemScreensaverComponent(Context ctx, String targetComponent, @Nullable ApprovalListener approval)
            throws IOException {
        String target = targetComponent != null ? targetComponent.trim() : "";
        if (!SAFE_COMPONENT.matcher(target).matches()) {
            throw new IOException("Invalid screensaver component: " + target);
        }
        String myPkg = ctx.getPackageName();
        String current = activeSystemScreensaverComponent(ctx);
        if (isMatcherScreensaverComponent(target, myPkg)
                && !current.isEmpty() && !isMatcherScreensaverComponent(current, myPkg)
                && SAFE_COMPONENT.matcher(current).matches()) {
            FeaturePrefs.setLastSystemScreensaver(ctx, current);
        }
        if (ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try {
                android.content.ContentResolver cr = ctx.getContentResolver();
                android.provider.Settings.Secure.putString(cr, "screensaver_components", target);
                android.provider.Settings.Secure.putInt(cr, "screensaver_enabled", 1);
                android.provider.Settings.Secure.putInt(cr, "screensaver_activate_on_sleep", 1);
                android.provider.Settings.Secure.putInt(cr, "screensaver_activate_on_dock", 1);
                return;
            } catch (SecurityException ignored) {
                // Fall through to Local ADB below
            }
        }
        try (LocalAdbClient adb = connect(ctx, 45_000, approval)) {
            adb.shell(buildSetScreensaverShellCommand(target));
        }
    }

    /** Pure guard for CleanYourTV #2973 / PR #4132 (Skyworth/Coocaa multi-user key-service crash). */
    static boolean isSkyworthMultiUserBlocked(@Nullable String stockPkg,
                                              @Nullable String keyServicePathOut,
                                              @Nullable String listUsersOut) {
        if (!STOCK_LAUNCHER_PKG.equals(stockPkg)) return false;
        if (keyServicePathOut == null || !keyServicePathOut.contains("package:")) return false;
        if (listUsersOut == null || listUsersOut.isEmpty()) return false;
        int users = 0;
        for (String line : listUsersOut.split("\n")) {
            if (line.contains("UserInfo{")) users++;
        }
        return users > 1;
    }

    static boolean isKnownStockLauncher(@Nullable String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (String known : KNOWN_STOCK_LAUNCHERS) {
            if (known.equals(pkg)) return true;
        }
        return false;
    }

    static boolean wifiOwnedBySetupWraith(@Nullable String dumpsysWifi) {
        if (dumpsysWifi == null || dumpsysWifi.isEmpty()) return false;
        for (String line : dumpsysWifi.split("\n")) {
            if ((line.contains("cname=") || line.contains("creatorName"))
                    && line.toLowerCase(java.util.Locale.ROOT).contains("setupwraith")) {
                return true;
            }
        }
        return false;
    }

    static String parseResolvedComponent(@Nullable String resolveOutput) {
        if (resolveOutput == null) return "";
        String last = "";
        for (String raw : resolveOutput.split("\n")) {
            String line = raw.trim();
            if (!line.isEmpty()) last = line;
        }
        return last.contains("/") ? last : "";
    }

    static String parseResolvedHomePackage(@Nullable String resolveOutput) {
        if (resolveOutput == null) return "";
        String last = "";
        for (String raw : resolveOutput.split("\n")) {
            String line = raw.trim();
            if (!line.isEmpty()) last = line;
        }
        if (last.isEmpty()) return "";
        int slash = last.indexOf('/');
        return slash > 0 ? last.substring(0, slash) : last;
    }

    static String sanitizeAccessibilityList(@Nullable String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed)) return "";
        StringBuilder clean = new StringBuilder();
        for (String entry : trimmed.split(":")) {
            String e = entry.trim();
            if (e.isEmpty() || !SAFE_COMPONENT.matcher(e).matches()) continue;
            if (clean.length() > 0) clean.append(':');
            clean.append(e);
        }
        return clean.toString();
    }

    static String mergeAccessibilityService(@Nullable String existing, String component) {
        String raw = sanitizeAccessibilityList(existing);
        if (raw.isEmpty()) return component;
        int slash = component.indexOf('/');
        String pkgPrefix = slash > 0 ? component.substring(0, slash + 1) : "";
        String simpleClass = component.contains(".") ? component.substring(component.lastIndexOf('.') + 1) : component;
        for (String entry : raw.split(":")) {
            String e = entry.trim();
            if (e.equals(component)) {
                return raw;
            }
            if (!pkgPrefix.isEmpty() && e.startsWith(pkgPrefix)
                    && !simpleClass.isEmpty() && e.endsWith("." + simpleClass)) {
                return raw;
            }
        }
        return raw + ":" + component;
    }

    /** Pure-JVM package-name filter shared by single and batch silent force-stop. */
    static boolean isSafeForceStopPackageName(@Nullable String pkg, @Nullable String selfPkg) {
        if (pkg == null || !SAFE_PACKAGE.matcher(pkg).matches()) return false;
        if (pkg.startsWith("com.android.systemui") || pkg.equals("android")) return false;
        return AppForceStopper.isForceStoppable(pkg, selfPkg);
    }

    static boolean isSafeForceStopPackage(Context ctx, @Nullable String pkg) {
        if (!isSafeForceStopPackageName(pkg, ctx.getPackageName())) return false;
        return !AppForceStopper.isProtectedAccessibilityPackage(ctx, pkg);
    }

    // ---- ADB transport & authentication ---------------------------------------------------------

    private static LocalAdbClient connect(Context ctx, int approvalMs, @Nullable ApprovalListener approval)
            throws IOException {
        KeyPair keys = loadOrCreateKeys(ctx);
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(LOOPBACK, PORT), 3000);
        } catch (IOException e) {
            safeClose(s);
            throw new IOException("ADB port 5555 is closed on TV (enable USB/Network debugging)");
        }
        LocalAdbClient adb;
        try {
            s.setSoTimeout(10_000);
            adb = new LocalAdbClient(s);
        } catch (IOException | RuntimeException e) {
            safeClose(s);
            throw e;
        }
        try {
            adb.send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes(StandardCharsets.US_ASCII));
            boolean signed = false;
            boolean offeredKey = false;
            while (true) {
                Message m;
                try {
                    m = adb.read();
                } catch (EOFException | SocketTimeoutException e) {
                    throw new IOException(offeredKey
                            ? "ADB authorization was not accepted on TV"
                            : "TV ADB daemon did not respond");
                }
                if (m.command == CNXN) {
                    s.setSoTimeout(20_000);
                    return adb;
                }
                if (m.command == STLS) {
                    throw new IOException("TV requested TLS ADB; port 5555 TCP ADB is required");
                }
                if (m.command != AUTH || m.arg0 != AUTH_TOKEN) {
                    throw new IOException("Unexpected ADB reply");
                }
                if (!signed) {
                    adb.send(AUTH, AUTH_SIGNATURE, 0, signToken(keys.getPrivate(), m.data));
                    signed = true;
                } else if (!offeredKey) {
                    adb.send(AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyBlob(keys.getPublic()));
                    offeredKey = true;
                    if (approval != null) approval.onWaitingForApproval();
                    if (Build.VERSION.SDK_INT >= 30) {
                        s.setSoTimeout(approvalMs);
                    } else {
                        long until = SystemClock.elapsedRealtime() + approvalMs;
                        while (adb.in.available() == 0) {
                            if (SystemClock.elapsedRealtime() > until) {
                                throw new IOException("ADB authorization timed out");
                            }
                            SystemClock.sleep(2000);
                            LocalAdbClient fresh = connectSilentWithKeys(keys);
                            if (fresh != null) {
                                adb.close();
                                return fresh;
                            }
                        }
                    }
                } else {
                    throw new IOException("TV rejected local ADB key");
                }
            }
        } catch (IOException | RuntimeException e) {
            adb.close();
            throw e;
        }
    }

    /** Connects only if the local keypair already exists and is trusted (never triggers UI prompt). */
    @Nullable
    private static LocalAdbClient connectSilent(Context ctx) {
        File priv = new File(ctx.getFilesDir(), "adbkey");
        File pub = new File(ctx.getFilesDir(), "adbkey.pub");
        if (!priv.exists() || !pub.exists()) return null;
        try {
            return connectSilentWithKeys(loadOrCreateKeys(ctx));
        } catch (IOException e) {
            return null;
        }
    }

    @Nullable
    private static LocalAdbClient connectSilentWithKeys(KeyPair keys) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(LOOPBACK, PORT), 2000);
            s.setSoTimeout(4000);
            LocalAdbClient adb = new LocalAdbClient(s);
            adb.send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes(StandardCharsets.US_ASCII));
            Message m = adb.read();
            if (m.command == AUTH && m.arg0 == AUTH_TOKEN) {
                adb.send(AUTH, AUTH_SIGNATURE, 0, signToken(keys.getPrivate(), m.data));
                m = adb.read();
            }
            if (m.command == CNXN) {
                s.setSoTimeout(15_000);
                return adb;
            }
        } catch (IOException | RuntimeException ignored) {
        }
        safeClose(s);
        return null;
    }

    private String shell(String command) throws IOException {
        int local = nextLocalId++;
        send(OPEN, local, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        int remote = 0;
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        while (true) {
            Message m = read();
            if (m.arg1 != local) continue;
            if (m.command == OKAY) {
                remote = m.arg0;
            } else if (m.command == WRTE) {
                result.write(m.data);
                send(OKAY, local, m.arg0, null);
            } else if (m.command == CLSE) {
                if (remote == 0 && m.arg0 == 0) {
                    throw new IOException("ADB refused command");
                }
                send(CLSE, local, m.arg0, null);
                return result.toString("UTF-8");
            }
        }
    }

    @Override
    public void close() {
        safeClose(socket);
    }

    private static void safeClose(@Nullable Socket s) {
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    private Message read() throws IOException {
        byte[] header = new byte[24];
        in.readFully(header);
        ByteBuffer b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        Message m = new Message();
        m.command = b.getInt();
        m.arg0 = b.getInt();
        m.arg1 = b.getInt();
        int length = b.getInt();
        b.getInt(); // checksum
        int magic = b.getInt();
        if ((m.command ^ 0xffffffff) != magic) throw new IOException("Invalid ADB message");
        if (length < 0 || length > 1024 * 1024) throw new IOException("ADB payload too large");
        m.data = new byte[length];
        in.readFully(m.data);
        return m;
    }

    private void send(int command, int arg0, int arg1, @Nullable byte[] data) throws IOException {
        int length = data == null ? 0 : data.length;
        int sum = 0;
        if (data != null) {
            for (byte x : data) sum += x & 0xff;
        }
        ByteBuffer b = ByteBuffer.allocate(24 + length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(command).putInt(arg0).putInt(arg1).putInt(length).putInt(sum).putInt(command ^ 0xffffffff);
        if (data != null) b.put(data);
        out.write(b.array());
        out.flush();
    }

    private static synchronized KeyPair loadOrCreateKeys(Context ctx) throws IOException {
        File dir = ctx.getFilesDir();
        File priv = new File(dir, "adbkey");
        File pub = new File(dir, "adbkey.pub");
        try {
            KeyFactory kf = KeyFactory.getInstance("RSA");
            if (priv.exists() && pub.exists()) {
                try {
                    return new KeyPair(
                            kf.generatePublic(new X509EncodedKeySpec(readBytes(pub))),
                            kf.generatePrivate(new PKCS8EncodedKeySpec(readBytes(priv))));
                } catch (GeneralSecurityException | IOException e) {
                    Log.w(TAG, "Regenerating unreadable local ADB keypair");
                }
            }
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair pair = gen.generateKeyPair();
            writeAtomic(priv, pair.getPrivate().getEncoded());
            writeAtomic(pub, pair.getPublic().getEncoded());
            return pair;
        } catch (GeneralSecurityException e) {
            throw new IOException("RSA key error: " + e.getMessage());
        }
    }

    private static byte[] signToken(PrivateKey key, byte[] token) throws IOException {
        try {
            byte[] block = new byte[256];
            block[1] = 1;
            int sep = block.length - SHA1_PREFIX.length - token.length - 1;
            for (int i = 2; i < sep; i++) block[i] = (byte) 0xff;
            System.arraycopy(SHA1_PREFIX, 0, block, sep + 1, SHA1_PREFIX.length);
            System.arraycopy(token, 0, block, sep + 1 + SHA1_PREFIX.length, token.length);
            Cipher cipher = Cipher.getInstance("RSA/ECB/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            return cipher.doFinal(block);
        } catch (GeneralSecurityException e) {
            throw new IOException("ADB signature failed: " + e.getMessage());
        }
    }

    private static byte[] publicKeyBlob(PublicKey key) {
        RSAPublicKey rsa = (RSAPublicKey) key;
        BigInteger n = rsa.getModulus();
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = r32.subtract(n.mod(r32).modInverse(r32));
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(n0inv.intValue());
        b.put(littleEndian(n, 256));
        b.put(littleEndian(rr, 256));
        b.putInt(rsa.getPublicExponent().intValue());
        String text = Base64.encodeToString(b.array(), Base64.NO_WRAP) + " cleanyourtv@tv\0";
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] littleEndian(BigInteger value, int size) {
        byte[] big = value.toByteArray();
        byte[] little = new byte[size];
        for (int i = 0; i < size && i < big.length; i++) {
            little[i] = big[big.length - 1 - i];
        }
        return little;
    }

    private static byte[] readBytes(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void writeAtomic(File target, byte[] data) throws IOException {
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        }
        if (!tmp.renameTo(target)) throw new IOException("Failed to write " + target.getName());
    }
}
