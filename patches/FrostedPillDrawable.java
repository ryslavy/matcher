package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.IntSupplier;

/**
 * Top-bar pill background with real frosted-glass blurred wallpaper backdrop (matching DockDecoration),
 * top specular sheen and dual-tone rim at rest, switching cleanly to Apple TV white while focused.
 * Optionally takes an accent colour (for the VPN status pill) so even status pills keep live frosted blur.
 */
final class FrostedPillDrawable extends Drawable {

    private static Bitmap sharedBackdropBmp;
    private static BitmapShader sharedBackdropShader;
    private static Bitmap sharedSharpBmp;
    private static BitmapShader sharedSharpShader;
    private static Bitmap sharedHeroBmp;
    private static BitmapShader sharedHeroShader;
    private static Bitmap sharedAmbientBmp;
    private static BitmapShader sharedAmbientShader;

    static void clearSharedShaders() {
        sharedBackdropBmp = null;
        sharedBackdropShader = null;
        sharedSharpBmp = null;
        sharedSharpShader = null;
        sharedHeroBmp = null;
        sharedHeroShader = null;
        sharedAmbientBmp = null;
        sharedAmbientShader = null;
    }

    private final View host;
    private final FrameLayout root;
    private final WallpaperPlayer wallpaperPlayer;
    @Nullable
    private final ImageView heroArt;
    @Nullable
    private final View ambientView;
    @Nullable
    private final IntSupplier ambientColorSupplier;
    private final float density;
    private final float cornerRadiusPx;
    private final int accentColor;

    private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint crystalSharpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint heroPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private int cachedAmbientFilterRgb = -1;
    @Nullable
    private PorterDuffColorFilter cachedAmbientFilter;
    private int lastBackdropFilterStyle = -1;
    private int lastBackdropFilterOpacity = -1;
    @Nullable
    private android.graphics.ColorFilter cachedBackdropFilter;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerContrast = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusedFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activatedFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activatedRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint liquidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final RectF strokeRect = new RectF();
    private final RectF shadowRect = new RectF();
    private final int[] rootPos = new int[2];
    private final int[] scrLoc = new int[2];
    private final Matrix shaderMatrix = new Matrix();
    private final Matrix rootMatrix = new Matrix();
    private final float[] rootVals = new float[9];
    private final Matrix tempMatrix = new Matrix();
    private final float[] matrixVals = new float[9];
    @Nullable
    private RuntimeShader liquidShader;
    private boolean liquidFailed;
    private long boundBackdropKey = -1L;
    private int lastRimRgb = -1;
    private float cachedRimR = 1f, cachedRimG = 1f, cachedRimB = 1f;
    private int liquidAlpha = 255;

    private boolean focused;
    private boolean activated;
    private int shaderHeight = -1;
    private int shaderWidth = -1;
    private int shaderSeed = -1;
    private int shaderOpacity = -1;
    private boolean shaderFrostedFill = true;
    private int shaderStyle = -1;
    private int cachedTintTopArgb;
    private int cachedTintBotArgb;

    FrostedPillDrawable(View host, FrameLayout root, WallpaperPlayer wallpaperPlayer,
                        @Nullable ImageView heroArt, @Nullable View ambientView,
                        @Nullable IntSupplier ambientColorSupplier,
                        float density, float cornerRadiusPx) {
        this(host, root, wallpaperPlayer, heroArt, ambientView, ambientColorSupplier, density, cornerRadiusPx, 0);
    }

    FrostedPillDrawable(View host, FrameLayout root, WallpaperPlayer wallpaperPlayer,
                        @Nullable ImageView heroArt, @Nullable View ambientView,
                        @Nullable IntSupplier ambientColorSupplier,
                        float density, float cornerRadiusPx, int accentColor) {
        this.host = host;
        this.root = root;
        this.wallpaperPlayer = wallpaperPlayer;
        this.heroArt = heroArt;
        this.ambientView = ambientView;
        this.ambientColorSupplier = ambientColorSupplier;
        this.density = density;
        this.cornerRadiusPx = cornerRadiusPx;
        this.accentColor = accentColor;

        outerContrast.setStyle(Paint.Style.STROKE);
        outerContrast.setStrokeWidth(0.8f * density);
        outerContrast.setColor(0x32000000);

        rim.setStyle(Paint.Style.STROKE);
        if (accentColor != 0) {
            rim.setStrokeWidth(1.6f * density);
            rim.setColor(accentColor);
            focusedFill.setColor((0x2C << 24) | (accentColor & 0xFFFFFF));
        } else {
            rim.setStrokeWidth(1.25f * density);
            focusedFill.setColor(0x1EFFFFFF);
        }

        activatedFill.setColor(0x5C6EC1FF);
        activatedRim.setStyle(Paint.Style.STROKE);
        activatedRim.setStrokeWidth(1.5f * density);
        activatedRim.setColor(0xFF6EC1FF);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { }
                @Override public void onViewDetachedFromWindow(View v) {
                    RuntimeShader s = liquidShader;
                    if (s != null) {
                        liquidShader = null;
                        boundBackdropKey = -1L;
                        liquidPaint.setShader(null);
                        ExpressiveGlass.recycleLiquidShader(s);
                    }
                }
            });
        }
    }

    /**
     * Computes host's unscrolled top-left position inside root. Unlike ViewGroup.offsetDescendantRectToMyCoords,
     * this intentionally ignores host's own scrollX/scrollY: singleLine centered TextViews (such as btnWifi and
     * btnVpn) scroll their internal layout to ~524k px, while View.drawBackground draws at host's unscrolled box.
     */
    private boolean locateInRoot(int[] out) {
        int x = 0, y = 0;
        View cur = host;
        while (cur != null && cur != root) {
            x += cur.getLeft() + Math.round(cur.getTranslationX());
            y += cur.getTop() + Math.round(cur.getTranslationY());
            ViewParent parent = cur.getParent();
            if (!(parent instanceof View)) return false;
            cur = (View) parent;
            if (cur != root) {
                x -= cur.getScrollX();
                y -= cur.getScrollY();
            }
        }
        if (cur != root) return false;
        out[0] = x;
        out[1] = y;
        return true;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] stateSet) {
        boolean nextFocused = false;
        boolean nextActivated = false;
        for (int s : stateSet) {
            if (s == android.R.attr.state_focused) nextFocused = true;
            else if (s == android.R.attr.state_activated) nextActivated = true;
        }
        if (nextFocused == focused && nextActivated == activated) return false;
        focused = nextFocused;
        activated = nextActivated;
        invalidateSelf();
        return true;
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        rect.set(b);
        float r = ExpressiveGlass.effectiveRadiusPx(Math.min(cornerRadiusPx, Math.min(rect.width(), rect.height()) * 0.5f));

        // Soft outer elevation shadow matching DockDecoration (keep live frosted glass even when focused!).
        shadow.setColor(0x26000000);
        shadowRect.set(rect);
        shadowRect.inset(-1f * density, -1f * density);
        shadowRect.offset(0, 3f * density);
        float shadowR = r > 0.5f ? r + density : 0f;
        c.drawRoundRect(shadowRect, shadowR, shadowR, shadow);

        // True frosted-glass backdrop (or full-surface Liquid Clear crystal interior when STYLE_LIQUID_CLEAR is active).
        boolean located = host.getWidth() > 0 && root.getWidth() > 0 && root.getHeight() > 0 && locateInRoot(rootPos);
        int pillRimRgb = accentColor != 0 ? (accentColor & 0x00FFFFFF) : ExpressiveGlass.tonalRimTint(ExpressiveGlass.dynamicSeedRgb());
        boolean frostedFill = ExpressiveGlass.isGlassFrostedFillEnabled();
        int glassOp = ExpressiveGlass.glassOpacity();
        boolean crystalInteriorDrawn = frostedFill
                && ExpressiveGlass.isLiquidClear()
                && ExpressiveGlass.isHomeLiquidOpticsEnabled()
                && drawLiquidPass(c, r, pillRimRgb, true);
        Bitmap blurred = (frostedFill && wallpaperPlayer != null) ? wallpaperPlayer.blurred() : null;
        if (!crystalInteriorDrawn && located && blurred != null && !blurred.isRecycled()) {
            if (blurred != sharedBackdropBmp || sharedBackdropShader == null) {
                sharedBackdropBmp = blurred;
                sharedBackdropShader = new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sharedBackdropShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                }
            }
            backdropPaint.setDither(true);
            fill.setDither(true);
            if (backdropPaint.getShader() != sharedBackdropShader) {
                backdropPaint.setShader(sharedBackdropShader);
            }
            float zoom = ExpressiveGlass.isHomeLiquidOpticsEnabled() ? 1.0f : ExpressiveGlass.REFRACTION_ZOOM;
            shaderMatrix.reset();
            shaderMatrix.setScale(root.getWidth() / (float) blurred.getWidth(),
                    root.getHeight() / (float) blurred.getHeight());
            ExpressiveGlass.applyHomeWallpaperMotionToMatrix(shaderMatrix, root.getWidth(), root.getHeight());
            shaderMatrix.postTranslate(-rootPos[0], -rootPos[1]);
            if (zoom != 1.0f) {
                shaderMatrix.postScale(zoom, zoom, rect.centerX(), rect.centerY());
            }
            sharedBackdropShader.setLocalMatrix(shaderMatrix);
            int curStyle = ExpressiveGlass.glassStyle();
            if (curStyle != lastBackdropFilterStyle || glassOp != lastBackdropFilterOpacity) {
                lastBackdropFilterStyle = curStyle;
                lastBackdropFilterOpacity = glassOp;
                cachedBackdropFilter = ExpressiveGlass.createBackdropFilter(curStyle, glassOp);
            }
            backdropPaint.setColorFilter(ExpressiveGlass.isHomeLiquidOpticsEnabled() ? cachedBackdropFilter : null);
            // Full opaque replacement of underlying sharp wallpaper behind frosted glass (opacity slider controls fill tint).
            backdropPaint.setAlpha(255);
            c.drawRoundRect(rect, r, r, backdropPaint);

            // Matched STYLE_CLEAR crystal pass (1:1 with PanelDrawable & DockDecoration): blends proportional
            // crisp wallpaper into the frosted interior so STYLE_CLEAR stays translucent with zero bezel-to-interior seam.
            int sharpCrystalAlpha = ExpressiveGlass.isHomeLiquidOpticsEnabled()
                    ? ExpressiveGlass.panelInteriorSharpAlpha(curStyle, glassOp, false) : 0;
            if (sharpCrystalAlpha > 0) {
                ExpressiveGlass.RefractionBackdrop bg = ExpressiveGlass.homeWallpaperRefraction();
                if (bg != null && !bg.sharp.isRecycled() && bg.sharp.getWidth() > 0 && bg.sharp.getHeight() > 0) {
                    if (bg.sharp != sharedSharpBmp || sharedSharpShader == null) {
                        sharedSharpBmp = bg.sharp;
                        sharedSharpShader = new BitmapShader(bg.sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            sharedSharpShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                    }
                    crystalSharpPaint.setDither(true);
                    if (crystalSharpPaint.getShader() != sharedSharpShader) {
                        crystalSharpPaint.setShader(sharedSharpShader);
                    }
                    shaderMatrix.reset();
                    shaderMatrix.setScale(root.getWidth() / (float) bg.sharp.getWidth(),
                            root.getHeight() / (float) bg.sharp.getHeight());
                    ExpressiveGlass.applyHomeWallpaperMotionToMatrix(shaderMatrix, root.getWidth(), root.getHeight());
                    shaderMatrix.postTranslate(-rootPos[0], -rootPos[1]);
                    sharedSharpShader.setLocalMatrix(shaderMatrix);
                    crystalSharpPaint.setColorFilter(cachedBackdropFilter);
                    crystalSharpPaint.setAlpha(sharpCrystalAlpha);
                    c.drawRoundRect(rect, r, r, crystalSharpPaint);
                }
            }
        }

        if (activated) {
            int actFill = ExpressiveGlass.isLightGlass() ? 0x6E2563EB : 0x5C6EC1FF;
            int actRim = ExpressiveGlass.isLightGlass() ? 0xFF1D4ED8 : 0xFF6EC1FF;
            activatedFill.setColor(actFill);
            activatedRim.setColor(actRim);
            cachedTintTopArgb = actFill;
            cachedTintBotArgb = actFill;
            c.drawRoundRect(rect, r, r, activatedFill);
            drawLiquidRim(c, r, actRim & 0x00FFFFFF);
            c.drawRoundRect(rect, r, r, activatedRim);
            return;
        }

        int w = b.width();
        int h = b.height();
        int seed = ExpressiveGlass.dynamicSeedRgb();
        int style = ExpressiveGlass.glassStyle();
        if (w != shaderWidth || h != shaderHeight || seed != shaderSeed || style != shaderStyle
                || glassOp != shaderOpacity || frostedFill != shaderFrostedFill) {
            if (accentColor != 0) {
                float opScale = Math.max(0.0f, Math.min(1.0f, glassOp / 100f));
                if (!frostedFill) opScale *= 0.65f;
                if (style == ExpressiveGlass.STYLE_FROST) {
                    int deep = ExpressiveGlass.refineLightFocusAccent(accentColor);
                    int c0 = (Math.round(0xD8 * opScale) << 24) | 0xF5F8FD;
                    int c1 = (Math.round(0xDC * opScale) << 24) | 0xE8EEF8;
                    int c2 = (Math.round(0xE2 * opScale) << 24) | 0xDCE4F2;
                    cachedTintTopArgb = c0;
                    cachedTintBotArgb = c2;
                    fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                            new int[]{c0, c1, c2},
                            new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                    rim.setShader(null);
                    rim.setColor(0xFF000000 | deep);
                    focusedFill.setColor((0x2C << 24) | deep);
                } else if (style == ExpressiveGlass.STYLE_OBSIDIAN) {
                    int c0 = (Math.round(0xC8 * opScale) << 24) | 0x090B10;
                    int c1 = (Math.round(0xD4 * opScale) << 24) | 0x030406;
                    int c2 = (Math.round(0xDE * opScale) << 24) | 0x000002;
                    cachedTintTopArgb = c0;
                    cachedTintBotArgb = c2;
                    fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                            new int[]{c0, c1, c2},
                            new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
                    rim.setShader(null);
                    rim.setColor(accentColor);
                    focusedFill.setColor((0x2C << 24) | (accentColor & 0xFFFFFF));
                } else {
                    int c0 = (Math.round(0x86 * opScale) << 24) | 0x141A24;
                    int c1 = (Math.round(0x7A * opScale) << 24) | 0x0B1018;
                    int c2 = (Math.round(0x66 * opScale) << 24) | 0x080C14;
                    cachedTintTopArgb = c0;
                    cachedTintBotArgb = c2;
                    fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                            new int[]{c0, c1, c2},
                            new float[]{0f, 0.30f, 1f}, Shader.TileMode.CLAMP));
                    rim.setShader(null);
                    rim.setColor(accentColor);
                    focusedFill.setColor((0x2C << 24) | (accentColor & 0xFFFFFF));
                }
            } else {
                int[] glassCols = frostedFill
                        ? ExpressiveGlass.dockGlassColors(style, seed, glassOp)
                        : ExpressiveGlass.solidOrClearSurfaceColors(style, seed, glassOp);
                int bounce = ExpressiveGlass.tonalRimTint(seed);
                int caustic = style == ExpressiveGlass.STYLE_OBSIDIAN ? 0x0C
                        : (style == ExpressiveGlass.STYLE_FROST ? 0x28
                        : (style == ExpressiveGlass.STYLE_LIQUID_CLEAR ? 0x20 : 0x18));
                int scaledCaustic = glassOp <= 0 ? 0 : Math.max(2, Math.round(caustic * (glassOp / 100f)));
                int topWithCaustic = scaledCaustic > 0 ? blendOverWhite(glassCols[0], scaledCaustic) : glassCols[0];
                cachedTintTopArgb = topWithCaustic;
                cachedTintBotArgb = glassCols[2];
                int stop24 = lerpArgb(glassCols[0], glassCols[1], 0.24f / 0.48f);
                fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        new int[]{topWithCaustic, stop24, glassCols[1], glassCols[2]},
                        new float[]{0f, 0.24f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                if (style == ExpressiveGlass.STYLE_FROST) {
                    outerContrast.setColor(0x280F172A);
                    focusedFill.setColor(0x220F172A);
                    rim.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                            new int[]{0xE6FFFFFF, 0x52FFFFFF, 0x220F172A, 0x380F172A},
                            new float[]{0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP));
                } else {
                    outerContrast.setColor(0x32000000);
                    focusedFill.setColor(0x1EFFFFFF);
                    int topSpec = style == ExpressiveGlass.STYLE_OBSIDIAN ? 0x62FFFFFF
                            : (style == ExpressiveGlass.STYLE_LIQUID_CLEAR ? 0x8AFFFFFF : 0x78FFFFFF);
                    rim.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                            new int[]{topSpec, 0x24FFFFFF, 0x1AFFFFFF, (0x46 << 24) | bounce},
                            new float[]{0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP));
                }
            }
            fill.setAlpha(liquidAlpha);
            fill.setDither(true);
            rim.setAlpha(liquidAlpha);
            rim.setDither(true);
            shaderWidth = w;
            shaderHeight = h;
            shaderSeed = seed;
            shaderStyle = style;
            shaderOpacity = glassOp;
            shaderFrostedFill = frostedFill;
        }

        c.drawRoundRect(rect, r, r, fill);

        // Layer 2: Real-time Liquid Glass curved rim refraction + chromatic dispersion + Fresnel specular!
        int rimTintRgb = accentColor != 0 ? (accentColor & 0x00FFFFFF) : ExpressiveGlass.tonalRimTint(seed);
        boolean liquidDrawn = drawLiquidRim(c, r, rimTintRgb);

        // Layer 3 (matching DockDecoration's DockTintOverlayView): composite heroArt + ambient glow ABOVE
        // fill and AGSL bezel so top pills tint in full harmony with the Dock when focus glides across apps.
        if (located) {
            drawHeroAndAmbientWash(c, r);
        }

        if (focused) {
            c.drawRoundRect(rect, r, r, focusedFill);
        }

        if (!focused) {
            if (accentColor != 0) {
                float half = rim.getStrokeWidth() * 0.5f;
                strokeRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half);
                c.drawRoundRect(strokeRect, Math.max(0f, r - half), Math.max(0f, r - half), rim);
            } else if (!liquidDrawn) {
                c.drawRoundRect(rect, r, r, outerContrast);
                c.drawRoundRect(rect, r, r, rim);
            }
        }
    }

    private void drawHeroAndAmbientWash(Canvas c, float r) {
        float zoom = ExpressiveGlass.REFRACTION_ZOOM;
        float alphaScale = liquidAlpha / 255f;
        if (heroArt != null && heroArt.getVisibility() == View.VISIBLE && heroArt.getAlpha() > 0f
                && heroArt.getDrawable() instanceof BitmapDrawable) {
            Bitmap heroBmp = ((BitmapDrawable) heroArt.getDrawable()).getBitmap();
            if (heroBmp != null && !heroBmp.isRecycled() && heroBmp.getWidth() > 0 && heroBmp.getHeight() > 0) {
                if (heroBmp != sharedHeroBmp || sharedHeroShader == null) {
                    sharedHeroBmp = heroBmp;
                    sharedHeroShader = new BitmapShader(heroBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        sharedHeroShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    }
                }
                heroPaint.setDither(true);
                if (heroPaint.getShader() != sharedHeroShader) {
                    heroPaint.setShader(sharedHeroShader);
                }
                shaderMatrix.reset();
                shaderMatrix.setScale(root.getWidth() / (float) heroBmp.getWidth(),
                        root.getHeight() / (float) heroBmp.getHeight());
                shaderMatrix.postTranslate(-rootPos[0], -rootPos[1]);
                shaderMatrix.postScale(zoom, zoom, rect.centerX(), rect.centerY());
                sharedHeroShader.setLocalMatrix(shaderMatrix);
                int heroA = Math.round(Math.min(180, Math.round(heroArt.getAlpha() * 210)) * alphaScale);
                if (heroA > 0) {
                    heroPaint.setAlpha(heroA);
                    c.drawRoundRect(rect, r, r, heroPaint);
                }
            }
        }
        if (ambientColorSupplier != null) {
            int ambientArgb = ambientColorSupplier.getAsInt();
            if (ambientArgb != 0) {
                int rgb = ambientArgb & 0x00FFFFFF;
                float lightScale = ExpressiveGlass.isLightGlass() ? 0.55f : 0.90f;
                // Sample the real spatial ambient glow BitmapDrawable (exact radial/horizon falloff at this pill's
                // exact screen coordinates!) so pills match the real glow intensity behind them instead of cutting
                // dull gray holes out of the sky.
                if (ambientView != null && ambientView.getVisibility() == View.VISIBLE && ambientView.getAlpha() > 0f
                        && ambientView.getBackground() instanceof BitmapDrawable) {
                    Bitmap ambBmp = ((BitmapDrawable) ambientView.getBackground()).getBitmap();
                    if (ambBmp != null && !ambBmp.isRecycled() && ambBmp.getWidth() > 0 && ambBmp.getHeight() > 0) {
                        if (ambBmp != sharedAmbientBmp || sharedAmbientShader == null) {
                            sharedAmbientBmp = ambBmp;
                            sharedAmbientShader = new BitmapShader(ambBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                sharedAmbientShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                            }
                        }
                        if (cachedAmbientFilter == null || cachedAmbientFilterRgb != rgb) {
                            cachedAmbientFilterRgb = rgb;
                            cachedAmbientFilter = new PorterDuffColorFilter(0xFF000000 | rgb, PorterDuff.Mode.SRC_IN);
                        }
                        ambientPaint.setDither(true);
                        if (ambientPaint.getShader() != sharedAmbientShader) {
                            ambientPaint.setShader(sharedAmbientShader);
                        }
                        ambientPaint.setColorFilter(cachedAmbientFilter);
                        shaderMatrix.reset();
                        shaderMatrix.setScale(root.getWidth() / (float) ambBmp.getWidth(),
                                root.getHeight() / (float) ambBmp.getHeight());
                        shaderMatrix.postTranslate(-rootPos[0], -rootPos[1]);
                        shaderMatrix.postScale(zoom, zoom, rect.centerX(), rect.centerY());
                        sharedAmbientShader.setLocalMatrix(shaderMatrix);
                        int ambA = Math.min(255, Math.round(ambientView.getAlpha() * 255f * lightScale * alphaScale));
                        if (ambA > 0) {
                            ambientPaint.setAlpha(ambA);
                            c.drawRoundRect(rect, r, r, ambientPaint);
                        }
                        return;
                    }
                }
                ambientPaint.setShader(null);
                ambientPaint.setColorFilter(null);
                int baseA = (ambientArgb >>> 24) & 0xFF;
                int scaledA = Math.round(baseA * alphaScale);
                if (scaledA > 0) {
                    ambientPaint.setColor((scaledA << 24) | rgb);
                    c.drawRoundRect(rect, r, r, ambientPaint);
                }
            }
        }
    }

    /** Draws Layer 2: curved-bezel Liquid Glass edge refraction strictly on the circular/pill outer lip. */
    private boolean drawLiquidRim(Canvas c, float radius, int rimTintRgb) {
        return drawLiquidPass(c, radius, rimTintRgb, false);
    }

    private boolean drawLiquidPass(Canvas c, float radius, int rimTintRgb, boolean interiorFill) {
        if (!ExpressiveGlass.isHomeLiquidOpticsEnabled()
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || liquidFailed) {
            return false;
        }
        if (!host.isAttachedToWindow()) return false;
        ExpressiveGlass.RefractionBackdrop bg = ExpressiveGlass.homeWallpaperRefraction();
        if (bg == null) return false;
        if (liquidShader == null) {
            liquidShader = ExpressiveGlass.acquireLiquidShader();
            boundBackdropKey = -1L;
            if (liquidShader == null) {
                liquidFailed = true;
                return false;
            }
        }
        View rootView = host.getRootView();
        rootView.getLocationOnScreen(scrLoc);
        rootMatrix.reset();
        rootView.transformMatrixToGlobal(rootMatrix);
        rootMatrix.getValues(rootVals);
        tempMatrix.reset();
        host.transformMatrixToGlobal(tempMatrix);
        tempMatrix.getValues(matrixVals);
        float originX = (matrixVals[Matrix.MTRANS_X] - rootVals[Matrix.MTRANS_X]) + scrLoc[0];
        float originY = (matrixVals[Matrix.MTRANS_Y] - rootVals[Matrix.MTRANS_Y]) + scrLoc[1];
        float scaleX = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_X]));
        float scaleY = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_Y]));

        float w = rect.width();
        float h = rect.height();
        boolean optical = ExpressiveGlass.isHomeLiquidOpticsEnabled();
        boolean crystal = ExpressiveGlass.isLiquidClear();
        boolean frostedFill = ExpressiveGlass.isGlassFrostedFillEnabled();
        float bezel = Math.min((optical ? 16.5f : 12f) * density, Math.min(w, h) * 0.38f);
        float refract = Math.min((optical ? 31f : 22f) * density, bezel * 2.0f);

        if (rimTintRgb != lastRimRgb) {
            cachedRimR = ((rimTintRgb >> 16) & 0xFF) / 255f;
            cachedRimG = ((rimTintRgb >> 8) & 0xFF) / 255f;
            cachedRimB = (rimTintRgb & 0xFF) / 255f;
            lastRimRgb = rimTintRgb;
        }
        long bgKey = bg.shaderStateKey();
        if (boundBackdropKey != bgKey) {
            liquidShader.setInputShader("uSharp", bg.sharpShader);
            liquidShader.setInputShader("uBlur", bg.blurShader);
            boundBackdropKey = bgKey;
        }
        liquidShader.setFloatUniform("uPanelSize", w, h);
        liquidShader.setFloatUniform("uScreenOrigin", originX, originY);
        liquidShader.setFloatUniform("uScreenScale", scaleX, scaleY);
        liquidShader.setFloatUniform("uRadius", radius);
        liquidShader.setFloatUniform("uBezel", bezel);
        liquidShader.setFloatUniform("uRefract", refract);
        liquidShader.setFloatUniform("uChromatic", (optical ? 3.6f : 2.0f) * density);
        int curStyle = ExpressiveGlass.glassStyle();
        int curOp = ExpressiveGlass.glassOpacity();
        int sharpCrystalAlpha = (frostedFill && optical && !crystal)
                ? ExpressiveGlass.panelInteriorSharpAlpha(curStyle, curOp, false) : 0;
        float frostedInterior = !frostedFill ? 0.0f
                : (crystal ? -1.0f : (sharpCrystalAlpha > 0 ? (1.0f - sharpCrystalAlpha / 255f) : 1.0f));
        liquidShader.setFloatUniform("uEdgeClarity",
                interiorFill ? 0.0f : (optical ? (crystal ? 0.84f : 0.90f) : 0.16f));
        liquidShader.setFloatUniform("uInteriorFill", interiorFill ? 2.0f : 0.0f);
        liquidShader.setFloatUniform("uLiquidMode", optical ? 1.0f : 0.0f);
        liquidShader.setFloatUniform("uCrystalSurface", crystal ? 1.0f : 0.0f);
        liquidShader.setFloatUniform("uSurfaceLight", ExpressiveGlass.isLightGlass() ? 1.0f : 0.0f);
        liquidShader.setFloatUniform("uInteriorDim",
                ExpressiveGlass.interiorDimForStyle(curStyle, curOp));
        liquidShader.setFloatUniform("uRimTint", cachedRimR, cachedRimG, cachedRimB);
        liquidShader.setFloatUniform("uTintTop",
                ((cachedTintTopArgb >> 16) & 0xFF) / 255f,
                ((cachedTintTopArgb >> 8) & 0xFF) / 255f,
                (cachedTintTopArgb & 0xFF) / 255f,
                ((cachedTintTopArgb >>> 24) & 0xFF) / 255f);
        liquidShader.setFloatUniform("uTintBot",
                ((cachedTintBotArgb >> 16) & 0xFF) / 255f,
                ((cachedTintBotArgb >> 8) & 0xFF) / 255f,
                (cachedTintBotArgb & 0xFF) / 255f,
                ((cachedTintBotArgb >>> 24) & 0xFF) / 255f);
        liquidShader.setFloatUniform("uFrostedInterior", frostedInterior);
        liquidShader.setFloatUniform("uWobble", 0.0f);
        liquidShader.setFloatUniform("uPhase", 0.0f);

        liquidPaint.setShader(null);
        liquidPaint.setShader(liquidShader);
        liquidPaint.setAlpha(liquidAlpha);
        if (interiorFill) {
            c.drawRect(rect, liquidPaint);
        } else {
            ExpressiveGlass.drawBezelRing(c, rect.left, rect.top, rect.right, rect.bottom, radius, bezel, liquidPaint);
        }
        return true;
    }

    private static int blendOverWhite(int dstArgb, int whiteAlpha) {
        float sa = whiteAlpha / 255f;
        float da = ((dstArgb >>> 24) & 0xFF) / 255f;
        float oa = sa + da * (1f - sa);
        if (oa <= 0.001f) return 0;
        float inv = 1f / oa;
        int r = Math.min(255, Math.round((255f * sa + ((dstArgb >> 16) & 0xFF) * da * (1f - sa)) * inv));
        int g = Math.min(255, Math.round((255f * sa + ((dstArgb >> 8) & 0xFF) * da * (1f - sa)) * inv));
        int b = Math.min(255, Math.round((255f * sa + (dstArgb & 0xFF) * da * (1f - sa)) * inv));
        return (Math.min(255, Math.round(oa * 255f)) << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lerpArgb(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * t) << 24)
                | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8)
                | (Math.round(ab + (bb - ab) * t));
    }

    @Override
    public void setAlpha(int alpha) {
        liquidAlpha = alpha;
        backdropPaint.setAlpha(alpha);
        fill.setAlpha(alpha);
        outerContrast.setAlpha(alpha);
        rim.setAlpha(alpha);
        shadow.setAlpha(alpha);
        ambientPaint.setAlpha(alpha);
        focusedFill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
