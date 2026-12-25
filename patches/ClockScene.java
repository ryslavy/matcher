package com.gathin.tvhome;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.ExifInterface;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.io.File;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Ambient screensaver scene shared by {@link ClockActivity} and {@link ClockDream}:
 * - Dimmed home mood wallpaper + blurred atmospheric album-art wash + dynamic album-colored radial glow.
 * - Floating thin clock, uppercase date, live local weather (Open-Meteo), next sunrise/sunset,
 *   and conditional Bluetooth audio / VPN badges.
 * - Frosted-glass "Now Playing" showcase card with artwork, live progress bar, and direct remote control
 *   (Left/Right track skip, Up/Down play/pause without waking the screensaver).
 * - Rotates across 4 balanced editorial compositions every minute with micro-jitter for OLED/TV burn-in safety.
 */
final class ClockScene {

    private static final long MOVE_MS = 60_000L;
    private static final long GLOW_FADE_MS = 2400L;
    private static final ArgbEvaluator GLOW_EVALUATOR = new ArgbEvaluator();
    private static final int[] PALETTE = {0xFF2B5CFF, 0xFF00A39A, 0xFF8A3FFC, 0xFFE0661B, 0xFFD6336C};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final float density;

    private final View rootView;
    private final View content;
    private final ClockRefresh clockRefresh;
    private final ImageView wallpaperView;
    private final TextureView videoView;
    private final View videoScrim;
    private final ImageView artWashView;
    private final View ambientGlowView;
    @Nullable
    private Bitmap glowMaskBitmap;
    @Nullable
    private Canvas glowMaskCanvas;
    private final Paint glowMaskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable
    private BitmapDrawable glowDrawable;
    private float glowCenterX = -1f;
    private float glowCenterY = -1f;
    private final View aerialLocationBox;
    private final TextView aerialLocationText;

    // Weather, solar & status badges
    private final View weatherGroup;
    private final ImageView weatherIcon;
    private final TextView weatherText;
    private final View infoDot;
    private final View solarGroup;
    private final ImageView solarIcon;
    private final TextView solarText;
    private final View badgesRow;
    private final View audioChip;
    private final TextView audioText;
    private final TextView vpnChip;

    // Frosted-glass Now Playing card
    private final View mediaCard;
    private final View artFrame;
    private final ImageView artImage;
    private final ImageView artFallback;
    private final View artRim;
    private final ImageView mediaAppIcon;
    private final TextView mediaAppName;
    private final View mediaStatusDot;
    private final TextView mediaStatusText;
    private final TextView mediaTitle;
    private final TextView mediaSubtitle;
    private final View progressBlock;
    private final View progressTrack;
    private final View progressFill;
    private final TextView timeElapsed;
    private final TextView timeDuration;
    private final TextView liveBadge;
    private final View controlsRow;
    private final ImageView controlsIcon;
    private boolean controlFeedbackActive;
    private boolean lastMediaPlaying;

    private Context appCtx;
    private boolean interactiveControls;
    private Map<String, String> appLabels = Collections.emptyMap();
    private final Map<String, Drawable> iconCache = new HashMap<>();
    private final Map<String, String> nameCache = new HashMap<>();
    private final Map<String, Bitmap> uriArtCache = new HashMap<>();

    private MediaSessionTracker mediaTracker;
    @Nullable
    private MediaController activeMedia;
    private boolean hasMedia;
    private String lastArtKey = "";
    private int lastProgressWidth = -1;

    private int colorIndex;
    private int glowColor;
    private int layoutSlot = -1;
    private int currentJitterX;
    private int currentJitterY;
    private float currentRandX = 0.5f;
    private float currentRandY = 0.5f;
    private float placedContentX;
    private float placedContentY;
    private float placedMediaX;
    private float placedMediaY;
    private boolean placedOnce;
    private boolean contentAnimating;
    private boolean mediaNudging;
    private boolean wallpaperShown;
    private boolean glowOff;
    /** wallpaper_true_color: decode the screensaver's picture in 32-bit colour, as Home does. */
    private boolean trueColor;
    private File wallpaperFile;
    private int wallpaperShade;
    private Resources wallpaperRes;
    private int wallpaperGeneration;
    private List<File> rotation;
    private long rotationMs;
    private long shownMs;
    private String order;
    private Map<String, Set<String>> moods = Collections.emptyMap();
    private String latitude = "";
    private String longitude = "";
    private String weatherCity = "";
    private boolean started;

    // Apple TV Aerial & Local/USB slow-motion video playback state
    private boolean aerialEnabled;
    private boolean localVideoMode;
    private boolean aerialVideoActive;
    private boolean usingImmichPhotos;
    @Nullable
    private TrendingPicksRepository.Pick featuredPick;
    private Surface videoSurface;
    private MediaPlayer aerialPlayer;
    private String currentAerialUrl;
    @Nullable
    private AerialCatalog.Clip currentAerialClip;
    private boolean aerialForce1080pFallback;
    private int aerialRetryCount;
    private int aerialStartGen;
    private boolean usingLocalPhotos;
    private String currentLocalPhotoUri = "";
    private long localPhotoRotationMs;
    private final Matrix videoMatrix = new Matrix();
    private final GradientDrawable statusDotDrawable = new GradientDrawable();
    @Nullable
    private Bitmap washBitmap;
    @Nullable
    private ExpressiveGlass.RefractionBackdrop washBackdrop;

    // Live Aerial video & screensaver wallpaper backdrop for real-time Liquid Glass refraction on mediaCard & clock.
    // Follows the user's Live Refraction Quality sliders (resolution up to Native 1920x1080 + Home/Basic Hz up to 60 Hz)
    // with a decoupled <= 480x270 Skia blur stage (zero full-res Java int[] copies).
    private final AtomicBoolean videoSampleBusy = new AtomicBoolean(false);
    private int videoBufSlot;
    private int videoSampleW;
    private int videoSampleH;
    private int videoBlurW;
    private int videoBlurH;
    @Nullable
    private Bitmap[] videoSharpBufs;
    @Nullable
    private Bitmap[] videoBlurBufs;
    @Nullable
    private Bitmap videoBlurStageBmp;
    @Nullable
    private Canvas videoBlurStageCanvas;
    @Nullable
    private int[] videoBlurPxScratch;
    @Nullable
    private int[] videoTmpScratch;
    private final Paint videoFastDownscalePaint = new Paint();
    private final Rect videoBlurDstRect = new Rect();
    private boolean videoFirstFrameSampled;
    private long lastVideoSampleMs;
    private static final double OLED_DRIFT_PERIOD_MS = 600_000.0;
    private static final long OLED_DRIFT_TICK_MS = 2_000L;
    @Nullable
    private final LiquidClockView liquidClockView;
    private long driftStartMs;
    private boolean clockWallpaperEnabled;
    private boolean reducedMotion;
    private boolean animationsEnabled = true;
    private boolean liquidClockEnabled;
    private boolean oledDriftEnabled = true;
    private final WallpaperMotion wallpaperMotion = new WallpaperMotion();
    private long lastMotionRefractMs;
    @Nullable
    private ExpressiveGlass.RefractionBackdrop wallpaperBackdrop;
    private boolean wallpaperBackdropOwned;
    @Nullable
    private ValueAnimator glowAnimator;

    private final Runnable oledDriftTick = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            if (placedOnce && !contentAnimating) {
                float[] pos = currentDriftedContentPos();
                if (Math.abs(content.getX() - pos[0]) > 0.25f || Math.abs(content.getY() - pos[1]) > 0.25f) {
                    content.setX(pos[0]);
                    content.setY(pos[1]);
                    if (liquidClockView != null) liquidClockView.invalidate();
                }
            }
            handler.postDelayed(this, OLED_DRIFT_TICK_MS);
        }
    };

    private float[] currentDriftedContentPos() {
        boolean drift = oledDriftEnabled;
        long elapsed = SystemClock.uptimeMillis() - driftStartMs;
        // #dreamContent carries 36dp horizontal / 30dp vertical shadow-safe padding, so 4dp outer
        // safeMargin keeps visual clock text >= 40dp/34dp from screen edges while never clipping shadow layers.
        return computeOledDriftedPosition(placedContentX, placedContentY,
                rootView.getWidth(), rootView.getHeight(),
                content.getWidth(), content.getHeight(),
                dp(4), drift, elapsed, density);
    }

    /**
     * Applies smooth Lissajous OLED burn-in drift relative to the placed anchor {@code (baseX, baseY)}
     * rather than clobbering raw {@code translationX/Y} (which would snap the clock to {@code (0, 0)}).
     */
    static float[] computeOledDriftedPosition(float baseX, float baseY, int parentW, int parentH,
                                              int viewW, int viewH, int safeMargin,
                                              boolean driftEnabled, long elapsedMs, float density) {
        float dx = 0f;
        float dy = 0f;
        if (driftEnabled) {
            double phase = 2.0 * Math.PI * elapsedMs / OLED_DRIFT_PERIOD_MS;
            dx = (float) (18f * density * Math.sin(phase));
            dy = (float) (12f * density * Math.sin(2.0 * phase + 0.7));
        }
        float minX = safeMargin;
        float maxX = Math.max(minX, parentW - viewW - safeMargin);
        float minY = safeMargin;
        float maxY = Math.max(minY, parentH - viewH - safeMargin);
        return new float[]{clamp(baseX + dx, minX, maxX), clamp(baseY + dy, minY, maxY)};
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            moveScene();
            if (!hasMedia) shiftGlowTo(PALETTE[(colorIndex = (colorIndex + 1) % PALETTE.length)]);
            advanceWallpaper();
            refreshAmbientMeta();
            handler.postDelayed(this, MOVE_MS);
        }
    };

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (!started || activeMedia == null) return;
            updateProgress(activeMedia.getPlaybackState(), activeMedia.getMetadata());
            PlaybackState ps = activeMedia.getPlaybackState();
            if (ps != null && MediaSessionTracker.isPlayingState(ps.getState())) {
                handler.postDelayed(this, 1000L);
            }
        }
    };

    private final Runnable resetHintRunnable = new Runnable() {
        @Override
        public void run() {
            applyIdleMediaStatus(lastMediaPlaying, true);
        }
    };

    /** root is the inflated dream_clock layout. */
    ClockScene(View root) {
        this.rootView = root;
        this.appCtx = root.getContext().getApplicationContext();
        this.density = root.getResources().getDisplayMetrics().density;
        boolean safeMode = CrashWatchdog.isSafeModeActive(appCtx);
        ExpressiveGlass.setGlassStyle(FeaturePrefs.resolveGlassStyle(appCtx));
        ExpressiveGlass.setGlassOpacity(Config.load(appCtx).dockOpacity);
        ExpressiveGlass.setGlassFrostedFillEnabled(FeaturePrefs.isGlassFrostedFillEnabled(appCtx));
        ExpressiveGlass.setSharpCornersEnabled(FeaturePrefs.isSharpCornersEnabled(appCtx));
        ExpressiveGlass.setHomeLiquidOpticsEnabled(!safeMode && FeaturePrefs.isHomeLiquidOpticsEnabled(appCtx));
        ExpressiveGlass.setLiveMotionRefractionEnabled(!safeMode && FeaturePrefs.isLiveMotionRefractionEnabled(appCtx));
        ExpressiveGlass.setRefractResolutionTier(safeMode ? 0 : FeaturePrefs.refractResolutionTier(appCtx));
        ExpressiveGlass.setRefractHomeHz(FeaturePrefs.refractHomeHz(appCtx));
        ExpressiveGlass.setRefractModalHz(FeaturePrefs.refractModalHz(appCtx));
        ExpressiveGlass.setRefractBehindHz(FeaturePrefs.refractBehindHz(appCtx));
        ExpressiveGlass.setRefractBasicHz(FeaturePrefs.refractBasicHz(appCtx));
        videoFastDownscalePaint.setFilterBitmap(false);
        content = root.findViewById(R.id.dreamContent);
        View rawClk = root.findViewById(R.id.dreamClock);
        liquidClockView = rawClk instanceof LiquidClockView ? (LiquidClockView) rawClk : null;
        liquidClockEnabled = FeaturePrefs.isLiquidClockEnabled(appCtx);
        oledDriftEnabled = FeaturePrefs.isOledDriftEnabled(appCtx);
        if (liquidClockView != null) {
            liquidClockView.setLiquidEnabled(liquidClockEnabled, true);
        }
        clockRefresh = new ClockRefresh(content);
        wallpaperView = root.findViewById(R.id.dreamWallpaper);
        videoView = root.findViewById(R.id.dreamVideo);
        videoScrim = root.findViewById(R.id.dreamVideoScrim);
        artWashView = root.findViewById(R.id.dreamArtWash);
        ambientGlowView = root.findViewById(R.id.dreamAmbient);
        aerialLocationBox = root.findViewById(R.id.dreamAerialLocation);
        aerialLocationText = root.findViewById(R.id.dreamAerialLocationText);

        weatherGroup = root.findViewById(R.id.dreamWeatherGroup);
        weatherIcon = root.findViewById(R.id.dreamWeatherIcon);
        weatherText = root.findViewById(R.id.dreamWeatherText);
        infoDot = root.findViewById(R.id.dreamInfoDot);
        solarGroup = root.findViewById(R.id.dreamSolarGroup);
        solarIcon = root.findViewById(R.id.dreamSolarIcon);
        solarText = root.findViewById(R.id.dreamSolarText);
        badgesRow = root.findViewById(R.id.dreamBadgesRow);
        audioChip = root.findViewById(R.id.dreamAudioChip);
        audioText = root.findViewById(R.id.dreamAudioText);
        vpnChip = root.findViewById(R.id.dreamVpnChip);

        mediaCard = root.findViewById(R.id.dreamMediaCard);
        artFrame = root.findViewById(R.id.dreamArtFrame);
        artImage = root.findViewById(R.id.dreamArtImage);
        artFallback = root.findViewById(R.id.dreamArtFallback);
        artRim = root.findViewById(R.id.dreamArtRim);
        mediaAppIcon = root.findViewById(R.id.dreamMediaAppIcon);
        mediaAppName = root.findViewById(R.id.dreamMediaAppName);
        mediaStatusDot = root.findViewById(R.id.dreamMediaStatusDot);
        mediaStatusText = root.findViewById(R.id.dreamMediaStatusText);
        mediaTitle = root.findViewById(R.id.dreamMediaTitle);
        mediaSubtitle = root.findViewById(R.id.dreamMediaSubtitle);
        progressBlock = root.findViewById(R.id.dreamProgressBlock);
        progressTrack = root.findViewById(R.id.dreamProgressTrack);
        progressFill = root.findViewById(R.id.dreamProgressFill);
        timeElapsed = root.findViewById(R.id.dreamTimeElapsed);
        timeDuration = root.findViewById(R.id.dreamTimeDuration);
        liveBadge = root.findViewById(R.id.dreamLiveBadge);
        controlsRow = root.findViewById(R.id.dreamControlsRow);
        controlsIcon = root.findViewById(R.id.dreamControlsIcon);

        // Pre-baked 480x270 dithered white radial glow mask tinted via GPU setTint() is allocated lazily
        // only when clockGlow is enabled — saves 518 KB RAM when glow is disabled.
        glowMaskPaint.setDither(true);
        View.OnLayoutChangeListener reClamp = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (started && placedOnce && ((r - l) != (or - ol) || (b - t) != (ob - ot))) {
                placeScene(false);
            }
        };
        content.addOnLayoutChangeListener(reClamp);
        mediaCard.addOnLayoutChangeListener(reClamp);
        colorIndex = random.nextInt(PALETTE.length);
        glowColor = PALETTE[colorIndex];

        styleAmbientWidgets();
    }

    private void styleAmbientWidgets() {
        if (mediaCard != null) {
            ExpressiveGlass.applyPanelSurface(mediaCard, density, 24f, false, false, true);
        }
        ExpressiveGlass.applyLuminousTitle(rootView.findViewById(R.id.dreamClock), density, true);
        ExpressiveGlass.applyReadableShadow(rootView.findViewById(R.id.dreamDate), density, false);
        ExpressiveGlass.applyReadableShadow(weatherText, density, true);
        ExpressiveGlass.applyReadableShadow(solarText, density, true);
        if (aerialLocationText != null) {
            aerialLocationText.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
        }
        applyRoundedOutline(artFrame, dp(18));
        statusDotDrawable.setShape(GradientDrawable.OVAL);
        mediaStatusDot.setBackground(statusDotDrawable);
        boolean lightGlass = ExpressiveGlass.isLightGlass();
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(18)));
        rim.setStroke(Math.max(1, Math.round(1.1f * density)), lightGlass ? 0x260F172A : 0x45FFFFFF);
        artRim.setBackground(rim);

        applyRoundedOutline(mediaAppIcon, dp(4));
        ExpressiveGlass.markPreserveImage(artImage);
        ExpressiveGlass.markPreserveImage(artFallback);
        ExpressiveGlass.markPreserveImage(mediaAppIcon);
        applyRoundedOutline(progressTrack, dp(2));
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(lightGlass ? 0x260F172A : 0x2EFFFFFF);
        trackBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(2)));
        progressTrack.setBackground(trackBg);

        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(lightGlass ? 0xE60F172A : 0xF0FFFFFF);
        fillBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(2)));
        progressFill.setBackground(fillBg);
        ExpressiveGlass.applyAdaptiveContentTheme(mediaCard);

        GradientDrawable audioBg = new GradientDrawable();
        audioBg.setColor(0x28FFFFFF);
        audioBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(13)));
        audioBg.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        audioChip.setBackground(audioBg);

        GradientDrawable vpnBg = new GradientDrawable();
        vpnBg.setColor(0x241B4D2E);
        vpnBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(13)));
        vpnBg.setStroke(Math.max(1, dp(1)), 0x6634C759);
        vpnChip.setBackground(vpnBg);

        if (videoScrim != null) {
            videoScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x5C000000, 0x2E000000, 0x6B000000}));
        }
        if (aerialLocationBox != null) {
            GradientDrawable locBg = new GradientDrawable();
            locBg.setColor(0x33000000);
            locBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(14)));
            locBg.setStroke(Math.max(1, dp(1)), 0x30FFFFFF);
            aerialLocationBox.setBackground(locBg);
        }
        if (videoView != null) {
            videoView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
                    releaseSurface();
                    videoSurface = new Surface(st);
                    if (started && aerialEnabled) startNextAerial();
                }
                @Override
                public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
                    if (aerialPlayer != null) {
                        applyVideoCenterCrop(aerialPlayer.getVideoWidth(), aerialPlayer.getVideoHeight());
                    }
                }
                @Override
                public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                    stopAerialPlayerAsync(true, st);
                    return false;
                }
                @Override
                public void onSurfaceTextureUpdated(SurfaceTexture st) {
                    sampleAerialVideoForGlass();
                }
            });
        }
    }

    /** Returns the user-configured sampling interval for screensaver live Aerial refraction (0 ms at 60 Hz). */
    static long screensaverSampleIntervalMs(boolean opticsOn) {
        return opticsOn
                ? ExpressiveGlass.aerialSampleIntervalMs(false)
                : ExpressiveGlass.aerialBasicSampleIntervalMs(false);
    }

    private void ensureVideoSampleBuffers(int w, int h, int bw, int bh) {
        boolean needStage = (bw != w || bh != h);
        if (videoSharpBufs != null && videoBlurBufs != null
                && videoSharpBufs[0] != null && !videoSharpBufs[0].isRecycled()
                && videoBlurBufs[0] != null && !videoBlurBufs[0].isRecycled()
                && videoSampleW == w && videoSampleH == h && videoBlurW == bw && videoBlurH == bh
                && (!needStage || (videoBlurStageBmp != null && !videoBlurStageBmp.isRecycled()
                && videoBlurStageBmp.getWidth() == bw && videoBlurStageBmp.getHeight() == bh
                && videoBlurStageCanvas != null))
                && videoBlurPxScratch != null && videoBlurPxScratch.length == bw * bh
                && videoTmpScratch != null && videoTmpScratch.length == bw * bh) {
            return;
        }
        final Bitmap[] prevSharp = videoSharpBufs;
        final Bitmap[] prevBlur = videoBlurBufs;
        final Bitmap prevStage = videoBlurStageBmp;
        if (prevSharp != null || prevBlur != null || prevStage != null) {
            ExpressiveGlass.runOnRefractThread(() -> {
                if (prevSharp != null) {
                    for (Bitmap b : prevSharp) if (b != null && !b.isRecycled()) b.recycle();
                }
                if (prevBlur != null) {
                    for (Bitmap b : prevBlur) if (b != null && !b.isRecycled()) b.recycle();
                }
                if (prevStage != null && !prevStage.isRecycled()) prevStage.recycle();
            });
        }
        try {
            videoSharpBufs = new Bitmap[]{
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            };
            videoBlurBufs = new Bitmap[]{
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            };
            if (needStage) {
                videoBlurStageBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                videoBlurStageCanvas = new Canvas(videoBlurStageBmp);
            } else {
                videoBlurStageBmp = null;
                videoBlurStageCanvas = null;
            }
            int bn = bw * bh;
            videoBlurPxScratch = new int[bn];
            videoTmpScratch = new int[bn];
            videoSampleW = w;
            videoSampleH = h;
            videoBlurW = bw;
            videoBlurH = bh;
        } catch (OutOfMemoryError ignored) {
            videoSharpBufs = null;
            videoBlurBufs = null;
            videoBlurStageBmp = null;
            videoBlurStageCanvas = null;
            videoBlurPxScratch = null;
            videoTmpScratch = null;
            if (w > 320 || h > 180) {
                ensureVideoSampleBuffers(320, 180, 320, 180);
            }
        }
    }

    /** Samples the live Aerial TextureView frame for Liquid Glass mediaCard and/or iOS 26 glass clock. */
    private void sampleAerialVideoForGlass() {
        if (!started || !aerialVideoActive || videoView == null) return;
        boolean cardVisible = hasMedia && mediaCard != null
                && mediaCard.getVisibility() == View.VISIBLE && mediaCard.getAlpha() > 0.01f;
        boolean clockLiquid = liquidClockView != null && liquidClockEnabled;
        if (!cardVisible && !clockLiquid) return;
        boolean opticsOn = ExpressiveGlass.isHomeLiquidOpticsEnabled();
        if (!clockLiquid && !opticsOn && !ExpressiveGlass.isGlassFrostedFillEnabled()) return;
        long now = SystemClock.uptimeMillis();
        long intervalMs = videoFirstFrameSampled ? screensaverSampleIntervalMs(opticsOn) : 0L;
        if (intervalMs > 0L && now - lastVideoSampleMs < intervalMs) return;
        if (!videoSampleBusy.compareAndSet(false, true)) return;
        lastVideoSampleMs = now;
        int rootW = rootView.getWidth();
        int rootH = rootView.getHeight();
        if (rootW <= 0 || rootH <= 0) {
            videoSampleBusy.set(false);
            return;
        }
        int tier = ExpressiveGlass.refractResolutionTier();
        int wantW = ExpressiveGlass.aerialSampleWidthForTier(tier, rootW, rootH);
        int wantH = ExpressiveGlass.aerialSampleHeightForTier(tier, rootW, rootH);
        int wantBw = ExpressiveGlass.aerialBlurWidthForSample(wantW);
        int wantBh = ExpressiveGlass.aerialBlurHeightForSample(wantH);
        final int blurR = ExpressiveGlass.aerialBlurRadiusForTier(tier);
        ensureVideoSampleBuffers(wantW, wantH, wantBw, wantBh);
        if (videoSharpBufs == null || videoBlurBufs == null) {
            videoSampleBusy.set(false);
            return;
        }
        final int slot = videoBufSlot;
        videoBufSlot ^= 1;
        final Bitmap sharp = videoSharpBufs[slot];
        final Bitmap blur = videoBlurBufs[slot];
        final Bitmap stageBmp = videoBlurStageBmp;
        final Canvas stageCanvas = videoBlurStageCanvas;
        final int sampleW = videoSampleW;
        final int sampleH = videoSampleH;
        final int blurW = videoBlurW;
        final int blurH = videoBlurH;
        if (sharp == null || blur == null || sharp.isRecycled() || blur.isRecycled()) {
            videoSampleBusy.set(false);
            return;
        }
        try {
            videoView.getBitmap(sharp);
        } catch (RuntimeException ignored) {
            videoSampleBusy.set(false);
            return;
        }
        final int[] blurPx = videoBlurPxScratch;
        final int[] tmp = videoTmpScratch;
        final int bn = blurW * blurH;
        ExpressiveGlass.runOnRefractThread(() -> {
            try {
                if (!started || !aerialVideoActive) return;
                if (cardVisible) {
                    if (blurPx == null || tmp == null || blurPx.length < bn || tmp.length < bn) return;
                    if (blurW == sampleW && blurH == sampleH) {
                        sharp.getPixels(blurPx, 0, blurW, 0, 0, blurW, blurH);
                    } else if (stageBmp != null && stageCanvas != null && !stageBmp.isRecycled()) {
                        videoBlurDstRect.set(0, 0, blurW, blurH);
                        stageCanvas.drawBitmap(sharp, null, videoBlurDstRect, videoFastDownscalePaint);
                        stageBmp.getPixels(blurPx, 0, blurW, 0, 0, blurW, blurH);
                    } else {
                        return;
                    }
                    if (!ExpressiveGlass.blurPixelsInto(blurPx, blur, tmp, blurW, blurH, blurR, 2)) return;
                }
                ExpressiveGlass.RefractionBackdrop next =
                        ExpressiveGlass.wrapBackdrop(sharp, blur, rootW, rootH);
                handler.post(() -> {
                    if (started && aerialVideoActive) {
                        videoFirstFrameSampled = true;
                        if (mediaCard != null) ExpressiveGlass.setPanelBackdrop(mediaCard, next);
                        if (liquidClockView != null) liquidClockView.setCustomBackdrop(next);
                    }
                });
            } finally {
                videoSampleBusy.set(false);
            }
        });
    }

    /** Configures wallpaper, location, labels, and whether D-pad media hints should be shown. */
    void useHomeWallpaper(Context ctx) {
        useHomeWallpaper(ctx, true, null);
    }

    void useHomeWallpaper(Context ctx, boolean interactiveControls) {
        useHomeWallpaper(ctx, interactiveControls, null);
    }

    void useHomeWallpaper(Context ctx, boolean interactiveControls, @Nullable Config preloadedConfig) {
        this.appCtx = LauncherLocale.wrap(ctx.getApplicationContext());
        this.interactiveControls = interactiveControls;
        controlFeedbackActive = false;
        if (controlsIcon != null) controlsIcon.setVisibility(View.GONE);
        latitude = FeaturePrefs.weatherLatitude(ctx);
        longitude = FeaturePrefs.weatherLongitude(ctx);
        weatherCity = FeaturePrefs.weatherCity(ctx);
        aerialEnabled = AerialCatalog.isEnabled(ctx);

        Config cfg = preloadedConfig;
        if (cfg == null) {
            try {
                cfg = Config.load(ctx);
            } catch (RuntimeException e) {
                return;
            }
        }
        appLabels = cfg.appLabels != null ? cfg.appLabels : Collections.emptyMap();
        reducedMotion = cfg.reducedMotion;
        animationsEnabled = cfg.animations;
        liquidClockEnabled = FeaturePrefs.isLiquidClockEnabled(ctx);
        oledDriftEnabled = FeaturePrefs.isOledDriftEnabled(ctx);
        glowOff = !cfg.clockGlow;
        if (glowOff) {
            ambientGlowView.setBackground(null);
        } else {
            updateGlowCenter(0.5f, 0.5f);
            setGlow(glowColor);
        }
        wallpaperRes = ctx.getResources();
        featuredPick = null;
        if (FeaturePrefs.watchFromScreensaver(ctx)) {
            List<TrendingPicksRepository.Pick> cached = TrendingPicksRepository.readCachedOnly(ctx);
            if (!cached.isEmpty()) {
                featuredPick = cached.get(random.nextInt(cached.size()));
            }
        }
        clockWallpaperEnabled = cfg.clockWallpaper;
        usingLocalPhotos = false;
        localPhotoRotationMs = 0L;
        if (!cfg.clockWallpaper) {
            aerialEnabled = false;
            localVideoMode = false;
            return;
        }

        String wpChoice = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        List<File> immichPhotos = ImmichSyncManager.listLocalPhotos(ctx);
        if (!immichPhotos.isEmpty()) {
            usingImmichPhotos = true;
            aerialEnabled = false;
            rotation = new ArrayList<>(immichPhotos);
            wallpaperFile = rotation.get(random.nextInt(rotation.size()));
            rotationMs = Math.max(45_000L, cfg.wallpaperRotationMinutes * 60_000L);
            order = "shuffle";
            moods = Collections.emptyMap();
        } else if (LocalPhotoCatalog.isChoiceLocalPhoto(wpChoice)) {
            usingImmichPhotos = false;
            usingLocalPhotos = true;
            wallpaperFile = null;
            rotation = null;
            localPhotoRotationMs = FeaturePrefs.localPhotoIntervalMinutes(ctx) * 60_000L;
            currentLocalPhotoUri = ctx.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE)
                    .getString("local_photo_uri", "");
        } else if (PicsumWallpapers.isChoicePicsum(wpChoice) && PicsumWallpapers.hasCached(ctx)) {
            usingImmichPhotos = false;
            wallpaperFile = PicsumWallpapers.currentFile(ctx);
            rotation = null;
        } else if (cfg.wallpapers.isEmpty()) {
            usingImmichPhotos = false;
            wallpaperFile = null;
        } else {
            usingImmichPhotos = false;
            rotation = new ArrayList<>(cfg.wallpapers);
            String shown = ctx.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE)
                    .getString("image", "");
            File current = WallpaperRotation.find(rotation, shown);
            wallpaperFile = current != null ? current : rotation.get(0);
            rotationMs = cfg.wallpaperRotationMinutes * 60_000L;
            order = cfg.wallpaperOrder;
            moods = cfg.wallpaperMoods;
        }
        trueColor = cfg.wallpaperTrueColor;
        wallpaperShade = (cfg.clockWallpaperDim * 255 / 100) << 24;
    }

    boolean hasFeaturedPick() {
        return featuredPick != null;
    }

    boolean openFeaturedPick(Context ctx) {
        if (featuredPick == null || ctx == null) return false;
        android.content.Intent launch = TrendingPicksRepository.buildLaunchIntent(ctx, featuredPick);
        if (launch == null) return false;
        if (!(ctx instanceof android.app.Activity)) {
            launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            ctx.startActivity(launch);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    void start() {
        started = true;
        // Release Home's Aerial MediaPlayer BEFORE Screensaver starts its own decoder (avoids HW decoder clash).
        MainActivity.suspendHomeAerialForScreensaver(true);
        content.setAlpha(0f);
        mediaCard.setAlpha(0f);

        if (appCtx != null) {
            boolean safeMode = CrashWatchdog.isSafeModeActive(appCtx);
            ExpressiveGlass.setRefractResolutionTier(safeMode ? 0 : FeaturePrefs.refractResolutionTier(appCtx));
            ExpressiveGlass.setRefractHomeHz(FeaturePrefs.refractHomeHz(appCtx));
            ExpressiveGlass.setRefractModalHz(FeaturePrefs.refractModalHz(appCtx));
            ExpressiveGlass.setRefractBehindHz(FeaturePrefs.refractBehindHz(appCtx));
            ExpressiveGlass.setRefractBasicHz(FeaturePrefs.refractBasicHz(appCtx));
            ExpressiveGlass.setLiveMotionRefractionEnabled(!safeMode && FeaturePrefs.isLiveMotionRefractionEnabled(appCtx));
            if (clockWallpaperEnabled && !wallpaperShown) {
                applyHomeWallpaperBackdropSeedIfEmpty();
            }
            if (mediaTracker == null) {
                mediaTracker = new MediaSessionTracker(appCtx, this::onMediaUpdated);
            }
            mediaTracker.start();
            refreshAmbientMeta();
            final Context syncCtx = appCtx;
            if (FeaturePrefs.weatherCityOverride(syncCtx).isEmpty()) {
                AmbientWeather.runAsync(() -> {
                    if (FeaturePrefs.syncFromWeatherAddon(syncCtx) == null) return;
                    String newCity = FeaturePrefs.weatherCity(syncCtx);
                    String newLat = FeaturePrefs.weatherLatitude(syncCtx);
                    String newLon = FeaturePrefs.weatherLongitude(syncCtx);
                    handler.post(() -> {
                        if (!started) return;
                        if (!newCity.equals(weatherCity) || !newLat.equals(latitude) || !newLon.equals(longitude)) {
                            weatherCity = newCity;
                            latitude = newLat;
                            longitude = newLon;
                            refreshAmbientMeta();
                        }
                    });
                });
            }
        }

        rootView.post(() -> {
            if (!started) return;
            placeScene(true);
            float[] target = currentDriftedContentPos();
            content.animate().cancel();
            content.setX(target[0]);
            if (noAnim()) {
                contentAnimating = false;
                content.setY(target[1]);
                content.setAlpha(1f);
                if (liquidClockView != null) liquidClockView.invalidate();
            } else {
                contentAnimating = true;
                content.setY(target[1] + dp(18));
                content.animate().alpha(1f).y(target[1])
                        .setDuration(920L).setInterpolator(Motion.easeOutExpo())
                        .withEndAction(() -> {
                            contentAnimating = false;
                            if (liquidClockView != null) liquidClockView.invalidate();
                        }).start();
            }
            if (hasMedia && mediaCard.getVisibility() == View.VISIBLE) {
                mediaCard.animate().cancel();
                if (noAnim()) {
                    mediaCard.setY(placedMediaY);
                    mediaCard.setAlpha(1f);
                    ExpressiveGlass.invalidateLiquidPanels(mediaCard);
                } else {
                    mediaCard.setY(placedMediaY + dp(18));
                    mediaCard.animate().alpha(1f).y(placedMediaY)
                            .setStartDelay(80L).setDuration(920L).setInterpolator(Motion.easeOutExpo())
                            .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                            .start();
                }
            }
        });
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, MOVE_MS);
        driftStartMs = SystemClock.uptimeMillis();
        handler.removeCallbacks(oledDriftTick);
        handler.postDelayed(oledDriftTick, OLED_DRIFT_TICK_MS);
        liquidClockEnabled = appCtx != null && FeaturePrefs.isLiquidClockEnabled(appCtx);
        oledDriftEnabled = appCtx != null && FeaturePrefs.isOledDriftEnabled(appCtx);
        if (liquidClockView != null) {
            liquidClockView.setLiquidEnabled(liquidClockEnabled, true);
        }
        clockRefresh.start();
        videoFirstFrameSampled = false;
        lastVideoSampleMs = 0L;
        if (wallpaperFile != null && !wallpaperShown) {
            applyHomeWallpaperBackdropSeedIfEmpty();
            loadWallpaper();
        } else if (clockWallpaperEnabled && !wallpaperShown) {
            applyHomeWallpaperFallback();
        } else if (!aerialVideoActive && wallpaperBackdrop != null) {
            ExpressiveGlass.setPanelBackdrop(mediaCard, wallpaperBackdrop);
            if (liquidClockView != null) liquidClockView.setCustomBackdrop(wallpaperBackdrop);
        }
        if (appCtx != null) {
            aerialForce1080pFallback = false;
            String wpChoice = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                    .getString(Config.WALLPAPER_CHOICE_KEY, null);
            localVideoMode = clockWallpaperEnabled && !usingImmichPhotos
                    && FeaturePrefs.shouldScreensaverUseLocalVideo(
                            FeaturePrefs.localVideoTarget(appCtx),
                            LocalVideoCatalog.isChoiceLocalVideo(wpChoice));
            aerialEnabled = clockWallpaperEnabled && !usingImmichPhotos
                    && (localVideoMode || AerialCatalog.isEnabled(appCtx));
            if (aerialEnabled && videoView != null && videoView.isAvailable()) {
                if (videoSurface == null && videoView.getSurfaceTexture() != null) {
                    videoSurface = new Surface(videoView.getSurfaceTexture());
                }
                startNextAerial();
            } else if (featuredPick != null && aerialLocationBox != null && aerialLocationText != null) {
                String caption = featuredPick.title
                        + (featuredPick.serviceLabel.isEmpty() ? "" : " · " + featuredPick.serviceLabel)
                        + " · OK";
                aerialLocationText.setText(caption);
                aerialLocationBox.setVisibility(View.VISIBLE);
                aerialLocationBox.setAlpha(0.90f);
                aerialLocationBox.post(this::positionAerialCaption);
            }
        }
    }

    /** Stops live playback/tickers without blanking visuals so the window exit fade stays silky. */
    void pauseForExit() {
        started = false;
        contentAnimating = false;
        mediaNudging = false;
        handler.removeCallbacksAndMessages(null);
        if (glowAnimator != null) {
            glowAnimator.cancel();
            glowAnimator = null;
        }
        clockRefresh.stop();
        content.animate().cancel();
        mediaCard.animate().cancel();
        artWashView.animate().cancel();
        artFrame.animate().cancel();
        mediaTitle.animate().cancel();
        mediaSubtitle.animate().cancel();
        if (controlsRow != null) controlsRow.animate().cancel();
        controlFeedbackActive = false;
        weatherGroup.animate().cancel();
        if (aerialLocationBox != null) aerialLocationBox.animate().cancel();
        if (videoView != null) videoView.animate().cancel();
        if (videoScrim != null) videoScrim.animate().cancel();
        aerialStartGen++;
        stopAerialPlayerAsync(true);
        // Resume Home's Aerial HW decoder strictly AFTER screensaver's MediaPlayer.release() completes.
        WallpaperPlayer.runAfterVideoReleaseOnMain(() -> MainActivity.suspendHomeAerialForScreensaver(false));
        if (mediaTracker != null) mediaTracker.stop();
        wallpaperGeneration++;
        aerialVideoActive = false;
        wallpaperMotion.stopImmediate();
    }

    /** Reclaims all bitmaps & GPU textures after the screensaver window has finished fading out. */
    void releaseResources() {
        started = false;
        aerialStartGen++;
        handler.removeCallbacksAndMessages(null);
        stopAerialPlayerAsync(true);
        ExpressiveGlass.setPanelBackdrop(mediaCard, null);
        if (liquidClockView != null) liquidClockView.setCustomBackdrop(null);
        final Bitmap[] sharpToFree = videoSharpBufs;
        final Bitmap[] blurToFree = videoBlurBufs;
        final Bitmap stageToFree = videoBlurStageBmp;
        final ExpressiveGlass.RefractionBackdrop wpToFree = wallpaperBackdropOwned ? wallpaperBackdrop : null;
        final Bitmap glowToFree = glowMaskBitmap;
        videoSharpBufs = null;
        videoBlurBufs = null;
        videoBlurStageBmp = null;
        videoBlurStageCanvas = null;
        videoBlurPxScratch = null;
        videoTmpScratch = null;
        videoSampleW = 0;
        videoSampleH = 0;
        videoBlurW = 0;
        videoBlurH = 0;
        wallpaperBackdrop = null;
        wallpaperBackdropOwned = false;
        if (ambientGlowView != null) ambientGlowView.setBackground(null);
        glowDrawable = null;
        glowMaskCanvas = null;
        glowMaskBitmap = null;
        glowCenterX = -1f;
        glowCenterY = -1f;
        if (sharpToFree != null || blurToFree != null || stageToFree != null || wpToFree != null || glowToFree != null) {
            ExpressiveGlass.runOnRefractThread(() -> {
                if (sharpToFree != null) {
                    for (Bitmap b : sharpToFree) if (b != null && !b.isRecycled()) b.recycle();
                }
                if (blurToFree != null) {
                    for (Bitmap b : blurToFree) if (b != null && !b.isRecycled()) b.recycle();
                }
                if (stageToFree != null && !stageToFree.isRecycled()) stageToFree.recycle();
                if (wpToFree != null) {
                    if (!wpToFree.sharp.isRecycled()) wpToFree.sharp.recycle();
                    if (!wpToFree.blur.isRecycled()) wpToFree.blur.recycle();
                }
                if (glowToFree != null && !glowToFree.isRecycled()) glowToFree.recycle();
            });
        }
        wallpaperView.setImageDrawable(null);
        wallpaperShown = false;
        wallpaperMotion.stopImmediate();
        artImage.setImageBitmap(null);
        artWashView.setImageBitmap(null);
        recycleWashBitmap();
        uriArtCache.clear();
        lastArtKey = "";
    }

    void stop() {
        pauseForExit();
        releaseResources();
    }

    private void recycleWashBitmap() {
        if (washBackdrop != null) {
            ExpressiveGlass.RefractionBackdrop fallback = wallpaperBackdrop;
            ExpressiveGlass.setPanelBackdrop(mediaCard, fallback);
            if (liquidClockView != null) liquidClockView.setCustomBackdrop(fallback);
            washBackdrop = null;
        }
        // Detach without synchronous Bitmap.recycle() so HWUI RenderThread cannot hit a recycled
        // BitmapShader while compositing an outgoing frame (NativeAllocationRegistry reclaims safely).
        washBitmap = null;
    }

    boolean isAerialVideoActive() {
        return aerialEnabled && (aerialVideoActive || aerialPlayer != null);
    }

    /** Pins or unpins the currently playing Aerial clip as a favorite loop with an instant glass pill confirmation. */
    boolean toggleCurrentAerialFavorite() {
        if (!started || appCtx == null || localVideoMode || currentAerialClip == null
                || !isAerialVideoActive() || TextUtils.isEmpty(currentAerialUrl)) {
            return false;
        }
        boolean added = AerialCatalog.toggleFavorite(appCtx, currentAerialUrl);
        if (aerialLocationBox != null && aerialLocationText != null) {
            String rawLabel = currentAerialClip != null ? currentAerialClip.label : "";
            String place = AerialCatalog.displayLabel(appCtx, rawLabel, currentAerialClip != null && currentAerialClip.night);
            String badge = appCtx.getString(added ? R.string.aerial_fav_added : R.string.aerial_fav_removed);
            String text = TextUtils.isEmpty(place)
                    ? badge
                    : (added ? "\u2605 " + place + " \u00B7 " + badge : "\u2606 " + place + " \u00B7 " + badge);
            aerialLocationText.setText(text);
            aerialLocationBox.animate().cancel();
            aerialLocationBox.setVisibility(View.VISIBLE);
            aerialLocationBox.post(() -> {
                if (!started) return;
                positionAerialCaption();
                aerialLocationBox.animate().alpha(0.96f).scaleX(1.04f).scaleY(1.04f)
                        .setDuration(180L).setInterpolator(Motion.easeOutExpo())
                        .withEndAction(() -> {
                            if (started && aerialLocationBox != null) {
                                aerialLocationBox.animate().scaleX(1f).scaleY(1f).setDuration(220L).start();
                            }
                        }).start();
            });
            handler.postDelayed(() -> {
                if (started && currentAerialClip != null && aerialLocationText != null) {
                    aerialLocationText.setText(formatAerialCaption(currentAerialClip));
                    positionAerialCaption();
                }
            }, 2400L);
        }
        return true;
    }

    private String formatAerialCaption(AerialCatalog.Clip clip) {
        String place = AerialCatalog.displayLabel(appCtx, clip.label, clip.night);
        if (TextUtils.isEmpty(place)) return "";
        StringBuilder sb = new StringBuilder();
        if (AerialCatalog.isFavorite(appCtx, clip.url)) sb.append("\u2605 ");
        sb.append(place);
        if (clip.is4k) sb.append(" \u00B7 4K");
        return sb.toString();
    }

    /** Advances to the next Apple TV Aerial video clip immediately (Apple TV swipe-next feel). */
    void skipAerial() {
        if (!started || !aerialEnabled || videoSurface == null) return;
        aerialRetryCount = 0;
        if (aerialLocationBox != null && aerialLocationBox.getVisibility() == View.VISIBLE) {
            aerialLocationBox.animate().cancel();
            aerialLocationBox.animate().alpha(0f).setDuration(220L)
                    .setInterpolator(Motion.easeInExit()).start();
        }
        if (videoView != null) {
            videoView.animate().alpha(0.18f).setDuration(260)
                    .withEndAction(() -> { if (started) startNextAerial(); }).start();
        } else {
            startNextAerial();
        }
    }

    private void startNextAerial() {
        if (!started || appCtx == null || !aerialEnabled || videoSurface == null) return;
        final int startGen = ++aerialStartGen;
        stopAerialPlayer();

        if (localVideoMode) {
            final String prevUrl = currentAerialUrl;
            final Context ctx = appCtx;
            AmbientWeather.runAsync(() -> {
                int[] countOut = new int[1];
                LocalVideoCatalog.VideoEntry entry = LocalVideoCatalog.pickNext(ctx, prevUrl, random, countOut);
                WallpaperPlayer.runAfterVideoReleaseOnMain(() -> {
                    if (!started || startGen != aerialStartGen || !aerialEnabled || videoSurface == null) return;
                    if (entry != null) {
                        currentAerialClip = null;
                        currentAerialUrl = entry.uri;
                        launchAerialMediaPlayer(startGen, true, countOut[0] <= 1, entry.uri, entry.title);
                    } else if (AerialCatalog.isEnabled(ctx)) {
                        // Graceful fallback to Apple Aerial if USB drive was unplugged
                        localVideoMode = false;
                        AerialCatalog.Clip clip = AerialCatalog.pick(ctx, isNightNow(), currentAerialUrl, random, aerialForce1080pFallback);
                        currentAerialClip = clip;
                        currentAerialUrl = clip.url;
                        launchAerialMediaPlayer(startGen, false, false, clip.url, formatAerialCaption(clip));
                    } else {
                        hideAerialVideo();
                    }
                });
            });
            return;
        }
        AerialCatalog.Clip clip = AerialCatalog.pick(appCtx, isNightNow(), currentAerialUrl, random, aerialForce1080pFallback);
        currentAerialClip = clip;
        currentAerialUrl = clip.url;
        final String caption = formatAerialCaption(clip);
        WallpaperPlayer.runAfterVideoReleaseOnMain(() -> {
            if (!started || startGen != aerialStartGen || !aerialEnabled || videoSurface == null) return;
            launchAerialMediaPlayer(startGen, false, false, clip.url, caption);
        });
    }

    private void launchAerialMediaPlayer(int startGen, boolean isLocal, boolean loopSingle,
                                         String sourceUri, String captionText) {
        if (!started || appCtx == null || startGen != aerialStartGen || !aerialEnabled || videoSurface == null) return;
        MediaPlayer mp = new MediaPlayer();
        aerialPlayer = mp;
        try {
            mp.setSurface(videoSurface);
            mp.setVolume(0f, 0f);
            mp.setLooping(loopSingle);
            if (isLocal) {
                LocalVideoCatalog.setDataSource(mp, appCtx, sourceUri);
            } else {
                mp.setDataSource(sourceUri);
            }
            mp.setOnVideoSizeChangedListener((player, vw, vh) -> {
                if (player == aerialPlayer) applyVideoCenterCrop(vw, vh);
            });
            mp.setOnPreparedListener(player -> {
                if (!started || player != aerialPlayer) return;
                player.setVolume(0f, 0f);
                applyVideoCenterCrop(player.getVideoWidth(), player.getVideoHeight());
                player.start();
            });
            mp.setOnInfoListener((player, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && started && player == aerialPlayer) {
                    aerialRetryCount = 0;
                    aerialVideoActive = true;
                    wallpaperMotion.stopImmediate();
                    videoFirstFrameSampled = false;
                    lastVideoSampleMs = 0L;
                    if (videoView != null) videoView.animate().alpha(1f).setDuration(1100).start();
                    if (videoScrim != null) videoScrim.animate().alpha(1f).setDuration(1100).start();
                    // Soften album-art wash once live video appears so scenery stays vivid.
                    if (hasMedia && artWashView.getAlpha() > 0.15f) {
                        artWashView.animate().alpha(0.14f).setDuration(900).start();
                    }
                    if (aerialLocationBox != null && aerialLocationText != null) {
                        if (!TextUtils.isEmpty(captionText)) {
                            aerialLocationText.setText(captionText);
                            aerialLocationBox.setVisibility(View.VISIBLE);
                            aerialLocationBox.setAlpha(0f);
                            aerialLocationBox.post(() -> {
                                if (!started) return;
                                positionAerialCaption();
                                float targetY = aerialLocationBox.getY();
                                aerialLocationBox.setY(targetY + dp(8));
                                aerialLocationBox.animate().alpha(0.92f).y(targetY)
                                        .setDuration(750L).setInterpolator(Motion.easeOutExpo()).start();
                            });
                        }
                    }
                    setGlow(glowColor);
                }
                return false;
            });
            mp.setOnCompletionListener(player -> {
                if (!loopSingle && started && player == aerialPlayer) skipAerial();
            });
            mp.setOnErrorListener((player, what, extra) -> {
                if (player == aerialPlayer) {
                    if (currentAerialClip != null && currentAerialClip.is4k) aerialForce1080pFallback = true;
                    stopAerialPlayer();
                    if (started && aerialRetryCount < 3) {
                        aerialRetryCount++;
                        handler.postDelayed(this::startNextAerial, 800L);
                    } else {
                        hideAerialVideo();
                    }
                }
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            stopAerialPlayer();
            hideAerialVideo();
        }
    }

    private void stopAerialPlayer() {
        stopAerialPlayerAsync(false, null);
    }

    private void stopAerialPlayerAsync(boolean alsoReleaseSurface) {
        stopAerialPlayerAsync(alsoReleaseSurface, null);
    }

    private void stopAerialPlayerAsync(boolean alsoReleaseSurface, @Nullable SurfaceTexture textureToRelease) {
        final MediaPlayer mp = aerialPlayer;
        aerialPlayer = null;
        final Surface surfaceToRelease = alsoReleaseSurface ? videoSurface : null;
        if (alsoReleaseSurface) videoSurface = null;
        if (mp == null && surfaceToRelease == null && textureToRelease == null) return;
        if (mp != null) {
            try {
                mp.setOnPreparedListener(null);
                mp.setOnInfoListener(null);
                mp.setOnCompletionListener(null);
                mp.setOnErrorListener(null);
                mp.setVolume(0f, 0f);
                // Detach from Surface synchronously BEFORE releasing off-thread so the next MediaPlayer
                // never races against BufferQueueProducer already connected on the same Surface.
                mp.setSurface(null);
            } catch (Exception ignored) {
            }
        }
        WallpaperPlayer.submitVideoRelease(() -> {
            if (mp != null) {
                try {
                    mp.stop();
                } catch (Exception ignored) {
                }
                try {
                    mp.release();
                } catch (Exception ignored) {
                }
            }
            if (surfaceToRelease != null) {
                try {
                    surfaceToRelease.release();
                } catch (Exception ignored) {
                }
            }
            if (textureToRelease != null) {
                try {
                    textureToRelease.release();
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void releaseSurface() {
        final Surface s = videoSurface;
        videoSurface = null;
        if (s != null) {
            WallpaperPlayer.submitVideoRelease(() -> {
                try {
                    s.release();
                } catch (Exception ignored) {
                }
            });
        }
    }

    private void hideAerialVideo() {
        aerialVideoActive = false;
        if (wallpaperBackdrop == null && clockWallpaperEnabled) {
            applyHomeWallpaperFallback();
        } else {
            ExpressiveGlass.setPanelBackdrop(mediaCard, wallpaperBackdrop);
            if (liquidClockView != null) liquidClockView.setCustomBackdrop(wallpaperBackdrop);
        }
        if (videoView != null) videoView.animate().alpha(0f).setDuration(500).start();
        if (videoScrim != null) videoScrim.animate().alpha(0f).setDuration(500).start();
        if (aerialLocationBox != null) aerialLocationBox.setVisibility(View.GONE);
    }

    private void applyVideoCenterCrop(int videoW, int videoH) {
        if (videoView == null || videoW <= 0 || videoH <= 0) return;
        int viewW = videoView.getWidth();
        int viewH = videoView.getHeight();
        if (viewW <= 0 || viewH <= 0) return;
        float videoRatio = videoW / (float) videoH;
        float viewRatio = viewW / (float) viewH;
        float scaleX = 1f, scaleY = 1f;
        if (videoRatio > viewRatio) scaleX = videoRatio / viewRatio;
        else scaleY = viewRatio / videoRatio;
        videoMatrix.reset();
        videoMatrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f);
        videoView.setTransform(videoMatrix);
    }

    private boolean isNightNow() {
        LocalDateTime now = LocalDateTime.now();
        int minute = now.getHour() * 60 + now.getMinute();
        if (!TextUtils.isEmpty(latitude) && !TextUtils.isEmpty(longitude)) {
            int[] sun = WallpaperMood.sun(now.toLocalDate(), latitude, longitude, ZoneId.systemDefault());
            return minute < sun[0] || minute >= sun[1];
        }
        return minute < 7 * 60 || minute >= 19 * 60;
    }

    private void positionAerialCaption() {
        if (aerialLocationBox == null || aerialLocationBox.getVisibility() != View.VISIBLE) return;
        int pw = rootView.getWidth();
        int ph = rootView.getHeight();
        int lw = aerialLocationBox.getWidth();
        int lh = aerialLocationBox.getHeight();
        if (pw <= 0 || ph <= 0 || lw <= 0 || lh <= 0) return;
        int mx = dp(44);
        int my = dp(34);
        // Place caption in the opposite bottom corner from whichever element occupies the bottom edge.
        boolean bottomRightBusy = hasMedia && ((layoutSlot & 3) == 1 || (layoutSlot & 3) == 2);
        float x = bottomRightBusy ? mx : (pw - lw - mx);
        float y = ph - lh - my;
        aerialLocationBox.setX(x);
        aerialLocationBox.setY(y);
    }

    boolean hasActiveMedia() {
        return hasMedia && activeMedia != null;
    }

    /**
     * Hit-tests a window-space pointer coordinate against the floating Now Playing card.
     * Returns {@code -1} (left third: previous), {@code 0} (center: play/pause),
     * {@code +1} (right third: next), or {@link Integer#MIN_VALUE} when outside the card.
     */
    int hitMediaCardZone(float x, float y) {
        if (!hasMedia || mediaCard == null || mediaCard.getVisibility() != View.VISIBLE) {
            return Integer.MIN_VALUE;
        }
        float left = mediaCard.getX();
        float top = mediaCard.getY();
        float w = mediaCard.getWidth();
        float h = mediaCard.getHeight();
        if (w <= 0f || h <= 0f) return Integer.MIN_VALUE;
        if (x < left || x > left + w || y < top || y > top + h) return Integer.MIN_VALUE;
        float rel = (x - left) / w;
        if (rel < 0.30f) return -1;
        if (rel > 0.70f) return 1;
        return 0;
    }

    boolean openActiveMediaApp(Context ctx) {
        if (activeMedia == null) return false;
        return MediaSessionTracker.openSessionApp(ctx, activeMedia);
    }

    void togglePlayPause() {
        if (mediaTracker == null || activeMedia == null) return;
        PlaybackState ps = activeMedia.getPlaybackState();
        boolean wasPlaying = ps != null && MediaSessionTracker.isPlayingState(ps.getState());
        mediaTracker.togglePlayPause(activeMedia);
        flashControlFeedback(
                wasPlaying ? R.drawable.ic_media_pause : R.drawable.ic_media_play,
                appCtx != null ? appCtx.getString(wasPlaying ? R.string.media_paused : R.string.media_playing) : "",
                0);
    }

    void skipPrevious() {
        if (activeMedia == null) return;
        MediaSessionTracker.skipPrevious(activeMedia);
        flashControlFeedback(R.drawable.ic_media_prev,
                appCtx != null ? appCtx.getString(R.string.ambient_action_prev) : "", -1);
    }

    void skipNext() {
        if (activeMedia == null) return;
        MediaSessionTracker.skipNext(activeMedia);
        flashControlFeedback(R.drawable.ic_media_next,
                appCtx != null ? appCtx.getString(R.string.ambient_action_next) : "", 1);
    }

    private void flashControlFeedback(int iconRes, String msg, int dirX) {
        mediaCard.animate().cancel();
        if (dirX != 0) {
            mediaNudging = true;
            final float homeX = placedMediaX;
            mediaCard.animate().x(homeX + dirX * dp(12)).scaleX(1.018f).scaleY(1.018f)
                    .setDuration(105L).setInterpolator(Motion.easeOutExpo())
                    .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                    .withEndAction(() -> mediaCard.animate().x(placedMediaX).scaleX(1f).scaleY(1f)
                            .setDuration(210L).setInterpolator(Motion.springPop())
                            .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                            .withEndAction(() -> mediaNudging = false)
                            .start())
                    .start();
        } else {
            mediaNudging = false;
            mediaCard.animate().scaleX(1.032f).scaleY(1.032f)
                    .setDuration(100L).setInterpolator(Motion.easeOutExpo())
                    .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                    .withEndAction(() -> mediaCard.animate().scaleX(1f).scaleY(1f)
                            .setDuration(200L).setInterpolator(Motion.springPop())
                            .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                            .start())
                    .start();
        }
        if (interactiveControls && !TextUtils.isEmpty(msg)) {
            handler.removeCallbacks(resetHintRunnable);
            controlFeedbackActive = true;
            int primaryInk = ExpressiveGlass.adaptivePrimaryTextColor();
            mediaStatusDot.setVisibility(View.GONE);
            if (controlsIcon != null) {
                if (iconRes != 0) {
                    controlsIcon.setImageResource(iconRes);
                    controlsIcon.setImageTintList(ColorStateList.valueOf(primaryInk));
                    controlsIcon.setVisibility(View.VISIBLE);
                } else {
                    controlsIcon.setVisibility(View.GONE);
                }
            }
            mediaStatusText.setText(msg);
            mediaStatusText.setTextColor(primaryInk);
            if (controlsRow != null) {
                controlsRow.animate().cancel();
                controlsRow.setAlpha(0.25f);
                controlsRow.animate().alpha(1f).setDuration(160L)
                        .setInterpolator(Motion.easeOutExpo()).start();
            }
            handler.postDelayed(resetHintRunnable, 1500L);
        }
    }

    private void applyIdleMediaStatus(boolean playing, boolean animate) {
        controlFeedbackActive = false;
        boolean lightGlass = ExpressiveGlass.isLightGlass();
        statusDotDrawable.setColor(playing
                ? (lightGlass ? 0xFF15803D : 0xFF34C759)
                : (lightGlass ? 0x730F172A : 0x80FFFFFF));
        mediaStatusDot.setVisibility(View.VISIBLE);
        if (controlsIcon != null) controlsIcon.setVisibility(View.GONE);
        mediaStatusText.setText(playing ? R.string.media_playing : R.string.media_paused);
        mediaStatusText.setTextColor(ExpressiveGlass.adaptiveSecondaryTextColor());
        if (animate && controlsRow != null) {
            controlsRow.animate().cancel();
            controlsRow.setAlpha(0.35f);
            controlsRow.animate().alpha(1f).setDuration(200L)
                    .setInterpolator(Motion.easeOutExpo()).start();
        }
    }

    private void refreshAmbientMeta() {
        if (appCtx == null) return;
        // 1. Offline sunrise / sunset from configured coordinates.
        if (!TextUtils.isEmpty(latitude) && !TextUtils.isEmpty(longitude)) {
            LocalDateTime now = LocalDateTime.now();
            int[] sun = WallpaperMood.sun(now.toLocalDate(), latitude, longitude, ZoneId.systemDefault());
            int[] next = AmbientWeather.nextSolarEvent(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]);
            solarIcon.setImageResource(next[0] == 1 ? R.drawable.ic_ambient_sun_up : R.drawable.ic_ambient_sun_down);
            solarText.setText(AmbientWeather.formatHourMin(next[1]));
            solarGroup.setVisibility(View.VISIBLE);

            // 2. Live Open-Meteo weather (instant from 30-min cache, refreshed async).
            AmbientWeather.fetch(appCtx, latitude, longitude, snap -> {
                if (!started || appCtx == null) return;
                weatherIcon.setImageResource(AmbientWeather.iconResForWmo(snap.wmoCode, snap.isDay));
                String cond = appCtx.getString(AmbientWeather.conditionResForWmo(snap.wmoCode));
                StringBuilder label = new StringBuilder(AmbientWeather.formatTemperature(snap.tempC))
                        .append(" \u00B7 ").append(cond);
                if (!TextUtils.isEmpty(weatherCity)) label.append(" \u00B7 ").append(weatherCity);
                weatherText.setText(label.toString());
                boolean wasHidden = weatherGroup.getVisibility() != View.VISIBLE;
                weatherGroup.setVisibility(View.VISIBLE);
                if (wasHidden) {
                    weatherGroup.animate().cancel();
                    weatherGroup.setAlpha(0f);
                    weatherGroup.animate().alpha(1f).setDuration(450L)
                            .setInterpolator(Motion.easeOutExpo()).start();
                }
                infoDot.setVisibility(solarGroup.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
            });
        }
        infoDot.setVisibility(weatherGroup.getVisibility() == View.VISIBLE && solarGroup.getVisibility() == View.VISIBLE
                ? View.VISIBLE : View.GONE);

        // 3. Conditional BT Audio & VPN micro-badges.
        String audioName = AmbientWeather.activeAudioDeviceName(appCtx);
        if (!TextUtils.isEmpty(audioName)) {
            audioText.setText(audioName);
            audioChip.setVisibility(View.VISIBLE);
        } else {
            audioChip.setVisibility(View.GONE);
        }
        boolean vpn = AmbientWeather.isVpnActive(appCtx);
        vpnChip.setVisibility(vpn ? View.VISIBLE : View.GONE);
        badgesRow.setVisibility((audioChip.getVisibility() == View.VISIBLE || vpn) ? View.VISIBLE : View.GONE);
    }

    private int washGeneration;

    private void onMediaUpdated(List<MediaController> controllers) {
        if (!started) return;
        boolean hadMedia = hasMedia;
        activeMedia = (controllers != null && !controllers.isEmpty()) ? controllers.get(0) : null;
        hasMedia = activeMedia != null;

        if (!hasMedia) {
            handler.removeCallbacks(progressTicker);
            lastArtKey = "";
            if (hadMedia) {
                mediaNudging = false;
                mediaCard.animate().cancel();
                mediaCard.animate().alpha(0f).setDuration(450)
                        .withEndAction(() -> {
                            if (!hasMedia) {
                                mediaCard.setVisibility(View.GONE);
                                if (started) moveScene();
                            }
                        }).start();
                final int gen = ++washGeneration;
                artWashView.animate().cancel();
                artWashView.animate().alpha(0f).setDuration(600)
                        .withEndAction(() -> {
                            if (gen == washGeneration) {
                                artWashView.setImageBitmap(null);
                                recycleWashBitmap();
                            }
                        }).start();
                shiftGlowTo(PALETTE[colorIndex]);
            } else {
                mediaCard.setVisibility(View.GONE);
            }
            return;
        }

        bindMedia(activeMedia);
        if (!hadMedia) {
            mediaNudging = false;
            mediaCard.animate().cancel();
            mediaCard.setVisibility(View.VISIBLE);
            mediaCard.setAlpha(0f);
            mediaCard.post(() -> {
                if (!started || !hasMedia) return;
                placeScene(false);
                float targetY = mediaCard.getY();
                mediaCard.setY(targetY + dp(14));
                mediaCard.animate().alpha(1f).y(targetY)
                        .setDuration(680L).setInterpolator(Motion.easeOutExpo())
                        .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                        .start();
            });
        }
    }

    private void bindMedia(MediaController c) {
        if (appCtx == null) return;
        String pkg = c.getPackageName();
        PlaybackState ps = c.getPlaybackState();
        MediaMetadata md = c.getMetadata();
        boolean playing = ps != null && MediaSessionTracker.isPlayingState(ps.getState());
        String appName = loadAppName(pkg);

        mediaAppIcon.setImageDrawable(loadAppIcon(pkg));
        mediaAppName.setText(appName);
        lastMediaPlaying = playing;
        if (!controlFeedbackActive) {
            applyIdleMediaStatus(playing, false);
        }

        String title = MediaSessionTracker.extractTitle(md);
        String subtitle = MediaSessionTracker.extractSubtitle(md);
        mediaTitle.setText(!TextUtils.isEmpty(title) ? title : appName);
        mediaSubtitle.setText(!TextUtils.isEmpty(subtitle) ? subtitle : appName);

        // Artwork + ambient album color extraction + tiny 96x96 GPU-friendly blurred backdrop wash.
        String artKey = pkg + "|" + (title != null ? title : "") + "|" + (subtitle != null ? subtitle : "");
        boolean trackChanged = !lastArtKey.isEmpty() && !artKey.equals(lastArtKey);
        Bitmap art = MediaSessionTracker.extractArtwork(appCtx, md, 320, uriArtCache);
        if (!artKey.equals(lastArtKey) || (art != null && artImage.getVisibility() != View.VISIBLE)) {
            lastArtKey = artKey;
            if (art != null && !art.isRecycled()) {
                artFrame.setBackground(null);
                artImage.setImageBitmap(art);
                artImage.setVisibility(View.VISIBLE);
                artFallback.setVisibility(View.GONE);

                int vivid = AppAdapter.vividColor(new BitmapDrawable(appCtx.getResources(), art));
                shiftGlowTo(vivid);
                washGeneration++;
                artWashView.animate().cancel();
                // Pre-blur the atmospheric wash ONCE per track change into a silky 320x180 Gaussian texture
                // instead of running a 1920x1080 92px GPU RenderEffect blur on every Aerial video frame.
                Bitmap tinyWash = ExpressiveGlass.makeFastBlurred(art, 320, 180);
                if (tinyWash == null) tinyWash = Bitmap.createScaledBitmap(art, 320, 180, true);
                artWashView.setImageBitmap(tinyWash);
                washBitmap = (tinyWash != art) ? tinyWash : null;
                artWashView.animate().alpha(aerialVideoActive ? 0.14f : 0.32f).setDuration(900).start();
                if (!aerialVideoActive && wallpaperBackdrop == null && tinyWash != null && !tinyWash.isRecycled()) {
                    int rw = rootView.getWidth() > 0 ? rootView.getWidth() : 1920;
                    int rh = rootView.getHeight() > 0 ? rootView.getHeight() : 1080;
                    ExpressiveGlass.RefractionBackdrop washBg = ExpressiveGlass.wrapBackdrop(tinyWash, tinyWash, rw, rh);
                    washBackdrop = washBg;
                    ExpressiveGlass.setPanelBackdrop(mediaCard, washBg);
                    if (liquidClockView != null) liquidClockView.setCustomBackdrop(washBg);
                }
            } else {
                Drawable icon = loadAppIcon(pkg);
                int accent = AppAdapter.vividColor(icon);
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{blendColor(accent, 0xFF1E2636, 0.55f), blendColor(accent, 0xFF101520, 0.78f)});
                bg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(18)));
                artFrame.setBackground(bg);
                artImage.setImageBitmap(null);
                artImage.setVisibility(View.GONE);
                artFallback.setImageDrawable(icon);
                artFallback.setVisibility(View.VISIBLE);

                shiftGlowTo(accent);
                final int gen = ++washGeneration;
                artWashView.animate().cancel();
                artWashView.animate().alpha(0f).setDuration(600)
                        .withEndAction(() -> {
                            if (gen == washGeneration) {
                                artWashView.setImageBitmap(null);
                                recycleWashBitmap();
                            }
                        }).start();
            }
            if (trackChanged && mediaCard.getVisibility() == View.VISIBLE && mediaCard.getAlpha() > 0.5f) {
                artFrame.animate().cancel();
                artFrame.setScaleX(0.93f);
                artFrame.setScaleY(0.93f);
                artFrame.setAlpha(0.45f);
                artFrame.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(360L).setInterpolator(Motion.springPop()).start();
                mediaTitle.animate().cancel();
                mediaTitle.setAlpha(0.25f);
                mediaTitle.setTranslationY(dp(8));
                mediaTitle.animate().alpha(1f).translationY(0f)
                        .setDuration(320L).setInterpolator(Motion.easeOutExpo()).start();
                mediaSubtitle.animate().cancel();
                mediaSubtitle.setAlpha(0.25f);
                mediaSubtitle.setTranslationY(dp(6));
                mediaSubtitle.animate().alpha(1f).translationY(0f)
                        .setDuration(360L).setInterpolator(Motion.easeOutExpo()).start();
            }
        }

        handler.removeCallbacks(progressTicker);
        updateProgress(ps, md);
        if (playing) handler.postDelayed(progressTicker, 1000L);
    }

    private void updateProgress(@Nullable PlaybackState ps, @Nullable MediaMetadata md) {
        long duration = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0L;
        if (duration > 0L && ps != null) {
            long pos = Math.min(duration, MediaSessionTracker.currentPositionMs(ps, SystemClock.elapsedRealtime()));
            progressBlock.setVisibility(View.VISIBLE);
            liveBadge.setVisibility(View.GONE);
            timeElapsed.setText(MediaSessionTracker.formatTime(pos));
            timeDuration.setText(MediaSessionTracker.formatTime(duration));
            float fraction = Math.max(0f, Math.min(1f, pos / (float) duration));
            int trackW = progressTrack.getWidth();
            if (trackW > 0) {
                int targetW = Math.round(trackW * fraction);
                if (targetW != lastProgressWidth) {
                    lastProgressWidth = targetW;
                    progressFill.getLayoutParams().width = targetW;
                    progressFill.requestLayout();
                }
            } else {
                progressTrack.post(() -> {
                    if (started && activeMedia != null) updateProgress(ps, md);
                });
            }
        } else {
            progressBlock.setVisibility(View.GONE);
            boolean playing = ps != null && MediaSessionTracker.isPlayingState(ps.getState());
            if (appCtx != null) {
                liveBadge.setText(playing ? "\u25CF  " + appCtx.getString(R.string.media_live)
                        : appCtx.getString(R.string.media_paused));
            }
            boolean lightGlass = ExpressiveGlass.isLightGlass();
            liveBadge.setTextColor(playing
                    ? (lightGlass ? 0xFF15803D : 0xFF6BE88E)
                    : ExpressiveGlass.adaptiveSecondaryTextColor());
            liveBadge.setVisibility(View.VISIBLE);
        }
    }

    /** Uses Home's already-decoded wallpaper (e.g. Picsum or static photo) as instant Frame-0 refraction until disk decode finishes. */
    private void applyHomeWallpaperBackdropSeedIfEmpty() {
        if (wallpaperBackdrop != null) return;
        ExpressiveGlass.RefractionBackdrop homeWp = ExpressiveGlass.homeWallpaperRefraction();
        if (homeWp != null && !homeWp.sharp.isRecycled() && !homeWp.blur.isRecycled()) {
            wallpaperBackdrop = homeWp;
            wallpaperBackdropOwned = false;
            if (!aerialVideoActive) {
                ExpressiveGlass.setPanelBackdrop(mediaCard, homeWp);
                if (liquidClockView != null) liquidClockView.setCustomBackdrop(homeWp);
            }
        }
    }

    /**
     * When no local wallpaper file is active (e.g. Home is displaying an online Picsum photo or Aerial
     * is disabled/unavailable), mirrors Home's active photo into both the screensaver background and the
     * Liquid Glass backdrop of mediaCard + LiquidClockView.
     */
    private void applyHomeWallpaperFallback() {
        if (appCtx != null && clockWallpaperEnabled) {
            String wpChoice = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                    .getString(Config.WALLPAPER_CHOICE_KEY, null);
            if (usingLocalPhotos || LocalPhotoCatalog.isChoiceLocalPhoto(wpChoice)) {
                usingLocalPhotos = true;
                applyHomeWallpaperBackdropSeedIfEmpty();
                loadLocalPhotoWallpaperFallback(false);
                return;
            }
            if (PicsumWallpapers.isChoicePicsum(wpChoice) && PicsumWallpapers.hasCached(appCtx)) {
                wallpaperFile = PicsumWallpapers.currentFile(appCtx);
                applyHomeWallpaperBackdropSeedIfEmpty();
                loadWallpaper();
                return;
            }
        }
        ExpressiveGlass.RefractionBackdrop homeWp = ExpressiveGlass.homeWallpaperRefraction();
        if (homeWp == null || homeWp.sharp.isRecycled() || homeWp.blur.isRecycled()) {
            loadLocalPhotoWallpaperFallback(false);
            return;
        }
        Resources res = wallpaperRes != null ? wallpaperRes : rootView.getResources();
        DisplayMetrics dm = res.getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        int shade = wallpaperShade;
        wallpaperShown = true;
        GradientDrawable vignette = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x42000000, 0x1A000000, 0x6E000000});
        wallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallpaperView.setImageDrawable(new LayerDrawable(new Drawable[]{
                new BitmapDrawable(res, homeWp.sharp),
                new ColorDrawable(shade),
                vignette}));
        syncWallpaperMotion(false);
        setGlow(glowColor);
        // Set shared Home backdrop immediately on Frame 0, then refine with matching screensaver dim shade off-thread.
        ExpressiveGlass.RefractionBackdrop prevOwned = wallpaperBackdropOwned ? wallpaperBackdrop : null;
        wallpaperBackdrop = homeWp;
        wallpaperBackdropOwned = false;
        if (!aerialVideoActive) {
            ExpressiveGlass.setPanelBackdrop(mediaCard, homeWp);
            if (liquidClockView != null) liquidClockView.setCustomBackdrop(homeWp);
        }
        if (prevOwned != null) {
            ExpressiveGlass.runOnRefractThread(() -> {
                if (!prevOwned.sharp.isRecycled()) prevOwned.sharp.recycle();
                if (!prevOwned.blur.isRecycled()) prevOwned.blur.recycle();
            });
        }
        final int gen = ++wallpaperGeneration;
        ExpressiveGlass.runOnRefractThread(() -> {
            if (homeWp.sharp.isRecycled()) return;
            ExpressiveGlass.RefractionBackdrop shaded =
                    buildWallpaperRefraction(homeWp.sharp, shade, w, h, false);
            if (shaded == null) return;
            handler.post(() -> {
                if (!started || gen != wallpaperGeneration) {
                    if (!shaded.sharp.isRecycled()) shaded.sharp.recycle();
                    if (!shaded.blur.isRecycled()) shaded.blur.recycle();
                    return;
                }
                ExpressiveGlass.RefractionBackdrop oldOwned = wallpaperBackdropOwned ? wallpaperBackdrop : null;
                wallpaperBackdrop = shaded;
                wallpaperBackdropOwned = true;
                if (wallpaperMotion.isRunning()) {
                    shaded.setMotionTransform(
                            wallpaperMotion.currentScale(), wallpaperMotion.currentTx(), wallpaperMotion.currentTy());
                }
                if (!aerialVideoActive) {
                    ExpressiveGlass.setPanelBackdrop(mediaCard, shaded);
                    if (liquidClockView != null) liquidClockView.setCustomBackdrop(shaded);
                }
                if (oldOwned != null && oldOwned != shaded) {
                    ExpressiveGlass.runOnRefractThread(() -> {
                        if (!oldOwned.sharp.isRecycled()) oldOwned.sharp.recycle();
                        if (!oldOwned.blur.isRecycled()) oldOwned.blur.recycle();
                    });
                }
            });
        });
    }

    /** Full-resolution Screensaver loader & rotator for Local / USB photos. */
    private void loadLocalPhotoWallpaperFallback(boolean advanceNext) {
        if (appCtx == null || !clockWallpaperEnabled || (!advanceNext && wallpaperShown)) return;
        String wpChoice = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        if (!usingLocalPhotos && !LocalPhotoCatalog.isChoiceLocalPhoto(wpChoice)) return;
        final Resources res = wallpaperRes != null ? wallpaperRes : rootView.getResources();
        final DisplayMetrics dm = res.getDisplayMetrics();
        final int w = dm.widthPixels, h = dm.heightPixels;
        final int shade = wallpaperShade;
        final int generation = ++wallpaperGeneration;
        final String curUri = !TextUtils.isEmpty(currentLocalPhotoUri)
                ? currentLocalPhotoUri
                : appCtx.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE)
                        .getString("local_photo_uri", "");
        new Thread(() -> {
            List<LocalPhotoCatalog.PhotoEntry> list = LocalPhotoCatalog.resolvePlaylist(appCtx);
            if (list.isEmpty()) return;
            LocalPhotoCatalog.PhotoEntry entry = advanceNext
                    ? LocalPhotoCatalog.pickNextFromList(list, curUri, FeaturePrefs.localPhotoOrder(appCtx), random)
                    : LocalPhotoCatalog.findByUri(list, curUri);
            if (entry == null) {
                entry = LocalPhotoCatalog.pickNextFromList(list, curUri, FeaturePrefs.localPhotoOrder(appCtx), random);
            }
            if (entry == null || (advanceNext && entry.uri.equals(curUri) && list.size() <= 1)) return;
            final String chosenUri = entry.uri;
            Bitmap bmp = decodeUri(chosenUri, w, h);
            if (bmp == null) return;
            ExpressiveGlass.RefractionBackdrop wpBg = buildWallpaperRefraction(bmp, shade, w, h, false);
            handler.post(() -> {
                if (!started || generation != wallpaperGeneration || (!advanceNext && wallpaperShown)) {
                    bmp.recycle();
                    if (wpBg != null) {
                        if (!wpBg.sharp.isRecycled()) wpBg.sharp.recycle();
                        if (!wpBg.blur.isRecycled()) wpBg.blur.recycle();
                    }
                    return;
                }
                currentLocalPhotoUri = chosenUri;
                wallpaperShown = true;
                ExpressiveGlass.RefractionBackdrop oldOwned = wallpaperBackdropOwned ? wallpaperBackdrop : null;
                wallpaperBackdrop = wpBg;
                wallpaperBackdropOwned = (wpBg != null);
                if (wpBg != null && wallpaperMotion.isRunning()) {
                    wpBg.setMotionTransform(
                            wallpaperMotion.currentScale(), wallpaperMotion.currentTx(), wallpaperMotion.currentTy());
                }
                if (!aerialVideoActive && wpBg != null) {
                    ExpressiveGlass.setPanelBackdrop(mediaCard, wpBg);
                    if (liquidClockView != null) liquidClockView.setCustomBackdrop(wpBg);
                }
                if (oldOwned != null && oldOwned != wpBg) {
                    ExpressiveGlass.runOnRefractThread(() -> {
                        if (!oldOwned.sharp.isRecycled()) oldOwned.sharp.recycle();
                        if (!oldOwned.blur.isRecycled()) oldOwned.blur.recycle();
                    });
                }
                GradientDrawable vignette = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x42000000, 0x1A000000, 0x6E000000});
                wallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                wallpaperView.setImageDrawable(new LayerDrawable(new Drawable[]{
                        new BitmapDrawable(res, bmp),
                        new ColorDrawable(shade),
                        vignette}));
                syncWallpaperMotion(false);
                setGlow(glowColor);
            });
        }, "clock-local-photo").start();
    }

    /** Enables slow Ken Burns motion on the screensaver wallpaper strictly for full-bleed static photos. */
    private void syncWallpaperMotion(boolean fitCenter) {
        if (!started || appCtx == null || wallpaperView == null) {
            wallpaperMotion.stopImmediate();
            return;
        }
        boolean want = WallpaperMotion.shouldAnimate(
                FeaturePrefs.isWallpaperMotionEnabled(appCtx),
                clockWallpaperEnabled && wallpaperShown,
                aerialVideoActive || localVideoMode,
                noAnim(),
                !fitCenter);
        if (want) {
            wallpaperMotion.setOnTransformListener((scale, tx, ty) -> {
                if (aerialVideoActive || localVideoMode) return;
                ExpressiveGlass.RefractionBackdrop bg = wallpaperBackdrop;
                if (bg == null || bg.sharp.isRecycled() || bg.blur.isRecycled()) return;
                boolean identity = Math.abs(scale - 1f) < 1e-4f && Math.abs(tx) < 0.05f && Math.abs(ty) < 0.05f;
                long now = SystemClock.uptimeMillis();
                long minIntervalMs = screensaverSampleIntervalMs(ExpressiveGlass.isHomeLiquidOpticsEnabled());
                if (!identity && minIntervalMs > 0L && (now - lastMotionRefractMs) < minIntervalMs) return;
                lastMotionRefractMs = now;
                if (bg.setMotionTransform(scale, tx, ty)) {
                    if (hasMedia && mediaCard != null && mediaCard.getVisibility() == View.VISIBLE) {
                        ExpressiveGlass.invalidateLiquidPanels(mediaCard);
                    }
                    if (liquidClockView != null && liquidClockEnabled) {
                        liquidClockView.invalidate();
                    }
                }
            });
            wallpaperMotion.attach(wallpaperView);
            wallpaperMotion.start();
        } else {
            wallpaperMotion.stopImmediate();
        }
    }

    @Nullable
    private Bitmap decodeUri(String uriOrPath, int targetW, int targetH) {
        try {
            int exifOrientation = ExifInterface.ORIENTATION_NORMAL;
            try (java.io.InputStream exifIn = LocalPhotoCatalog.openStream(appCtx, uriOrPath)) {
                if (exifIn != null) {
                    exifOrientation = new ExifInterface(exifIn)
                            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                }
            } catch (Exception ignored) {
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            try (java.io.InputStream in = LocalPhotoCatalog.openStream(appCtx, uriOrPath)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, opts);
            }
            int w = opts.outWidth, h = opts.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = WallpaperSize.sampleSize(w, h, targetW, targetH);
            if (!WallpaperSize.accepted(w / sample, h / sample)) return null;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(w / sample, h / sample, targetW, targetH);
            if (scale != null) {
                opts.inScaled = true;
                opts.inDensity = scale[0];
                opts.inTargetDensity = scale[1];
            }
            opts.inPreferredConfig = trueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            opts.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            Bitmap bmp;
            try (java.io.InputStream in = LocalPhotoCatalog.openStream(appCtx, uriOrPath)) {
                if (in == null) return null;
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            return applyExifOrientation(bmp, exifOrientation);
        } catch (Exception | OutOfMemoryError ignored) {
            return null;
        }
    }

    @Nullable
    static Bitmap applyExifOrientation(@Nullable Bitmap bmp, int orientation) {
        if (bmp == null) return null;
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90f); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180f); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270f); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1f, 1f); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1f, -1f); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: m.postRotate(90f); m.postScale(-1f, 1f); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: m.postRotate(270f); m.postScale(-1f, 1f); break;
            default: return bmp;
        }
        try {
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rotated != bmp) bmp.recycle();
            return rotated;
        } catch (OutOfMemoryError | RuntimeException ignored) {
            return bmp;
        }
    }

    private void loadWallpaper() {
        File file = wallpaperFile;
        int shade = wallpaperShade;
        boolean deep = trueColor;
        Resources res = wallpaperRes;
        DisplayMetrics dm = res.getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        int generation = ++wallpaperGeneration;
        new Thread(() -> {
            Bitmap bmp = decode(file, w, h, deep);
            if (bmp == null) return;
            boolean fitCenter = usingImmichPhotos && bmp.getHeight() > bmp.getWidth();
            // Build matching dimmed backdrop for mediaCard & LiquidClockView when Aerial video is off.
            ExpressiveGlass.RefractionBackdrop wpBg = buildWallpaperRefraction(bmp, shade, w, h, fitCenter);
            handler.post(() -> {
                if (generation != wallpaperGeneration || wallpaperShown) {
                    bmp.recycle();
                    if (wpBg != null) {
                        if (!wpBg.sharp.isRecycled()) wpBg.sharp.recycle();
                        if (!wpBg.blur.isRecycled()) wpBg.blur.recycle();
                    }
                    return;
                }
                wallpaperShown = true;
                ExpressiveGlass.RefractionBackdrop oldOwned = wallpaperBackdropOwned ? wallpaperBackdrop : null;
                wallpaperBackdrop = wpBg;
                wallpaperBackdropOwned = (wpBg != null);
                if (wpBg != null && wallpaperMotion.isRunning()) {
                    wpBg.setMotionTransform(
                            wallpaperMotion.currentScale(), wallpaperMotion.currentTx(), wallpaperMotion.currentTy());
                }
                if (!aerialVideoActive && wpBg != null) {
                    ExpressiveGlass.setPanelBackdrop(mediaCard, wpBg);
                    if (liquidClockView != null) liquidClockView.setCustomBackdrop(wpBg);
                }
                if (oldOwned != null && oldOwned != wpBg) {
                    ExpressiveGlass.runOnRefractThread(() -> {
                        if (!oldOwned.sharp.isRecycled()) oldOwned.sharp.recycle();
                        if (!oldOwned.blur.isRecycled()) oldOwned.blur.recycle();
                    });
                }
                // Soft vertical vignette over the dimmed mood wallpaper keeps typography ultra-crisp.
                GradientDrawable vignette = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x42000000, 0x1A000000, 0x6E000000});
                wallpaperView.setScaleType(fitCenter
                        ? ImageView.ScaleType.FIT_CENTER
                        : ImageView.ScaleType.CENTER_CROP);
                wallpaperView.setImageDrawable(new LayerDrawable(new Drawable[]{
                        new BitmapDrawable(res, bmp),
                        new ColorDrawable(shade),
                        vignette}));
                syncWallpaperMotion(fitCenter);
                setGlow(glowColor);
            });
        }, "clock-wallpaper").start();
    }

    /** Keep screensaver static-wallpaper uSharp crisp (matching Aerial video & Home) for Liquid Glass rims. */
    static final boolean PREFILTER_STATIC_WALLPAPER_SHARP = false;

    @Nullable
    private static ExpressiveGlass.RefractionBackdrop buildWallpaperRefraction(
            Bitmap src, int shade, int screenW, int screenH, boolean fitCenter) {
        try {
            int sw = src.getWidth(), sh = src.getHeight();
            int tier = ExpressiveGlass.refractResolutionTier();
            int targetW = ExpressiveGlass.aerialSampleWidthForTier(tier, screenW, screenH);
            int targetH = ExpressiveGlass.aerialSampleHeightForTier(tier, screenW, screenH);
            Bitmap sharp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(sharp);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            if (fitCenter && sw > 0 && sh > 0) {
                c.drawColor(Color.BLACK);
                float scale = Math.min(targetW / (float) sw, targetH / (float) sh);
                int dw = Math.max(1, Math.round(sw * scale));
                int dh = Math.max(1, Math.round(sh * scale));
                int dl = (targetW - dw) / 2;
                int dt = (targetH - dh) / 2;
                c.drawBitmap(src, null, new Rect(dl, dt, dl + dw, dt + dh), paint);
            } else {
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
                c.drawBitmap(src, crop, new Rect(0, 0, targetW, targetH), paint);
            }
            if (shade != 0) c.drawColor(shade);
            Bitmap blur = ExpressiveGlass.makeFastBlurred(sharp, ExpressiveGlass.REFRACT_BLUR_W, ExpressiveGlass.REFRACT_BLUR_H, PREFILTER_STATIC_WALLPAPER_SHARP);
            if (blur == null) {
                sharp.recycle();
                return null;
            }
            return ExpressiveGlass.wrapBackdrop(sharp, blur, screenW, screenH);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private static Bitmap decode(File file, int screenW, int screenH, boolean trueColor) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, screenW, screenH);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, screenW, screenH);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = trueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            // sRGB at decode time, as WallpaperPlayer: a colour-profiled photo would be converted every frame.
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            int exifOrientation = ExifInterface.ORIENTATION_NORMAL;
            try {
                exifOrientation = new ExifInterface(file.getPath())
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } catch (Exception ignored) {
            }
            return applyExifOrientation(BitmapFactory.decodeFile(file.getPath(), options), exifOrientation);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    private void advanceWallpaper() {
        if (usingLocalPhotos) {
            if (localPhotoRotationMs <= 0L) return;
            shownMs += MOVE_MS;
            if (shownMs < localPhotoRotationMs) return;
            shownMs = 0L;
            loadLocalPhotoWallpaperFallback(true);
            return;
        }
        if (rotation == null || rotationMs <= 0 || rotation.size() < 2) return;
        shownMs += MOVE_MS;
        if (shownMs < rotationMs) return;
        shownMs = 0;
        File next = WallpaperRotation.pick(playable(), wallpaperFile.getName(), order, random);
        if (next.equals(wallpaperFile)) return;
        wallpaperFile = next;
        wallpaperShown = false;
        loadWallpaper();
    }

    private boolean noAnim() {
        return reducedMotion || !animationsEnabled;
    }

    private List<File> playable() {
        if (moods.isEmpty()) return rotation;
        LocalDateTime now = LocalDateTime.now();
        int[] sun = WallpaperMood.sun(now.toLocalDate(), latitude, longitude, ZoneId.systemDefault());
        return WallpaperMood.select(rotation, moods,
                WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    private void moveScene() {
        content.animate().cancel();
        if (noAnim()) {
            contentAnimating = false;
            mediaNudging = false;
            placeScene(true);
            content.setAlpha(1f);
            if (liquidClockView != null) liquidClockView.invalidate();
            if (hasMedia && mediaCard.getVisibility() == View.VISIBLE) {
                mediaCard.animate().cancel();
                mediaCard.setAlpha(1f);
                ExpressiveGlass.invalidateLiquidPanels(mediaCard);
            }
            return;
        }
        contentAnimating = true;
        float outContentY = content.getY() - dp(10);
        content.animate().alpha(0f).y(outContentY).setDuration(750L)
                .setInterpolator(Motion.easeInExit())
                .setUpdateListener(a -> { if (liquidClockView != null) liquidClockView.invalidate(); })
                .withEndAction(() -> {
            if (!started) {
                contentAnimating = false;
                return;
            }
            placeScene(true);
            float[] targetContent = currentDriftedContentPos();
            content.setX(targetContent[0]);
            content.setY(targetContent[1] + dp(14));
            content.animate().alpha(1f).y(targetContent[1]).setDuration(1050L)
                    .setInterpolator(Motion.easeOutExpo())
                    .setUpdateListener(a -> { if (liquidClockView != null) liquidClockView.invalidate(); })
                    .withEndAction(() -> {
                        contentAnimating = false;
                        if (liquidClockView != null) liquidClockView.invalidate();
                    }).start();
            if (hasMedia && mediaCard.getVisibility() == View.VISIBLE) {
                mediaNudging = false;
                mediaCard.animate().cancel();
                float targetMediaY = placedMediaY;
                mediaCard.setX(placedMediaX);
                mediaCard.setY(targetMediaY + dp(14));
                mediaCard.animate().alpha(1f).y(targetMediaY).setDuration(1050L)
                        .setInterpolator(Motion.easeOutExpo())
                        .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                        .start();
            }
        }).start();
        if (hasMedia && mediaCard.getVisibility() == View.VISIBLE) {
            mediaNudging = false;
            mediaCard.animate().cancel();
            mediaCard.animate().alpha(0f).y(mediaCard.getY() - dp(10)).setDuration(750L)
                    .setInterpolator(Motion.easeInExit())
                    .setUpdateListener(a -> ExpressiveGlass.invalidateLiquidPanels(mediaCard))
                    .start();
        }
    }

    private void placeScene(boolean advanceSlot) {
        int parentW = rootView.getWidth();
        int parentH = rootView.getHeight();
        if (parentW <= 0 || parentH <= 0) return;

        int clockW = content.getWidth();
        int clockH = content.getHeight();
        int mediaW = mediaCard.getWidth();
        int mediaH = mediaCard.getHeight();
        boolean showMedia = hasMedia && mediaCard.getVisibility() == View.VISIBLE && mediaW > 0 && mediaH > 0;

        if (advanceSlot || layoutSlot < 0) {
            int nextSlot = random.nextInt(4);
            if (nextSlot == layoutSlot) nextSlot = (nextSlot + 1) % 4;
            layoutSlot = nextSlot;
            int jitterRange = dp(18);
            currentJitterX = random.nextInt(jitterRange * 2 + 1) - jitterRange;
            currentJitterY = random.nextInt(jitterRange * 2 + 1) - jitterRange;
            currentRandX = random.nextFloat();
            currentRandY = random.nextFloat();
        }

        int padX = content.getPaddingLeft();
        int padY = content.getPaddingTop();
        int visualClockW = Math.max(1, clockW - padX - content.getPaddingRight());
        int visualClockH = Math.max(1, clockH - padY - content.getPaddingBottom());
        int marginX = dp(56);
        int marginY = dp(48);
        placedOnce = true;

        float[] pos = computePlacement(layoutSlot, parentW, parentH, visualClockW, visualClockH,
                mediaW, mediaH, showMedia, marginX, marginY, currentJitterX, currentJitterY,
                currentRandX, currentRandY);
        placedContentX = pos[0] - padX;
        placedContentY = pos[1] - padY;
        float[] drifted = currentDriftedContentPos();
        if (advanceSlot || !contentAnimating) {
            content.setX(drifted[0]);
            content.setY(drifted[1]);
        }
        if (showMedia) {
            placedMediaX = pos[2];
            placedMediaY = pos[3];
            if (advanceSlot || !mediaNudging) {
                mediaCard.setX(pos[2]);
            }
            mediaCard.setY(pos[3]);
            ExpressiveGlass.invalidateLiquidPanels(mediaCard);
            updateGlowCenter((pos[2] + mediaW / 2f) / parentW, (pos[3] + mediaH / 2f) / parentH);
        } else {
            updateGlowCenter((pos[0] + visualClockW / 2f) / parentW, (pos[1] + visualClockH / 2f) / parentH);
        }
        positionAerialCaption();
    }

    /**
     * Pure placement math returning {clockX, clockY, mediaX, mediaY}.
     * When music is active, rotates through 4 non-overlapping editorial quadrant compositions:
     *   0: Clock Top-Left,    Now Playing Bottom-Left
     *   1: Clock Top-Left,    Now Playing Bottom-Right
     *   2: Clock Top-Right,   Now Playing Bottom-Right
     *   3: Clock Bottom-Left, Now Playing Top-Right
     */
    static float[] computePlacement(int slot, int parentW, int parentH,
                                    int clockW, int clockH, int mediaW, int mediaH,
                                    boolean showMedia, int marginX, int marginY,
                                    int jitterX, int jitterY, float randX, float randY) {
        int maxClockX = Math.max(marginX, parentW - clockW - marginX);
        int maxClockY = Math.max(marginY, parentH - clockH - marginY);
        if (!showMedia) {
            float cx = marginX + (maxClockX - marginX) * (0.08f + 0.84f * randX);
            float cy = marginY + (maxClockY - marginY) * (0.08f + 0.84f * randY);
            return new float[]{cx, cy, 0f, 0f};
        }
        int maxMediaX = Math.max(marginX, parentW - mediaW - marginX);
        int maxMediaY = Math.max(marginY, parentH - mediaH - marginY);
        float cx, cy, mx, my;
        switch (slot & 3) {
            case 0: // Top-Left clock + Bottom-Left Now Playing
                cx = clamp(marginX + jitterX, marginX, maxClockX);
                cy = clamp(marginY + jitterY, marginY, maxClockY);
                mx = clamp(marginX + jitterX, marginX, maxMediaX);
                my = clamp(maxMediaY - jitterY, marginY, maxMediaY);
                break;
            case 1: // Top-Left clock + Bottom-Right Now Playing
                cx = clamp(marginX + jitterX, marginX, maxClockX);
                cy = clamp(marginY + jitterY, marginY, maxClockY);
                mx = clamp(maxMediaX - jitterX, marginX, maxMediaX);
                my = clamp(maxMediaY - jitterY, marginY, maxMediaY);
                break;
            case 2: // Top-Right clock + Bottom-Right Now Playing
                cx = clamp(maxClockX - jitterX, marginX, maxClockX);
                cy = clamp(marginY + jitterY, marginY, maxClockY);
                mx = clamp(maxMediaX - jitterX, marginX, maxMediaX);
                my = clamp(maxMediaY - jitterY, marginY, maxMediaY);
                break;
            default: // Bottom-Left clock + Top-Right Now Playing
                cx = clamp(marginX + jitterX, marginX, maxClockX);
                cy = clamp(maxClockY - jitterY, marginY, maxClockY);
                mx = clamp(maxMediaX - jitterX, marginX, maxMediaX);
                my = clamp(marginY + jitterY, marginY, maxMediaY);
                break;
        }
        return new float[]{cx, cy, mx, my};
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void shiftGlowTo(int targetColor) {
        if (glowOff) return;
        if (glowAnimator != null) {
            glowAnimator.cancel();
            glowAnimator = null;
        }
        int from = glowColor;
        if (from == targetColor) return;
        if (noAnim()) {
            setGlow(targetColor);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofObject(GLOW_EVALUATOR, from, targetColor);
        anim.setDuration(GLOW_FADE_MS);
        anim.setInterpolator(Motion.smoothDecel());
        anim.addUpdateListener(a -> {
            if (started) setGlow((int) a.getAnimatedValue());
        });
        glowAnimator = anim;
        anim.start();
    }

    private boolean ensureGlowMask() {
        if (glowOff || ambientGlowView == null) return false;
        if (glowMaskBitmap != null && !glowMaskBitmap.isRecycled() && glowMaskCanvas != null && glowDrawable != null) {
            return true;
        }
        try {
            glowMaskBitmap = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
            glowMaskCanvas = new Canvas(glowMaskBitmap);
            glowDrawable = new BitmapDrawable(rootView.getResources(), glowMaskBitmap);
            glowDrawable.setFilterBitmap(true);
            glowDrawable.setDither(true);
            glowDrawable.setGravity(Gravity.FILL);
            ambientGlowView.setBackground(glowDrawable);
            return true;
        } catch (OutOfMemoryError ignored) {
            glowMaskBitmap = null;
            glowMaskCanvas = null;
            glowDrawable = null;
            return false;
        }
    }

    private void updateGlowCenter(float cx, float cy) {
        if (glowOff) return;
        if (Math.abs(cx - glowCenterX) < 0.01f && Math.abs(cy - glowCenterY) < 0.01f) return;
        if (!ensureGlowMask()) return;
        glowCenterX = cx;
        glowCenterY = cy;
        int w = glowMaskBitmap.getWidth();
        int h = glowMaskBitmap.getHeight();
        glowMaskBitmap.eraseColor(Color.TRANSPARENT);
        glowMaskPaint.setShader(new RadialGradient(
                cx * w, cy * h, Math.max(1f, w * 0.56f),
                new int[]{0x52FFFFFF, 0x1EFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        glowMaskCanvas.drawRect(0f, 0f, w, h, glowMaskPaint);
        glowMaskBitmap.prepareToDraw();
        ambientGlowView.invalidate();
    }

    private void setGlow(int color) {
        glowColor = color;
        if (glowOff || !ensureGlowMask()) return;
        int c = color & 0x00FFFFFF;
        // Richer ambient tint when synced to album art; softer over dimmed home wallpaper when idle.
        int alpha = hasMedia ? 255 : (wallpaperShown ? 118 : 206);
        glowDrawable.setTint(0xFF000000 | c);
        glowDrawable.setAlpha(alpha);
        ambientGlowView.invalidate();
    }

    private Drawable loadAppIcon(String pkg) {
        Drawable cached = iconCache.get(pkg);
        if (cached != null) return cached;
        Drawable d = null;
        try {
            PackageManager pm = appCtx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            d = ai.loadIcon(pm);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        if (d == null) d = appCtx.getDrawable(R.drawable.ic_apps);
        iconCache.put(pkg, d);
        return d;
    }

    private String loadAppName(String pkg) {
        String custom = appLabels.get(pkg);
        if (!TextUtils.isEmpty(custom)) return custom;
        String cached = nameCache.get(pkg);
        if (cached != null) return cached;
        String name = pkg;
        try {
            PackageManager pm = appCtx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence l = ai.loadLabel(pm);
            if (!TextUtils.isEmpty(l)) name = Cards.cleanLabel(l.toString(), pkg);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        nameCache.put(pkg, name);
        return name;
    }

    private void applyRoundedOutline(View v, int radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        ExpressiveGlass.effectiveRadiusPx(radiusPx));
            }
        });
        v.setClipToOutline(true);
    }

    private static int blendColor(int a, int b, float ratioB) {
        float ratioA = 1f - ratioB;
        int r = Math.round(((a >> 16) & 0xFF) * ratioA + ((b >> 16) & 0xFF) * ratioB);
        int g = Math.round(((a >> 8) & 0xFF) * ratioA + ((b >> 8) & 0xFF) * ratioB);
        int bl = Math.round((a & 0xFF) * ratioA + (b & 0xFF) * ratioB);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
