package com.gathin.tvhome;

import android.view.KeyEvent;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Pure JVM unit tests covering v1.2.8 features:
 * - Interactive automatic screensaver parity ({@link ClockInputController})
 * - 6 GPU window animation styles ({@link Motion} &amp; {@link FeaturePrefs})
 * - Mouse step-slider math ({@link PointerSupport})
 * - Scrollable overflow Dock indicator math ({@link DockOverflowIndicatorView})
 */
public class V128FeaturesTest {

    @Rule
    public TemporaryFolder tmpFolder = new TemporaryFolder();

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
    public void smartTopBarPlanAutoStacksDateAndNeverProducesGibberishPills() {
        // 1080p @ 2.0x density: headerW=1696px, inlineBudget=880px, stackedBudget=1352px, round=84px
        int roundPx = 84;
        int normalGap = 20, midGap = 16, compactGap = 10;
        int inlineBudget = 880;
        int stackedBudget = 1352;

        // Stage 1: 2 wide pills + 4 round pills -> fits inline without stacking date
        int[] norm1 = {196, 210, 84, 84, 84, 84};
        int[] comp1 = {166, 180, 84, 84, 84, 84};
        int[] min1 = {166, 180, 84, 84, 84, 84};
        boolean[] wide1 = {true, true, false, false, false, false};
        boolean[] pres1 = {false, false, false, false, false, false};
        MainActivity.TopBarPlan p1 = MainActivity.computeSmartTopBarPlan(
                norm1, comp1, min1, wide1, pres1, normalGap, midGap, compactGap, inlineBudget, stackedBudget, roundPx, false);
        assertFalse(p1.stackDateBelow);
        assertFalse(p1.compactText);

        // Stage 3: All 7 wide pills (Inputs, Ryslavy, VPN off, Discover, Recents, Apps, Settings) ->
        // auto-stacks date below clock and keeps ALL 7 pills at 100% full readable compact text (zero truncation!)
        int[] norm7 = {196, 214, 212, 232, 224, 182, 224};
        int[] comp7 = {168, 184, 182, 198, 190, 154, 192};
        int[] min7 = {168, 184, 182, 198, 190, 154, 192};
        boolean[] wide7 = {true, true, true, true, true, true, true};
        boolean[] pres7 = {false, false, false, false, false, false, true};
        MainActivity.TopBarPlan p7 = MainActivity.computeSmartTopBarPlan(
                norm7, comp7, min7, wide7, pres7, normalGap, midGap, compactGap, inlineBudget, stackedBudget, roundPx, false);
        assertTrue("7 wide pills must auto-stack date below clock", p7.stackDateBelow);
        assertTrue("7 wide pills should use compact 13sp text", p7.compactText);
        for (int w : p7.targetWidths) assertEquals("All 7 wide pills fit at full text", -1, w);

        // Stage 4: Extreme German 7 wide pills + Media vinyl -> trims ONLY dynamic Wi-Fi down to readable floor,
        // then collapses widest non-Settings pills directly to roundPx (NEVER between roundPx+1 and minReadable-1!)
        int[] normDe = {240, 84, 320, 220, 260, 230, 190, 290};
        int[] compDe = {210, 84, 300, 190, 226, 200, 160, 250};
        int[] minDe = {210, 84, 204, 190, 226, 200, 160, 250};
        boolean[] wideDe = {true, false, true, true, true, true, true, true};
        boolean[] presDe = {false, false, false, false, false, false, false, true};
        MainActivity.TopBarPlan pDe = MainActivity.computeSmartTopBarPlan(
                normDe, compDe, minDe, wideDe, presDe, normalGap, midGap, compactGap, inlineBudget, stackedBudget, roundPx, false);
        assertTrue(pDe.stackDateBelow);
        assertTrue(pDe.compactText);
        int totalDe = (normDe.length - 1) * pDe.gapPx;
        for (int i = 0; i < normDe.length; i++) {
            int eff = pDe.targetWidths[i] > 0 ? pDe.targetWidths[i] : compDe[i];
            assertTrue("No-Gibberish Invariant violated at index " + i + ": eff=" + eff + ", minReadable=" + minDe[i],
                    eff == roundPx || eff >= minDe[i]);
            totalDe += eff;
        }
        assertTrue("Total (" + totalDe + ") must fit <= stackedBudget (" + stackedBudget + ")", totalDe <= stackedBudget);
        assertEquals("Settings stays wide when preserved", -1, pDe.targetWidths[7]);

        // Stage 4 (two-row wrap enabled): Czech / Portuguese 7 wide pills + Media vinyl (8 pills) ->
        // wraps cleanly into 2 balanced rows beside clock+date keeping ALL wide pills at 100% full text!
        int[] normPt = {220, 84, 240, 290, 250, 240, 190, 290};
        int[] compPt = {196, 84, 212, 260, 224, 214, 168, 260};
        int[] minPt = {196, 84, 204, 260, 224, 214, 168, 260};
        MainActivity.TopBarPlan pPt = MainActivity.computeSmartTopBarPlan(
                normPt, compPt, minPt, wideDe, presDe, normalGap, midGap, compactGap, inlineBudget, stackedBudget, roundPx, false, true);
        assertTrue("Long locale 8 pills must wrap into 2 rows", pPt.row1Count > 0 && pPt.row1Count < normPt.length);
        assertTrue(pPt.stackDateBelow);
        for (int w : pPt.targetWidths) assertEquals("Every wide pill keeps 100% full text in 2-row mode", -1, w);
    }

    @Test
    public void heroTitleAutoSizeScalesLongAppNamesWithoutTruncatingShortOnes() {
        // Short title fits at full 68 sp
        assertEquals(68f, MainActivity.computeHeroTitleSp(68f, 34f, 240f, 1000f), 0.01f);
        // "Screen Recording App" (1290 px at 68 sp inside 1005 px room) smoothly scales to 52 sp
        assertEquals(52f, MainActivity.computeHeroTitleSp(68f, 34f, 1290f, 1005f), 0.01f);
        // Extreme 60-char name clamps gracefully at minSp (34 sp) instead of shrinking unreadably
        assertEquals(34f, MainActivity.computeHeroTitleSp(68f, 34f, 3800f, 1000f), 0.01f);
    }

    @Test
    public void backdropSkipModeCoversAllRotatableWallpaperAndVideoTypes() {
        assertEquals(WallpaperPlayer.SKIP_NONE,
                WallpaperPlayer.resolveBackdropSkipMode(false, true, false, 0, false, false, 0, 0));
        assertEquals(WallpaperPlayer.SKIP_AERIAL,
                WallpaperPlayer.resolveBackdropSkipMode(true, true, false, 0, false, false, 0, 0));
        assertEquals(WallpaperPlayer.SKIP_NONE,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, true, 1, false, false, 0, 0));
        assertEquals(WallpaperPlayer.SKIP_LOCAL_VIDEO,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, true, 3, false, false, 0, 0));
        assertEquals(WallpaperPlayer.SKIP_PICSUM,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, false, 0, true, false, 0, 0));
        assertEquals(WallpaperPlayer.SKIP_NONE,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, false, 0, false, true, 1, 0));
        assertEquals(WallpaperPlayer.SKIP_LOCAL_PHOTO,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, false, 0, false, true, 4, 0));
        assertEquals(WallpaperPlayer.SKIP_NONE,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, false, 0, false, false, 0, 1));
        assertEquals(WallpaperPlayer.SKIP_THEME_WALLPAPER,
                WallpaperPlayer.resolveBackdropSkipMode(true, false, false, 0, false, false, 0, 5));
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

    @Test
    public void diagnosticsIncludesAllNineOfficialAddonsIncludingRadio() {
        assertEquals(9, SystemDiagnostics.OFFICIAL_ADDONS.length);
        boolean foundRadio = false;
        for (SystemDiagnostics.AddonSpec spec : SystemDiagnostics.OFFICIAL_ADDONS) {
            if ("radio".equals(spec.id) && LocalAdbClient.ADDON_RADIO_PKG.equals(spec.packageName)) {
                foundRadio = true;
            }
        }
        assertTrue("OFFICIAL_ADDONS must include Matcher Radio", foundRadio);
    }

    @Test
    public void controlCenterWrapsHeaderShortcutStripForFourOrFiveIcons() {
        assertFalse(FeaturePrefs.shouldWrapControlCenterShortcuts(1, false));
        assertFalse(FeaturePrefs.shouldWrapControlCenterShortcuts(3, false));
        assertTrue(FeaturePrefs.shouldWrapControlCenterShortcuts(4, false));
        assertTrue(FeaturePrefs.shouldWrapControlCenterShortcuts(5, false));
        assertFalse(FeaturePrefs.shouldWrapControlCenterShortcuts(2, true));
        assertTrue(FeaturePrefs.shouldWrapControlCenterShortcuts(3, true));

        // Variant B compact 2-row right-side grid splits: 1-3 inline, 4 -> 2+2, 5 -> 2+3, 6 -> 3+3
        assertEquals(0, FeaturePrefs.controlCenterTopRowCount(0));
        assertEquals(1, FeaturePrefs.controlCenterTopRowCount(1));
        assertEquals(2, FeaturePrefs.controlCenterTopRowCount(2));
        assertEquals(3, FeaturePrefs.controlCenterTopRowCount(3));
        assertEquals(2, FeaturePrefs.controlCenterTopRowCount(4));
        assertEquals(2, FeaturePrefs.controlCenterTopRowCount(5));
        assertEquals(3, FeaturePrefs.controlCenterTopRowCount(6));
    }

    @Test
    public void recentsGridColumnsAndPrefsNormalizeCleanly() {
        assertEquals(1, RecentsDialog.gridColumnsForCount(1));
        assertEquals(2, RecentsDialog.gridColumnsForCount(2));
        assertEquals(3, RecentsDialog.gridColumnsForCount(3));
        assertEquals(4, RecentsDialog.gridColumnsForCount(4));
        assertEquals(4, RecentsDialog.gridColumnsForCount(12));

        assertEquals(FeaturePrefs.RECENTS_LAYOUT_CAROUSEL, FeaturePrefs.normalizeRecentsLayout(null));
        assertEquals(FeaturePrefs.RECENTS_LAYOUT_CAROUSEL, FeaturePrefs.normalizeRecentsLayout("unknown"));
        assertEquals(FeaturePrefs.RECENTS_LAYOUT_GRID, FeaturePrefs.normalizeRecentsLayout("GRID"));

        assertEquals(FeaturePrefs.SAVER_LAUNCH_SYSTEM, FeaturePrefs.normalizeScreensaverLaunchMode(null));
        assertEquals(FeaturePrefs.SAVER_LAUNCH_MATCHER, FeaturePrefs.normalizeScreensaverLaunchMode("matcher"));
    }

    @Test
    public void screensaverComponentNormalizationMatchesShortAndFullClassNames() {
        assertTrue(LocalAdbClient.matchesScreensaverComponent(
                "com.example.saver/.MyDream", "com.example.saver/com.example.saver.MyDream"));
        assertTrue(LocalAdbClient.matchesScreensaverComponent(
                "com.google.android.apps.tv.dreamx/.service.Backdrop,extra",
                "com.google.android.apps.tv.dreamx/com.google.android.apps.tv.dreamx.service.Backdrop"));
        assertFalse(LocalAdbClient.matchesScreensaverComponent(
                "com.gathin.tvhome/.ClockDream", "com.example.saver/.MyDream"));
    }

    @Test
    public void localVideoCatalogFiltersUsbAndLocalPlaylistsCleanly() {
        assertTrue(LocalVideoCatalog.isSupportedVideoName("Ocean_4K.mp4"));
        assertTrue(LocalVideoCatalog.isSupportedVideoName("alpine.MOV"));
        assertTrue(LocalVideoCatalog.isSupportedVideoName("clip.mkv"));
        assertTrue(LocalVideoCatalog.isSupportedVideoName("clip.webm"));
        assertFalse(LocalVideoCatalog.isSupportedVideoName("._hidden.mp4"));
        assertFalse(LocalVideoCatalog.isSupportedVideoName("poster.jpg"));

        assertEquals("Ocean 4K", LocalVideoCatalog.displayTitleForFileName("/storage/ABCD/Ocean_4K.mp4"));
        assertTrue(LocalVideoCatalog.isRemovablePath("/storage/1234-ABCD/Videos/clip.mp4"));
        assertFalse(LocalVideoCatalog.isRemovablePath("/storage/emulated/0/Movies/clip.mp4"));

        List<LocalVideoCatalog.VideoEntry> all = java.util.Arrays.asList(
                new LocalVideoCatalog.VideoEntry("/storage/emulated/0/Movies/a.mp4", "Alpha", "/storage/emulated/0/Movies", "Movies", false, false),
                new LocalVideoCatalog.VideoEntry("/storage/USB1/Aerials/b.mp4", "Beta", "/storage/USB1/Aerials", "USB: Aerials", false, true),
                new LocalVideoCatalog.VideoEntry("/storage/USB1/Aerials/c.mkv", "Gamma", "/storage/USB1/Aerials", "USB: Aerials", false, true)
        );
        List<LocalVideoCatalog.FolderGroup> folders = LocalVideoCatalog.groupFolders(all);
        assertEquals(2, folders.size());
        assertTrue("USB folder sorts first", folders.get(0).isRemovable);
        assertEquals(2, folders.get(0).count);

        List<LocalVideoCatalog.VideoEntry> dirOnly = LocalVideoCatalog.filterPlaylist(all, LocalVideoCatalog.PREFIX_DIR + "/storage/USB1/Aerials");
        assertEquals(2, dirOnly.size());
        List<LocalVideoCatalog.VideoEntry> single = LocalVideoCatalog.filterPlaylist(all, LocalVideoCatalog.PREFIX_URI + "/storage/USB1/Aerials/b.mp4");
        assertEquals(1, single.size());
        assertEquals("Beta", single.get(0).title);
        // Unplugged USB URI falls back gracefully to remaining videos
        List<LocalVideoCatalog.VideoEntry> fallback = LocalVideoCatalog.filterPlaylist(all, LocalVideoCatalog.PREFIX_URI + "/storage/GONE/x.mp4");
        assertEquals(3, fallback.size());

        LocalVideoCatalog.VideoEntry nextSeq = LocalVideoCatalog.pickNextFromList(
                dirOnly, "/storage/USB1/Aerials/b.mp4", FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL, new java.util.Random(1));
        org.junit.Assert.assertNotNull(nextSeq);
        assertEquals("Gamma", nextSeq.title);
    }

    @Test
    public void vinylDiscStaysSpinningOverSharpHomeWhenMiniPlayerIsOpen() {
        assertTrue(FeaturePrefs.shouldVinylSpinForState(true, false, true));
        assertTrue(FeaturePrefs.shouldVinylSpinForState(true, false, false));
        // Sharp Home (backdrop blur OFF): popup (MediaMiniPlayerDialog) keeps vinyl spinning live
        assertTrue(FeaturePrefs.shouldVinylSpinForState(true, true, false));
        // Opaque full-screen blur veil covering Home: pause vinyl until veil clears
        assertFalse(FeaturePrefs.shouldVinylSpinForState(true, true, true));
        // Paused Home activity: always off
        assertFalse(FeaturePrefs.shouldVinylSpinForState(false, false, false));
        assertFalse(FeaturePrefs.shouldVinylSpinForState(false, true, false));
    }

    @Test
    public void librarySortTogglesAlphaAndInstallDateBidirectionally() {
        assertEquals(LibraryApps.SORT_AZ, LibraryApps.nextAlphaSortMode(""));
        assertEquals(LibraryApps.SORT_ZA, LibraryApps.nextAlphaSortMode(LibraryApps.SORT_AZ));
        assertEquals(LibraryApps.SORT_AZ, LibraryApps.nextAlphaSortMode(LibraryApps.SORT_ZA));
        assertEquals(LibraryApps.SORT_AZ, LibraryApps.nextAlphaSortMode(LibraryApps.SORT_DATE_DESC));

        assertEquals(LibraryApps.SORT_DATE_DESC, LibraryApps.nextDateSortMode(""));
        assertEquals(LibraryApps.SORT_DATE_ASC, LibraryApps.nextDateSortMode(LibraryApps.SORT_DATE_DESC));
        assertEquals(LibraryApps.SORT_DATE_DESC, LibraryApps.nextDateSortMode(LibraryApps.SORT_DATE_ASC));
        assertEquals(LibraryApps.SORT_DATE_DESC, LibraryApps.nextDateSortMode(LibraryApps.SORT_AZ));

        java.text.Collator col = java.text.Collator.getInstance(java.util.Locale.US);
        assertTrue(LibraryApps.compareAlpha("Alpha", "a", "Zeta", "z", true, col) < 0);
        assertTrue(LibraryApps.compareAlpha("Alpha", "a", "Zeta", "z", false, col) > 0);

        // Newest first puts larger timestamp earlier; oldest first puts smaller timestamp earlier
        assertTrue(LibraryApps.compareInstallDate(2000L, "Alpha", "a", 1000L, "Beta", "b", true, col) < 0);
        assertTrue(LibraryApps.compareInstallDate(2000L, "Alpha", "a", 1000L, "Beta", "b", false, col) > 0);
        // Equal install timestamps tie-break cleanly A-Z
        assertTrue(LibraryApps.compareInstallDate(1000L, "Alpha", "a", 1000L, "Beta", "b", true, col) < 0);
        assertTrue(LibraryApps.compareInstallDate(1000L, "Alpha", "a", 1000L, "Beta", "b", false, col) < 0);

        // Recents grid hides single-app footer buttons; carousel keeps them
        assertTrue(RecentsDialog.showSingleAppFooterActions(false));
        assertFalse(RecentsDialog.showSingleAppFooterActions(true));
    }

    @Test
    public void localPhotoCatalogAndQrMediaUploadValidationWorkCleanly() {
        assertTrue(LocalPhotoCatalog.isSupportedImageName("sunset_4k.jpg"));
        assertTrue(LocalPhotoCatalog.isSupportedImageName("Alpine.JPEG"));
        assertTrue(LocalPhotoCatalog.isSupportedImageName("minimal.png"));
        assertTrue(LocalPhotoCatalog.isSupportedImageName("fjord.webp"));
        assertFalse(LocalPhotoCatalog.isSupportedImageName(".hidden.jpg"));
        assertFalse(LocalPhotoCatalog.isSupportedImageName("clip.mp4"));

        assertEquals(5, FeaturePrefs.nextLocalPhotoIntervalMinutes(0));
        assertEquals(15, FeaturePrefs.nextLocalPhotoIntervalMinutes(5));
        assertEquals(30, FeaturePrefs.nextLocalPhotoIntervalMinutes(15));
        assertEquals(60, FeaturePrefs.nextLocalPhotoIntervalMinutes(30));
        assertEquals(180, FeaturePrefs.nextLocalPhotoIntervalMinutes(60));
        assertEquals(1440, FeaturePrefs.nextLocalPhotoIntervalMinutes(180));
        assertEquals(0, FeaturePrefs.nextLocalPhotoIntervalMinutes(1440));
        assertEquals(15, FeaturePrefs.normalizeLocalPhotoInterval(999));

        List<LocalPhotoCatalog.PhotoEntry> all = java.util.Arrays.asList(
                new LocalPhotoCatalog.PhotoEntry("/storage/emulated/0/Pictures/a.jpg", "Alpha", "/storage/emulated/0/Pictures", "Pictures", false, false, 1L),
                new LocalPhotoCatalog.PhotoEntry("/storage/USB1/Wallpapers/b.png", "Beta", "/storage/USB1/Wallpapers", "USB: Wallpapers", false, true, 2L),
                new LocalPhotoCatalog.PhotoEntry("/storage/USB1/Wallpapers/c.webp", "Gamma", "/storage/USB1/Wallpapers", "USB: Wallpapers", false, true, 3L)
        );
        List<LocalPhotoCatalog.FolderGroup> folders = LocalPhotoCatalog.groupFolders(all);
        assertEquals(2, folders.size());
        assertTrue("USB photo folder sorts first", folders.get(0).isRemovable);
        assertEquals(2, folders.get(0).count);

        List<LocalPhotoCatalog.PhotoEntry> dirOnly = LocalPhotoCatalog.filterPlaylist(all, LocalPhotoCatalog.PREFIX_DIR + "/storage/USB1/Wallpapers");
        assertEquals(2, dirOnly.size());
        LocalPhotoCatalog.PhotoEntry nextSeq = LocalPhotoCatalog.pickNextFromList(
                dirOnly, "/storage/USB1/Wallpapers/b.png", FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL, new java.util.Random(1));
        org.junit.Assert.assertNotNull(nextSeq);
        assertEquals("Gamma", nextSeq.title);

        // Video container magic validation (MP4 ftyp & MKV/WebM EBML)
        byte[] mp4Head = new byte[]{0x00, 0x00, 0x00, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
        byte[] mkvHead = new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0, 0, 0, 0, 0, 0, 0};
        byte[] bogus = new byte[]{'H', 'E', 'L', 'L', 'O', ' ', 'W', 'O', 'R', 'L', 'D', '!'};
        assertTrue(LocalVideoCatalog.isValidVideoMagic(mp4Head));
        assertTrue(LocalVideoCatalog.isValidVideoMagic(mkvHead));
        assertFalse(LocalVideoCatalog.isValidVideoMagic(bogus));

        // QR filename sanitizer & path-traversal rejection
        assertEquals("my_video.mp4", QrConfigServer.sanitizeMediaFilename("../../my?video.MP4", "vid", ".mp4", false));
        assertEquals("sunset.webp", QrConfigServer.sanitizeMediaFilename("C:\\Users\\a\\sunset.WEBP", "photo", ".jpg", true));
        assertEquals("hidden.jpg", QrConfigServer.sanitizeMediaFilename("..hidden.exe", "photo", ".jpg", true));
        assertEquals("photo.jpg", QrConfigServer.sanitizeMediaFilename("...", "photo", ".jpg", true));
        assertTrue(QrConfigServer.isSafeStoredName(QrConfigServer.sanitizeMediaFilename("a..b..c.mp4", "vid", ".mp4", false)));
        assertTrue(QrConfigServer.isSafeStoredName("ocean-4k.mp4"));
        assertFalse(QrConfigServer.isSafeStoredName("../secret.json"));
        assertFalse(QrConfigServer.isSafeStoredName(".hidden"));
        assertFalse(QrConfigServer.isSafeStoredName("sub/file.jpg"));

        // Local video placement target (Home & Screensaver / Home only / Screensaver only / Off)
        assertEquals(FeaturePrefs.LOCAL_VIDEO_TARGET_HOME, FeaturePrefs.nextLocalVideoTarget(FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH));
        assertEquals(FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER, FeaturePrefs.nextLocalVideoTarget(FeaturePrefs.LOCAL_VIDEO_TARGET_HOME));
        assertEquals(FeaturePrefs.LOCAL_VIDEO_TARGET_OFF, FeaturePrefs.nextLocalVideoTarget(FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER));
        assertEquals(FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH, FeaturePrefs.nextLocalVideoTarget(FeaturePrefs.LOCAL_VIDEO_TARGET_OFF));
        assertTrue(FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH));
        assertTrue(FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.LOCAL_VIDEO_TARGET_HOME));
        assertFalse(FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER));
        assertFalse(FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.LOCAL_VIDEO_TARGET_OFF));
        assertTrue(FeaturePrefs.shouldScreensaverUseLocalVideo(FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER, false));
        assertTrue(FeaturePrefs.shouldScreensaverUseLocalVideo(FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH, true));
        assertFalse(FeaturePrefs.shouldScreensaverUseLocalVideo(FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH, false));
        assertFalse(FeaturePrefs.shouldScreensaverUseLocalVideo(FeaturePrefs.LOCAL_VIDEO_TARGET_HOME, true));
        assertFalse(FeaturePrefs.shouldScreensaverUseLocalVideo(FeaturePrefs.LOCAL_VIDEO_TARGET_OFF, true));
    }

    @Test
    public void picsumSavedFileNameAndExtensionDetectionAreSafeAndDeterministic() {
        byte[] jpg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0};
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

        assertEquals(".jpg", PicsumWallpapers.extensionForMagic(jpg));
        assertEquals(".png", PicsumWallpapers.extensionForMagic(png));
        assertEquals(".webp", PicsumWallpapers.extensionForMagic(webp));
        assertEquals(".jpg", PicsumWallpapers.extensionForMagic(null));

        assertEquals("image/jpeg", PicsumWallpapers.mimeTypeForExtension(".jpg"));
        assertEquals("image/png", PicsumWallpapers.mimeTypeForExtension(".png"));
        assertEquals("image/webp", PicsumWallpapers.mimeTypeForExtension(".webp"));

        assertEquals("picsum-1043.jpg", PicsumWallpapers.buildSavedFileName("1043", jpg, 1700000000000L));
        assertEquals("picsum-42_hero.webp", PicsumWallpapers.buildSavedFileName("../42_hero/..", webp, 1700000000000L));
        String fallback = PicsumWallpapers.buildSavedFileName("///", png, 1700000000000L);
        assertTrue("Fallback uses timestamp and png ext: " + fallback,
                fallback.startsWith("picsum-") && fallback.endsWith(".png") && fallback.length() >= 26);
    }

    @Test
    public void wallpaperMotionOnlyRunsForStaticFullBleedWallpapersAndNeverExposesEdges() {
        // Gate strictly rejects videos, disabled wallpapers, reduced motion, FIT_CENTER portraits, and opt-out
        assertTrue(WallpaperMotion.shouldAnimate(true, true, false, false, true));
        assertFalse(WallpaperMotion.shouldAnimate(false, true, false, false, true));
        assertFalse(WallpaperMotion.shouldAnimate(true, false, false, false, true));
        assertFalse("Must never animate live Aerial/Local videos",
                WallpaperMotion.shouldAnimate(true, true, true, false, true));
        assertFalse(WallpaperMotion.shouldAnimate(true, true, false, true, true));
        assertFalse("Must never animate FIT_CENTER portraits",
                WallpaperMotion.shouldAnimate(true, true, false, false, false));

        // Zero/negative dimensions return exact identity
        float[] id = new float[3];
        WallpaperMotion.computeTransform(12_000L, 0, 1080, 0.5, id);
        assertEquals(1f, id[0], 1e-6f);
        assertEquals(0f, id[1], 1e-6f);
        assertEquals(0f, id[2], 1e-6f);

        // Brute-force edge-safety sweep across 720p, 1080p, 4K, multiple phase seeds & 3+ minutes
        int[][] dims = {{1280, 720}, {1920, 1080}, {3840, 2160}};
        float[] out = new float[3];
        for (int[] d : dims) {
            int w = d[0], h = d[1];
            float minScaleSeen = Float.MAX_VALUE, maxScaleSeen = 0f;
            float minTx = Float.MAX_VALUE, maxTx = -Float.MAX_VALUE;
            for (int seedIdx = 0; seedIdx < 5; seedIdx++) {
                double seed = seedIdx * 1.23;
                for (long ms = 0; ms <= 180_000L; ms += 900L) {
                    WallpaperMotion.computeTransform(ms, w, h, seed, out);
                    float s = out[0], tx = out[1], ty = out[2];
                    assertTrue("Scale in bounds: " + s,
                            s >= WallpaperMotion.MIN_SCALE - 1e-4f && s <= WallpaperMotion.MAX_SCALE + 1e-4f);
                    float safeX = WallpaperMotion.maxSafePanPx(w, s);
                    float safeY = WallpaperMotion.maxSafePanPx(h, s);
                    assertTrue("Zero horizontal edge exposure: |tx|=" + Math.abs(tx) + " safe=" + safeX,
                            Math.abs(tx) < safeX);
                    assertTrue("Zero vertical edge exposure: |ty|=" + Math.abs(ty) + " safe=" + safeY,
                            Math.abs(ty) < safeY);
                    minScaleSeen = Math.min(minScaleSeen, s);
                    maxScaleSeen = Math.max(maxScaleSeen, s);
                    minTx = Math.min(minTx, tx);
                    maxTx = Math.max(maxTx, tx);
                }
            }
            assertTrue("Scale smoothly breathes across range", maxScaleSeen - minScaleSeen > 0.06f);
            assertTrue("Pan drifts both left and right", minTx < -5f && maxTx > 5f);
        }
    }

    @Test
    public void upstreamCleanYourTvFixesWorkAsExpected() throws Exception {
        // 1. Config.dir skips getExternalFilesDir when primary folder already exists (#4868)
        File primary = tmpFolder.newFolder("files");
        assertSame(primary, Config.dir(primary, () -> {
            throw new AssertionError("fallback must not run when primary folder exists");
        }));
        File fallback = new File(tmpFolder.getRoot(), "fb");
        assertSame(fallback, Config.dir(new File(tmpFolder.getRoot(), "missing"), () -> fallback));
        File notDir = tmpFolder.newFile("regular");
        assertEquals(fallback, Config.dir(notDir, () -> fallback));
        assertNull(Config.dir(new File(tmpFolder.getRoot(), "none"), () -> null));

        // 2. HomeKeyService voice search deep-link preservation & holdOnlyHome
        String stock = "com.google.android.apps.tv.launcherx";
        assertTrue(HomeKeyService.opensStockHome(HomeKeyService.ASSISTANT_PACKAGE, stock));
        assertTrue(HomeKeyService.opensStockHome(stock, stock));
        assertFalse(HomeKeyService.opensStockHome("com.netflix.ninja", stock));
        assertTrue(HomeKeyService.deepLinked(1000L, 1000L + HomeKeyService.DEEP_LINK_WINDOW_MS));
        assertFalse(HomeKeyService.deepLinked(6000L, 6000L));
        assertTrue(HomeKeyService.DEEP_LINK_BURST_MS < HomeKeyService.DEEP_LINK_WINDOW_MS);
        assertTrue(HomeKeyService.holdOnlyHome(true, KeyEvent.KEYCODE_HOME, null, "notifications"));
        assertFalse(HomeKeyService.holdOnlyHome(true, KeyEvent.KEYCODE_HOME, "tap.app", "notifications"));
        assertFalse(HomeKeyService.holdOnlyHome(false, KeyEvent.KEYCODE_HOME, null, "notifications"));

        // 3. InputKeyService falls back to VIEW_INPUTS when panel is empty or fails to start
        assertTrue(InputKeyService.needsInputsFallback("", () -> {
            throw new AssertionError("empty panel must not be tried");
        }));
        assertTrue(InputKeyService.needsInputsFallback("com.tv/.Panel", () -> false));
        assertFalse(InputKeyService.needsInputsFallback("com.tv/.Panel", () -> true));

        // 4. MainActivity.CpuDisplay keeps last valid CPU % across Home resume (#4933)
        MainActivity.CpuDisplay display = new MainActivity.CpuDisplay();
        assertEquals(-1, display.update(-1));
        assertEquals(6, display.update(6));
        assertEquals(6, display.update(-1));
        assertEquals(11, display.update(11));
    }

    @Test
    public void modalMotionHzAndResolutionTiersRespectQualitySliders() {
        boolean prevOptics = ExpressiveGlass.isHomeLiquidOpticsEnabled();
        boolean prevLive = ExpressiveGlass.isLiveMotionRefractionEnabled();
        int prevModal = ExpressiveGlass.refractModalHz();
        int prevBasic = ExpressiveGlass.refractBasicHz();
        try {
            ExpressiveGlass.setHomeLiquidOpticsEnabled(true);
            ExpressiveGlass.setLiveMotionRefractionEnabled(true);
            ExpressiveGlass.setRefractModalHz(5);
            assertEquals(5, ExpressiveGlass.effectiveModalMotionHz());
            ExpressiveGlass.setRefractModalHz(15);
            assertEquals(15, ExpressiveGlass.effectiveModalMotionHz());

            ExpressiveGlass.setLiveMotionRefractionEnabled(false);
            assertEquals(2, ExpressiveGlass.effectiveModalMotionHz());

            ExpressiveGlass.setHomeLiquidOpticsEnabled(false);
            ExpressiveGlass.setRefractBasicHz(8);
            assertEquals(4, ExpressiveGlass.effectiveModalMotionHz());

            // All 7 resolution tiers scale cleanly from 240x135 to Native 1920x1080
            assertEquals(240, ExpressiveGlass.aerialSampleWidthForTier(0, 1920, 1080));
            assertEquals(135, ExpressiveGlass.aerialSampleHeightForTier(0, 1920, 1080));
            assertEquals(960, ExpressiveGlass.aerialSampleWidthForTier(4, 1920, 1080));
            assertEquals(1920, ExpressiveGlass.aerialSampleWidthForTier(6, 1920, 1080));
            assertEquals(1080, ExpressiveGlass.aerialSampleHeightForTier(6, 1920, 1080));
        } finally {
            ExpressiveGlass.setHomeLiquidOpticsEnabled(prevOptics);
            ExpressiveGlass.setLiveMotionRefractionEnabled(prevLive);
            ExpressiveGlass.setRefractModalHz(prevModal);
            ExpressiveGlass.setRefractBasicHz(prevBasic);
        }
    }

    @Test
    public void wallpaperMotionYieldResumesWithoutSkippingAhead() {
        WallpaperMotion motion = new WallpaperMotion(0.5);
        motion.resetClockForTest(10_000L);
        motion.setMinFrameIntervalMs(66L);

        // Normal progression before modal focus-ring yield
        assertEquals(0L, motion.advanceClockForFrame(10_000L, false));
        assertEquals(-1L, motion.advanceClockForFrame(10_030L, false));
        assertEquals(100L, motion.advanceClockForFrame(10_100L, false));

        // User scrolls inside Settings / Folder / App Library for 12 full seconds
        assertEquals(-1L, motion.advanceClockForFrame(10_150L, true));
        assertEquals(-1L, motion.advanceClockForFrame(15_000L, true));
        assertEquals(-1L, motion.advanceClockForFrame(22_150L, true));

        // On resume at 22_200 ms, elapsed must continue from 150 ms (exact yield start), NOT jump to 12_200 ms!
        long resumed = motion.advanceClockForFrame(22_200L, false);
        assertEquals(150L, resumed);
        assertEquals(22_050L, motion.startUptimeMs());

        // Subsequent frame continues smoothly at +100 ms -> 250 ms
        assertEquals(250L, motion.advanceClockForFrame(22_300L, false));

        // A second yield pause also accumulates cleanly with zero jump
        assertEquals(-1L, motion.advanceClockForFrame(22_360L, true));
        assertEquals(310L, motion.advanceClockForFrame(30_360L, false));
    }

    @Test
    public void behindModalRefreshSliderSupportsPausedZeroAndCustomHz() {
        int prevBehind = ExpressiveGlass.refractBehindHz();
        try {
            assertEquals(0, ExpressiveGlass.clampToStep(0, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS));
            assertEquals(0, ExpressiveGlass.clampToStep(-10, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS));
            assertEquals(0, ExpressiveGlass.stepIndex(0, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS));
            assertEquals(2, ExpressiveGlass.clampToStep(2, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS));
            assertEquals(60, ExpressiveGlass.clampToStep(120, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS));

            ExpressiveGlass.setRefractBehindHz(0);
            assertEquals(0, ExpressiveGlass.refractBehindHz());
            assertEquals(Long.MAX_VALUE, ExpressiveGlass.refractBehindIntervalMs());

            ExpressiveGlass.setRefractBehindHz(2);
            assertEquals(2, ExpressiveGlass.refractBehindHz());
            assertEquals(500L, ExpressiveGlass.refractBehindIntervalMs());

            ExpressiveGlass.setRefractBehindHz(60);
            assertEquals(60, ExpressiveGlass.refractBehindHz());
            assertEquals(0L, ExpressiveGlass.refractBehindIntervalMs());
        } finally {
            ExpressiveGlass.setRefractBehindHz(prevBehind);
        }
    }

    @Test
    public void staticWallpaperMotionPausesBehindLargeMenusAndAddonsNotMiniPlayer() {
        // Home idle or compact Media Mini-Player -> keep static wallpaper motion running!
        assertFalse(MainActivity.shouldPauseStaticMotionForModal(false, false, false, false, false, false, false, false));

        // Large menus, dropdown menus & add-ons -> pause static wallpaper motion & preserve full ambient glow capture!
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(true, false, false, false, false, false, false, false));  // Control Center
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, true, false, false, false, false, false, false));  // App Library / Recents / Discover / Folder overlay
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, true, false, false, false, false, false));  // Launcher Settings
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, false, true, false, false, false, false));  // Modular Add-ons
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, false, false, true, false, false, false));  // Folder dialog
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, false, false, false, true, false, false));  // Folder prompt
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, false, false, false, false, true, false));  // Card prompt
        assertTrue(MainActivity.shouldPauseStaticMotionForModal(false, false, false, false, false, false, false, true));  // Settings/Inputs dropdown popup
    }

    @Test
    public void videoWallpaperPlaybackPausesBehindLargeMenusAndDuringCompactFocusMoves() {
        // Home idle & Home focus movement: video plays freely
        assertFalse(WallpaperPlayer.shouldPauseAerialPlayback(false, false, false));
        assertFalse(WallpaperPlayer.shouldPauseAerialPlayback(false, false, true));

        // Large menus & full add-ons: video pauses cleanly in-place (matching static photo motion)
        assertTrue(WallpaperPlayer.shouldPauseAerialPlayback(true, false, false));
        assertTrue(WallpaperPlayer.shouldPauseAerialPlayback(true, false, true));

        // Compact Media Mini-Player: plays smoothly while idle, pauses in lockstep while wobbly focus moves
        assertFalse(WallpaperPlayer.shouldPauseAerialPlayback(false, true, false));
        assertTrue(WallpaperPlayer.shouldPauseAerialPlayback(false, true, true));
    }
}
