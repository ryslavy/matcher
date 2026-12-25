package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Pure-JVM unit tests covering Safe Mode + persistent crash log formatting,
 * ADB add-on permission repair commands, SystemDiagnostics health rules,
 * BackupManager secret stripping &amp; schema validation, and OTA update badge logic.
 */
public class ReliabilityAndBackupTest {

    @Test
    public void crashWatchdogEntersSafeModeAtTwoAndRestoresAtThree() {
        List<Long> history = new ArrayList<>();
        long t0 = 1_700_000_000_000L;
        assertEquals(CrashWatchdog.CrashAction.NONE, CrashWatchdog.evaluateCrashAction(history, t0));
        assertEquals(1, history.size());

        assertEquals(CrashWatchdog.CrashAction.ENTER_SAFE_MODE,
                CrashWatchdog.evaluateCrashAction(history, t0 + 30_000L));
        assertEquals(2, history.size());

        assertEquals(CrashWatchdog.CrashAction.RESTORE_STOCK,
                CrashWatchdog.evaluateCrashAction(history, t0 + 90_000L));
        assertEquals(3, history.size());
    }

    @Test
    public void crashWatchdogPrunesOldEntriesOutsideFiveMinuteWindow() {
        List<Long> history = new ArrayList<>();
        long t0 = 1_700_000_000_000L;
        CrashWatchdog.evaluateCrashAction(history, t0);
        CrashWatchdog.evaluateCrashAction(history, t0 + 10_000L);
        // 6 minutes later -> old crashes expired, fresh crash returns NONE
        assertEquals(CrashWatchdog.CrashAction.NONE,
                CrashWatchdog.evaluateCrashAction(history, t0 + 6L * 60_000L));
        assertEquals(1, history.size());
    }

    @Test
    public void crashLogFormatterIncludesMetadataAndBoundsSize() {
        Throwable sample = new IllegalStateException("Test GPU fault");
        String report = CrashWatchdog.formatCrashLog(sample, "1.2.5-exp4", "Xiaomi MiTV-AFMU0", 34, 1_750_000_000_000L, 2);
        assertTrue(report.contains("Matcher Crash Report"));
        assertTrue(report.contains("Version: 1.2.5-exp4"));
        assertTrue(report.contains("Xiaomi MiTV-AFMU0 (Android API 34)"));
        assertTrue(report.contains("Recent crashes (5m): 2"));
        assertTrue(report.contains("IllegalStateException: Test GPU fault"));

        String nullReport = CrashWatchdog.formatCrashLog(null, null, null, 34, 0L, 0);
        assertTrue(nullReport.contains("(No exception details)"));

        // Build a huge message to verify truncation stays within MAX_CRASH_LOG_CHARS
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 25000; i++) big.append('X');
        String bounded = CrashWatchdog.formatCrashLog(new RuntimeException(big.toString()), "1.2.5", "TV", 34, 1000L, 1);
        assertTrue("Crash log must stay within cap", bounded.length() <= CrashWatchdog.MAX_CRASH_LOG_CHARS);
        assertTrue(bounded.contains("(truncated)"));
    }

    @Test
    public void localAdbBuildsExactAddonPermissionsForInstalledPackagesOnly() {
        String empty = LocalAdbClient.buildAddonPermissionsShell(Collections.emptyList());
        assertEquals("", empty);

        String cmd = LocalAdbClient.buildAddonPermissionsShell(Arrays.asList(
                LocalAdbClient.ADDON_HEADPHONES_PKG,
                LocalAdbClient.ADDON_SLEEP_TIMER_PKG,
                LocalAdbClient.ADDON_BRIGHTNESS_PKG,
                "com.evil.untrusted; rm -rf /"
        ));
        assertTrue(cmd.contains("pm grant " + LocalAdbClient.ADDON_HEADPHONES_PKG + " android.permission.BLUETOOTH_CONNECT"));
        assertTrue(cmd.contains("cmd appops set " + LocalAdbClient.ADDON_SLEEP_TIMER_PKG + " SYSTEM_ALERT_WINDOW allow"));
        assertTrue(cmd.contains("cmd appops set " + LocalAdbClient.ADDON_SLEEP_TIMER_PKG + " SCHEDULE_EXACT_ALARM allow"));
        assertTrue(cmd.contains("cmd appops set " + LocalAdbClient.ADDON_BRIGHTNESS_PKG + " SYSTEM_ALERT_WINDOW allow"));
        assertFalse("Must ignore non-whitelisted packages", cmd.contains("com.evil.untrusted"));
        assertFalse("Must not include uninstalled btconnect", cmd.contains(LocalAdbClient.ADDON_BT_CONNECT_PKG));
    }

    @Test
    public void diagnosticsResourceSeverityThresholds() {
        assertEquals(SystemDiagnostics.Severity.OK, SystemDiagnostics.resourceSeverity(600L, 2000L));
        assertEquals(SystemDiagnostics.Severity.WARN, SystemDiagnostics.resourceSeverity(180L, 2000L));
        assertEquals(SystemDiagnostics.Severity.WARN, SystemDiagnostics.resourceSeverity(600L, 200L));
        assertEquals(SystemDiagnostics.Severity.ERROR, SystemDiagnostics.resourceSeverity(100L, 2000L));
        assertEquals(SystemDiagnostics.Severity.ERROR, SystemDiagnostics.resourceSeverity(600L, 80L));
    }

    @Test
    public void diagnosticsContainsServiceMatchesShortAndFullComponents() {
        String list = "com.gathin.tvhome/.HomeKeyService:io.github.luyzfernando08.sleeptimer/io.github.luyzfernando08.sleeptimer.SleepService";
        assertTrue(SystemDiagnostics.containsService(list, "com.gathin.tvhome/.HomeKeyService"));
        assertTrue(SystemDiagnostics.containsService(list, LocalAdbClient.ADDON_SLEEP_SERVICE));
        assertFalse(SystemDiagnostics.containsService(list, "com.other.pkg/.OtherService"));
        assertFalse(SystemDiagnostics.containsService("", "com.gathin.tvhome/.HomeKeyService"));
    }

    @Test
    public void backupManagerStripsSecretsAndEphemeralKeysByDefault() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put(FeaturePrefs.KEY_GLASS_MATERIAL, "liquid");
        raw.put(FeaturePrefs.KEY_HOME_LIQUID_OPTICS, Boolean.TRUE);
        raw.put(FeaturePrefs.KEY_HA_URL, "http://192.168.1.5:8123");
        raw.put(FeaturePrefs.KEY_HA_TOKEN, "secret-ha-jwt");
        raw.put(FeaturePrefs.KEY_TMDB_KEY, "secret-tmdb");
        raw.put(FeaturePrefs.KEY_IMMICH_KEY, "secret-immich");
        raw.put(FeaturePrefs.KEY_PLEX_TOKEN, "secret-plex");
        raw.put(FeaturePrefs.KEY_TRAKT_ACCESS_TOKEN, "secret-trakt");
        raw.put(FeaturePrefs.KEY_REVISION, 99);
        raw.put(FeaturePrefs.KEY_UPDATER_AVAIL_TAG, "v9.9.9");

        Map<String, Object> safe = BackupManager.filterPrefsForExport(raw, false);
        assertEquals("liquid", safe.get(FeaturePrefs.KEY_GLASS_MATERIAL));
        assertEquals(Boolean.TRUE, safe.get(FeaturePrefs.KEY_HOME_LIQUID_OPTICS));
        assertEquals("http://192.168.1.5:8123", safe.get(FeaturePrefs.KEY_HA_URL));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_HA_TOKEN));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_TMDB_KEY));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_IMMICH_KEY));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_PLEX_TOKEN));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_TRAKT_ACCESS_TOKEN));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_REVISION));
        assertFalse(safe.containsKey(FeaturePrefs.KEY_UPDATER_AVAIL_TAG));

        Map<String, Object> withSecrets = BackupManager.filterPrefsForExport(raw, true);
        assertEquals("secret-ha-jwt", withSecrets.get(FeaturePrefs.KEY_HA_TOKEN));
        assertEquals("secret-tmdb", withSecrets.get(FeaturePrefs.KEY_TMDB_KEY));
        assertFalse("Ephemeral keys stay excluded even with secrets", withSecrets.containsKey(FeaturePrefs.KEY_REVISION));
    }

    @Test
    public void backupManagerValidatesSchemaAndVersion() {
        assertNull(BackupManager.validateSchemaVersion(BackupManager.SCHEMA, BackupManager.SCHEMA_VERSION));
        assertNotNull(BackupManager.validateSchemaVersion("other-schema", 1));
        assertNotNull(BackupManager.validateSchemaVersion(BackupManager.SCHEMA, 99));
        assertNotNull(BackupManager.validateSchemaVersion(null, 1));
    }

    @Test
    public void pendingUpdateBadgeAutoClearsWhenInstalledCatchesUp() {
        // Newer tag available -> true
        assertTrue(FeaturePrefs.computePendingUpdate(true, "v1.3.0", "1.2.5", 0));
        // Installed version caught up to cached tag -> auto-clears to false
        assertFalse(FeaturePrefs.computePendingUpdate(true, "v1.2.5", "1.2.5", 0));
        assertFalse(FeaturePrefs.computePendingUpdate(true, "v1.2.4", "1.2.5", 0));
        // Even if launcher is up-to-date, pending add-on update keeps badge on
        assertTrue(FeaturePrefs.computePendingUpdate(false, "v1.2.5", "1.2.5", 2));
        // Nothing pending -> false
        assertFalse(FeaturePrefs.computePendingUpdate(false, "v1.2.5", "1.2.5", 0));
    }

    @Test
    public void qrConfigServerSameOriginGuardPreventsCredentialLeak() {
        assertTrue(QrConfigServer.sameOrigin("http://192.168.1.5:8123/api/states", "http://192.168.1.5:8123/api/other"));
        assertTrue(QrConfigServer.sameOrigin("https://ha.local/a", "https://ha.local:443/b"));
        assertTrue(QrConfigServer.sameOrigin("http://ha.local/a", "http://ha.local:80/b"));
        assertFalse(QrConfigServer.sameOrigin("https://ha.local/a", "http://ha.local/a"));
        assertFalse(QrConfigServer.sameOrigin("http://192.168.1.5:8123/a", "http://192.168.1.6:8123/a"));
        assertFalse(QrConfigServer.sameOrigin("http://192.168.1.5:8123/a", "http://192.168.1.5:8124/a"));
        assertFalse(QrConfigServer.sameOrigin(null, "http://192.168.1.5:8123/a"));
    }

    @Test
    public void selfUpdaterRejectsTraversalUrlsAndLiteralNullSha256() {
        assertTrue(SelfUpdater.isValidReleaseAssetUrl("ryslavy/matcher",
                "https://github.com/ryslavy/matcher/releases/download/v1.3.6/matcher-launcher-v1.3.6.apk", ".apk"));
        assertFalse("Must reject path traversal", SelfUpdater.isValidReleaseAssetUrl("ryslavy/matcher",
                "https://github.com/ryslavy/matcher/releases/download/../../evil/a.apk", ".apk"));
        assertFalse("Must reject userinfo '@' spoofing", SelfUpdater.isValidReleaseAssetUrl("ryslavy/matcher",
                "https://github.com/ryslavy/matcher/releases/download/@evil.com/a.apk", ".apk"));
        assertFalse("Must reject backslash", SelfUpdater.isValidReleaseAssetUrl("ryslavy/matcher",
                "https://github.com/ryslavy/matcher/releases/download\\evil/a.apk", ".apk"));
        assertFalse("Must reject untrusted host", SelfUpdater.isValidReleaseAssetUrl("ryslavy/matcher",
                "https://evil.example/ryslavy/matcher/releases/download/v1.3.6/a.apk", ".apk"));

        assertNull(SelfUpdater.parseValidSha256(null, "sha256", null));
        assertNull(SelfUpdater.parseValidSha256(null, "sha256", "null"));
        assertNull(SelfUpdater.parseValidSha256(null, "sha256", "abc123"));
        String valid = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        assertEquals(valid, SelfUpdater.parseValidSha256(null, "sha256", valid.toUpperCase()));
    }

    @Test
    public void localAdbSanitizesAndMergesAccessibilityServicesSafely() {
        assertEquals("", LocalAdbClient.sanitizeAccessibilityList(null));
        assertEquals("", LocalAdbClient.sanitizeAccessibilityList("null"));
        assertEquals("", LocalAdbClient.sanitizeAccessibilityList("error: device offline"));
        String clean = LocalAdbClient.sanitizeAccessibilityList(
                "com.gathin.tvhome/.HomeKeyService:bad;rm -rf /:io.github.luyzfernando08.sleeptimer/.SleepService");
        assertEquals("com.gathin.tvhome/.HomeKeyService:io.github.luyzfernando08.sleeptimer/.SleepService", clean);

        // Merge preserves existing services and avoids duplicates
        String merged = LocalAdbClient.mergeAccessibilityService(
                "io.github.luyzfernando08.sleeptimer/.SleepService", "com.gathin.tvhome/.HomeKeyService");
        assertTrue(merged.contains("com.gathin.tvhome/.HomeKeyService"));
        assertTrue(merged.contains("io.github.luyzfernando08.sleeptimer/.SleepService"));
        assertEquals(merged, LocalAdbClient.mergeAccessibilityService(merged, "com.gathin.tvhome/.HomeKeyService"));
    }

    @Test
    public void diagnosticsDistinguishesZeroMbErrorFromUnknownSentinel() {
        assertEquals(SystemDiagnostics.Severity.ERROR, SystemDiagnostics.resourceSeverity(0L, 500L));
        assertEquals(SystemDiagnostics.Severity.ERROR, SystemDiagnostics.resourceSeverity(500L, 0L));
        assertEquals(SystemDiagnostics.Severity.OK, SystemDiagnostics.resourceSeverity(-1L, -1L));
    }

    @Test
    public void trendingPicksProviderMatchingAvoidsFalseSubstrings() {
        assertFalse("Cinemax must not match 'max'", TrendingPicksRepository.matchesProviderToken("cinemax", "max"));
        assertFalse("IMAX must not match 'max'", TrendingPicksRepository.matchesProviderToken("imax", "max"));
        assertTrue("HBO Max must match 'max'", TrendingPicksRepository.matchesProviderToken("hbo max", "max"));
        assertTrue("Exact 'max' must match", TrendingPicksRepository.matchesProviderToken("max", "max"));
        assertTrue("Amazon Prime Video must match 'prime video'",
                TrendingPicksRepository.matchesProviderToken("amazon prime video", "prime video"));
    }

    @Test
    public void backupManagerExcludesDeviceBoundLocalSourceKeys() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put(FeaturePrefs.KEY_GLASS_MATERIAL, "tonal");
        raw.put(FeaturePrefs.KEY_LOCAL_PHOTO_SOURCE, "/storage/USB1/Photos");
        raw.put(FeaturePrefs.KEY_LOCAL_VIDEO_SOURCE, "/storage/USB1/Videos");
        Map<String, Object> exported = BackupManager.filterPrefsForExport(raw, true);
        assertEquals("tonal", exported.get(FeaturePrefs.KEY_GLASS_MATERIAL));
        assertFalse("Device-bound photo path excluded", exported.containsKey(FeaturePrefs.KEY_LOCAL_PHOTO_SOURCE));
        assertFalse("Device-bound video path excluded", exported.containsKey(FeaturePrefs.KEY_LOCAL_VIDEO_SOURCE));
    }
}
