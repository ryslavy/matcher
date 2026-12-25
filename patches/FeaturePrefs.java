package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Persistent preferences & private local secrets for opt-in launcher features:
 * Liquid Glass typography, synthesized UI click sounds, OLED screensaver drift,
 * Continue Watching (TvContract), Trending Picks (TMDB / Trakt / Plex / Watchmode / Nuvio),
 * Home Assistant quick controls, Immich photo sync, Crash Watchdog, and GitHub Self-Updater.
 * Stored separately from {@link Config#SETTINGS_NAME} so "Follow theme" never wipes keys or toggles.
 */
final class FeaturePrefs {

    static final String PREFS_NAME = "feature_prefs";

    static final String KEY_LIQUID_CLOCK = "liquid_glass_clock";
    static final String KEY_HOME_LIQUID_OPTICS = "home_liquid_optics";
    static final String KEY_HOME_BACKDROP_BLUR = "home_backdrop_blur";
    static final String KEY_NESTED_MENU_BLUR = "nested_menu_blur";
    static final String KEY_GLASS_FROSTED_FILL = "glass_frosted_fill";
    static final String KEY_SHARP_CORNERS = "sharp_corners";
    static final String KEY_REFRACT_RES_TIER = "refract_resolution_tier";
    static final String KEY_REFRACT_HZ_HOME = "refract_hz_home";
    static final String KEY_REFRACT_HZ_MODALS = "refract_hz_modals";
    static final String KEY_REFRACT_HZ_BEHIND = "refract_hz_behind";
    static final String KEY_REFRACT_HZ_BASIC = "refract_hz_basic";
    static final String KEY_DOCK_AMBIENT_GLOW = "dock_ambient_glow";
    static final String KEY_DOCK_AMBIENT_GLOW_MODE = "dock_ambient_glow_mode";
    static final String KEY_GLASS_MATERIAL = "glass_material";
    static final String KEY_WINDOW_ANIM = "window_animation_style";
    static final String KEY_RECENTS_ADDONS = "recents_addons_mode";
    static final String KEY_UI_SOUNDS = "ui_click_sounds";

    static final String DOCK_GLOW_FULL = "full";
    static final String DOCK_GLOW_SOFT = "glow";
    static final String DOCK_GLOW_OFF = "off";

    static final String RECENTS_ADDONS_HIDE = "hide";
    static final String RECENTS_ADDONS_CARDS = "cards";
    static final String RECENTS_ADDONS_ALL = "all";

    static final String GLASS_TONAL = "tonal";
    static final String GLASS_OBSIDIAN = "obsidian";
    static final String GLASS_FROST = "frost";
    static final String GLASS_CLEAR = "clear";
    static final String GLASS_LIQUID = "liquid";
    static final String GLASS_CHROMATIC = "chromatic";
    static final String GLASS_AUTO = "auto";

    static final String ANIM_LIQUID_RISE = "liquid_rise";
    static final String ANIM_DEPTH_ZOOM = "depth_zoom";
    static final String ANIM_SIDE_SLIDE = "side_slide";
    static final String ANIM_ELASTIC_POP = "elastic_pop";
    static final String ANIM_SOFT_FADE = "soft_fade";
    static final String ANIM_INSTANT_FADE = "instant_fade";
    static final String KEY_OLED_DRIFT = "oled_screensaver_drift";
    static final String KEY_WALLPAPER_MOTION = "wallpaper_motion";
    static final String KEY_AERIAL_4K = "aerial_4k_enabled";
    static final String KEY_AERIAL_FAVORITES = "aerial_favorite_urls";
    static final String KEY_AERIAL_FAVORITES_ONLY = "aerial_favorites_only";
    static final String KEY_LIVE_MOTION_REFRACTION = "live_motion_refraction";
    static final String KEY_CRASH_WATCHDOG = "crash_watchdog_enabled";
    static final String KEY_WATCH_NEXT = "watch_next_enabled";
    static final String KEY_WATCH_NEXT_OFF_PKGS = "watch_next_off_pkgs";
    static final String KEY_WATCH_NEXT_HIDDEN = "watch_next_hidden";
    static final String KEY_TMDB_KEY = "tmdb_api_key";
    static final String KEY_TMDB_REGION = "tmdb_region";
    static final String KEY_WATCHMODE_KEY = "watchmode_api_key";
    static final String KEY_HIDE_ANIMATION = "hide_animation_picks";
    static final String KEY_OPEN_IN_NUVIO = "open_picks_in_nuvio";
    static final String KEY_WATCH_FROM_SCREENSAVER = "watch_from_screensaver";
    static final String KEY_TRAKT_CLIENT_ID = "trakt_client_id";
    static final String KEY_TRAKT_ACCESS_TOKEN = "trakt_access_token";
    static final String KEY_TRAKT_REFRESH_TOKEN = "trakt_refresh_token";
    static final String KEY_TRAKT_EXPIRES_AT = "trakt_expires_at";
    static final String KEY_PLEX_URL = "plex_url";
    static final String KEY_PLEX_TOKEN = "plex_token";
    static final String KEY_HA_ENABLED = "ha_enabled";
    static final String KEY_HA_URL = "ha_url";
    static final String KEY_HA_TOKEN = "ha_token";
    static final String KEY_HA_ENTITIES = "ha_entities";
    static final String KEY_IMMICH_ENABLED = "immich_enabled";
    static final String KEY_IMMICH_URL = "immich_url";
    static final String KEY_IMMICH_KEY = "immich_api_key";
    static final String KEY_IMMICH_ALBUM_ID = "immich_album_id";
    static final String KEY_IMMICH_ALBUM_NAME = "immich_album_name";
    static final String KEY_UPDATER_AUTO = "updater_auto_check";
    static final String KEY_UPDATER_REPO = "updater_github_repo";
    static final String KEY_UPDATER_AVAIL_TAG = "updater_avail_tag";
    static final String KEY_UPDATER_LAUNCHER_AVAIL = "updater_launcher_avail";
    static final String KEY_UPDATER_ADDON_AVAIL_COUNT = "updater_addon_avail_count";
    static final String KEY_UPDATER_LAST_CHECK_MS = "updater_last_check_ms";
    static final String KEY_CUSTOM_REMOTE_KEYS = "custom_remote_keys_v1";
    static final String KEY_CUSTOM_APP_LABELS = "custom_app_labels_v1";
    static final String KEY_CUSTOM_HIDDEN_APPS = "custom_hidden_apps_v1";
    static final String KEY_WEATHER_CITY = "weather_city_override";
    static final String KEY_WEATHER_LAT = "weather_lat_override";
    static final String KEY_WEATHER_LON = "weather_lon_override";
    static final String KEY_JUST_UPDATED_VER = "just_updated_version";
    static final String KEY_HOME_REDIRECT_A11Y = "home_redirect_a11y";
    static final String KEY_LAST_STOCK_LAUNCHER = "last_stock_launcher";
    static final String KEY_LAST_SCREENSAVER = "last_system_screensaver";
    static final String KEY_FORCE_ANTENNA_TNT = "force_antenna_tnt";
    static final String KEY_DOCK_OVERFLOW_HINT_SHOWN = "dock_overflow_hint_shown";
    static final String KEY_UI_FONT = "ui_font_override";
    static final String KEY_CUSTOM_FONT_NAME = "custom_font_name";
    static final String KEY_TOP_PILL_STYLE = "top_pill_style";
    static final String KEY_PILL_STYLE_INPUTS = "pill_style_inputs";
    static final String KEY_PILL_STYLE_WIFI = "pill_style_wifi";
    static final String KEY_PILL_STYLE_VPN = "pill_style_vpn";
    static final String KEY_PILL_STYLE_RECENTS = "pill_style_recents";
    static final String KEY_PILL_STYLE_DISCOVER = "pill_style_discover";
    static final String KEY_PILL_STYLE_LIBRARY = "pill_style_library";
    static final String KEY_PILL_STYLE_SETTINGS = "pill_style_settings";
    static final String KEY_ICON_PLACE_INPUTS = "icon_place_inputs";
    static final String KEY_ICON_PLACE_WIFI = "icon_place_wifi";
    static final String KEY_ICON_PLACE_VPN = "icon_place_vpn";
    static final String KEY_ICON_PLACE_RECENTS = "icon_place_recents";
    static final String KEY_ICON_PLACE_LIBRARY = "icon_place_library";
    static final String KEY_ICON_PLACE_DISCOVER = "icon_place_discover";
    static final String KEY_MEDIA_MINI_PLAYER_MODE = "media_mini_player_mode";
    static final String KEY_WEATHER_ADDON_CITY = "weather_addon_city_cache";
    static final String KEY_WEATHER_ADDON_LAT = "weather_addon_lat_cache";
    static final String KEY_WEATHER_ADDON_LON = "weather_addon_lon_cache";
    static final String KEY_RECENTS_LAYOUT = "recents_layout";
    static final String KEY_SCREENSAVER_LAUNCH_MODE = "screensaver_launch_mode";
    static final String KEY_LOCAL_VIDEO_SOURCE = "local_video_source";
    static final String KEY_LOCAL_VIDEO_ORDER = "local_video_order";
    static final String KEY_LOCAL_VIDEO_SCREENSAVER = "local_video_screensaver";
    static final String KEY_LOCAL_VIDEO_TARGET = "local_video_target";
    static final String KEY_LOCAL_PHOTO_SOURCE = "local_photo_source";
    static final String KEY_LOCAL_PHOTO_ORDER = "local_photo_order";
    static final String KEY_LOCAL_PHOTO_INTERVAL = "local_photo_interval_min";
    static final String KEY_REVISION = "feature_prefs_rev";

    static final String PILL_STYLE_ROUND = "round";
    static final String PILL_STYLE_WIDE = "wide";

    static final String RECENTS_LAYOUT_CAROUSEL = "carousel";
    static final String RECENTS_LAYOUT_GRID = "grid";

    static final String SAVER_LAUNCH_SYSTEM = "system";
    static final String SAVER_LAUNCH_MATCHER = "matcher";

    static final String LOCAL_VIDEO_ORDER_SHUFFLE = "shuffle";
    static final String LOCAL_VIDEO_ORDER_SEQUENTIAL = "sequential";

    static final String LOCAL_VIDEO_TARGET_BOTH = "both";
    static final String LOCAL_VIDEO_TARGET_HOME = "home";
    static final String LOCAL_VIDEO_TARGET_SCREENSAVER = "screensaver";
    static final String LOCAL_VIDEO_TARGET_OFF = "off";

    static final String ICON_PLACE_HOME = "home";
    static final String ICON_PLACE_CC = "cc";
    static final String ICON_PLACE_BOTH = "both";
    static final String ICON_PLACE_HIDDEN = "hidden";

    static final String MEDIA_MODE_ALWAYS = "always";
    static final String MEDIA_MODE_PLAYING = "playing";
    static final String MEDIA_MODE_HIDDEN = "hidden";

    static final String DEFAULT_UPDATER_REPO = "ryslavy/matcher";

    private FeaturePrefs() { }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static int revision(Context ctx) {
        return prefs(ctx).getInt(KEY_REVISION, 0);
    }

    static void bumpRevision(Context ctx) {
        SharedPreferences p = prefs(ctx);
        p.edit().putInt(KEY_REVISION, p.getInt(KEY_REVISION, 0) + 1).apply();
    }

    static void setJustUpdatedVersion(Context ctx, @Nullable String version) {
        if (version == null || version.trim().isEmpty()) {
            prefs(ctx).edit().remove(KEY_JUST_UPDATED_VER).apply();
        } else {
            prefs(ctx).edit().putString(KEY_JUST_UPDATED_VER, version.trim()).apply();
        }
    }

    @Nullable
    static String consumeJustUpdatedVersion(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String v = p.getString(KEY_JUST_UPDATED_VER, null);
        if (v != null) p.edit().remove(KEY_JUST_UPDATED_VER).apply();
        return v != null && !v.trim().isEmpty() ? v.trim() : null;
    }

    // ---- Visual & UX toggles -------------------------------------------------------------------

    static boolean isLiquidClockEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_LIQUID_CLOCK, false);
    }

    static void setLiquidClockEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_LIQUID_CLOCK, on).apply();
        bumpRevision(ctx);
    }

    static boolean isHomeLiquidOpticsEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HOME_LIQUID_OPTICS, true);
    }

    static void setHomeLiquidOpticsEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_HOME_LIQUID_OPTICS, on).apply();
        bumpRevision(ctx);
    }

    static boolean isHomeBackdropBlurEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HOME_BACKDROP_BLUR, true);
    }

    static void setHomeBackdropBlurEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_HOME_BACKDROP_BLUR, on).apply();
        bumpRevision(ctx);
    }

    static boolean isNestedMenuBlurEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_NESTED_MENU_BLUR, true);
    }

    static void setNestedMenuBlurEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_NESTED_MENU_BLUR, on).apply();
        bumpRevision(ctx);
    }

    static boolean isGlassFrostedFillEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_GLASS_FROSTED_FILL, true);
    }

    static void setGlassFrostedFillEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_GLASS_FROSTED_FILL, on).apply();
        bumpRevision(ctx);
    }

    static boolean isSharpCornersEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHARP_CORNERS, false);
    }

    static void setSharpCornersEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_SHARP_CORNERS, on).apply();
        bumpRevision(ctx);
    }

    static int refractResolutionTier(Context ctx) {
        return ExpressiveGlass.clampRefractResolutionTier(prefs(ctx).getInt(KEY_REFRACT_RES_TIER, 1));
    }

    static void setRefractResolutionTier(Context ctx, int tier) {
        prefs(ctx).edit().putInt(KEY_REFRACT_RES_TIER, ExpressiveGlass.clampRefractResolutionTier(tier)).apply();
        bumpRevision(ctx);
    }

    static int refractHomeHz(Context ctx) {
        return ExpressiveGlass.clampToStep(prefs(ctx).getInt(KEY_REFRACT_HZ_HOME, 12), ExpressiveGlass.REFRACT_HZ_HOME_STEPS);
    }

    static void setRefractHomeHz(Context ctx, int hz) {
        prefs(ctx).edit().putInt(KEY_REFRACT_HZ_HOME, ExpressiveGlass.clampToStep(hz, ExpressiveGlass.REFRACT_HZ_HOME_STEPS)).apply();
        bumpRevision(ctx);
    }

    static int refractModalHz(Context ctx) {
        return ExpressiveGlass.clampToStep(prefs(ctx).getInt(KEY_REFRACT_HZ_MODALS, 5), ExpressiveGlass.REFRACT_HZ_MODALS_STEPS);
    }

    static void setRefractModalHz(Context ctx, int hz) {
        prefs(ctx).edit().putInt(KEY_REFRACT_HZ_MODALS, ExpressiveGlass.clampToStep(hz, ExpressiveGlass.REFRACT_HZ_MODALS_STEPS)).apply();
        bumpRevision(ctx);
    }

    static int refractBehindHz(Context ctx) {
        return ExpressiveGlass.clampToStep(prefs(ctx).getInt(KEY_REFRACT_HZ_BEHIND, 2), ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS);
    }

    static void setRefractBehindHz(Context ctx, int hz) {
        prefs(ctx).edit().putInt(KEY_REFRACT_HZ_BEHIND, ExpressiveGlass.clampToStep(hz, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS)).apply();
        bumpRevision(ctx);
    }

    static int refractBasicHz(Context ctx) {
        return ExpressiveGlass.clampToStep(prefs(ctx).getInt(KEY_REFRACT_HZ_BASIC, 8), ExpressiveGlass.REFRACT_HZ_BASIC_STEPS);
    }

    static void setRefractBasicHz(Context ctx, int hz) {
        prefs(ctx).edit().putInt(KEY_REFRACT_HZ_BASIC, ExpressiveGlass.clampToStep(hz, ExpressiveGlass.REFRACT_HZ_BASIC_STEPS)).apply();
        bumpRevision(ctx);
    }

    static void resetRefractQualityDefaults(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_REFRACT_RES_TIER)
                .remove(KEY_REFRACT_HZ_HOME)
                .remove(KEY_REFRACT_HZ_MODALS)
                .remove(KEY_REFRACT_HZ_BEHIND)
                .remove(KEY_REFRACT_HZ_BASIC)
                .apply();
        bumpRevision(ctx);
    }

    static String lastSystemScreensaver(Context ctx) {
        String s = prefs(ctx).getString(KEY_LAST_SCREENSAVER, "");
        return s == null ? "" : s.trim();
    }

    static void setLastSystemScreensaver(Context ctx, @Nullable String component) {
        String clean = component == null ? "" : component.trim();
        prefs(ctx).edit().putString(KEY_LAST_SCREENSAVER, clean).apply();
    }

    static boolean isForceAntennaTntEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_FORCE_ANTENNA_TNT, false);
    }

    static void setForceAntennaTntEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_FORCE_ANTENNA_TNT, on).apply();
        bumpRevision(ctx);
    }

    static boolean isDockOverflowHintShown(Context ctx) {
        return prefs(ctx).getBoolean(KEY_DOCK_OVERFLOW_HINT_SHOWN, false);
    }

    static void setDockOverflowHintShown(Context ctx, boolean shown) {
        prefs(ctx).edit().putBoolean(KEY_DOCK_OVERFLOW_HINT_SHOWN, shown).apply();
    }

    /** Optional on-TV / QR font override: "", "outfit", "inter", "manrope", "system", or "custom". */
    static String uiFontOverride(Context ctx) {
        return UiFont.choiceOrEmpty(prefs(ctx).getString(KEY_UI_FONT, ""));
    }

    static void setUiFontOverride(Context ctx, @Nullable String choice) {
        String clean = UiFont.choiceOrEmpty(choice);
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(KEY_UI_FONT);
        else ed.putString(KEY_UI_FONT, clean);
        ed.apply();
        bumpRevision(ctx);
    }

    static String customFontName(Context ctx) {
        String s = prefs(ctx).getString(KEY_CUSTOM_FONT_NAME, "");
        return s == null ? "" : s.trim();
    }

    static void setCustomFontName(Context ctx, @Nullable String name) {
        String clean = name == null ? "" : name.trim();
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(KEY_CUSTOM_FONT_NAME);
        else ed.putString(KEY_CUSTOM_FONT_NAME, UiFont.sanitizeFontFilename(clean));
        ed.apply();
        bumpRevision(ctx);
    }

    /** Optional Home top-bar pill style override: "" (follow theme), "round" (icon-only circles), or "wide" (icon + text). */
    static String normalizePillStyle(@Nullable String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.US);
        if (PILL_STYLE_ROUND.equals(s)) return PILL_STYLE_ROUND;
        if (PILL_STYLE_WIDE.equals(s)) return PILL_STYLE_WIDE;
        return "";
    }

    static String pillStyle(Context ctx, String key) {
        return normalizePillStyle(prefs(ctx).getString(key, ""));
    }

    static boolean isPillWide(Context ctx, String key, boolean themeDefaultWide) {
        String s = pillStyle(ctx, key);
        if (PILL_STYLE_WIDE.equals(s)) return true;
        if (PILL_STYLE_ROUND.equals(s)) return false;
        return themeDefaultWide;
    }

    static void setPillStyle(Context ctx, String key, @Nullable String style) {
        String clean = normalizePillStyle(style);
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(key);
        else ed.putString(key, clean);
        ed.apply();
        bumpRevision(ctx);
    }

    static String normalizeIconPlacement(@Nullable String raw, String fallback) {
        if (raw == null || raw.trim().isEmpty()) return fallback;
        String s = raw.trim().toLowerCase(Locale.US);
        switch (s) {
            case ICON_PLACE_HOME:
            case ICON_PLACE_CC:
            case ICON_PLACE_BOTH:
            case ICON_PLACE_HIDDEN:
                return s;
            default:
                return fallback;
        }
    }

    static String nextIconPlacement(@Nullable String current) {
        String p = normalizeIconPlacement(current, ICON_PLACE_BOTH);
        switch (p) {
            case ICON_PLACE_HOME:
                return ICON_PLACE_CC;
            case ICON_PLACE_CC:
                return ICON_PLACE_BOTH;
            case ICON_PLACE_BOTH:
                return ICON_PLACE_HIDDEN;
            default:
                return ICON_PLACE_HOME;
        }
    }

    static boolean showOnHome(@Nullable String placement) {
        return ICON_PLACE_HOME.equals(placement) || ICON_PLACE_BOTH.equals(placement);
    }

    static boolean showInControlCenter(@Nullable String placement) {
        return ICON_PLACE_CC.equals(placement) || ICON_PLACE_BOTH.equals(placement);
    }

    /** Wraps Control Center's header shortcut buttons into a 2-row right-side grid when 4+ shortcuts (or 3+ with VPN badge) are present. */
    static boolean shouldWrapControlCenterShortcuts(int shortcutCount, boolean vpnActive) {
        return shortcutCount >= 4 || (vpnActive && shortcutCount >= 3);
    }

    /**
     * Variant B compact 2-row grid split for Control Center's top-right header beside the clock:
     * 1-3 icons stay in 1 inline row; 4 -> 2+2; 5 -> 2+3 (pyramid beside clock); 6 -> 3+3.
     */
    static int controlCenterTopRowCount(int total) {
        if (total <= 3) return Math.max(0, total);
        if (total <= 5) return 2;
        return (total + 1) / 2;
    }

    static String iconPlacementInputs(Context ctx, boolean themeShowInputs) {
        String fallback = themeShowInputs ? ICON_PLACE_HOME : ICON_PLACE_HIDDEN;
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_INPUTS, ""), fallback);
    }

    static String iconPlacementWifi(Context ctx, boolean themeShowWifi) {
        String fallback = themeShowWifi ? ICON_PLACE_HOME : ICON_PLACE_HIDDEN;
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_WIFI, ""), fallback);
    }

    static String iconPlacementVpn(Context ctx, boolean themeShowVpn) {
        String fallback = themeShowVpn ? ICON_PLACE_BOTH : ICON_PLACE_HIDDEN;
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_VPN, ""), fallback);
    }

    static boolean hasExplicitVpnPlacement(Context ctx) {
        String raw = prefs(ctx).getString(KEY_ICON_PLACE_VPN, "");
        return raw != null && !raw.trim().isEmpty();
    }

    static boolean isVpnExplicitlyHidden(Context ctx) {
        String raw = prefs(ctx).getString(KEY_ICON_PLACE_VPN, "");
        return raw != null && ICON_PLACE_HIDDEN.equalsIgnoreCase(raw.trim());
    }

    static String iconPlacementRecents(Context ctx) {
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_RECENTS, ""), ICON_PLACE_BOTH);
    }

    static String iconPlacementLibrary(Context ctx, boolean themeShowOnHome) {
        String fallback = themeShowOnHome ? ICON_PLACE_BOTH : ICON_PLACE_CC;
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_LIBRARY, ""), fallback);
    }

    static String iconPlacementDiscover(Context ctx) {
        return normalizeIconPlacement(prefs(ctx).getString(KEY_ICON_PLACE_DISCOVER, ""), ICON_PLACE_CC);
    }

    static void setIconPlacement(Context ctx, String key, @Nullable String placement) {
        String clean = placement == null ? "" : placement.trim().toLowerCase(Locale.US);
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(key);
        else ed.putString(key, normalizeIconPlacement(clean, ICON_PLACE_BOTH));
        ed.apply();
        bumpRevision(ctx);
    }

    static String normalizeMediaMiniPlayerMode(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return MEDIA_MODE_ALWAYS;
        String s = raw.trim().toLowerCase(Locale.US);
        switch (s) {
            case MEDIA_MODE_PLAYING:
            case MEDIA_MODE_HIDDEN:
            case MEDIA_MODE_ALWAYS:
                return s;
            default:
                return MEDIA_MODE_ALWAYS;
        }
    }

    static String nextMediaMiniPlayerMode(@Nullable String current) {
        String m = normalizeMediaMiniPlayerMode(current);
        switch (m) {
            case MEDIA_MODE_ALWAYS:
                return MEDIA_MODE_PLAYING;
            case MEDIA_MODE_PLAYING:
                return MEDIA_MODE_HIDDEN;
            default:
                return MEDIA_MODE_ALWAYS;
        }
    }

    static String mediaMiniPlayerMode(Context ctx) {
        return normalizeMediaMiniPlayerMode(prefs(ctx).getString(KEY_MEDIA_MINI_PLAYER_MODE, MEDIA_MODE_ALWAYS));
    }

    static void setMediaMiniPlayerMode(Context ctx, @Nullable String mode) {
        String clean = mode == null ? "" : mode.trim().toLowerCase(Locale.US);
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(KEY_MEDIA_MINI_PLAYER_MODE);
        else ed.putString(KEY_MEDIA_MINI_PLAYER_MODE, normalizeMediaMiniPlayerMode(clean));
        ed.apply();
        bumpRevision(ctx);
    }

    /**
     * Pure rule for when the top-bar vinyl disc should tick:
     * keep spinning whenever Home is resumed and NOT hidden behind an opaque full-screen backdrop blur veil
     * (so opening MediaMiniPlayerDialog or another popup over sharp Home keeps the vinyl disc spinning live).
     */
    static boolean shouldVinylSpinForState(boolean resumed, boolean backdropBlurred, boolean homeBackdropBlurEnabled) {
        return resumed && !(backdropBlurred && homeBackdropBlurEnabled);
    }

    static String normalizeRecentsLayout(@Nullable String raw) {
        if (raw == null) return RECENTS_LAYOUT_CAROUSEL;
        return RECENTS_LAYOUT_GRID.equalsIgnoreCase(raw.trim()) ? RECENTS_LAYOUT_GRID : RECENTS_LAYOUT_CAROUSEL;
    }

    static String recentsLayout(Context ctx) {
        return normalizeRecentsLayout(prefs(ctx).getString(KEY_RECENTS_LAYOUT, RECENTS_LAYOUT_CAROUSEL));
    }

    static boolean isRecentsGrid(Context ctx) {
        return RECENTS_LAYOUT_GRID.equals(recentsLayout(ctx));
    }

    static void setRecentsLayout(Context ctx, @Nullable String layout) {
        prefs(ctx).edit().putString(KEY_RECENTS_LAYOUT, normalizeRecentsLayout(layout)).apply();
        bumpRevision(ctx);
    }

    static String normalizeScreensaverLaunchMode(@Nullable String raw) {
        if (raw == null) return SAVER_LAUNCH_SYSTEM;
        return SAVER_LAUNCH_MATCHER.equalsIgnoreCase(raw.trim()) ? SAVER_LAUNCH_MATCHER : SAVER_LAUNCH_SYSTEM;
    }

    static String screensaverLaunchMode(Context ctx) {
        return normalizeScreensaverLaunchMode(prefs(ctx).getString(KEY_SCREENSAVER_LAUNCH_MODE, SAVER_LAUNCH_SYSTEM));
    }

    static void setScreensaverLaunchMode(Context ctx, @Nullable String mode) {
        prefs(ctx).edit().putString(KEY_SCREENSAVER_LAUNCH_MODE, normalizeScreensaverLaunchMode(mode)).apply();
        bumpRevision(ctx);
    }

    /** Selected local/USB video source: "" = all discovered videos, "dir:<path>", or "uri:<uri/path>". */
    static String localVideoSource(Context ctx) {
        String v = prefs(ctx).getString(KEY_LOCAL_VIDEO_SOURCE, "");
        return v == null ? "" : v.trim();
    }

    static void setLocalVideoSource(Context ctx, @Nullable String source) {
        String clean = source == null ? "" : source.trim();
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(KEY_LOCAL_VIDEO_SOURCE);
        else ed.putString(KEY_LOCAL_VIDEO_SOURCE, clean);
        ed.apply();
        bumpRevision(ctx);
    }

    static String localVideoOrder(Context ctx) {
        String raw = prefs(ctx).getString(KEY_LOCAL_VIDEO_ORDER, LOCAL_VIDEO_ORDER_SHUFFLE);
        return LOCAL_VIDEO_ORDER_SEQUENTIAL.equalsIgnoreCase(raw)
                ? LOCAL_VIDEO_ORDER_SEQUENTIAL : LOCAL_VIDEO_ORDER_SHUFFLE;
    }

    static void setLocalVideoOrder(Context ctx, @Nullable String order) {
        String norm = LOCAL_VIDEO_ORDER_SEQUENTIAL.equalsIgnoreCase(order)
                ? LOCAL_VIDEO_ORDER_SEQUENTIAL : LOCAL_VIDEO_ORDER_SHUFFLE;
        prefs(ctx).edit().putString(KEY_LOCAL_VIDEO_ORDER, norm).apply();
        bumpRevision(ctx);
    }

    static boolean isLocalVideoInScreensaverEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_LOCAL_VIDEO_SCREENSAVER, true);
    }

    static boolean isWallpaperMotionEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WALLPAPER_MOTION, false);
    }

    static void setWallpaperMotionEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_WALLPAPER_MOTION, on).apply();
        bumpRevision(ctx);
    }

    static void setLocalVideoInScreensaverEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_LOCAL_VIDEO_SCREENSAVER, on).apply();
        bumpRevision(ctx);
    }

    static String normalizeLocalVideoTarget(@Nullable String raw) {
        if (raw == null) return LOCAL_VIDEO_TARGET_BOTH;
        String t = raw.trim().toLowerCase(Locale.US);
        if (LOCAL_VIDEO_TARGET_HOME.equals(t)) return LOCAL_VIDEO_TARGET_HOME;
        if (LOCAL_VIDEO_TARGET_SCREENSAVER.equals(t)) return LOCAL_VIDEO_TARGET_SCREENSAVER;
        if (LOCAL_VIDEO_TARGET_OFF.equals(t)) return LOCAL_VIDEO_TARGET_OFF;
        return LOCAL_VIDEO_TARGET_BOTH;
    }

    static String nextLocalVideoTarget(@Nullable String current) {
        switch (normalizeLocalVideoTarget(current)) {
            case LOCAL_VIDEO_TARGET_BOTH: return LOCAL_VIDEO_TARGET_HOME;
            case LOCAL_VIDEO_TARGET_HOME: return LOCAL_VIDEO_TARGET_SCREENSAVER;
            case LOCAL_VIDEO_TARGET_SCREENSAVER: return LOCAL_VIDEO_TARGET_OFF;
            default: return LOCAL_VIDEO_TARGET_BOTH;
        }
    }

    static String localVideoTarget(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String raw = p.getString(KEY_LOCAL_VIDEO_TARGET, null);
        if (raw != null && !raw.trim().isEmpty()) return normalizeLocalVideoTarget(raw);
        return isLocalVideoInScreensaverEnabled(ctx) ? LOCAL_VIDEO_TARGET_BOTH : LOCAL_VIDEO_TARGET_HOME;
    }

    static void setLocalVideoTarget(Context ctx, @Nullable String target) {
        String norm = normalizeLocalVideoTarget(target);
        boolean saverOn = LOCAL_VIDEO_TARGET_BOTH.equals(norm) || LOCAL_VIDEO_TARGET_SCREENSAVER.equals(norm);
        prefs(ctx).edit()
                .putString(KEY_LOCAL_VIDEO_TARGET, norm)
                .putBoolean(KEY_LOCAL_VIDEO_SCREENSAVER, saverOn)
                .apply();
        bumpRevision(ctx);
    }

    static boolean localVideoAppliesToHome(@Nullable String target) {
        String norm = normalizeLocalVideoTarget(target);
        return LOCAL_VIDEO_TARGET_BOTH.equals(norm) || LOCAL_VIDEO_TARGET_HOME.equals(norm);
    }

    static boolean shouldScreensaverUseLocalVideo(@Nullable String target, boolean homeUsesLocalVideo) {
        String norm = normalizeLocalVideoTarget(target);
        if (LOCAL_VIDEO_TARGET_SCREENSAVER.equals(norm)) return true;
        if (LOCAL_VIDEO_TARGET_BOTH.equals(norm)) return homeUsesLocalVideo;
        return false;
    }

    /** Selected local/USB photo source: "" = all discovered photos, "dir:<path>", or "uri:<uri/path>". */
    static String localPhotoSource(Context ctx) {
        String v = prefs(ctx).getString(KEY_LOCAL_PHOTO_SOURCE, "");
        return v == null ? "" : v.trim();
    }

    static void setLocalPhotoSource(Context ctx, @Nullable String source) {
        String clean = source == null ? "" : source.trim();
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (clean.isEmpty()) ed.remove(KEY_LOCAL_PHOTO_SOURCE);
        else ed.putString(KEY_LOCAL_PHOTO_SOURCE, clean);
        ed.apply();
        bumpRevision(ctx);
    }

    static String localPhotoOrder(Context ctx) {
        String raw = prefs(ctx).getString(KEY_LOCAL_PHOTO_ORDER, LOCAL_VIDEO_ORDER_SHUFFLE);
        return LOCAL_VIDEO_ORDER_SEQUENTIAL.equalsIgnoreCase(raw)
                ? LOCAL_VIDEO_ORDER_SEQUENTIAL : LOCAL_VIDEO_ORDER_SHUFFLE;
    }

    static void setLocalPhotoOrder(Context ctx, @Nullable String order) {
        String norm = LOCAL_VIDEO_ORDER_SEQUENTIAL.equalsIgnoreCase(order)
                ? LOCAL_VIDEO_ORDER_SEQUENTIAL : LOCAL_VIDEO_ORDER_SHUFFLE;
        prefs(ctx).edit().putString(KEY_LOCAL_PHOTO_ORDER, norm).apply();
        bumpRevision(ctx);
    }

    /** Rotation interval in minutes for Local / USB photos (0 = Off/Manual, default 15 min). */
    static int localPhotoIntervalMinutes(Context ctx) {
        return normalizeLocalPhotoInterval(prefs(ctx).getInt(KEY_LOCAL_PHOTO_INTERVAL, 15));
    }

    static void setLocalPhotoIntervalMinutes(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(KEY_LOCAL_PHOTO_INTERVAL, normalizeLocalPhotoInterval(minutes)).apply();
        bumpRevision(ctx);
    }

    static int normalizeLocalPhotoInterval(int minutes) {
        switch (minutes) {
            case 0:
            case 5:
            case 15:
            case 30:
            case 60:
            case 180:
            case 1440:
                return minutes;
            default:
                return 15;
        }
    }

    static int nextLocalPhotoIntervalMinutes(int current) {
        switch (normalizeLocalPhotoInterval(current)) {
            case 0: return 5;
            case 5: return 15;
            case 15: return 30;
            case 30: return 60;
            case 60: return 180;
            case 180: return 1440;
            default: return 0;
        }
    }

    static void resetTopBarIconsDefaults(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_TOP_PILL_STYLE)
                .remove(KEY_PILL_STYLE_INPUTS)
                .remove(KEY_PILL_STYLE_WIFI)
                .remove(KEY_PILL_STYLE_VPN)
                .remove(KEY_PILL_STYLE_RECENTS)
                .remove(KEY_PILL_STYLE_DISCOVER)
                .remove(KEY_PILL_STYLE_LIBRARY)
                .remove(KEY_PILL_STYLE_SETTINGS)
                .remove(KEY_ICON_PLACE_INPUTS)
                .remove(KEY_ICON_PLACE_WIFI)
                .remove(KEY_ICON_PLACE_VPN)
                .remove(KEY_ICON_PLACE_RECENTS)
                .remove(KEY_ICON_PLACE_LIBRARY)
                .remove(KEY_ICON_PLACE_DISCOVER)
                .remove(KEY_MEDIA_MINI_PLAYER_MODE)
                .apply();
        bumpRevision(ctx);
    }

    static String topBarIconsSignature(Context ctx, boolean showInputs, boolean showWifi, boolean showVpn, boolean showLibraryHome) {
        return pillStyle(ctx, KEY_PILL_STYLE_INPUTS) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_WIFI) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_VPN) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_RECENTS) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_DISCOVER) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_LIBRARY) + ","
                + pillStyle(ctx, KEY_PILL_STYLE_SETTINGS) + "|"
                + iconPlacementInputs(ctx, showInputs) + "|"
                + iconPlacementWifi(ctx, showWifi) + "|"
                + iconPlacementVpn(ctx, showVpn) + "|"
                + iconPlacementRecents(ctx) + "|"
                + iconPlacementLibrary(ctx, showLibraryHome) + "|"
                + iconPlacementDiscover(ctx);
    }

    static String dockAmbientGlowMode(Context ctx, boolean themeDefault) {
        SharedPreferences p = prefs(ctx);
        String raw = p.getString(KEY_DOCK_AMBIENT_GLOW_MODE, null);
        if (raw != null && !raw.isEmpty()) return normalizeDockAmbientGlowMode(raw);
        boolean legacyOn = p.getBoolean(KEY_DOCK_AMBIENT_GLOW, themeDefault);
        return legacyOn ? DOCK_GLOW_FULL : DOCK_GLOW_OFF;
    }

    static String normalizeDockAmbientGlowMode(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return DOCK_GLOW_FULL;
        switch (raw.toLowerCase(Locale.US)) {
            case DOCK_GLOW_SOFT:
                return DOCK_GLOW_SOFT;
            case DOCK_GLOW_OFF:
                return DOCK_GLOW_OFF;
            default:
                return DOCK_GLOW_FULL;
        }
    }

    static String nextDockAmbientGlowMode(@Nullable String current) {
        switch (normalizeDockAmbientGlowMode(current)) {
            case DOCK_GLOW_FULL:
                return DOCK_GLOW_SOFT;
            case DOCK_GLOW_SOFT:
                return DOCK_GLOW_OFF;
            default:
                return DOCK_GLOW_FULL;
        }
    }

    static boolean isAmbientGlowEnabled(@Nullable String mode) {
        return !DOCK_GLOW_OFF.equals(normalizeDockAmbientGlowMode(mode));
    }

    static boolean isHeroArtGlowEnabled(@Nullable String mode) {
        return DOCK_GLOW_FULL.equals(normalizeDockAmbientGlowMode(mode));
    }

    static void setDockAmbientGlowMode(Context ctx, String mode) {
        String normalized = normalizeDockAmbientGlowMode(mode);
        prefs(ctx).edit()
                .putString(KEY_DOCK_AMBIENT_GLOW_MODE, normalized)
                .putBoolean(KEY_DOCK_AMBIENT_GLOW, !DOCK_GLOW_OFF.equals(normalized))
                .apply();
        bumpRevision(ctx);
    }

    static boolean isDockAmbientGlowEnabled(Context ctx, boolean themeDefault) {
        return isAmbientGlowEnabled(dockAmbientGlowMode(ctx, themeDefault));
    }

    static void setDockAmbientGlowEnabled(Context ctx, boolean on) {
        setDockAmbientGlowMode(ctx, on ? DOCK_GLOW_FULL : DOCK_GLOW_OFF);
    }

    static String glassMaterial(Context ctx) {
        String raw = prefs(ctx).getString(KEY_GLASS_MATERIAL, GLASS_LIQUID);
        return raw == null || raw.isEmpty() ? GLASS_LIQUID : raw.toLowerCase(Locale.US);
    }

    static void setGlassMaterial(Context ctx, String material) {
        String clean = (material == null || material.isEmpty()) ? GLASS_LIQUID : material.toLowerCase(Locale.US);
        prefs(ctx).edit().putString(KEY_GLASS_MATERIAL, clean).apply();
        bumpRevision(ctx);
    }

    /** Resolves stored glass material (including Auto Day/Night via configured sunrise/sunset coordinates) to a concrete style ID. */
    static int resolveGlassStyle(Context ctx) {
        String key = glassMaterial(ctx);
        if (!GLASS_AUTO.equals(key)) {
            return ExpressiveGlass.styleFromKey(key);
        }
        boolean isDay = true;
        try {
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            String lat = weatherLatitude(ctx);
            String lon = weatherLongitude(ctx);
            int[] sun = WallpaperMood.sun(now.toLocalDate(), lat, lon, java.time.ZoneId.systemDefault());
            int min = now.getHour() * 60 + now.getMinute();
            isDay = min >= sun[0] && min < sun[1];
        } catch (RuntimeException ignored) {
            int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            isDay = hour >= 7 && hour < 19;
        }
        return ExpressiveGlass.resolveAutoStyle(isDay);
    }

    static String windowAnimationStyle(Context ctx) {
        return normalizeWindowAnimationStyle(prefs(ctx).getString(KEY_WINDOW_ANIM, ANIM_LIQUID_RISE));
    }

    static String normalizeWindowAnimationStyle(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return ANIM_LIQUID_RISE;
        switch (raw.toLowerCase(Locale.US)) {
            case ANIM_DEPTH_ZOOM:
                return ANIM_DEPTH_ZOOM;
            case ANIM_SIDE_SLIDE:
                return ANIM_SIDE_SLIDE;
            case ANIM_ELASTIC_POP:
                return ANIM_ELASTIC_POP;
            case ANIM_SOFT_FADE:
                return ANIM_SOFT_FADE;
            case ANIM_INSTANT_FADE:
                return ANIM_INSTANT_FADE;
            default:
                return ANIM_LIQUID_RISE;
        }
    }

    static void setWindowAnimationStyle(Context ctx, @Nullable String style) {
        String clean = normalizeWindowAnimationStyle(style);
        prefs(ctx).edit().putString(KEY_WINDOW_ANIM, clean).apply();
        bumpRevision(ctx);
    }

    static int resolveWindowAnimationStyle(Context ctx) {
        return Motion.windowAnimFromKey(windowAnimationStyle(ctx));
    }

    static String recentsAddonsMode(Context ctx) {
        return normalizeRecentsAddonsMode(prefs(ctx).getString(KEY_RECENTS_ADDONS, RECENTS_ADDONS_HIDE));
    }

    static String normalizeRecentsAddonsMode(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return RECENTS_ADDONS_HIDE;
        switch (raw.toLowerCase(Locale.US)) {
            case RECENTS_ADDONS_CARDS:
                return RECENTS_ADDONS_CARDS;
            case RECENTS_ADDONS_ALL:
                return RECENTS_ADDONS_ALL;
            default:
                return RECENTS_ADDONS_HIDE;
        }
    }

    static String nextRecentsAddonsMode(@Nullable String current) {
        switch (normalizeRecentsAddonsMode(current)) {
            case RECENTS_ADDONS_HIDE:
                return RECENTS_ADDONS_CARDS;
            case RECENTS_ADDONS_CARDS:
                return RECENTS_ADDONS_ALL;
            default:
                return RECENTS_ADDONS_HIDE;
        }
    }

    static void setRecentsAddonsMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_RECENTS_ADDONS, normalizeRecentsAddonsMode(mode)).apply();
        bumpRevision(ctx);
    }

    static boolean isUiSoundsEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_UI_SOUNDS, true);
    }

    static void setUiSoundsEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_UI_SOUNDS, on).apply();
        bumpRevision(ctx);
    }

    static boolean isOledDriftEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_OLED_DRIFT, true);
    }

    static void setOledDriftEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_OLED_DRIFT, on).apply();
        bumpRevision(ctx);
    }

    static boolean isAerial4kEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AERIAL_4K, false);
    }

    static void setAerial4kEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_AERIAL_4K, on).apply();
        bumpRevision(ctx);
    }

    static Set<String> aerialFavorites(Context ctx) {
        Set<String> s = prefs(ctx).getStringSet(KEY_AERIAL_FAVORITES, null);
        return s == null ? Collections.emptySet() : new HashSet<>(s);
    }

    static boolean isAerialFavorite(Context ctx, @Nullable String url) {
        if (url == null || url.isEmpty()) return false;
        return aerialFavorites(ctx).contains(url);
    }

    static boolean toggleAerialFavorite(Context ctx, String url) {
        Set<String> set = new HashSet<>(aerialFavorites(ctx));
        boolean added;
        if (set.contains(url)) {
            set.remove(url);
            added = false;
        } else {
            set.add(url);
            added = true;
        }
        prefs(ctx).edit().putStringSet(KEY_AERIAL_FAVORITES, set).apply();
        bumpRevision(ctx);
        return added;
    }

    static boolean isAerialFavoritesOnly(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AERIAL_FAVORITES_ONLY, false);
    }

    static void setAerialFavoritesOnly(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_AERIAL_FAVORITES_ONLY, on).apply();
        bumpRevision(ctx);
    }

    /**
     * Enables real-time per-frame Liquid Glass refraction as menus, dropdowns, and modals glide open/closed
     * (default ON on the experimental live-glass branch; compact panels always run live, large panels run live
     * whenever full-screen Home blur is off or live Aerial video is playing).
     */
    static boolean isLiveMotionRefractionEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_LIVE_MOTION_REFRACTION, true);
    }

    static void setLiveMotionRefractionEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_LIVE_MOTION_REFRACTION, on).apply();
        bumpRevision(ctx);
    }

    static boolean isCrashWatchdogEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CRASH_WATCHDOG, true);
    }

    static void setCrashWatchdogEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_CRASH_WATCHDOG, on).apply();
    }

    // ---- Continue Watching (TvContract) --------------------------------------------------------

    static boolean isWatchNextEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WATCH_NEXT, true);
    }

    static void setWatchNextEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_WATCH_NEXT, on).apply();
        bumpRevision(ctx);
    }

    static Set<String> watchNextDisabledPackages(Context ctx) {
        Set<String> s = prefs(ctx).getStringSet(KEY_WATCH_NEXT_OFF_PKGS, null);
        return s == null ? Collections.emptySet() : new HashSet<>(s);
    }

    static Set<String> watchNextOffPackages(Context ctx) {
        return watchNextDisabledPackages(ctx);
    }

    static void toggleWatchNextPackage(Context ctx, String pkg, boolean enabled) {
        Set<String> set = new HashSet<>(watchNextDisabledPackages(ctx));
        if (enabled) set.remove(pkg);
        else set.add(pkg);
        prefs(ctx).edit().putStringSet(KEY_WATCH_NEXT_OFF_PKGS, set).apply();
        bumpRevision(ctx);
    }

    static Set<String> watchNextHiddenKeys(Context ctx) {
        Set<String> s = prefs(ctx).getStringSet(KEY_WATCH_NEXT_HIDDEN, null);
        return s == null ? Collections.emptySet() : new HashSet<>(s);
    }

    static Set<String> watchNextHiddenItems(Context ctx) {
        return watchNextHiddenKeys(ctx);
    }

    static void hideWatchNextKey(Context ctx, String key) {
        Set<String> set = new HashSet<>(watchNextHiddenKeys(ctx));
        set.add(key);
        prefs(ctx).edit().putStringSet(KEY_WATCH_NEXT_HIDDEN, set).apply();
        bumpRevision(ctx);
    }

    static void hideWatchNextItem(Context ctx, String key) {
        hideWatchNextKey(ctx, key);
    }

    static void clearHiddenWatchNext(Context ctx) {
        prefs(ctx).edit().remove(KEY_WATCH_NEXT_HIDDEN).apply();
        bumpRevision(ctx);
    }

    // ---- Trending Picks (TMDB / Watchmode / Trakt / Plex / Nuvio) ------------------------------

    static String tmdbKey(Context ctx) {
        return prefs(ctx).getString(KEY_TMDB_KEY, "").trim();
    }

    static void setTmdbKey(Context ctx, @Nullable String key) {
        prefs(ctx).edit().putString(KEY_TMDB_KEY, key == null ? "" : key.trim()).apply();
        bumpRevision(ctx);
    }

    static String tmdbRegion(Context ctx) {
        String saved = prefs(ctx).getString(KEY_TMDB_REGION, "").trim().toUpperCase(Locale.ROOT);
        if (saved.length() == 2) return saved;
        String country = Locale.getDefault().getCountry();
        return (country != null && country.length() == 2) ? country.toUpperCase(Locale.ROOT) : "CZ";
    }

    static void setTmdbRegion(Context ctx, @Nullable String region) {
        String r = region == null ? "" : region.trim().toUpperCase(Locale.ROOT);
        if (r.length() != 2) r = "CZ";
        prefs(ctx).edit().putString(KEY_TMDB_REGION, r).apply();
        bumpRevision(ctx);
    }

    static String watchmodeKey(Context ctx) {
        return prefs(ctx).getString(KEY_WATCHMODE_KEY, "").trim();
    }

    static void setWatchmodeKey(Context ctx, @Nullable String key) {
        prefs(ctx).edit().putString(KEY_WATCHMODE_KEY, key == null ? "" : key.trim()).apply();
        bumpRevision(ctx);
    }

    static boolean hideAnimationPicks(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HIDE_ANIMATION, false);
    }

    static void setHideAnimationPicks(Context ctx, boolean hide) {
        prefs(ctx).edit().putBoolean(KEY_HIDE_ANIMATION, hide).apply();
        bumpRevision(ctx);
    }

    static boolean openPicksInNuvio(Context ctx) {
        return prefs(ctx).getBoolean(KEY_OPEN_IN_NUVIO, true);
    }

    static void setOpenPicksInNuvio(Context ctx, boolean nuvio) {
        prefs(ctx).edit().putBoolean(KEY_OPEN_IN_NUVIO, nuvio).apply();
        bumpRevision(ctx);
    }

    static boolean watchFromScreensaver(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WATCH_FROM_SCREENSAVER, true);
    }

    static void setWatchFromScreensaver(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_WATCH_FROM_SCREENSAVER, on).apply();
    }

    static String traktClientId(Context ctx) {
        return prefs(ctx).getString(KEY_TRAKT_CLIENT_ID, "").trim();
    }

    static void setTraktClientId(Context ctx, @Nullable String clientId) {
        prefs(ctx).edit().putString(KEY_TRAKT_CLIENT_ID, clientId == null ? "" : clientId.trim()).apply();
        bumpRevision(ctx);
    }

    static boolean isTraktSignedIn(Context ctx) {
        return !traktClientId(ctx).isEmpty() && !traktRefreshToken(ctx).isEmpty();
    }

    static String traktAccessToken(Context ctx) {
        return prefs(ctx).getString(KEY_TRAKT_ACCESS_TOKEN, "").trim();
    }

    static String traktRefreshToken(Context ctx) {
        return prefs(ctx).getString(KEY_TRAKT_REFRESH_TOKEN, "").trim();
    }

    static long traktExpiresAt(Context ctx) {
        return prefs(ctx).getLong(KEY_TRAKT_EXPIRES_AT, 0L);
    }

    static void saveTraktTokens(Context ctx, String access, String refresh, long expiresAtMs) {
        prefs(ctx).edit()
                .putString(KEY_TRAKT_ACCESS_TOKEN, access == null ? "" : access.trim())
                .putString(KEY_TRAKT_REFRESH_TOKEN, refresh == null ? "" : refresh.trim())
                .putLong(KEY_TRAKT_EXPIRES_AT, expiresAtMs)
                .apply();
        bumpRevision(ctx);
    }

    static void clearTraktTokens(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_TRAKT_ACCESS_TOKEN)
                .remove(KEY_TRAKT_REFRESH_TOKEN)
                .remove(KEY_TRAKT_EXPIRES_AT)
                .apply();
        bumpRevision(ctx);
    }

    static String plexUrl(Context ctx) {
        return prefs(ctx).getString(KEY_PLEX_URL, "").trim();
    }

    static String plexToken(Context ctx) {
        return prefs(ctx).getString(KEY_PLEX_TOKEN, "").trim();
    }

    static void setPlexConfig(Context ctx, @Nullable String url, @Nullable String token) {
        prefs(ctx).edit()
                .putString(KEY_PLEX_URL, url == null ? "" : url.trim())
                .putString(KEY_PLEX_TOKEN, token == null ? "" : token.trim())
                .apply();
        bumpRevision(ctx);
    }

    static void setPlexUrl(Context ctx, @Nullable String url) {
        prefs(ctx).edit().putString(KEY_PLEX_URL, url == null ? "" : url.trim()).apply();
        bumpRevision(ctx);
    }

    static void setPlexToken(Context ctx, @Nullable String token) {
        prefs(ctx).edit().putString(KEY_PLEX_TOKEN, token == null ? "" : token.trim()).apply();
        bumpRevision(ctx);
    }

    // ---- Home Assistant ------------------------------------------------------------------------

    static boolean isHomeAssistantEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HA_ENABLED, false)
                && !homeAssistantUrl(ctx).isEmpty()
                && !homeAssistantToken(ctx).isEmpty()
                && !homeAssistantEntities(ctx).isEmpty();
    }

    static boolean isHomeAssistantToggleOn(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HA_ENABLED, false);
    }

    static void setHomeAssistantEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_HA_ENABLED, on).apply();
        bumpRevision(ctx);
    }

    static String homeAssistantUrl(Context ctx) {
        return prefs(ctx).getString(KEY_HA_URL, "").trim();
    }

    static String homeAssistantToken(Context ctx) {
        return prefs(ctx).getString(KEY_HA_TOKEN, "").trim();
    }

    static String homeAssistantEntities(Context ctx) {
        return prefs(ctx).getString(KEY_HA_ENTITIES, "").trim();
    }

    static void setHomeAssistantUrl(Context ctx, @Nullable String url) {
        prefs(ctx).edit().putString(KEY_HA_URL, url == null ? "" : url.trim()).apply();
        bumpRevision(ctx);
    }

    static void setHomeAssistantToken(Context ctx, @Nullable String token) {
        prefs(ctx).edit().putString(KEY_HA_TOKEN, token == null ? "" : token.trim()).apply();
        bumpRevision(ctx);
    }

    static void setHomeAssistantEntities(Context ctx, @Nullable String entities) {
        prefs(ctx).edit().putString(KEY_HA_ENTITIES, entities == null ? "" : entities.trim()).apply();
        bumpRevision(ctx);
    }

    static void setHomeAssistantConfig(Context ctx, @Nullable String url, @Nullable String token,
                                       @Nullable String entities) {
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (url != null) ed.putString(KEY_HA_URL, url.trim());
        if (token != null) ed.putString(KEY_HA_TOKEN, token.trim());
        if (entities != null) ed.putString(KEY_HA_ENTITIES, entities.trim());
        if ((url != null && !url.trim().isEmpty()) && (token != null && !token.trim().isEmpty())) {
            ed.putBoolean(KEY_HA_ENABLED, true);
        }
        ed.apply();
        bumpRevision(ctx);
    }

    // ---- Immich Photo Sync ---------------------------------------------------------------------

    static boolean isImmichEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_IMMICH_ENABLED, false)
                && !immichUrl(ctx).isEmpty()
                && !immichApiKey(ctx).isEmpty();
    }

    static void setImmichEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_IMMICH_ENABLED, on).apply();
        bumpRevision(ctx);
    }

    static String immichUrl(Context ctx) {
        return prefs(ctx).getString(KEY_IMMICH_URL, "").trim();
    }

    static String immichApiKey(Context ctx) {
        return prefs(ctx).getString(KEY_IMMICH_KEY, "").trim();
    }

    static String immichKey(Context ctx) {
        return immichApiKey(ctx);
    }

    static void setImmichUrl(Context ctx, @Nullable String url) {
        prefs(ctx).edit().putString(KEY_IMMICH_URL, url == null ? "" : url.trim()).apply();
        bumpRevision(ctx);
    }

    static void setImmichKey(Context ctx, @Nullable String key) {
        prefs(ctx).edit().putString(KEY_IMMICH_KEY, key == null ? "" : key.trim()).apply();
        bumpRevision(ctx);
    }

    static String immichAlbumId(Context ctx) {
        return prefs(ctx).getString(KEY_IMMICH_ALBUM_ID, "").trim();
    }

    static String immichAlbumName(Context ctx) {
        return prefs(ctx).getString(KEY_IMMICH_ALBUM_NAME, "").trim();
    }

    static void setImmichConfig(Context ctx, @Nullable String url, @Nullable String key) {
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (url != null) ed.putString(KEY_IMMICH_URL, url.trim());
        if (key != null) ed.putString(KEY_IMMICH_KEY, key.trim());
        if (url != null && !url.trim().isEmpty() && key != null && !key.trim().isEmpty()) {
            ed.putBoolean(KEY_IMMICH_ENABLED, true);
        }
        ed.apply();
        bumpRevision(ctx);
    }

    static void setImmichAlbum(Context ctx, @Nullable String albumId, @Nullable String albumName) {
        prefs(ctx).edit()
                .putString(KEY_IMMICH_ALBUM_ID, albumId == null ? "" : albumId.trim())
                .putString(KEY_IMMICH_ALBUM_NAME, albumName == null ? "" : albumName.trim())
                .apply();
        bumpRevision(ctx);
    }

    // ---- GitHub Self-Updater -------------------------------------------------------------------

    static boolean isAutoUpdateEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_UPDATER_AUTO, false);
    }

    static void setAutoUpdateEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_UPDATER_AUTO, on).apply();
    }

    static String updaterRepo(Context ctx) {
        String r = prefs(ctx).getString(KEY_UPDATER_REPO, DEFAULT_UPDATER_REPO).trim();
        return r.isEmpty() ? DEFAULT_UPDATER_REPO : r;
    }

    static void setUpdaterRepo(Context ctx, @Nullable String repo) {
        String r = repo == null ? "" : repo.trim();
        prefs(ctx).edit().putString(KEY_UPDATER_REPO, r.isEmpty() ? DEFAULT_UPDATER_REPO : r).apply();
    }

    static void saveUpdateCheckState(Context ctx, @Nullable String latestTag,
                                     boolean launcherAvail, int addonAvailCount) {
        prefs(ctx).edit()
                .putString(KEY_UPDATER_AVAIL_TAG, latestTag == null ? "" : latestTag.trim())
                .putBoolean(KEY_UPDATER_LAUNCHER_AVAIL, launcherAvail)
                .putInt(KEY_UPDATER_ADDON_AVAIL_COUNT, Math.max(0, addonAvailCount))
                .putLong(KEY_UPDATER_LAST_CHECK_MS, System.currentTimeMillis())
                .apply();
    }

    static void clearLauncherUpdateAvailable(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_UPDATER_LAUNCHER_AVAIL, false).apply();
    }

    static String cachedUpdateTag(Context ctx) {
        return prefs(ctx).getString(KEY_UPDATER_AVAIL_TAG, "").trim();
    }

    static int cachedAddonUpdateCount(Context ctx) {
        return Math.max(0, prefs(ctx).getInt(KEY_UPDATER_ADDON_AVAIL_COUNT, 0));
    }

    static long lastUpdateCheckMs(Context ctx) {
        return prefs(ctx).getLong(KEY_UPDATER_LAST_CHECK_MS, 0L);
    }

    static boolean hasPendingUpdate(Context ctx) {
        return hasPendingUpdate(ctx, SelfUpdater.installedVersionName(ctx));
    }

    static boolean hasPendingUpdate(Context ctx, @Nullable String currentInstalledVersion) {
        SharedPreferences p = prefs(ctx);
        boolean launcherAvail = p.getBoolean(KEY_UPDATER_LAUNCHER_AVAIL, false);
        String tag = p.getString(KEY_UPDATER_AVAIL_TAG, "");
        int addonCount = Math.max(0, p.getInt(KEY_UPDATER_ADDON_AVAIL_COUNT, 0));
        return computePendingUpdate(launcherAvail, tag, currentInstalledVersion, addonCount);
    }

    /** Pure-JVM badge helper: auto-clears launcher badge once installed version catches up to cached tag. */
    static boolean computePendingUpdate(boolean launcherAvail, @Nullable String cachedTag,
                                        @Nullable String currentVersion, int addonUpdateCount) {
        if (addonUpdateCount > 0) return true;
        if (!launcherAvail || cachedTag == null || cachedTag.trim().isEmpty()) return false;
        if (currentVersion == null || currentVersion.trim().isEmpty()) return true;
        return SelfUpdater.compareVersions(cachedTag, currentVersion) > 0;
    }

    // ---- Custom Remote Button Mappings (In-App Learn Button & Phone QR) ------------------------

    static final class RemoteMapping {
        /** Key token: "scan:<int>" or "KEYCODE_..." or numeric keycode string. */
        final String keyToken;
        /** Human-readable label shown in settings UI (e.g. "Button 6 (scan 240)"). */
        final String label;
        /** Single-tap target (package, package/.Activity, action word, inputs, or empty). */
        final String tap;
        /** Double-tap target (or empty). */
        final String dbl;
        /** Hold (0.5 s) target (or empty). */
        final String hold;

        RemoteMapping(String keyToken, @Nullable String label, @Nullable String tap,
                      @Nullable String dbl, @Nullable String hold) {
            this.keyToken = keyToken == null ? "" : keyToken.trim();
            this.label = label == null ? "" : label.trim();
            this.tap = tap == null ? "" : tap.trim();
            this.dbl = dbl == null ? "" : dbl.trim();
            this.hold = hold == null ? "" : hold.trim();
        }

        boolean isEmpty() {
            return keyToken.isEmpty() || (tap.isEmpty() && dbl.isEmpty() && hold.isEmpty());
        }
    }

    static List<RemoteMapping> customRemoteMappings(Context ctx) {
        return parseRemoteMappings(prefs(ctx).getString(KEY_CUSTOM_REMOTE_KEYS, ""));
    }

    static void saveCustomRemoteMappings(Context ctx, List<RemoteMapping> list) {
        prefs(ctx).edit().putString(KEY_CUSTOM_REMOTE_KEYS, serializeRemoteMappings(list)).apply();
        bumpRevision(ctx);
        Config.invalidateCache();
    }

    static void putCustomRemoteMapping(Context ctx, RemoteMapping mapping) {
        if (mapping == null || mapping.keyToken.isEmpty()) return;
        List<RemoteMapping> list = new ArrayList<>(customRemoteMappings(ctx));
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).keyToken.equalsIgnoreCase(mapping.keyToken)) {
                idx = i;
                break;
            }
        }
        if (mapping.isEmpty()) {
            if (idx >= 0) list.remove(idx);
        } else if (idx >= 0) {
            list.set(idx, mapping);
        } else {
            list.add(mapping);
        }
        saveCustomRemoteMappings(ctx, list);
    }

    static void removeCustomRemoteMapping(Context ctx, String keyToken) {
        if (keyToken == null || keyToken.trim().isEmpty()) return;
        List<RemoteMapping> list = new ArrayList<>(customRemoteMappings(ctx));
        boolean changed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).keyToken.equalsIgnoreCase(keyToken.trim())) {
                list.remove(i);
                changed = true;
            }
        }
        if (changed) saveCustomRemoteMappings(ctx, list);
    }

    static void clearCustomRemoteMappings(Context ctx) {
        prefs(ctx).edit().remove(KEY_CUSTOM_REMOTE_KEYS).apply();
        bumpRevision(ctx);
        Config.invalidateCache();
    }

    static List<String> customAppKeyEntries(Context ctx) {
        return expandRemoteMappings(customRemoteMappings(ctx));
    }

    /** Pure-JVM expansion into RemoteKeys app_keys syntax ("key:target", "double:key:target", "hold:key:target"). */
    static List<String> expandRemoteMappings(List<RemoteMapping> mappings) {
        List<String> out = new ArrayList<>();
        if (mappings == null) return out;
        for (RemoteMapping m : mappings) {
            if (m == null || m.keyToken.isEmpty()) continue;
            if (!m.tap.isEmpty()) out.add(m.keyToken + ":" + m.tap);
            if (!m.dbl.isEmpty()) out.add("double:" + m.keyToken + ":" + m.dbl);
            if (!m.hold.isEmpty()) out.add("hold:" + m.keyToken + ":" + m.hold);
        }
        return out;
    }

    static String serializeRemoteMappings(@Nullable List<RemoteMapping> mappings) {
        if (mappings == null || mappings.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (RemoteMapping m : mappings) {
            if (m == null || m.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(escField(m.keyToken)).append('\t')
                    .append(escField(m.label)).append('\t')
                    .append(escField(m.tap)).append('\t')
                    .append(escField(m.dbl)).append('\t')
                    .append(escField(m.hold));
        }
        return sb.toString();
    }

    static List<RemoteMapping> parseRemoteMappings(@Nullable String raw) {
        List<RemoteMapping> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            String[] p = line.split("\t", -1);
            if (p.length < 5) continue;
            RemoteMapping m = new RemoteMapping(
                    unescField(p[0]), unescField(p[1]), unescField(p[2]), unescField(p[3]), unescField(p[4]));
            if (!m.isEmpty()) out.add(m);
        }
        return out;
    }

    // ---- Custom Runtime App Labels, Hidden Apps & Weather City (No Rebuild Needed) -------------

    static Map<String, String> customAppLabels(Context ctx) {
        return parseStringMap(prefs(ctx).getString(KEY_CUSTOM_APP_LABELS, ""));
    }

    static void saveCustomAppLabels(Context ctx, Map<String, String> labels) {
        prefs(ctx).edit().putString(KEY_CUSTOM_APP_LABELS, serializeStringMap(labels)).apply();
        bumpRevision(ctx);
        Config.invalidateCache();
    }

    static List<String> customHiddenApps(Context ctx) {
        return parseStringList(prefs(ctx).getString(KEY_CUSTOM_HIDDEN_APPS, ""));
    }

    static void saveCustomHiddenApps(Context ctx, List<String> packages) {
        prefs(ctx).edit().putString(KEY_CUSTOM_HIDDEN_APPS, serializeStringList(packages)).apply();
        bumpRevision(ctx);
        Config.invalidateCache();
    }

    static final String WEATHER_ADDON_LOCATION_URI = "content://io.github.sumyabazar1.weather.location/place";

    static String weatherCityOverride(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_CITY, "").trim();
    }

    static String weatherLatOverride(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_LAT, "").trim();
    }

    static String weatherLonOverride(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_LON, "").trim();
    }

    static String weatherAddonCity(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_ADDON_CITY, "").trim();
    }

    static String weatherAddonLat(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_ADDON_LAT, "").trim();
    }

    static String weatherAddonLon(Context ctx) {
        return prefs(ctx).getString(KEY_WEATHER_ADDON_LON, "").trim();
    }

    static boolean isUsingWeatherAddonLocation(Context ctx) {
        return weatherCityOverride(ctx).isEmpty()
                && weatherLatOverride(ctx).isEmpty()
                && weatherLonOverride(ctx).isEmpty()
                && !weatherAddonCity(ctx).isEmpty()
                && !weatherAddonLat(ctx).isEmpty()
                && !weatherAddonLon(ctx).isEmpty();
    }

    static String weatherCity(Context ctx) {
        String custom = weatherCityOverride(ctx);
        if (!custom.isEmpty()) return custom;
        String synced = weatherAddonCity(ctx);
        if (!synced.isEmpty()) return synced;
        try { return ctx.getString(R.string.weather_city).trim(); } catch (RuntimeException ignored) { return ""; }
    }

    static String weatherLatitude(Context ctx) {
        String custom = weatherLatOverride(ctx);
        if (!custom.isEmpty()) return custom;
        if (weatherCityOverride(ctx).isEmpty()) {
            String synced = weatherAddonLat(ctx);
            if (!synced.isEmpty()) return synced;
        }
        try { return ctx.getString(R.string.latitude).trim(); } catch (RuntimeException ignored) { return ""; }
    }

    static String weatherLongitude(Context ctx) {
        String custom = weatherLonOverride(ctx);
        if (!custom.isEmpty()) return custom;
        if (weatherCityOverride(ctx).isEmpty()) {
            String synced = weatherAddonLon(ctx);
            if (!synced.isEmpty()) return synced;
        }
        try { return ctx.getString(R.string.longitude).trim(); } catch (RuntimeException ignored) { return ""; }
    }

    static void setWeatherLocation(Context ctx, @Nullable String city, @Nullable String lat, @Nullable String lon) {
        prefs(ctx).edit()
                .putString(KEY_WEATHER_CITY, city == null ? "" : city.trim())
                .putString(KEY_WEATHER_LAT, lat == null ? "" : lat.trim())
                .putString(KEY_WEATHER_LON, lon == null ? "" : lon.trim())
                .apply();
        bumpRevision(ctx);
    }

    static void clearWeatherLocationOverride(Context ctx, boolean clearAddonCache) {
        SharedPreferences.Editor ed = prefs(ctx).edit()
                .remove(KEY_WEATHER_CITY)
                .remove(KEY_WEATHER_LAT)
                .remove(KEY_WEATHER_LON);
        if (clearAddonCache) {
            ed.remove(KEY_WEATHER_ADDON_CITY)
                    .remove(KEY_WEATHER_ADDON_LAT)
                    .remove(KEY_WEATHER_ADDON_LON);
        }
        ed.apply();
        bumpRevision(ctx);
    }

    /**
     * Queries the optional Weather add-on's read-only ContentProvider for its currently configured city
     * and coordinates, caching them locally so screensaver/solar features stay in sync automatically.
     * Safe to invoke off the UI thread; returns the synced city name or {@code null} when unavailable.
     */
    @Nullable
    static String syncFromWeatherAddon(Context ctx) {
        if (ctx == null) return null;
        try (Cursor c = ctx.getContentResolver().query(
                Uri.parse(WEATHER_ADDON_LOCATION_URI), null, null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            int idxName = c.getColumnIndex("name");
            int idxLat = c.getColumnIndex("lat");
            int idxLon = c.getColumnIndex("lon");
            if (idxName < 0 || idxLat < 0 || idxLon < 0) return null;
            String name = c.getString(idxName);
            double lat = c.getDouble(idxLat);
            double lon = c.getDouble(idxLon);
            if (name == null) return null;
            name = name.trim();
            if (name.isEmpty() || Double.isNaN(lat) || Double.isInfinite(lat)
                    || Double.isNaN(lon) || Double.isInfinite(lon)
                    || lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
                return null;
            }
            String latStr = String.format(Locale.ROOT, "%.4f", lat);
            String lonStr = String.format(Locale.ROOT, "%.4f", lon);
            if (!name.equals(weatherAddonCity(ctx))
                    || !latStr.equals(weatherAddonLat(ctx))
                    || !lonStr.equals(weatherAddonLon(ctx))) {
                prefs(ctx).edit()
                        .putString(KEY_WEATHER_ADDON_CITY, name)
                        .putString(KEY_WEATHER_ADDON_LAT, latStr)
                        .putString(KEY_WEATHER_ADDON_LON, lonStr)
                        .apply();
                bumpRevision(ctx);
            }
            return name;
        } catch (Exception ignored) {
            return null;
        }
    }

    static boolean isValidCoordinate(@Nullable String raw, double min, double max) {
        if (raw == null) return false;
        String s = raw.trim();
        if (s.isEmpty()) return false;
        try {
            double v = Double.parseDouble(s);
            return !Double.isNaN(v) && !Double.isInfinite(v) && v >= min && v <= max;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static String serializeStringMap(@Nullable Map<String, String> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            String k = e.getKey() == null ? "" : e.getKey().trim();
            String v = e.getValue() == null ? "" : e.getValue().trim();
            if (k.isEmpty() || v.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(escField(k)).append('\t').append(escField(v));
        }
        return sb.toString();
    }

    static Map<String, String> parseStringMap(@Nullable String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            String k = unescField(line.substring(0, tab)).trim();
            String v = unescField(line.substring(tab + 1)).trim();
            if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
        }
        return out;
    }

    static String serializeStringList(@Nullable List<String> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new HashSet<>();
        for (String item : list) {
            String s = item == null ? "" : item.trim();
            if (s.isEmpty() || !seen.add(s)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(escField(s));
        }
        return sb.toString();
    }

    static List<String> parseStringList(@Nullable String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            String s = unescField(line).trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    private static String escField(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "");
    }

    private static String unescField(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 't') out.append('\t');
                else if (n == 'n') out.append('\n');
                else out.append(n);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    // ---- Default Home & Accessibility Redirect -------------------------------------------------

    private static final String[] PREFERRED_STOCK_LAUNCHERS = {
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
            "com.mitv.tvhome",
            "com.droidlogic.mboxlauncher",
            "com.tianci.movieplatform",
            "com.heytap.tv.launcher",
            "com.amazon.tv.launcher",
    };

    static boolean isHomeRedirectEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HOME_REDIRECT_A11Y, false);
    }

    static void setHomeRedirectEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_HOME_REDIRECT_A11Y, on).apply();
        bumpRevision(ctx);
    }

    static String lastStockLauncher(Context ctx) {
        String v = prefs(ctx).getString(KEY_LAST_STOCK_LAUNCHER, "");
        return v == null ? "" : v.trim();
    }

    static void setLastStockLauncher(Context ctx, @Nullable String pkg) {
        String clean = pkg == null ? "" : pkg.trim();
        prefs(ctx).edit().putString(KEY_LAST_STOCK_LAUNCHER, clean).apply();
    }

    /** True when Android's default HOME activity currently resolves to Matcher. */
    static boolean isMatcherDefaultHome(Context ctx) {
        try {
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                    PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null
                    && ctx.getPackageName().equals(ri.activityInfo.packageName);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /**
     * Auto-detects the device's stock TV launcher package using PackageManager (zero ADB needed),
     * covering standard CATEGORY_HOME and Coocaa vendor home categories.
     */
    static String detectStockLauncherPackage(Context ctx) {
        String saved = lastStockLauncher(ctx);
        if (!saved.isEmpty() && !saved.equals(ctx.getPackageName())) return saved;
        List<String> found = new ArrayList<>();
        PackageManager pm = ctx.getPackageManager();
        for (String cat : HomeKeyService.STOCK_HOME_CATEGORIES) {
            try {
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(cat);
                List<ResolveInfo> list = pm.queryIntentActivities(home, PackageManager.MATCH_DISABLED_COMPONENTS);
                if (list != null) {
                    for (ResolveInfo ri : list) {
                        if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                            found.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        return pickStockLauncherCandidate(found, ctx.getPackageName());
    }

    /** Pure JVM helper: selects the best stock launcher candidate from queried HOME packages. */
    static String pickStockLauncherCandidate(@Nullable List<String> candidates, @Nullable String ownPackage) {
        if (candidates == null || candidates.isEmpty()) return "";
        String own = ownPackage == null ? "" : ownPackage;
        Set<String> cleaned = new HashSet<>();
        List<String> ordered = new ArrayList<>();
        for (String raw : candidates) {
            if (raw == null) continue;
            String pkg = raw.trim();
            if (pkg.isEmpty() || pkg.equals(own) || pkg.equals("android")
                    || pkg.equals("com.google.android.tungsten.setupwraith")) {
                continue;
            }
            if (cleaned.add(pkg)) ordered.add(pkg);
        }
        for (String preferred : PREFERRED_STOCK_LAUNCHERS) {
            if (cleaned.contains(preferred)) return preferred;
        }
        return ordered.isEmpty() ? "" : ordered.get(0);
    }

    /** Pure JVM URL validator: allows plain http:// ONLY on private LAN hosts; public hosts require https://. */
    static boolean isAllowedServerUrl(@Nullable String rawUrl) {
        if (rawUrl == null) return false;
        String u = rawUrl.trim();
        if (u.isEmpty()) return false;
        String lower = u.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://")) return u.length() > 8;
        if (!lower.startsWith("http://")) return false;
        String host = extractHost(u);
        return isPrivateLanHost(host);
    }

    static String extractHost(@Nullable String rawUrl) {
        if (rawUrl == null) return "";
        String s = rawUrl.trim();
        int schemeEnd = s.indexOf("://");
        if (schemeEnd >= 0) s = s.substring(schemeEnd + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int at = s.lastIndexOf('@');
        if (at >= 0) s = s.substring(at + 1);
        if (s.startsWith("[")) {
            int close = s.indexOf(']');
            return close > 0 ? s.substring(1, close).toLowerCase(Locale.ROOT) : "";
        }
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        return s.trim().toLowerCase(Locale.ROOT);
    }

    static boolean isPrivateLanHost(@Nullable String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.equals("localhost") || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) {
            return true;
        }
        String[] parts = h.split("\\.");
        if (parts.length != 4) return false;
        try {
            int a = Integer.parseInt(parts[0]);
            int b = Integer.parseInt(parts[1]);
            int c = Integer.parseInt(parts[2]);
            int d = Integer.parseInt(parts[3]);
            if (a < 0 || a > 255 || b < 0 || b > 255 || c < 0 || c > 255 || d < 0 || d > 255) return false;
            if (a == 10 || a == 127) return true;
            if (a == 192 && b == 168) return true;
            return a == 172 && b >= 16 && b <= 31;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
