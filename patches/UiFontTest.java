package com.gathin.tvhome;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The UI font option (UiFont): name parsing, role mapping, SFNT validation, and bundled weight coverage. */
public class UiFontTest {

    @Test
    public void unknownOrMissingFontNamesFallBackToOutfit() {
        assertEquals(UiFont.OUTFIT, UiFont.choice(null));
        assertEquals(UiFont.OUTFIT, UiFont.choice(""));
        assertEquals(UiFont.OUTFIT, UiFont.choice("Outfit"));
        assertEquals(UiFont.OUTFIT, UiFont.choice("comic sans"));
        assertEquals(UiFont.INTER, UiFont.choice(" Inter "));
        assertEquals(UiFont.INTER, UiFont.choice("INTER"));
        assertEquals(UiFont.MANROPE, UiFont.choice(" Manrope "));
        assertEquals(UiFont.MANROPE, UiFont.choice("MANROPE"));
        assertEquals(UiFont.SYSTEM, UiFont.choice("system"));
        assertEquals(UiFont.CUSTOM, UiFont.choice(" Custom "));
        assertEquals("", UiFont.choiceOrEmpty(null));
        assertEquals("", UiFont.choiceOrEmpty(""));
        assertEquals("", UiFont.choiceOrEmpty("comic sans"));
        assertEquals(UiFont.OUTFIT, UiFont.choiceOrEmpty("outfit"));
        assertEquals(UiFont.INTER, UiFont.choiceOrEmpty("inter"));
        assertEquals(UiFont.CUSTOM, UiFont.choiceOrEmpty("custom"));
    }

    @Test
    public void systemFamilyAndWeightsKeepEachRolesWeight() {
        assertEquals("sans-serif-thin", UiFont.systemFamily("font_body"));
        assertEquals("sans-serif-thin", UiFont.systemFamily("font_extralight"));
        assertEquals("sans-serif-light", UiFont.systemFamily("font_light"));
        assertEquals("sans-serif", UiFont.systemFamily("font_regular"));
        assertEquals("sans-serif-medium", UiFont.systemFamily("font_medium"));
        assertEquals("sans-serif", UiFont.systemFamily(null));

        assertEquals(200, UiFont.weightForRole("font_body"));
        assertEquals(200, UiFont.weightForRole("font_extralight"));
        assertEquals(300, UiFont.weightForRole("font_light"));
        assertEquals(400, UiFont.weightForRole("font_regular"));
        assertEquals(500, UiFont.weightForRole("font_medium"));
        assertEquals(400, UiFont.weightForRole(null));
    }

    @Test
    public void outfitFontsMapToTheirRoles() {
        assertEquals("font_body", UiFont.roleOfOutfit("outfit"));
        assertEquals("font_extralight", UiFont.roleOfOutfit("outfit_extralight"));
        assertEquals("font_light", UiFont.roleOfOutfit("outfit_light"));
        assertEquals("font_regular", UiFont.roleOfOutfit("outfit_regular"));
        assertEquals("font_medium", UiFont.roleOfOutfit("outfit_medium"));
        assertNull(UiFont.roleOfOutfit("manrope_medium"));
        assertNull(UiFont.roleOfOutfit("inter_medium"));
        assertNull(UiFont.roleOfOutfit(null));
    }

    @Test
    public void fontMagicAndVariableAxisDetectionWork() {
        assertFalse(UiFont.isValidFontMagic(null));
        assertFalse(UiFont.isValidFontMagic(new byte[4]));
        // JPEG header must be rejected
        assertFalse(UiFont.isValidFontMagic(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 1, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}));

        // Synthetic static OpenType (OTTO) header with 1 table ("head")
        byte[] staticOtf = new byte[12 + 16];
        staticOtf[0] = 'O'; staticOtf[1] = 'T'; staticOtf[2] = 'T'; staticOtf[3] = 'O';
        staticOtf[4] = 0; staticOtf[5] = 1;
        staticOtf[12] = 'h'; staticOtf[13] = 'e'; staticOtf[14] = 'a'; staticOtf[15] = 'd';
        assertTrue(UiFont.isValidFontMagic(staticOtf));
        assertFalse(UiFont.hasVariableAxisTable(staticOtf));

        // Synthetic variable TrueType header with 2 tables ("head", "fvar")
        byte[] varTtf = new byte[12 + 32];
        varTtf[0] = 0x00; varTtf[1] = 0x01; varTtf[2] = 0x00; varTtf[3] = 0x00;
        varTtf[4] = 0; varTtf[5] = 2;
        varTtf[12] = 'h'; varTtf[13] = 'e'; varTtf[14] = 'a'; varTtf[15] = 'd';
        varTtf[28] = 'f'; varTtf[29] = 'v'; varTtf[30] = 'a'; varTtf[31] = 'r';
        assertTrue(UiFont.isValidFontMagic(varTtf));
        assertTrue(UiFont.hasVariableAxisTable(varTtf));
    }

    @Test
    public void sanitizeFontFilenameStripsPathsAndUnsafeChars() {
        assertEquals("SF-Pro.ttf", UiFont.sanitizeFontFilename("/storage/emulated/0/Download/SF-Pro.ttf"));
        assertEquals("My_Font 2.otf", UiFont.sanitizeFontFilename("C:\\Fonts\\My_Font 2.otf"));
        assertEquals(UiFont.CUSTOM_FONT_FILE, UiFont.sanitizeFontFilename("   "));
        assertEquals(UiFont.CUSTOM_FONT_FILE, UiFont.sanitizeFontFilename(null));
    }

    @Test
    public void uploadCapAndVariationSettingsSupportLargeVariableFonts() {
        assertEquals(35 * 1024 * 1024, UiFont.MAX_CUSTOM_FONT_BYTES);
        assertEquals("'wght' 200", UiFont.variationSettingsForRole("font_body", false));
        assertEquals("'wght' 200, 'opsz' 32", UiFont.variationSettingsForRole("font_body", true));
        assertEquals("'wght' 300, 'opsz' 28", UiFont.variationSettingsForRole("font_light", true));
        assertEquals("'wght' 400, 'opsz' 17", UiFont.variationSettingsForRole("font_regular", true));
        assertEquals("'wght' 500, 'opsz' 17", UiFont.variationSettingsForRole("font_medium", true));
    }

    /** Every font_* role in fonts.xml names an Outfit font UiFont knows, and Inter + Manrope ship each role's weight. */
    @Test
    public void everyFontRoleCanBeSwapped() throws Exception {
        File res = new File("src/main/res");
        if (!res.isDirectory()) res = new File("app/src/main/res");
        String fonts = new String(Files.readAllBytes(new File(res, "values/fonts.xml").toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("<string name=\"(font_\\w+)\"[^>]*>@font/(\\w+)</string>").matcher(fonts);
        int roles = 0;
        while (m.find()) {
            roles++;
            String role = UiFont.roleOfOutfit(m.group(2));
            assertNotNull("UiFont does not know " + m.group(2), role);
            assertEquals(m.group(1), role);
        }
        assertEquals("font_* roles in values/fonts.xml", 5, roles);
        for (String family : new String[]{"manrope", "inter"}) {
            for (String weight : new String[]{"extralight", "light", "regular", "medium"}) {
                assertTrue("missing res/font/" + family + "_" + weight + ".xml",
                        new File(res, "font/" + family + "_" + weight + ".xml").isFile());
            }
            File ttf = new File(res, "font/" + family + ".ttf");
            assertTrue("missing res/font/" + family + ".ttf", ttf.isFile());
            assertTrue(family + ".ttf must be a valid SFNT file", UiFont.isValidFontFile(ttf));
            assertTrue(family + ".ttf must be a valid variable font", UiFont.hasVariableAxisTable(ttf));
        }
        assertTrue("inter.ttf declares opsz axis", UiFont.hasOpticalSizeAxis(new File(res, "font/inter.ttf")));
        assertFalse("manrope.ttf has no opsz axis", UiFont.hasOpticalSizeAxis(new File(res, "font/manrope.ttf")));
    }
}
