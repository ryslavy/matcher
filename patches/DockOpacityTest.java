package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DockOpacityTest {
    @Test public void aChoiceMadeOnTheTvWinsOverTheTheme() {
        // Theme says 80, the owner picked any 0..100% slider stop in Launcher settings.
        assertEquals(0, Config.chosenDockOpacity(0, 80));
        assertEquals(5, Config.chosenDockOpacity(5, 80));
        assertEquals(30, Config.chosenDockOpacity(30, 80));
        assertEquals(70, Config.chosenDockOpacity(70, 80));
        assertEquals(100, Config.chosenDockOpacity(100, 80));
    }

    @Test public void noChoiceKeepsTheThemeValue() {
        // -1 is what Config passes when nothing is saved (or a theme push cleared it).
        assertEquals(80, Config.chosenDockOpacity(-1, 80));
    }

    @Test public void anOutOfRangeChoiceIsIgnored() {
        // Negative values and >100% are rejected cleanly and fall back to the theme value.
        assertEquals(80, Config.chosenDockOpacity(-5, 80));
        assertEquals(80, Config.chosenDockOpacity(101, 80));
    }
}
