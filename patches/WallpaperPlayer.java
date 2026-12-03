package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Displays and rotates a theme's local wallpaper images while Home is visible. */
final class WallpaperPlayer {
    private final Context appContext;
    private final FrameLayout root;
    private final FrameLayout imageHost;
    private final ImageView image;
    private int backgroundColor;
    private boolean wallpaperEnabled;
    private boolean picsumWallpaper;
    private boolean aerialWallpaper;
    private final List<File> files;
    private long interval;
    private String order;
    private final SharedPreferences preferences;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final int width;
    /** config wallpaper_true_color: ARGB_8888 instead of RGB_565. */
    private Bitmap.Config bitmapConfig;
    private final int height;
    /** wallpaper_dim as an ARGB black, painted into each picture once instead of a full-screen shade view. */
    private int dimColor;
    /** Cinematic scrim opacity (0..255) baked directly into decoded wallpaper to eliminate a full-screen overdraw pass. */
    private int scrimAlpha;
    private final boolean rtl;
    /** The picture on screen, released once the next one has been drawn. */
    private Bitmap current;
    /** 160x90 pre-blurred vibrant snapshot of the active wallpaper for frosted glass UI elements. */
    private Bitmap blurredCurrent;
    /** 480x270 crisp scaled wallpaper for AGSL Liquid Glass edge refraction. */
    private Bitmap sharpCurrent;
    private File displayedFile;
    private long displayedStamp = -1L;
    private boolean sharpCrispMode;
    private boolean imageAttached;
    private Runnable onWallpaperChanged;
    private Runnable onLiveVideoFrame;
    private boolean active;
    private boolean homeStopped;
    private boolean aerialSuspended;
    private boolean closed;
    private boolean loading;

    // Live Apple TV Aerial video wallpaper state (zero-alloc double-buffered live Liquid Glass refraction)
    private static final int AERIAL_SAMPLE_W = 360;
    private static final int AERIAL_SAMPLE_H = 202;
    private static final long AERIAL_SAMPLE_INTERVAL_MS = 68L; // ~14.7 Hz silky slow-motion sampling
    private static final long AERIAL_SEED_INTERVAL_MS = 1800L;
    private static final ExecutorService AERIAL_RELEASE_EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextureView aerialVideoView;
    private View aerialScrimView;
    private Surface aerialSurface;
    private MediaPlayer aerialPlayer;
    private String currentAerialUrl;
    private boolean aerialVideoActive;
    private boolean aerialForce1080pFallback;
    private int aerialRetryCount;
    private boolean lastAerial4kPref;
    private boolean lastAerialFavOnlyPref;
    private final Matrix aerialMatrix = new Matrix();
    private final AtomicBoolean aerialSampleBusy = new AtomicBoolean(false);
    private int aerialBufSlot;
    private long lastAerialSampleMs;
    private long lastAerialSeedMs;
    private Bitmap[] aerialSharpBufs;
    private Bitmap[] aerialBlurBufs;
    private int[] aerialPxScratch;
    private int[] aerialTmpScratch;
    private String displayed = "";
    /** wallpaper_captions: the shown picture's name from wallpapers/captions.txt; null when off or there are none. */
    private TextView caption;
    private Map<String, String> names;
    /** The grid is scrolled away from the dock, so the caption is faded out (scrolledAway). */
    private boolean captionAway;
    /** wallpaper_moods: the collection's groups by time of day; empty rotates through all of it. */
    private Map<String, Set<String>> moods;
    /** config.xml latitude and longitude for the sun's times, and today's {sunrise, sunset} once worked out. */
    private String latitude, longitude;
    private LocalDate sunDay;
    private int[] sun;

    WallpaperPlayer(Context context, FrameLayout root, Config config) {
        this(context, root, root, config);
    }

    WallpaperPlayer(Context context, FrameLayout root, FrameLayout imageHost, Config config) {
        this.appContext = context.getApplicationContext();
        this.root = root;
        this.imageHost = imageHost != null ? imageHost : root;
        backgroundColor = config.backgroundColor;
        wallpaperEnabled = config.wallpaperEnabled;
        picsumWallpaper = config.picsumWallpaper;
        aerialWallpaper = config.aerialWallpaper;
        lastAerial4kPref = FeaturePrefs.isAerial4kEnabled(appContext);
        lastAerialFavOnlyPref = FeaturePrefs.isAerialFavoritesOnly(appContext);
        files = new ArrayList<>(config.wallpapers);
        interval = picsumWallpaper
                ? PicsumWallpapers.effectiveIntervalMs(config.wallpaperRotationMinutes)
                : config.wallpaperRotationMinutes * 60_000L;
        bitmapConfig = config.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        // The dim & scrim are painted into the picture once on decode, eliminating full-screen overdraw layers.
        dimColor = config.wallpaperDim > 0 ? (config.wallpaperDim * 255 / 100) << 24 : 0;
        scrimAlpha = config.cinematicHome && config.cinematicScrim > 0
                ? Math.min(255, config.cinematicScrim * 255 / 100) : 0;
        rtl = context.getResources().getBoolean(R.bool.rtl_menu_bar);
        order = config.wallpaperOrder;
        preferences = context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        moods = config.wallpaperMoods;
        latitude = moods.isEmpty() ? "" : FeaturePrefs.weatherLatitude(context);
        longitude = moods.isEmpty() ? "" : FeaturePrefs.weatherLongitude(context);
        // Playback state belongs to one collection. Changing the collection starts from its first
        // picture instead of resuming a filename that belonged to the previous one.
        String collection = collectionKey(files);
        if (!collection.equals(preferences.getString("collection", ""))) {
            preferences.edit().putString("collection", collection)
                    .remove("image").remove("changed").apply();
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        width = metrics.widthPixels;
        height = metrics.heightPixels;
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        names = config.wallpaperCaptions && config.wallpaperEnabled && !picsumWallpaper && !aerialWallpaper && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        caption = names.isEmpty() ? null : makeCaption(context, root);
        if (wallpaperEnabled && aerialWallpaper) {
            ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
            ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
            root.setBackgroundColor(backgroundColor);
            ensureAerialAttached();
        } else if (wallpaperEnabled && !files.isEmpty()) {
            ensureImageAttached();
            showFirst();
        } else {
            // Explicitly clear static refraction & seed when "No wallpaper" is active so Dock & Top Pills
            // never keep stale optical reflections from the previously displayed wallpaper!
            ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
            ExpressiveGlass.clearHomeAerialLiveBackdrop();
            ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
            root.setBackgroundColor(backgroundColor);
            if (wallpaperEnabled && picsumWallpaper) {
                ensureImageAttached();
                fetchPicsumAsync(false);
            }
        }
    }

    private void ensureImageAttached() {
        if (imageAttached) return;
        imageAttached = true;
        imageHost.addView(image, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /**
     * Zero-flicker Tier 1 live wallpaper hot-reload (called by MainActivity onResume without recreate()).
     * Smoothly transitions between local wallpapers, Picsum web photos, uploaded QR wallpapers, and
     * "No wallpaper" while keeping static ExpressiveGlass refraction and dynamic seed 100% consistent.
     */
    void reloadFromConfig(Config config) {
        if (closed) return;
        int newBg = config.backgroundColor;
        boolean newEnabled = config.wallpaperEnabled;
        boolean newPicsum = config.picsumWallpaper;
        boolean newAerial = config.aerialWallpaper;
        int newDim = config.wallpaperDim > 0 ? (config.wallpaperDim * 255 / 100) << 24 : 0;
        int newScrim = config.cinematicHome && config.cinematicScrim > 0
                ? Math.min(255, config.cinematicScrim * 255 / 100) : 0;
        Bitmap.Config newBmpCfg = config.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        long newInterval = newPicsum
                ? PicsumWallpapers.effectiveIntervalMs(config.wallpaperRotationMinutes)
                : config.wallpaperRotationMinutes * 60_000L;

        boolean visualConfigChanged = newBg != backgroundColor || newDim != dimColor
                || newScrim != scrimAlpha || newBmpCfg != bitmapConfig
                || newEnabled != wallpaperEnabled || newPicsum != picsumWallpaper
                || newAerial != aerialWallpaper;

        String oldKey = collectionKey(files);
        String newKey = collectionKey(config.wallpapers);
        boolean collectionChanged = !oldKey.equals(newKey);

        backgroundColor = newBg;
        wallpaperEnabled = newEnabled;
        picsumWallpaper = newPicsum;
        aerialWallpaper = newAerial;
        dimColor = newDim;
        scrimAlpha = newScrim;
        bitmapConfig = newBmpCfg;
        interval = newInterval;
        order = config.wallpaperOrder;
        moods = config.wallpaperMoods;
        latitude = moods.isEmpty() ? "" : FeaturePrefs.weatherLatitude(appContext);
        longitude = moods.isEmpty() ? "" : FeaturePrefs.weatherLongitude(appContext);
        sunDay = null;

        files.clear();
        files.addAll(config.wallpapers);
        if (collectionChanged) {
            preferences.edit().putString("collection", newKey)
                    .remove("image").remove("changed").apply();
        }
        names = config.wallpaperCaptions && wallpaperEnabled && !picsumWallpaper && !aerialWallpaper && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        if (caption != null && names.isEmpty()) caption.setAlpha(0f);

        if (!wallpaperEnabled) {
            teardownAerialLive();
            clearWallpaperLive();
            return;
        }
        if (aerialWallpaper) {
            // Clear static bitmap underneath so Aerial TextureView renders unobstructed with clean scrim.
            if (current != null) {
                Bitmap old = current;
                current = null;
                displayedFile = null;
                displayedStamp = -1L;
                displayed = "";
                image.animate().cancel();
                image.setImageDrawable(null);
                if (!old.isRecycled()) image.postDelayed(old::recycle, 350);
            }
            ensureAerialAttached();
            updateAerialScrimDrawable();
            if (!homeStopped && !aerialSuspended && aerialPlayer == null && aerialSurface != null) {
                aerialRetryCount = 0;
                startNextAerial();
            }
            return;
        }
        teardownAerialLive();
        ensureImageAttached();
        if (picsumWallpaper) {
            File cur = PicsumWallpapers.currentFile(appContext);
            if (cur.isFile() && cur.length() > 0) {
                long stamp = fileStamp(cur);
                if (visualConfigChanged || current == null || !cur.equals(displayedFile) || stamp != displayedStamp) {
                    decodeAndCrossfadeAsync(cur, true);
                }
                if (PicsumWallpapers.isRefreshDue(appContext, interval)) {
                    fetchPicsumAsync(false);
                }
            } else {
                clearWallpaperLive();
                fetchPicsumAsync(false);
            }
            return;
        }
        if (files.isEmpty()) {
            clearWallpaperLive();
            return;
        }
        File target = displayedFile != null && files.contains(displayedFile) && !visualConfigChanged
                && fileStamp(displayedFile) == displayedStamp
                ? null
                : pickInitialTarget();
        if (target != null) {
            decodeAndCrossfadeAsync(target, true);
        }
    }

    /** Explicitly downloads a brand-new Picsum.photos 1920x1080 photo and crossfades it onto Home. */
    void forceRefreshPicsum() {
        if (closed || !wallpaperEnabled || !picsumWallpaper) return;
        ensureImageAttached();
        fetchPicsumAsync(true);
    }

    private File pickInitialTarget() {
        String previous = preferences.getString("image", "");
        List<File> playable = playable();
        File first = WallpaperRotation.find(playable, previous);
        if (first == null) first = WallpaperRotation.pick(playable, previous, order, random);
        return first;
    }

    private void clearWallpaperLive() {
        loading = false;
        Bitmap old = current;
        current = null;
        blurredCurrent = null;
        sharpCurrent = null;
        displayedFile = null;
        displayedStamp = -1L;
        displayed = "";
        ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
        ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
        root.setBackgroundColor(backgroundColor);
        if (caption != null) caption.setAlpha(0f);
        image.animate().cancel();
        image.setImageDrawable(null);
        image.setAlpha(1f);
        if (onWallpaperChanged != null) onWallpaperChanged.run();
        if (old != null && !old.isRecycled()) image.postDelayed(old::recycle, 350);
    }

    private void decodeAndCrossfadeAsync(File next, boolean crossfade) {
        if (closed || next == null) return;
        final boolean crisp = ExpressiveGlass.wantsCrispBackdrop();
        final long expectedStamp = fileStamp(next);
        loading = true;
        decoder.execute(() -> {
            DecodedWallpaper decoded = decode(next, crisp);
            root.post(() -> {
                loading = false;
                if (closed || !wallpaperEnabled) {
                    if (decoded != null) decoded.recycle();
                    return;
                }
                if (decoded == null) {
                    files.remove(next);
                    if (files.isEmpty() && !picsumWallpaper) clearWallpaperLive();
                    return;
                }
                displayedFile = next;
                displayedStamp = expectedStamp;
                sharpCrispMode = crisp;
                displayed = next.getName();
                showWithOptionalCrossfade(decoded, crossfade);
                showCaption(true);
                preferences.edit().putString("image", displayed)
                        .putLong("changed", System.currentTimeMillis()).apply();
            });
        });
    }

    private void fetchPicsumAsync(boolean force) {
        if (closed || !wallpaperEnabled || !picsumWallpaper) return;
        if (!force && !PicsumWallpapers.isRefreshDue(appContext, interval)) return;
        PicsumWallpapers.fetchFreshAsync(appContext, file -> {
            if (closed || !wallpaperEnabled || !picsumWallpaper || file == null || !file.isFile()) return;
            files.clear();
            files.add(file);
            Config.invalidateCache();
            decodeAndCrossfadeAsync(file, true);
        });
    }

    private static long fileStamp(File f) {
        return f != null && f.isFile() ? (f.lastModified() * 31L) ^ f.length() : -1L;
    }

    /**
     * The picture Home opens with is decoded right here, on the main thread, as the single wallpaper always was:
     * Home's first frame already has it instead of drawing the plain colour and the picture popping in later.
     * Only the later changes of a rotation decode in the background.
     */
    private void showFirst() {
        String previous = preferences.getString("image", "");
        List<File> playable = playable();
        File first = WallpaperRotation.find(playable, previous);
        if (first == null) first = WallpaperRotation.pick(playable, previous, order, random);
        boolean crisp = ExpressiveGlass.wantsCrispBackdrop();
        while (first != null) {
            DecodedWallpaper decoded = decode(first, crisp);
            if (decoded != null) {
                displayedFile = first;
                displayedStamp = fileStamp(first);
                sharpCrispMode = crisp;
                show(decoded);
                // The picture covers the whole screen: the root's plain colour under it is overdraw.
                root.setBackground(null);
                displayed = first.getName();
                showCaption(false);
                if (!displayed.equals(previous)) {
                    preferences.edit().putString("image", displayed)
                            .putLong("changed", System.currentTimeMillis()).apply();
                }
                return;
            }
            files.remove(first);   // unreadable or over 4K: try another, or keep the plain colour
            playable = playable();
            first = WallpaperRotation.pick(playable, previous, order, random);
        }
        // Every candidate failed to decode: ensure stale static refraction from any prior wallpaper is cleared.
        ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
        ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
        root.setBackgroundColor(backgroundColor);
    }

    /**
     * Re-decodes the active wallpaper's 960x540 uSharp backdrop off-thread when the user toggles
     * sharp-Home mode so Dock, top-right circular pills, and Liquid Clock immediately match.
     */
    void refreshSharpnessIfNeeded(boolean crisp) {
        if (closed || current == null || displayedFile == null || sharpCrispMode == crisp) return;
        final File target = displayedFile;
        decoder.execute(() -> {
            DecodedWallpaper decoded = decode(target, crisp);
            root.post(() -> {
                if (closed || !target.equals(displayedFile) || sharpCrispMode == crisp) {
                    if (decoded != null) decoded.recycle();
                    return;
                }
                if (decoded == null) return;
                sharpCrispMode = crisp;
                show(decoded);
            });
        });
    }

    void start() {
        active = true;
        homeStopped = false;
        if (aerialWallpaper && wallpaperEnabled && !closed) {
            ensureAerialAttached();
            refreshAerialQualityIfChanged();
            if (!aerialSuspended && aerialPlayer == null && aerialVideoView != null && aerialVideoView.isAvailable()) {
                if (aerialSurface == null && aerialVideoView.getSurfaceTexture() != null) {
                    aerialSurface = new Surface(aerialVideoView.getSurfaceTexture());
                }
                if (aerialSurface != null) {
                    aerialRetryCount = 0;
                    startNextAerial();
                }
            }
            return;
        }
        update();
    }

    void stop() {
        active = false;
        // Keep Aerial MediaPlayer running across onPause() while translucent Launcher modals/menus are open
        // above Home; full-screen apps trigger onHomeStopped() (onStop) which releases the HW decoder cleanly.
    }

    /** Called from MainActivity.onStop() when Home is fully covered by an opaque app (frees HW decoder + RAM). */
    void onHomeStopped() {
        homeStopped = true;
        active = false;
        if (aerialPlayer != null) {
            mainHandler.removeCallbacks(aerialRetryTask);
            stopAerialPlayerAsync(false, null);
        }
    }

    /** Suspends Home Aerial immediately before ClockScene starts its own Aerial player (prevents HW decoder clash). */
    void suspendForScreensaver(boolean suspended) {
        if (aerialSuspended == suspended) return;
        aerialSuspended = suspended;
        if (suspended) {
            mainHandler.removeCallbacks(aerialRetryTask);
            stopAerialPlayerAsync(false, null);
        } else if (!closed && !homeStopped && aerialWallpaper && wallpaperEnabled
                && aerialPlayer == null && aerialVideoView != null && aerialVideoView.isAvailable()) {
            if (aerialSurface == null && aerialVideoView.getSurfaceTexture() != null) {
                aerialSurface = new Surface(aerialVideoView.getSurfaceTexture());
            }
            if (aerialSurface != null) {
                aerialRetryCount = 0;
                startNextAerial();
            }
        }
    }

    /** Advances immediately to the next Apple TV Aerial clip on Home with a smooth cross-fade. */
    void skipAerial() {
        if (closed || !aerialWallpaper || !wallpaperEnabled || aerialSuspended || aerialSurface == null) return;
        aerialRetryCount = 0;
        if (aerialVideoView != null) {
            aerialVideoView.animate().cancel();
            aerialVideoView.animate().alpha(0.18f).setDuration(240L)
                    .withEndAction(() -> {
                        if (!closed && aerialWallpaper && !aerialSuspended && !homeStopped) startNextAerial();
                    }).start();
        } else {
            startNextAerial();
        }
    }

    /** Restarts Home Aerial immediately if the user changed 4K/1080p or Favorites-only while Aerial is running. */
    void refreshAerialQualityIfChanged() {
        boolean want4k = FeaturePrefs.isAerial4kEnabled(appContext);
        boolean wantFav = FeaturePrefs.isAerialFavoritesOnly(appContext);
        boolean changed = want4k != lastAerial4kPref || wantFav != lastAerialFavOnlyPref;
        lastAerial4kPref = want4k;
        lastAerialFavOnlyPref = wantFav;
        if (changed && aerialWallpaper && wallpaperEnabled && !closed && !homeStopped && !aerialSuspended
                && aerialSurface != null) {
            aerialForce1080pFallback = false;
            skipAerial();
        }
    }

    boolean isAerialActive() {
        return aerialWallpaper && wallpaperEnabled && !closed && !homeStopped && !aerialSuspended;
    }

    boolean isAerialVideoRendering() {
        return isAerialActive() && aerialVideoActive;
    }

    Bitmap blurred() {
        return blurredCurrent;
    }

    /** True when a decoded wallpaper or active Aerial video (with readability scrim) is active on screen. */
    boolean hasActiveWallpaper() {
        return current != null || (aerialWallpaper && wallpaperEnabled);
    }

    void setOnWallpaperChanged(Runnable listener) {
        onWallpaperChanged = listener;
    }

    void setOnLiveVideoFrame(Runnable listener) {
        onLiveVideoFrame = listener;
    }

    /** Drops the wallpaper texture when Home is hidden and Android asks the process to free memory. */
    void releaseForMemoryPressure() {
        if (aerialPlayer != null || aerialSharpBufs != null) {
            mainHandler.removeCallbacks(aerialRetryTask);
            stopAerialPlayerAsync(false, null);
            aerialVideoActive = false;
            ExpressiveGlass.clearHomeAerialLiveBackdrop();
            releaseAerialSampleBuffers();
        }
        if (current == null && blurredCurrent == null && sharpCurrent == null) return;
        image.setImageDrawable(null);
        // The renderer may still have a queued frame that references this hardware bitmap. Drop our references and
        // let Android reclaim its native buffer after rendering releases it instead of recycling it mid-frame.
        current = null;
        blurredCurrent = null;
        sharpCurrent = null;
        displayedFile = null;
        ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
        displayed = "";
        root.setBackgroundColor(backgroundColor);
    }

    /** The pictures the rotation picks from now: calendar holiday/season + time-of-day group, or the whole collection. */
    private List<File> playable() {
        if (moods.isEmpty()) return files;
        LocalDateTime now = LocalDateTime.now();
        if (!now.toLocalDate().equals(sunDay)) {
            sunDay = now.toLocalDate();
            sun = WallpaperMood.sun(sunDay, latitude, longitude, ZoneId.systemDefault());
        }
        return WallpaperMood.select(files, moods, sunDay,
                WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    void close() {
        active = false;
        homeStopped = true;
        closed = true;
        mainHandler.removeCallbacksAndMessages(null);
        teardownAerialLive();
        decoder.shutdownNow();
    }

    // ---- Apple TV Aerial Live Home Video Engine --------------------------------------------------

    private final Runnable aerialRetryTask = () -> {
        if (!closed && aerialWallpaper && wallpaperEnabled && !homeStopped && !aerialSuspended && aerialSurface != null) {
            startNextAerial();
        }
    };

    private void ensureAerialAttached() {
        if (aerialVideoView != null) return;
        TextureView tv = new TextureView(appContext);
        tv.setAlpha(0f);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                releaseAerialSurface();
                aerialSurface = new Surface(st);
                if (!closed && aerialWallpaper && wallpaperEnabled && !homeStopped && !aerialSuspended) {
                    aerialRetryCount = 0;
                    startNextAerial();
                }
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                if (aerialPlayer != null) {
                    applyAerialCenterCrop(aerialPlayer.getVideoWidth(), aerialPlayer.getVideoHeight());
                }
            }
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                stopAerialPlayerAsync(true, st);
                return false;
            }
            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
                sampleAerialFrameForGlass();
            }
        });
        View scrim = new View(appContext);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setAlpha(0f);
        aerialVideoView = tv;
        aerialScrimView = scrim;
        updateAerialScrimDrawable();
        imageHost.addView(tv, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        imageHost.addView(scrim, 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void updateAerialScrimDrawable() {
        if (aerialScrimView == null) return;
        int dimA = (dimColor >>> 24) & 0xFF;
        int topA = Math.min(0xB8, Math.max(0x38, dimA + 0x1E));
        int midA = Math.min(0x88, Math.max(0x16, dimA));
        int botA = Math.min(0xC8, Math.max(0x46, dimA + Math.round(scrimAlpha * 0.55f)));
        aerialScrimView.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topA << 24, midA << 24, botA << 24}));
    }

    private void teardownAerialLive() {
        mainHandler.removeCallbacks(aerialRetryTask);
        aerialVideoActive = false;
        stopAerialPlayerAsync(true, null);
        ExpressiveGlass.clearHomeAerialLiveBackdrop();
        if (aerialVideoView != null) {
            aerialVideoView.animate().cancel();
            aerialVideoView.setSurfaceTextureListener(null);
            imageHost.removeView(aerialVideoView);
            aerialVideoView = null;
        }
        if (aerialScrimView != null) {
            aerialScrimView.animate().cancel();
            imageHost.removeView(aerialScrimView);
            aerialScrimView = null;
        }
        releaseAerialSampleBuffers();
    }

    private void ensureAerialSampleBuffers() {
        if (aerialSharpBufs != null && aerialBlurBufs != null) return;
        try {
            aerialSharpBufs = new Bitmap[]{
                    Bitmap.createBitmap(AERIAL_SAMPLE_W, AERIAL_SAMPLE_H, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(AERIAL_SAMPLE_W, AERIAL_SAMPLE_H, Bitmap.Config.ARGB_8888)
            };
            aerialBlurBufs = new Bitmap[]{
                    Bitmap.createBitmap(AERIAL_SAMPLE_W, AERIAL_SAMPLE_H, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(AERIAL_SAMPLE_W, AERIAL_SAMPLE_H, Bitmap.Config.ARGB_8888)
            };
            int n = AERIAL_SAMPLE_W * AERIAL_SAMPLE_H;
            aerialPxScratch = new int[n];
            aerialTmpScratch = new int[n];
        } catch (OutOfMemoryError ignored) {
            aerialSharpBufs = null;
            aerialBlurBufs = null;
        }
    }

    private void releaseAerialSampleBuffers() {
        final Bitmap[] sharpToFree = aerialSharpBufs;
        final Bitmap[] blurToFree = aerialBlurBufs;
        aerialSharpBufs = null;
        aerialBlurBufs = null;
        aerialPxScratch = null;
        aerialTmpScratch = null;
        if (sharpToFree != null || blurToFree != null) {
            ExpressiveGlass.runOnRefractThread(() -> {
                if (sharpToFree != null) {
                    for (Bitmap b : sharpToFree) if (b != null && !b.isRecycled()) b.recycle();
                }
                if (blurToFree != null) {
                    for (Bitmap b : blurToFree) if (b != null && !b.isRecycled()) b.recycle();
                }
            });
        }
    }

    private boolean isNightNowForAerial() {
        LocalDateTime now = LocalDateTime.now();
        int minute = now.getHour() * 60 + now.getMinute();
        String lat = FeaturePrefs.weatherLatitude(appContext);
        String lon = FeaturePrefs.weatherLongitude(appContext);
        if (!TextUtils.isEmpty(lat) && !TextUtils.isEmpty(lon)) {
            int[] sunTimes = WallpaperMood.sun(now.toLocalDate(), lat, lon, ZoneId.systemDefault());
            return minute < sunTimes[0] || minute >= sunTimes[1];
        }
        return minute < 7 * 60 || minute >= 19 * 60;
    }

    private void startNextAerial() {
        if (closed || !aerialWallpaper || !wallpaperEnabled || homeStopped || aerialSuspended || aerialSurface == null) {
            return;
        }
        stopAerialPlayerAsync(false, null);
        AerialCatalog.Clip clip = AerialCatalog.pick(
                appContext, isNightNowForAerial(), currentAerialUrl, random, aerialForce1080pFallback);
        currentAerialUrl = clip.url;

        MediaPlayer mp = new MediaPlayer();
        aerialPlayer = mp;
        try {
            mp.setSurface(aerialSurface);
            mp.setVolume(0f, 0f);
            mp.setLooping(false);
            mp.setDataSource(clip.url);
            mp.setOnVideoSizeChangedListener((player, vw, vh) -> {
                if (player == aerialPlayer) applyAerialCenterCrop(vw, vh);
            });
            mp.setOnPreparedListener(player -> {
                if (closed || homeStopped || aerialSuspended || player != aerialPlayer) return;
                player.setVolume(0f, 0f);
                applyAerialCenterCrop(player.getVideoWidth(), player.getVideoHeight());
                player.start();
            });
            mp.setOnInfoListener((player, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                        && !closed && !homeStopped && !aerialSuspended && player == aerialPlayer) {
                    aerialRetryCount = 0;
                    aerialVideoActive = true;
                    root.setBackground(null);
                    if (aerialVideoView != null) {
                        aerialVideoView.animate().cancel();
                        aerialVideoView.animate().alpha(1f).setDuration(680L)
                                .setInterpolator(Motion.easeOutExpo()).start();
                    }
                    if (aerialScrimView != null) {
                        aerialScrimView.animate().cancel();
                        aerialScrimView.animate().alpha(1f).setDuration(680L)
                                .setInterpolator(Motion.easeOutExpo()).start();
                    }
                    sampleAerialFrameForGlass();
                }
                return false;
            });
            mp.setOnCompletionListener(player -> {
                if (!closed && !homeStopped && !aerialSuspended && player == aerialPlayer) {
                    skipAerial();
                }
            });
            mp.setOnErrorListener((player, what, extra) -> {
                if (player == aerialPlayer) {
                    if (clip.is4k) aerialForce1080pFallback = true;
                    stopAerialPlayerAsync(false, null);
                    if (!closed && !homeStopped && !aerialSuspended && aerialRetryCount < 3) {
                        aerialRetryCount++;
                        mainHandler.removeCallbacks(aerialRetryTask);
                        mainHandler.postDelayed(aerialRetryTask, 900L);
                    } else {
                        aerialVideoActive = false;
                        ExpressiveGlass.clearHomeAerialLiveBackdrop();
                        root.setBackgroundColor(backgroundColor);
                    }
                }
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            stopAerialPlayerAsync(false, null);
            aerialVideoActive = false;
            ExpressiveGlass.clearHomeAerialLiveBackdrop();
        }
    }

    private void stopAerialPlayerAsync(boolean alsoReleaseSurface, SurfaceTexture textureToRelease) {
        final MediaPlayer mp = aerialPlayer;
        aerialPlayer = null;
        final Surface surfaceToRelease = alsoReleaseSurface ? aerialSurface : null;
        if (alsoReleaseSurface) aerialSurface = null;
        if (mp == null && surfaceToRelease == null && textureToRelease == null) return;
        if (mp != null) {
            try {
                mp.setOnPreparedListener(null);
                mp.setOnInfoListener(null);
                mp.setOnCompletionListener(null);
                mp.setOnErrorListener(null);
                mp.setVolume(0f, 0f);
                mp.setSurface(null);
            } catch (Exception ignored) {
            }
        }
        AERIAL_RELEASE_EXECUTOR.execute(() -> {
            if (mp != null) {
                try { mp.stop(); } catch (Exception ignored) { }
                try { mp.release(); } catch (Exception ignored) { }
            }
            if (surfaceToRelease != null) {
                try { surfaceToRelease.release(); } catch (Exception ignored) { }
            }
            if (textureToRelease != null) {
                try { textureToRelease.release(); } catch (Exception ignored) { }
            }
        });
    }

    private void releaseAerialSurface() {
        final Surface s = aerialSurface;
        aerialSurface = null;
        if (s != null) {
            AERIAL_RELEASE_EXECUTOR.execute(() -> {
                try { s.release(); } catch (Exception ignored) { }
            });
        }
    }

    private void applyAerialCenterCrop(int videoW, int videoH) {
        if (aerialVideoView == null || videoW <= 0 || videoH <= 0) return;
        int viewW = aerialVideoView.getWidth();
        int viewH = aerialVideoView.getHeight();
        if (viewW <= 0 || viewH <= 0) return;
        float videoRatio = videoW / (float) videoH;
        float viewRatio = viewW / (float) viewH;
        float scaleX = 1f, scaleY = 1f;
        if (videoRatio > viewRatio) scaleX = videoRatio / viewRatio;
        else scaleY = viewRatio / videoRatio;
        aerialMatrix.reset();
        aerialMatrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f);
        aerialVideoView.setTransform(aerialMatrix);
    }

    /**
     * Zero-allocation double-buffered ~15 Hz sampler feeding live Aerial video frames into Dock,
     * Top Pills, Liquid Clock, and any open Liquid Glass modal/menu/Control Center over Home.
     */
    private void sampleAerialFrameForGlass() {
        if (closed || !aerialWallpaper || !aerialVideoActive || homeStopped || aerialSuspended
                || aerialVideoView == null || !aerialVideoView.isAvailable()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastAerialSampleMs < AERIAL_SAMPLE_INTERVAL_MS) return;
        if (!aerialSampleBusy.compareAndSet(false, true)) return;
        lastAerialSampleMs = now;
        ensureAerialSampleBuffers();
        if (aerialSharpBufs == null || aerialBlurBufs == null) {
            aerialSampleBusy.set(false);
            return;
        }
        final int slot = aerialBufSlot;
        aerialBufSlot ^= 1;
        final Bitmap sharp = aerialSharpBufs[slot];
        final Bitmap blur = aerialBlurBufs[slot];
        if (sharp == null || blur == null || sharp.isRecycled() || blur.isRecycled()) {
            aerialSampleBusy.set(false);
            return;
        }
        try {
            aerialVideoView.getBitmap(sharp);
        } catch (RuntimeException ignored) {
            aerialSampleBusy.set(false);
            return;
        }
        final boolean extractSeed = (now - lastAerialSeedMs >= AERIAL_SEED_INTERVAL_MS);
        if (extractSeed) lastAerialSeedMs = now;
        final int[] px = aerialPxScratch;
        final int[] tmp = aerialTmpScratch;
        final int sw = width;
        final int sh = height;
        ExpressiveGlass.runOnRefractThread(() -> {
            try {
                if (closed || !aerialWallpaper || !aerialVideoActive) return;
                if (!ExpressiveGlass.blurInto(sharp, blur, px, tmp, 12)) return;
                final int nextSeed = extractSeed ? ExpressiveGlass.extractSeedRgb(px) : -1;
                mainHandler.post(() -> {
                    if (closed || !aerialWallpaper || !aerialVideoActive) return;
                    if (nextSeed >= 0) {
                        int cur = ExpressiveGlass.dynamicSeedRgb();
                        ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.mixRgb(cur, nextSeed, 0.28f));
                    }
                    sharpCurrent = sharp;
                    blurredCurrent = blur;
                    ExpressiveGlass.setHomeAerialLiveBackdrop(sharp, blur, sw, sh);
                    if (onLiveVideoFrame != null) onLiveVideoFrame.run();
                });
            } finally {
                aerialSampleBusy.set(false);
            }
        });
    }

    void update() {
        if (!active || closed || loading || !wallpaperEnabled || aerialWallpaper) return;
        if (picsumWallpaper) {
            if (current == null && PicsumWallpapers.hasCached(appContext)) {
                decodeAndCrossfadeAsync(PicsumWallpapers.currentFile(appContext), true);
            }
            if (PicsumWallpapers.isRefreshDue(appContext, interval)) {
                fetchPicsumAsync(false);
            }
            return;
        }
        if (files.isEmpty()) return;
        String previous = preferences.getString("image", "");
        // A picture outside the time of day's group (the group changed) is replaced at once, not after the interval.
        List<File> playable = playable();
        File selected = WallpaperRotation.find(playable, previous);
        long changed = preferences.getLong("changed", 0);
        if (selected == null || WallpaperRotation.due(changed, System.currentTimeMillis(), interval)) {
            selected = WallpaperRotation.pick(playable, previous, order, random);
        }
        if (selected == null || selected.getName().equals(displayed)) return;
        File next = selected;
        final boolean crisp = ExpressiveGlass.wantsCrispBackdrop();
        final long stamp = fileStamp(next);
        loading = true;
        decoder.execute(() -> {
            DecodedWallpaper decoded = decode(next, crisp);
            root.post(() -> {
                loading = false;
                if (closed || !active) {
                    if (decoded != null) decoded.recycle();
                    return;
                }
                if (decoded == null) {
                    files.remove(next);
                    Log.w("TvHome.Wallpaper", "Skipping unreadable image: " + next.getName());
                    update();
                    return;
                }
                displayedFile = next;
                displayedStamp = stamp;
                sharpCrispMode = crisp;
                showWithOptionalCrossfade(decoded, true);
                displayed = next.getName();
                showCaption(true);
                if (!displayed.equals(previous) || changed == 0) {
                    preferences.edit().putString("image", displayed)
                            .putLong("changed", System.currentTimeMillis()).apply();
                }
            });
        });
    }

    /**
     * Small light text under the top-right buttons, above everything else and never focusable. It sits a gap
     * below the buttons' row rather than flush against it; the offset is fixed, so a taller top bar (font scale,
     * an extra date line) eats into that gap — and it has to stay clear of the clock block and of the tiles.
     */
    private static TextView makeCaption(Context context, FrameLayout root) {
        float dp = context.getResources().getDisplayMetrics().density;
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setTextColor(0xD9FFFFFF);
        text.setShadowLayer(6 * dp, 0, dp, 0xCC000000);
        // Room for the shadow (6 dp of blur, 1 dp down) inside the view: Home's root, and the layer a fade draws
        // through, cut everything at the view's edges, which left a hard-edged dark box around the text. The
        // margins below take the padding back, so the text stays where it was.
        int pad = Math.round(8 * dp);
        text.setPadding(pad, pad, pad, pad);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxWidth(Math.round(520 * dp) + 2 * pad);
        text.setFocusable(false);
        text.setAlpha(0f);
        try {
            text.setTypeface(UiFont.get(context, R.string.font_regular));
        } catch (Exception ignored) {
            // the system font is fine
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        params.topMargin = Math.round(137 * dp) - pad;
        params.setMarginEnd(Math.round(62 * dp) - pad);
        // In a holder of its own, so scrolling can fade it (scrolledAway) without fighting the picture-change fade.
        FrameLayout holder = new FrameLayout(context);
        holder.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(holder, params);
        return text;
    }

    /**
     * Home scrolled away from the dock (true) or back to it (false). The caption sits on the screen, not in the
     * grid, so rows scrolled up under it would put the text over the tiles: it fades out while the grid is scrolled.
     */
    void scrolledAway(boolean away) {
        if (caption == null || away == captionAway) return;
        captionAway = away;
        View holder = (View) caption.getParent();
        holder.animate().cancel();
        holder.animate().alpha(away ? 0f : 1f).setDuration(away ? 150 : 300).start();
    }

    /** The displayed picture's name, faded across a change; a picture without a name hides the caption. */
    private void showCaption(boolean fade) {
        if (caption == null) return;
        String name = names.get(displayed);
        caption.animate().cancel();
        if (name == null) {
            caption.setAlpha(0f);
            return;
        }
        caption.setContentDescription(name);
        if (!fade || caption.getAlpha() == 0f) {
            caption.setText(name);
            caption.setAlpha(1f);
            return;
        }
        caption.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            caption.setText(name);
            caption.animate().alpha(1f).setDuration(350).start();
        }).start();
    }

    /** Names plus sizes: enough to notice a different collection without hashing every image. */
    private static String collectionKey(List<File> images) {
        StringBuilder key = new StringBuilder();
        for (File file : images) key.append(file.getName()).append(':').append(file.length()).append(';');
        return key.toString();
    }

    private static final int BLUR_W = 480;
    private static final int BLUR_H = 270;

    private static final class DecodedWallpaper {
        final Bitmap main;
        final Bitmap blurred;
        final Bitmap sharp;
        final int seedRgb;

        DecodedWallpaper(Bitmap main, Bitmap blurred, Bitmap sharp, int seedRgb) {
            this.main = main;
            this.blurred = blurred;
            this.sharp = sharp;
            this.seedRgb = seedRgb;
        }

        void recycle() {
            if (main != null && !main.isRecycled()) main.recycle();
            if (blurred != null && !blurred.isRecycled()) blurred.recycle();
            if (sharp != null && !sharp.isRecycled()) sharp.recycle();
        }
    }

    /** Puts a picture on screen and releases the previous main texture after a frame has drawn the new one. */
    private void show(DecodedWallpaper pair) {
        showWithOptionalCrossfade(pair, false);
    }

    private void showWithOptionalCrossfade(DecodedWallpaper pair, boolean crossfade) {
        Bitmap old = current;
        current = pair.main;
        blurredCurrent = pair.blurred;
        sharpCurrent = pair.sharp;
        ExpressiveGlass.setDynamicSeedRgb(pair.seedRgb);
        ExpressiveGlass.setHomeWallpaperBackdrop(pair.sharp, pair.blurred, width, height);
        image.animate().cancel();
        if (crossfade && old != null && !old.isRecycled()) {
            // Brief overlay holds the old bitmap while the new wallpaper fades in cleanly over 280 ms (zero black flash).
            final ImageView fadeOverlay = new ImageView(appContext);
            fadeOverlay.setScaleType(ImageView.ScaleType.CENTER_CROP);
            fadeOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            fadeOverlay.setImageBitmap(old);
            int idx = imageHost.indexOfChild(image);
            imageHost.addView(fadeOverlay, idx >= 0 ? idx + 1 : 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.setBackground(null);
            image.setImageBitmap(pair.main);
            image.setAlpha(1f);
            fadeOverlay.animate().alpha(0f).setDuration(280L).setInterpolator(Motion.easeOutExpo())
                    .withEndAction(() -> {
                        fadeOverlay.setImageDrawable(null);
                        imageHost.removeView(fadeOverlay);
                        if (old != pair.main && !old.isRecycled()) old.recycle();
                    }).start();
        } else {
            root.setBackground(null);
            image.setImageBitmap(pair.main);
            if (crossfade) {
                image.setAlpha(0f);
                image.animate().alpha(1f).setDuration(280L).setInterpolator(Motion.easeOutExpo()).start();
            } else {
                image.setAlpha(1f);
            }
            if (old != null && old != pair.main) image.postDelayed(old::recycle, 500);
        }
        if (onWallpaperChanged != null) onWallpaperChanged.run();
    }

    private DecodedWallpaper decode(File file, boolean crispSharp) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, this.width, this.height);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, this.width, this.height);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            // Into sRGB once, here. A photo with an Adobe RGB or Display P3 profile otherwise keeps that colour space
            // and the GPU converts the full-screen picture on every frame.
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            options.inMutable = true;
            Bitmap decoded = BitmapFactory.decodeFile(file.getPath(), options);
            if (decoded == null) return null;
            Canvas canvas = new Canvas(decoded);
            if (dimColor != 0) canvas.drawColor(dimColor);
            // Extract vibrant frosted-glass backdrop & dynamic Material You seed BEFORE painting edge scrims.
            int[] seedOut = {ExpressiveGlass.DEFAULT_SEED_RGB};
            Bitmap blurred = makeBlurred(decoded, this.width, this.height, seedOut);
            paintReadabilityScrims(canvas, decoded.getWidth(), decoded.getHeight());
            Bitmap sharp = makeSharpScaled(decoded, this.width, this.height, crispSharp);
            // One copy in GPU memory instead of a software bitmap plus its texture; the decode stays off the UI
            // thread for rotations, and Home's return no longer uploads 4-8 MB to the GPU.
            Bitmap gpu = decoded.copy(Bitmap.Config.HARDWARE, false);
            if (gpu == null) return new DecodedWallpaper(decoded, blurred, sharp, seedOut[0]);
            decoded.recycle();
            return new DecodedWallpaper(gpu, blurred, sharp, seedOut[0]);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    private static Bitmap makeSharpScaled(Bitmap src, int screenW, int screenH, boolean crisp) {
        try {
            int sw = src.getWidth(), sh = src.getHeight();
            Rect crop;
            if (screenW > 0 && screenH > 0 && (long) sw * screenH > (long) screenW * sh) {
                int cw = Math.max(1, Math.round(sh * (float) screenW / screenH));
                int left = Math.max(0, (sw - cw) / 2);
                crop = new Rect(left, 0, Math.min(sw, left + cw), sh);
            } else if (screenW > 0 && screenH > 0) {
                int ch = Math.max(1, Math.round(sw * (float) screenH / screenW));
                int top = Math.max(0, (sh - ch) / 2);
                crop = new Rect(0, top, sw, Math.min(sh, top + ch));
            } else {
                crop = new Rect(0, 0, sw, sh);
            }
            // When sharp-Home mode is active (crisp == true), keep 960x540 uSharp 100% untouched so Dock,
            // top-right circular pills, and Liquid Clock refract crystal-sharp wallpaper details along their
            // curved Liquid Glass 2.0 bezels (matching the Screensaver Now Playing card). Otherwise apply
            // a soft 2-pass prefilter matching full-screen blurred Home mode.
            int lw = ExpressiveGlass.HOME_WALLPAPER_SHARP_W;
            int lh = ExpressiveGlass.HOME_WALLPAPER_SHARP_H;
            Bitmap out = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(src, crop, new Rect(0, 0, lw, lh), new Paint(Paint.FILTER_BITMAP_FLAG));
            if (!crisp) {
                int[] px = new int[lw * lh];
                int[] tmp = new int[lw * lh];
                out.getPixels(px, 0, lw, 0, 0, lw, lh);
                for (int pass = 0; pass < 2; pass++) {
                    boxBlurHorizontal(px, tmp, lw, lh, 5);
                    boxBlurVertical(tmp, px, lw, lh, 5);
                }
                out.setPixels(px, 0, lw, 0, 0, lw, lh);
            }
            out.prepareToDraw();
            return out;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    /**
     * Bakes a feather-soft top header readability vignette (for the clock, greeting & date over bright skies)
     * plus the cinematic left/bottom shelf scrim once into the wallpaper bitmap — zero per-frame GPU overdraw.
     */
    private void paintReadabilityScrims(Canvas canvas, int w, int h) {
        Paint paint = new Paint(Paint.DITHER_FLAG);
        // Gentle top vignette so clock, greeting, date & top pills stay effortlessly legible over snowy/bright skies.
        paint.setShader(new LinearGradient(0f, 0f, 0f, h * 0.27f,
                new int[]{0x5C04060B, 0x2404060B, 0x0004060B},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h * 0.27f, paint);

        if (scrimAlpha > 0) {
            float k = scrimAlpha / 255f;
            int side0 = (Math.round(0xD1 * k) << 24) | 0x060406;
            int side1 = (Math.round(0x59 * k) << 24) | 0x060406;
            paint.setShader(new LinearGradient(rtl ? w : 0f, 0f, rtl ? 0f : w, 0f,
                    new int[]{side0, side1, 0x00060406}, new float[]{0f, 0.42f, 0.70f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);

            int bot1 = (Math.round(0xDB * k) << 24) | 0x060406;
            int bot2 = (Math.round(0xFF * k) << 24) | 0x060406;
            paint.setShader(new LinearGradient(0f, 0f, 0f, h,
                    new int[]{0x00060406, 0x00060406, bot1, bot2},
                    new float[]{0f, 0.28f, 0.58f, 0.76f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);
        }
    }

    /**
     * Creates a vibrant 240x135 Android 17 style frosted-glass backdrop texture matching CENTER_CROP aspect
     * (4-pass separable O(N) Gaussian-approximating blur + vibrancy lift + Material You seed extraction).
     */
    private static Bitmap makeBlurred(Bitmap src, int screenW, int screenH, int[] seedOut) {
        try {
            int sw = src.getWidth(), sh = src.getHeight();
            Rect crop;
            if (screenW > 0 && screenH > 0 && (long) sw * screenH > (long) screenW * sh) {
                int cw = Math.max(1, Math.round(sh * (float) screenW / screenH));
                int left = Math.max(0, (sw - cw) / 2);
                crop = new Rect(left, 0, Math.min(sw, left + cw), sh);
            } else if (screenW > 0 && screenH > 0) {
                int ch = Math.max(1, Math.round(sw * (float) screenH / screenW));
                int top = Math.max(0, (sh - ch) / 2);
                crop = new Rect(0, top, sw, Math.min(sh, top + ch));
            } else {
                crop = new Rect(0, 0, sw, sh);
            }
            Bitmap out = Bitmap.createBitmap(BLUR_W, BLUR_H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(src, crop, new Rect(0, 0, BLUR_W, BLUR_H), new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] px = new int[BLUR_W * BLUR_H];
            out.getPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            if (seedOut != null && seedOut.length > 0) {
                seedOut[0] = ExpressiveGlass.extractSeedRgb(px);
            }
            saturateAndLift(px, 1.28f, 6f);
            int[] tmp = new int[px.length];
            for (int pass = 0; pass < 4; pass++) {
                boxBlurHorizontal(px, tmp, BLUR_W, BLUR_H, 12);
                boxBlurVertical(tmp, px, BLUR_W, BLUR_H, 12);
            }
            out.setPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            out.prepareToDraw();
            return out;
        } catch (Exception | OutOfMemoryError ignored) {
            return null;
        }
    }

    private static void saturateAndLift(int[] px, float saturation, float blackLift) {
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
            float lum = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            px[i] = Color.rgb(
                    clamp(lum + (r - lum) * saturation + blackLift),
                    clamp(lum + (g - lum) * saturation + blackLift),
                    clamp(lum + (b - lum) * saturation + blackLift));
        }
    }

    private static int clamp(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : Math.round(v);
    }

    private static void boxBlurHorizontal(int[] src, int[] dst, int w, int h, int radius) {
        int span = 2 * radius + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int r = 0, g = 0, b = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = src[row + Math.max(0, Math.min(w - 1, k))];
                r += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = (0xFF << 24) | ((r / span) << 16) | ((g / span) << 8) | (b / span);
                int remove = src[row + Math.max(0, x - radius)];
                int add = src[row + Math.min(w - 1, x + radius + 1)];
                r += ((add >> 16) & 0xFF) - ((remove >> 16) & 0xFF);
                g += ((add >> 8) & 0xFF) - ((remove >> 8) & 0xFF);
                b += (add & 0xFF) - (remove & 0xFF);
            }
        }
    }

    private static void boxBlurVertical(int[] src, int[] dst, int w, int h, int radius) {
        int span = 2 * radius + 1;
        for (int x = 0; x < w; x++) {
            int r = 0, g = 0, b = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = src[Math.max(0, Math.min(h - 1, k)) * w + x];
                r += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = (0xFF << 24) | ((r / span) << 16) | ((g / span) << 8) | (b / span);
                int remove = src[Math.max(0, y - radius) * w + x];
                int add = src[Math.min(h - 1, y + radius + 1) * w + x];
                r += ((add >> 16) & 0xFF) - ((remove >> 16) & 0xFF);
                g += ((add >> 8) & 0xFF) - ((remove >> 8) & 0xFF);
                b += (add & 0xFF) - (remove & 0xFF);
            }
        }
    }
}
