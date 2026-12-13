package com.gathin.tvhome;

import android.view.KeyEvent;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Pure JVM unit tests covering v1.2.8 features:
 * - Interactive automatic screensaver parity ({@link ClockInputController})
 * - 6 GPU window animation styles ({@link Motion} &amp; {@link FeaturePrefs})
 * - Mouse step-slider math ({@link PointerSupport})
 * - Scrollable overflow Dock indicator math ({@link DockOverflowIndicatorView})
 */
public class V128FeaturesTest {

    @Test
    public void screensaverRoutesMediaAerialAndVolumeIdentically() {
        // Volume passes through without waking regardless of media/Aerial state
        assertEquals(ClockInputController.Action.PASS_THROUGH,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_VOLUME_UP, true, true));
        assertEquals(ClockInputController.Action.PASS_THROUGH,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN, false, false));
        assertEquals(ClockInputController.Action.PASS_THROUGH,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_VOLUME_MUTE, true, false));

        // When media is active: Left/Right skip, Down/MediaPlayPause toggle, Up opens media app
        assertEquals(ClockInputController.Action.MEDIA_PREV,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, true, true));
        assertEquals(ClockInputController.Action.MEDIA_NEXT,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, true, true));
        assertEquals(ClockInputController.Action.MEDIA_PLAY_PAUSE,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, true, true));
        assertEquals(ClockInputController.Action.MEDIA_PLAY_PAUSE,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, true, false));
        assertEquals(ClockInputController.Action.MEDIA_OPEN_APP,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_UP, true, true));

        // When no media is active and Aerial is playing: Left/Right/Channel/Info skip Aerial; Menu pins fav
        assertEquals(ClockInputController.Action.AERIAL_SKIP,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, false, true));
        assertEquals(ClockInputController.Action.AERIAL_SKIP,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_CHANNEL_UP, true, true));
        assertEquals(ClockInputController.Action.AERIAL_TOGGLE_FAV,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_MENU, false, true));

        // OK opens featured pick or wakes; Back wakes
        assertEquals(ClockInputController.Action.OPEN_FEATURED_OR_WAKE,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_CENTER, true, true));
        assertEquals(ClockInputController.Action.WAKE,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_BACK, true, true));
        assertEquals(ClockInputController.Action.WAKE,
                ClockInputController.classifyKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, false, false));
    }

    @Test
    public void windowAnimationStylesRoundTripAllSixPresets() {
        String[] keys = {
                FeaturePrefs.ANIM_LIQUID_RISE,
                FeaturePrefs.ANIM_DEPTH_ZOOM,
                FeaturePrefs.ANIM_SIDE_SLIDE,
                FeaturePrefs.ANIM_ELASTIC_POP,
                FeaturePrefs.ANIM_SOFT_FADE,
                FeaturePrefs.ANIM_INSTANT_FADE
        };
        for (int i = 0; i < keys.length; i++) {
            assertEquals(keys[i], FeaturePrefs.normalizeWindowAnimationStyle(keys[i]));
            assertEquals(i, Motion.windowAnimFromKey(keys[i]));
            assertEquals(keys[i], Motion.keyFromWindowAnim(i));
        }
        assertEquals(FeaturePrefs.ANIM_LIQUID_RISE, FeaturePrefs.normalizeWindowAnimationStyle(null));
        assertEquals(FeaturePrefs.ANIM_LIQUID_RISE, FeaturePrefs.normalizeWindowAnimationStyle("unknown"));
        assertEquals(Motion.WINDOW_ANIM_LIQUID_RISE, Motion.windowAnimFromKey("unknown"));

        Motion.setWindowAnimationStyle(Motion.WINDOW_ANIM_INSTANT_FADE);
        assertEquals(Motion.WINDOW_ANIM_INSTANT_FADE, Motion.windowAnimationStyle());
        Motion.setWindowAnimationStyle(99);
        assertEquals(Motion.WINDOW_ANIM_LIQUID_RISE, Motion.windowAnimationStyle());
    }

    @Test
    public void pointerStepSliderFractionClampsAndRoundsCleanly() {
        assertEquals(0, PointerSupport.stepIndexForFraction(-0.5f, 5));
        assertEquals(0, PointerSupport.stepIndexForFraction(0f, 5));
        assertEquals(1, PointerSupport.stepIndexForFraction(0.25f, 5));
        assertEquals(2, PointerSupport.stepIndexForFraction(0.50f, 5));
        assertEquals(3, PointerSupport.stepIndexForFraction(0.75f, 5));
        assertEquals(4, PointerSupport.stepIndexForFraction(1.0f, 5));
        assertEquals(4, PointerSupport.stepIndexForFraction(1.5f, 5));
        assertEquals(0, PointerSupport.stepIndexForFraction(0.5f, 1));
    }

    @Test
    public void overflowDockIndicatorMathMatchesBoundariesAndProportionalThumb() {
        // Non-overflowed range: fraction = 0, both edges invisible
        assertEquals(0f, DockOverflowIndicatorView.computeScrollFraction(0, 800, 800), 0.001f);
        float[] none = DockOverflowIndicatorView.computeEdgeAlphas(0, 0, 56f);
        assertEquals(0f, none[0], 0.001f);
        assertEquals(0f, none[1], 0.001f);

        // Overflowed (e.g. 6 apps in 4 columns -> extent=800, range=1200, maxScroll=400)
        assertEquals(0f, DockOverflowIndicatorView.computeScrollFraction(0, 1200, 800), 0.001f);
        assertEquals(0.5f, DockOverflowIndicatorView.computeScrollFraction(200, 1200, 800), 0.001f);
        assertEquals(1f, DockOverflowIndicatorView.computeScrollFraction(400, 1200, 800), 0.001f);

        float vis = DockOverflowIndicatorView.computeVisibleRatio(1200, 800);
        assertEquals(2f / 3f, vis, 0.005f);

        // At start: left edge = 0, right edge = 1
        float[] atStart = DockOverflowIndicatorView.computeEdgeAlphas(0, 400, 56f);
        assertEquals(0f, atStart[0], 0.001f);
        assertEquals(1f, atStart[1], 0.001f);

        // Mid-scroll: both edges visible
        float[] atMid = DockOverflowIndicatorView.computeEdgeAlphas(200, 400, 56f);
        assertEquals(1f, atMid[0], 0.001f);
        assertEquals(1f, atMid[1], 0.001f);

        // At end: left edge = 1, right edge = 0
        float[] atEnd = DockOverflowIndicatorView.computeEdgeAlphas(400, 400, 56f);
        assertEquals(1f, atEnd[0], 0.001f);
        assertEquals(0f, atEnd[1], 0.001f);

        // Proportional thumb travels strictly inside [trackLeft, trackRight]
        float[] t0 = DockOverflowIndicatorView.computeThumbBounds(100f, 400f, vis, 0f, 40f);
        float[] t1 = DockOverflowIndicatorView.computeThumbBounds(100f, 400f, vis, 1f, 40f);
        assertEquals(100f, t0[0], 0.01f);
        assertEquals(300f, t0[1], 0.5f);
        assertEquals(200f, t1[0], 0.5f);
        assertEquals(400f, t1[1], 0.01f);
        assertTrue(t0[1] > t0[0]);

        // Single directional chevron only shows on the side matching activeDirection when overflow exists
        assertTrue(DockOverflowIndicatorView.shouldShowSingleChevron(false, 1, 1f));
        assertTrue(!DockOverflowIndicatorView.shouldShowSingleChevron(true, 1, 1f));
        assertTrue(DockOverflowIndicatorView.shouldShowSingleChevron(true, -1, 1f));
        assertTrue(!DockOverflowIndicatorView.shouldShowSingleChevron(false, -1, 1f));
        assertTrue(!DockOverflowIndicatorView.shouldShowSingleChevron(false, 0, 1f));
        assertTrue(!DockOverflowIndicatorView.shouldShowSingleChevron(false, 1, 0f));
    }

    @Test
    public void staleKeyFilterLagDetectsAndroid14Accessibility500msTimeout() {
        // Normal hardware key delivery (5-80 ms) is never flagged as stale
        assertTrue(!HomeKeyService.isStaleKeyFilterLag(10_050L, 10_000L));
        assertTrue(!HomeKeyService.isStaleKeyFilterLag(10_420L, 10_000L));
        // Android 14 zombie KeyEventDispatcher 500 ms timeout is reliably detected
        assertTrue(HomeKeyService.isStaleKeyFilterLag(10_504L, 10_000L));
        assertTrue(HomeKeyService.isStaleKeyFilterLag(10_680L, 10_000L));
        // Ancient/bogus timestamps (> 4 s) are ignored safely
        assertTrue(!HomeKeyService.isStaleKeyFilterLag(20_000L, 10_000L));
    }

    @Test
    public void overflowMoveTargetKeepsDockAndGridBoundariesClean() {
        // 8 apps in overflow Dock (0..7), 6 columns, 16 total movable apps (Grid: 8..13 row 1, 14..15 short row 2)
        // Inside Dock: Left/Right stay inside [0..7], Up stays put, Down enters Grid at visual column
        assertEquals(0, MainActivity.overflowMoveTarget(0, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_LEFT, 0, 0));
        assertEquals(1, MainActivity.overflowMoveTarget(0, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_RIGHT, 0, 0));
        assertEquals(7, MainActivity.overflowMoveTarget(7, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_RIGHT, 5, 0));
        assertEquals(6, MainActivity.overflowMoveTarget(7, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_LEFT, 5, 0));
        assertEquals(3, MainActivity.overflowMoveTarget(3, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_UP, 3, 0));
        assertEquals(11, MainActivity.overflowMoveTarget(5, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_DOWN, 3, 0));

        // Inside Grid: Left at grid start (8) does NOT jump into hidden Dock end; Right wraps within Grid
        assertEquals(8, MainActivity.overflowMoveTarget(8, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_LEFT, 0, 0));
        assertEquals(9, MainActivity.overflowMoveTarget(8, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_RIGHT, 0, 0));
        assertEquals(15, MainActivity.overflowMoveTarget(15, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_RIGHT, 0, 0));

        // Grid top row (8..13) UP enters the overflow Dock at dockPosForGridCol (e.g. scrolled Dock slot 7)
        assertEquals(7, MainActivity.overflowMoveTarget(13, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_UP, 0, 7));
        // Grid row 2 (14) UP moves to Grid row 1 (8)
        assertEquals(8, MainActivity.overflowMoveTarget(14, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_UP, 0, 0));
        // Grid row 1 (11) DOWN into short row 2 (14..15) lands on last tile (15)
        assertEquals(15, MainActivity.overflowMoveTarget(11, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_DOWN, 0, 0));
        // Grid last row (15) DOWN stays put
        assertEquals(15, MainActivity.overflowMoveTarget(15, 8, 16, 6, false, KeyEvent.KEYCODE_DPAD_DOWN, 0, 0));

        // RTL mirrors Left/Right inside Dock
        assertEquals(1, MainActivity.overflowMoveTarget(0, 8, 16, 6, true, KeyEvent.KEYCODE_DPAD_LEFT, 0, 0));
        assertEquals(0, MainActivity.overflowMoveTarget(0, 8, 16, 6, true, KeyEvent.KEYCODE_DPAD_RIGHT, 0, 0));
    }

    @Test
    public void skyworthMultiUserAndAmlogicSafetyGuardsProtectHomeHandover() {
        String twoUsers = "Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{10:Kids:10}\n";
        String oneUser = "Users:\n\tUserInfo{0:Owner:c13} running\n";
        String hasSvc = "package:/system/priv-app/GlobalKeyService/GlobalKeyService.apk\n";

        // Skyworth/Coocaa with launcherx + global key service + 2 users -> BLOCKED (keep launcherx, use redirect)
        assertTrue(LocalAdbClient.isSkyworthMultiUserBlocked(
                "com.google.android.apps.tv.launcherx", hasSvc, twoUsers));
        // Single user or missing key service or different stock launcher -> allowed
        assertTrue(!LocalAdbClient.isSkyworthMultiUserBlocked(
                "com.google.android.apps.tv.launcherx", hasSvc, oneUser));
        assertTrue(!LocalAdbClient.isSkyworthMultiUserBlocked(
                "com.google.android.apps.tv.launcherx", "", twoUsers));
        assertTrue(!LocalAdbClient.isSkyworthMultiUserBlocked(
                "com.mitv.tvhome", hasSvc, twoUsers));

        // Known stock launchers include Amlogic & Coocaa
        assertTrue(LocalAdbClient.isKnownStockLauncher("com.droidlogic.mboxlauncher"));
        assertTrue(LocalAdbClient.isKnownStockLauncher("com.coocaa.tvhome"));

        // Radio add-on auto-start permission is wired into LocalAdbClient repair
        String cmds = LocalAdbClient.buildAddonPermissionsShell(
                java.util.Collections.singletonList(LocalAdbClient.ADDON_RADIO_PKG));
        assertTrue(cmds.contains("com.ryslavy.matcher.radio"));
        assertTrue(cmds.contains("APP_AUTO_START"));
    }

    @Test
    public void liquidClockShadowPadAlwaysCoversThreePassBlur() {
        for (float d : new float[]{1.0f, 1.5f, 2.0f, 3.0f}) {
            for (boolean large : new boolean[]{false, true}) {
                int r = LiquidClockView.shadowRadiusPx(d, large);
                int pad = LiquidClockView.shadowPadPx(d, large);
                assertTrue("pad (" + pad + ") must exceed 3*radius (" + (3 * r) + ") at d=" + d + " large=" + large,
                        pad >= 3 * r + 3);
            }
        }
    }

    @Test
    public void topPillStyleAndIconPlacementHelpers() {
        assertEquals("", FeaturePrefs.normalizePillStyle(null));
        assertEquals("", FeaturePrefs.normalizePillStyle("auto"));
        assertEquals(FeaturePrefs.PILL_STYLE_ROUND, FeaturePrefs.normalizePillStyle("round"));
        assertEquals(FeaturePrefs.PILL_STYLE_ROUND, FeaturePrefs.normalizePillStyle("ROUND"));
        assertEquals(FeaturePrefs.PILL_STYLE_WIDE, FeaturePrefs.normalizePillStyle("wide"));

        assertEquals(FeaturePrefs.ICON_PLACE_HOME, FeaturePrefs.normalizeIconPlacement("home", FeaturePrefs.ICON_PLACE_CC));
        assertEquals(FeaturePrefs.ICON_PLACE_CC, FeaturePrefs.normalizeIconPlacement("cc", FeaturePrefs.ICON_PLACE_HOME));
        assertEquals(FeaturePrefs.ICON_PLACE_BOTH, FeaturePrefs.normalizeIconPlacement("both", FeaturePrefs.ICON_PLACE_HOME));
        assertEquals(FeaturePrefs.ICON_PLACE_HIDDEN, FeaturePrefs.normalizeIconPlacement("hidden", FeaturePrefs.ICON_PLACE_HOME));
        assertEquals(FeaturePrefs.ICON_PLACE_CC, FeaturePrefs.normalizeIconPlacement("bogus", FeaturePrefs.ICON_PLACE_CC));

        assertEquals(FeaturePrefs.ICON_PLACE_CC, FeaturePrefs.nextIconPlacement(FeaturePrefs.ICON_PLACE_HOME));
        assertEquals(FeaturePrefs.ICON_PLACE_BOTH, FeaturePrefs.nextIconPlacement(FeaturePrefs.ICON_PLACE_CC));
        assertEquals(FeaturePrefs.ICON_PLACE_HIDDEN, FeaturePrefs.nextIconPlacement(FeaturePrefs.ICON_PLACE_BOTH));
        assertEquals(FeaturePrefs.ICON_PLACE_HOME, FeaturePrefs.nextIconPlacement(FeaturePrefs.ICON_PLACE_HIDDEN));

        assertTrue(FeaturePrefs.showOnHome(FeaturePrefs.ICON_PLACE_HOME));
        assertTrue(FeaturePrefs.showOnHome(FeaturePrefs.ICON_PLACE_BOTH));
        assertFalse(FeaturePrefs.showOnHome(FeaturePrefs.ICON_PLACE_CC));
        assertFalse(FeaturePrefs.showOnHome(FeaturePrefs.ICON_PLACE_HIDDEN));

        assertTrue(FeaturePrefs.showInControlCenter(FeaturePrefs.ICON_PLACE_CC));
        assertTrue(FeaturePrefs.showInControlCenter(FeaturePrefs.ICON_PLACE_BOTH));
        assertFalse(FeaturePrefs.showInControlCenter(FeaturePrefs.ICON_PLACE_HOME));
        assertFalse(FeaturePrefs.showInControlCenter(FeaturePrefs.ICON_PLACE_HIDDEN));
    }

    @Test
    public void ambientWeatherGeocodingParserHandlesUnicodeAndNestedArrays() {
        String sample = "{\"results\":["
                + "{\"id\":3067696,\"name\":\"Prague\",\"latitude\":50.08804,\"longitude\":14.42076,"
                + "\"country\":\"Czechia\",\"admin1\":\"Prague\",\"postcodes\":[\"100 00\",\"101 00\"]},"
                + "{\"id\":3077916,\"name\":\"\\u010cesk\\u00e9 Bud\\u011bjovice\",\"latitude\":48.97447,\"longitude\":14.47434,"
                + "\"country\":\"Czechia\",\"admin1\":\"South Bohemia\"},"
                + "{\"id\":1,\"name\":\"BadCoords\",\"latitude\":999.0,\"longitude\":10.0}"
                + "],\"generationtime_ms\":0.7}";
        List<AmbientWeather.Place> places = AmbientWeather.parseGeocodingJson(sample);
        assertEquals(2, places.size());

        assertEquals("Prague", places.get(0).name);
        assertEquals("Czechia", places.get(0).detail);
        assertEquals("Prague \u00B7 Czechia", places.get(0).displayLabel());
        assertEquals("50.0880", places.get(0).latString());
        assertEquals("14.4208", places.get(0).lonString());

        assertEquals("\u010cesk\u00e9 Bud\u011bjovice", places.get(1).name);
        assertEquals("South Bohemia, Czechia", places.get(1).detail);
        assertEquals("48.9745", places.get(1).latString());
        assertEquals("14.4743", places.get(1).lonString());

        assertTrue(AmbientWeather.parseGeocodingJson(null).isEmpty());
        assertTrue(AmbientWeather.parseGeocodingJson("{\"generationtime_ms\":0.2}").isEmpty());
    }

    @Test
    public void topBarOverflowPlanNeverExceedsHeaderBudget() {
        int roundPx = 84;
        int minWide = 148;
        int normalGap = 20;
        int compactGap = 12;
        int budget = 1150;

        // Case 1: 2 wide pills + 4 round pills -> fits in generous normal spacing with zero caps
        int[] norm1 = {190, 84, 210, 84, 84, 84};
        int[] comp1 = {166, 84, 186, 84, 84, 84};
        boolean[] wide1 = {true, false, true, false, false, false};
        MainActivity.TopBarPlan p1 = MainActivity.computeTopBarPlan(
                norm1, comp1, wide1, normalGap, compactGap, budget, minWide, roundPx);
        assertEquals(normalGap, p1.gapPx);
        assertFalse(p1.compactPadding);
        for (int w : p1.targetWidths) assertEquals(-1, w);

        // Case 2: 6 wide pills + media vinyl -> total normal overflows budget, must fit strictly inside budget
        int[] norm2 = {210, 84, 310, 230, 250, 220, 240};
        int[] comp2 = {186, 84, 286, 206, 226, 196, 216};
        boolean[] wide2 = {true, false, true, true, true, true, true};
        MainActivity.TopBarPlan p2 = MainActivity.computeTopBarPlan(
                norm2, comp2, wide2, normalGap, compactGap, budget, minWide, roundPx);
        assertEquals(compactGap, p2.gapPx);
        assertTrue(p2.compactPadding);
        int used = (norm2.length - 1) * p2.gapPx;
        for (int i = 0; i < norm2.length; i++) {
            int eff = p2.targetWidths[i] > 0 ? p2.targetWidths[i] : comp2[i];
            assertTrue("No pill may shrink below roundPx", eff >= roundPx);
            used += eff;
        }
        assertTrue("Total top-bar width (" + used + ") must stay <= budget (" + budget + ")", used <= budget);

        // Case 3: Extreme narrow budget -> auto-collapses excess wide pills cleanly to roundPx instead of overflowing
        MainActivity.TopBarPlan p3 = MainActivity.computeTopBarPlan(
                norm2, comp2, wide2, normalGap, compactGap, 760, minWide, roundPx);
        int used3 = (norm2.length - 1) * p3.gapPx;
        for (int i = 0; i < norm2.length; i++) {
            int eff = p3.targetWidths[i] > 0 ? p3.targetWidths[i] : comp2[i];
            assertTrue(eff >= roundPx);
            used3 += eff;
        }
        assertTrue("Extreme narrow budget (" + used3 + ") must fit <= 760", used3 <= 760);
    }

    @Test
    public void folderGridAdaptsColumnsAndCardSizeUpToSixPerRow() {
        FolderDialog.GridMetrics m1 = FolderDialog.computeGridMetrics(1, 960);
        FolderDialog.GridMetrics m2 = FolderDialog.computeGridMetrics(2, 960);
        FolderDialog.GridMetrics m3 = FolderDialog.computeGridMetrics(3, 960);
        FolderDialog.GridMetrics m4 = FolderDialog.computeGridMetrics(4, 960);
        FolderDialog.GridMetrics m5 = FolderDialog.computeGridMetrics(5, 960);
        FolderDialog.GridMetrics m6 = FolderDialog.computeGridMetrics(6, 960);
        FolderDialog.GridMetrics m12 = FolderDialog.computeGridMetrics(12, 960);

        assertEquals(1, m1.columns);
        assertEquals(2, m2.columns);
        assertEquals(3, m3.columns);
        assertEquals(4, m4.columns);
        assertEquals(5, m5.columns);
        assertEquals(6, m6.columns);
        assertEquals(6, m12.columns);

        // Fewer apps get noticeably larger 16:9 cards; 6+ caps at the App Library 6-col density
        assertTrue(m2.cardWidthDp > m3.cardWidthDp);
        assertTrue(m3.cardWidthDp > m4.cardWidthDp);
        assertTrue(m4.cardWidthDp > m5.cardWidthDp);
        assertTrue(m5.cardWidthDp > m6.cardWidthDp);
        assertEquals(m6.cardWidthDp, m12.cardWidthDp);
        assertEquals(m6.dialogWidthDp, m12.dialogWidthDp);

        // Every tier fits comfortably inside its dialog width with horizontal margins
        for (FolderDialog.GridMetrics m : new FolderDialog.GridMetrics[]{m1, m2, m3, m4, m5, m6, m12}) {
            int needed = m.columns * (m.cardWidthDp + 2 * m.itemMarginHDp) + 68;
            assertTrue("Dialog width " + m.dialogWidthDp + " must fit " + m.columns + " cards (" + needed + ")",
                    needed <= m.dialogWidthDp);
            assertTrue(m.cardHeightDp > 0 && m.cardHeightDp < m.cardWidthDp);
        }

        // Smaller display width clamps cleanly without crashing or dropping below minimum card size
        FolderDialog.GridMetrics narrow = FolderDialog.computeGridMetrics(6, 640);
        assertEquals(6, narrow.columns);
        assertTrue(narrow.dialogWidthDp <= 584);
        assertTrue(narrow.cardWidthDp >= 96);
    }

    @Test
    public void mediaMiniPlayerModeFiltersPausedAndHiddenSessionsCleanly() {
        assertEquals(FeaturePrefs.MEDIA_MODE_ALWAYS, FeaturePrefs.normalizeMediaMiniPlayerMode(null));
        assertEquals(FeaturePrefs.MEDIA_MODE_ALWAYS, FeaturePrefs.normalizeMediaMiniPlayerMode("bogus"));
        assertEquals(FeaturePrefs.MEDIA_MODE_PLAYING, FeaturePrefs.normalizeMediaMiniPlayerMode("PLAYING"));
        assertEquals(FeaturePrefs.MEDIA_MODE_HIDDEN, FeaturePrefs.normalizeMediaMiniPlayerMode("hidden"));

        assertEquals(FeaturePrefs.MEDIA_MODE_PLAYING, FeaturePrefs.nextMediaMiniPlayerMode(FeaturePrefs.MEDIA_MODE_ALWAYS));
        assertEquals(FeaturePrefs.MEDIA_MODE_HIDDEN, FeaturePrefs.nextMediaMiniPlayerMode(FeaturePrefs.MEDIA_MODE_PLAYING));
        assertEquals(FeaturePrefs.MEDIA_MODE_ALWAYS, FeaturePrefs.nextMediaMiniPlayerMode(FeaturePrefs.MEDIA_MODE_HIDDEN));

        final int PLAYING = android.media.session.PlaybackState.STATE_PLAYING;
        final int PAUSED = android.media.session.PlaybackState.STATE_PAUSED;
        final long PLAY_ACTION = android.media.session.PlaybackState.ACTION_PLAY;

        // Default ("always"): both playing and paused sessions appear
        assertTrue(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PLAYING, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_ALWAYS));
        assertTrue(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PAUSED, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_ALWAYS));

        // "playing": actively playing sessions appear, paused background sessions (e.g. Spotify) are hidden
        assertTrue(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PLAYING, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_PLAYING));
        assertFalse(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PAUSED, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_PLAYING));

        // "hidden": all sessions suppressed
        assertFalse(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PLAYING, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_HIDDEN));
        assertFalse(MediaSessionTracker.isRelevantSession("com.spotify.tv.android", "com.gathin.tvhome", PAUSED, PLAY_ACTION, true, FeaturePrefs.MEDIA_MODE_HIDDEN));
    }

    @Test
    public void trendingPicksMatchesAllInstalledServicesDeduplicatedInOrder() {
        java.util.Set<String> installed = new java.util.HashSet<>(java.util.Arrays.asList(
                "com.netflix.ninja",
                "com.wbd.stream",
                "com.amazon.amazonvideo.livingroom",
                "net.cme.voyo.cz.tvapp"
        ));
        List<String> providers = java.util.Arrays.asList(
                "Max",
                "HBO Max Amazon Channel",
                "Disney Plus",
                "Netflix",
                "Amazon Prime Video",
                "Prime Video with Ads",
                "Voyo"
        );
        List<TrendingPicksRepository.ServiceOption> matched =
                TrendingPicksRepository.matchAllInstalledServices(providers, installed);
        assertEquals(4, matched.size());
        assertEquals("com.wbd.stream", matched.get(0).pkg);
        assertEquals("Max", matched.get(0).label);
        assertEquals("com.netflix.ninja", matched.get(1).pkg);
        assertEquals("com.amazon.amazonvideo.livingroom", matched.get(2).pkg);
        assertEquals("net.cme.voyo.cz.tvapp", matched.get(3).pkg);
        assertEquals("Oneplay", matched.get(3).label);
    }

    @Test
    public void appLibraryReorderAlphaKeepsFocusedAndCarriedTileAtFullOpacity() {
        // Normal browsing: full opacity everywhere
        assertEquals(1f, AppLibraryDialog.cardAlphaFor(false, null, "a", false), 1e-4f);
        assertEquals(1f, AppLibraryDialog.cardAlphaFor(false, null, "a", true), 1e-4f);

        // Reorder mode idle (after drop or via Reorder pill): focused tile MUST remain 1.0 so it never dims or clips
        assertEquals(1f, AppLibraryDialog.cardAlphaFor(true, null, "a", true), 1e-4f);
        assertEquals(0.72f, AppLibraryDialog.cardAlphaFor(true, null, "b", false), 1e-4f);

        // Reorder mode carrying a tile: carried tile stays 1.0, others dim to 0.44
        assertEquals(1f, AppLibraryDialog.cardAlphaFor(true, "a", "a", true), 1e-4f);
        assertEquals(0.44f, AppLibraryDialog.cardAlphaFor(true, "a", "b", false), 1e-4f);
    }
}
