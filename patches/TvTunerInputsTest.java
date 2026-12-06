package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM tests for Android TV terrestrial/tuner ("Antenne TNT" / DVB-T / Live TV) discovery
 * and system DreamService screensaver component helpers.
 */
public class TvTunerInputsTest {

    @Test
    public void pseudoTunersAreExcludedFromBroadcastTunerDiscovery() {
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner(null));
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner(""));
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner("com.google.android.apps.mediashell/.CastReceiverService"));
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner("com.pluto.tv/.PlutoTvInputService"));
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner("com.plexapp.android/.PlexTvInputService"));
        assertTrue(TvTunerInputs.isSoftwarePseudoTuner("com.xiaomi.mitv.airplay/.AirPlayInputService"));

        assertFalse(TvTunerInputs.isLikelyBroadcastTuner("com.pluto.tv/.PlutoTvInputService"));
        assertFalse(TvTunerInputs.isLikelyBroadcastTuner("com.google.android.apps.mediashell/.CastReceiverService"));
    }

    @Test
    public void realHardwareAndDvbTntBroadcastTunersAreRecognized() {
        assertTrue(TvTunerInputs.isLikelyBroadcastTuner("com.mediatek.tvinput/.tuner.TunerInputService/HW0"));
        assertTrue(TvTunerInputs.isLikelyBroadcastTuner("com.tcl.tv/.TntTerrestrialService"));
        assertTrue(TvTunerInputs.isLikelyBroadcastTuner("org.droidtv.playtv/.DvbInputService"));
        assertTrue(TvTunerInputs.isLikelyBroadcastTuner("com.sony.dtv.tvx/.dtv.DtvInputService"));
        assertTrue(TvTunerInputs.isLikelyBroadcastTuner("com.google.android.tv/.tuner.TunerTvInputService"));

        assertTrue(TvTunerInputs.isAnalogTuner("com.mediatek.tvinput/.analog.AnalogInputService"));
        assertTrue(TvTunerInputs.isAnalogTuner("com.vendor.tv/.atv.AtvService"));
        assertFalse(TvTunerInputs.isAnalogTuner("com.mediatek.tvinput/.dvb.DvbTInputService"));
    }

    @Test
    public void tunerDisplayLabelPrefersCleanNamesAndFallsBackFromInternalIds() {
        String fallback = "Antenne TNT";
        assertEquals("TNT HD", TvTunerInputs.resolveTunerDisplayLabel("Tuner", "TNT HD", fallback));
        assertEquals("Satellite", TvTunerInputs.resolveTunerDisplayLabel("Satellite", null, fallback));
        assertEquals(fallback, TvTunerInputs.resolveTunerDisplayLabel("Tuner", null, fallback));
        assertEquals(fallback, TvTunerInputs.resolveTunerDisplayLabel("DTV", "", fallback));
        assertEquals(fallback, TvTunerInputs.resolveTunerDisplayLabel("com.mediatek/.TunerInputService", null, fallback));
        assertEquals(fallback, TvTunerInputs.resolveTunerDisplayLabel("", null, fallback));
    }

    @Test
    public void matcherScreensaverComponentDetectionAndShellSanitization() {
        String pkg = "com.gathin.tvhome";
        assertTrue(LocalAdbClient.isMatcherScreensaverComponent("com.gathin.tvhome/.ClockDream", pkg));
        assertTrue(LocalAdbClient.isMatcherScreensaverComponent("com.gathin.tvhome/com.gathin.tvhome.ClockDream", pkg));
        assertFalse(LocalAdbClient.isMatcherScreensaverComponent(LocalAdbClient.DEFAULT_GOOGLE_DREAM, pkg));
        assertFalse(LocalAdbClient.isMatcherScreensaverComponent("", pkg));
        assertFalse(LocalAdbClient.isMatcherScreensaverComponent(null, pkg));

        String okCmd = LocalAdbClient.buildSetScreensaverShellCommand("com.gathin.tvhome/.ClockDream");
        assertTrue(okCmd.contains("screensaver_components 'com.gathin.tvhome/.ClockDream'"));
        assertTrue(okCmd.contains("screensaver_enabled 1"));
        assertTrue(okCmd.contains("sync"));

        // Injection attempt must safely fall back to Google Ambient default
        String safeFallback = LocalAdbClient.buildSetScreensaverShellCommand("foo/.Bar; rm -rf /");
        assertTrue(safeFallback.contains(LocalAdbClient.DEFAULT_GOOGLE_DREAM));
        assertFalse(safeFallback.contains("rm -rf"));
    }
}
