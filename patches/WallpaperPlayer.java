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
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SharedMemory;
import android.os.SystemClock;
import android.system.OsConstants;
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

import androidx.annotation.Nullable;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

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
    private boolean localVideoWallpaper;
    private boolean localPhotoWallpaper;
    private String lastLocalVideoSource = "";
    private String lastLocalVideoOrder = "";
    private String lastLocalPhotoSource = "";
    private String lastLocalPhotoOrder = "";
    private String displayedPhotoUri = "";
    private long displayedPhotoStamp = -1L;

    private boolean isLiveVideoWallpaper() {
        return aerialWallpaper || localVideoWallpaper;
    }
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
    private volatile int sharpTargetW;
    private volatile int sharpTargetH;
    private int sharpQualityGen;
    private boolean imageAttached;
    private Runnable onWallpaperChanged;
    private Runnable onWallpaperSettled;
    private Runnable onLiveVideoFrame;
    @Nullable
    private java.util.function.BooleanSupplier hasOpenModalOrAddon;
    @Nullable
    private java.util.function.BooleanSupplier hasLargeModalOrAddon;
    private int crossfadeGen;
    private boolean active;
    private boolean homeStopped;
    private boolean aerialSuspended;
    private boolean closed;
    private boolean loading;
    private boolean reducedMotion;
    private final WallpaperMotion wallpaperMotion = new WallpaperMotion();
    private long lastMotionRefractMs;

    // Live Apple TV Aerial video wallpaper state (user-configurable resolution up to Native & 60 Hz)
    private volatile int aerialSampleW = ExpressiveGlass.aerialSampleWidth();
    private volatile int aerialSampleH = ExpressiveGlass.aerialSampleHeight();
    private volatile int aerialBlurW = ExpressiveGlass.aerialBlurWidthForSample(aerialSampleW);
    private volatile int aerialBlurH = ExpressiveGlass.aerialBlurHeightForSample(aerialSampleH);
    private volatile int aerialBlurRadius = ExpressiveGlass.aerialBlurRadius();
    private int liveShmW;
    private int liveShmH;
    private Bitmap liveShmScaleSharp;
    private Bitmap liveShmScaleBlur;
    private Canvas liveShmScaleSharpCanvas;
    private Canvas liveShmScaleBlurCanvas;
    private final Paint liveShmScalePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final long AERIAL_SEED_INTERVAL_MS = 1800L;
    private static final ExecutorService AERIAL_RELEASE_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicInteger SHM_FENCE = new AtomicInteger();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ImageView aerialFreezeView;
    private Bitmap aerialFreezeBitmap;
    private boolean aerialSkipTransition;
    private TextureView aerialVideoView;
    private View aerialScrimView;
    private Surface aerialSurface;
    private MediaPlayer aerialPlayer;
    private String currentAerialUrl;
    private boolean aerialVideoActive;
    private boolean aerialPrepared;
    private boolean aerialPausedForModal;
    private boolean aerialPauseAfterFirstFrame;
    private final Runnable aerialPlaybackSyncTask = this::syncAerialPlaybackPause;
    private volatile boolean aerialFrameDirty = true;
    private boolean aerialForce1080pFallback;
    private int aerialRetryCount;
    private boolean lastAerial4kPref;
    private boolean lastAerialFavOnlyPref;
    private final Matrix aerialMatrix = new Matrix();
    private final AtomicBoolean aerialSampleBusy = new AtomicBoolean(false);
    private int aerialBufSlot;
    private int aerialCompSlot;
    private long lastAerialSampleMs;
    private long lastAerialSeedMs;
    private Bitmap[] aerialSharpBufs;
    private Bitmap[] aerialBlurBufs;
    private Bitmap aerialBlurStageBmp;
    private Canvas aerialBlurStageCanvas;
    private Bitmap[] aerialCompSharpBufs;
    private Canvas[] aerialCompSharpCanvases;
    private Bitmap[] aerialCompBlurBufs;
    private Bitmap aerialCompBlurStageBmp;
    private Canvas aerialCompBlurStageCanvas;
    private int[] aerialBlurPxScratch;
    private int[] aerialTmpScratch;
    private int[] aerialCompBlurPxScratch;
    private int[] aerialCompTmpScratch;
    private Bitmap[] aerialUiBufs;
    private Canvas[] aerialUiCanvases;
    private int aerialUiSlot;
    private volatile Bitmap aerialUiOverlayBmp;
    private final Paint aerialOpaquePaint = new Paint();
    private final Paint aerialFastDownscalePaint = new Paint();
    private final Rect aerialRawBlurRect = new Rect();
    private final Rect aerialCompBlurRect = new Rect();
    private Bitmap compSharpCurrent;
    private Bitmap compBlurCurrent;
    private final Object aerialCompLock = new Object();
    private final Object liveShmLock = new Object();
    private SharedMemory liveShm;
    private ByteBuffer liveShmBuf;
    private ByteBuffer[] liveShmPlanes;
    private volatile boolean addonShmMirrorActive;
    private int liveShmSessionId;
    private int liveShmSeq;
    private int liveShmSlot;
    private final Binder liveShmBinder = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == ExpressiveGlass.SHM_TX_GET_HANDLE) {
                data.enforceInterface(ExpressiveGlass.SHM_INTERFACE_TOKEN);
                int requestedSession = data.readInt();
                if (!isAllowedShmCaller(Binder.getCallingUid())) {
                    reply.writeNoException();
                    reply.writeInt(0);
                    return true;
                }
                SharedMemory shmToSend = null;
                int activeSession = 0;
                synchronized (liveShmLock) {
                    if (!closed && liveShm != null && liveShmSessionId > 0
                            && (requestedSession <= 0 || requestedSession == liveShmSessionId)) {
                        shmToSend = liveShm;
                        activeSession = liveShmSessionId;
                    }
                }
                reply.writeNoException();
                if (shmToSend != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    reply.writeInt(1);
                    reply.writeInt(activeSession);
                    shmToSend.writeToParcel(reply, 0);
                } else {
                    reply.writeInt(0);
                }
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };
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
        wallpaperMotion.setYieldCheck(() -> (hasLargeModalOrAddon != null && hasLargeModalOrAddon.getAsBoolean())
                || ((hasOpenModalOrAddon != null && hasOpenModalOrAddon.getAsBoolean())
                    && ExpressiveGlass.isModalInteractionActive()));
        wallpaperMotion.setOnTransformListener((scale, tx, ty) -> {
            if (closed || isLiveVideoWallpaper()) return;
            boolean largePaused = hasLargeModalOrAddon != null && hasLargeModalOrAddon.getAsBoolean();
            boolean modalOpen = hasOpenModalOrAddon != null && hasOpenModalOrAddon.getAsBoolean();
            long behindInterval = (!modalOpen || ExpressiveGlass.isHomeBackdropBlurEnabled())
                    ? Long.MAX_VALUE
                    : ExpressiveGlass.refractBehindIntervalMs();
            long rawIntervalMs = ExpressiveGlass.isHomeLiquidOpticsEnabled()
                    ? ExpressiveGlass.aerialSampleIntervalMs(modalOpen)
                    : ExpressiveGlass.aerialBasicSampleIntervalMs(modalOpen);
            long minIntervalMs = modalOpen
                    ? Math.min(rawIntervalMs, behindInterval)
                    : rawIntervalMs;
            // On Home: full 60 FPS wallpaper glide; behind compact popups: honor the faster of modal or behind-modal Hz
            // without clamping paused/low-Hz settings back up to 15 FPS.
            wallpaperMotion.setMinFrameIntervalMs(modalOpen ? minIntervalMs : 0L);
            boolean identity = Math.abs(scale - 1f) < 1e-4f && Math.abs(tx) < 0.05f && Math.abs(ty) < 0.05f;
            if (!identity && (largePaused || (modalOpen && ExpressiveGlass.isModalInteractionActive()))) return;
            long now = SystemClock.uptimeMillis();
            if (!identity && minIntervalMs > 0L && (now - lastMotionRefractMs) < minIntervalMs) return;
            lastMotionRefractMs = now;
            if (ExpressiveGlass.applyHomeWallpaperMotionTransform(scale, tx, ty) && onLiveVideoFrame != null) {
                onLiveVideoFrame.run();
            }
        });
        backgroundColor = config.backgroundColor;
        boolean safeMode = CrashWatchdog.isSafeModeActive(appContext);
        reducedMotion = config.reducedMotion || !config.animations;
        liquidClockEnabled = FeaturePrefs.isLiquidClockEnabled(appContext);
        wallpaperEnabled = !safeMode && config.wallpaperEnabled;
        picsumWallpaper = !safeMode && config.picsumWallpaper;
        aerialWallpaper = !safeMode && config.aerialWallpaper;
        localVideoWallpaper = !safeMode && config.localVideoWallpaper;
        localPhotoWallpaper = !safeMode && config.localPhotoWallpaper;
        lastAerial4kPref = FeaturePrefs.isAerial4kEnabled(appContext);
        lastAerialFavOnlyPref = FeaturePrefs.isAerialFavoritesOnly(appContext);
        lastLocalVideoSource = FeaturePrefs.localVideoSource(appContext);
        lastLocalVideoOrder = FeaturePrefs.localVideoOrder(appContext);
        lastLocalPhotoSource = FeaturePrefs.localPhotoSource(appContext);
        lastLocalPhotoOrder = FeaturePrefs.localPhotoOrder(appContext);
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
        int initTier = ExpressiveGlass.refractResolutionTier();
        aerialSampleW = ExpressiveGlass.aerialSampleWidthForTier(initTier, width, height);
        aerialSampleH = ExpressiveGlass.aerialSampleHeightForTier(initTier, width, height);
        sharpTargetW = aerialSampleW;
        sharpTargetH = aerialSampleH;
        aerialBlurW = ExpressiveGlass.aerialBlurWidthForSample(aerialSampleW);
        aerialBlurH = ExpressiveGlass.aerialBlurHeightForSample(aerialSampleH);
        aerialBlurRadius = ExpressiveGlass.aerialBlurRadiusForTier(initTier);
        aerialOpaquePaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC));
        aerialOpaquePaint.setFilterBitmap(false);
        aerialFastDownscalePaint.setFilterBitmap(false);
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        names = config.wallpaperCaptions && config.wallpaperEnabled && !picsumWallpaper && !isLiveVideoWallpaper() && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        caption = names.isEmpty() ? null : makeCaption(context, root);
        if (wallpaperEnabled && isLiveVideoWallpaper()) {
            ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
            ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
            root.setBackgroundColor(backgroundColor);
            ensureAerialAttached();
        } else if (wallpaperEnabled && localPhotoWallpaper) {
            ensureImageAttached();
            loadLocalPhotoAsync(false, false);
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
        boolean safeMode = CrashWatchdog.isSafeModeActive(appContext);
        reducedMotion = config.reducedMotion;
        boolean newEnabled = !safeMode && config.wallpaperEnabled;
        boolean newPicsum = !safeMode && config.picsumWallpaper;
        boolean newAerial = !safeMode && config.aerialWallpaper;
        boolean newLocalVideo = !safeMode && config.localVideoWallpaper;
        boolean newLocalPhoto = !safeMode && config.localPhotoWallpaper;
        String curPhotoSource = FeaturePrefs.localPhotoSource(appContext);
        String curPhotoOrder = FeaturePrefs.localPhotoOrder(appContext);
        boolean photoPrefsChanged = !curPhotoSource.equals(lastLocalPhotoSource)
                || !curPhotoOrder.equals(lastLocalPhotoOrder);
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
                || newAerial != aerialWallpaper || newLocalVideo != localVideoWallpaper
                || newLocalPhoto != localPhotoWallpaper || (newLocalPhoto && photoPrefsChanged);

        String oldKey = collectionKey(files);
        String newKey = collectionKey(config.wallpapers);
        boolean collectionChanged = !oldKey.equals(newKey);

        boolean wasLiveVideo = isLiveVideoWallpaper();
        boolean videoModeSwitched = newAerial != aerialWallpaper || newLocalVideo != localVideoWallpaper;
        backgroundColor = newBg;
        wallpaperEnabled = newEnabled;
        picsumWallpaper = newPicsum;
        aerialWallpaper = newAerial;
        localVideoWallpaper = newLocalVideo;
        localPhotoWallpaper = newLocalPhoto;
        lastLocalPhotoSource = curPhotoSource;
        lastLocalPhotoOrder = curPhotoOrder;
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
        names = config.wallpaperCaptions && wallpaperEnabled && !picsumWallpaper && !isLiveVideoWallpaper() && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        if (caption != null && names.isEmpty()) caption.setAlpha(0f);

        if (!wallpaperEnabled) {
            wallpaperMotion.stopImmediate();
            teardownAerialLive();
            clearWallpaperLive();
            return;
        }
        if (isLiveVideoWallpaper()) {
            wallpaperMotion.stopImmediate();
            // Clear static bitmap & stale blurred/sharp backdrop so Dock & Top Pills never stay stuck
            // showing the previous wallpaper when switching to live Aerial / Local video!
            boolean switchedToVideo = !wasLiveVideo || videoModeSwitched || current != null || blurredCurrent == null;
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
            if (switchedToVideo) {
                blurredCurrent = null;
                sharpCurrent = null;
                lastAerialSampleMs = 0L;
                aerialFrameDirty = true;
                ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
                ExpressiveGlass.clearHomeAerialLiveBackdrop();
                if (onLiveVideoFrame != null) onLiveVideoFrame.run();
            }
            ensureAerialAttached();
            updateAerialScrimDrawable();
            if (videoModeSwitched) {
                currentAerialUrl = null;
                lastLocalVideoSource = FeaturePrefs.localVideoSource(appContext);
                lastLocalVideoOrder = FeaturePrefs.localVideoOrder(appContext);
                if (!homeStopped && !aerialSuspended && aerialSurface != null) {
                    aerialRetryCount = 0;
                    startNextAerial();
                }
            } else if (!homeStopped && !aerialSuspended && aerialPlayer == null && aerialSurface != null) {
                aerialRetryCount = 0;
                startNextAerial();
            } else {
                refreshAerialQualityIfChanged();
            }
            return;
        }
        teardownAerialLive();
        ensureImageAttached();
        if (localPhotoWallpaper) {
            loadLocalPhotoAsync(false, true, visualConfigChanged);
            return;
        }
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

    /** Universal Home backdrop skip modes surfaced in Control Center's Settings drawer. */
    static final int SKIP_NONE = 0;
    static final int SKIP_AERIAL = 1;
    static final int SKIP_LOCAL_VIDEO = 2;
    static final int SKIP_PICSUM = 3;
    static final int SKIP_LOCAL_PHOTO = 4;
    static final int SKIP_THEME_WALLPAPER = 5;

    private volatile int localVideoPlaylistCount;
    private volatile int localVideoTotalCount;
    private volatile int localPhotoPlaylistCount;
    private volatile int localPhotoTotalCount;

    static int resolveBackdropSkipMode(boolean wallpaperEnabled, boolean aerialWallpaper,
                                       boolean localVideoWallpaper, int localVideoAvailCount,
                                       boolean picsumWallpaper, boolean localPhotoWallpaper,
                                       int localPhotoAvailCount, int themeWallpaperCount) {
        if (!wallpaperEnabled) return SKIP_NONE;
        if (localVideoWallpaper) return localVideoAvailCount >= 2 ? SKIP_LOCAL_VIDEO : SKIP_NONE;
        if (aerialWallpaper) return SKIP_AERIAL;
        if (picsumWallpaper) return SKIP_PICSUM;
        if (localPhotoWallpaper) return localPhotoAvailCount >= 2 ? SKIP_LOCAL_PHOTO : SKIP_NONE;
        return themeWallpaperCount >= 2 ? SKIP_THEME_WALLPAPER : SKIP_NONE;
    }

    int backdropSkipMode() {
        if (closed || !wallpaperEnabled) return SKIP_NONE;
        if (isLiveVideoWallpaper() && (homeStopped || aerialSuspended)) return SKIP_NONE;
        return resolveBackdropSkipMode(
                true,
                aerialWallpaper,
                localVideoWallpaper,
                Math.max(localVideoPlaylistCount, localVideoTotalCount),
                picsumWallpaper,
                localPhotoWallpaper,
                Math.max(localPhotoPlaylistCount, localPhotoTotalCount),
                playable().size());
    }

    /** Advances Home's active rotatable wallpaper or video (Aerial, Local/USB video, Picsum, Local/USB photo, or Theme folder). */
    void skipBackdrop() {
        switch (backdropSkipMode()) {
            case SKIP_AERIAL:
            case SKIP_LOCAL_VIDEO:
                skipAerial();
                break;
            case SKIP_PICSUM:
                forceRefreshPicsum();
                break;
            case SKIP_LOCAL_PHOTO:
                skipLocalPhoto();
                break;
            case SKIP_THEME_WALLPAPER:
                skipThemeWallpaper();
                break;
            default:
                break;
        }
    }

    /** Advances immediately to the next classic/theme wallpaper file when 2+ wallpapers are configured. */
    void skipThemeWallpaper() {
        if (closed || !wallpaperEnabled || isLiveVideoWallpaper() || localPhotoWallpaper || picsumWallpaper) return;
        List<File> pool = playable();
        if (pool.size() < 2) return;
        File next = WallpaperRotation.pick(pool, displayed, order, random);
        if (next != null) {
            ensureImageAttached();
            decodeAndCrossfadeAsync(next, true);
        }
    }

    /** Explicitly downloads a brand-new Picsum.photos 1920x1080 photo and crossfades it onto Home. */
    void forceRefreshPicsum() {
        if (closed || !wallpaperEnabled || !picsumWallpaper) return;
        ensureImageAttached();
        fetchPicsumAsync(true);
    }

    /** Advances immediately to the next photo in Local / USB / QR gallery photo mode. */
    void skipLocalPhoto() {
        if (closed || !wallpaperEnabled || !localPhotoWallpaper) return;
        ensureImageAttached();
        loadLocalPhotoAsync(true, true, true);
    }

    private void loadLocalPhotoAsync(boolean forceNext, boolean crossfade) {
        loadLocalPhotoAsync(forceNext, crossfade, false);
    }

    private void loadLocalPhotoAsync(boolean forceNext, boolean crossfade, boolean forceRedecode) {
        if (closed || !wallpaperEnabled || !localPhotoWallpaper) return;
        final boolean crisp = ExpressiveGlass.wantsCrispBackdrop();
        final String curOrder = FeaturePrefs.localPhotoOrder(appContext);
        final String curSource = FeaturePrefs.localPhotoSource(appContext);
        final String prevUri = !displayedPhotoUri.isEmpty()
                ? displayedPhotoUri : preferences.getString("local_photo_uri", "");
        final boolean sourceChanged = !curSource.equals(preferences.getString("local_photo_source", ""));
        loading = true;
        decoder.execute(() -> {
            List<LocalPhotoCatalog.PhotoEntry> all = LocalPhotoCatalog.scanAllPhotos(appContext);
            List<LocalPhotoCatalog.PhotoEntry> playlist = LocalPhotoCatalog.filterPlaylist(all, curSource);
            localPhotoPlaylistCount = playlist.size();
            localPhotoTotalCount = all.size();
            if (playlist.isEmpty()) {
                root.post(() -> {
                    loading = false;
                    if (!closed && localPhotoWallpaper) clearWallpaperLive();
                });
                return;
            }
            List<LocalPhotoCatalog.PhotoEntry> effectivePool =
                    (forceNext && playlist.size() <= 1 && all.size() >= 2) ? all : playlist;
            LocalPhotoCatalog.PhotoEntry chosen = null;
            if (!forceNext && !sourceChanged) {
                chosen = LocalPhotoCatalog.findByUri(effectivePool, prevUri);
            }
            if (chosen == null) {
                chosen = LocalPhotoCatalog.pickNextFromList(effectivePool, prevUri, curOrder, random);
            }
            if (chosen == null) {
                root.post(() -> loading = false);
                return;
            }
            if (!forceNext && !forceRedecode && chosen.uri.equals(displayedPhotoUri)
                    && chosen.stamp == displayedPhotoStamp && current != null && sharpCrispMode == crisp) {
                root.post(() -> loading = false);
                return;
            }
            LocalPhotoCatalog.PhotoEntry decodedEntry = null;
            DecodedWallpaper decoded = null;
            List<LocalPhotoCatalog.PhotoEntry> tries = new ArrayList<>();
            tries.add(chosen);
            for (LocalPhotoCatalog.PhotoEntry cand : effectivePool) {
                if (!cand.uri.equals(chosen.uri) && tries.size() < 4) tries.add(cand);
            }
            for (LocalPhotoCatalog.PhotoEntry cand : tries) {
                DecodedWallpaper d = decodePhotoUri(cand.uri, crisp);
                if (d != null) {
                    decoded = d;
                    decodedEntry = cand;
                    break;
                }
            }
            final DecodedWallpaper finalDecoded = decoded;
            final LocalPhotoCatalog.PhotoEntry finalEntry = decodedEntry;
            final boolean steppedSingleUri = forceNext && playlist.size() <= 1 && all.size() >= 2
                    && curSource != null && curSource.startsWith(LocalPhotoCatalog.PREFIX_URI);
            root.post(() -> {
                loading = false;
                if (closed || !wallpaperEnabled || !localPhotoWallpaper) {
                    if (finalDecoded != null) finalDecoded.recycle();
                    return;
                }
                if (finalDecoded == null || finalEntry == null) {
                    clearWallpaperLive();
                    return;
                }
                String savedSource = curSource;
                if (steppedSingleUri) {
                    savedSource = LocalPhotoCatalog.PREFIX_URI + finalEntry.uri;
                    FeaturePrefs.setLocalPhotoSource(appContext, savedSource);
                    lastLocalPhotoSource = savedSource;
                }
                displayedFile = null;
                displayedStamp = -1L;
                displayedPhotoUri = finalEntry.uri;
                displayedPhotoStamp = finalEntry.stamp;
                sharpCrispMode = crisp;
                displayed = finalEntry.title;
                showWithOptionalCrossfade(finalDecoded, crossfade);
                preferences.edit()
                        .putString("local_photo_uri", finalEntry.uri)
                        .putString("local_photo_source", savedSource)
                        .putLong("local_photo_changed", System.currentTimeMillis())
                        .apply();
            });
        });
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
        displayedPhotoUri = "";
        displayedPhotoStamp = -1L;
        displayed = "";
        ExpressiveGlass.setHomeWallpaperBackdrop(null, null, 0, 0);
        ExpressiveGlass.setDynamicSeedRgb(ExpressiveGlass.DEFAULT_SEED_RGB);
        root.setBackgroundColor(backgroundColor);
        if (caption != null) caption.setAlpha(0f);
        ++crossfadeGen;
        image.animate().cancel();
        image.setImageDrawable(null);
        image.setAlpha(1f);
        if (onWallpaperChanged != null) onWallpaperChanged.run();
        if (onWallpaperSettled != null) {
            final int gen = crossfadeGen;
            image.post(() -> {
                if (!closed && gen == crossfadeGen && onWallpaperSettled != null) onWallpaperSettled.run();
            });
        }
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
        if (closed || current == null || sharpCrispMode == crisp) return;
        if (localPhotoWallpaper && !displayedPhotoUri.isEmpty()) {
            final String targetUri = displayedPhotoUri;
            decoder.execute(() -> {
                DecodedWallpaper decoded = decodePhotoUri(targetUri, crisp);
                root.post(() -> {
                    if (closed || !targetUri.equals(displayedPhotoUri) || sharpCrispMode == crisp) {
                        if (decoded != null) decoded.recycle();
                        return;
                    }
                    if (decoded == null) return;
                    sharpCrispMode = crisp;
                    show(decoded);
                });
            });
            return;
        }
        if (displayedFile == null) return;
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
        if (isLiveVideoWallpaper() && wallpaperEnabled && !closed) {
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
        if (!isLiveVideoWallpaper() && wallpaperEnabled && !closed
                && sharpCurrent != null && blurredCurrent != null
                && !sharpCurrent.isRecycled() && !blurredCurrent.isRecycled()) {
            ExpressiveGlass.RefractionBackdrop activeBg = ExpressiveGlass.homeWallpaperRefraction();
            if (activeBg == null || activeBg.sharp != sharpCurrent || activeBg.blur != blurredCurrent) {
                ExpressiveGlass.setHomeWallpaperBackdrop(sharpCurrent, blurredCurrent, width, height);
                if (onWallpaperChanged != null) onWallpaperChanged.run();
            }
        }
        update();
        refreshWallpaperMotion();
    }

    /** Copies active Home wallpaper motion transform onto an auxiliary view (e.g. blurred backdrop veil). */
    void applyMotionTransformTo(@Nullable View dst) {
        if (dst == null) return;
        int w = dst.getWidth(), h = dst.getHeight();
        dst.setPivotX((w > 0 ? w : width) * 0.5f);
        dst.setPivotY((h > 0 ? h : height) * 0.5f);
        float s = (!isLiveVideoWallpaper() && wallpaperMotion.isRunning()) ? wallpaperMotion.currentScale() : 1f;
        float tx = (!isLiveVideoWallpaper() && wallpaperMotion.isRunning()) ? wallpaperMotion.currentTx() : 0f;
        float ty = (!isLiveVideoWallpaper() && wallpaperMotion.isRunning()) ? wallpaperMotion.currentTy() : 0f;
        dst.setScaleX(s);
        dst.setScaleY(s);
        dst.setTranslationX(tx);
        dst.setTranslationY(ty);
    }

    /** Starts, pauses, or resets slow Ken Burns motion for static Home wallpapers (never for videos). */
    void refreshWallpaperMotion() {
        if (closed || !wallpaperEnabled || isLiveVideoWallpaper() || current == null) {
            wallpaperMotion.stopImmediate();
            return;
        }
        if (homeStopped || aerialSuspended) {
            wallpaperMotion.pause();
            return;
        }
        boolean want = WallpaperMotion.shouldAnimate(
                FeaturePrefs.isWallpaperMotionEnabled(appContext),
                wallpaperEnabled,
                isLiveVideoWallpaper(),
                reducedMotion,
                true);
        if (want) {
            wallpaperMotion.attach(image);
            wallpaperMotion.start();
        } else {
            wallpaperMotion.stopAndReset();
        }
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
        addonShmMirrorActive = false;
        wallpaperMotion.pause();
        if (isLiveVideoWallpaper() && wallpaperEnabled && !closed) {
            captureAerialFreezeFrame();
            aerialVideoActive = false;
            aerialSkipTransition = false;
            if (aerialVideoView != null) {
                aerialVideoView.animate().cancel();
                aerialVideoView.setAlpha(0f);
            }
        }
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
            wallpaperMotion.pause();
            addonShmMirrorActive = false;
            if (isLiveVideoWallpaper() && wallpaperEnabled && !closed) {
                captureAerialFreezeFrame();
                aerialVideoActive = false;
                aerialSkipTransition = false;
                if (aerialVideoView != null) {
                    aerialVideoView.animate().cancel();
                    aerialVideoView.setAlpha(0f);
                }
            }
            mainHandler.removeCallbacks(aerialRetryTask);
            stopAerialPlayerAsync(false, null);
        } else if (!closed && !homeStopped && isLiveVideoWallpaper() && wallpaperEnabled
                && aerialPlayer == null && aerialVideoView != null && aerialVideoView.isAvailable()) {
            if (aerialSurface == null && aerialVideoView.getSurfaceTexture() != null) {
                aerialSurface = new Surface(aerialVideoView.getSurfaceTexture());
            }
            if (aerialSurface != null) {
                aerialRetryCount = 0;
                startNextAerial();
            }
        }
        if (!suspended) refreshWallpaperMotion();
    }

    /** Advances immediately to the next live video clip (Aerial or Local/USB) with a smooth crossfade. */
    void skipAerial() {
        if (closed || !isLiveVideoWallpaper() || !wallpaperEnabled || aerialSuspended || aerialSurface == null) return;
        aerialRetryCount = 0;
        captureAerialFreezeFrame();
        aerialSkipTransition = true;
        if (aerialVideoView != null) {
            aerialVideoView.animate().cancel();
            aerialVideoView.setAlpha(0f);
        }
        startNextAerial(true);
    }

    /** Restarts Home live video immediately if Aerial 4K/favorites or Local/USB source/order changed. */
    void refreshAerialQualityIfChanged() {
        boolean want4k = FeaturePrefs.isAerial4kEnabled(appContext);
        boolean wantFav = FeaturePrefs.isAerialFavoritesOnly(appContext);
        String wantLocalSrc = FeaturePrefs.localVideoSource(appContext);
        String wantLocalOrd = FeaturePrefs.localVideoOrder(appContext);
        boolean aerialChanged = aerialWallpaper && (want4k != lastAerial4kPref || wantFav != lastAerialFavOnlyPref);
        boolean localChanged = localVideoWallpaper
                && (!wantLocalSrc.equals(lastLocalVideoSource) || !wantLocalOrd.equals(lastLocalVideoOrder));
        lastAerial4kPref = want4k;
        lastAerialFavOnlyPref = wantFav;
        lastLocalVideoSource = wantLocalSrc;
        lastLocalVideoOrder = wantLocalOrd;
        if ((aerialChanged || localChanged) && isLiveVideoWallpaper() && wallpaperEnabled && !closed
                && !homeStopped && !aerialSuspended && aerialSurface != null) {
            aerialForce1080pFallback = false;
            if (localChanged) currentAerialUrl = null;
            skipAerial();
        }
    }

    boolean isAerialActive() {
        return isLiveVideoWallpaper() && wallpaperEnabled && !closed && !homeStopped && !aerialSuspended;
    }

    boolean isStaticMotionActive() {
        return !closed && !homeStopped && !aerialSuspended && wallpaperEnabled
                && !isLiveVideoWallpaper() && current != null && wallpaperMotion.isRunning();
    }

    long motionStartUptimeMs() {
        return wallpaperMotion.startUptimeMs();
    }

    double motionPhaseSeed() {
        return wallpaperMotion.phaseSeed();
    }

    boolean isAerialVideoRendering() {
        return isAerialActive() && aerialVideoActive;
    }

    boolean isVideoOrImageView(View v) {
        return v != null && (v == aerialVideoView || v == aerialFreezeView || v == image);
    }

    boolean hasHomeUiOverlay() {
        return aerialUiOverlayBmp != null;
    }

    boolean isAddonShmMirrorActive() {
        return addonShmMirrorActive;
    }

    void setAddonShmMirrorActive(boolean active) {
        addonShmMirrorActive = active;
    }

    /** Applies live changes from the Refraction Quality sliders (resolution tier up to Native & Hz up to 60 Hz) without restarting playback. */
    void refreshAerialSampleQualityIfChanged() {
        int tier = ExpressiveGlass.refractResolutionTier();
        int nextW = ExpressiveGlass.aerialSampleWidthForTier(tier, width, height);
        int nextH = ExpressiveGlass.aerialSampleHeightForTier(tier, width, height);
        int nextBw = ExpressiveGlass.aerialBlurWidthForSample(nextW);
        int nextBh = ExpressiveGlass.aerialBlurHeightForSample(nextH);
        int nextR = ExpressiveGlass.aerialBlurRadiusForTier(tier);
        int nextShmW = ExpressiveGlass.shmWidthForSample(nextW);
        int nextShmH = ExpressiveGlass.shmHeightForSample(nextH);
        boolean resChanged = nextW != aerialSampleW || nextH != aerialSampleH
                || nextBw != aerialBlurW || nextBh != aerialBlurH || nextR != aerialBlurRadius;
        aerialSampleW = nextW;
        aerialSampleH = nextH;
        aerialBlurW = nextBw;
        aerialBlurH = nextBh;
        aerialBlurRadius = nextR;
        lastAerialSampleMs = 0L;
        if (resChanged) {
            aerialFrameDirty = true;
            aerialUiOverlayBmp = null;
            aerialUiBufs = null;
            aerialUiCanvases = null;
            synchronized (liveShmLock) {
                if (liveShm != null && (liveShmW != nextShmW || liveShmH != nextShmH)) {
                    releaseLiveShmLocked();
                }
            }
        }
        if (!closed && isLiveVideoWallpaper() && aerialVideoActive && !homeStopped && !aerialSuspended) {
            sampleAerialFrameForGlass();
        }
    }

    /**
     * Applies live Refraction Quality slider changes (resolution tier 240x135..Native 1080p & Home/Modals/Basic Hz)
     * to static photo wallpapers as well as moving Ken Burns wallpapers without visual flicker.
     */
    void refreshWallpaperQualityIfChanged() {
        lastMotionRefractMs = 0L;
        int tier = ExpressiveGlass.refractResolutionTier();
        int nextW = ExpressiveGlass.aerialSampleWidthForTier(tier, width, height);
        int nextH = ExpressiveGlass.aerialSampleHeightForTier(tier, width, height);
        boolean resChanged = nextW != sharpTargetW || nextH != sharpTargetH;
        sharpTargetW = nextW;
        sharpTargetH = nextH;
        if (!resChanged || closed || isLiveVideoWallpaper() || current == null) return;
        final boolean crisp = sharpCrispMode;
        final int gen = ++sharpQualityGen;
        if (localPhotoWallpaper && !displayedPhotoUri.isEmpty()) {
            final String targetUri = displayedPhotoUri;
            decoder.execute(() -> {
                if (closed || gen != sharpQualityGen) return;
                DecodedWallpaper decoded = decodePhotoUri(targetUri, crisp, nextW, nextH);
                root.post(() -> {
                    if (closed || gen != sharpQualityGen || !targetUri.equals(displayedPhotoUri)) {
                        if (decoded != null) decoded.recycle();
                        return;
                    }
                    if (decoded == null) return;
                    show(decoded);
                });
            });
            return;
        }
        if (displayedFile == null) return;
        final File target = displayedFile;
        decoder.execute(() -> {
            if (closed || gen != sharpQualityGen) return;
            DecodedWallpaper decoded = decode(target, crisp, nextW, nextH);
            root.post(() -> {
                if (closed || gen != sharpQualityGen || !target.equals(displayedFile)) {
                    if (decoded != null) decoded.recycle();
                    return;
                }
                if (decoded == null) return;
                show(decoded);
            });
        });
    }

    /** Immediately triggers a fresh Aerial sample once a modal enter/exit animation settles. */
    void requestImmediateAerialSample() {
        lastAerialSampleMs = 0L;
        sampleAerialFrameForGlass();
    }

    /**
     * Captures Home's static foreground UI (icons, dock, clock, top pills, scrim/glow — excluding the raw
     * video view) once into a double-buffered ARGB Bitmap and immediately composites Frame 0 over the active
     * Aerial video via native Skia SIMD blits (zero full-res Java int[] copies) so Layer-2 modals/menus/blur
     * veil/add-ons refract both video and icons from Frame 0.
     */
    void captureHomeUiOverlayNow(Consumer<Canvas> drawForeground) {
        if (closed || !isLiveVideoWallpaper() || !wallpaperEnabled || drawForeground == null) return;
        int sampleW = aerialSampleW;
        int sampleH = aerialSampleH;
        int blurW = aerialBlurW;
        int blurH = aerialBlurH;
        int blurR = aerialBlurRadius;
        try {
            if (aerialUiBufs == null || aerialUiCanvases == null
                    || aerialUiBufs[0] == null || aerialUiBufs[0].isRecycled()
                    || aerialUiBufs[0].getWidth() != sampleW || aerialUiBufs[0].getHeight() != sampleH) {
                Bitmap b0 = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888);
                Bitmap b1 = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888);
                aerialUiBufs = new Bitmap[]{b0, b1};
                aerialUiCanvases = new Canvas[]{new Canvas(b0), new Canvas(b1)};
            }
            int uSlot = aerialUiSlot;
            aerialUiSlot ^= 1;
            Bitmap nextUiBmp = aerialUiBufs[uSlot];
            Canvas uiCanvas = aerialUiCanvases[uSlot];
            nextUiBmp.eraseColor(0);
            int saveCount = uiCanvas.save();
            uiCanvas.scale(sampleW / (float) Math.max(1, width), sampleH / (float) Math.max(1, height));
            drawForeground.accept(uiCanvas);
            uiCanvas.restoreToCount(saveCount);
            aerialUiOverlayBmp = nextUiBmp;

            final Bitmap rawS = sharpCurrent;
            final Bitmap rawB = blurredCurrent;
            if (rawS != null && rawB != null && !rawS.isRecycled() && !rawB.isRecycled()
                    && rawS.getWidth() == sampleW && rawS.getHeight() == sampleH) {
                final int sw = width;
                final int sh = height;
                ExpressiveGlass.runOnRefractThread(() -> {
                    if (closed || !isLiveVideoWallpaper() || !aerialVideoActive
                            || rawS.isRecycled() || rawB.isRecycled() || nextUiBmp.isRecycled()) {
                        return;
                    }
                    Bitmap builtCompSharp = null;
                    Bitmap builtCompBlur = null;
                    synchronized (aerialCompLock) {
                        ensureAerialCompBuffers(sampleW, sampleH, blurW, blurH);
                        if (aerialCompSharpBufs != null && aerialCompSharpCanvases != null && aerialCompBlurBufs != null
                                && aerialCompBlurPxScratch != null && aerialCompTmpScratch != null) {
                            int cSlot = aerialCompSlot;
                            aerialCompSlot ^= 1;
                            Bitmap compSharp = aerialCompSharpBufs[cSlot];
                            Canvas compCanvas = aerialCompSharpCanvases[cSlot];
                            Bitmap compBlur = aerialCompBlurBufs[cSlot];
                            compCanvas.drawBitmap(rawS, 0f, 0f, aerialOpaquePaint);
                            compCanvas.drawBitmap(nextUiBmp, 0f, 0f, null);
                            boolean gotPx = false;
                            if (blurW == sampleW && blurH == sampleH) {
                                compSharp.getPixels(aerialCompBlurPxScratch, 0, blurW, 0, 0, blurW, blurH);
                                gotPx = true;
                            } else if (aerialCompBlurStageBmp != null && aerialCompBlurStageCanvas != null) {
                                aerialCompBlurRect.set(0, 0, blurW, blurH);
                                aerialCompBlurStageCanvas.drawBitmap(compSharp, null, aerialCompBlurRect, aerialFastDownscalePaint);
                                aerialCompBlurStageBmp.getPixels(aerialCompBlurPxScratch, 0, blurW, 0, 0, blurW, blurH);
                                gotPx = true;
                            }
                            if (gotPx && ExpressiveGlass.blurPixelsInto(aerialCompBlurPxScratch, compBlur, aerialCompTmpScratch,
                                    blurW, blurH, blurR, 2)) {
                                compSharpCurrent = compSharp;
                                compBlurCurrent = compBlur;
                                builtCompSharp = compSharp;
                                builtCompBlur = compBlur;
                                if (addonShmMirrorActive) {
                                    writeFrameToLiveShm(compSharp, compBlur, ExpressiveGlass.dynamicSeedRgb(), sw, sh);
                                }
                            }
                        }
                    }
                    if (builtCompSharp != null && builtCompBlur != null) {
                        final Bitmap fSharp = builtCompSharp;
                        final Bitmap fBlur = builtCompBlur;
                        mainHandler.post(() -> {
                            if (closed || !isLiveVideoWallpaper() || !aerialVideoActive || aerialUiOverlayBmp == null) return;
                            ExpressiveGlass.setHomeAerialLiveBackdrop(rawS, rawB, fSharp, fBlur, sw, sh);
                            if (onLiveVideoFrame != null) onLiveVideoFrame.run();
                        });
                    }
                });
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
    }

    /** Clears the Home UI foreground overlay once all Layer-2 modals & add-ons over Home have closed. */
    void clearHomeUiOverlay() {
        aerialUiOverlayBmp = null;
        wallpaperMotion.setMinFrameIntervalMs(0L);
        syncAerialPlaybackPause();
        if (!closed && isLiveVideoWallpaper() && wallpaperEnabled && !homeStopped && !aerialSuspended) {
            Bitmap rawS = sharpCurrent;
            Bitmap rawB = blurredCurrent;
            if (rawS != null && rawB != null && !rawS.isRecycled() && !rawB.isRecycled()) {
                ExpressiveGlass.setHomeAerialLiveBackdrop(rawS, rawB, rawS, rawB, width, height);
            }
        }
    }

    private boolean isAllowedShmCaller(int callingUid) {
        if (callingUid == Process.myUid()) return true;
        try {
            String[] pkgs = appContext.getPackageManager().getPackagesForUid(callingUid);
            if (pkgs == null) return false;
            for (String pkg : pkgs) {
                if (MainActivity.isGlassAddon(pkg)) return true;
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    /**
     * Prepares the read-only-protected cross-process {@link SharedMemory} ring buffer streaming live
     * ~15 Hz 360x202 composite (Aerial video + Home UI) sharp & blur planes and returns an {@link IBinder}
     * provider (safe for {@code startActivity(Intent)}, which forbids raw file descriptors on Android 14).
     */
    IBinder acquireLiveShmBinderForAddon(int[] outSessionId) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1
                || closed || !isLiveVideoWallpaper() || !wallpaperEnabled || homeStopped || aerialSuspended) {
            return null;
        }
        synchronized (liveShmLock) {
            try {
                int shmW = ExpressiveGlass.shmWidthForSample(aerialSampleW);
                int shmH = ExpressiveGlass.shmHeightForSample(aerialSampleH);
                if (liveShm != null && (liveShmW != shmW || liveShmH != shmH)) {
                    releaseLiveShmLocked();
                }
                int totalBytes = ExpressiveGlass.shmTotalBytes(shmW, shmH);
                int planeBytes = shmW * shmH * 4;
                if (liveShm == null || liveShmBuf == null || liveShmPlanes == null) {
                    SharedMemory shm = SharedMemory.create("matcher_live_bg", totalBytes);
                    ByteBuffer rw = shm.mapReadWrite();
                    rw.order(ByteOrder.LITTLE_ENDIAN);
                    rw.putInt(ExpressiveGlass.SHM_OFF_MAGIC, ExpressiveGlass.SHM_MAGIC);
                    rw.putInt(ExpressiveGlass.SHM_OFF_VERSION, ExpressiveGlass.SHM_VERSION);
                    rw.putInt(ExpressiveGlass.SHM_OFF_WIDTH, shmW);
                    rw.putInt(ExpressiveGlass.SHM_OFF_HEIGHT, shmH);
                    rw.putInt(ExpressiveGlass.SHM_OFF_SLOT, 0);
                    rw.putInt(ExpressiveGlass.SHM_OFF_SEQ, 0);
                    rw.putInt(ExpressiveGlass.SHM_OFF_SESSION, 0);
                    // Restrict future mappings (in add-on processes) to read-only while keeping our RW mapping intact.
                    shm.setProtect(OsConstants.PROT_READ);
                    ByteBuffer[] planes = new ByteBuffer[4];
                    for (int s = 0; s < 2; s++) {
                        int offS = ExpressiveGlass.shmPlaneOffset(shmW, shmH, s, false);
                        ByteBuffer ps = rw.duplicate();
                        ps.position(offS);
                        ps.limit(offS + planeBytes);
                        planes[s * 2] = ps.slice();

                        int offB = ExpressiveGlass.shmPlaneOffset(shmW, shmH, s, true);
                        ByteBuffer pb = rw.duplicate();
                        pb.position(offB);
                        pb.limit(offB + planeBytes);
                        planes[s * 2 + 1] = pb.slice();
                    }
                    liveShm = shm;
                    liveShmBuf = rw;
                    liveShmPlanes = planes;
                    liveShmW = shmW;
                    liveShmH = shmH;
                }
                liveShmSessionId++;
                if (liveShmSessionId <= 0) liveShmSessionId = 1;
                liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SESSION, liveShmSessionId);
                SHM_FENCE.incrementAndGet();
                addonShmMirrorActive = true;
                Bitmap s0 = (compSharpCurrent != null && !compSharpCurrent.isRecycled()) ? compSharpCurrent : sharpCurrent;
                Bitmap b0 = (compBlurCurrent != null && !compBlurCurrent.isRecycled()) ? compBlurCurrent : blurredCurrent;
                if (s0 != null && b0 != null && !s0.isRecycled() && !b0.isRecycled()) {
                    writeFrameToLiveShmLocked(s0, b0, ExpressiveGlass.dynamicSeedRgb(), width, height);
                }
                if (outSessionId != null && outSessionId.length > 0) {
                    outSessionId[0] = liveShmSessionId;
                }
                return liveShmBinder;
            } catch (Exception | OutOfMemoryError e) {
                Log.w("TvHome.Wallpaper", "Live SharedMemory init skipped: " + e.getMessage());
                releaseLiveShmLocked();
                return null;
            }
        }
    }

    private void writeFrameToLiveShm(Bitmap sharp, Bitmap blur, int seedRgb, int screenW, int screenH) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return;
        synchronized (liveShmLock) {
            writeFrameToLiveShmLocked(sharp, blur, seedRgb, screenW, screenH);
        }
    }

    private void writeFrameToLiveShmLocked(Bitmap sharp, Bitmap blur, int seedRgb, int screenW, int screenH) {
        if (liveShmBuf == null || liveShmPlanes == null || liveShmSessionId <= 0
                || sharp == null || blur == null || sharp.isRecycled() || blur.isRecycled()
                || liveShmW <= 0 || liveShmH <= 0) {
            return;
        }
        try {
            Bitmap srcSharp = sharp;
            if (sharp.getWidth() != liveShmW || sharp.getHeight() != liveShmH) {
                if (liveShmScaleSharp == null || liveShmScaleSharp.isRecycled()
                        || liveShmScaleSharp.getWidth() != liveShmW || liveShmScaleSharp.getHeight() != liveShmH) {
                    if (liveShmScaleSharp != null && !liveShmScaleSharp.isRecycled()) liveShmScaleSharp.recycle();
                    liveShmScaleSharp = Bitmap.createBitmap(liveShmW, liveShmH, Bitmap.Config.ARGB_8888);
                    liveShmScaleSharpCanvas = new Canvas(liveShmScaleSharp);
                }
                liveShmScaleSharpCanvas.drawBitmap(sharp, null, new Rect(0, 0, liveShmW, liveShmH), liveShmScalePaint);
                srcSharp = liveShmScaleSharp;
            }
            Bitmap srcBlur = blur;
            if (blur.getWidth() != liveShmW || blur.getHeight() != liveShmH) {
                if (liveShmScaleBlur == null || liveShmScaleBlur.isRecycled()
                        || liveShmScaleBlur.getWidth() != liveShmW || liveShmScaleBlur.getHeight() != liveShmH) {
                    if (liveShmScaleBlur != null && !liveShmScaleBlur.isRecycled()) liveShmScaleBlur.recycle();
                    liveShmScaleBlur = Bitmap.createBitmap(liveShmW, liveShmH, Bitmap.Config.ARGB_8888);
                    liveShmScaleBlurCanvas = new Canvas(liveShmScaleBlur);
                }
                liveShmScaleBlurCanvas.drawBitmap(blur, null, new Rect(0, 0, liveShmW, liveShmH), liveShmScalePaint);
                srcBlur = liveShmScaleBlur;
            }
            int writeSlot = liveShmSlot ^ 1;
            ByteBuffer pSharp = liveShmPlanes[writeSlot * 2];
            ByteBuffer pBlur = liveShmPlanes[writeSlot * 2 + 1];
            pSharp.clear();
            srcSharp.copyPixelsToBuffer(pSharp);
            pBlur.clear();
            srcBlur.copyPixelsToBuffer(pBlur);
            // Store-release fence before publishing header metadata so readers never observe partial pixel copies.
            SHM_FENCE.incrementAndGet();
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SLOT, writeSlot);
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SESSION, liveShmSessionId);
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SEED, seedRgb & 0x00FFFFFF);
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SCREEN_W, Math.max(1, screenW));
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SCREEN_H, Math.max(1, screenH));
            liveShmSeq++;
            if (liveShmSeq <= 0) liveShmSeq = 1;
            liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SEQ, liveShmSeq);
            SHM_FENCE.incrementAndGet();
            liveShmSlot = writeSlot;
        } catch (RuntimeException ignored) {
        }
    }

    private void releaseLiveShm() {
        addonShmMirrorActive = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return;
        synchronized (liveShmLock) {
            releaseLiveShmLocked();
        }
    }

    private void releaseLiveShmLocked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return;
        if (liveShmBuf != null) {
            try {
                liveShmBuf.putInt(ExpressiveGlass.SHM_OFF_SESSION, 0);
                SHM_FENCE.incrementAndGet();
                SharedMemory.unmap(liveShmBuf);
            } catch (RuntimeException ignored) {
            }
            liveShmBuf = null;
        }
        liveShmPlanes = null;
        if (liveShm != null) {
            try {
                liveShm.close();
            } catch (RuntimeException ignored) {
            }
            liveShm = null;
        }
        liveShmSessionId = 0;
        liveShmSeq = 0;
        if (liveShmScaleSharp != null && !liveShmScaleSharp.isRecycled()) liveShmScaleSharp.recycle();
        liveShmScaleSharp = null;
        liveShmScaleSharpCanvas = null;
        if (liveShmScaleBlur != null && !liveShmScaleBlur.isRecycled()) liveShmScaleBlur.recycle();
        liveShmScaleBlur = null;
        liveShmScaleBlurCanvas = null;
    }

    Bitmap blurred() {
        return blurredCurrent;
    }

    /** True when a decoded wallpaper or active Aerial video (with readability scrim) is active on screen. */
    boolean hasActiveWallpaper() {
        return current != null || (isLiveVideoWallpaper() && wallpaperEnabled);
    }

    void setOnWallpaperChanged(Runnable listener) {
        onWallpaperChanged = listener;
    }

    void setOnWallpaperSettled(Runnable listener) {
        onWallpaperSettled = listener;
    }

    void setOnLiveVideoFrame(Runnable listener) {
        onLiveVideoFrame = listener;
    }

    void setHasOpenModalOrAddon(@Nullable java.util.function.BooleanSupplier supplier) {
        hasOpenModalOrAddon = supplier;
    }

    void setHasLargeModalOrAddon(@Nullable java.util.function.BooleanSupplier supplier) {
        hasLargeModalOrAddon = supplier;
    }

    /**
     * Pure-JVM gate mirroring {@link WallpaperMotion}: pauses live video wallpapers behind large menus
     * &amp; full add-ons, and pauses behind compact popups (e.g. Media Mini-Player) while the wobbly focus
     * ring is actively gliding — resuming cleanly from the exact same frame when settled or closed.
     */
    static boolean shouldPauseAerialPlayback(boolean hasLargeModalOrAddon,
                                             boolean hasCompactModal,
                                             boolean modalInteractionActive) {
        return hasLargeModalOrAddon || (hasCompactModal && modalInteractionActive);
    }

    private boolean wantsAerialPausedForUi() {
        boolean large = hasLargeModalOrAddon != null && hasLargeModalOrAddon.getAsBoolean();
        boolean anyModal = (hasOpenModalOrAddon != null && hasOpenModalOrAddon.getAsBoolean())
                || aerialUiOverlayBmp != null || addonShmMirrorActive;
        boolean compact = anyModal && !large;
        return shouldPauseAerialPlayback(large, compact, ExpressiveGlass.isModalInteractionActive());
    }

    /** Called when D-pad/wobbly-focus motion occurs inside any modal or add-on (thread-safe). */
    void onModalInteractionNoted() {
        if (closed || !isLiveVideoWallpaper() || !aerialVideoActive || homeStopped || aerialSuspended) return;
        Runnable syncAndArmResume = () -> {
            if (closed) return;
            syncAerialPlaybackPause();
            if (aerialPausedForModal && (hasLargeModalOrAddon == null || !hasLargeModalOrAddon.getAsBoolean())) {
                mainHandler.removeCallbacks(aerialPlaybackSyncTask);
                mainHandler.postDelayed(aerialPlaybackSyncTask, 470L);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            syncAndArmResume.run();
        } else {
            mainHandler.post(syncAndArmResume);
        }
    }

    /**
     * Synchronizes Home Aerial / Local Video {@link MediaPlayer} pause/resume state with open menus,
     * add-ons, and wobbly focus-ring bursts so the video freezes in exact lockstep with Liquid Glass
     * and resumes seamlessly from the exact same frame without seeking or dropping frames.
     */
    void syncAerialPlaybackPause() {
        if (closed || !isLiveVideoWallpaper() || homeStopped || aerialSuspended) return;
        MediaPlayer mp = aerialPlayer;
        if (mp == null || !aerialPrepared || !aerialVideoActive) return;
        boolean wantPause = wantsAerialPausedForUi();
        if (wantPause) {
            if (!aerialPausedForModal) {
                try {
                    if (mp.isPlaying()) mp.pause();
                    aerialPausedForModal = true;
                } catch (IllegalStateException ignored) {
                }
                // Snapshot this exact paused frame into Liquid Glass so the refracted bezel matches 1:1.
                aerialFrameDirty = true;
                lastAerialSampleMs = 0L;
                sampleAerialFrameForGlass(true);
            }
            if (hasLargeModalOrAddon == null || !hasLargeModalOrAddon.getAsBoolean()) {
                mainHandler.removeCallbacks(aerialPlaybackSyncTask);
                mainHandler.postDelayed(aerialPlaybackSyncTask, 470L);
            }
        } else if (aerialPausedForModal) {
            aerialPausedForModal = false;
            mainHandler.removeCallbacks(aerialPlaybackSyncTask);
            try {
                if (!mp.isPlaying()) mp.start();
            } catch (IllegalStateException ignored) {
            }
            lastAerialSampleMs = 0L;
            sampleAerialFrameForGlass(false);
        }
    }

    /** Drops the wallpaper texture when Home is hidden and Android asks the process to free memory. */
    void releaseForMemoryPressure() {
        if (aerialPlayer != null || aerialSharpBufs != null || aerialFreezeBitmap != null || liveShm != null) {
            mainHandler.removeCallbacks(aerialRetryTask);
            stopAerialPlayerAsync(false, null);
            aerialVideoActive = false;
            aerialUiOverlayBmp = null;
            clearAerialFreezeFrame();
            releaseLiveShm();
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

    private ImageView activeFadeOverlay;

    void close() {
        close(true);
    }

    void close(boolean releaseSharedStatic) {
        active = false;
        homeStopped = true;
        closed = true;
        wallpaperMotion.stopImmediate();
        mainHandler.removeCallbacksAndMessages(null);
        ImageView fade = activeFadeOverlay;
        activeFadeOverlay = null;
        if (fade != null) {
            fade.animate().cancel();
            fade.setImageDrawable(null);
            if (fade.getParent() instanceof ViewGroup) {
                ((ViewGroup) fade.getParent()).removeView(fade);
            }
        }
        teardownAerialLive(releaseSharedStatic);
        decoder.shutdownNow();
    }

    // ---- Apple TV Aerial Live Home Video Engine --------------------------------------------------

    private final Runnable aerialRetryTask = () -> {
        if (!closed && isLiveVideoWallpaper() && wallpaperEnabled && !homeStopped && !aerialSuspended && aerialSurface != null) {
            startNextAerial();
        }
    };

    private void ensureAerialAttached() {
        if (aerialVideoView != null) return;
        ImageView freeze = new ImageView(appContext);
        freeze.setScaleType(ImageView.ScaleType.CENTER_CROP);
        freeze.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        freeze.setVisibility(View.GONE);
        TextureView tv = new TextureView(appContext);
        tv.setAlpha(0f);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                releaseAerialSurface();
                aerialSurface = new Surface(st);
                if (!closed && isLiveVideoWallpaper() && wallpaperEnabled && !homeStopped && !aerialSuspended) {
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
        aerialFreezeView = freeze;
        aerialVideoView = tv;
        aerialScrimView = scrim;
        updateAerialScrimDrawable();
        imageHost.addView(freeze, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        imageHost.addView(tv, 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        imageHost.addView(scrim, 2, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Captures a crisp 960x540 frozen frame underneath TextureView for 0 ms black-free resume & clip crossfades. */
    private void captureAerialFreezeFrame() {
        if (aerialFreezeView == null || closed) return;
        Bitmap snap = null;
        try {
            if (aerialVideoView != null && aerialVideoView.isAvailable() && aerialVideoActive) {
                snap = aerialVideoView.getBitmap(960, 540);
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
        if (snap == null && sharpCurrent != null && !sharpCurrent.isRecycled()) {
            try {
                snap = sharpCurrent.copy(Bitmap.Config.ARGB_8888, false);
            } catch (RuntimeException | OutOfMemoryError ignored) {
            }
        }
        if (snap == null) return;
        aerialFreezeBitmap = snap;
        aerialFreezeView.setImageBitmap(snap);
        aerialFreezeView.setAlpha(1f);
        aerialFreezeView.setVisibility(View.VISIBLE);
        if (aerialScrimView != null) {
            aerialScrimView.animate().cancel();
            aerialScrimView.setAlpha(1f);
        }
        root.setBackground(null);
    }

    private void clearAerialFreezeFrame() {
        if (aerialFreezeView != null) {
            aerialFreezeView.setImageDrawable(null);
            aerialFreezeView.setVisibility(View.GONE);
        }
        // Drop reference rather than immediate recycle so HWUI RenderThread never reads a freed buffer.
        aerialFreezeBitmap = null;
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
        teardownAerialLive(true);
    }

    private void teardownAerialLive(boolean releaseSharedStatic) {
        mainHandler.removeCallbacks(aerialRetryTask);
        aerialVideoActive = false;
        aerialSkipTransition = false;
        aerialUiOverlayBmp = null;
        stopAerialPlayerAsync(true, null);
        releaseLiveShm();
        if (releaseSharedStatic) {
            ExpressiveGlass.clearHomeAerialLiveBackdrop();
        }
        clearAerialFreezeFrame();
        if (aerialFreezeView != null) {
            imageHost.removeView(aerialFreezeView);
            aerialFreezeView = null;
        }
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

    private void ensureAerialSampleBuffers(int w, int h, int bw, int bh) {
        boolean needStage = (bw != w || bh != h);
        if (aerialSharpBufs != null && aerialBlurBufs != null
                && aerialSharpBufs[0] != null && !aerialSharpBufs[0].isRecycled()
                && aerialBlurBufs[0] != null && !aerialBlurBufs[0].isRecycled()
                && aerialSharpBufs[0].getWidth() == w && aerialSharpBufs[0].getHeight() == h
                && aerialBlurBufs[0].getWidth() == bw && aerialBlurBufs[0].getHeight() == bh
                && (!needStage || (aerialBlurStageBmp != null && !aerialBlurStageBmp.isRecycled()
                && aerialBlurStageBmp.getWidth() == bw && aerialBlurStageBmp.getHeight() == bh
                && aerialBlurStageCanvas != null))
                && aerialBlurPxScratch != null && aerialBlurPxScratch.length == bw * bh
                && aerialTmpScratch != null && aerialTmpScratch.length == bw * bh) {
            return;
        }
        try {
            aerialSharpBufs = new Bitmap[]{
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            };
            aerialBlurBufs = new Bitmap[]{
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            };
            if (needStage) {
                aerialBlurStageBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                aerialBlurStageCanvas = new Canvas(aerialBlurStageBmp);
            } else {
                aerialBlurStageBmp = null;
                aerialBlurStageCanvas = null;
            }
            aerialBlurPxScratch = new int[bw * bh];
            aerialTmpScratch = new int[bw * bh];
        } catch (OutOfMemoryError ignored) {
            aerialSharpBufs = null;
            aerialBlurBufs = null;
            aerialBlurStageBmp = null;
            aerialBlurStageCanvas = null;
            aerialBlurPxScratch = null;
            aerialTmpScratch = null;
            if (w > 320 || h > 180) {
                aerialSampleW = 320;
                aerialSampleH = 180;
                aerialBlurW = 320;
                aerialBlurH = 180;
                aerialBlurRadius = 10;
            }
        }
    }

    private void ensureAerialCompBuffers(int w, int h, int bw, int bh) {
        boolean needStage = (bw != w || bh != h);
        if (aerialCompSharpBufs != null && aerialCompSharpCanvases != null && aerialCompBlurBufs != null
                && aerialCompSharpBufs[0] != null && !aerialCompSharpBufs[0].isRecycled()
                && aerialCompBlurBufs[0] != null && !aerialCompBlurBufs[0].isRecycled()
                && aerialCompSharpBufs[0].getWidth() == w && aerialCompSharpBufs[0].getHeight() == h
                && aerialCompBlurBufs[0].getWidth() == bw && aerialCompBlurBufs[0].getHeight() == bh
                && (!needStage || (aerialCompBlurStageBmp != null && !aerialCompBlurStageBmp.isRecycled()
                && aerialCompBlurStageBmp.getWidth() == bw && aerialCompBlurStageBmp.getHeight() == bh
                && aerialCompBlurStageCanvas != null))
                && aerialCompBlurPxScratch != null && aerialCompBlurPxScratch.length == bw * bh
                && aerialCompTmpScratch != null && aerialCompTmpScratch.length == bw * bh) {
            return;
        }
        try {
            Bitmap cs0 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Bitmap cs1 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            aerialCompSharpBufs = new Bitmap[]{cs0, cs1};
            aerialCompSharpCanvases = new Canvas[]{new Canvas(cs0), new Canvas(cs1)};
            aerialCompBlurBufs = new Bitmap[]{
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            };
            if (needStage) {
                aerialCompBlurStageBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                aerialCompBlurStageCanvas = new Canvas(aerialCompBlurStageBmp);
            } else {
                aerialCompBlurStageBmp = null;
                aerialCompBlurStageCanvas = null;
            }
            aerialCompBlurPxScratch = new int[bw * bh];
            aerialCompTmpScratch = new int[bw * bh];
        } catch (OutOfMemoryError ignored) {
            aerialCompSharpBufs = null;
            aerialCompSharpCanvases = null;
            aerialCompBlurBufs = null;
            aerialCompBlurStageBmp = null;
            aerialCompBlurStageCanvas = null;
            aerialCompBlurPxScratch = null;
            aerialCompTmpScratch = null;
        }
    }

    private void releaseAerialSampleBuffers() {
        final Bitmap[] sharpToFree = aerialSharpBufs;
        final Bitmap[] blurToFree = aerialBlurBufs;
        final Bitmap stageToFree = aerialBlurStageBmp;
        final Bitmap[] uiToFree = aerialUiBufs;
        aerialSharpBufs = null;
        aerialBlurBufs = null;
        aerialBlurStageBmp = null;
        aerialBlurStageCanvas = null;
        aerialBlurPxScratch = null;
        aerialTmpScratch = null;
        aerialUiOverlayBmp = null;
        aerialUiBufs = null;
        aerialUiCanvases = null;
        final Bitmap[] compSharpToFree;
        final Bitmap[] compBlurToFree;
        final Bitmap compStageToFree;
        synchronized (aerialCompLock) {
            compSharpToFree = aerialCompSharpBufs;
            compBlurToFree = aerialCompBlurBufs;
            compStageToFree = aerialCompBlurStageBmp;
            aerialCompSharpBufs = null;
            aerialCompSharpCanvases = null;
            aerialCompBlurBufs = null;
            aerialCompBlurStageBmp = null;
            aerialCompBlurStageCanvas = null;
            aerialCompBlurPxScratch = null;
            aerialCompTmpScratch = null;
            compSharpCurrent = null;
            compBlurCurrent = null;
        }
        // Barrier on refractExec guarantees any in-flight sampleAerialFrameForGlass finishes before recycling.
        if (sharpToFree != null || blurToFree != null || stageToFree != null || uiToFree != null
                || compSharpToFree != null || compBlurToFree != null || compStageToFree != null) {
            ExpressiveGlass.runOnRefractThread(() -> {
                recycleAll(sharpToFree);
                recycleAll(blurToFree);
                if (stageToFree != null && !stageToFree.isRecycled()) stageToFree.recycle();
                recycleAll(uiToFree);
                recycleAll(compSharpToFree);
                recycleAll(compBlurToFree);
                if (compStageToFree != null && !compStageToFree.isRecycled()) compStageToFree.recycle();
            });
        }
    }

    private static void recycleAll(@Nullable Bitmap[] arr) {
        if (arr == null) return;
        for (Bitmap b : arr) {
            if (b != null && !b.isRecycled()) b.recycle();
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

    private volatile boolean liquidClockEnabled;
    private int aerialStartGen;

    void refreshLiquidClockEnabled() {
        liquidClockEnabled = FeaturePrefs.isLiquidClockEnabled(appContext);
    }

    /** Shared serialized hardware video decoder release queue (Home WallpaperPlayer + Screensaver ClockScene). */
    static void submitVideoRelease(Runnable releaseTask) {
        AERIAL_RELEASE_EXECUTOR.execute(releaseTask);
    }

    /** Runs {@code onMain} on the UI thread strictly after every queued HW MediaPlayer release has completed. */
    static void runAfterVideoReleaseOnMain(Runnable onMain) {
        final Handler main = new Handler(Looper.getMainLooper());
        AERIAL_RELEASE_EXECUTOR.execute(() -> main.post(onMain));
    }

    private void startNextAerial() {
        startNextAerial(false);
    }

    private void startNextAerial(boolean manualSkip) {
        if (closed || !isLiveVideoWallpaper() || !wallpaperEnabled || homeStopped || aerialSuspended || aerialSurface == null) {
            return;
        }
        final int startGen = ++aerialStartGen;
        stopAerialPlayerAsync(false, null);
        lastAerialSampleMs = 0L;
        aerialFrameDirty = true;

        final boolean isLocal = localVideoWallpaper;
        if (isLocal) {
            final String prevUrl = currentAerialUrl;
            decoder.execute(() -> {
                int[] countOut = new int[1];
                int[] totalOut = new int[1];
                LocalVideoCatalog.VideoEntry entry = LocalVideoCatalog.pickNext(
                        appContext, prevUrl, random, countOut, totalOut, manualSkip);
                runAfterVideoReleaseOnMain(() -> {
                    if (closed || startGen != aerialStartGen || !isLiveVideoWallpaper()
                            || !wallpaperEnabled || homeStopped || aerialSuspended || aerialSurface == null) {
                        return;
                    }
                    localVideoPlaylistCount = countOut[0];
                    localVideoTotalCount = totalOut[0];
                    if (manualSkip) {
                        lastLocalVideoSource = FeaturePrefs.localVideoSource(appContext);
                    }
                    if (entry == null) {
                        currentAerialUrl = null;
                        aerialVideoActive = false;
                        aerialSkipTransition = false;
                        clearAerialFreezeFrame();
                        ExpressiveGlass.clearHomeAerialLiveBackdrop();
                        root.setBackgroundColor(backgroundColor);
                        return;
                    }
                    currentAerialUrl = entry.uri;
                    launchAerialMediaPlayer(startGen, true, false, countOut[0] <= 1, entry.uri);
                });
            });
            return;
        }
        AerialCatalog.Clip clip = AerialCatalog.pick(
                appContext, isNightNowForAerial(), currentAerialUrl, random, aerialForce1080pFallback);
        currentAerialUrl = clip.url;
        runAfterVideoReleaseOnMain(() -> {
            if (closed || startGen != aerialStartGen || !isLiveVideoWallpaper()
                    || !wallpaperEnabled || homeStopped || aerialSuspended || aerialSurface == null) {
                return;
            }
            launchAerialMediaPlayer(startGen, false, clip.is4k, false, clip.url);
        });
    }

    private void launchAerialMediaPlayer(int startGen, boolean isLocal, boolean is4kClip,
                                         boolean loopSingle, String dataSourceUri) {
        if (closed || startGen != aerialStartGen || aerialSurface == null) return;
        aerialPrepared = false;
        aerialPausedForModal = false;
        aerialPauseAfterFirstFrame = false;
        mainHandler.removeCallbacks(aerialPlaybackSyncTask);
        MediaPlayer mp = new MediaPlayer();
        aerialPlayer = mp;
        try {
            mp.setSurface(aerialSurface);
            mp.setVolume(0f, 0f);
            mp.setLooping(loopSingle);
            if (isLocal) {
                LocalVideoCatalog.setDataSource(mp, appContext, dataSourceUri);
            } else {
                mp.setDataSource(dataSourceUri);
            }
            mp.setOnVideoSizeChangedListener((player, vw, vh) -> {
                if (player == aerialPlayer) applyAerialCenterCrop(vw, vh);
            });
            mp.setOnPreparedListener(player -> {
                if (closed || homeStopped || aerialSuspended || player != aerialPlayer) return;
                aerialPrepared = true;
                aerialPauseAfterFirstFrame = wantsAerialPausedForUi();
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
                    boolean hadFreeze = aerialFreezeView != null && aerialFreezeView.getVisibility() == View.VISIBLE;
                    long fadeDur = hadFreeze ? (aerialSkipTransition ? 420L : 240L) : 680L;
                    aerialSkipTransition = false;
                    if (aerialVideoView != null) {
                        aerialVideoView.animate().cancel();
                        aerialVideoView.animate().alpha(1f).setDuration(fadeDur)
                                .setInterpolator(Motion.easeOutExpo())
                                .withEndAction(() -> {
                                    if (!closed && aerialVideoActive) clearAerialFreezeFrame();
                                }).start();
                    }
                    if (aerialScrimView != null && aerialScrimView.getAlpha() < 0.999f) {
                        aerialScrimView.animate().cancel();
                        aerialScrimView.animate().alpha(1f).setDuration(fadeDur)
                                .setInterpolator(Motion.easeOutExpo()).start();
                    }
                    aerialFrameDirty = true;
                    lastAerialSampleMs = 0L;
                    sampleAerialFrameForGlass(true);
                    if (aerialPauseAfterFirstFrame || wantsAerialPausedForUi()) {
                        aerialPauseAfterFirstFrame = false;
                        mainHandler.removeCallbacks(aerialPlaybackSyncTask);
                        mainHandler.postDelayed(aerialPlaybackSyncTask, 80L);
                    }
                }
                return false;
            });
            mp.setOnCompletionListener(player -> {
                if (!loopSingle && !closed && !homeStopped && !aerialSuspended && player == aerialPlayer) {
                    skipAerial();
                }
            });
            mp.setOnErrorListener((player, what, extra) -> {
                if (player == aerialPlayer) {
                    if (is4kClip) aerialForce1080pFallback = true;
                    stopAerialPlayerAsync(false, null);
                    if (!closed && !homeStopped && !aerialSuspended && aerialRetryCount < 3) {
                        aerialRetryCount++;
                        mainHandler.removeCallbacks(aerialRetryTask);
                        mainHandler.postDelayed(aerialRetryTask, 900L);
                    } else {
                        aerialVideoActive = false;
                        aerialSkipTransition = false;
                        clearAerialFreezeFrame();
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
        aerialPrepared = false;
        aerialPausedForModal = false;
        aerialPauseAfterFirstFrame = false;
        mainHandler.removeCallbacks(aerialPlaybackSyncTask);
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
     * Top Pills, Liquid Clock (raw video), and any open Liquid Glass modal/menu/Control Center/add-on
     * (video composited live with Home icons & dock + cross-process SharedMemory stream).
     */
    private void sampleAerialFrameForGlass() {
        sampleAerialFrameForGlass(false);
    }

    private void sampleAerialFrameForGlass(boolean forceSnapshot) {
        if (closed || !isLiveVideoWallpaper() || !aerialVideoActive || homeStopped || aerialSuspended
                || aerialVideoView == null || !aerialVideoView.isAvailable()) {
            return;
        }
        // Zero-overhead basic mode: only skip sampling completely when Optics, Backdrop Blur, Frosted Fill,
        // and Add-on SHM mirror are ALL off. Without AGSL optics, Dock/Pills/frosted menus are a 0.1ms GPU blit,
        // so refresh smoothly at ~8 Hz (125 ms) on Home and ~4.5 Hz (220 ms) behind open menus/windows!
        boolean opticsOn = ExpressiveGlass.isHomeLiquidOpticsEnabled();
        boolean needBasicGlass = ExpressiveGlass.isHomeBackdropBlurEnabled()
                || ExpressiveGlass.isGlassFrostedFillEnabled()
                || liquidClockEnabled;
        if (!opticsOn && !addonShmMirrorActive && !needBasicGlass) {
            return;
        }
        // When video playback is paused behind an open menu/add-on or during wobbly focus motion, skip
        // redundant readbacks once the exact paused frame has already been snapshotted into Liquid Glass.
        if (!forceSnapshot && aerialPausedForModal && !aerialFrameDirty) return;
        // Pause CPU readback & software blur during modal glides OR active D-pad/scroll bursts in modals/add-ons
        // so Mali-G310 stays 100% dedicated to 60 FPS focus-ring motion without GPU queue contention.
        boolean hasModalOrAddon = aerialUiOverlayBmp != null || addonShmMirrorActive;
        if (!forceSnapshot && ExpressiveGlass.isModalMotionActive()) return;
        if (!forceSnapshot && hasModalOrAddon && ExpressiveGlass.isModalInteractionActive()) return;
        long now = SystemClock.uptimeMillis();
        long sampleIntervalMs = (forceSnapshot || aerialFrameDirty || blurredCurrent == null)
                ? 0L
                : (opticsOn
                        ? ExpressiveGlass.aerialSampleIntervalMs(hasModalOrAddon)
                        : ExpressiveGlass.aerialBasicSampleIntervalMs(hasModalOrAddon));
        if (hasModalOrAddon && sampleIntervalMs > 0L && !ExpressiveGlass.isHomeBackdropBlurEnabled()) {
            long behindInterval = ExpressiveGlass.refractBehindIntervalMs();
            if (behindInterval < sampleIntervalMs) sampleIntervalMs = behindInterval;
        }
        // When a separate-process glass add-on is open over live Aerial video, cap cross-process SHM + Home
        // readback to <= 12 Hz (83 ms) so two independent HWUI GL contexts never saturate Mali-G310's queue.
        if (!forceSnapshot && addonShmMirrorActive && !aerialFrameDirty && blurredCurrent != null && sampleIntervalMs < 83L) {
            sampleIntervalMs = 83L;
        }
        if (now - lastAerialSampleMs < sampleIntervalMs) return;
        if (!aerialSampleBusy.compareAndSet(false, true)) {
            if (forceSnapshot) {
                aerialFrameDirty = true;
                mainHandler.postDelayed(() -> sampleAerialFrameForGlass(true), 25L);
            }
            return;
        }
        lastAerialSampleMs = now;
        final int sampleW = aerialSampleW;
        final int sampleH = aerialSampleH;
        final int blurW = aerialBlurW;
        final int blurH = aerialBlurH;
        final int blurR = aerialBlurRadius;
        ensureAerialSampleBuffers(sampleW, sampleH, blurW, blurH);
        if (aerialSharpBufs == null || aerialBlurBufs == null) {
            aerialSampleBusy.set(false);
            return;
        }
        final int slot = aerialBufSlot;
        aerialBufSlot ^= 1;
        final Bitmap sharp = aerialSharpBufs[slot];
        final Bitmap blur = aerialBlurBufs[slot];
        final Bitmap blurStageBmp = aerialBlurStageBmp;
        final Canvas blurStageCanvas = aerialBlurStageCanvas;
        if (sharp == null || blur == null || sharp.isRecycled() || blur.isRecycled()
                || sharp.getWidth() != sampleW || sharp.getHeight() != sampleH
                || blur.getWidth() != blurW || blur.getHeight() != blurH) {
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
        final int[] blurPx = aerialBlurPxScratch;
        final int[] tmp = aerialTmpScratch;
        final int sw = width;
        final int sh = height;
        final int bn = blurW * blurH;
        final Bitmap prevBlurred = blurredCurrent;
        ExpressiveGlass.runOnRefractThread(() -> {
            try {
                if (closed || !isLiveVideoWallpaper() || !aerialVideoActive || blurPx == null || tmp == null
                        || blurPx.length < bn || tmp.length < bn) return;
                final Bitmap uiBmp = aerialUiOverlayBmp;
                final boolean uiMatches = uiBmp != null && !uiBmp.isRecycled()
                        && uiBmp.getWidth() == sampleW && uiBmp.getHeight() == sampleH;
                final boolean mirrorAddon = addonShmMirrorActive;
                // When Home is fully covered by the blurred backdrop veil behind an open modal/add-on,
                // skip the redundant raw Home blur pass and only blur the composited modal plane (2x faster).
                final boolean skipRawBlur = uiMatches && ExpressiveGlass.isHomeBackdropBlurEnabled()
                        && prevBlurred != null && !prevBlurred.isRecycled()
                        && prevBlurred.getWidth() == blurW && prevBlurred.getHeight() == blurH;

                int nextSeed = -1;
                Bitmap builtRawBlur = prevBlurred;
                if (!skipRawBlur) {
                    if (blurW == sampleW && blurH == sampleH) {
                        sharp.getPixels(blurPx, 0, blurW, 0, 0, blurW, blurH);
                    } else if (blurStageBmp != null && blurStageCanvas != null && !blurStageBmp.isRecycled()) {
                        aerialRawBlurRect.set(0, 0, blurW, blurH);
                        blurStageCanvas.drawBitmap(sharp, null, aerialRawBlurRect, aerialFastDownscalePaint);
                        blurStageBmp.getPixels(blurPx, 0, blurW, 0, 0, blurW, blurH);
                    } else {
                        return;
                    }
                    if (!ExpressiveGlass.blurPixelsInto(blurPx, blur, tmp, blurW, blurH, blurR, 2)) return;
                    builtRawBlur = blur;
                    if (extractSeed) nextSeed = ExpressiveGlass.extractSeedRgb(blurPx);
                }

                Bitmap builtCompSharp = null;
                Bitmap builtCompBlur = null;
                if (uiMatches) {
                    synchronized (aerialCompLock) {
                        ensureAerialCompBuffers(sampleW, sampleH, blurW, blurH);
                        if (aerialCompSharpBufs != null && aerialCompSharpCanvases != null && aerialCompBlurBufs != null
                                && aerialCompBlurPxScratch != null && aerialCompTmpScratch != null
                                && aerialCompBlurPxScratch.length >= bn && aerialCompTmpScratch.length >= bn) {
                            int cSlot = aerialCompSlot;
                            aerialCompSlot ^= 1;
                            Bitmap cs = aerialCompSharpBufs[cSlot];
                            Canvas compCanvas = aerialCompSharpCanvases[cSlot];
                            Bitmap cb = aerialCompBlurBufs[cSlot];
                            // Native Skia SIMD blit (SRC copy + SrcOver alpha blend) — zero full-res int[] copies!
                            compCanvas.drawBitmap(sharp, 0f, 0f, aerialOpaquePaint);
                            compCanvas.drawBitmap(uiBmp, 0f, 0f, null);
                            boolean gotCompPx = false;
                            if (blurW == sampleW && blurH == sampleH) {
                                cs.getPixels(aerialCompBlurPxScratch, 0, blurW, 0, 0, blurW, blurH);
                                gotCompPx = true;
                            } else if (aerialCompBlurStageBmp != null && aerialCompBlurStageCanvas != null
                                    && !aerialCompBlurStageBmp.isRecycled()) {
                                aerialCompBlurRect.set(0, 0, blurW, blurH);
                                aerialCompBlurStageCanvas.drawBitmap(cs, null, aerialCompBlurRect, aerialFastDownscalePaint);
                                aerialCompBlurStageBmp.getPixels(aerialCompBlurPxScratch, 0, blurW, 0, 0, blurW, blurH);
                                gotCompPx = true;
                            }
                            if (gotCompPx && ExpressiveGlass.blurPixelsInto(aerialCompBlurPxScratch, cb,
                                    aerialCompTmpScratch, blurW, blurH, blurR, 2)) {
                                compSharpCurrent = cs;
                                compBlurCurrent = cb;
                                builtCompSharp = cs;
                                builtCompBlur = cb;
                                if (extractSeed && nextSeed < 0) {
                                    nextSeed = ExpressiveGlass.extractSeedRgb(aerialCompBlurPxScratch);
                                }
                            }
                        }
                    }
                }
                if (builtRawBlur == null || builtRawBlur.isRecycled()) {
                    if (builtCompBlur != null) builtRawBlur = builtCompBlur;
                    else return;
                }
                final int effectiveSeed = nextSeed >= 0
                        ? ExpressiveGlass.mixRgb(ExpressiveGlass.dynamicSeedRgb(), nextSeed, 0.28f)
                        : ExpressiveGlass.dynamicSeedRgb();
                if (mirrorAddon) {
                    Bitmap shmS = builtCompSharp != null ? builtCompSharp : sharp;
                    Bitmap shmB = builtCompBlur != null ? builtCompBlur : builtRawBlur;
                    writeFrameToLiveShm(shmS, shmB, effectiveSeed, sw, sh);
                }
                final int finalNextSeed = nextSeed;
                final Bitmap finalRawBlur = builtRawBlur;
                final Bitmap finalCompSharp = builtCompSharp;
                final Bitmap finalCompBlur = builtCompBlur;
                mainHandler.post(() -> {
                    if (closed || !isLiveVideoWallpaper() || !aerialVideoActive) return;
                    if (finalNextSeed >= 0) {
                        ExpressiveGlass.setDynamicSeedRgb(effectiveSeed);
                    }
                    sharpCurrent = sharp;
                    blurredCurrent = finalRawBlur;
                    aerialFrameDirty = false;
                    boolean wantComp = (aerialUiOverlayBmp != null || addonShmMirrorActive)
                            && finalCompSharp != null && finalCompBlur != null;
                    ExpressiveGlass.setHomeAerialLiveBackdrop(
                            sharp, finalRawBlur,
                            wantComp ? finalCompSharp : sharp,
                            wantComp ? finalCompBlur : finalRawBlur,
                            sw, sh);
                    if (onLiveVideoFrame != null) onLiveVideoFrame.run();
                });
            } finally {
                aerialSampleBusy.set(false);
            }
        });
    }

    void update() {
        if (!active || closed || loading || !wallpaperEnabled || isLiveVideoWallpaper()) return;
        if (localPhotoWallpaper) {
            long changed = preferences.getLong("local_photo_changed", 0L);
            boolean sourceChanged = !FeaturePrefs.localPhotoSource(appContext).equals(lastLocalPhotoSource);
            boolean due = interval > 0L && WallpaperRotation.due(changed, System.currentTimeMillis(), interval);
            if (current == null || sourceChanged || due) {
                lastLocalPhotoSource = FeaturePrefs.localPhotoSource(appContext);
                loadLocalPhotoAsync(due, true, sourceChanged);
            }
            return;
        }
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
        if (wallpaperMotion.isRunning()) {
            ExpressiveGlass.applyHomeWallpaperMotionTransform(
                    wallpaperMotion.currentScale(), wallpaperMotion.currentTx(), wallpaperMotion.currentTy());
        }
        final int gen = ++crossfadeGen;
        image.animate().cancel();
        if (crossfade && old != null && !old.isRecycled()) {
            ImageView prevFade = activeFadeOverlay;
            if (prevFade != null) {
                prevFade.animate().cancel();
                prevFade.setImageDrawable(null);
                imageHost.removeView(prevFade);
                activeFadeOverlay = null;
            }
            // Brief overlay holds the old bitmap while the new wallpaper fades in cleanly over 280 ms (zero black flash).
            final ImageView fadeOverlay = new ImageView(appContext);
            activeFadeOverlay = fadeOverlay;
            fadeOverlay.setScaleType(ImageView.ScaleType.CENTER_CROP);
            fadeOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            fadeOverlay.setImageBitmap(old);
            WallpaperMotion.copyTransform(image, fadeOverlay);
            int idx = imageHost.indexOfChild(image);
            imageHost.addView(fadeOverlay, idx >= 0 ? idx + 1 : 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.setBackground(null);
            image.setImageBitmap(pair.main);
            image.setAlpha(1f);
            fadeOverlay.animate().alpha(0f).setDuration(280L).setInterpolator(Motion.easeOutExpo())
                    .withEndAction(() -> {
                        if (activeFadeOverlay == fadeOverlay) activeFadeOverlay = null;
                        fadeOverlay.setImageDrawable(null);
                        imageHost.removeView(fadeOverlay);
                        if (!closed && gen == crossfadeGen && onWallpaperSettled != null) {
                            image.post(() -> {
                                if (!closed && gen == crossfadeGen && onWallpaperSettled != null) {
                                    onWallpaperSettled.run();
                                }
                            });
                        }
                    }).start();
        } else {
            root.setBackground(null);
            image.setImageBitmap(pair.main);
            if (crossfade) {
                image.setAlpha(0f);
                image.animate().alpha(1f).setDuration(280L).setInterpolator(Motion.easeOutExpo())
                        .withEndAction(() -> {
                            if (!closed && gen == crossfadeGen && onWallpaperSettled != null) {
                                image.post(() -> {
                                    if (!closed && gen == crossfadeGen && onWallpaperSettled != null) {
                                        onWallpaperSettled.run();
                                    }
                                });
                            }
                        }).start();
            } else {
                image.setAlpha(1f);
                if (onWallpaperSettled != null) {
                    image.post(() -> {
                        if (!closed && gen == crossfadeGen && onWallpaperSettled != null) {
                            onWallpaperSettled.run();
                        }
                    });
                }
            }
            if (old != null && old != pair.main) image.postDelayed(old::recycle, 500);
        }
        refreshWallpaperMotion();
        if (onWallpaperChanged != null) onWallpaperChanged.run();
    }

    private DecodedWallpaper decodePhotoUri(String uriOrPath, boolean crispSharp) {
        return decodePhotoUri(uriOrPath, crispSharp, sharpTargetW, sharpTargetH);
    }

    private DecodedWallpaper decodePhotoUri(String uriOrPath, boolean crispSharp, int targetSharpW, int targetSharpH) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (java.io.InputStream boundsIn = LocalPhotoCatalog.openStream(appContext, uriOrPath)) {
                if (boundsIn == null) return null;
                BitmapFactory.decodeStream(boundsIn, null, options);
            }
            int w = options.outWidth, h = options.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = WallpaperSize.sampleSize(w, h, this.width, this.height);
            if (!WallpaperSize.accepted(w / sample, h / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(w / sample, h / sample, this.width, this.height);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            options.inMutable = true;
            Bitmap decoded;
            int exifOrientation = android.media.ExifInterface.ORIENTATION_NORMAL;
            try (java.io.InputStream exifIn = LocalPhotoCatalog.openStream(appContext, uriOrPath)) {
                if (exifIn != null) {
                    exifOrientation = new android.media.ExifInterface(exifIn)
                            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                                    android.media.ExifInterface.ORIENTATION_NORMAL);
                }
            } catch (Exception ignored) {
            }
            try (java.io.InputStream dataIn = LocalPhotoCatalog.openStream(appContext, uriOrPath)) {
                if (dataIn == null) return null;
                decoded = BitmapFactory.decodeStream(dataIn, null, options);
            }
            if (decoded == null) return null;
            decoded = ClockScene.applyExifOrientation(decoded, exifOrientation);
            if (decoded == null) return null;
            if (!decoded.isMutable()) {
                Bitmap mut = decoded.copy(decoded.getConfig() != null ? decoded.getConfig() : Bitmap.Config.ARGB_8888, true);
                if (mut != null) {
                    decoded.recycle();
                    decoded = mut;
                }
            }
            Canvas canvas = new Canvas(decoded);
            if (dimColor != 0) canvas.drawColor(dimColor);
            int[] seedOut = {ExpressiveGlass.DEFAULT_SEED_RGB};
            Bitmap blurred = makeBlurred(decoded, this.width, this.height, seedOut);
            paintReadabilityScrims(canvas, decoded.getWidth(), decoded.getHeight());
            Bitmap sharp = makeSharpScaled(decoded, this.width, this.height, crispSharp, targetSharpW, targetSharpH);
            Bitmap gpu = decoded.copy(Bitmap.Config.HARDWARE, false);
            if (gpu == null) return new DecodedWallpaper(decoded, blurred, sharp, seedOut[0]);
            decoded.recycle();
            return new DecodedWallpaper(gpu, blurred, sharp, seedOut[0]);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    private DecodedWallpaper decode(File file, boolean crispSharp) {
        return decode(file, crispSharp, sharpTargetW, sharpTargetH);
    }

    private DecodedWallpaper decode(File file, boolean crispSharp, int targetSharpW, int targetSharpH) {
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
            int exifOrientation = android.media.ExifInterface.ORIENTATION_NORMAL;
            try {
                exifOrientation = new android.media.ExifInterface(file.getPath())
                        .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                                android.media.ExifInterface.ORIENTATION_NORMAL);
            } catch (Exception ignored) {
            }
            Bitmap decoded = BitmapFactory.decodeFile(file.getPath(), options);
            if (decoded == null) return null;
            decoded = ClockScene.applyExifOrientation(decoded, exifOrientation);
            if (decoded == null) return null;
            if (!decoded.isMutable()) {
                Bitmap mut = decoded.copy(decoded.getConfig() != null ? decoded.getConfig() : Bitmap.Config.ARGB_8888, true);
                if (mut != null) {
                    decoded.recycle();
                    decoded = mut;
                }
            }
            Canvas canvas = new Canvas(decoded);
            if (dimColor != 0) canvas.drawColor(dimColor);
            // Extract vibrant frosted-glass backdrop & dynamic Material You seed BEFORE painting edge scrims.
            int[] seedOut = {ExpressiveGlass.DEFAULT_SEED_RGB};
            Bitmap blurred = makeBlurred(decoded, this.width, this.height, seedOut);
            paintReadabilityScrims(canvas, decoded.getWidth(), decoded.getHeight());
            Bitmap sharp = makeSharpScaled(decoded, this.width, this.height, crispSharp, targetSharpW, targetSharpH);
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

    private static Bitmap makeSharpScaled(Bitmap src, int screenW, int screenH, boolean crisp, int targetW, int targetH) {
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
            // Follows the user's Live Refraction Quality resolution tier (240x135 up to Native 1920x1080).
            // When sharp-Home mode is active (crisp == true), keep uSharp untouched for crystal prism bezels;
            // otherwise apply a proportional soft 2-pass prefilter matching blurred-Home mode.
            int lw = Math.max(64, targetW > 0 ? targetW : ExpressiveGlass.HOME_WALLPAPER_SHARP_W);
            int lh = Math.max(36, targetH > 0 ? targetH : ExpressiveGlass.HOME_WALLPAPER_SHARP_H);
            Bitmap out = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(src, crop, new Rect(0, 0, lw, lh), new Paint(Paint.FILTER_BITMAP_FLAG));
            if (!crisp) {
                int r = Math.max(1, Math.round(5f * lw / 960f));
                int[] px = new int[lw * lh];
                int[] tmp = new int[lw * lh];
                out.getPixels(px, 0, lw, 0, 0, lw, lh);
                for (int pass = 0; pass < 2; pass++) {
                    boxBlurHorizontal(px, tmp, lw, lh, r);
                    boxBlurVertical(tmp, px, lw, lh, r);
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
