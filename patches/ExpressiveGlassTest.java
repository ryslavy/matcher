package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Pure JVM tests for the Android 17 Expressive frosted-glass color math and adaptive folder layouts. */
public class ExpressiveGlassTest {

    @Test
    public void aospBackdropSigmaMatchesOneOverSqrt3Conversion() {
        // 34dp at density=2.0 -> 68 * 0.57735 = 39.26 -> clamped cleanly to 38px for Mali GPU budget.
        assertEquals(38f, ExpressiveGlass.backdropSigmaPx(2.0f, ExpressiveGlass.SHADE_BLUR_RADIUS_DP), 0.01f);
        // 28dp nested Material 3 Expressive blur at density=2.0 -> 56 * 0.57735 = 32.33px.
        assertEquals(32.331f, ExpressiveGlass.backdropSigmaPx(2.0f, ExpressiveGlass.NESTED_BLUR_RADIUS_DP), 0.05f);
        // 23dp at density=2.0 -> 46 * 0.57735 = 26.56px.
        assertEquals(26.558f, ExpressiveGlass.backdropSigmaPx(2.0f, ExpressiveGlass.DIALOG_BLUR_RADIUS_DP), 0.05f);
        // Very small density clamps at 12px minimum.
        assertEquals(12f, ExpressiveGlass.backdropSigmaPx(0.5f, 10f), 0.01f);
    }

    @Test
    public void extractSeedRgbFallsBackToAospSurfaceEffect0ForNeutralImages() {
        int[] grey = new int[400];
        for (int i = 0; i < grey.length; i++) grey[i] = 0xFF333333;
        assertEquals(ExpressiveGlass.DEFAULT_SEED_RGB, ExpressiveGlass.extractSeedRgb(grey));
        assertEquals(ExpressiveGlass.DEFAULT_SEED_RGB, ExpressiveGlass.extractSeedRgb(null));
    }

    @Test
    public void extractSeedRgbTracksDominantWallpaperHue() {
        int[] sunset = new int[500];
        for (int i = 0; i < sunset.length; i++) sunset[i] = 0xFFD97228;
        int seed = ExpressiveGlass.extractSeedRgb(sunset);
        int r = (seed >> 16) & 0xFF, g = (seed >> 8) & 0xFF, b = seed & 0xFF;
        assertTrue("Warm sunset seed should be red-dominant", r > g && g > b);

        int tonal = ExpressiveGlass.tonalAccent800(seed);
        float[] hsv = new float[3];
        ExpressiveGlass.rgbToHsv((tonal >> 16) & 0xFF, (tonal >> 8) & 0xFF, tonal & 0xFF, hsv);
        assertTrue("Material 3 accent1_800 must stay deep dark tone", hsv[2] >= 0.20f && hsv[2] <= 0.33f);
        assertTrue("Material 3 accent1_800 must stay refined saturation", hsv[1] >= 0.18f && hsv[1] <= 0.46f);
    }

    @Test
    public void refineFocusAccentTamesNeonColorsIntoOpticalGlass() {
        // KICK neon green (#53FC18): saturation 90%+ must be tamed into refined optical crystal.
        int refined = ExpressiveGlass.refineFocusAccent(0xFF53FC18);
        float[] hsv = new float[3];
        ExpressiveGlass.rgbToHsv((refined >> 16) & 0xFF, (refined >> 8) & 0xFF, refined & 0xFF, hsv);
        assertTrue("Refined highlight should remain in green hue family", hsv[0] >= 80f && hsv[0] <= 155f);
        assertTrue("Refined highlight must not stay garish neon saturation: " + hsv[1], hsv[1] <= 0.56f);
        assertTrue("Refined highlight must stay luminous for Fresnel catchlight", hsv[2] >= 0.72f);
    }

    @Test
    public void panelAndDockGlassColorsPreserveExpectedTranslucency() {
        int[] overHome = ExpressiveGlass.panelGlassColors(0x2E7D6A, false);
        int[] frostedOverSharp = ExpressiveGlass.panelGlassColors(0x2E7D6A, false, true);
        int[] smoked = ExpressiveGlass.panelGlassColors(0x2E7D6A, true);
        int[] dock = ExpressiveGlass.dockGlassColors(0x2E7D6A);
        assertEquals(3, overHome.length);
        assertEquals(3, frostedOverSharp.length);
        assertEquals(3, smoked.length);
        assertEquals(3, dock.length);
        assertTrue("Frosted-over-sharp panel must be richer than blurred-backdrop Home panel",
                ((frostedOverSharp[0] >>> 24) & 0xFF) > ((overHome[0] >>> 24) & 0xFF));
        assertTrue("Smoked panel over external apps must remain denser than frosted-over-sharp panel",
                ((smoked[0] >>> 24) & 0xFF) > ((frostedOverSharp[0] >>> 24) & 0xFF));
        assertTrue("Dock glass must remain more translucent than modal panels",
                ((dock[1] >>> 24) & 0xFF) < ((overHome[1] >>> 24) & 0xFF));
    }

    @Test
    public void adaptiveFolderCellBoundsCenterCleanlyForEveryCount() {
        final int w = 360, h = 202;
        for (int n = 1; n <= 6; n++) {
            float[][] cells = AppAdapter.folderCellBounds(n, w, h);
            assertEquals(n, cells.length);
            for (float[] c : cells) {
                assertTrue("Left in bounds for n=" + n, c[0] > 0f && c[0] + c[2] < w);
                assertTrue("Top in bounds for n=" + n, c[1] > 0f && c[1] + c[3] < h);
            }
        }
        // 2-app folder (e.g. KICK + Twitch) must be vertically centered side-by-side with larger previews.
        float[][] two = AppAdapter.folderCellBounds(2, w, h);
        assertEquals("Two apps share the exact same vertical center", two[0][1], two[1][1], 0.01f);
        float centerY = two[0][1] + two[0][3] / 2f;
        assertEquals("Two apps are vertically centered in the folder", h / 2f, centerY, 1.0f);
        float leftMargin = two[0][0];
        float rightMargin = w - (two[1][0] + two[1][2]);
        assertEquals("Two apps are horizontally symmetric", leftMargin, rightMargin, 1.0f);
        assertTrue("Two-app tiles are substantially larger than 3x2 mini-cells", two[0][2] >= 135f);
    }

    @Test
    public void liquidGlass2ShaderContainsRippleUniformsAndPremulSafety() {
        String agsl = ExpressiveGlass.LIQUID_GLASS_PANEL_AGSL;
        assertTrue("Shader declares uWobble", agsl.contains("uniform float uWobble;"));
        assertTrue("Shader declares uPhase", agsl.contains("uniform float uPhase;"));
        assertTrue("Shader declares uSurfaceLight", agsl.contains("uniform float uSurfaceLight;"));
        assertTrue("Shader declares uInteriorDim", agsl.contains("uniform float uInteriorDim;"));
        assertTrue("Shader includes non-linear vibrancy", agsl.contains("applyVibrancyAndAdapt"));
        assertTrue("Shader declares uCrystalSurface uniform for full-surface Liquid Clear", agsl.contains("uCrystalSurface"));
        assertTrue("Shader defines Cutefish 4-tap RGSS crystal sampler", agsl.contains("sampleCrystalSharp"));
        assertTrue("Shader clamps premul RGB <= outA", agsl.contains("half3(outA))"));
    }

    @Test
    public void glassMaterialStylesResolveAndProduceDistinctSurfacePalettes() {
        assertEquals(ExpressiveGlass.STYLE_TONAL, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_TONAL));
        assertEquals(ExpressiveGlass.STYLE_OBSIDIAN, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_OBSIDIAN));
        assertEquals(ExpressiveGlass.STYLE_FROST, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_FROST));
        assertEquals(ExpressiveGlass.STYLE_CLEAR, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_CLEAR));
        assertEquals(ExpressiveGlass.STYLE_LIQUID_CLEAR, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_LIQUID));
        assertEquals(ExpressiveGlass.STYLE_CHROMATIC, ExpressiveGlass.styleFromKey(FeaturePrefs.GLASS_CHROMATIC));
        assertEquals(ExpressiveGlass.STYLE_TONAL, ExpressiveGlass.styleFromKey("unknown"));
        assertEquals(ExpressiveGlass.STYLE_FROST, ExpressiveGlass.resolveAutoStyle(true));
        assertEquals(ExpressiveGlass.STYLE_TONAL, ExpressiveGlass.resolveAutoStyle(false));
        assertTrue(ExpressiveGlass.isLightGlass(ExpressiveGlass.STYLE_FROST));
        assertTrue(!ExpressiveGlass.isLightGlass(ExpressiveGlass.STYLE_OBSIDIAN));
        assertTrue(ExpressiveGlass.isLiquidClear(ExpressiveGlass.STYLE_LIQUID_CLEAR));
        assertTrue(!ExpressiveGlass.isLiquidClear(ExpressiveGlass.STYLE_CLEAR));
        assertTrue("Obsidian interior dim must be darkest",
                ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_OBSIDIAN)
                        < ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_TONAL));
        assertTrue("Frost interior dim must be brightest",
                ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_FROST)
                        > ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_TONAL));
        assertTrue("Liquid Clear interior dim must be clearer than Clear Crystal",
                ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_LIQUID_CLEAR)
                        > ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_CLEAR));

        int warmSeed = 0xD97228;
        // Obsidian: true OLED near-black RGB and strong alpha
        int[] obsBlur = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_OBSIDIAN, warmSeed, false, false);
        int[] obsSharp = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_OBSIDIAN, warmSeed, false, true);
        int[] obsSmoked = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_OBSIDIAN, warmSeed, true, false);
        assertTrue("Obsidian panel must stay near-black", ((obsBlur[1] >> 16) & 0xFF) <= 12 && (obsBlur[1] & 0xFF) <= 12);
        assertTrue("Obsidian smoked >= sharp >= blurred",
                ((obsSmoked[0] >>> 24) & 0xFF) > ((obsSharp[0] >>> 24) & 0xFF)
                        && ((obsSharp[0] >>> 24) & 0xFF) > ((obsBlur[0] >>> 24) & 0xFF));

        // Frost White: luminous pearl light glass
        int[] frost = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_FROST, warmSeed, false, false);
        int[] frostDock = ExpressiveGlass.dockGlassColors(ExpressiveGlass.STYLE_FROST, warmSeed);
        assertTrue("Frost panel must be luminous light pearl", ((frost[0] >> 16) & 0xFF) >= 225 && (frost[0] & 0xFF) >= 210);
        assertTrue("Frost dock must be luminous light pearl", ((frostDock[0] >> 16) & 0xFF) >= 220);

        // Clear Crystal: ultra-airy over Home, safe smoked boost over external apps
        int[] clearHome = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_CLEAR, warmSeed, false, false);
        int[] clearSmoked = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_CLEAR, warmSeed, true, false);
        assertTrue("Clear over Home must be ultra-airy", ((clearHome[0] >>> 24) & 0xFF) <= 0x40);
        assertTrue("Clear smoked must protect legibility over external apps", ((clearSmoked[0] >>> 24) & 0xFF) >= 0x80);

        // Chromatic vs Tonal: Chromatic panels & inner cards carry distinctly richer wallpaper color
        int[] tonalInner = ExpressiveGlass.innerSurfaceColors(ExpressiveGlass.STYLE_TONAL, warmSeed, false);
        int[] chromInner = ExpressiveGlass.innerSurfaceColors(ExpressiveGlass.STYLE_CHROMATIC, warmSeed, false);
        int tr = (tonalInner[0] >> 16) & 0xFF, tb = tonalInner[0] & 0xFF;
        int cr = (chromInner[0] >> 16) & 0xFF, cb = chromInner[0] & 0xFF;
        assertTrue("Tonal inner cards must adapt to warm wallpaper hue instead of flat gray", tr > tb);
        assertTrue("Chromatic inner cards must be richer than tonal", (cr - cb) > (tr - tb));

        // Liquid Clear: even airier full-surface crystal glass over Home with safe smoked fallback over external apps
        int[] liquidHome = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_LIQUID_CLEAR, warmSeed, false, false);
        int[] liquidSharp = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_LIQUID_CLEAR, warmSeed, false, true);
        int[] liquidSmoked = ExpressiveGlass.panelGlassColors(ExpressiveGlass.STYLE_LIQUID_CLEAR, warmSeed, true, false);
        assertTrue("Liquid Clear over Home must be ultra-clear (< Clear Crystal)",
                ((liquidHome[0] >>> 24) & 0xFF) < ((clearHome[0] >>> 24) & 0xFF));
        assertTrue("Liquid Clear sharp >= blurred and smoked >= sharp",
                ((liquidSharp[0] >>> 24) & 0xFF) > ((liquidHome[0] >>> 24) & 0xFF)
                        && ((liquidSmoked[0] >>> 24) & 0xFF) > ((liquidSharp[0] >>> 24) & 0xFF));

        // All 6 concrete styles: focused inner surface has stronger alpha than rest; Frost uses dark slate tint
        for (int s = ExpressiveGlass.STYLE_TONAL; s <= ExpressiveGlass.STYLE_LIQUID_CLEAR; s++) {
            int[] r = ExpressiveGlass.innerSurfaceColors(s, warmSeed, false);
            int[] f = ExpressiveGlass.innerSurfaceColors(s, warmSeed, true);
            assertTrue("Focused inner fill alpha > rest for style " + s,
                    ((f[0] >>> 24) & 0xFF) > ((r[0] >>> 24) & 0xFF));
            assertEquals(3, ExpressiveGlass.dockGlassColors(s, warmSeed).length);
            assertEquals(3, ExpressiveGlass.folderPocketColors(s, warmSeed).length);
            // Dock opacity (0%..100%) scales Liquid Glass tint monotonically across every style.
            int a0 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 0)[1] >>> 24) & 0xFF;
            int a15 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 15)[1] >>> 24) & 0xFF;
            int a30 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 30)[1] >>> 24) & 0xFF;
            int a50 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 50)[1] >>> 24) & 0xFF;
            int a70 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 70)[1] >>> 24) & 0xFF;
            int a100 = (ExpressiveGlass.dockGlassColors(s, warmSeed, 100)[1] >>> 24) & 0xFF;
            assertEquals("0% dock opacity yields pure zero-tint glass for style " + s, 0, a0);
            assertTrue("Dock tint alpha must grow monotonically 0<15<30<50<70<100 for style " + s,
                    a0 < a15 && a15 < a30 && a30 < a50 && a50 < a70 && a70 < a100);
        }
        assertEquals("0% dock backdrop alpha reaches 0", 0, ExpressiveGlass.dockBackdropAlpha(0));
        assertTrue("Dock blurred backdrop alpha grows monotonically 0<15<30<50<70<100",
                ExpressiveGlass.dockBackdropAlpha(0) < ExpressiveGlass.dockBackdropAlpha(15)
                        && ExpressiveGlass.dockBackdropAlpha(15) < ExpressiveGlass.dockBackdropAlpha(30)
                        && ExpressiveGlass.dockBackdropAlpha(30) < ExpressiveGlass.dockBackdropAlpha(50)
                        && ExpressiveGlass.dockBackdropAlpha(50) < ExpressiveGlass.dockBackdropAlpha(70)
                        && ExpressiveGlass.dockBackdropAlpha(70) < ExpressiveGlass.dockBackdropAlpha(100));
        int[] frostInner = ExpressiveGlass.innerSurfaceColors(ExpressiveGlass.STYLE_FROST, warmSeed, false);
        assertTrue("Frost inner card must use dark ink tint (not invisible white-on-white)",
                ((frostInner[0] >> 16) & 0xFF) < 90 && ((frostInner[0] >> 8) & 0xFF) < 90);
    }

    @Test
    public void adaptColorForLightProducesHighContrastDarkInkAndJewelAccents() {
        // Pure white -> deep graphite #0F172A, idempotent on re-application
        int primary = ExpressiveGlass.adaptColorForLight(0xFFFFFFFF);
        assertEquals(0xFF0F172A, primary);
        assertEquals(primary, ExpressiveGlass.adaptColorForLight(primary));

        // Muted white -> readable dark slate with lifted alpha
        int secondary = ExpressiveGlass.adaptColorForLight(0xA6FFFFFF);
        assertEquals(0x1E293B, secondary & 0x00FFFFFF);
        assertTrue("Secondary alpha lifted for light glass readability", ((secondary >>> 24) & 0xFF) >= 190);

        // Bright pastel accents (sky, emerald, amber, coral) -> crisp deep jewel tones
        int[] pastels = {0xFF93C5FD, 0xFF4ADE80, 0xFFFBBF24, 0xFFF87171};
        for (int p : pastels) {
            int adapted = ExpressiveGlass.adaptColorForLight(p);
            int r = (adapted >> 16) & 0xFF, g = (adapted >> 8) & 0xFF, b = adapted & 0xFF;
            float luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f;
            assertTrue("Adapted jewel accent must be dark enough on Frost White (luma=" + luma + ")", luma < 0.52f);
        }

        // Light focus ring accent is deep jewel / slate (never bright white)
        int lightFocusNeutral = ExpressiveGlass.refineLightFocusAccent(0);
        assertEquals(0x1E293B, lightFocusNeutral);
        int lightFocusGreen = ExpressiveGlass.refineLightFocusAccent(0xFF53FC18);
        float[] hsv = new float[3];
        ExpressiveGlass.rgbToHsv((lightFocusGreen >> 16) & 0xFF, (lightFocusGreen >> 8) & 0xFF, lightFocusGreen & 0xFF, hsv);
        assertTrue("Light focus accent preserves green hue", hsv[0] >= 80f && hsv[0] <= 155f);
        assertTrue("Light focus accent stays deep for Frost contrast", hsv[2] <= 0.50f);
    }

    @Test
    public void computeScreenOriginNeverDoubleCountsFloatingWindowOffset() {
        float[] out = new float[2];
        // Case 1: Android 14 floating Dialog where ViewRootImpl.transformMatrixToGlobal ALREADY adds winOff (482, 186)
        // and panel sits at local (48, 48) inside the Dialog window -> hostTrans = (530, 234), rootTrans = (482, 186).
        ExpressiveGlass.computeScreenOrigin(530f, 234f, 482f, 186f, 482, 186, out);
        assertEquals("Must not double-count winOffX", 530f, out[0], 0.01f);
        assertEquals("Must not double-count winOffY", 234f, out[1], 0.01f);

        // Case 2: Frame 0 before WindowManager reports window offset -> rootTrans = (0, 0), hostTrans = (48, 48),
        // gravity fallback winOff = (482, 186).
        ExpressiveGlass.computeScreenOrigin(48f, 48f, 0f, 0f, 482, 186, out);
        assertEquals("Frame 0 gravity fallback matches resting origin X", 530f, out[0], 0.01f);
        assertEquals("Frame 0 gravity fallback matches resting origin Y", 234f, out[1], 0.01f);
    }

    @Test
    public void premulRgbaBoxBlurPreservesCleanWhiteWithoutDarkFringe() {
        int w = 16, h = 16;
        int[] px = new int[w * h];
        int[] tmp = new int[w * h];
        // Pure white opaque square in the center over transparent (0x00000000) background
        for (int y = 5; y < 11; y++) {
            for (int x = 5; x < 11; x++) {
                px[y * w + x] = 0xFFFFFFFF;
            }
        }
        ExpressiveGlass.blurPremulRgba(px, tmp, w, h, 2, 255);
        // Semi-transparent blurred edge pixel next to the white square must remain pure white RGB (~255), NOT gray!
        int edge = px[4 * w + 8];
        int a = (edge >>> 24) & 0xFF;
        int r = (edge >> 16) & 0xFF;
        int g = (edge >> 8) & 0xFF;
        int b = edge & 0xFF;
        assertTrue("Blurred edge must have partial alpha: " + a, a > 10 && a < 245);
        assertTrue("Premul blur must keep edge RGB bright white (no dark halo): R=" + r + " G=" + g + " B=" + b,
                r >= 245 && g >= 245 && b >= 245);
    }

    @Test
    public void dockAmbientGlowModesCycleAndControlAmbientAndHeroArtIndependently() {
        assertEquals(FeaturePrefs.DOCK_GLOW_FULL, FeaturePrefs.normalizeDockAmbientGlowMode(null));
        assertEquals(FeaturePrefs.DOCK_GLOW_FULL, FeaturePrefs.normalizeDockAmbientGlowMode("unknown"));
        assertEquals(FeaturePrefs.DOCK_GLOW_SOFT, FeaturePrefs.normalizeDockAmbientGlowMode("GLOW"));
        assertEquals(FeaturePrefs.DOCK_GLOW_OFF, FeaturePrefs.normalizeDockAmbientGlowMode("off"));

        // Full -> Glow only -> Off -> Full
        assertEquals(FeaturePrefs.DOCK_GLOW_SOFT, FeaturePrefs.nextDockAmbientGlowMode(FeaturePrefs.DOCK_GLOW_FULL));
        assertEquals(FeaturePrefs.DOCK_GLOW_OFF, FeaturePrefs.nextDockAmbientGlowMode(FeaturePrefs.DOCK_GLOW_SOFT));
        assertEquals(FeaturePrefs.DOCK_GLOW_FULL, FeaturePrefs.nextDockAmbientGlowMode(FeaturePrefs.DOCK_GLOW_OFF));

        // Full enables both ambient glow and heroArt blurred wash
        assertTrue(FeaturePrefs.isAmbientGlowEnabled(FeaturePrefs.DOCK_GLOW_FULL));
        assertTrue(FeaturePrefs.isHeroArtGlowEnabled(FeaturePrefs.DOCK_GLOW_FULL));

        // Glow only enables ambient glow while disabling heroArt wash (e.g. folder artwork bleed)
        assertTrue(FeaturePrefs.isAmbientGlowEnabled(FeaturePrefs.DOCK_GLOW_SOFT));
        assertTrue(!FeaturePrefs.isHeroArtGlowEnabled(FeaturePrefs.DOCK_GLOW_SOFT));

        // Off disables both layers completely
        assertTrue(!FeaturePrefs.isAmbientGlowEnabled(FeaturePrefs.DOCK_GLOW_OFF));
        assertTrue(!FeaturePrefs.isHeroArtGlowEnabled(FeaturePrefs.DOCK_GLOW_OFF));
    }

    @Test
    public void liquidClearShadowSpecsAndSafeInsetsPreventEdgeClipping() {
        float d = 2.0f;
        float headingR = ExpressiveGlass.liquidClearShadowRadiusPx(d, true);
        float headingDy = ExpressiveGlass.liquidClearShadowDyPx(d, true);
        int headingColor = ExpressiveGlass.liquidClearShadowColor(true);
        assertEquals("Heading shadow must be pure black RGB", 0, headingColor & 0x00FFFFFF);
        assertTrue("Heading shadow alpha visible without muddiness", ((headingColor >>> 24) & 0xFF) >= 0x80);

        float bodyR = ExpressiveGlass.liquidClearShadowRadiusPx(d, false);
        float bodyDy = ExpressiveGlass.liquidClearShadowDyPx(d, false);
        int bodyColor = ExpressiveGlass.liquidClearShadowColor(false);
        assertEquals("Body shadow must be pure black RGB", 0, bodyColor & 0x00FFFFFF);
        assertTrue("Heading shadow radius exceeds body radius", headingR > bodyR);

        // Zero-padded modal title at 2x TV density gets >= 16px H and symmetric >= 18px top/bottom (> 3.5 * sigma)
        int[] titleAdd = ExpressiveGlass.computeShadowSafeInsets(12, 0, 12, 0, d, headingR, headingDy, true);
        float sigma = headingR * ExpressiveGlass.SKIA_SIGMA_FACTOR + 0.5f;
        assertTrue("Left pad + added covers > 3.5*sigma", 12 + titleAdd[0] >= Math.ceil(3.5f * sigma));
        assertTrue("Top pad + added covers >= 9dp", titleAdd[1] >= Math.round(9f * d));
        assertTrue("Right pad + added covers > 3.5*sigma", 12 + titleAdd[2] >= Math.ceil(3.5f * sigma));
        assertTrue("Bottom pad + added covers >= 9dp", titleAdd[3] >= Math.round(9f * d));
        assertEquals("Top and bottom insets stay symmetric so centered fixed-height titles never shift", titleAdd[1], titleAdd[3]);

        // Generously padded view needs zero extra padding
        int[] noAdd = ExpressiveGlass.computeShadowSafeInsets(24, 24, 24, 24, d, headingR, headingDy, true);
        assertEquals(0, noAdd[0]);
        assertEquals(0, noAdd[1]);
        assertEquals(0, noAdd[2]);
        assertEquals(0, noAdd[3]);

        // Body text safe insets are tighter than heading insets
        int[] bodyAdd = ExpressiveGlass.computeShadowSafeInsets(0, 0, 0, 0, d, bodyR, bodyDy, false);
        assertTrue("Body safe insets positive for zero-padded TextView", bodyAdd[0] > 0 && bodyAdd[1] > 0 && bodyAdd[3] > 0);
        assertTrue("Body horizontal inset stays compact", bodyAdd[0] < (12 + titleAdd[0]));
    }

    @Test
    public void aerialChoiceAndLiveMotionRefractionGatingRules() {
        assertTrue(AerialCatalog.isChoiceAerial("aerial"));
        assertTrue(!AerialCatalog.isChoiceAerial("picsum"));
        assertTrue(!AerialCatalog.isChoiceAerial("none"));
        assertTrue(!AerialCatalog.isChoiceAerial(null));

        // Disabled feature or disabled Liquid Optics -> always false
        assertTrue(!ExpressiveGlass.shouldUseLiveMotionRefraction(false, true, false, true, true));
        assertTrue(!ExpressiveGlass.shouldUseLiveMotionRefraction(true, false, false, true, true));

        // Compact panels (context menus, dropdowns, mini-player, QuickBars) -> true 1:1 60 Hz live refraction
        assertTrue(ExpressiveGlass.shouldUseLiveMotionRefraction(true, true, true, true, false));
        assertTrue(ExpressiveGlass.shouldUseLiveMotionRefraction(true, true, false, true, false));

        // Large modals -> always keep locked 60 FPS GPU LAYER_TYPE_HARDWARE (never sawtooth over crisp text)
        assertTrue(!ExpressiveGlass.shouldUseLiveMotionRefraction(true, true, false, false, false));
        assertTrue(!ExpressiveGlass.shouldUseLiveMotionRefraction(true, true, true, false, true));
        assertTrue(!ExpressiveGlass.shouldUseLiveMotionRefraction(true, true, true, false, false));
    }

    @Test
    public void sharpCornersOverridesAllEffectiveRadiiCleanly() {
        boolean prev = ExpressiveGlass.isSharpCornersEnabled();
        try {
            ExpressiveGlass.setSharpCornersEnabled(false);
            assertEquals(24f, ExpressiveGlass.effectiveRadiusPx(24f), 0.001f);
            assertEquals(18f, ExpressiveGlass.effectiveRadiusDp(18f), 0.001f);
            assertEquals(0f, ExpressiveGlass.effectiveRadiusPx(-5f), 0.001f);

            ExpressiveGlass.setSharpCornersEnabled(true);
            assertEquals(0f, ExpressiveGlass.effectiveRadiusPx(24f), 0.001f);
            assertEquals(0f, ExpressiveGlass.effectiveRadiusDp(18f), 0.001f);
            assertEquals(0f, ExpressiveGlass.effectiveRadiusPx(100f), 0.001f);
        } finally {
            ExpressiveGlass.setSharpCornersEnabled(prev);
        }
    }

    @Test
    public void refractionQualityTiersAndHzSlidersClampAndComputeExactIntervals() {
        int prevTier = ExpressiveGlass.refractResolutionTier();
        int prevHome = ExpressiveGlass.refractHomeHz();
        int prevModal = ExpressiveGlass.refractModalHz();
        int prevBasic = ExpressiveGlass.refractBasicHz();
        boolean prevLive = ExpressiveGlass.isLiveMotionRefractionEnabled();
        try {
            assertEquals(0, ExpressiveGlass.clampRefractResolutionTier(-4));
            assertEquals(ExpressiveGlass.REFRACT_RES_TIER_NATIVE, ExpressiveGlass.clampRefractResolutionTier(99));
            assertEquals(240, ExpressiveGlass.aerialSampleWidthForTier(0));
            assertEquals(135, ExpressiveGlass.aerialSampleHeightForTier(0));
            assertEquals(320, ExpressiveGlass.aerialSampleWidthForTier(1));
            assertEquals(180, ExpressiveGlass.aerialSampleHeightForTier(1));
            assertEquals(480, ExpressiveGlass.aerialSampleWidthForTier(2));
            assertEquals(270, ExpressiveGlass.aerialSampleHeightForTier(2));
            assertEquals(640, ExpressiveGlass.aerialSampleWidthForTier(3));
            assertEquals(360, ExpressiveGlass.aerialSampleHeightForTier(3));
            assertEquals(960, ExpressiveGlass.aerialSampleWidthForTier(4));
            assertEquals(540, ExpressiveGlass.aerialSampleHeightForTier(4));
            assertEquals(1280, ExpressiveGlass.aerialSampleWidthForTier(5));
            assertEquals(720, ExpressiveGlass.aerialSampleHeightForTier(5));
            // Native tier resolves display dimensions capped proportionally at 1920x1080
            assertEquals(1920, ExpressiveGlass.aerialSampleWidthForTier(6, 1920, 1080));
            assertEquals(1080, ExpressiveGlass.aerialSampleHeightForTier(6, 1920, 1080));
            assertEquals(1920, ExpressiveGlass.aerialSampleWidthForTier(6, 3840, 2160));
            assertEquals(1080, ExpressiveGlass.aerialSampleHeightForTier(6, 3840, 2160));
            assertEquals(1280, ExpressiveGlass.aerialSampleWidthForTier(6, 1280, 720));
            assertEquals(720, ExpressiveGlass.aerialSampleHeightForTier(6, 1280, 720));
            // Decoupled blur plane stays capped at 480x270; add-on SHM plane caps at 960x540
            assertEquals(320, ExpressiveGlass.aerialBlurWidthForSample(320));
            assertEquals(480, ExpressiveGlass.aerialBlurWidthForSample(1920));
            assertEquals(270, ExpressiveGlass.aerialBlurHeightForSample(1080));
            assertEquals(640, ExpressiveGlass.shmWidthForSample(640));
            assertEquals(960, ExpressiveGlass.shmWidthForSample(1920));
            assertEquals(540, ExpressiveGlass.shmHeightForSample(1080));

            ExpressiveGlass.setRefractResolutionTier(2);
            assertEquals(480, ExpressiveGlass.aerialSampleWidth());
            assertEquals(270, ExpressiveGlass.aerialSampleHeight());
            assertTrue("Blur radius grows with resolution tier",
                    ExpressiveGlass.aerialBlurRadiusForTier(3) > ExpressiveGlass.aerialBlurRadiusForTier(0));

            assertEquals(15, ExpressiveGlass.clampToStep(14, ExpressiveGlass.REFRACT_HZ_HOME_STEPS));
            assertEquals(2, ExpressiveGlass.clampToStep(0, ExpressiveGlass.REFRACT_HZ_HOME_STEPS));
            assertEquals(60, ExpressiveGlass.clampToStep(60, ExpressiveGlass.REFRACT_HZ_HOME_STEPS));
            assertEquals(60, ExpressiveGlass.clampToStep(120, ExpressiveGlass.REFRACT_HZ_HOME_STEPS));
            assertEquals(60, ExpressiveGlass.clampToStep(60, ExpressiveGlass.REFRACT_HZ_MODALS_STEPS));
            assertEquals(60, ExpressiveGlass.clampToStep(60, ExpressiveGlass.REFRACT_HZ_BASIC_STEPS));
            assertEquals(4, ExpressiveGlass.stepIndex(15, ExpressiveGlass.REFRACT_HZ_HOME_STEPS));
            assertEquals(0L, ExpressiveGlass.hzToIntervalMs(60));
            assertEquals(33L, ExpressiveGlass.hzToIntervalMs(30));

            ExpressiveGlass.setLiveMotionRefractionEnabled(true);
            ExpressiveGlass.setRefractHomeHz(20);
            ExpressiveGlass.setRefractModalHz(5);
            ExpressiveGlass.setRefractBasicHz(8);
            assertEquals(50L, ExpressiveGlass.aerialSampleIntervalMs(false));
            assertEquals(200L, ExpressiveGlass.aerialSampleIntervalMs(true));
            assertEquals(125L, ExpressiveGlass.aerialBasicSampleIntervalMs(false));
            assertEquals(250L, ExpressiveGlass.aerialBasicSampleIntervalMs(true));

            ExpressiveGlass.setRefractHomeHz(60);
            ExpressiveGlass.setRefractModalHz(60);
            ExpressiveGlass.setRefractBasicHz(60);
            assertEquals(0L, ExpressiveGlass.aerialSampleIntervalMs(false));
            assertEquals(0L, ExpressiveGlass.aerialSampleIntervalMs(true));
            assertEquals(0L, ExpressiveGlass.aerialBasicSampleIntervalMs(false));
            assertEquals(33L, ExpressiveGlass.aerialBasicSampleIntervalMs(true));

            ExpressiveGlass.setLiveMotionRefractionEnabled(false);
            assertEquals(330L, ExpressiveGlass.aerialSampleIntervalMs(false));
            assertEquals(500L, ExpressiveGlass.aerialSampleIntervalMs(true));
        } finally {
            ExpressiveGlass.setRefractResolutionTier(prevTier);
            ExpressiveGlass.setRefractHomeHz(prevHome);
            ExpressiveGlass.setRefractModalHz(prevModal);
            ExpressiveGlass.setRefractBasicHz(prevBasic);
            ExpressiveGlass.setLiveMotionRefractionEnabled(prevLive);
        }
    }

    @Test
    public void downsampleArgbPreservesCornerAndCenterPixels() {
        int sw = 8, sh = 4;
        int[] src = new int[sw * sh];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                boolean right = x >= sw / 2;
                boolean bottom = y >= sh / 2;
                src[y * sw + x] = !right && !bottom ? 0xFFFF0000
                        : right && !bottom ? 0xFF00FF00
                        : !right ? 0xFF0000FF : 0xFFFFFFFF;
            }
        }
        int[] dst = new int[2 * 2];
        ExpressiveGlass.downsampleArgb(src, sw, sh, dst, 2, 2);
        assertEquals(0xFFFF0000, dst[0]);
        assertEquals(0xFF00FF00, dst[1]);
        assertEquals(0xFF0000FF, dst[2]);
        assertEquals(0xFFFFFFFF, dst[3]);
    }

    @Test
    public void unifiedGlassOpacityAndCleanShaderHaveNoDiagonalGlare() {
        String agsl = ExpressiveGlass.LIQUID_GLASS_PANEL_AGSL;
        assertTrue("Shader must NOT contain top-left diagonal corner glare",
                !agsl.contains("float diag") && !agsl.contains("float sheen"));

        int warmSeed = 0xD97228;
        for (int s = ExpressiveGlass.STYLE_TONAL; s <= ExpressiveGlass.STYLE_LIQUID_CLEAR; s++) {
            int[] f0 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 0, true);
            int[] f15 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 15, true);
            int[] f30 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 30, true);
            int[] f100 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 100, true);
            assertEquals("0% frosted panel tint alpha is zero for style " + s, 0, (f0[1] >>> 24) & 0xFF);
            assertTrue("Frosted panel alpha grows 0 -> 15% -> 30% -> 100% for style " + s,
                    ((f0[1] >>> 24) & 0xFF) < ((f15[1] >>> 24) & 0xFF)
                            && ((f15[1] >>> 24) & 0xFF) < ((f30[1] >>> 24) & 0xFF)
                            && ((f30[1] >>> 24) & 0xFF) < ((f100[1] >>> 24) & 0xFF));
            int[] c0 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 0, false);
            int[] c30 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 30, false);
            int[] c100 = ExpressiveGlass.panelGlassColorsForOpacity(s, warmSeed, false, false, 100, false);
            assertEquals("0% clean-fill panel tint alpha is zero for style " + s, 0, (c0[1] >>> 24) & 0xFF);
            assertTrue("Clean-fill panel alpha grows 0 -> 30% -> 100% for style " + s,
                    ((c0[1] >>> 24) & 0xFF) < ((c30[1] >>> 24) & 0xFF)
                            && ((c30[1] >>> 24) & 0xFF) < ((c100[1] >>> 24) & 0xFF));
        }
        assertEquals("0% Obsidian relaxes interiorDim to neutral 1.0",
                1.0f, ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_OBSIDIAN, 0), 0.001f);
        assertEquals("30% Obsidian preserves full interiorDim 0.42",
                0.42f, ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_OBSIDIAN, 30), 0.001f);
        assertEquals("0% Frost relaxes white lift scale to 0.0",
                0.0f, ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_FROST, 0), 0.001f);
        assertEquals("30% Frost preserves full white lift scale 1.0",
                1.0f, ExpressiveGlass.interiorDimForStyle(ExpressiveGlass.STYLE_FROST, 30), 0.001f);
    }

    @Test
    public void compositeUiOverVideoBlendsTransparentOpaqueAndSemiTransparentPixels() {
        int[] video = {0xFF204060, 0xFF102030, 0xFF000000, 0xFF646464};
        int[] ui = {0x00FF0000, 0xFFFF8800, 0x80FFFFFF, 0x40FF0000};
        int[] dst = new int[4];

        ExpressiveGlass.compositeUiOverVideo(video, ui, dst, 4);

        // Transparent sky pixel passes live video untouched with opaque alpha
        assertEquals(0xFF204060, dst[0]);
        // Fully opaque icon pixel replaces video cleanly
        assertEquals(0xFFFF8800, dst[1]);
        // 50% white over black produces ~128 gray with opaque alpha
        int r2 = (dst[2] >> 16) & 0xFF;
        assertEquals(0xFF, (dst[2] >>> 24) & 0xFF);
        assertTrue("50% white over black near 128, got " + r2, r2 >= 126 && r2 <= 130);
        // 25% red over gray(100) lifts red channel while slightly dimming green/blue
        int r3 = (dst[3] >> 16) & 0xFF;
        int g3 = (dst[3] >> 8) & 0xFF;
        assertTrue("25% red overlay raises red above green: r=" + r3 + " g=" + g3, r3 > 130 && g3 < 80);
    }

    @Test
    public void modalMotionGateAndSharedMemoryLayoutAreExactAndNonOverlapping() {
        // Motion pause active only when depth > 0 and before safety deadline
        assertTrue(!ExpressiveGlass.isModalMotionActiveAt(0, 1000L, 1400L));
        assertTrue(ExpressiveGlass.isModalMotionActiveAt(1, 1000L, 1400L));
        assertTrue(ExpressiveGlass.isModalMotionActiveAt(2, 1400L, 1400L));
        assertTrue(!ExpressiveGlass.isModalMotionActiveAt(1, 1401L, 1400L));

        // SharedMemory double-buffered sharp+blur layout for 360x202
        int w = 360, h = 202;
        int plane = w * h * 4;
        int total = ExpressiveGlass.shmTotalBytes(w, h);
        assertEquals(ExpressiveGlass.SHM_HEADER_BYTES + 4 * plane, total);
        assertEquals(0, ExpressiveGlass.shmTotalBytes(0, h));

        int s0Sharp = ExpressiveGlass.shmPlaneOffset(w, h, 0, false);
        int s0Blur = ExpressiveGlass.shmPlaneOffset(w, h, 0, true);
        int s1Sharp = ExpressiveGlass.shmPlaneOffset(w, h, 1, false);
        int s1Blur = ExpressiveGlass.shmPlaneOffset(w, h, 1, true);
        assertEquals(ExpressiveGlass.SHM_HEADER_BYTES, s0Sharp);
        assertEquals(s0Sharp + plane, s0Blur);
        assertEquals(s0Blur + plane, s1Sharp);
        assertEquals(s1Sharp + plane, s1Blur);
        assertEquals(total, s1Blur + plane);
    }

    @Test
    public void liquidGlass2OpaqueLensShaderEliminatesGhostingAndFusesTint() {
        String agsl = ExpressiveGlass.LIQUID_GLASS_PANEL_AGSL;
        assertTrue("Shader declares vertical gradient uTintTop", agsl.contains("uniform float4 uTintTop;"));
        assertTrue("Shader declares vertical gradient uTintBot", agsl.contains("uniform float4 uTintBot;"));
        assertTrue("Shader declares uFrostedInterior uniform", agsl.contains("uniform float uFrostedInterior;"));
        assertTrue("Shader uses opaque lens replacement replaceW over curved zone to prevent uncurved bleed",
                agsl.contains("float replaceW = 1.0 - smoothstep(0.78, 1.0, t);"));
        assertTrue("Shader converges lens refraction tLens to 0 before replaceW feathers out",
                agsl.contains("float tLens = clamp(t / 0.78, 0.0, 1.0);"));
        assertTrue("Shader uses continuous lens-curve bevel thinning prismW without picture-frame step",
                agsl.contains("float prismW =") && agsl.contains("float thinFactor =") && agsl.contains("half effTintA ="));
        assertTrue("Shader does not artificially darken bright sky in bezel via hlTone",
                !agsl.contains("hlTone"));
        assertTrue("Shader avoids descending smoothstep edges (undefined on Mali-G310)",
                !agsl.contains("smoothstep(1.0, 0.0"));
        assertTrue("Shader clamps premul RGB <= outA", agsl.contains("half3(outA))"));
    }

    @Test
    public void effectiveModalMotionHzRespectsOpticsAndLiveRefractionModes() {
        boolean prevOptics = ExpressiveGlass.isHomeLiquidOpticsEnabled();
        boolean prevLive = ExpressiveGlass.isLiveMotionRefractionEnabled();
        int prevModal = ExpressiveGlass.refractModalHz();
        int prevBasic = ExpressiveGlass.refractBasicHz();
        try {
            ExpressiveGlass.setRefractModalHz(30);
            ExpressiveGlass.setRefractBasicHz(12);

            ExpressiveGlass.setHomeLiquidOpticsEnabled(true);
            ExpressiveGlass.setLiveMotionRefractionEnabled(true);
            assertEquals(30, ExpressiveGlass.effectiveModalMotionHz());

            ExpressiveGlass.setLiveMotionRefractionEnabled(false);
            assertEquals(2, ExpressiveGlass.effectiveModalMotionHz());

            ExpressiveGlass.setHomeLiquidOpticsEnabled(false);
            ExpressiveGlass.setLiveMotionRefractionEnabled(true);
            assertEquals(6, ExpressiveGlass.effectiveModalMotionHz());
        } finally {
            ExpressiveGlass.setHomeLiquidOpticsEnabled(prevOptics);
            ExpressiveGlass.setLiveMotionRefractionEnabled(prevLive);
            ExpressiveGlass.setRefractModalHz(prevModal);
            ExpressiveGlass.setRefractBasicHz(prevBasic);
        }
    }

    @Test
    public void panelInteriorSharpAlphaPreservesCrystalClarityAndNestedReadability() {
        int lc0 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_LIQUID_CLEAR, 0, false);
        int lc30 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_LIQUID_CLEAR, 30, false);
        int lc100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_LIQUID_CLEAR, 100, false);
        int lcNested100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_LIQUID_CLEAR, 100, true);
        int clear100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_CLEAR, 100, false);
        int tonal100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_TONAL, 100, false);
        int frost100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_FROST, 100, false);
        int obsidian100 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_OBSIDIAN, 100, false);

        int lc70 = ExpressiveGlass.panelInteriorSharpAlpha(ExpressiveGlass.STYLE_LIQUID_CLEAR, 70, false);
        assertEquals("0% Liquid Clear reaches 100% crystal sharp interior", 255, lc0);
        assertTrue("Liquid Clear sweeps smoothly from 0% (255) -> 30% (>=210) -> 70% -> 100% (>=45)",
                lc0 > lc30 && lc30 >= 210 && lc70 > lc100 && lc100 >= 45);
        assertTrue("Nested Layer-3 / external app tones down sharp pass for crisp text readability",
                lcNested100 > 0 && lcNested100 < lc100);
        assertTrue("Clear adds gentler crystal clarity than Liquid Clear", clear100 > 0 && clear100 < lc100);
        int[] lcClean30 = ExpressiveGlass.panelGlassColorsForOpacity(
                ExpressiveGlass.STYLE_LIQUID_CLEAR, 0xD97228, false, true, 30, false);
        int[] lcClean100 = ExpressiveGlass.panelGlassColorsForOpacity(
                ExpressiveGlass.STYLE_LIQUID_CLEAR, 0xD97228, false, true, 100, false);
        assertTrue("Liquid Clear with frosted fill OFF responds cleanly to opacity slider (30% airy -> 100% legible)",
                ((lcClean30[0] >>> 24) & 0xFF) <= 0x38 && ((lcClean100[0] >>> 24) & 0xFF) >= 0x70);
        assertEquals("Tonal stays pure frosted", 0, tonal100);
        assertEquals("Frost stays pure frosted", 0, frost100);
        assertEquals("Obsidian stays pure frosted", 0, obsidian100);
    }

    @Test
    public void wantsCrispBackdropStaysTrueAcrossAllStylesAndBlurModes() {
        boolean prevBlur = ExpressiveGlass.isHomeBackdropBlurEnabled();
        int prevStyle = ExpressiveGlass.glassStyle();
        try {
            int[] styles = {
                    ExpressiveGlass.STYLE_TONAL,
                    ExpressiveGlass.STYLE_OBSIDIAN,
                    ExpressiveGlass.STYLE_FROST,
                    ExpressiveGlass.STYLE_CLEAR,
                    ExpressiveGlass.STYLE_CHROMATIC,
                    ExpressiveGlass.STYLE_LIQUID_CLEAR
            };
            for (boolean blur : new boolean[]{false, true}) {
                ExpressiveGlass.setHomeBackdropBlurEnabled(blur);
                for (int style : styles) {
                    ExpressiveGlass.setGlassStyle(style);
                    assertTrue("uSharp must stay crisp for Dock/Pills/Media Player optics across all styles",
                            ExpressiveGlass.wantsCrispBackdrop());
                }
            }
        } finally {
            ExpressiveGlass.setHomeBackdropBlurEnabled(prevBlur);
            ExpressiveGlass.setGlassStyle(prevStyle);
        }
    }

    @Test
    public void folderBannerRefreshDetectsStyleSeedAndSharpChanges() {
        assertTrue("Style change must refresh folder banners immediately",
                AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0xD97228, false,
                        ExpressiveGlass.STYLE_TONAL, 0xD97228, false,
                        true, 0L, 1500L));
        assertTrue("Sharp-corners toggle must refresh folder banners immediately",
                AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0xD97228, true,
                        ExpressiveGlass.STYLE_CHROMATIC, 0xD97228, false,
                        true, 0L, 1500L));
        assertTrue("Static wallpaper seed change refreshes immediately without throttle",
                AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0x228844, false,
                        ExpressiveGlass.STYLE_CHROMATIC, 0x2563EB, false,
                        false, 0L, 1500L));
        assertTrue("Live video seed drift inside throttle window waits",
                !AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0xD97228, false,
                        ExpressiveGlass.STYLE_CHROMATIC, 0x2563EB, false,
                        true, 400L, 1500L));
        assertTrue("Live video large seed drift after throttle window refreshes",
                AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0xD97228, false,
                        ExpressiveGlass.STYLE_CHROMATIC, 0x2563EB, false,
                        true, 1600L, 1500L));
        assertTrue("Tiny video seed jitter does not churn folder bitmaps",
                !AppAdapter.shouldRefreshFolderBanners(
                        ExpressiveGlass.STYLE_CHROMATIC, 0x2866EC, false,
                        ExpressiveGlass.STYLE_CHROMATIC, 0x2563EB, false,
                        true, 2000L, 1500L));
    }

    @Test
    public void focusRingStaysUnifiedLuminousAcrossAllGlassStyles() {
        assertTrue("Focus ring must stay unified luminous even on Frost White",
                !GlassView.resolveFocusRingLightSurface(true));
        assertTrue("Focus ring stays luminous on dark glass styles",
                !GlassView.resolveFocusRingLightSurface(false));
    }
}
