package com.gathin.tvhome;

import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RecentAppsTest {

    @Test
    public void filtersExcludedAndDismissedUntilRelaunched() {
        Set<String> excluded = RecentApps.buildExcludedSet("com.gathin.tvhome");

        assertFalse(RecentApps.shouldInclude("com.gathin.tvhome", excluded, 1000L, 0L, false));
        assertFalse(RecentApps.shouldInclude("com.google.android.apps.tv.launcherx", excluded, 1000L, 0L, false));
        assertFalse(RecentApps.shouldInclude("com.spotify.tv.android", excluded, 1000L, 1500L, false));
        assertFalse(RecentApps.shouldInclude("com.spotify.tv.android", excluded, 1000L, 1000L, false));

        // Relaunched after dismissal -> reappears!
        assertTrue(RecentApps.shouldInclude("com.spotify.tv.android", excluded, 2000L, 1500L, false));
        // Actively playing -> always visible!
        assertTrue(RecentApps.shouldInclude("com.spotify.tv.android", excluded, 1000L, 1500L, true));
    }

    @Test
    public void playingSortsFirstThenMostRecentlyUsed() {
        assertTrue(RecentApps.compareEntries(true, 100L, false, 9999L) < 0);
        assertTrue(RecentApps.compareEntries(false, 5000L, false, 2000L) < 0);
    }

    @Test
    public void holdBackOpensRecentsThreshold() {
        assertFalse(HomeKeyService.isBackHold(0L, 1000L));
        assertFalse(HomeKeyService.isBackHold(1000L, 1250L));
        assertFalse(HomeKeyService.isBackHold(1000L, 1499L));
        assertTrue(HomeKeyService.isBackHold(1000L, 1500L));
        assertTrue(HomeKeyService.isBackHold(1000L, 1850L));
        assertFalse(HomeKeyService.isBackHold(1500L, 1400L));
    }

    @Test
    public void forceStopFiltersSelfAndSettingsAndMatchesLocalizedLabels() {
        assertFalse(AppForceStopper.isForceStoppable(null, "com.gathin.tvhome"));
        assertFalse(AppForceStopper.isForceStoppable("", "com.gathin.tvhome"));
        assertFalse(AppForceStopper.isForceStoppable("com.gathin.tvhome", "com.gathin.tvhome"));
        assertFalse(AppForceStopper.isForceStoppable("com.android.tv.settings", "com.gathin.tvhome"));
        assertFalse(AppForceStopper.isForceStoppable("com.android.settings", "com.gathin.tvhome"));
        assertTrue(AppForceStopper.isForceStoppable("com.spotify.tv.android", "com.gathin.tvhome"));
        assertTrue(AppForceStopper.isForceStoppable("io.gh.reisxd.tizentube.cobalt", "com.gathin.tvhome"));

        Set<String> labels = java.util.Collections.singleton("vynutit zastavení");
        assertTrue(AppForceStopper.matchesLabel("Vynutit zastavení", labels));
        assertTrue(AppForceStopper.matchesLabel("  VYNUTIT ZASTAVENÍ  ", labels));
        assertFalse(AppForceStopper.matchesLabel("Odinstalovat", labels));
        assertFalse(AppForceStopper.matchesLabel("Vymazat data", labels));
        assertFalse(AppForceStopper.matchesLabel(null, labels));
    }

    @Test
    public void recentsAddonsModeNormalizesAndCyclesCleanly() {
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_HIDE, FeaturePrefs.normalizeRecentsAddonsMode(null));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_HIDE, FeaturePrefs.normalizeRecentsAddonsMode(""));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_HIDE, FeaturePrefs.normalizeRecentsAddonsMode("unknown"));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_CARDS, FeaturePrefs.normalizeRecentsAddonsMode("CARDS"));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_ALL, FeaturePrefs.normalizeRecentsAddonsMode("all"));

        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_CARDS,
                FeaturePrefs.nextRecentsAddonsMode(FeaturePrefs.RECENTS_ADDONS_HIDE));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_ALL,
                FeaturePrefs.nextRecentsAddonsMode(FeaturePrefs.RECENTS_ADDONS_CARDS));
        org.junit.Assert.assertEquals(FeaturePrefs.RECENTS_ADDONS_HIDE,
                FeaturePrefs.nextRecentsAddonsMode(FeaturePrefs.RECENTS_ADDONS_ALL));
    }

    @Test
    public void excludedAddonsRespectsHideCardsAndAllModes() {
        Set<String> allAddons = new java.util.HashSet<>(java.util.Arrays.asList(
                "io.github.maxhayim.brightness",
                "io.github.luyzfernando08.sleeptimer",
                "com.gathin.btconnect"));
        java.util.Map<String, Cards.Record> records = new java.util.HashMap<>();
        records.put("io.github.maxhayim.brightness",
                new Cards.Record("io.github.maxhayim.brightness", "a".repeat(64), "brightness", Cards.DECISION_HIDE, 1L, 2L));
        records.put("io.github.luyzfernando08.sleeptimer",
                new Cards.Record("io.github.luyzfernando08.sleeptimer", "b".repeat(64), "sleeptimer", Cards.DECISION_SHOW, 1L, 2L));

        Set<String> hiddenCards = RecentApps.hiddenPackagesFromCardRecords(records);
        assertTrue(hiddenCards.contains("io.github.maxhayim.brightness"));
        assertFalse(hiddenCards.contains("io.github.luyzfernando08.sleeptimer"));

        // Mode HIDE -> excludes every modular add-on
        Set<String> exHide = RecentApps.excludedAddonsForMode(FeaturePrefs.RECENTS_ADDONS_HIDE, allAddons, hiddenCards);
        assertTrue(exHide.contains("io.github.maxhayim.brightness"));
        assertTrue(exHide.contains("io.github.luyzfernando08.sleeptimer"));
        assertTrue(exHide.contains("com.gathin.btconnect"));

        // Mode CARDS -> excludes only add-ons hidden in Module Cards; shown cards remain in Recents
        Set<String> exCards = RecentApps.excludedAddonsForMode(FeaturePrefs.RECENTS_ADDONS_CARDS, allAddons, hiddenCards);
        assertTrue(exCards.contains("io.github.maxhayim.brightness"));
        assertFalse(exCards.contains("io.github.luyzfernando08.sleeptimer"));
        assertFalse(exCards.contains("com.gathin.btconnect"));

        // Mode ALL -> excludes no add-ons
        Set<String> exAll = RecentApps.excludedAddonsForMode(FeaturePrefs.RECENTS_ADDONS_ALL, allAddons, hiddenCards);
        assertTrue(exAll.isEmpty());
    }

    @Test
    public void silentAdbForceStopBlocksSettingsAndBuildsDeduplicatedBatchShell() {
        assertFalse(LocalAdbClient.isSafeForceStopPackageName(null, "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.gathin.tvhome", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.android.tv.settings", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.android.settings", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.xiaomi.mitv.settings", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.android.systemui", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("android", "com.gathin.tvhome"));
        assertFalse(LocalAdbClient.isSafeForceStopPackageName("com.foo; rm -rf /", "com.gathin.tvhome"));
        assertTrue(LocalAdbClient.isSafeForceStopPackageName("com.nuvio.tv", "com.gathin.tvhome"));
        assertTrue(LocalAdbClient.isSafeForceStopPackageName("org.ppsspp.ppsspp", "com.gathin.tvhome"));

        String cmd = LocalAdbClient.buildBatchForceStopShell(java.util.Arrays.asList(
                "com.nuvio.tv",
                "com.android.tv.settings",
                "org.ppsspp.ppsspp",
                "com.nuvio.tv",
                "bad pkg;id",
                "com.tcl.browser"
        ));
        org.junit.Assert.assertEquals(
                "am force-stop com.nuvio.tv; am force-stop org.ppsspp.ppsspp; am force-stop com.tcl.browser",
                cmd);
        org.junit.Assert.assertEquals("", LocalAdbClient.buildBatchForceStopShell(java.util.Collections.singletonList("com.android.tv.settings")));
        org.junit.Assert.assertEquals("", LocalAdbClient.buildBatchForceStopShell(java.util.Collections.emptyList()));
    }

    @Test
    public void physicalHorizontalNeighborNeverTrapsInLtrOrRtlFooters() {
        boolean[] allFocusable = new boolean[]{true, true, true};

        // Physically LTR row [Close app, App info, Close all] (e.g. English OR Hebrew without supportsRtl):
        float[] ltrX = new float[]{120f, 300f, 480f};
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, ltrX, allFocusable, true, false));
        org.junit.Assert.assertEquals(1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, ltrX, allFocusable, true, true));
        org.junit.Assert.assertEquals(0, FocusRingController.findPhysicalHorizontalNeighborIndex(1, ltrX, allFocusable, true, false));
        org.junit.Assert.assertEquals(2, FocusRingController.findPhysicalHorizontalNeighborIndex(1, ltrX, allFocusable, true, true));
        org.junit.Assert.assertEquals(1, FocusRingController.findPhysicalHorizontalNeighborIndex(2, ltrX, allFocusable, true, false));
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(2, ltrX, allFocusable, true, true));

        // Physically RTL row (e.g. Hebrew mirrored footer: Close app on right, App info middle, Close all left):
        float[] rtlX = new float[]{480f, 300f, 120f};
        org.junit.Assert.assertEquals(1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, rtlX, allFocusable, true, false));
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, rtlX, allFocusable, true, true));
        org.junit.Assert.assertEquals(2, FocusRingController.findPhysicalHorizontalNeighborIndex(1, rtlX, allFocusable, true, false));
        org.junit.Assert.assertEquals(0, FocusRingController.findPhysicalHorizontalNeighborIndex(1, rtlX, allFocusable, true, true));
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(2, rtlX, allFocusable, true, false));
        org.junit.Assert.assertEquals(1, FocusRingController.findPhysicalHorizontalNeighborIndex(2, rtlX, allFocusable, true, true));

        // Skips hidden/unfocusable middle sibling cleanly:
        boolean[] middleHidden = new boolean[]{true, false, true};
        org.junit.Assert.assertEquals(2, FocusRingController.findPhysicalHorizontalNeighborIndex(0, ltrX, middleHidden, true, true));
        org.junit.Assert.assertEquals(0, FocusRingController.findPhysicalHorizontalNeighborIndex(2, ltrX, middleHidden, true, false));

        // Single-button footer (grid mode) stays at -1 on both Left and Right:
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, new float[]{300f}, new boolean[]{true}, true, false));
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, new float[]{300f}, new boolean[]{true}, true, true));

        // Pre-layout fallback (before first layout pass) walks child indices cleanly:
        org.junit.Assert.assertEquals(1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, new float[]{0f, 0f, 0f}, allFocusable, false, true));
        org.junit.Assert.assertEquals(-1, FocusRingController.findPhysicalHorizontalNeighborIndex(0, new float[]{0f, 0f, 0f}, allFocusable, false, false));
        org.junit.Assert.assertEquals(2, FocusRingController.findPhysicalHorizontalNeighborIndex(0, new float[]{0f, 0f, 0f}, middleHidden, false, true));
    }

    @Test
    public void controlCenterCarriedTileFollowsActualRowDirection() {
        // Visually LTR 2-column row (including Hebrew without supportsRtl): Right moves 0->1, Left moves 1->0.
        org.junit.Assert.assertEquals(1, FocusRingController.twoColumnGridMoveTarget(0, 6, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, false));
        org.junit.Assert.assertEquals(0, FocusRingController.twoColumnGridMoveTarget(0, 6, android.view.KeyEvent.KEYCODE_DPAD_LEFT, false));
        org.junit.Assert.assertEquals(0, FocusRingController.twoColumnGridMoveTarget(1, 6, android.view.KeyEvent.KEYCODE_DPAD_LEFT, false));
        org.junit.Assert.assertEquals(1, FocusRingController.twoColumnGridMoveTarget(1, 6, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, false));
        org.junit.Assert.assertEquals(2, FocusRingController.twoColumnGridMoveTarget(0, 6, android.view.KeyEvent.KEYCODE_DPAD_DOWN, false));
        org.junit.Assert.assertEquals(0, FocusRingController.twoColumnGridMoveTarget(2, 6, android.view.KeyEvent.KEYCODE_DPAD_UP, false));

        // Visually RTL 2-column row: Left moves 0->1, Right moves 1->0.
        org.junit.Assert.assertEquals(1, FocusRingController.twoColumnGridMoveTarget(0, 6, android.view.KeyEvent.KEYCODE_DPAD_LEFT, true));
        org.junit.Assert.assertEquals(0, FocusRingController.twoColumnGridMoveTarget(0, 6, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, true));
        org.junit.Assert.assertEquals(0, FocusRingController.twoColumnGridMoveTarget(1, 6, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, true));
    }
}
