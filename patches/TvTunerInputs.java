package com.gathin.tvhome;

import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Pure-JVM helpers for Android TV terrestrial/tuner ("Antenne TNT" / DVB-T / Cable / Satellite)
 * discovery, filtering, and human-friendly labeling in the Inputs dropdown menu.
 */
final class TvTunerInputs {

    /** Well-known system Live TV / Tuner app packages across Android TV & Google TV brands. */
    static final String[] KNOWN_LIVE_TV_PACKAGES = {
            "com.google.android.tv",
            "com.android.tv",
            "com.mediatek.wwtv.tvcenter",
            "com.tcl.tv",
            "com.sony.dtv.tvx",
            "org.droidtv.playtv",
            "com.hisense.livetv",
            "com.xiaomi.mitv.tvplayer",
            "com.droidlogic.android.tv",
            "com.realtek.tv",
            "com.mstar.tv.tvplayer.ui"
    };

    private TvTunerInputs() { }

    /**
     * Returns true when a {@code TYPE_TUNER} input ID belongs to a software pseudo-tuner
     * (AirPlay, Miracast, Cast, virtual IP channels) rather than a TV broadcast tuner.
     */
    static boolean isSoftwarePseudoTuner(@Nullable String inputId) {
        if (inputId == null || inputId.isEmpty()) return true;
        String lower = inputId.toLowerCase(Locale.ROOT);
        return lower.contains("airplay")
                || lower.contains("miracast")
                || lower.contains("chromecast")
                || lower.contains("castreceiver")
                || lower.contains("mediashell")
                || lower.contains("haystack")
                || lower.contains("pluto")
                || lower.contains("plex")
                || lower.contains("tubi")
                || lower.contains("xumo");
    }

    /** Returns true when a tuner ID looks like a hardware TV input (e.g. {@code .../HW0}) or broadcast DVB/ATSC/TNT service. */
    static boolean isLikelyBroadcastTuner(@Nullable String inputId) {
        if (isSoftwarePseudoTuner(inputId)) return false;
        String lower = inputId.toLowerCase(Locale.ROOT);
        return inputId.matches(".*/HW\\d+$")
                || lower.contains("tuner")
                || lower.contains("dvb")
                || lower.contains("dtv")
                || lower.contains("atsc")
                || lower.contains("isdb")
                || lower.contains("tnt")
                || lower.contains("terrestrial")
                || lower.contains("antenna")
                || lower.contains("antenne")
                || lower.contains("cable")
                || lower.contains("sat")
                || lower.contains("livetv")
                || lower.contains("tvinput");
    }

    /** Returns true when a tuner ID appears to be an analog-only ATV tuner. */
    static boolean isAnalogTuner(@Nullable String inputId) {
        if (inputId == null) return false;
        String lower = inputId.toLowerCase(Locale.ROOT);
        return lower.contains("analog") || lower.contains(".atv");
    }

    /**
     * Chooses a clean display label for a broadcast tuner row in the Inputs dropdown:
     * prefers an explicit custom label, then a readable system label (e.g. "Antenne", "TNT",
     * "DVB-T", "Satellite"), falling back to {@code fallbackAntennaTntLabel} when the raw label
     * is empty or looks like an internal Java/Android class or generic "Tuner" name.
     */
    static String resolveTunerDisplayLabel(@Nullable CharSequence rawLabel,
                                           @Nullable CharSequence customLabel,
                                           String fallbackAntennaTntLabel) {
        String custom = customLabel != null ? customLabel.toString().trim() : "";
        if (!custom.isEmpty() && !isInternalGenericLabel(custom)) return custom;
        String raw = rawLabel != null ? rawLabel.toString().trim() : "";
        if (!raw.isEmpty() && !isInternalGenericLabel(raw)) return raw;
        return fallbackAntennaTntLabel != null && !fallbackAntennaTntLabel.isEmpty()
                ? fallbackAntennaTntLabel : "Antenna / Live TV";
    }

    static boolean isInternalGenericLabel(@Nullable String label) {
        if (label == null) return true;
        String t = label.trim();
        if (t.isEmpty()) return true;
        if (t.contains("/") || t.contains(".service") || t.endsWith("Service")) return true;
        String lower = t.toLowerCase(Locale.ROOT);
        return lower.equals("tuner")
                || lower.equals("dtv")
                || lower.equals("tv")
                || lower.equals("live tv")
                || lower.equals("tv tuner")
                || lower.equals("digital tv")
                || lower.equals("terrestrial");
    }
}
