package io.github.luyzfernando08.sleeptimer;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.VectorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SharedMemory;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Self-contained Apple tvOS / Android 17 Expressive frosted-glass UI kit and living wobbly
 * Fresnel focus ring shared across all CleanYourTV modular add-ons (zero external dependencies).
 */
final class GlassKit {

    static final float RADIUS_CAPSULE = -1f;
    static final float RADIUS_AUTO = -2f;
    static final float INSET_DP = 24f;
    private static final float KAPPA = 0.55228475f;
    private static final int DEFAULT_SEED_RGB = 0x223050;

    private static final Interpolator EASE_OUT_EXPO = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final Interpolator SPRING_POP = new PathInterpolator(0.20f, 1.12f, 0.34f, 1f);
    private static final Interpolator EASE_IN_EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);
    private static final Interpolator TACTILE_FOCUS = new OvershootInterpolator(1.05f);
    private static final Interpolator SMOOTH_DECEL = new DecelerateInterpolator(1.6f);

    static final String EXTRA_BACKDROP_JPEG = "com.gathin.tvhome.BACKDROP_JPEG";
    static final String EXTRA_OVER_HOME = "com.gathin.tvhome.OVER_HOME";
    static final String EXTRA_OVER_SHARP_BACKDROP = "com.gathin.tvhome.OVER_SHARP_BACKDROP";
    static final String EXTRA_NESTED_MENU_BLUR = "com.gathin.tvhome.NESTED_MENU_BLUR";
    static final String EXTRA_LIQUID_OPTICS = "com.gathin.tvhome.LIQUID_OPTICS";
    static final String EXTRA_LOCALE = "com.gathin.tvhome.LOCALE";
    static final String EXTRA_GLASS_STYLE = "com.gathin.tvhome.GLASS_STYLE";
    static final String EXTRA_WALLPAPER_SEED = "com.gathin.tvhome.WALLPAPER_SEED";
    static final String EXTRA_INHERIT_BACKDROP = "com.gathin.tvhome.INHERIT_BACKDROP";
    static final String EXTRA_LIVE_MOTION_REFRACTION = "com.gathin.tvhome.LIVE_MOTION_REFRACTION";
    static final String EXTRA_GLASS_OPACITY = "com.gathin.tvhome.GLASS_OPACITY";
    static final String EXTRA_GLASS_FROSTED_FILL = "com.gathin.tvhome.GLASS_FROSTED_FILL";
    static final String EXTRA_SHARP_CORNERS = "com.gathin.tvhome.SHARP_CORNERS";
    static final String EXTRA_ANIMATIONS = "com.gathin.tvhome.ANIMATIONS";
    static final String EXTRA_WINDOW_ANIM = "com.gathin.tvhome.WINDOW_ANIM";
    static final String EXTRA_FONT = "com.gathin.tvhome.FONT";

    static final int WINDOW_ANIM_LIQUID_RISE = 0;
    static final int WINDOW_ANIM_DEPTH_ZOOM = 1;
    static final int WINDOW_ANIM_SIDE_SLIDE = 2;
    static final int WINDOW_ANIM_ELASTIC_POP = 3;
    static final int WINDOW_ANIM_SOFT_FADE = 4;
    static final int WINDOW_ANIM_INSTANT_FADE = 5;
    static final String EXTRA_LIVE_SHM_BUNDLE = "com.gathin.tvhome.LIVE_SHM_BUNDLE";
    static final String EXTRA_LIVE_SHM_BINDER = "com.gathin.tvhome.LIVE_SHM_BINDER";
    static final String EXTRA_LIVE_SHM_SESSION = "com.gathin.tvhome.LIVE_SHM_SESSION";
    static final String EXTRA_WP_MOTION_ACTIVE = "com.gathin.tvhome.WP_MOTION_ACTIVE";
    static final String EXTRA_WP_MOTION_START_MS = "com.gathin.tvhome.WP_MOTION_START_MS";
    static final String EXTRA_WP_MOTION_SEED = "com.gathin.tvhome.WP_MOTION_SEED";
    static final String EXTRA_WP_MOTION_HZ = "com.gathin.tvhome.WP_MOTION_HZ";
    static final String EXTRA_REFRACT_MODAL_HZ = "com.gathin.tvhome.REFRACT_MODAL_HZ";
    private static final String SHM_INTERFACE_TOKEN = "com.gathin.tvhome.ILiveBackdropShm";
    private static final int SHM_TX_GET_HANDLE = IBinder.FIRST_CALL_TRANSACTION + 17;
    static final String ACTION_ADDON_DISMISSING = "com.gathin.tvhome.ACTION_ADDON_DISMISSING";
    static final String ACTION_ADDON_RESUMED = "com.gathin.tvhome.ACTION_ADDON_RESUMED";
    static final String ACTION_ADDON_INTERACTION = "com.gathin.tvhome.ACTION_ADDON_INTERACTION";
    static final String ACTION_ADDON_BACKDROP_UPDATED = "com.gathin.tvhome.ACTION_ADDON_BACKDROP_UPDATED";

    /** Cross-process SharedMemory header layout matching Launcher's ExpressiveGlass/WallpaperPlayer verbatim. */
    private static final int SHM_MAGIC = 0x4D544C47; // "MTLG"
    private static final int SHM_VERSION = 1;
    private static final int SHM_HEADER_BYTES = 64;
    private static final int SHM_OFF_MAGIC = 0;
    private static final int SHM_OFF_VERSION = 4;
    private static final int SHM_OFF_WIDTH = 8;
    private static final int SHM_OFF_HEIGHT = 12;
    private static final int SHM_OFF_SLOT = 16;
    private static final int SHM_OFF_SEQ = 20;
    private static final int SHM_OFF_SESSION = 24;
    private static final int SHM_OFF_SEED = 28;
    private static final int SHM_OFF_SCREEN_W = 32;
    private static final int SHM_OFF_SCREEN_H = 36;
    private static final long SHM_POLL_MS = 16L;

    static final int STYLE_TONAL = 0;
    static final int STYLE_OBSIDIAN = 1;
    static final int STYLE_FROST = 2;
    static final int STYLE_CLEAR = 3;
    static final int STYLE_CHROMATIC = 4;
    static final int STYLE_LIQUID_CLEAR = 5;

    private static final String BACKDROP_AGSL =
            "uniform shader content;\n"
                    + "uniform float uSaturation;\n"
                    + "uniform float uLift;\n"
                    + "uniform float uDim;\n"
                    + "uniform float3 uTint;\n"
                    + "uniform float uTintMix;\n"
                    + "uniform float uGrain;\n"
                    + "half4 main(float2 coord) {\n"
                    + "    half4 c = content.eval(coord);\n"
                    + "    if (c.a <= 0.001) return half4(0.0);\n"
                    + "    float3 rgb = float3(c.rgb) / max(float(c.a), 0.001);\n"
                    + "    float lum = dot(rgb, float3(0.2126, 0.7152, 0.0722));\n"
                    + "    rgb = mix(float3(lum), rgb, uSaturation);\n"
                    + "    rgb = rgb * uDim + float3(uLift);\n"
                    + "    rgb = mix(rgb, uTint, uTintMix);\n"
                    + "    float n = fract(52.9829189 * fract(dot(coord, float2(0.06711056, 0.00583715)))) - 0.5;\n"
                    + "    rgb = clamp(rgb + n * uGrain, 0.0, 1.0);\n"
                    + "    return half4(half3(rgb * float(c.a)), c.a);\n"
                    + "}";

    private static final String LIQUID_GLASS_PANEL_AGSL =
            "uniform shader uSharp;\n"
                    + "uniform shader uBlur;\n"
                    + "uniform float2 uPanelSize;\n"
                    + "uniform float2 uScreenOrigin;\n"
                    + "uniform float2 uScreenScale;\n"
                    + "uniform float uRadius;\n"
                    + "uniform float uBezel;\n"
                    + "uniform float uRefract;\n"
                    + "uniform float uChromatic;\n"
                    + "uniform float uEdgeClarity;\n"
                    + "uniform float uInteriorFill;\n"
                    + "uniform float uLiquidMode;\n"
                    + "uniform float uCrystalSurface;\n"
                    + "uniform float uSurfaceLight;\n"
                    + "uniform float uInteriorDim;\n"
                    + "uniform float3 uRimTint;\n"
                    + "uniform float4 uTintTop;\n"
                    + "uniform float4 uTintBot;\n"
                    + "uniform float uFrostedInterior;\n"
                    + "uniform float uWobble;\n"
                    + "uniform float uPhase;\n"
                    + "half3 sampleCrystalSharp(float2 coord) {\n"
                    + "    half3 c = uSharp.eval(coord + float2( 0.90, -0.30)).rgb;\n"
                    + "    c += uSharp.eval(coord + float2( 0.30,  0.90)).rgb;\n"
                    + "    c += uSharp.eval(coord + float2(-0.90,  0.30)).rgb;\n"
                    + "    c += uSharp.eval(coord + float2(-0.30, -0.90)).rgb;\n"
                    + "    return c * half(0.25);\n"
                    + "}\n"
                    + "half3 applyVibrancyAndAdapt(half3 col, half vibBoost, half dither) {\n"
                    + "    half luma = dot(col, half3(0.2126, 0.7152, 0.0722));\n"
                    + "    half satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));\n"
                    + "    half satRoom = half(1.0) - smoothstep(half(0.18), half(0.82), satNow);\n"
                    + "    half hlProtect = half(1.0) - smoothstep(half(0.72), half(0.96), luma);\n"
                    + "    half vibAmt = half(1.0) + vibBoost * mix(half(0.28), half(1.0), satRoom * hlProtect);\n"
                    + "    half3 v = clamp(mix(half3(luma), col, vibAmt), half3(0.0), half3(1.0));\n"
                    + "    return clamp(v + half3(dither), half3(0.0), half3(1.0));\n"
                    + "}\n"
                    + "half4 main(float2 fragCoord) {\n"
                    + "    float2 halfSize = uPanelSize * 0.5;\n"
                    + "    float2 p = fragCoord - halfSize;\n"
                    + "    float r = min(uRadius, min(halfSize.x, halfSize.y));\n"
                    + "    float2 q = abs(p) - halfSize + float2(r);\n"
                    + "    float2 qPos = max(q, float2(0.0));\n"
                    + "    float d = length(qPos) + min(max(q.x, q.y), 0.0) - r;\n"
                    + "    float mask = 1.0 - smoothstep(-0.75, 0.75, d);\n"
                    + "    if (mask <= 0.001) return half4(0.0);\n"
                    + "    float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715)))) - 0.5;\n"
                    + "    half dither = half(ign * (1.6 / 255.0));\n"
                    + "    float2 screenPos = uScreenOrigin + fragCoord * uScreenScale;\n"
                    + "    if (uInteriorFill > 0.5) {\n"
                    + "        if (uCrystalSurface > 0.5 && uLiquidMode > 0.5) {\n"
                    + "            half3 crystal;\n"
                    + "            if (uInteriorFill > 1.5) {\n"
                    + "                crystal = sampleCrystalSharp(screenPos);\n"
                    + "            } else {\n"
                    + "                crystal = mix(uBlur.eval(screenPos).rgb, uSharp.eval(screenPos).rgb, half(0.10));\n"
                    + "            }\n"
                    + "            crystal = applyVibrancyAndAdapt(crystal * half(uInteriorDim), half(0.20), dither);\n"
                    + "            return half4(crystal * half(mask), half(mask));\n"
                    + "        }\n"
                    + "        half3 baseBlur = uBlur.eval(screenPos).rgb;\n"
                    + "        baseBlur = applyVibrancyAndAdapt(baseBlur * half(uInteriorDim), half(0.24), dither);\n"
                    + "        if (uSurfaceLight > 0.5) {\n"
                    + "            baseBlur = mix(baseBlur, half3(0.95, 0.97, 1.0), half(0.46));\n"
                    + "        }\n"
                    + "        return half4(baseBlur * half(mask), half(mask));\n"
                    + "    }\n"
                    + "    float distIn = max(0.0, -d);\n"
                    + "    if (distIn >= uBezel) return half4(0.0);\n"
                    + "    float2 grad = (q.x > 0.0 || q.y > 0.0)\n"
                    + "            ? normalize(qPos + float2(1e-5))\n"
                    + "            : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));\n"
                    + "    float2 n = grad * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);\n"
                    + "    float t = clamp(distIn / max(1.0, uBezel), 0.0, 1.0);\n"
                    + "    float tLens = clamp(t / 0.78, 0.0, 1.0);\n"
                    + "    float u = 1.0 - tLens;\n"
                    + "    float grav = (pow(1.0 + 4.0 * tLens, -2.0) - 0.04) / 0.96;\n"
                    + "    float circleProf = 1.0 - sqrt(max(0.0, 1.0 - u * u));\n"
                    + "    float lensCurve = mix(grav, circleProf, 0.44) * (1.0 - smoothstep(0.68, 1.0, tLens));\n"
                    + "    float2 ripple = float2(0.0);\n"
                    + "    if (uWobble > 0.001) {\n"
                    + "        ripple = float2(sin(fragCoord.y * 0.045 + uPhase), cos(fragCoord.x * 0.032 + uPhase * 1.3))\n"
                    + "                * (uWobble * 6.5 * (0.35 + 0.65 * lensCurve));\n"
                    + "    }\n"
                    + "    float disp = lensCurve * uRefract;\n"
                    + "    float dEdgeX = max(0.0, halfSize.x - abs(p.x));\n"
                    + "    float dEdgeY = max(0.0, halfSize.y - abs(p.y));\n"
                    + "    float cornerSpan = max(r * 1.35, uBezel * 1.4);\n"
                    + "    float nearCorner = (1.0 - smoothstep(0.0, cornerSpan, dEdgeX)) * (1.0 - smoothstep(0.0, cornerSpan, dEdgeY));\n"
                    + "    float cornerPrism = 0.30 + 0.70 * nearCorner;\n"
                    + "    float ca = lensCurve * uChromatic * cornerPrism;\n"
                    + "    float2 baseUv = screenPos + ripple - n * disp;\n"
                    + "    float2 uvR = baseUv + n * ca;\n"
                    + "    float2 uvG = baseUv;\n"
                    + "    float2 uvB = baseUv - n * ca;\n"
                    + "    float lightDot = dot(n, float2(-0.4472, -0.8944));\n"
                    + "    float lobeF = pow(max(lightDot, 0.0), 3.6);\n"
                    + "    float lobeB = pow(max(-lightDot, 0.0), 3.8);\n"
                    + "    half3 specCol = mix(half3(1.0), half3(uRimTint), half(0.24));\n"
                    + "    float hair = clamp(1.0 - abs(distIn - 1.0) / 2.2, 0.0, 1.0);\n"
                    + "    float glowIn = clamp((distIn - 0.8) / 2.2, 0.0, 1.0) * pow(clamp(1.0 - distIn / max(4.0, uBezel * 0.44), 0.0, 1.0), 1.6);\n"
                    + "    float fy = clamp(fragCoord.y / max(1.0, uPanelSize.y), 0.0, 1.0);\n"
                    + "    float4 tint = mix(uTintTop, uTintBot, fy);\n"
                    + "    half tintA = half(clamp(tint.a, 0.0, 1.0));\n"
                    + "    float blurW = clamp(uFrostedInterior, 0.0, 1.0);\n"
                    + "    float replaceW = 1.0 - smoothstep(0.78, 1.0, t);\n"
                    + "    float prismW = clamp(pow(lensCurve, 0.65), 0.0, 1.0);\n"
                    + "    half3 refracted;\n"
                    + "    float caustic = 0.0;\n"
                    + "    if (uLiquidMode > 0.5) {\n"
                    + "        half3 lensSharp = half3(uSharp.eval(uvR).r, uSharp.eval(uvG).g, uSharp.eval(uvB).b);\n"
                    + "        half3 rawRefr = lensSharp;\n"
                    + "        if (blurW > 0.005) {\n"
                    + "            half3 deepBlur = half3(uBlur.eval(uvR).r, uBlur.eval(uvG).g, uBlur.eval(uvB).b);\n"
                    + "            float clarity = clamp(prismW * uEdgeClarity, 0.0, 0.94);\n"
                    + "            rawRefr = mix(deepBlur, lensSharp, half(max(clarity, 1.0 - blurW)));\n"
                    + "        }\n"
                    + "        if (uSurfaceLight > 0.5) {\n"
                    + "            float frostScale = clamp(uInteriorDim, 0.0, 1.0);\n"
                    + "            float liftAmt = blurW > 0.005 ? mix(0.46 * blurW, 0.30 * blurW, prismW) * frostScale : 0.0;\n"
                    + "            refracted = mix(rawRefr, half3(0.95, 0.97, 1.0), half(liftAmt));\n"
                    + "            refracted = applyVibrancyAndAdapt(refracted, half(0.28 * prismW), dither);\n"
                    + "        } else if (uFrostedInterior < -0.5) {\n"
                    + "            refracted = applyVibrancyAndAdapt(rawRefr * half(uInteriorDim), half(0.20 + 0.16 * prismW), dither);\n"
                    + "        } else {\n"
                    + "            float baseDim = blurW > 0.005\n"
                    + "                    ? mix((uCrystalSurface > 0.5 || uInteriorDim > 0.90) ? uInteriorDim : 1.0, uInteriorDim, blurW)\n"
                    + "                    : 1.0;\n"
                    + "            float dimNow = mix(baseDim, min(1.0, baseDim + (uInteriorDim < 0.65 ? 0.14 : 0.0)), prismW);\n"
                    + "            refracted = applyVibrancyAndAdapt(rawRefr * half(dimNow), half(0.32 * prismW), dither);\n"
                    + "        }\n"
                    + "        caustic = (1.0 - smoothstep(0.0, uBezel * 0.36, abs(distIn - uBezel * 0.30))) * (0.12 * lobeF + 0.06 * lobeB);\n"
                    + "    } else {\n"
                    + "        half3 deepBlur = half3(uBlur.eval(uvR).r, uBlur.eval(uvG).g, uBlur.eval(uvB).b);\n"
                    + "        half3 rawRefr = deepBlur;\n"
                    + "        if (uEdgeClarity > 0.01 && tLens < 0.99) {\n"
                    + "            half3 sharpEdge = uSharp.eval(uvG).rgb;\n"
                    + "            rawRefr = mix(deepBlur, sharpEdge, half(prismW * uEdgeClarity * 0.42));\n"
                    + "        }\n"
                    + "        if (uSurfaceLight > 0.5) {\n"
                    + "            float frostScale = clamp(uInteriorDim, 0.0, 1.0);\n"
                    + "            float liftAmt = blurW > 0.005 ? mix(0.46 * blurW, 0.34 * blurW, prismW) * frostScale : 0.0;\n"
                    + "            refracted = mix(rawRefr, half3(0.95, 0.97, 1.0), half(liftAmt));\n"
                    + "        } else {\n"
                    + "            float baseDim = blurW > 0.005 ? mix(1.0, uInteriorDim, blurW) : 1.0;\n"
                    + "            float dimNow = mix(baseDim, min(1.0, baseDim + (uInteriorDim < 0.65 ? 0.10 : 0.0)), prismW);\n"
                    + "            refracted = applyVibrancyAndAdapt(rawRefr * half(dimNow), half(0.22 * prismW), dither);\n"
                    + "        }\n"
                    + "    }\n"
                    + "    float thinFactor = uSurfaceLight > 0.5 ? 0.22 : (uInteriorDim < 0.65 ? 0.20 : 0.14);\n"
                    + "    half effTintA = tintA * half(1.0 - thinFactor * prismW);\n"
                    + "    half3 glassRgb = refracted * (half(1.0) - effTintA) + half3(tint.rgb) * effTintA;\n"
                    + "    float specAlpha = clamp(hair * (0.06 + 0.68 * (lobeF + lobeB)) + glowIn * (0.18 * lobeF + 0.06 * lobeB) + caustic, 0.0, 0.94);\n"
                    + "    half3 rimSpec = uSurfaceLight > 0.5 ? mix(specCol, half3(0.14, 0.20, 0.32), half(hair * 0.44)) : specCol;\n"
                    + "    half rimLum = dot(glassRgb, half3(0.2126, 0.7152, 0.0722));\n"
                    + "    half head = half(1.0) - smoothstep(half(0.80), half(1.0), rimLum);\n"
                    + "    float outerEdge = (1.0 - smoothstep(0.4, 1.6, distIn)) * (uSurfaceLight > 0.5 ? 0.28 : (0.20 + 0.40 * n.x * n.x));\n"
                    + "    glassRgb = clamp(glassRgb * half(1.0 - 0.12 * outerEdge), half3(0.0), half3(1.0));\n"
                    + "    half3 finalCol;\n"
                    + "    if (uCrystalSurface > 0.5) {\n"
                    + "        half3 screened = half3(1.0) - (half3(1.0) - glassRgb) * (half3(1.0) - rimSpec * half(specAlpha * 0.72) * head);\n"
                    + "        finalCol = mix(glassRgb, screened, half(clamp(specAlpha + 0.22 * hair, 0.0, 1.0)));\n"
                    + "    } else {\n"
                    + "        finalCol = clamp(rimSpec * half(specAlpha) + glassRgb * half(1.0 - specAlpha), half3(0.0), half3(1.0));\n"
                    + "    }\n"
                    + "    float outA = clamp(max(replaceW, specAlpha), 0.0, 1.0);\n"
                    + "    half3 premul = clamp(finalCol * half(outA), half3(0.0), half3(outA));\n"
                    + "    return half4(premul * half(mask), half(outA * mask));\n"
                    + "}";

    private static final class RefractionBackdrop {
        final Bitmap sharp;
        final Bitmap blur;
        final BitmapShader sharpShader;
        final BitmapShader blurShader;
        final int screenW;
        final int screenH;
        final int version;
        final boolean overHome;
        private final Matrix sharpLocalMatrix = new Matrix();
        private final Matrix blurLocalMatrix = new Matrix();
        volatile int transformGen;
        private float motionScale = 1f;
        private float motionTx;
        private float motionTy;

        RefractionBackdrop(Bitmap sharp, Bitmap blur, int screenW, int screenH, int version, boolean overHome) {
            this.sharp = sharp;
            this.blur = blur;
            sharp.prepareToDraw();
            blur.prepareToDraw();
            this.screenW = Math.max(1, screenW);
            this.screenH = Math.max(1, screenH);
            this.version = version;
            this.overHome = overHome;
            this.sharpShader = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this.sharpShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            this.sharpLocalMatrix.setScale(Math.max(1, screenW) / (float) Math.max(1, sharp.getWidth()),
                    Math.max(1, screenH) / (float) Math.max(1, sharp.getHeight()));
            this.sharpShader.setLocalMatrix(this.sharpLocalMatrix);

            this.blurShader = new BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this.blurShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            this.blurLocalMatrix.setScale(Math.max(1, screenW) / (float) Math.max(1, blur.getWidth()),
                    Math.max(1, screenH) / (float) Math.max(1, blur.getHeight()));
            this.blurShader.setLocalMatrix(this.blurLocalMatrix);
        }

        long shaderStateKey() {
            return (((long) version) << 32) | (transformGen & 0xFFFFFFFFL);
        }

        boolean setMotionTransform(float scale, float tx, float ty) {
            if (sharp.isRecycled() || blur.isRecycled()) return false;
            float cleanScale = scale > 0.5f ? scale : 1f;
            if (Math.abs(cleanScale - motionScale) < 1e-4f
                    && Math.abs(tx - motionTx) < 0.08f
                    && Math.abs(ty - motionTy) < 0.08f) {
                return false;
            }
            motionScale = cleanScale;
            motionTx = tx;
            motionTy = ty;

            sharpLocalMatrix.setScale(screenW / (float) Math.max(1, sharp.getWidth()),
                    screenH / (float) Math.max(1, sharp.getHeight()));
            if (cleanScale != 1f || tx != 0f || ty != 0f) {
                sharpLocalMatrix.postScale(cleanScale, cleanScale, screenW * 0.5f, screenH * 0.5f);
                sharpLocalMatrix.postTranslate(tx, ty);
            }
            sharpShader.setLocalMatrix(sharpLocalMatrix);

            blurLocalMatrix.setScale(screenW / (float) Math.max(1, blur.getWidth()),
                    screenH / (float) Math.max(1, blur.getHeight()));
            if (cleanScale != 1f || tx != 0f || ty != 0f) {
                blurLocalMatrix.postScale(cleanScale, cleanScale, screenW * 0.5f, screenH * 0.5f);
                blurLocalMatrix.postTranslate(tx, ty);
            }
            blurShader.setLocalMatrix(blurLocalMatrix);
            transformGen++;
            return true;
        }

        void applyMotionPost(Matrix dst, int targetScreenW, int targetScreenH) {
            if (motionScale == 1f && motionTx == 0f && motionTy == 0f) return;
            float kx = targetScreenW / (float) Math.max(1, screenW);
            float ky = targetScreenH / (float) Math.max(1, screenH);
            dst.postScale(motionScale, motionScale, targetScreenW * 0.5f, targetScreenH * 0.5f);
            dst.postTranslate(motionTx * kx, motionTy * ky);
        }

        void restoreBlurMatrix() {
            blurShader.setLocalMatrix(blurLocalMatrix);
        }
    }

    /** Zero-IPC deterministic Ken Burns wallpaper sync matching Launcher's WallpaperMotion clock 1:1. */
    private static final class WallpaperMotionSync {
        private static final float MIN_SCALE = 1.035f;
        private static final float MAX_SCALE = 1.115f;
        private static final float PAN_SAFETY_X = 0.80f;
        private static final float PAN_SAFETY_Y = 0.72f;
        private static final double ZOOM_PERIOD_MS = 34_000.0;
        private static final double PAN_X_PERIOD_MS = 46_000.0;
        private static final double PAN_Y_PERIOD_MS = 58_000.0;

        final long startUptimeMs;
        final double phaseSeed;
        final int targetHz;
        final long minIntervalMs;
        final WeakReference<Activity> actRef;
        final float[] scratch = new float[3];
        final Runnable tickRunnable = this::onScheduledTick;
        boolean running;
        long lastTickMs;
        boolean stopped;

        WallpaperMotionSync(Activity activity, long startUptimeMs, double phaseSeed, int hz) {
            this.actRef = new WeakReference<>(activity);
            this.startUptimeMs = startUptimeMs;
            this.phaseSeed = phaseSeed;
            int clampedHz = Math.max(1, Math.min(15, hz));
            this.targetHz = clampedHz;
            this.minIntervalMs = Math.max(66L, Math.round(1000.0 / clampedHz));
        }

        void computeNow(int w, int h, float[] out) {
            if (w <= 0 || h <= 0) {
                out[0] = 1f; out[1] = 0f; out[2] = 0f;
                return;
            }
            double t = Math.max(0L, SystemClock.uptimeMillis() - startUptimeMs);
            double zoomAngle = (2.0 * Math.PI * (t / ZOOM_PERIOD_MS)) + phaseSeed;
            double panXAngle = (2.0 * Math.PI * (t / PAN_X_PERIOD_MS)) + phaseSeed * 1.37 + 0.65;
            double panYAngle = (2.0 * Math.PI * (t / PAN_Y_PERIOD_MS)) + phaseSeed * 0.79 + 1.90;
            double zoomWave = 0.5 - 0.5 * Math.cos(zoomAngle);
            float scale = (float) (MIN_SCALE + (MAX_SCALE - MIN_SCALE) * zoomWave);
            float maxX = (w * (scale - 1f) * 0.5f) * PAN_SAFETY_X;
            float maxY = (h * (scale - 1f) * 0.5f) * PAN_SAFETY_Y;
            out[0] = scale;
            out[1] = (float) (Math.sin(panXAngle) * maxX);
            out[2] = (float) (Math.sin(panYAngle) * maxY);
        }

        void seedBackdrop(RefractionBackdrop bg) {
            if (stopped || bg == null) return;
            computeNow(bg.screenW, bg.screenH, scratch);
            bg.setMotionTransform(scratch[0], scratch[1], scratch[2]);
        }

        void start() {
            if (stopped || running) return;
            running = true;
            MAIN_HANDLER.removeCallbacks(tickRunnable);
            tick();
            if (running && !stopped) {
                MAIN_HANDLER.postDelayed(tickRunnable, minIntervalMs);
            }
        }

        void requestImmediateTick() {
            lastTickMs = 0L;
            tick();
        }

        private void onScheduledTick() {
            if (stopped || !running) return;
            tick();
            if (running && !stopped) {
                long delay = Math.max(minIntervalMs, 16L);
                long now = SystemClock.uptimeMillis();
                if (now < addonInteractionUntilMs) {
                    delay = Math.max(delay, Math.min(250L, addonInteractionUntilMs - now + 16L));
                }
                MAIN_HANDLER.postDelayed(tickRunnable, delay);
            }
        }

        private void tick() {
            if (stopped || activeLiveShm != null) return;
            if (isAddonMotionActive() || SystemClock.uptimeMillis() < addonInteractionUntilMs) return;
            Activity a = actRef.get();
            if (a == null || a.isFinishing() || a.isDestroyed()) {
                stop();
                return;
            }
            Window w = a.getWindow();
            View decor = w != null ? w.peekDecorView() : null;
            if (decor == null || !decor.isAttachedToWindow() || decor.getWindowVisibility() != View.VISIBLE) {
                return;
            }
            RefractionBackdrop bg = activeBackdrop;
            if (bg == null || bg.sharp.isRecycled() || bg.blur.isRecycled()) return;
            long now = SystemClock.uptimeMillis();
            if (lastTickMs != 0L && (now - lastTickMs) < minIntervalMs) return;
            lastTickMs = now;
            computeNow(bg.screenW, bg.screenH, scratch);
            if (bg.setMotionTransform(scratch[0], scratch[1], scratch[2])) {
                invalidateLiquidPanels(decor);
                for (Dialog dlg : new ArrayList<>(DIALOG_RINGS.keySet())) {
                    if (dlg != null && dlg.isShowing() && dlg.getWindow() != null) {
                        invalidateLiquidPanels(dlg.getWindow().peekDecorView());
                    }
                }
            }
        }

        void pause() {
            running = false;
            MAIN_HANDLER.removeCallbacks(tickRunnable);
        }

        void resume() {
            if (stopped) return;
            if (!running) start();
            else requestImmediateTick();
        }

        void stop() {
            stopped = true;
            pause();
        }
    }

    private static volatile WallpaperMotionSync activeMotionSync;

    private static void stopWallpaperMotionSync() {
        WallpaperMotionSync cur = activeMotionSync;
        activeMotionSync = null;
        if (cur != null) cur.stop();
    }

    private static void stopWallpaperMotionSyncForActivity(Activity activity) {
        WallpaperMotionSync cur = activeMotionSync;
        if (cur != null && (activity == null || cur.actRef.get() == activity)) {
            stopWallpaperMotionSync();
        }
    }

    private static void startWallpaperMotionSyncFromIntent(Activity activity, Intent intent, boolean overHome) {
        stopWallpaperMotionSync();
        if (!overHome || activity == null || intent == null || activeLiveShm != null) return;
        if (!intent.getBooleanExtra(EXTRA_WP_MOTION_ACTIVE, false)) return;
        long startMs = intent.getLongExtra(EXTRA_WP_MOTION_START_MS, SystemClock.uptimeMillis());
        double seed = intent.getDoubleExtra(EXTRA_WP_MOTION_SEED, 0.0);
        int hz = intent.getIntExtra(EXTRA_WP_MOTION_HZ, 24);
        final WallpaperMotionSync sync = new WallpaperMotionSync(activity, startMs, seed, hz);
        activeMotionSync = sync;
        RefractionBackdrop bg = activeBackdrop;
        if (bg != null) sync.seedBackdrop(bg);
        sync.start();
        Window win = activity.getWindow();
        View decor = win != null ? win.getDecorView() : null;
        if (decor != null) {
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { }
                @Override public void onViewDetachedFromWindow(View v) {
                    v.removeOnAttachStateChangeListener(this);
                    if (activeMotionSync == sync) activeMotionSync = null;
                    sync.stop();
                }
            });
        }
    }

    private static final class NestedLayer {
        final WeakReference<ViewGroup> source;
        final RefractionBackdrop backdrop;

        NestedLayer(ViewGroup source, RefractionBackdrop backdrop) {
            this.source = new WeakReference<>(source);
            this.backdrop = backdrop;
        }
    }

    private static final ArrayList<NestedLayer> NESTED_STACK = new ArrayList<>(4);
    private static volatile RefractionBackdrop activeBackdrop;
    private static volatile RefractionBackdrop nestedBackdrop;
    private static volatile WeakReference<ViewGroup> nestedSourcePanel;

    private static boolean isNestedBackdrop(RefractionBackdrop bg) {
        if (bg == null) return false;
        if (bg == nestedBackdrop) return true;
        synchronized (NESTED_STACK) {
            for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
                if (NESTED_STACK.get(i).backdrop == bg) return true;
            }
        }
        return false;
    }

    private static RefractionBackdrop findNestedBackdropFor(View host) {
        synchronized (NESTED_STACK) {
            for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
                NestedLayer layer = NESTED_STACK.get(i);
                ViewGroup src = layer.source.get();
                if (src == null || layer.backdrop.sharp.isRecycled() || layer.backdrop.blur.isRecycled()) {
                    NESTED_STACK.remove(i);
                    continue;
                }
                if (host == null || !isSameOrDescendant(host, src)) {
                    return layer.backdrop;
                }
            }
        }
        return null;
    }

    private static void syncTopNestedPointersLocked() {
        for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
            NestedLayer top = NESTED_STACK.get(i);
            if (top.source.get() == null || top.backdrop.sharp.isRecycled() || top.backdrop.blur.isRecycled()) {
                NESTED_STACK.remove(i);
                continue;
            }
            nestedBackdrop = top.backdrop;
            nestedSourcePanel = top.source;
            return;
        }
        nestedBackdrop = null;
        nestedSourcePanel = null;
    }
    /** True whenever a live/static refraction backdrop is ready so nested submenus stay crisp instead of smoked. */
    static boolean hasActiveBackdropForSubmenu() {
        if (findNestedBackdropFor(null) != null) return true;
        RefractionBackdrop bg = activeBackdrop;
        return bg != null && !bg.sharp.isRecycled() && !bg.blur.isRecycled();
    }

    private static volatile Bitmap activeSharpOnly;
    private static volatile int backdropVersionCounter = 1;
    private static volatile int activeGlassStyle = STYLE_LIQUID_CLEAR;
    private static volatile int glassOpacity = 70;
    private static volatile boolean glassFrostedFillEnabled = true;
    private static volatile int refractModalHz = 60;

    private static long shmPollIntervalMs() {
        int hz = refractModalHz;
        if (hz <= 0) return 250L;
        // Cross-process SharedMemory upload + RenderNode re-record stays <= 12 Hz (83 ms) so two
        // concurrent GL contexts (Launcher + Add-on) never stall Mali-G310 while FocusRing runs at 60 FPS.
        return Math.max(83L, Math.min(250L, Math.round(1000.0 / hz)));
    }
    private static volatile boolean sharpCornersEnabled = false;
    private static volatile boolean animationsEnabled = true;
    private static volatile int windowAnimStyle = WINDOW_ANIM_LIQUID_RISE;
    private static volatile boolean nestedMenuBlurEnabled = true;
    private static volatile boolean liquidOpticsEnabled = true;
    private static volatile boolean liveMotionRefractionEnabled = true;
    private static volatile String activeLocaleTag = "";
    private static volatile String activeFont = "";
    private static volatile int activeWallpaperSeed;
    private static final AtomicInteger SHM_FENCE = new AtomicInteger();
    private static volatile LiveShmReader activeLiveShm;
    private static int addonMotionDepth;
    private static long addonMotionDeadlineMs;
    private static volatile long addonInteractionUntilMs;
    private static volatile long lastInteractionBroadcastMs;
    private static volatile WeakReference<Context> activeAddonAppCtx;

    private static void noteAddonInteraction() {
        long now = SystemClock.uptimeMillis();
        addonInteractionUntilMs = now + 450L;
        if ((now - lastInteractionBroadcastMs) >= 200L) {
            WeakReference<Context> ref = activeAddonAppCtx;
            Context ctx = ref != null ? ref.get() : null;
            if (ctx != null) {
                lastInteractionBroadcastMs = now;
                try {
                    ctx.sendBroadcast(new Intent(ACTION_ADDON_INTERACTION).setPackage("com.gathin.tvhome"));
                } catch (RuntimeException ignored) {
                }
            }
        }
    }
    private static int backdropEffectCacheStyle = -1;
    private static volatile ExecutorService backdropExec;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ArrayDeque<RuntimeShader> LIQUID_SHADER_POOL = new ArrayDeque<>();
    private static final Map<Long, RenderEffect> BACKDROP_EFFECT_CACHE = new HashMap<>();
    private static final Object BLUR_SCRATCH_LOCK = new Object();
    private static int[] blurPxScratch;
    private static int[] blurTmpScratch;

    private static final WeakHashMap<View, Spec> SPECS = new WeakHashMap<>();
    private static final WeakHashMap<Dialog, FocusRing> DIALOG_RINGS = new WeakHashMap<>();
    private static final WeakHashMap<Dialog, Runnable> DIALOG_DISMISS_HOOKS = new WeakHashMap<>();
    private static final WeakHashMap<Dialog, Runnable> DIALOG_CLOSE_RUNNERS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> CLOSING_VIEWS = new WeakHashMap<>();
    private static final WeakHashMap<View, ValueAnimator> PANEL_ANIMS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> PRESERVE_IMAGE_VIEWS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> PRESERVE_TEXT_VIEWS = new WeakHashMap<>();
    private static final WeakHashMap<View, OrigViewTheme> ORIG_THEMES = new WeakHashMap<>();
    private static final Spec DEFAULT_SPEC = new Spec(1.0f, 0f, RADIUS_AUTO, 0);
    private static final Spec EDIT_TEXT_SPEC = new Spec(1.0f, 0f, 14f, 0);
    private static BitmapShader sharedNoiseShader;

    private static final class OrigViewTheme {
        ColorStateList textColors;
        ColorStateList hintColors;
        float shadowRadius;
        float shadowDx;
        float shadowDy;
        int shadowColor;
        boolean padCaptured;
        boolean shadowPadApplied;
        boolean shadowEffectApplied;
        int padL, padT, padR, padB;
        int appliedAddL, appliedAddT, appliedAddR, appliedAddB;
        int lpWidth, lpHeight;
        boolean marginRelative;
        int mStart, mTop, mEnd, mBottom;
        int mLeft, mRight;
        ColorStateList imageTint;
        boolean imageHadExplicitTint;
        boolean isDivider;
        boolean appliedLight;
        boolean appliedLiquidClear;
        int appliedStyle = -1;
    }

    static int glassStyle() {
        return activeGlassStyle;
    }

    static boolean isLightGlass() {
        return activeGlassStyle == STYLE_FROST;
    }

    static boolean isLightGlass(int style) {
        return style == STYLE_FROST;
    }

    static boolean isLiquidClear() {
        return activeGlassStyle == STYLE_LIQUID_CLEAR;
    }

    static boolean isSharpCornersEnabled() {
        return sharpCornersEnabled;
    }

    static float effectiveRadiusPx(float radiusPx) {
        return sharpCornersEnabled ? 0f : Math.max(0f, radiusPx);
    }

    static float effectiveRadiusDp(float radiusDp) {
        return sharpCornersEnabled ? 0f : Math.max(0f, radiusDp);
    }

    static boolean isAnimationsEnabled() {
        return animationsEnabled;
    }

    static float interiorDimForStyle(int style) {
        switch (style) {
            case STYLE_OBSIDIAN:
                return 0.42f;
            case STYLE_FROST:
                return 0.95f;
            case STYLE_LIQUID_CLEAR:
                return 0.98f;
            case STYLE_CLEAR:
                return 0.92f;
            case STYLE_CHROMATIC:
                return 0.84f;
            case STYLE_TONAL:
            default:
                return 0.80f;
        }
    }

    static float interiorDimForStyle(int style, int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        float k = clamped >= 30 ? 1.0f : (clamped / 30f);
        if (style == STYLE_FROST) {
            return k;
        }
        float base = interiorDimForStyle(style);
        return 1.0f - (1.0f - base) * k;
    }

    private static float backdropVeilDimForStyle(int style) {
        switch (style) {
            case STYLE_OBSIDIAN:
                return 0.66f;
            case STYLE_FROST:
                return 0.16f;
            case STYLE_LIQUID_CLEAR:
                return 0.92f;
            case STYLE_CLEAR:
                return 0.90f;
            case STYLE_CHROMATIC:
            case STYLE_TONAL:
            default:
                return 0.86f;
        }
    }

    private static ColorFilter createBackdropFilter(int style, int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        if (isLightGlass(style)) {
            float k = clamped >= 30 ? 1.0f : (clamped / 30f);
            if (k <= 0.005f) return null;
            int mul = Math.max(0, Math.min(255, Math.round(255f - (255f - 0x8A) * k)));
            int addR = Math.max(0, Math.min(255, Math.round(0x70 * k)));
            int addG = Math.max(0, Math.min(255, Math.round(0x72 * k)));
            int addB = Math.max(0, Math.min(255, Math.round(0x76 * k)));
            return new android.graphics.LightingColorFilter(
                    (mul << 16) | (mul << 8) | mul,
                    (addR << 16) | (addG << 8) | addB);
        }
        int m = Math.max(0, Math.min(255, Math.round(interiorDimForStyle(style, clamped) * 255f)));
        return m >= 254 ? null : new android.graphics.LightingColorFilter((m << 16) | (m << 8) | m, 0);
    }

    private static int effectivePanelSeed(int fallbackSeed) {
        int wp = activeWallpaperSeed & 0x00FFFFFF;
        int fb = fallbackSeed & 0x00FFFFFF;
        if (wp != 0 && activeGlassStyle == STYLE_CHROMATIC) return wp;
        if (fb != 0) return fb;
        return wp != 0 ? wp : DEFAULT_SEED_RGB;
    }

    private static int innerSeed() {
        int wp = activeWallpaperSeed & 0x00FFFFFF;
        return wp != 0 ? wp : DEFAULT_SEED_RGB;
    }

    private static final String THEME_CACHE_PREFS = "glasskit_theme_cache";
    private static final String BACKDROP_CACHE_FILE = "glasskit_last_backdrop.jpg";

    private static void restoreCachedTheme(Activity activity) {
        if (activity == null) return;
        try {
            android.content.SharedPreferences sp = activity.getApplicationContext()
                    .getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE);
            if (!sp.contains("glass_style")) return;
            int raw = sp.getInt("glass_style", STYLE_LIQUID_CLEAR);
            int clamped = (raw >= STYLE_TONAL && raw <= STYLE_LIQUID_CLEAR) ? raw : STYLE_LIQUID_CLEAR;
            if (activeGlassStyle != clamped) {
                activeGlassStyle = clamped;
                synchronized (BACKDROP_EFFECT_CACHE) {
                    BACKDROP_EFFECT_CACHE.clear();
                    backdropEffectCacheStyle = -1;
                }
            }
            int seed = sp.getInt("wallpaper_seed", 0) & 0x00FFFFFF;
            if (seed != 0) activeWallpaperSeed = seed;
            nestedMenuBlurEnabled = sp.getBoolean("nested_menu_blur", true);
            liquidOpticsEnabled = sp.getBoolean("liquid_optics", true);
            liveMotionRefractionEnabled = sp.getBoolean("live_motion_refraction", true);
            glassOpacity = Math.max(0, Math.min(100, sp.getInt("glass_opacity", 70)));
            glassFrostedFillEnabled = sp.getBoolean("glass_frosted_fill", true);
            sharpCornersEnabled = sp.getBoolean("sharp_corners", false);
            animationsEnabled = sp.getBoolean("animations", true);
            int wa = sp.getInt("window_anim", WINDOW_ANIM_LIQUID_RISE);
            windowAnimStyle = (wa >= WINDOW_ANIM_LIQUID_RISE && wa <= WINDOW_ANIM_INSTANT_FADE)
                    ? wa : WINDOW_ANIM_LIQUID_RISE;
            activeFont = sp.getString("font", "");
            activeLocaleTag = sp.getString("locale", "");
        } catch (RuntimeException ignored) {
        }
    }

    private static void saveCachedTheme(Activity activity) {
        if (activity == null) return;
        try {
            activity.getApplicationContext()
                    .getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putInt("glass_style", activeGlassStyle)
                    .putInt("wallpaper_seed", activeWallpaperSeed)
                    .putBoolean("nested_menu_blur", nestedMenuBlurEnabled)
                    .putBoolean("liquid_optics", liquidOpticsEnabled)
                    .putBoolean("live_motion_refraction", liveMotionRefractionEnabled)
                    .putInt("glass_opacity", glassOpacity)
                    .putBoolean("glass_frosted_fill", glassFrostedFillEnabled)
                    .putBoolean("sharp_corners", sharpCornersEnabled)
                    .putBoolean("animations", animationsEnabled)
                    .putInt("window_anim", windowAnimStyle)
                    .putString("font", activeFont != null ? activeFont : "")
                    .putString("locale", activeLocaleTag != null ? activeLocaleTag : "")
                    .apply();
        } catch (RuntimeException ignored) {
        }
    }

    private static void readGlassStyleFromIntent(Activity activity, Intent intent) {
        restoreCachedTheme(activity);
        if (intent == null) return;
        boolean anyStyleExtra = false;
        if (intent.hasExtra(EXTRA_GLASS_STYLE)) {
            anyStyleExtra = true;
            int raw = intent.getIntExtra(EXTRA_GLASS_STYLE, STYLE_TONAL);
            int clamped = (raw >= STYLE_TONAL && raw <= STYLE_LIQUID_CLEAR) ? raw : STYLE_TONAL;
            if (activeGlassStyle != clamped) {
                activeGlassStyle = clamped;
                synchronized (BACKDROP_EFFECT_CACHE) {
                    BACKDROP_EFFECT_CACHE.clear();
                    backdropEffectCacheStyle = -1;
                }
            }
        }
        if (intent.hasExtra(EXTRA_WALLPAPER_SEED)) {
            anyStyleExtra = true;
            int seed = intent.getIntExtra(EXTRA_WALLPAPER_SEED, 0) & 0x00FFFFFF;
            if (seed != 0) activeWallpaperSeed = seed;
        }
        if (intent.hasExtra(EXTRA_NESTED_MENU_BLUR)) {
            anyStyleExtra = true;
            nestedMenuBlurEnabled = intent.getBooleanExtra(EXTRA_NESTED_MENU_BLUR, true);
        }
        if (intent.hasExtra(EXTRA_LIQUID_OPTICS)) {
            anyStyleExtra = true;
            liquidOpticsEnabled = intent.getBooleanExtra(EXTRA_LIQUID_OPTICS, true);
        }
        if (intent.hasExtra(EXTRA_LIVE_MOTION_REFRACTION)) {
            anyStyleExtra = true;
            liveMotionRefractionEnabled = intent.getBooleanExtra(EXTRA_LIVE_MOTION_REFRACTION, true);
        }
        if (intent.hasExtra(EXTRA_REFRACT_MODAL_HZ)) {
            int hz = intent.getIntExtra(EXTRA_REFRACT_MODAL_HZ, 60);
            refractModalHz = Math.max(0, Math.min(60, hz));
        }
        if (intent.hasExtra(EXTRA_GLASS_OPACITY)) {
            anyStyleExtra = true;
            int rawOp = intent.getIntExtra(EXTRA_GLASS_OPACITY, 70);
            glassOpacity = Math.max(0, Math.min(100, rawOp));
        }
        if (intent.hasExtra(EXTRA_GLASS_FROSTED_FILL)) {
            anyStyleExtra = true;
            glassFrostedFillEnabled = intent.getBooleanExtra(EXTRA_GLASS_FROSTED_FILL, true);
        }
        if (intent.hasExtra(EXTRA_SHARP_CORNERS)) {
            anyStyleExtra = true;
            sharpCornersEnabled = intent.getBooleanExtra(EXTRA_SHARP_CORNERS, false);
        }
        if (intent.hasExtra(EXTRA_ANIMATIONS)) {
            anyStyleExtra = true;
            animationsEnabled = intent.getBooleanExtra(EXTRA_ANIMATIONS, true);
        }
        if (intent.hasExtra(EXTRA_WINDOW_ANIM)) {
            anyStyleExtra = true;
            int s = intent.getIntExtra(EXTRA_WINDOW_ANIM, WINDOW_ANIM_LIQUID_RISE);
            windowAnimStyle = (s >= WINDOW_ANIM_LIQUID_RISE && s <= WINDOW_ANIM_INSTANT_FADE)
                    ? s : WINDOW_ANIM_LIQUID_RISE;
        }
        if (intent.hasExtra(EXTRA_FONT)) {
            anyStyleExtra = true;
            String f = intent.getStringExtra(EXTRA_FONT);
            activeFont = f == null ? "" : f.trim();
        }
        if (intent.hasExtra(EXTRA_LOCALE)) {
            anyStyleExtra = true;
            String tag = intent.getStringExtra(EXTRA_LOCALE);
            activeLocaleTag = tag == null ? "" : tag.trim();
        }
        if (anyStyleExtra) {
            saveCachedTheme(activity);
        }
    }

    @SuppressWarnings("deprecation")
    private static void applyLocaleOverride(Activity activity, Intent intent) {
        if (activity == null) return;
        String tag = (intent != null && intent.hasExtra(EXTRA_LOCALE))
                ? intent.getStringExtra(EXTRA_LOCALE) : activeLocaleTag;
        if (tag == null || tag.trim().isEmpty()) return;
        try {
            java.util.Locale loc = java.util.Locale.forLanguageTag(tag.trim());
            if (loc == null || loc.getLanguage().isEmpty()) return;
            android.content.res.Resources res = activity.getResources();
            android.content.res.Configuration cfg = res.getConfiguration();
            if (!loc.equals(cfg.getLocales().get(0))) {
                java.util.Locale.setDefault(loc);
                android.content.res.Configuration next = new android.content.res.Configuration(cfg);
                next.setLocale(loc);
                res.updateConfiguration(next, res.getDisplayMetrics());
            }
        } catch (RuntimeException ignored) {
        }
    }

    private GlassKit() { }

    private static ExecutorService backdropExec() {
        ExecutorService e = backdropExec;
        if (e == null) {
            synchronized (GlassKit.class) {
                e = backdropExec;
                if (e == null) {
                    e = Executors.newSingleThreadExecutor(r -> new Thread(r, "glass-backdrop"));
                    backdropExec = e;
                }
            }
        }
        return e;
    }

    private static float displayRefreshRate(View view) {
        if (view != null) {
            Display d = view.getDisplay();
            if (d != null) {
                float hz = d.getRefreshRate();
                if (hz >= 20f && hz <= 480f) return hz;
            }
        }
        return 60f;
    }

    private static RuntimeShader acquireLiquidShader() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null;
        synchronized (LIQUID_SHADER_POOL) {
            RuntimeShader pooled = LIQUID_SHADER_POOL.pollFirst();
            if (pooled != null) return pooled;
        }
        try {
            return new RuntimeShader(LIQUID_GLASS_PANEL_AGSL);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static void recycleLiquidShader(RuntimeShader shader) {
        if (shader == null) return;
        synchronized (LIQUID_SHADER_POOL) {
            if (LIQUID_SHADER_POOL.size() < 4) LIQUID_SHADER_POOL.addLast(shader);
        }
    }

    private static void drawBezelRing(Canvas canvas, float left, float top, float right, float bottom,
                                      float radius, float bezel, Paint paint) {
        float w = right - left;
        float h = bottom - top;
        float holeInset = (float) Math.ceil(Math.max(bezel + 2f, (bezel + 2f) * 0.70711f + radius * 0.29289f));
        if (w <= 2f * holeInset + 4f || h <= 2f * holeInset + 4f) {
            canvas.drawRect(left, top, right, bottom, paint);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            int save = canvas.save();
            canvas.clipOutRect(left + holeInset, top + holeInset, right - holeInset, bottom - holeInset);
            canvas.drawRect(left, top, right, bottom, paint);
            canvas.restoreToCount(save);
            return;
        }
        boolean wasAa = paint.isAntiAlias();
        paint.setAntiAlias(false);
        float innerTop = top + holeInset;
        float innerBot = bottom - holeInset;
        canvas.drawRect(left, top, right, innerTop, paint);
        canvas.drawRect(left, innerBot, right, bottom, paint);
        canvas.drawRect(left, innerTop, left + holeInset, innerBot, paint);
        canvas.drawRect(right - holeInset, innerTop, right, innerBot, paint);
        paint.setAntiAlias(wasAa);
    }

    static void forwardBackdropExtras(Activity from, Intent to) {
        if (from == null || to == null) return;
        Intent src = from.getIntent();
        if (src != null) {
            if (src.hasExtra(EXTRA_OVER_HOME)) {
                to.putExtra(EXTRA_OVER_HOME, src.getBooleanExtra(EXTRA_OVER_HOME, false));
            }
            if (src.hasExtra(EXTRA_OVER_SHARP_BACKDROP)) {
                to.putExtra(EXTRA_OVER_SHARP_BACKDROP, src.getBooleanExtra(EXTRA_OVER_SHARP_BACKDROP, false));
            }
            byte[] jpeg = src.getByteArrayExtra(EXTRA_BACKDROP_JPEG);
            if (jpeg != null && jpeg.length > 0) {
                to.putExtra(EXTRA_BACKDROP_JPEG, jpeg);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && src.hasExtra(EXTRA_LIVE_SHM_BUNDLE)) {
                Bundle shmBundle = src.getBundleExtra(EXTRA_LIVE_SHM_BUNDLE);
                int sid = src.getIntExtra(EXTRA_LIVE_SHM_SESSION, 0);
                if (shmBundle != null && sid > 0) {
                    to.putExtra(EXTRA_LIVE_SHM_BUNDLE, shmBundle);
                    to.putExtra(EXTRA_LIVE_SHM_SESSION, sid);
                }
            }
            if (src.getBooleanExtra(EXTRA_WP_MOTION_ACTIVE, false)) {
                to.putExtra(EXTRA_WP_MOTION_ACTIVE, true);
                to.putExtra(EXTRA_WP_MOTION_START_MS, src.getLongExtra(EXTRA_WP_MOTION_START_MS, SystemClock.uptimeMillis()));
                to.putExtra(EXTRA_WP_MOTION_SEED, src.getDoubleExtra(EXTRA_WP_MOTION_SEED, 0.0));
                to.putExtra(EXTRA_WP_MOTION_HZ, src.getIntExtra(EXTRA_WP_MOTION_HZ, 24));
            }
        }
        to.putExtra(EXTRA_GLASS_STYLE, activeGlassStyle);
        to.putExtra(EXTRA_GLASS_OPACITY, glassOpacity);
        to.putExtra(EXTRA_GLASS_FROSTED_FILL, glassFrostedFillEnabled);
        to.putExtra(EXTRA_SHARP_CORNERS, sharpCornersEnabled);
        to.putExtra(EXTRA_ANIMATIONS, animationsEnabled);
        to.putExtra(EXTRA_WINDOW_ANIM, windowAnimStyle);
        to.putExtra(EXTRA_NESTED_MENU_BLUR, nestedMenuBlurEnabled);
        to.putExtra(EXTRA_LIQUID_OPTICS, liquidOpticsEnabled);
        to.putExtra(EXTRA_LIVE_MOTION_REFRACTION, liveMotionRefractionEnabled);
        to.putExtra(EXTRA_REFRACT_MODAL_HZ, refractModalHz);
        if (activeFont != null && !activeFont.isEmpty()) {
            to.putExtra(EXTRA_FONT, activeFont);
        }
        if (activeLocaleTag != null && !activeLocaleTag.isEmpty()) {
            to.putExtra(EXTRA_LOCALE, activeLocaleTag);
        }
        if (activeWallpaperSeed != 0) {
            to.putExtra(EXTRA_WALLPAPER_SEED, activeWallpaperSeed);
        }
    }

    private static SharedMemory fetchSharedMemoryFromIntent(Intent intent, int requestedSession) {
        if (intent == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null;
        Bundle bundle = intent.getBundleExtra(EXTRA_LIVE_SHM_BUNDLE);
        if (bundle == null) return null;
        IBinder provider = bundle.getBinder(EXTRA_LIVE_SHM_BINDER);
        if (provider == null || !provider.isBinderAlive()) return null;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SHM_INTERFACE_TOKEN);
            data.writeInt(requestedSession);
            if (!provider.transact(SHM_TX_GET_HANDLE, data, reply, 0)) return null;
            reply.readException();
            if (reply.readInt() != 1) return null;
            reply.readInt(); // activeSession
            return SharedMemory.CREATOR.createFromParcel(reply);
        } catch (Exception ignored) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean hasActiveLiveShm() {
        LiveShmReader r = activeLiveShm;
        return r != null && !r.closed;
    }

    private static boolean shouldUseLiveMotionRefraction(boolean isCompactPanel, boolean overSharpHome) {
        return animationsEnabled && liveMotionRefractionEnabled && liquidOpticsEnabled && isCompactPanel;
    }

    private static void beginAddonMotion(long durationMs) {
        addonMotionDepth++;
        long cap = SystemClock.uptimeMillis() + Math.min(600L, Math.max(120L, durationMs + 80L));
        if (cap > addonMotionDeadlineMs) addonMotionDeadlineMs = cap;
    }

    private static void endAddonMotion() {
        if (addonMotionDepth > 0) addonMotionDepth--;
        if (addonMotionDepth == 0) {
            addonMotionDeadlineMs = 0L;
            LiveShmReader r = activeLiveShm;
            if (r != null && !r.closed) r.requestImmediatePoll();
        }
    }

    private static boolean isAddonMotionActive() {
        if (addonMotionDepth <= 0) return false;
        if (SystemClock.uptimeMillis() > addonMotionDeadlineMs) {
            addonMotionDepth = 0;
            addonMotionDeadlineMs = 0L;
            return false;
        }
        return true;
    }

    private static void closeLiveShmIfActive(LiveShmReader target) {
        if (target == null) return;
        if (activeLiveShm == target) {
            activeLiveShm = null;
        }
        target.close();
    }

    private static void closeLiveShmForActivity(Activity activity) {
        LiveShmReader cur = activeLiveShm;
        if (cur != null && (activity == null || cur.activityRef.get() == activity)) {
            closeLiveShmIfActive(cur);
        }
    }

    private static void closeAnyLiveShm() {
        LiveShmReader prev = activeLiveShm;
        activeLiveShm = null;
        if (prev != null) prev.close();
    }

    /**
     * Zero-allocation cross-process SharedMemory reader streaming live ~15 Hz double-buffered
     * 360x202 composite (Aerial video + Home icons/dock) sharp & blur planes from Matcher Launcher.
     */
    private static final class LiveShmReader {
        final WeakReference<Activity> activityRef;
        final boolean overHome;
        final int expectedSessionId;
        final int frameW;
        final int frameH;
        final Bitmap[] sharpBufs;
        final Bitmap[] blurBufs;
        final AtomicBoolean copyBusy = new AtomicBoolean(false);
        SharedMemory shm;
        ByteBuffer roBuf;
        ByteBuffer[] planes;
        int localSlot;
        volatile int lastSeq;
        volatile boolean closed;

        private final Runnable pollTick = this::onPollTick;

        LiveShmReader(Activity activity, boolean overHome, int expectedSessionId,
                      SharedMemory shm, ByteBuffer roBuf, ByteBuffer[] planes, int w, int h) {
            this.activityRef = new WeakReference<>(activity);
            this.overHome = overHome;
            this.expectedSessionId = expectedSessionId;
            this.shm = shm;
            this.roBuf = roBuf;
            this.planes = planes;
            this.frameW = w;
            this.frameH = h;
            this.sharpBufs = new Bitmap[]{
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            };
            this.blurBufs = new Bitmap[]{
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            };
        }

        synchronized boolean pullFrameSync(int fallbackSw, int fallbackSh) {
            if (closed || roBuf == null || planes == null) return false;
            try {
                SHM_FENCE.get();
                int sid = roBuf.getInt(SHM_OFF_SESSION);
                int seq = roBuf.getInt(SHM_OFF_SEQ);
                if (sid <= 0 || sid != expectedSessionId || seq <= 0) return false;
                int slot = roBuf.getInt(SHM_OFF_SLOT);
                if (slot != 0 && slot != 1) return false;
                int seed = roBuf.getInt(SHM_OFF_SEED) & 0x00FFFFFF;
                int sw = roBuf.getInt(SHM_OFF_SCREEN_W);
                int sh = roBuf.getInt(SHM_OFF_SCREEN_H);
                if (sw <= 0 || sh <= 0) {
                    sw = fallbackSw;
                    sh = fallbackSh;
                }
                int dstIdx = localSlot;
                localSlot ^= 1;
                ByteBuffer ps = planes[slot * 2];
                ByteBuffer pb = planes[slot * 2 + 1];
                ps.clear();
                sharpBufs[dstIdx].copyPixelsFromBuffer(ps);
                pb.clear();
                blurBufs[dstIdx].copyPixelsFromBuffer(pb);
                SHM_FENCE.get();
                int seqAfter = roBuf.getInt(SHM_OFF_SEQ);
                if (seqAfter - seq >= 2) return false;
                lastSeq = seq;
                if (seed != 0) activeWallpaperSeed = seed;
                activeSharpOnly = sharpBufs[dstIdx];
                activeBackdrop = new RefractionBackdrop(
                        sharpBufs[dstIdx], blurBufs[dstIdx], sw, sh, ++backdropVersionCounter, overHome);
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        void start() {
            if (closed) return;
            MAIN_HANDLER.removeCallbacks(pollTick);
            MAIN_HANDLER.postDelayed(pollTick, shmPollIntervalMs());
        }

        void pause() {
            MAIN_HANDLER.removeCallbacks(pollTick);
        }

        void requestImmediatePoll() {
            if (closed) return;
            MAIN_HANDLER.removeCallbacks(pollTick);
            MAIN_HANDLER.post(pollTick);
        }

        private void onPollTick() {
            if (closed || activeLiveShm != this) return;
            Activity a = activityRef.get();
            if (a == null || a.isFinishing() || a.isDestroyed()) {
                closeLiveShmIfActive(this);
                return;
            }
            if (isAddonMotionActive() || SystemClock.uptimeMillis() < addonInteractionUntilMs) {
                MAIN_HANDLER.postDelayed(pollTick, Math.max(shmPollIntervalMs(), 80L));
                return;
            }
            ByteBuffer buf = roBuf;
            if (buf == null) {
                closeLiveShmIfActive(this);
                return;
            }
            int sid;
            int seq;
            try {
                SHM_FENCE.get();
                sid = buf.getInt(SHM_OFF_SESSION);
                seq = buf.getInt(SHM_OFF_SEQ);
            } catch (RuntimeException ignored) {
                closeLiveShmIfActive(this);
                return;
            }
            if (sid == 0 || sid != expectedSessionId) {
                closeLiveShmIfActive(this);
                return;
            }
            if (seq > 0 && seq != lastSeq && copyBusy.compareAndSet(false, true)) {
                backdropExec().execute(() -> {
                    boolean updated = false;
                    try {
                        synchronized (LiveShmReader.this) {
                            if (closed || roBuf == null || planes == null) return;
                            SHM_FENCE.get();
                            int curSid = roBuf.getInt(SHM_OFF_SESSION);
                            int curSeq = roBuf.getInt(SHM_OFF_SEQ);
                            if (curSid == 0 || curSid != expectedSessionId || curSeq <= 0 || curSeq == lastSeq) return;
                            int slot = roBuf.getInt(SHM_OFF_SLOT);
                            if (slot != 0 && slot != 1) return;
                            int seed = roBuf.getInt(SHM_OFF_SEED) & 0x00FFFFFF;
                            int sw = roBuf.getInt(SHM_OFF_SCREEN_W);
                            int sh = roBuf.getInt(SHM_OFF_SCREEN_H);
                            if (sw <= 0 || sh <= 0) {
                                android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
                                sw = dm.widthPixels;
                                sh = dm.heightPixels;
                            }
                            int dstIdx = localSlot;
                            localSlot ^= 1;
                            ByteBuffer ps = planes[slot * 2];
                            ByteBuffer pb = planes[slot * 2 + 1];
                            ps.clear();
                            sharpBufs[dstIdx].copyPixelsFromBuffer(ps);
                            boolean needBlurCopy = glassFrostedFillEnabled || !overHome || activeGlassStyle == STYLE_FROST;
                            if (needBlurCopy) {
                                pb.clear();
                                blurBufs[dstIdx].copyPixelsFromBuffer(pb);
                            }
                            SHM_FENCE.get();
                            int seqAfter = roBuf.getInt(SHM_OFF_SEQ);
                            if (seqAfter - curSeq >= 2) return;
                            lastSeq = curSeq;
                            if (seed != 0) activeWallpaperSeed = seed;
                            activeSharpOnly = sharpBufs[dstIdx];
                            Bitmap blurForBg = needBlurCopy ? blurBufs[dstIdx] : blurBufs[dstIdx ^ 1];
                            activeBackdrop = new RefractionBackdrop(
                                    sharpBufs[dstIdx], blurForBg, sw, sh, ++backdropVersionCounter, overHome);
                            updated = true;
                        }
                    } catch (RuntimeException ignored) {
                    } finally {
                        copyBusy.set(false);
                    }
                    if (updated) {
                        MAIN_HANDLER.post(() -> {
                            if (closed || activeLiveShm != LiveShmReader.this) return;
                            Activity act = activityRef.get();
                            if (act != null && !act.isFinishing() && !act.isDestroyed() && act.getWindow() != null) {
                                invalidateLiquidPanels(act.getWindow().peekDecorView());
                            }
                        });
                    }
                });
            }
            if (!closed && activeLiveShm == this) {
                MAIN_HANDLER.postDelayed(pollTick, shmPollIntervalMs());
            }
        }

        synchronized void close() {
            if (closed) return;
            closed = true;
            MAIN_HANDLER.removeCallbacks(pollTick);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                if (roBuf != null) {
                    try { SharedMemory.unmap(roBuf); } catch (RuntimeException ignored) { }
                    roBuf = null;
                }
                planes = null;
                if (shm != null) {
                    try { shm.close(); } catch (RuntimeException ignored) { }
                    shm = null;
                }
            }
        }
    }

    private static boolean attachLiveShmFromIntent(Activity activity, Intent intent, boolean overHome) {
        closeAnyLiveShm();
        if (activity == null || intent == null || !overHome || Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            return false;
        }
        int sessionId = intent.getIntExtra(EXTRA_LIVE_SHM_SESSION, 0);
        if (sessionId <= 0) return false;
        SharedMemory shm = fetchSharedMemoryFromIntent(intent, sessionId);
        if (shm == null) return false;
        ByteBuffer ro = null;
        try {
            ro = shm.mapReadOnly();
            ro.order(ByteOrder.LITTLE_ENDIAN);
            int size = shm.getSize();
            if (size < SHM_HEADER_BYTES) {
                SharedMemory.unmap(ro);
                shm.close();
                return false;
            }
            int magic = ro.getInt(SHM_OFF_MAGIC);
            int ver = ro.getInt(SHM_OFF_VERSION);
            int w = ro.getInt(SHM_OFF_WIDTH);
            int h = ro.getInt(SHM_OFF_HEIGHT);
            int planeBytes = (w > 0 && h > 0) ? (w * h * 4) : 0;
            if (magic != SHM_MAGIC || ver != SHM_VERSION || w < 64 || h < 36 || w > 960 || h > 540
                    || size < SHM_HEADER_BYTES + planeBytes * 4) {
                SharedMemory.unmap(ro);
                shm.close();
                return false;
            }
            ByteBuffer[] planes = new ByteBuffer[4];
            for (int s = 0; s < 2; s++) {
                int offS = SHM_HEADER_BYTES + s * (planeBytes * 2);
                ByteBuffer ps = ro.duplicate();
                ps.position(offS);
                ps.limit(offS + planeBytes);
                planes[s * 2] = ps.slice();

                int offB = offS + planeBytes;
                ByteBuffer pb = ro.duplicate();
                pb.position(offB);
                pb.limit(offB + planeBytes);
                planes[s * 2 + 1] = pb.slice();
            }
            LiveShmReader reader = new LiveShmReader(activity, overHome, sessionId, shm, ro, planes, w, h);
            android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
            boolean gotFrame0 = reader.pullFrameSync(dm.widthPixels, dm.heightPixels);
            activeLiveShm = reader;
            Window win = activity.getWindow();
            View decor = win != null ? win.getDecorView() : null;
            if (decor != null) {
                decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) { }
                    @Override public void onViewDetachedFromWindow(View v) {
                        v.removeOnAttachStateChangeListener(this);
                        closeLiveShmIfActive(reader);
                    }
                });
            }
            reader.start();
            return gotFrame0;
        } catch (Exception | OutOfMemoryError ignored) {
            if (ro != null) {
                try { SharedMemory.unmap(ro); } catch (RuntimeException ignored2) { }
            }
            try { shm.close(); } catch (RuntimeException ignored2) { }
            return false;
        }
    }

    private static final int MAX_LIVE_BACKDROP_JPEG_BYTES = 262_144;
    private static final WeakHashMap<Activity, BroadcastReceiver> BACKDROP_RECEIVERS = new WeakHashMap<>();

    /**
     * Listens for live wallpaper changes broadcast by Matcher while this add-on floats over Home
     * (static / slideshow / Picsum / Immich / mood wallpapers). Aerial video uses SharedMemory instead.
     */
    private static void registerBackdropUpdateReceiver(Activity activity, boolean overHome) {
        if (!overHome || activity == null || activity.isFinishing() || activity.isDestroyed() || activeLiveShm != null) {
            return;
        }
        if (BACKDROP_RECEIVERS.containsKey(activity)) return;
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final long[] lastUpdateMs = {0L};
        final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent bIntent) {
                if (bIntent == null || !ACTION_ADDON_BACKDROP_UPDATED.equals(bIntent.getAction())) return;
                if (activeLiveShm != null) return;
                long now = SystemClock.uptimeMillis();
                if (now - lastUpdateMs[0] < 250L) return;
                lastUpdateMs[0] = now;
                Activity a = actRef.get();
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                byte[] jpeg = bIntent.getByteArrayExtra(EXTRA_BACKDROP_JPEG);
                if (jpeg == null || jpeg.length == 0 || jpeg.length > MAX_LIVE_BACKDROP_JPEG_BYTES) return;
                final int seed = bIntent.getIntExtra(EXTRA_WALLPAPER_SEED, 0) & 0x00FFFFFF;
                final boolean overSharp = bIntent.getBooleanExtra(EXTRA_OVER_SHARP_BACKDROP, false);
                if (bIntent.hasExtra(EXTRA_WP_MOTION_ACTIVE)) {
                    if (bIntent.getBooleanExtra(EXTRA_WP_MOTION_ACTIVE, false)) {
                        startWallpaperMotionSyncFromIntent(a, bIntent, true);
                    } else {
                        stopWallpaperMotionSync();
                    }
                }
                final android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
                final int sw = dm.widthPixels, sh = dm.heightPixels;
                backdropExec().execute(() -> {
                    if (activeLiveShm != null) return;
                    try {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inMutable = false;
                        Bitmap sharp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
                        if (sharp == null) return;
                        Bitmap blur = makeFastBlurred(sharp, overSharp ? 240 : 360, overSharp ? 135 : 202);
                        if (blur == null) return;
                        if (activeLiveShm != null) return;
                        if (seed != 0) activeWallpaperSeed = seed;
                        activeSharpOnly = sharp;
                        RefractionBackdrop built = new RefractionBackdrop(sharp, blur, sw, sh, ++backdropVersionCounter, true);
                        MAIN_HANDLER.post(() -> {
                            if (activeLiveShm != null) return;
                            WallpaperMotionSync sync = activeMotionSync;
                            if (sync != null) sync.seedBackdrop(built);
                            activeBackdrop = built;
                            Activity live = actRef.get();
                            if (live != null && !live.isFinishing() && !live.isDestroyed() && live.getWindow() != null) {
                                invalidateLiquidPanels(live.getWindow().peekDecorView());
                            }
                        });
                    } catch (RuntimeException | OutOfMemoryError ignored) {
                    }
                });
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_ADDON_BACKDROP_UPDATED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                activity.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED);
            } else {
                activity.registerReceiver(rx, filter);
            }
            BACKDROP_RECEIVERS.put(activity, rx);
            Window win = activity.getWindow();
            View decor = win != null ? win.getDecorView() : null;
            if (decor != null) {
                decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) { }
                    @Override public void onViewDetachedFromWindow(View v) {
                        v.removeOnAttachStateChangeListener(this);
                        Activity a = actRef.get();
                        if (a != null) {
                            BroadcastReceiver removed = BACKDROP_RECEIVERS.remove(a);
                            if (removed != null) {
                                try { a.unregisterReceiver(removed); } catch (RuntimeException ignored) { }
                            }
                        }
                    }
                });
            }
        } catch (RuntimeException ignored) {
            BACKDROP_RECEIVERS.remove(activity);
        }
    }

    /**
     * Decodes launcher-captured backdrop JPEG off the hot blur path (immutable Bitmap so HWUI RenderThread
     * upload never races with background blur generation). When floating over sharp Home (full-screen Home
     * backdrop blur disabled), synchronously builds a 240x135 blur (~2.5ms) so Frame 0 renders silky frosted
     * glass inside the panel immediately with zero smoked-to-frosted flash.
     */
    private static void persistBackdropJpegAsync(Context ctx, byte[] jpeg) {
        if (ctx == null || jpeg == null || jpeg.length == 0) return;
        final Context app = ctx.getApplicationContext();
        final byte[] copy = jpeg.clone();
        backdropExec().execute(() -> {
            java.io.File out = new java.io.File(app.getCacheDir(), BACKDROP_CACHE_FILE);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                fos.write(copy);
            } catch (java.io.IOException | RuntimeException ignored) {
            }
        });
    }

    private static byte[] readCachedBackdropJpeg(Context ctx) {
        if (ctx == null) return null;
        java.io.File file = new java.io.File(ctx.getApplicationContext().getCacheDir(), BACKDROP_CACHE_FILE);
        if (!file.isFile() || file.length() <= 0 || file.length() > 512_000) return null;
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int read = 0;
            while (read < buf.length) {
                int n = fis.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            return read == buf.length ? buf : null;
        } catch (java.io.IOException | RuntimeException ignored) {
            return null;
        }
    }

    static boolean installBackdropFromIntent(Activity activity, Intent intent) {
        if (activity != null) {
            activeAddonAppCtx = new WeakReference<>(activity.getApplicationContext());
        }
        readGlassStyleFromIntent(activity, intent);
        applyLocaleOverride(activity, intent);
        final boolean overHome = intent != null && intent.getBooleanExtra(EXTRA_OVER_HOME, false);
        final boolean overSharp = overHome && intent != null && intent.getBooleanExtra(EXTRA_OVER_SHARP_BACKDROP, false);
        byte[] jpeg = intent != null ? intent.getByteArrayExtra(EXTRA_BACKDROP_JPEG) : null;
        if (jpeg != null && jpeg.length > 0) {
            persistBackdropJpegAsync(activity, jpeg);
        }
        if (attachLiveShmFromIntent(activity, intent, overHome)) {
            stopWallpaperMotionSync();
            return overHome;
        }
        startWallpaperMotionSyncFromIntent(activity, intent, overHome);
        registerBackdropUpdateReceiver(activity, overHome);
        if (jpeg == null || jpeg.length == 0) {
            // Launched externally without launcher extras (e.g. ADB / Assistant / third-party intent):
            // reuse the last cached Home wallpaper backdrop so Liquid Glass refraction stays rich, never raw-transparent.
            jpeg = readCachedBackdropJpeg(activity);
        }
        if (jpeg != null && jpeg.length > 0) {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inMutable = false;
                final Bitmap sharp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
                if (sharp != null) {
                    activeSharpOnly = sharp;
                    final android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
                    final int sw = dm.widthPixels, sh = dm.heightPixels;
                    if (overSharp) {
                        Bitmap blur = makeFastBlurred(sharp, 240, 135);
                        if (blur != null) {
                            RefractionBackdrop built = new RefractionBackdrop(sharp, blur, sw, sh, ++backdropVersionCounter, overHome);
                            WallpaperMotionSync sync = activeMotionSync;
                            if (sync != null) sync.seedBackdrop(built);
                            activeBackdrop = built;
                            return overHome;
                        }
                    }
                    final WeakReference<Activity> actRef = new WeakReference<>(activity);
                    // Clear stale wallpaper backdrop from any prior session so Frame 0 never refracts an old wallpaper.
                    activeBackdrop = null;
                    backdropExec().execute(() -> {
                        Bitmap blur = makeFastBlurred(sharp, 360, 202);
                        if (blur != null) {
                            RefractionBackdrop built = new RefractionBackdrop(sharp, blur, sw, sh, ++backdropVersionCounter, overHome);
                            MAIN_HANDLER.post(() -> {
                                WallpaperMotionSync sync = activeMotionSync;
                                if (sync != null) sync.seedBackdrop(built);
                                activeBackdrop = built;
                                Activity a = actRef.get();
                                if (a != null && !a.isFinishing() && !a.isDestroyed() && a.getWindow() != null) {
                                    invalidateLiquidPanels(a.getWindow().peekDecorView());
                                }
                            });
                        }
                    });
                } else {
                    activeBackdrop = null;
                    activeSharpOnly = null;
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
                activeBackdrop = null;
                activeSharpOnly = null;
            }
        } else {
            activeBackdrop = null;
            activeSharpOnly = null;
        }
        return overHome;
    }

    /** Synchronously decodes + blurs a tiny 240x135 backdrop (~3ms) for QuickBars so Frame 0 never snaps unblurred. */
    static boolean installQuickBarBackdropFromIntent(Activity activity, Intent intent) {
        readGlassStyleFromIntent(activity, intent);
        applyLocaleOverride(activity, intent);
        final boolean overHome = intent != null && intent.getBooleanExtra(EXTRA_OVER_HOME, false);
        byte[] jpeg = intent != null ? intent.getByteArrayExtra(EXTRA_BACKDROP_JPEG) : null;
        if (jpeg != null && jpeg.length > 0) {
            persistBackdropJpegAsync(activity, jpeg);
        }
        if (attachLiveShmFromIntent(activity, intent, overHome)) {
            stopWallpaperMotionSync();
            return overHome;
        }
        startWallpaperMotionSyncFromIntent(activity, intent, overHome);
        registerBackdropUpdateReceiver(activity, overHome);
        if (jpeg == null || jpeg.length == 0) {
            jpeg = readCachedBackdropJpeg(activity);
        }
        if (jpeg != null && jpeg.length > 0) {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inMutable = false;
                Bitmap sharp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
                if (sharp != null) {
                    activeSharpOnly = sharp;
                    Bitmap blur = makeFastBlurred(sharp, 240, 135);
                    if (blur != null) {
                        android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
                        RefractionBackdrop built = new RefractionBackdrop(
                                sharp, blur, dm.widthPixels, dm.heightPixels, ++backdropVersionCounter, overHome);
                        WallpaperMotionSync sync = activeMotionSync;
                        if (sync != null) sync.seedBackdrop(built);
                        activeBackdrop = built;
                    }
                    return overHome;
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
            }
        }
        activeBackdrop = null;
        activeSharpOnly = null;
        return overHome;
    }

    private static Bitmap makeFastBlurred(Bitmap sharp, int bw, int bh) {
        try {
            Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(sharp, null, new Rect(0, 0, bw, bh), new Paint(Paint.FILTER_BITMAP_FLAG));
            int needed = bw * bh;
            int radius = Math.max(8, Math.round(bw * 22f / 640f));
            synchronized (BLUR_SCRATCH_LOCK) {
                if (blurPxScratch == null || blurPxScratch.length < needed) {
                    blurPxScratch = new int[needed];
                    blurTmpScratch = new int[needed];
                }
                int[] px = blurPxScratch;
                int[] tmp = blurTmpScratch;
                out.getPixels(px, 0, bw, 0, 0, bw, bh);
                for (int pass = 0; pass < 3; pass++) {
                    boxBlurH(px, tmp, bw, bh, radius);
                    boxBlurV(tmp, px, bw, bh, radius);
                }
                out.setPixels(px, 0, bw, 0, 0, bw, bh);
            }
            return out;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private static void boxBlurH(int[] src, int[] dst, int w, int h, int r) {
        final int span = r * 2 + 1;
        final int invSpan = (65536 + (span >> 1)) / span;
        final int wMax = w - 1;
        for (int y = 0; y < h; y++) {
            int off = y * w;
            int rs = 0, gs = 0, bs = 0;
            for (int i = -r; i <= r; i++) {
                int xIdx = i < 0 ? 0 : (i > wMax ? wMax : i);
                int c = src[off + xIdx];
                rs += (c >> 16) & 0xFF;
                gs += (c >> 8) & 0xFF;
                bs += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[off + x] = 0xFF000000
                        | (((rs * invSpan) >>> 16) << 16)
                        | (((gs * invSpan) >>> 16) << 8)
                        | ((bs * invSpan) >>> 16);
                int outX = x - r;
                int inX = x + r + 1;
                int outC = src[off + (outX < 0 ? 0 : outX)];
                int inC = src[off + (inX > wMax ? wMax : inX)];
                rs += ((inC >> 16) & 0xFF) - ((outC >> 16) & 0xFF);
                gs += ((inC >> 8) & 0xFF) - ((outC >> 8) & 0xFF);
                bs += (inC & 0xFF) - (outC & 0xFF);
            }
        }
    }

    private static void boxBlurV(int[] src, int[] dst, int w, int h, int r) {
        final int span = r * 2 + 1;
        final int invSpan = (65536 + (span >> 1)) / span;
        final int hMax = h - 1;
        for (int x = 0; x < w; x++) {
            int rs = 0, gs = 0, bs = 0;
            for (int i = -r; i <= r; i++) {
                int yIdx = i < 0 ? 0 : (i > hMax ? hMax : i);
                int c = src[yIdx * w + x];
                rs += (c >> 16) & 0xFF;
                gs += (c >> 8) & 0xFF;
                bs += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000
                        | (((rs * invSpan) >>> 16) << 16)
                        | (((gs * invSpan) >>> 16) << 8)
                        | ((bs * invSpan) >>> 16);
                int outY = y - r;
                int inY = y + r + 1;
                int outC = src[(outY < 0 ? 0 : outY) * w + x];
                int inC = src[(inY > hMax ? hMax : inY) * w + x];
                rs += ((inC >> 16) & 0xFF) - ((outC >> 16) & 0xFF);
                gs += ((inC >> 8) & 0xFF) - ((outC >> 8) & 0xFF);
                bs += (inC & 0xFF) - (outC & 0xFF);
            }
        }
    }

    private static RenderEffect createBackdropBlurEffect(float density, float radiusDp, int seedRgb, Shader.TileMode tileMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        int seed = effectivePanelSeed(seedRgb);
        int style = activeGlassStyle;
        float sigma = (style == STYLE_LIQUID_CLEAR)
                ? Math.min(20f, Math.max(8f, radiusDp * 0.48f * density * 0.57735f))
                : Math.min(38f, Math.max(12f, radiusDp * density * 0.57735f));
        long key = (((long) seed) << 20) | (((long) Math.round(sigma * 10f)) << 7) | (((long) style) << 3) | tileMode.ordinal();
        synchronized (BACKDROP_EFFECT_CACHE) {
            if (backdropEffectCacheStyle != style) {
                BACKDROP_EFFECT_CACHE.clear();
                backdropEffectCacheStyle = style;
            }
            RenderEffect cached = BACKDROP_EFFECT_CACHE.get(key);
            if (cached != null) return cached;
        }
        RenderEffect blur = RenderEffect.createBlurEffect(sigma, sigma, tileMode);
        RenderEffect effect = blur;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                RuntimeShader shader = new RuntimeShader(BACKDROP_AGSL);
                int tint;
                float sat, lift, dim, tintMix;
                switch (style) {
                    case STYLE_OBSIDIAN:
                        tint = 0x06080C;
                        sat = 1.12f;
                        lift = 0.002f;
                        dim = 0.66f;
                        tintMix = 0.22f;
                        break;
                    case STYLE_FROST:
                        tint = tonalLightTint(seed);
                        sat = 1.16f;
                        lift = 0.055f;
                        dim = 0.92f;
                        tintMix = 0.14f;
                        break;
                    case STYLE_CLEAR:
                        tint = tonalAccent800(seed);
                        sat = 1.32f;
                        lift = 0.016f;
                        dim = 0.90f;
                        tintMix = 0.08f;
                        break;
                    case STYLE_LIQUID_CLEAR:
                        tint = tonalAccent800(seed);
                        sat = 1.36f;
                        lift = 0.018f;
                        dim = 0.92f;
                        tintMix = 0.05f;
                        break;
                    case STYLE_CHROMATIC:
                        tint = tonalAccent700(seed);
                        sat = 1.38f;
                        lift = 0.014f;
                        dim = 0.86f;
                        tintMix = 0.26f;
                        break;
                    case STYLE_TONAL:
                    default:
                        tint = tonalAccent800(seed);
                        sat = 1.26f;
                        lift = 0.012f;
                        dim = 0.86f;
                        tintMix = 0.14f;
                        break;
                }
                shader.setFloatUniform("uSaturation", sat);
                shader.setFloatUniform("uLift", lift);
                shader.setFloatUniform("uDim", dim);
                shader.setFloatUniform("uTint",
                        ((tint >> 16) & 0xFF) / 255f,
                        ((tint >> 8) & 0xFF) / 255f,
                        (tint & 0xFF) / 255f);
                shader.setFloatUniform("uTintMix", tintMix);
                shader.setFloatUniform("uGrain", 0.014f);
                effect = RenderEffect.createChainEffect(
                        RenderEffect.createRuntimeShaderEffect(shader, "content"), blur);
            } catch (RuntimeException ignored) {
            }
        }
        synchronized (BACKDROP_EFFECT_CACHE) {
            if (backdropEffectCacheStyle == style) {
                if (BACKDROP_EFFECT_CACHE.size() >= 8) BACKDROP_EFFECT_CACHE.clear();
                BACKDROP_EFFECT_CACHE.put(key, effect);
            }
        }
        return effect;
    }

    /**
     * 2-layer hardware-cached full-screen backdrop blur host:
     *  - Outer FrameLayout holds LAYER_TYPE_HARDWARE and animates alpha (0 -> 1 -> 0).
     *  - Inner ImageView holds the native 1080p Skia RenderEffect at constant alpha=1.
     * Guarantees HWUI rasterizes the 38px Gaussian blur ONCE into the host FBO instead of re-blurring every frame.
     */
    private static FrameLayout attachFullScreenBlurBackdrop(FrameLayout backdrop, float density, int seedRgb) {
        Bitmap src = activeSharpOnly;
        if (src == null || src.isRecycled()) {
            RefractionBackdrop bg = activeBackdrop;
            src = (bg != null && bg.sharp != null && !bg.sharp.isRecycled()) ? bg.sharp : null;
        }
        if (src == null) return null;
        FrameLayout host = new FrameLayout(backdrop.getContext());
        host.setClickable(false);
        host.setFocusable(false);
        host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageView view = new ImageView(backdrop.getContext());
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setClickable(false);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setImageBitmap(src);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect effect = createBackdropBlurEffect(density, 34f, seedRgb, Shader.TileMode.CLAMP);
            if (effect != null) {
                view.setRenderEffect(effect);
            } else {
                view.setColorFilter(0x22080B12);
            }
            view.setLayerType(View.LAYER_TYPE_NONE, null);
            host.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        } else {
            view.setColorFilter(0x22080B12);
        }
        host.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.setAlpha(0.002f);
        backdrop.addView(host, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return host;
    }

    private static void collectLiquidPanels(View v, List<View> out) {
        if (v == null) return;
        if (v.getBackground() instanceof PanelDrawable) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                collectLiquidPanels(vg.getChildAt(i), out);
            }
        }
    }

    private static void invalidateCached(List<View> targets) {
        for (int i = 0, n = targets.size(); i < n; i++) {
            View v = targets.get(i);
            if (v.getBackground() != null) v.getBackground().invalidateSelf();
            v.invalidate();
        }
    }

    static void invalidateLiquidPanels(View v) {
        if (v == null) return;
        Drawable bg = v.getBackground();
        if (bg instanceof PanelDrawable) {
            bg.invalidateSelf();
            v.invalidate();
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                invalidateLiquidPanels(vg.getChildAt(i));
            }
        }
    }

    static int dp(Context ctx, float value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    static float density(Context ctx) {
        return ctx.getResources().getDisplayMetrics().density;
    }

    static int insetPx(float density) {
        return Math.round(INSET_DP * density);
    }

    static final class Spec {
        final float scale;
        final float liftDp;
        final float radiusDp;
        final int accent;

        Spec(float scale, float liftDp, float radiusDp, int accent) {
            this.scale = scale;
            this.liftDp = liftDp;
            this.radiusDp = radiusDp;
            this.accent = accent;
        }
    }

    static void configureFocus(View view, float scale, float liftDp, float radiusDp, int accent) {
        if (view != null) {
            SPECS.put(view, new Spec(scale, liftDp, radiusDp, accent));
        }
    }

    static void disableOutlineShadow(View v) {
        if (v == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            v.setOutlineAmbientShadowColor(Color.TRANSPARENT);
            v.setOutlineSpotShadowColor(Color.TRANSPARENT);
        }
    }

    static void clearDialogShadow(Window window) {
        if (window == null) return;
        window.setElevation(0f);
        disableOutlineShadow(window.getDecorView());
    }

    static void applyWindowGlass(Window window, float density, float dimAmount) {
        applyWindowGlass(window, density, dimAmount, false);
    }

    static void applyWindowGlass(Window window, float density, float dimAmount, boolean enableWindowBlur) {
        if (window == null) return;
        WindowManager.LayoutParams lp = window.getAttributes();
        if (dimAmount > 0.001f) {
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = dimAmount;
        } else {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = 0f;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (enableWindowBlur) {
                int radiusPx = Math.max(16, Math.min(80, Math.round(34f * density)));
                lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(radiusPx);
                window.setBackgroundBlurRadius(radiusPx);
            } else {
                lp.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(0);
                window.setBackgroundBlurRadius(0);
            }
        }
        window.setAttributes(lp);
    }

    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked, boolean clipToOutline) {
        applyPanelSurface(panel, density, cornerRadiusDp, smoked, clipToOutline, DEFAULT_SEED_RGB);
    }

    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked,
                                  boolean clipToOutline, int seedRgb) {
        applyPanelSurface(panel, density, cornerRadiusDp, smoked, clipToOutline, seedRgb, false);
    }

    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked,
                                  boolean clipToOutline, int seedRgb, boolean overSharpBackdrop) {
        applyPanelSurface(panel, density, cornerRadiusDp, smoked, clipToOutline, seedRgb, overSharpBackdrop, false);
    }

    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked,
                                  boolean clipToOutline, int seedRgb, boolean overSharpBackdrop,
                                  boolean richInteriorTint) {
        float radiusPx = cornerRadiusDp * density;
        int resolvedSeed = seedRgb == 0 ? DEFAULT_SEED_RGB : seedRgb;
        Drawable existing = panel.getBackground();
        if (existing instanceof PanelDrawable) {
            ((PanelDrawable) existing).updateConfig(radiusPx, smoked, resolvedSeed, overSharpBackdrop, richInteriorTint);
        } else {
            panel.setBackground(new PanelDrawable(panel, density, radiusPx, smoked, resolvedSeed, overSharpBackdrop, richInteriorTint));
        }
        panel.setElevation(0f);
        panel.setTranslationZ(0f);
        disableOutlineShadow(panel);
        if (clipToOutline) {
            panel.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), effectiveRadiusPx(radiusPx));
                }
            });
            panel.setClipToOutline(true);
        } else if (panel.getClipToOutline()) {
            panel.setClipToOutline(false);
        }
    }

    static int adaptiveDividerColor() {
        switch (activeGlassStyle) {
            case STYLE_FROST:
                return 0x240F172A;
            case STYLE_OBSIDIAN:
                return 0x1EFFFFFF;
            case STYLE_CHROMATIC:
                return (0x34 << 24) | tonalRimTint(innerSeed());
            case STYLE_CLEAR:
                return 0x26FFFFFF;
            case STYLE_LIQUID_CLEAR:
                return 0x34FFFFFF;
            case STYLE_TONAL:
            default:
                return (0x26 << 24) | mixRgb(0xFFFFFF, tonalRimTint(innerSeed()), 0.35f);
        }
    }

    static int adaptivePrimaryTextColor() {
        return isLightGlass() ? 0xFF0F172A : 0xFFFFFFFF;
    }

    static int adaptiveSecondaryTextColor() {
        return isLightGlass() ? 0xC81E293B : 0xB8FFFFFF;
    }

    static int adaptiveHintTextColor() {
        return isLightGlass() ? 0x9E334155 : 0x8CFFFFFF;
    }

    static int adaptiveAccentTextColor(int darkModeArgb) {
        return isLightGlass() ? adaptColorForLight(darkModeArgb) : darkModeArgb;
    }

    static void markPreserveImage(View v) {
        if (v != null) PRESERVE_IMAGE_VIEWS.put(v, Boolean.TRUE);
    }

    static void markPreserveTextColor(View v) {
        if (v != null) PRESERVE_TEXT_VIEWS.put(v, Boolean.TRUE);
    }

    private static RenderEffect cachedTitleShadowEffect;
    private static int cachedTitleShadowDensityKey = -1;

    private static RenderEffect liquidTitleDropShadowEffect(float density) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        float d = density > 0f ? density : 2f;
        int key = Math.round(d * 100f);
        if (cachedTitleShadowEffect != null && cachedTitleShadowDensityKey == key) {
            return cachedTitleShadowEffect;
        }
        float blurPx = 2.0f * d;
        float dyPx = 0.85f * d;
        float alphaScale = (0x9E / 255f);
        ColorMatrixColorFilter blackFilter = new ColorMatrixColorFilter(new float[]{
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, alphaScale, 0f
        });
        RenderEffect silhouette = RenderEffect.createColorFilterEffect(blackFilter);
        RenderEffect blurred = RenderEffect.createBlurEffect(blurPx, blurPx, silhouette, Shader.TileMode.DECAL);
        RenderEffect shadow = RenderEffect.createOffsetEffect(0f, dyPx, blurred);
        RenderEffect original = RenderEffect.createOffsetEffect(0f, 0f);
        RenderEffect combined = RenderEffect.createBlendModeEffect(shadow, original, BlendMode.SRC_OVER);
        cachedTitleShadowEffect = combined;
        cachedTitleShadowDensityKey = key;
        return combined;
    }

    private static boolean applyShadowSafePadding(TextView tv, OrigViewTheme orig, float d,
                                                  float radiusPx, float dyPx, boolean heading) {
        if (tv.getBackground() != null || tv.isFocusable() || tv.isClickable()) return false;
        ViewGroup.LayoutParams rawLp = tv.getLayoutParams();
        if (!(rawLp instanceof ViewGroup.MarginLayoutParams)) return false;
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
        if (!orig.padCaptured) {
            orig.padL = tv.getPaddingLeft();
            orig.padT = tv.getPaddingTop();
            orig.padR = tv.getPaddingRight();
            orig.padB = tv.getPaddingBottom();
            orig.lpWidth = lp.width;
            orig.lpHeight = lp.height;
            orig.marginRelative = lp.isMarginRelative();
            orig.mStart = lp.getMarginStart();
            orig.mEnd = lp.getMarginEnd();
            orig.mLeft = lp.leftMargin;
            orig.mRight = lp.rightMargin;
            orig.mTop = lp.topMargin;
            orig.mBottom = lp.bottomMargin;
            orig.padCaptured = true;
        }
        float sigmaPx = radiusPx * 0.57735f + 0.5f;
        int tailPx = (int) Math.ceil(sigmaPx * 3.5f) + 2;
        int minH = Math.round((heading ? 8f : 3f) * d);
        int minTop = Math.round((heading ? 9f : 4f) * d);
        int minBot = Math.round((heading ? 9f : 4f) * d);
        int needH = Math.max(minH, tailPx);
        int needTop = Math.max(minTop, Math.max(0, tailPx - (int) Math.floor(Math.max(0f, dyPx))) + Math.round(2f * d));
        int needBot = Math.max(minBot, tailPx + (int) Math.ceil(Math.max(0f, dyPx)) + Math.round(2f * d));
        int addL = Math.max(0, needH - orig.padL);
        int addT = Math.max(0, needTop - orig.padT);
        int addR = Math.max(0, needH - orig.padR);
        int addB = Math.max(0, needBot - orig.padB);
        if (addL == 0 && addT == 0 && addR == 0 && addB == 0) {
            if (orig.shadowPadApplied) restoreShadowSafePadding(tv, orig);
            return true;
        }
        if (orig.shadowPadApplied
                && orig.appliedAddL == addL && orig.appliedAddT == addT
                && orig.appliedAddR == addR && orig.appliedAddB == addB) {
            return true;
        }
        tv.setPadding(orig.padL + addL, orig.padT + addT, orig.padR + addR, orig.padB + addB);
        if (orig.lpWidth > 0) {
            lp.width = orig.lpWidth + addL + addR;
        }
        if (orig.lpHeight > 0) {
            lp.height = orig.lpHeight + addT + addB;
        }
        if (orig.marginRelative) {
            boolean rtl = tv.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            lp.setMarginStart(orig.mStart - (rtl ? addR : addL));
            lp.setMarginEnd(orig.mEnd - (rtl ? addL : addR));
        } else {
            lp.leftMargin = orig.mLeft - addL;
            lp.rightMargin = orig.mRight - addR;
        }
        lp.topMargin = orig.mTop - addT;
        lp.bottomMargin = orig.mBottom - addB;
        tv.setLayoutParams(lp);
        orig.appliedAddL = addL;
        orig.appliedAddT = addT;
        orig.appliedAddR = addR;
        orig.appliedAddB = addB;
        orig.shadowPadApplied = true;
        ViewParent p = tv.getParent();
        for (int depth = 0; depth < 4 && p instanceof ViewGroup; depth++) {
            ViewGroup vg = (ViewGroup) p;
            if (vg instanceof ScrollView
                    || vg instanceof HorizontalScrollView
                    || vg.getClipToOutline()) {
                break;
            }
            vg.setClipChildren(false);
            vg.setClipToPadding(false);
            p = vg.getParent();
        }
        return true;
    }

    private static void restoreShadowSafePadding(TextView tv, OrigViewTheme orig) {
        if (!orig.shadowPadApplied || !orig.padCaptured) return;
        tv.setPadding(orig.padL, orig.padT, orig.padR, orig.padB);
        ViewGroup.LayoutParams rawLp = tv.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
            if (orig.lpWidth > 0) lp.width = orig.lpWidth;
            if (orig.lpHeight > 0) lp.height = orig.lpHeight;
            if (orig.marginRelative) {
                lp.setMarginStart(orig.mStart);
                lp.setMarginEnd(orig.mEnd);
            } else {
                lp.leftMargin = orig.mLeft;
                lp.rightMargin = orig.mRight;
            }
            lp.topMargin = orig.mTop;
            lp.bottomMargin = orig.mBottom;
            tv.setLayoutParams(lp);
        }
        orig.appliedAddL = orig.appliedAddT = orig.appliedAddR = orig.appliedAddB = 0;
        orig.shadowPadApplied = false;
    }

    static void applyAdaptiveContentTheme(View root) {
        if (root == null) return;
        applyAdaptiveContentThemeRec(root, isLightGlass(), activeGlassStyle, adaptiveDividerColor());
    }

    private static void applyAdaptiveContentThemeRec(View v, boolean light, int style, int dividerColor) {
        if (v instanceof TextView) {
            if (!Boolean.TRUE.equals(PRESERVE_TEXT_VIEWS.get(v))) {
                TextView tv = (TextView) v;
                OrigViewTheme orig = ORIG_THEMES.get(tv);
                boolean first = orig == null;
                if (first) {
                    orig = new OrigViewTheme();
                    orig.textColors = tv.getTextColors();
                    orig.hintColors = tv.getHintTextColors();
                    orig.shadowRadius = tv.getShadowRadius();
                    orig.shadowDx = tv.getShadowDx();
                    orig.shadowDy = tv.getShadowDy();
                    orig.shadowColor = tv.getShadowColor();
                    orig.appliedLight = false;
                    orig.appliedLiquidClear = false;
                    ORIG_THEMES.put(tv, orig);
                }
                boolean wantLiquidShadow = style == STYLE_LIQUID_CLEAR && !light && orig.shadowRadius <= 0.1f;
                if (orig.appliedLight != light) {
                    orig.appliedLight = light;
                    if (orig.textColors != null) {
                        tv.setTextColor(light ? adaptColorStateListForLight(orig.textColors) : orig.textColors);
                    }
                    if (orig.hintColors != null) {
                        tv.setHintTextColor(light ? adaptColorStateListForLight(orig.hintColors) : orig.hintColors);
                    }
                }
                if (first || orig.appliedLiquidClear != wantLiquidShadow) {
                    orig.appliedLiquidClear = wantLiquidShadow;
                    if (wantLiquidShadow) {
                        float d = tv.getResources().getDisplayMetrics().density;
                        boolean heading = tv.getTextSize() >= 18f * d;
                        float r = (heading ? 2.0f : 1.0f) * d;
                        float dy = (heading ? 0.85f : 0.65f) * d;
                        int sc = heading ? 0x9E000000 : 0x76000000;
                        boolean padded = applyShadowSafePadding(tv, orig, d, r, dy, heading);
                        RenderEffect titleEffect = (heading && padded) ? liquidTitleDropShadowEffect(d) : null;
                        if (titleEffect != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
                            tv.getPaint().clearShadowLayer();
                            tv.setRenderEffect(titleEffect);
                            orig.shadowEffectApplied = true;
                        } else {
                            if (orig.shadowEffectApplied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                tv.setRenderEffect(null);
                                orig.shadowEffectApplied = false;
                            }
                            tv.setShadowLayer(r, 0f, dy, sc);
                        }
                    } else {
                        if (orig.shadowEffectApplied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            tv.setRenderEffect(null);
                            orig.shadowEffectApplied = false;
                        }
                        restoreShadowSafePadding(tv, orig);
                        if (orig.shadowRadius <= 0.1f) {
                            tv.setShadowLayer(0f, 0f, 0f, 0);
                        } else {
                            tv.setShadowLayer(orig.shadowRadius, orig.shadowDx, orig.shadowDy, orig.shadowColor);
                        }
                    }
                }
            }
        } else if (v instanceof ImageView) {
            if (!Boolean.TRUE.equals(PRESERVE_IMAGE_VIEWS.get(v))) {
                ImageView iv = (ImageView) v;
                OrigViewTheme orig = ORIG_THEMES.get(iv);
                if (orig == null) {
                    orig = new OrigViewTheme();
                    orig.imageTint = iv.getImageTintList();
                    orig.imageHadExplicitTint = orig.imageTint != null;
                    orig.appliedLight = false;
                    ORIG_THEMES.put(iv, orig);
                }
                if (orig.appliedLight != light) {
                    orig.appliedLight = light;
                    if (orig.imageHadExplicitTint && orig.imageTint != null) {
                        iv.setImageTintList(light ? adaptColorStateListForLight(orig.imageTint) : orig.imageTint);
                    } else if (iv.getDrawable() instanceof VectorDrawable) {
                        iv.setImageTintList(light ? ColorStateList.valueOf(0xE60F172A) : null);
                    }
                }
            }
        } else if (!(v instanceof ViewGroup)) {
            OrigViewTheme orig = ORIG_THEMES.get(v);
            if (orig == null) {
                Drawable bg = v.getBackground();
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                int h = lp != null ? lp.height : v.getHeight();
                int w = lp != null ? lp.width : v.getWidth();
                boolean thin = (h > 0 && h <= 4) || (w > 0 && w <= 4);
                if (thin && bg instanceof ColorDrawable) {
                    orig = new OrigViewTheme();
                    orig.isDivider = true;
                    ORIG_THEMES.put(v, orig);
                }
            }
            if (orig != null && orig.isDivider && orig.appliedStyle != style) {
                orig.appliedStyle = style;
                v.setBackgroundColor(dividerColor);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                applyAdaptiveContentThemeRec(vg.getChildAt(i), light, style, dividerColor);
            }
        }
    }

    private static GradientDrawable makeAdaptiveSurfaceBox(float density, float radiusDp,
                                                           int fillArgb, int strokeArgb, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(effectiveRadiusDp(radiusDp) * density);
        g.setColor(fillArgb);
        if (strokeDp > 0f && ((strokeArgb >>> 24) & 0xFF) > 0) {
            g.setStroke(Math.max(1, Math.round(strokeDp * density)), strokeArgb);
        }
        return g;
    }

    static StateListDrawable makeRowBg(float density, float radiusDp) {
        return makeChoiceBg(density, radiusDp, 0xFF4ADE80);
    }

    static StateListDrawable makePillBg(float density, float radiusDp) {
        int style = activeGlassStyle;
        int seed = innerSeed();
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, radiusDp, foc[0], foc[1], 1.1f));
        bg.addState(new int[0],
                makeAdaptiveSurfaceBox(density, radiusDp, rest[0], rest[1], 1.0f));
        return bg;
    }

    static StateListDrawable makeChoiceBg(float density, float radiusDp, int accentArgb) {
        int style = activeGlassStyle;
        int seed = innerSeed();
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        int rgb = (accentArgb != 0 ? accentArgb : 0xFF4ADE80) & 0x00FFFFFF;
        int selFill, selStroke, selFocFill, selFocStroke;
        if (isLightGlass(style)) {
            int deep = refineLightFocusAccent(rgb);
            selFill = (0x26 << 24) | deep;
            selStroke = (0x92 << 24) | deep;
            selFocFill = (0x38 << 24) | deep;
            selFocStroke = (0xC6 << 24) | deep;
        } else {
            int ref = refineFocusAccent(rgb);
            selFill = (0x3A << 24) | rgb;
            selStroke = (0xA8 << 24) | ref;
            selFocFill = (0x52 << 24) | rgb;
            selFocStroke = (0xD2 << 24) | ref;
        }
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_selected},
                makeAdaptiveSurfaceBox(density, radiusDp, selFocFill, selFocStroke, 1.25f));
        bg.addState(new int[]{android.R.attr.state_selected},
                makeAdaptiveSurfaceBox(density, radiusDp, selFill, selStroke, 1.2f));
        bg.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, radiusDp, foc[0], foc[1], 1.1f));
        bg.addState(new int[0],
                makeAdaptiveSurfaceBox(density, radiusDp, rest[0], rest[1], 1.0f));
        return bg;
    }

    static StateListDrawable makeCardBg(float density, float radiusDp) {
        int style = activeGlassStyle;
        int seed = innerSeed();
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, radiusDp, foc[0], foc[1], 1.1f));
        bg.addState(new int[0],
                makeAdaptiveSurfaceBox(density, radiusDp, rest[0], rest[1], 1.0f));
        return bg;
    }

    static GradientDrawable makeStaticCardBg(float density, float radiusDp) {
        int[] rest = innerSurfaceColors(activeGlassStyle, innerSeed(), false);
        return makeAdaptiveSurfaceBox(density, radiusDp, rest[0], rest[1], 1.0f);
    }

    static GradientDrawable makeInputBg(float density, boolean focused) {
        int[] cols = innerSurfaceColors(activeGlassStyle, innerSeed(), focused);
        return makeAdaptiveSurfaceBox(density, 14f, cols[0], cols[1], focused ? 1.3f : 1.0f);
    }

    static void animateFocus(View v, boolean focused, float focusScale, float liftDp, float density) {
        v.animate().cancel();
        if (!animationsEnabled) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            return;
        }
        if (focused && v.getTranslationY() > 0f) v.setTranslationY(0f);
        float s = focused ? focusScale : 1f;
        float ty = focused ? -liftDp * density : 0f;
        v.animate()
                .setStartDelay(0L)
                .scaleX(s).scaleY(s).translationX(0f).translationY(ty)
                .setDuration(focused ? 170L : 125L)
                .setInterpolator(focused ? TACTILE_FOCUS : EASE_OUT_EXPO)
                .start();
    }

    static void attachRowFocus(View row, float density, float radiusDp, int accent) {
        configureFocus(row, 1.015f, 0f, radiusDp, accent);
        row.setOnFocusChangeListener((v, focused) -> animateFocus(v, focused, 1.015f, 0f, density));
    }

    static void attachPillFocus(View pill, float scale, float liftDp, float density, float radiusDp, int accent) {
        configureFocus(pill, scale, liftDp, radiusDp, accent);
        pill.setOnFocusChangeListener((v, focused) -> animateFocus(v, focused, scale, liftDp, density));
    }

    static void pulseClick(View v, float restScale) {
        if (v == null || !animationsEnabled) return;
        v.animate().cancel();
        float dip = restScale * 0.93f;
        v.animate().setStartDelay(0L).scaleX(dip).scaleY(dip).setDuration(60L).setInterpolator(EASE_IN_EXIT)
                .withEndAction(() -> {
                    if (!v.isAttachedToWindow()) return;
                    v.animate().setStartDelay(0L).scaleX(restScale).scaleY(restScale).setDuration(165L)
                            .setInterpolator(TACTILE_FOCUS).start();
                }).start();
    }

    static void setClosing(View view, boolean closing) {
        if (view == null) return;
        if (closing) CLOSING_VIEWS.put(view, Boolean.TRUE);
        else CLOSING_VIEWS.remove(view);
    }

    static boolean isClosing(View view) {
        return view != null && Boolean.TRUE.equals(CLOSING_VIEWS.get(view));
    }

    static void cancelPanelAnim(View view) {
        if (view == null) return;
        view.animate().cancel();
        ValueAnimator prev = PANEL_ANIMS.remove(view);
        if (prev != null) prev.cancel();
    }

    private static void setLiquidRestingCoords(List<View> targets, boolean resting) {
        for (int i = 0, n = targets.size(); i < n; i++) {
            Drawable bg = targets.get(i).getBackground();
            if (bg instanceof PanelDrawable) {
                ((PanelDrawable) bg).useRestingCoords = resting;
            }
        }
    }

    private static void glidePanel(View view,
                                   float fromTx, float toTx,
                                   float fromTy, float toTy,
                                   float fromScale, float toScale,
                                   boolean entering,
                                   long durationMs,
                                   Interpolator curve,
                                   Runnable onEnd,
                                   boolean allowHwLayer,
                                   boolean fullAlphaFade) {
        cancelPanelAnim(view);
        final List<View> liquidTargets = new ArrayList<>(2);
        collectLiquidPanels(view, liquidTargets);
        final int prevLayer = view.getLayerType();
        final boolean useHwLayer = allowHwLayer && view.getWidth() <= 4096 && view.getHeight() <= 4096;
        final boolean pausedLiveShm = hasActiveLiveShm();
        if (pausedLiveShm) {
            beginAddonMotion(durationMs);
        }
        if (useHwLayer) {
            if (entering && !liquidTargets.isEmpty()) {
                setLiquidRestingCoords(liquidTargets, true);
            }
            if (prevLayer != View.LAYER_TYPE_HARDWARE) {
                view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }
        } else if (!liquidTargets.isEmpty()) {
            setLiquidRestingCoords(liquidTargets, false);
        }
        view.setTranslationX(fromTx);
        view.setTranslationY(fromTy);
        view.setScaleX(fromScale);
        view.setScaleY(fromScale);
        view.setAlpha(entering ? 0f : 1f);
        if (entering || !useHwLayer) {
            invalidateCached(liquidTargets);
        }

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(durationMs);
        anim.setInterpolator(null);
        anim.addUpdateListener(a -> {
            float raw = (float) a.getAnimatedValue();
            float k = curve.getInterpolation(raw);
            view.setTranslationX(fromTx + (toTx - fromTx) * k);
            view.setTranslationY(fromTy + (toTy - fromTy) * k);
            float s = fromScale + (toScale - fromScale) * k;
            view.setScaleX(s);
            view.setScaleY(s);
            if (entering) {
                if (fullAlphaFade) {
                    view.setAlpha(curve.getInterpolation(raw));
                } else {
                    float ramp = useHwLayer ? 0.42f : 0.30f;
                    float ak = Math.min(1f, raw / ramp);
                    view.setAlpha(ak * (2f - ak));
                }
            } else {
                if (fullAlphaFade) {
                    view.setAlpha(Math.max(0f, 1f - curve.getInterpolation(raw)));
                } else {
                    float ft = Math.max(0f, (raw - 0.35f) / 0.65f);
                    view.setAlpha(1f - ft * ft);
                }
            }
            if (!useHwLayer) {
                invalidateCached(liquidTargets);
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;
            private boolean restored;

            private void restoreLayer() {
                if (restored) return;
                restored = true;
                if (pausedLiveShm) {
                    endAddonMotion();
                }
                if (useHwLayer) {
                    if (entering && !liquidTargets.isEmpty()) {
                        setLiquidRestingCoords(liquidTargets, false);
                    }
                    if (view.getLayerType() != prevLayer) {
                        view.setLayerType(prevLayer, null);
                    }
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
                restoreLayer();
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (PANEL_ANIMS.get(view) == anim) PANEL_ANIMS.remove(view);
                restoreLayer();
                if (!canceled) {
                    view.setTranslationX(toTx);
                    view.setTranslationY(toTy);
                    view.setScaleX(toScale);
                    view.setScaleY(toScale);
                    view.setAlpha(entering ? 1f : 0f);
                    if (!useHwLayer) invalidateCached(liquidTargets);
                    if (onEnd != null) onEnd.run();
                }
            }
        });
        PANEL_ANIMS.put(view, anim);
        anim.start();
    }

    private static boolean isRtlLayout(View v) {
        return v != null && v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    static void revealModal(View view, float density) {
        revealModal(view, density, null);
    }

    static void revealModal(View view, float density, Runnable shouldRun) {
        revealModalInternal(view, density, shouldRun, true, false);
    }

    private static void revealModalInternal(View view, float density, Runnable shouldRun,
                                            boolean isCompactPanel, boolean overSharpHome) {
        cancelPanelAnim(view);
        setClosing(view, false);
        if (!animationsEnabled) {
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            if (shouldRun != null) view.post(shouldRun);
            invalidateLiquidPanels(view);
            return;
        }
        view.setAlpha(0f);
        view.post(() -> view.postOnAnimation(() -> {
            if (!view.isAttachedToWindow()) return;
            if (shouldRun != null) shouldRun.run();
            if (isClosing(view)) return;
            view.setPivotX(view.getWidth() / 2f);
            view.setPivotY(view.getHeight() / 2f);
            boolean allowHw = !shouldUseLiveMotionRefraction(isCompactPanel, overSharpHome);
            switch (windowAnimStyle) {
                case WINDOW_ANIM_DEPTH_ZOOM:
                    glidePanel(view, 0f, 0f, 0f, 0f, 0.87f, 1f, true, 310L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
                case WINDOW_ANIM_SIDE_SLIDE: {
                    float dx = (isRtlLayout(view) ? -140f : 140f) * density;
                    glidePanel(view, dx, 0f, 0f, 0f, 0.97f, 1f, true, 300L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
                }
                case WINDOW_ANIM_ELASTIC_POP:
                    glidePanel(view, 0f, 0f, 32f * density, 0f, 0.86f, 1f, true, 360L, SPRING_POP, null, allowHw, false);
                    break;
                case WINDOW_ANIM_SOFT_FADE:
                    glidePanel(view, 0f, 0f, 0f, 0f, 0.985f, 1f, true, 280L, SMOOTH_DECEL, null, allowHw, true);
                    break;
                case WINDOW_ANIM_INSTANT_FADE:
                    glidePanel(view, 0f, 0f, 0f, 0f, 1f, 1f, true, 95L, SMOOTH_DECEL, null, true, true);
                    break;
                default:
                    glidePanel(view, 0f, 0f, 84f * density, 0f, 0.94f, 1f, true, 330L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
            }
        }));
    }

    static void dismissModal(View view, float density, Runnable onEnd) {
        dismissModalInternal(view, density, onEnd, true, false);
    }

    private static void dismissModalInternal(View view, float density, Runnable onEnd,
                                             boolean isCompactPanel, boolean overSharpHome) {
        cancelPanelAnim(view);
        setClosing(view, true);
        if (!animationsEnabled) {
            view.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        view.setPivotX(view.getWidth() / 2f);
        view.setPivotY(view.getHeight() / 2f);
        boolean allowHw = !shouldUseLiveMotionRefraction(isCompactPanel, overSharpHome);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.89f, false, 210L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(view) ? -120f : 120f) * density;
                glidePanel(view, view.getTranslationX(), dx, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.97f, false, 210L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 26f * density,
                        view.getScaleX(), 0.88f, false, 200L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.985f, false, 200L, SMOOTH_DECEL, onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 1f, false, 80L, SMOOTH_DECEL, onEnd, true, true);
                break;
            default:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 72f * density,
                        view.getScaleX(), 0.94f, false, 220L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
        }
    }

    static void revealBottomBar(View view, float density) {
        cancelPanelAnim(view);
        setClosing(view, false);
        if (!animationsEnabled) {
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            invalidateLiquidPanels(view);
            return;
        }
        view.setAlpha(0f);
        view.post(() -> view.postOnAnimation(() -> {
            if (!view.isAttachedToWindow() || isClosing(view)) return;
            view.setPivotX(view.getWidth() / 2f);
            view.setPivotY(view.getHeight());
            boolean allowHw = !shouldUseLiveMotionRefraction(true, true);
            switch (windowAnimStyle) {
                case WINDOW_ANIM_DEPTH_ZOOM:
                    glidePanel(view, 0f, 0f, 0f, 0f, 0.88f, 1f, true, 280L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
                case WINDOW_ANIM_SIDE_SLIDE: {
                    float dx = (isRtlLayout(view) ? -120f : 120f) * density;
                    glidePanel(view, dx, 0f, 0f, 0f, 0.97f, 1f, true, 280L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
                }
                case WINDOW_ANIM_ELASTIC_POP:
                    glidePanel(view, 0f, 0f, 34f * density, 0f, 0.88f, 1f, true, 330L, SPRING_POP, null, allowHw, false);
                    break;
                case WINDOW_ANIM_SOFT_FADE:
                    glidePanel(view, 0f, 0f, 0f, 0f, 0.985f, 1f, true, 250L, SMOOTH_DECEL, null, allowHw, true);
                    break;
                case WINDOW_ANIM_INSTANT_FADE:
                    glidePanel(view, 0f, 0f, 0f, 0f, 1f, 1f, true, 85L, SMOOTH_DECEL, null, true, true);
                    break;
                default:
                    glidePanel(view, 0f, 0f, 76f * density, 0f, 0.95f, 1f, true, 300L, EASE_OUT_EXPO, null, allowHw, false);
                    break;
            }
        }));
    }

    static void dismissBottomBar(View view, float density, Runnable onEnd) {
        cancelPanelAnim(view);
        setClosing(view, true);
        if (!animationsEnabled) {
            view.setAlpha(0f);
            if (onEnd != null) onEnd.run();
            return;
        }
        boolean allowHw = !shouldUseLiveMotionRefraction(true, true);
        switch (windowAnimStyle) {
            case WINDOW_ANIM_DEPTH_ZOOM:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.90f, false, 195L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SIDE_SLIDE: {
                float dx = (isRtlLayout(view) ? -100f : 100f) * density;
                glidePanel(view, view.getTranslationX(), dx, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.97f, false, 195L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            }
            case WINDOW_ANIM_ELASTIC_POP:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 24f * density,
                        view.getScaleX(), 0.89f, false, 190L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
            case WINDOW_ANIM_SOFT_FADE:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 0.985f, false, 185L, SMOOTH_DECEL, onEnd, allowHw, true);
                break;
            case WINDOW_ANIM_INSTANT_FADE:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 0f,
                        view.getScaleX(), 1f, false, 75L, SMOOTH_DECEL, onEnd, true, true);
                break;
            default:
                glidePanel(view, view.getTranslationX(), 0f, view.getTranslationY(), 64f * density,
                        view.getScaleX(), 0.95f, false, 210L, EASE_IN_EXIT, onEnd, allowHw, false);
                break;
        }
    }

    static View makeDivider(Context ctx, int topMarginDp, int bottomMarginDp) {
        View line = new View(ctx);
        line.setBackgroundColor(adaptiveDividerColor());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.topMargin = dp(ctx, topMarginDp);
        lp.bottomMargin = dp(ctx, bottomMarginDp);
        line.setLayoutParams(lp);
        return line;
    }

    static TextView makeTitle(Context ctx, CharSequence text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(23f);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setLetterSpacing(0.01f);
        return tv;
    }

    static TextView makeSubtitle(Context ctx, CharSequence text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(13.5f);
        tv.setTextColor(0xA6FFFFFF);
        tv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return tv;
    }

    static TextView makeSectionHeading(Context ctx, CharSequence text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setAllCaps(true);
        tv.setLetterSpacing(0.12f);
        tv.setTextColor(0x99FFFFFF);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(ctx, 6), dp(ctx, 14), dp(ctx, 6), dp(ctx, 6));
        return tv;
    }

    static TextView makeHint(Context ctx, CharSequence text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTextColor(0x8CFFFFFF);
        tv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return tv;
    }

    static TextView makePillButton(Context ctx, CharSequence label, int accent) {
        float d = density(ctx);
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(14f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setTextColor(Color.WHITE);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(ctx, 18), 0, dp(ctx, 18), 0);
        btn.setBackground(makePillBg(d, 21f));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        attachPillFocus(btn, 1.06f, 1.5f, d, RADIUS_CAPSULE, accent);
        return btn;
    }

    private static final WeakHashMap<ViewGroup, PanelBlurState> PANEL_BLUR_STATES = new WeakHashMap<>();

    private static final class PanelBlurState {
        float fraction;
        boolean targetBlurred;
        boolean ringWasVisible;
        boolean blurSuppressed;
        ExpressiveBlurVeilDrawable veilDrawable;
        ValueAnimator animator;
    }

    private static final class ExpressiveBlurVeilDrawable extends Drawable {
        private final Bitmap sharpChildren;
        private final Bitmap softwareFallback;
        private final float cornerRadiusPx;
        private final float insetPx;
        private final float density;
        private final int seedRgb;
        private final int style;
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint tintVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final RectF clipRect = new RectF();
        private final Path clipPath = new Path();
        private RenderNode effectNode;
        private RenderNode cacheNode;
        private int builtW = -1, builtH = -1;
        private int curAlpha;
        private boolean released;

        ExpressiveBlurVeilDrawable(Bitmap sharpChildren, Bitmap softwareFallback,
                                   float cornerRadiusPx, float insetPx, float density, int seedRgb, int style) {
            this.sharpChildren = sharpChildren;
            this.softwareFallback = softwareFallback;
            this.cornerRadiusPx = cornerRadiusPx;
            this.insetPx = insetPx;
            this.density = density;
            this.seedRgb = seedRgb;
            this.style = style;
        }

        private void ensureBuilt(int w, int h) {
            if (w == builtW && h == builtH) return;
            builtW = w;
            builtH = h;
            clipPath.reset();
            clipRect.set(insetPx, insetPx, Math.max(insetPx + 1f, w - insetPx), Math.max(insetPx + 1f, h - insetPx));
            float r = Math.max(0f, Math.min(cornerRadiusPx - insetPx, Math.min(clipRect.width(), clipRect.height()) * 0.5f));
            clipPath.addRoundRect(clipRect, r, r, Path.Direction.CW);

            int topTint;
            int botTint;
            if (style == STYLE_FROST) {
                int lt = tonalLightTint(seedRgb);
                topTint = (0x3A << 24) | mixRgb(0xF4F7FC, lt, 0.42f);
                botTint = (0x52 << 24) | mixRgb(0xE2E8F2, lt, 0.34f);
            } else if (style == STYLE_OBSIDIAN) {
                topTint = 0x44020306;
                botTint = 0x5A000002;
            } else if (style == STYLE_CHROMATIC) {
                topTint = (0x2E << 24) | tonalAccent700(seedRgb);
                botTint = (0x44 << 24) | tonalAccent800(seedRgb);
            } else if (style == STYLE_LIQUID_CLEAR) {
                topTint = 0x160C1420;
                botTint = 0x26080E18;
            } else {
                int accent800 = tonalAccent800(seedRgb);
                topTint = (0x20 << 24) | mixRgb(0x101520, accent800, 0.38f);
                botTint = (0x34 << 24) | mixRgb(0x080B12, accent800, 0.28f);
            }
            tintVeilPaint.setShader(new LinearGradient(
                    0f, clipRect.top, 0f, clipRect.bottom,
                    topTint, botTint, Shader.TileMode.CLAMP));

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                RenderEffect fx = createBackdropBlurEffect(density, 28f, seedRgb, Shader.TileMode.DECAL);
                if (fx != null) {
                    if (effectNode == null) effectNode = new RenderNode("expressive-panel-fx");
                    if (cacheNode == null) cacheNode = new RenderNode("expressive-panel-cache");

                    effectNode.setPosition(0, 0, w, h);
                    effectNode.setRenderEffect(fx);
                    RecordingCanvas ec = effectNode.beginRecording(w, h);
                    ec.drawBitmap(sharpChildren, null, new Rect(0, 0, w, h), bitmapPaint);
                    effectNode.endRecording();

                    cacheNode.setPosition(0, 0, w, h);
                    Outline outline = new Outline();
                    int l = Math.round(clipRect.left);
                    int t = Math.round(clipRect.top);
                    int ri = Math.max(l + 1, Math.round(clipRect.right));
                    int bt = Math.max(t + 1, Math.round(clipRect.bottom));
                    outline.setRoundRect(l, t, ri, bt, r);
                    cacheNode.setOutline(outline);
                    cacheNode.setClipToOutline(true);
                    cacheNode.setUseCompositingLayer(true, null);

                    RecordingCanvas cc = cacheNode.beginRecording(w, h);
                    cc.drawRenderNode(effectNode);
                    cc.drawRect(clipRect, tintVeilPaint);
                    cacheNode.endRecording();
                    cacheNode.setAlpha(curAlpha / 255f);
                }
            }
        }

        @Override
        public void draw(Canvas canvas) {
            if (released || curAlpha <= 0 || sharpChildren.isRecycled()) return;
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            ensureBuilt(w, h);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && cacheNode != null && canvas.isHardwareAccelerated()) {
                if (b.left != 0 || b.top != 0) {
                    int save = canvas.save();
                    canvas.translate(b.left, b.top);
                    canvas.drawRenderNode(cacheNode);
                    canvas.restoreToCount(save);
                } else {
                    canvas.drawRenderNode(cacheNode);
                }
                return;
            }

            Bitmap fb = (softwareFallback != null && !softwareFallback.isRecycled()) ? softwareFallback : sharpChildren;
            int save = canvas.save();
            if (b.left != 0 || b.top != 0) canvas.translate(b.left, b.top);
            canvas.clipPath(clipPath);
            bitmapPaint.setAlpha(curAlpha);
            canvas.drawBitmap(fb, null, new Rect(0, 0, w, h), bitmapPaint);
            bitmapPaint.setAlpha(255);
            tintVeilPaint.setAlpha(curAlpha);
            canvas.drawRect(clipRect, tintVeilPaint);
            tintVeilPaint.setAlpha(255);
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (curAlpha != clamped) {
                curAlpha = clamped;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && cacheNode != null) {
                    cacheNode.setAlpha(clamped / 255f);
                }
                invalidateSelf();
            }
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            bitmapPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        void release() {
            if (released) return;
            released = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (cacheNode != null) {
                    cacheNode.setUseCompositingLayer(false, null);
                    cacheNode.discardDisplayList();
                    cacheNode = null;
                }
                if (effectNode != null) {
                    effectNode.setRenderEffect(null);
                    effectNode.discardDisplayList();
                    effectNode = null;
                }
            }
            if (softwareFallback != null && !softwareFallback.isRecycled()) {
                softwareFallback.recycle();
            }
            if (!sharpChildren.isRecycled()) {
                sharpChildren.recycle();
            }
        }
    }

    private static void blurPremulRgba(int[] px, int[] tmp, int w, int h, int radius, int dim255) {
        if (w <= 0 || h <= 0 || radius <= 0 || px.length < w * h || tmp.length < w * h) return;
        int n = w * h;
        for (int i = 0; i < n; i++) {
            int c = px[i];
            int a = (c >>> 24) & 0xFF;
            if (a == 0) {
                px[i] = 0;
            } else if (a < 255) {
                int r = (((c >> 16) & 0xFF) * a + 127) / 255;
                int g = (((c >> 8) & 0xFF) * a + 127) / 255;
                int b = ((c & 0xFF) * a + 127) / 255;
                px[i] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            boxBlurRgbaH(px, tmp, w, h, radius);
            boxBlurRgbaV(tmp, px, w, h, radius);
        }
        for (int i = 0; i < n; i++) {
            int c = px[i];
            int a = (c >>> 24) & 0xFF;
            if (a == 0) {
                px[i] = 0;
            } else {
                int pr = (c >> 16) & 0xFF;
                int pg = (c >> 8) & 0xFF;
                int pb = c & 0xFF;
                int r = Math.min(255, (pr * dim255 + (a >> 1)) / a);
                int g = Math.min(255, (pg * dim255 + (a >> 1)) / a);
                int b = Math.min(255, (pb * dim255 + (a >> 1)) / a);
                px[i] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }

    private static void boxBlurRgbaH(int[] src, int[] dst, int w, int h, int r) {
        int span = r * 2 + 1;
        int invSpan = (1 << 16) / span;
        int wMax = w - 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int as = 0, rs = 0, gs = 0, bs = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[row + (i < 0 ? 0 : (i > wMax ? wMax : i))];
                as += (c >>> 24) & 0xFF;
                rs += (c >> 16) & 0xFF;
                gs += (c >> 8) & 0xFF;
                bs += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = (((as * invSpan) >>> 16) << 24)
                        | (((rs * invSpan) >>> 16) << 16)
                        | (((gs * invSpan) >>> 16) << 8)
                        | ((bs * invSpan) >>> 16);
                int outX = x - r;
                int inX = x + r + 1;
                int outC = src[row + (outX < 0 ? 0 : outX)];
                int inC = src[row + (inX > wMax ? wMax : inX)];
                as += ((inC >>> 24) & 0xFF) - ((outC >>> 24) & 0xFF);
                rs += ((inC >> 16) & 0xFF) - ((outC >> 16) & 0xFF);
                gs += ((inC >> 8) & 0xFF) - ((outC >> 8) & 0xFF);
                bs += (inC & 0xFF) - (outC & 0xFF);
            }
        }
    }

    private static void boxBlurRgbaV(int[] src, int[] dst, int w, int h, int r) {
        int span = r * 2 + 1;
        int invSpan = (1 << 16) / span;
        int hMax = h - 1;
        for (int x = 0; x < w; x++) {
            int as = 0, rs = 0, gs = 0, bs = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[(i < 0 ? 0 : (i > hMax ? hMax : i)) * w + x];
                as += (c >>> 24) & 0xFF;
                rs += (c >> 16) & 0xFF;
                gs += (c >> 8) & 0xFF;
                bs += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = (((as * invSpan) >>> 16) << 24)
                        | (((rs * invSpan) >>> 16) << 16)
                        | (((gs * invSpan) >>> 16) << 8)
                        | ((bs * invSpan) >>> 16);
                int outY = y - r;
                int inY = y + r + 1;
                int outC = src[(outY < 0 ? 0 : outY) * w + x];
                int inC = src[(inY > hMax ? hMax : inY) * w + x];
                as += ((inC >>> 24) & 0xFF) - ((outC >>> 24) & 0xFF);
                rs += ((inC >> 16) & 0xFF) - ((outC >> 16) & 0xFF);
                gs += ((inC >> 8) & 0xFF) - ((outC >> 8) & 0xFF);
                bs += (inC & 0xFF) - (outC & 0xFF);
            }
        }
    }

    private static ExpressiveBlurVeilDrawable capturePanelChildrenAndBuildVeil(ViewGroup panel, float density) {
        int pw = panel.getWidth();
        int ph = panel.getHeight();
        if (pw <= 4 || ph <= 4) return null;
        try {
            float scale = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    ? Math.min(0.65f, 720f / Math.max(pw, ph))
                    : Math.min(0.45f, 240f / Math.max(pw, ph));
            int sw = Math.max(16, Math.round(pw * scale));
            int sh = Math.max(16, Math.round(ph * scale));
            Bitmap sharpChildren = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sharpChildren);
            sc.scale(sw / (float) pw, sh / (float) ph);
            PanelDrawable pd = (panel.getBackground() instanceof PanelDrawable)
                    ? (PanelDrawable) panel.getBackground() : null;
            if (pd != null) pd.suppressDraw = true;
            try {
                panel.draw(sc);
            } finally {
                if (pd != null) pd.suppressDraw = false;
            }
            sharpChildren.prepareToDraw();

            float softScale = Math.min(1f, 220f / Math.max(sw, sh));
            int rw = Math.max(16, Math.round(sw * softScale));
            int rh = Math.max(16, Math.round(sh * softScale));
            Bitmap softChildren = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888);
            new Canvas(softChildren).drawBitmap(sharpChildren, null, new Rect(0, 0, rw, rh),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            int softRadius = Math.max(3, Math.round(Math.max(rw, rh) * 3.5f / 220f));
            int needed = rw * rh;
            synchronized (BLUR_SCRATCH_LOCK) {
                if (blurPxScratch == null || blurPxScratch.length < needed) {
                    blurPxScratch = new int[needed];
                    blurTmpScratch = new int[needed];
                }
                softChildren.getPixels(blurPxScratch, 0, rw, 0, 0, rw, rh);
                blurPremulRgba(blurPxScratch, blurTmpScratch, rw, rh, softRadius, 214);
                softChildren.setPixels(blurPxScratch, 0, rw, 0, 0, rw, rh);
            }
            buildNestedCompositeBackdrop(panel, softChildren, pd, density, false);

            Bitmap swFallback = null;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                int deepRadius = Math.max(8, Math.round(Math.max(rw, rh) * 10f / 220f));
                synchronized (BLUR_SCRATCH_LOCK) {
                    if (blurPxScratch == null || blurPxScratch.length < needed) {
                        blurPxScratch = new int[needed];
                        blurTmpScratch = new int[needed];
                    }
                    softChildren.getPixels(blurPxScratch, 0, rw, 0, 0, rw, rh);
                    blurPremulRgba(blurPxScratch, blurTmpScratch, rw, rh, deepRadius, 224);
                    softChildren.setPixels(blurPxScratch, 0, rw, 0, 0, rw, rh);
                }
                softChildren.prepareToDraw();
                swFallback = softChildren;
            } else {
                softChildren.recycle();
            }

            float rad = effectiveRadiusPx(pd != null ? pd.cornerRadiusPx : 24f * density);
            int seed = effectivePanelSeed(pd != null ? pd.seedRgb : DEFAULT_SEED_RGB);
            return new ExpressiveBlurVeilDrawable(sharpChildren, swFallback, rad, 1.5f * density, density, seed, activeGlassStyle);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private static void captureNestedSharpBackdropOnly(ViewGroup panel, float density) {
        int pw = panel.getWidth();
        int ph = panel.getHeight();
        if (pw <= 4 || ph <= 4) return;
        try {
            float scale = Math.min(0.65f, 720f / Math.max(pw, ph));
            int sw = Math.max(16, Math.round(pw * scale));
            int sh = Math.max(16, Math.round(ph * scale));
            Bitmap sharpChildren = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sharpChildren);
            sc.scale(sw / (float) pw, sh / (float) ph);
            PanelDrawable pd = (panel.getBackground() instanceof PanelDrawable)
                    ? (PanelDrawable) panel.getBackground() : null;
            if (pd != null) pd.suppressDraw = true;
            try {
                panel.draw(sc);
            } finally {
                if (pd != null) pd.suppressDraw = false;
            }
            buildNestedCompositeBackdrop(panel, sharpChildren, pd, density, true);
            sharpChildren.recycle();
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
    }

    private static void drawBackdropBitmapWithMotion(Canvas c, RefractionBackdrop base,
                                                     boolean useSharp, int cw, int ch, Paint fp) {
        Bitmap src = (useSharp && !base.sharp.isRecycled()) ? base.sharp : base.blur;
        if (src == null || src.isRecycled()) return;
        Matrix m = new Matrix();
        m.setScale(cw / (float) Math.max(1, src.getWidth()), ch / (float) Math.max(1, src.getHeight()));
        base.applyMotionPost(m, cw, ch);
        c.drawBitmap(src, m, fp);
    }

    private static void buildNestedCompositeBackdrop(ViewGroup panel, Bitmap childrenBmp,
                                                     PanelDrawable pd, float density,
                                                     boolean sharpParent) {
        try {
            RefractionBackdrop base = findNestedBackdropFor(panel);
            if (base == null) base = activeBackdrop;
            android.util.DisplayMetrics dm = panel.getResources().getDisplayMetrics();
            int screenW = (base != null && base.screenW > 0) ? base.screenW : dm.widthPixels;
            int screenH = (base != null && base.screenH > 0) ? base.screenH : dm.heightPixels;
            if (screenW <= 0 || screenH <= 0) return;

            final int style = activeGlassStyle;
            boolean baseIsNested = isNestedBackdrop(base);
            boolean sharpHomeOutside = !baseIsNested && pd != null && pd.overSharpBackdrop && base != null && base.overHome;
            int cw = (sharpHomeOutside || sharpParent || baseIsNested) ? 640 : 480;
            int ch = (sharpHomeOutside || sharpParent || baseIsNested) ? 360 : 270;
            Bitmap compSharp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(compSharp);
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (base != null && !base.blur.isRecycled()) {
                if ((sharpHomeOutside || baseIsNested) && !base.sharp.isRecycled()) {
                    drawBackdropBitmapWithMotion(c, base, true, cw, ch, fp);
                } else {
                    drawBackdropBitmapWithMotion(c, base, false, cw, ch, fp);
                    int outsideTint = style == STYLE_FROST ? 0x26DCE4F2
                            : (style == STYLE_OBSIDIAN ? 0x7A020306
                            : (style == STYLE_LIQUID_CLEAR ? 0x44080E18 : 0x64060A12));
                    c.drawColor(outsideTint);
                }
            } else {
                c.drawColor(style == STYLE_FROST ? 0xFFDDE4F0 : (style == STYLE_OBSIDIAN ? 0xFF040508 : 0xFF10141C));
            }
            int[] loc = new int[2];
            panel.getLocationOnScreen(loc);
            float sx = cw / (float) screenW;
            float sy = ch / (float) screenH;
            RectF dst = new RectF(
                    loc[0] * sx, loc[1] * sy,
                    (loc[0] + panel.getWidth()) * sx, (loc[1] + panel.getHeight()) * sy);
            float rad = effectiveRadiusPx(pd != null ? pd.cornerRadiusPx : 24f * density) * sx;
            if ((sharpHomeOutside || (baseIsNested && !nestedMenuBlurEnabled))
                    && glassFrostedFillEnabled && base != null && !base.blur.isRecycled()) {
                int save = c.save();
                Path clip = new Path();
                clip.addRoundRect(dst, rad, rad, Path.Direction.CW);
                c.clipPath(clip);
                drawBackdropBitmapWithMotion(c, base, false, cw, ch, fp);
                c.restoreToCount(save);
            }
            int seed = effectivePanelSeed(pd != null ? pd.seedRgb : DEFAULT_SEED_RGB);
            boolean parentSmoked = pd != null && pd.smoked;
            int[] glassCols = panelGlassColorsForOpacity(style, seed, parentSmoked,
                    sharpHomeOutside && !parentSmoked, glassOpacity, glassFrostedFillEnabled);
            Paint glassFill = new Paint(Paint.ANTI_ALIAS_FLAG);
            glassFill.setShader(new LinearGradient(
                    dst.left, dst.top, dst.left, dst.bottom,
                    glassCols,
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(dst, rad, rad, glassFill);
            c.drawBitmap(childrenBmp, null, dst, fp);
            if (!sharpParent) {
                Paint scrimP = new Paint(Paint.ANTI_ALIAS_FLAG);
                scrimP.setColor(style == STYLE_FROST ? 0x36E8EEF8
                        : (style == STYLE_OBSIDIAN ? 0x4C020305
                        : (style == STYLE_CHROMATIC ? ((0x38 << 24) | tonalAccent800(seed)) : 0x3C080C14)));
                c.drawRoundRect(dst, rad, rad, scrimP);
            }

            Bitmap compBlur = makeFastBlurred(compSharp, 240, 135);
            if (compBlur != null) {
                RefractionBackdrop built = new RefractionBackdrop(
                        compSharp, compBlur, screenW, screenH, ++backdropVersionCounter, true);
                synchronized (NESTED_STACK) {
                    for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
                        ViewGroup s = NESTED_STACK.get(i).source.get();
                        if (s == null || s == panel) NESTED_STACK.remove(i);
                    }
                    if (NESTED_STACK.size() >= 4) NESTED_STACK.remove(0);
                    NESTED_STACK.add(new NestedLayer(panel, built));
                    syncTopNestedPointersLocked();
                }
            } else {
                compSharp.recycle();
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
    }

    private static void clearNestedBackdropIfOwned(ViewGroup panel) {
        synchronized (NESTED_STACK) {
            for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
                ViewGroup s = NESTED_STACK.get(i).source.get();
                if (s == null || s == panel) NESTED_STACK.remove(i);
            }
            syncTopNestedPointersLocked();
        }
    }

    private static boolean isSameOrDescendant(View host, View ancestor) {
        if (host == null || ancestor == null) return false;
        View cur = host;
        while (cur != null) {
            if (cur == ancestor) return true;
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return false;
    }

    private static void applyPanelBlurFraction(ViewGroup panel, FocusRing focusRing,
                                               PanelBlurState state, float f) {
        state.fraction = f;
        boolean hasVeil = state.veilDrawable != null;
        float childAlpha = state.blurSuppressed ? 1f : (hasVeil ? (1f - f) : (1f - 0.28f * f));
        for (int i = 0, n = panel.getChildCount(); i < n; i++) {
            panel.getChildAt(i).setAlpha(childAlpha);
        }
        if (state.veilDrawable != null) {
            state.veilDrawable.setBounds(0, 0, panel.getWidth(), panel.getHeight());
            state.veilDrawable.setAlpha(Math.max(0, Math.min(255, Math.round(255f * f))));
        }
        if (focusRing != null && state.ringWasVisible) {
            focusRing.glass.setAlpha(1f - 0.90f * f);
        }
    }

    private static void releasePanelBlurVeil(ViewGroup panel, PanelBlurState state) {
        if (state.veilDrawable != null) {
            panel.getOverlay().remove(state.veilDrawable);
            state.veilDrawable.release();
            state.veilDrawable = null;
        }
        state.blurSuppressed = false;
        clearNestedBackdropIfOwned(panel);
    }

    static void setPanelContentBlur(ViewGroup panel, float density, boolean blurred) {
        setPanelContentBlur(panel, null, density, blurred);
    }

    static void setPanelContentBlur(ViewGroup panel, FocusRing focusRing, float density, boolean blurred) {
        if (panel == null) return;
        PanelBlurState state = PANEL_BLUR_STATES.get(panel);
        if (state == null) {
            if (!blurred) return;
            state = new PanelBlurState();
            state.ringWasVisible = focusRing != null && focusRing.glass.getAlpha() > 0.01f;
            PANEL_BLUR_STATES.put(panel, state);
        } else if (state.targetBlurred == blurred) {
            if (state.animator != null && state.animator.isRunning()) return;
            if ((blurred && state.fraction >= 0.999f) || (!blurred && state.fraction <= 0.001f)) return;
        }
        state.targetBlurred = blurred;
        if (state.animator != null) {
            state.animator.cancel();
            state.animator = null;
        }
        if (blurred) {
            if (!nestedMenuBlurEnabled) {
                if (state.veilDrawable != null) {
                    panel.getOverlay().remove(state.veilDrawable);
                    state.veilDrawable.release();
                    state.veilDrawable = null;
                }
                state.blurSuppressed = true;
                captureNestedSharpBackdropOnly(panel, density);
            } else {
                state.blurSuppressed = false;
                if (state.veilDrawable == null) {
                    ExpressiveBlurVeilDrawable veil = capturePanelChildrenAndBuildVeil(panel, density);
                    if (veil != null) {
                        veil.setBounds(0, 0, panel.getWidth(), panel.getHeight());
                        panel.getOverlay().add(veil);
                        state.veilDrawable = veil;
                    }
                }
            }
        }
        final PanelBlurState st = state;
        float start = st.fraction;
        float target = blurred ? 1f : 0f;
        if (Math.abs(target - start) < 0.001f) {
            applyPanelBlurFraction(panel, focusRing, st, target);
            if (!blurred) {
                releasePanelBlurVeil(panel, st);
                PANEL_BLUR_STATES.remove(panel);
            }
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(start, target);
        anim.setDuration(blurred ? 190L : 150L);
        anim.setInterpolator(blurred ? EASE_OUT_EXPO : EASE_IN_EXIT);
        anim.addUpdateListener(a -> applyPanelBlurFraction(panel, focusRing, st, (float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (st.animator == anim) st.animator = null;
                if (!canceled) {
                    applyPanelBlurFraction(panel, focusRing, st, target);
                    if (!blurred) {
                        releasePanelBlurVeil(panel, st);
                        PANEL_BLUR_STATES.remove(panel);
                    }
                }
            }
        });
        st.animator = anim;
        anim.start();
    }

    /**
     * Enforces strict viewport clipping on every {@link ScrollView} and {@link HorizontalScrollView}
     * inside {@code root}. When a parent panel sets {@code clipChildren=false}, Android HWUI clears
     * {@code RenderNode.setClipToBounds} on direct children and {@code ViewGroup.dispatchDraw} skips
     * {@code clipRect} whenever padding is zero ({@code FLAG_PADDING_NOT_NULL == 0}). Combining a
     * 1px vertical padding with {@link ViewOutlineProvider#BOUNDS} + {@code clipToOutline=true}
     * guarantees both canvas-level and hardware RenderNode viewport clipping.
     */
    static void clipScrollContainers(View v) {
        if (v == null) return;
        if (v instanceof ScrollView || v instanceof HorizontalScrollView) {
            ViewGroup sv = (ViewGroup) v;
            sv.setClipChildren(true);
            sv.setClipToPadding(true);
            if (sv.getPaddingLeft() == 0 && sv.getPaddingTop() == 0
                    && sv.getPaddingRight() == 0 && sv.getPaddingBottom() == 0) {
                sv.setPadding(0, 1, 0, 1);
            }
            if (sv.getOutlineProvider() != ViewOutlineProvider.BOUNDS || !sv.getClipToOutline()) {
                sv.setOutlineProvider(ViewOutlineProvider.BOUNDS);
                sv.setClipToOutline(true);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                clipScrollContainers(vg.getChildAt(i));
            }
        }
    }

    /** Full floating frosted-glass modal Activity stage with living wobbly Fresnel focus ring. */
    static final class Modal {
        final Activity activity;
        final float density;
        final FrameLayout backdrop;
        FrameLayout backdropView;
        boolean overHome;
        boolean overSharpHome;
        boolean inheritBackdrop;
        final int seedRgb;
        final FrameLayout panelStage;
        final LinearLayout panel;
        final FocusRing focusRing;
        private boolean closing;
        private boolean initialRevealDone;
        private int blurDepth;
        private final Runnable deferredUnblur;

        private Modal(Activity activity, FrameLayout backdrop, FrameLayout backdropView, boolean overHome,
                      boolean overSharpHome, boolean inheritBackdrop, int seedRgb,
                      FrameLayout panelStage, LinearLayout panel, FocusRing focusRing) {
            this.activity = activity;
            this.density = density(activity);
            this.backdrop = backdrop;
            this.backdropView = backdropView;
            this.overHome = overHome;
            this.overSharpHome = overSharpHome;
            this.inheritBackdrop = inheritBackdrop;
            this.seedRgb = seedRgb;
            this.panelStage = panelStage;
            this.panel = panel;
            this.focusRing = focusRing;
            this.deferredUnblur = () -> {
                if (blurDepth == 0) setPanelContentBlur(this.panel, this.focusRing, this.density, false);
            };
        }

        void onNewIntent(Intent intent) {
            activity.setIntent(intent);
            overHome = installBackdropFromIntent(activity, intent);
            overSharpHome = overHome && intent != null && intent.getBooleanExtra(EXTRA_OVER_SHARP_BACKDROP, false);
            inheritBackdrop = intent != null && intent.getBooleanExtra(EXTRA_INHERIT_BACKDROP, false);
            if (backdropView != null) {
                backdropView.animate().cancel();
                backdrop.removeView(backdropView);
                backdropView = null;
            }
            if (!overHome && !inheritBackdrop) {
                backdropView = attachFullScreenBlurBackdrop(backdrop, density, seedRgb);
                if (backdropView != null) backdropView.setAlpha(1f);
            }
            boolean smoked = !overHome && !inheritBackdrop && backdropView == null;
            applyWindowGlass(activity.getWindow(), density, smoked ? 0.36f : 0f, smoked);
            applyPanelSurface(panel, density, 26f, smoked, false, seedRgb, overSharpHome, overSharpHome);
            applyAdaptiveContentTheme(panel);
            focusRing.refreshStyle();
            if (closing) {
                closing = false;
                setClosing(panelStage, false);
                cancelPanelAnim(panelStage);
                panelStage.setAlpha(1f);
                panelStage.setScaleX(1f);
                panelStage.setScaleY(1f);
                panelStage.setTranslationY(0f);
            }
            invalidateLiquidPanels(panelStage);
        }

        void reveal() {
            closing = false;
            clipScrollContainers(panel);
            applyAdaptiveContentTheme(panel);
            focusRing.refreshStyle();
            setClosing(panelStage, false);
            if (backdropView != null) {
                backdropView.animate().cancel();
                backdropView.setAlpha(0.002f);
            }
            revealModalInternal(panelStage, density, () -> {
                initialRevealDone = true;
                if (!closing && backdropView != null) {
                    backdropView.animate().cancel();
                    if (animationsEnabled) {
                        backdropView.animate().alpha(1f).setDuration(195L).setInterpolator(EASE_OUT_EXPO).start();
                    } else {
                        backdropView.setAlpha(1f);
                    }
                }
            }, false, overSharpHome);
        }

        void onResume() {
            clipScrollContainers(panel);
            if (initialRevealDone && !closing && backdropView != null) {
                backdropView.animate().cancel();
                backdropView.setAlpha(1f);
            }
            if (initialRevealDone && !closing && overHome && !inheritBackdrop) {
                try {
                    activity.sendBroadcast(new Intent(ACTION_ADDON_RESUMED).setPackage("com.gathin.tvhome"));
                } catch (RuntimeException ignored) {
                }
            }
            if (closing) {
                closing = false;
                setClosing(panelStage, false);
                cancelPanelAnim(panelStage);
                panelStage.setAlpha(1f);
                panelStage.setScaleX(1f);
                panelStage.setScaleY(1f);
                panelStage.setTranslationY(0f);
            }
            LiveShmReader r = activeLiveShm;
            if (r != null && !r.closed) r.requestImmediatePoll();
            WallpaperMotionSync ms = activeMotionSync;
            if (ms != null && !ms.stopped) ms.resume();
            invalidateLiquidPanels(panelStage);
        }

        @SuppressWarnings("deprecation")
        void onPause() {
            if (closing) {
                cancelPanelAnim(panelStage);
                closeLiveShmForActivity(activity);
                stopWallpaperMotionSyncForActivity(activity);
                if (!activity.isFinishing()) {
                    activity.finish();
                    activity.overridePendingTransition(0, 0);
                }
            } else {
                // Pause background SHM polling & Ken Burns ticks when user leaves via Home/app key without Back.
                LiveShmReader r = activeLiveShm;
                if (r != null && !r.closed && r.activityRef.get() == activity) r.pause();
                WallpaperMotionSync ms = activeMotionSync;
                if (ms != null && !ms.stopped && ms.actRef.get() == activity) ms.pause();
            }
        }

        @SuppressWarnings("deprecation")
        void dismiss() {
            if (closing) return;
            closing = true;
            setClosing(panelStage, true);
            if (overHome && !inheritBackdrop) {
                try {
                    activity.sendBroadcast(new Intent(ACTION_ADDON_DISMISSING).setPackage("com.gathin.tvhome"));
                } catch (RuntimeException ignored) {
                }
            }
            if (backdropView != null) {
                backdropView.animate().cancel();
                backdropView.animate().alpha(0f).setDuration(140L).setInterpolator(EASE_IN_EXIT).start();
            }
            dismissModalInternal(panelStage, density, () -> {
                if (!closing) return;
                closeLiveShmForActivity(activity);
                stopWallpaperMotionSyncForActivity(activity);
                activity.finish();
                activity.overridePendingTransition(0, 0);
            }, false, overSharpHome);
        }

        void pushBlur() {
            MAIN_HANDLER.removeCallbacks(deferredUnblur);
            blurDepth++;
            if (blurDepth == 1) setPanelContentBlur(panel, focusRing, density, true);
        }

        void popBlur() {
            if (blurDepth <= 0) return;
            blurDepth--;
            if (blurDepth == 0) {
                MAIN_HANDLER.removeCallbacks(deferredUnblur);
                MAIN_HANDLER.postDelayed(deferredUnblur, 90L);
            }
        }

        void setBlurred(boolean blurred) {
            if (blurred) pushBlur();
            else popBlur();
        }

        void refreshFocus() {
            clipScrollContainers(panel);
            applyAdaptiveContentTheme(panel);
            focusRing.refresh();
        }
    }

    static Modal installModal(Activity activity, int maxWidthDp, int maxHeightDp, boolean wrapHeight) {
        return installModal(activity, maxWidthDp, maxHeightDp, wrapHeight, DEFAULT_SEED_RGB);
    }

    static Modal installModal(Activity activity, int maxWidthDp, int maxHeightDp, boolean wrapHeight, int seedRgb) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0);
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        float d = density(activity);
        Intent intent = activity.getIntent();
        boolean overHome = installBackdropFromIntent(activity, intent);
        boolean overSharpHome = overHome && intent != null && intent.getBooleanExtra(EXTRA_OVER_SHARP_BACKDROP, false);
        boolean inheritBackdrop = intent != null && intent.getBooleanExtra(EXTRA_INHERIT_BACKDROP, false);

        android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int pad = insetPx(d);
        int w = Math.min(Math.round(maxWidthDp * d), Math.max(Math.round(360 * d), dm.widthPixels - Math.round(72 * d)));
        int h = wrapHeight
                ? ViewGroup.LayoutParams.WRAP_CONTENT
                : Math.min(Math.round(maxHeightDp * d), Math.max(Math.round(280 * d), dm.heightPixels - Math.round(52 * d)));

        final Modal[] holder = new Modal[1];
        FrameLayout backdrop = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && holder[0] != null) {
                        holder[0].dismiss();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        backdrop.setClipChildren(false);
        backdrop.setClipToPadding(false);

        FrameLayout backdropView = (!overHome && !inheritBackdrop)
                ? attachFullScreenBlurBackdrop(backdrop, d, seedRgb) : null;
        boolean smoked = !overHome && !inheritBackdrop && backdropView == null;
        // Zero FLAG_DIM_BEHIND when AGSL blur veil is active (Home or captured backdrop) to eliminate Frame-0 snap & double-dim.
        applyWindowGlass(activity.getWindow(), d, smoked ? 0.36f : 0f, smoked);

        FrameLayout panelStage = new FrameLayout(activity);
        panelStage.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        panelStage.setClipChildren(false);
        panelStage.setClipToPadding(false);

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Math.round(24 * d), Math.round(18 * d), Math.round(24 * d), Math.round(14 * d));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setOnClickListener(v -> { /* consume inside taps */ });
        panel.setFocusable(false);
        panel.setFocusableInTouchMode(false);
        applyPanelSurface(panel, d, 26f, smoked, false, seedRgb, overSharpHome, overSharpHome);

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                wrapHeight ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER);
        panelLp.setMargins(pad, pad, pad, pad);
        panelStage.addView(panel, panelLp);

        FocusRing ring = new FocusRing(panelStage, panel, d);

        int stageH = wrapHeight ? ViewGroup.LayoutParams.WRAP_CONTENT : (h + 2 * pad);
        backdrop.addView(panelStage, new FrameLayout.LayoutParams(w + 2 * pad, stageH, Gravity.CENTER));
        activity.setContentView(backdrop);

        Modal modal = new Modal(activity, backdrop, backdropView, overHome, overSharpHome, inheritBackdrop, seedRgb, panelStage, panel, ring);
        holder[0] = modal;
        backdrop.setOnClickListener(v -> modal.dismiss());
        backdrop.setFocusable(false);
        backdrop.setFocusableInTouchMode(false);
        installPointerSupport(panel);
        return modal;
    }

    private static final int TAG_POINTER_INSTALLED = 0x7F0A5010;
    private static final int TAG_CUSTOM_TOUCH = 0x7F0A5011;

    /**
     * Installs seamless USB/Bluetooth mouse &amp; Air-Mouse support across an add-on panel or dialog:
     * touch-mode hover-to-focus (driving GlassKit's 60 FPS focus ring), single-click activation,
     * right-click context menus (with native Back fallback), and smooth scroll-wheel scrolling.
     */
    static void installPointerSupport(View root) {
        if (root == null) return;
        attachPointerView(root);
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                installPointerSupport(vg.getChildAt(i));
            }
            if (!Boolean.TRUE.equals(vg.getTag(TAG_POINTER_INSTALLED))) {
                vg.setTag(TAG_POINTER_INSTALLED, Boolean.TRUE);
                vg.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override
                    public void onChildViewAdded(View parent, View child) {
                        installPointerSupport(child);
                    }

                    @Override
                    public void onChildViewRemoved(View parent, View child) { }
                });
            }
        }
    }

    private static void attachPointerView(View view) {
        if (view instanceof EditText) return;
        if (view.isFocusable() || view.isLongClickable()) {
            if (view.isFocusable() && !view.isFocusableInTouchMode()) {
                view.setFocusableInTouchMode(true);
            }
            view.setOnHoverListener((v, event) -> {
                int action = event.getActionMasked();
                if ((action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE)
                        && (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0
                        && v.isFocusable() && v.isEnabled() && !v.isFocused()) {
                    if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
                    v.requestFocus();
                }
                return false;
            });
            if (!Boolean.TRUE.equals(view.getTag(TAG_CUSTOM_TOUCH))) {
                view.setOnTouchListener((v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                            && (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0
                            && v.isFocusable() && v.isEnabled() && !v.isFocused()) {
                        if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
                        v.requestFocus();
                    }
                    return false;
                });
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                view.setOnContextClickListener(v -> {
                    if (!v.isEnabled() || !v.isLongClickable()) return false;
                    if (v.isFocusable() && !v.isFocused()) {
                        if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
                        v.requestFocus();
                    }
                    return v.performLongClick();
                });
            }
        }
        if (view instanceof ScrollView || view instanceof HorizontalScrollView) {
            view.setOnGenericMotionListener((v, event) -> {
                if (event.getAction() != MotionEvent.ACTION_SCROLL
                        || (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) == 0) {
                    return false;
                }
                float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
                if (vScroll == 0f && hScroll == 0f) return false;
                int step = Math.round(76f * v.getResources().getDisplayMetrics().density);
                if (v instanceof ScrollView) {
                    ((ScrollView) v).smoothScrollBy(0, Math.round(-vScroll * step));
                    return true;
                }
                float delta = hScroll != 0f ? hScroll : -vScroll;
                ((HorizontalScrollView) v).smoothScrollBy(Math.round(delta * step), 0);
                return true;
            });
        }
    }

    /** Enables mouse wheel stepping (-1 / +1) on add-on slider rows and quick bars. */
    static void attachWheelStep(View target, IntConsumer onStep) {
        if (target == null || onStep == null) return;
        target.setOnGenericMotionListener((v, event) -> {
            if (event.getAction() != MotionEvent.ACTION_SCROLL
                    || (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) == 0) {
                return false;
            }
            float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            float delta = hScroll != 0f ? hScroll : vScroll;
            if (Math.abs(delta) < 0.05f) return false;
            onStep.accept(delta > 0f ? 1 : -1);
            return true;
        });
    }

    /** Marks a view as managing its own pointer touch listener so {@link #installPointerSupport} preserves it. */
    static void markCustomTouch(View view) {
        if (view != null) view.setTag(TAG_CUSTOM_TOUCH, Boolean.TRUE);
    }

    /** Registers an extra dismiss hook without overwriting GlassKit's internal blur/animation cleanup listener. */
    static void setDialogDismissHook(Dialog dialog, Runnable onDismiss) {
        if (dialog == null) return;
        if (onDismiss == null) DIALOG_DISMISS_HOOKS.remove(dialog);
        else DIALOG_DISMISS_HOOKS.put(dialog, onDismiss);
    }

    /** Smoothly animates out a dialog created by {@link #createFrostedDialog} before dismissing. */
    static void dismissFrostedDialog(Dialog dialog) {
        if (dialog == null || !dialog.isShowing()) return;
        Runnable runner = DIALOG_CLOSE_RUNNERS.get(dialog);
        if (runner != null) runner.run();
        else dialog.dismiss();
    }

    /** Wraps a Dialog's panel in a padded frosted-glass host with our living wobbly Fresnel focus ring. */
    static Dialog createFrostedDialog(Activity activity, View panel, int widthDp, Modal parentModal) {
        return createFrostedDialog(activity, panel, widthDp, parentModal, null, null);
    }

    /**
     * Layer-4 capable frosted dialog host: when {@code parentDialogBox} is provided, blurs that
     * parent dialog panel (pushing it onto {@code NESTED_STACK} for 4-layer refraction) instead of
     * double-blurring {@code parentModal}, while still propagating {@code parentModal.overSharpHome}.
     */
    static Dialog createFrostedDialog(Activity activity, View panel, int widthDp, Modal parentModal,
                                      ViewGroup parentDialogBox, Dialog parentDialog) {
        float d = density(activity);
        int pad = insetPx(d);
        final boolean[] pushedBlur = {false};
        final boolean[] poppedBlur = {false};
        final boolean[] dismissing = {false};
        final Dialog[] dialogRef = new Dialog[1];
        final Runnable pushParentBlur = () -> {
            if (pushedBlur[0]) return;
            pushedBlur[0] = true;
            if (parentDialogBox != null) {
                FocusRing parentRing = parentDialog != null ? DIALOG_RINGS.get(parentDialog) : null;
                setPanelContentBlur(parentDialogBox, parentRing, d, true);
            } else if (parentModal != null) {
                parentModal.pushBlur();
            }
        };
        final Runnable popParentBlur = () -> {
            if (!pushedBlur[0] || poppedBlur[0]) return;
            poppedBlur[0] = true;
            if (parentDialogBox != null) {
                FocusRing parentRing = parentDialog != null ? DIALOG_RINGS.get(parentDialog) : null;
                setPanelContentBlur(parentDialogBox, parentRing, d, false);
            } else if (parentModal != null) {
                parentModal.popBlur();
            }
        };
        FrameLayout host = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                        Dialog dlg = dialogRef[0];
                        if (!dismissing[0] && dlg != null && dlg.isShowing()) {
                            dismissing[0] = true;
                            popParentBlur.run();
                            dismissModal(this, d, () -> {
                                if (dlg.isShowing()) dlg.dismiss();
                            });
                        }
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        host.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        host.setClipChildren(false);
        host.setClipToPadding(false);
        if (panel.getParent() instanceof ViewGroup) {
            ((ViewGroup) panel.getParent()).removeView(panel);
        }
        if (parentModal != null && parentModal.overSharpHome && panel.getBackground() instanceof PanelDrawable) {
            ((PanelDrawable) panel.getBackground()).setOverSharpBackdrop(true);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins(pad, pad, pad, pad);
        host.addView(panel, lp);
        FocusRing ring = new FocusRing(host, panel, d);

        Dialog dialog = new Dialog(activity);
        dialogRef[0] = dialog;
        DIALOG_RINGS.put(dialog, ring);
        Runnable closeAnimated = () -> {
            Dialog dlg = dialogRef[0];
            if (!dismissing[0] && dlg != null && dlg.isShowing()) {
                dismissing[0] = true;
                popParentBlur.run();
                dismissModal(host, d, () -> {
                    if (dlg.isShowing()) dlg.dismiss();
                });
            }
        };
        DIALOG_CLOSE_RUNNERS.put(dialog, closeAnimated);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(host);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            clearDialogShadow(w);
            w.setLayout(Math.round(widthDp * d) + 2 * pad, ViewGroup.LayoutParams.WRAP_CONTENT);
            applyWindowGlass(w, d, 0f, false);
            w.setWindowAnimations(0);
        }
        dialog.setOnShowListener(d2 -> {
            installPointerSupport(panel);
            applyAdaptiveContentTheme(panel);
            ring.refreshStyle();
        });
        dialog.setOnDismissListener(dd -> {
            cancelPanelAnim(host);
            DIALOG_CLOSE_RUNNERS.remove(dialog);
            popParentBlur.run();
            Runnable hook = DIALOG_DISMISS_HOOKS.remove(dialog);
            if (hook != null) hook.run();
        });
        revealModal(host, d, () -> {
            if (!dismissing[0] && (parentDialogBox != null || parentModal != null)) {
                pushParentBlur.run();
            }
        });
        return dialog;
    }

    /** Frosted-glass single-select list dialog replacing stock Android AlertDialog. */
    static Dialog showListDialog(Activity activity, Modal parentModal, CharSequence titleText,
                                 CharSequence[] items, int checkedIndex, int accent,
                                 CharSequence neutralLabel, Runnable onNeutral, IntConsumer onPick) {
        return showListDialog(activity, parentModal, null, null, titleText, items, checkedIndex,
                accent, neutralLabel, onNeutral, onPick);
    }

    /** Layer-4 overload of {@link #showListDialog} that blurs {@code parentDialogBox} behind the picker. */
    static Dialog showListDialog(Activity activity, Modal parentModal,
                                 ViewGroup parentDialogBox, Dialog parentDialog,
                                 CharSequence titleText,
                                 CharSequence[] items, int checkedIndex, int accent,
                                 CharSequence neutralLabel, Runnable onNeutral, IntConsumer onPick) {
        float d = density(activity);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        applyPanelSurface(box, d, 24f, !hasActiveBackdropForSubmenu(), false);
        box.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 16));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setPadding(dp(activity, 8), 0, dp(activity, 8), dp(activity, 10));
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(activity, 18));
        clipScrollContainers(scroll);

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 6));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));

        int maxScrollH = dp(activity, 300);
        int scrollH = items.length * dp(activity, 48) > maxScrollH ? maxScrollH : ViewGroup.LayoutParams.WRAP_CONTENT;
        box.addView(scroll, new LinearLayout.LayoutParams(-1, scrollH));

        Dialog dialog = createFrostedDialog(activity, box, 460, parentModal, parentDialogBox, parentDialog);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean checked = idx == checkedIndex;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 14), dp(activity, 11), dp(activity, 14), dp(activity, 11));
            row.setBackground(makeChoiceBg(d, 14f, accent != 0 ? accent : 0xFF4ADE80));
            row.setSelected(checked);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);

            TextView tv = new TextView(activity);
            tv.setText(items[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(15.5f);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            if (checked) {
                View dot = new View(activity);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(adaptiveAccentTextColor(accent != 0 ? accent : 0xFF4ADE80));
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8));
                dlp.leftMargin = dp(activity, 10);
                row.addView(dot, dlp);
            }

            row.setOnClickListener(v -> {
                dismissFrostedDialog(dialog);
                if (onPick != null) onPick.accept(idx);
            });
            attachRowFocus(row, d, 14f, checked ? (accent != 0 ? accent : 0xFF4ADE80) : 0);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rlp.topMargin = dp(activity, 6);
            rows.addView(row, rlp);
        }

        if (neutralLabel != null && onNeutral != null) {
            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.END);
            footer.setPadding(dp(activity, 6), dp(activity, 12), dp(activity, 6), dp(activity, 2));
            footer.setClipChildren(false);
            footer.setClipToPadding(false);
            TextView btn = makePillButton(activity, neutralLabel, 0);
            btn.setOnClickListener(v -> {
                dismissFrostedDialog(dialog);
                onNeutral.run();
            });
            footer.addView(btn, new LinearLayout.LayoutParams(-2, dp(activity, 38)));
            box.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        }

        dialog.show();
        int focusIdx = checkedIndex >= 0 && checkedIndex < rows.getChildCount() ? checkedIndex : 0;
        if (rows.getChildCount() > 0) rows.getChildAt(focusIdx).requestFocus();
        return dialog;
    }

    /** Frosted-glass multi-select dialog (e.g. weekday selector in Sleep Timer schedule). */
    static Dialog showMultiChoiceDialog(Activity activity, Modal parentModal, CharSequence titleText,
                                        CharSequence[] items, boolean[] initialChecked,
                                        CharSequence positiveLabel, CharSequence negativeLabel,
                                        int accent, Consumer<boolean[]> onConfirm) {
        float d = density(activity);
        boolean[] state = initialChecked.clone();
        int useAccent = accent != 0 ? accent : 0xFF4ADE80;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        applyPanelSurface(box, d, 24f, !hasActiveBackdropForSubmenu(), false);
        box.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 16));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setPadding(dp(activity, 8), 0, dp(activity, 8), dp(activity, 10));
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(activity, 16));
        clipScrollContainers(scroll);

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 6));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));

        int maxScrollH = dp(activity, 260);
        int scrollH = items.length * dp(activity, 46) > maxScrollH ? maxScrollH : ViewGroup.LayoutParams.WRAP_CONTENT;
        box.addView(scroll, new LinearLayout.LayoutParams(-1, scrollH));

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(dp(activity, 6), dp(activity, 12), dp(activity, 6), dp(activity, 2));
        footer.setClipChildren(false);
        footer.setClipToPadding(false);

        Dialog dialog = createFrostedDialog(activity, box, 460, parentModal);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
            row.setBackground(makeChoiceBg(d, 14f, useAccent));
            row.setSelected(state[idx]);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);

            TextView tv = new TextView(activity);
            tv.setText(items[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(15.5f);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView mark = new TextView(activity);
            mark.setText(state[idx] ? "\u2713" : "");
            mark.setTextColor(adaptiveAccentTextColor(useAccent));
            mark.setTextSize(16f);
            mark.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(mark, new LinearLayout.LayoutParams(-2, -2));

            attachRowFocus(row, d, 14f, state[idx] ? useAccent : 0);
            row.setOnClickListener(v -> {
                state[idx] = !state[idx];
                row.setSelected(state[idx]);
                mark.setText(state[idx] ? "\u2713" : "");
                configureFocus(row, 1.015f, 0f, 14f, state[idx] ? useAccent : 0);
                FocusRing ring = DIALOG_RINGS.get(dialog);
                if (ring != null) ring.refresh();
                pulseClick(row, 1.015f);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rlp.topMargin = dp(activity, 6);
            rows.addView(row, rlp);
        }

        TextView btnNeg = makePillButton(activity, negativeLabel, 0);
        btnNeg.setOnClickListener(v -> dismissFrostedDialog(dialog));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, dp(activity, 38));
        nlp.rightMargin = dp(activity, 10);
        footer.addView(btnNeg, nlp);

        TextView btnPos = makePillButton(activity, positiveLabel, useAccent);
        btnPos.setOnClickListener(v -> onConfirm.accept(state.clone()));
        footer.addView(btnPos, new LinearLayout.LayoutParams(-2, dp(activity, 38)));
        box.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        dialog.show();
        if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
        return dialog;
    }

    // ---- Shared panel drawable (Android 17 Expressive translucent frosted glass) -----------------

    private static BitmapShader noiseShader() {
        if (sharedNoiseShader == null) {
            final int size = 128;
            int[] pixels = new int[size * size];
            int state = 0x5A17C3E9;
            for (int i = 0; i < pixels.length; i++) {
                state ^= (state << 13);
                state ^= (state >>> 17);
                state ^= (state << 5);
                int v = state & 0xFF;
                pixels[i] = (0xFF << 24) | (v << 16) | (v << 8) | v;
            }
            Bitmap bmp = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
            sharedNoiseShader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return sharedNoiseShader;
    }

    private static final class PanelDrawable extends Drawable {
        private final WeakReference<View> hostRef;
        private final float density;
        private float cornerRadiusPx;
        private boolean smoked;
        private int seedRgb;
        private boolean overSharpBackdrop;
        private boolean richInteriorTint;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerShadowBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF insetRect = new RectF();
        private final int[] scrLoc = new int[2];
        private final Matrix rootMatrix = new Matrix();
        private final float[] rootMatrixVals = new float[9];
        private final int[] hostWinLoc = new int[2];
        private final Matrix tempMatrix = new Matrix();
        private final float[] matrixVals = new float[9];
        private RuntimeShader liquidShader;
        private boolean liquidShaderFailed;
        private long boundBackdropKey = -1L;
        private float rimR, rimG, rimB;
        private int lastRimSeed = -1;
        private int liquidAlpha = 255;
        private int lastW = -1, lastH = -1;
        private int lastFillMode = -1;
        private int lastStyle = -1;
        private int lastEffSeed = -1;
        private int lastOpacity = -1;
        private boolean lastFrostedFill = true;
        private int cachedTintTopArgb;
        private int cachedTintBotArgb;
        private final Paint basicBlurPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Matrix basicBlurMatrix = new Matrix();
        private Bitmap localBlurBmp;
        private BitmapShader localBlurShader;
        private final Paint crystalSharpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Matrix crystalSharpMatrix = new Matrix();
        private Bitmap localSharpBmp;
        private BitmapShader localSharpShader;
        private int lastBlurFilterStyle = -1;
        private int lastBlurFilterOpacity = -1;
        private ColorFilter cachedBlurFilter;
        private final float[] transformOut = new float[4];
        private final RectF localCacheRect = new RectF();
        private RenderNode panelCacheNode;
        private boolean cacheNodeReady;
        private int cacheW = -1, cacheH = -1, cacheRadKey = -1;
        private long cacheBgKey = -2L;
        private int cacheTx = Integer.MIN_VALUE, cacheTy = Integer.MIN_VALUE;
        private int cacheSx = -1, cacheSy = -1, cacheStateBits = -1, cacheSeed = -1;
        private int prevFrameTx = Integer.MIN_VALUE, prevFrameTy = Integer.MIN_VALUE;
        private int prevFrameSx = -1, prevFrameSy = -1;
        boolean useRestingCoords;
        boolean suppressDraw;

        PanelDrawable(View host, float density, float cornerRadiusPx, boolean smoked, int seedRgb,
                      boolean overSharpBackdrop, boolean richInteriorTint) {
            this.hostRef = host != null ? new WeakReference<>(host) : null;
            this.density = density;
            this.cornerRadiusPx = cornerRadiusPx;
            this.smoked = smoked;
            this.seedRgb = seedRgb & 0x00FFFFFF;
            this.overSharpBackdrop = overSharpBackdrop;
            this.richInteriorTint = richInteriorTint;
            updateRimRgb();

            if (host != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this.liquidShader = acquireLiquidShader();
                if (this.liquidShader == null) this.liquidShaderFailed = true;
                host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) {
                        if (liquidShader == null && !liquidShaderFailed) {
                            liquidShader = acquireLiquidShader();
                            boundBackdropKey = -1L;
                            if (liquidShader == null) liquidShaderFailed = true;
                        }
                    }
                    @Override public void onViewDetachedFromWindow(View v) {
                        RuntimeShader s = liquidShader;
                        if (s != null) {
                            liquidShader = null;
                            boundBackdropKey = -1L;
                            liquidPaint.setShader(null);
                            recycleLiquidShader(s);
                        }
                        if (panelCacheNode != null) {
                            panelCacheNode.setUseCompositingLayer(false, null);
                            panelCacheNode.discardDisplayList();
                            panelCacheNode = null;
                            cacheNodeReady = false;
                        }
                        localBlurBmp = null;
                        localBlurShader = null;
                        basicBlurPaint.setShader(null);
                        localSharpBmp = null;
                        localSharpShader = null;
                        crystalSharpPaint.setShader(null);
                    }
                });
            }

            outerShadowBorder.setStyle(Paint.Style.STROKE);
            outerShadowBorder.setStrokeWidth(0.85f * density);
            outerShadowBorder.setColor(0x36000000);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(1.25f * density);
        }

        private void updateRimRgb() {
            int eff = effectivePanelSeed(this.seedRgb);
            if (eff == lastRimSeed) return;
            lastRimSeed = eff;
            int rimTint = tonalRimTint(eff);
            this.rimR = ((rimTint >> 16) & 0xFF) / 255f;
            this.rimG = ((rimTint >> 8) & 0xFF) / 255f;
            this.rimB = (rimTint & 0xFF) / 255f;
        }

        void setOverSharpBackdrop(boolean overSharpBackdrop) {
            if (this.overSharpBackdrop == overSharpBackdrop) return;
            this.overSharpBackdrop = overSharpBackdrop;
            this.lastW = -1;
            invalidateSelf();
        }

        void updateConfig(float radiusPx, boolean smoked, int seedRgb, boolean overSharpBackdrop, boolean richInteriorTint) {
            this.cornerRadiusPx = radiusPx;
            this.smoked = smoked;
            this.seedRgb = seedRgb & 0x00FFFFFF;
            this.overSharpBackdrop = overSharpBackdrop;
            this.richInteriorTint = richInteriorTint;
            this.lastRimSeed = -1;
            updateRimRgb();
            this.lastW = -1;
            invalidateSelf();
        }

        private void ensureShaders(RectF r, int fillMode) {
            int w = Math.round(r.width());
            int h = Math.round(r.height());
            int style = activeGlassStyle;
            int effSeed = effectivePanelSeed(seedRgb);
            int op = glassOpacity;
            boolean frostedFill = glassFrostedFillEnabled;
            if (w == lastW && h == lastH && fillMode == lastFillMode && style == lastStyle
                    && effSeed == lastEffSeed && op == lastOpacity && frostedFill == lastFrostedFill) return;
            lastW = w;
            lastH = h;
            lastFillMode = fillMode;
            lastStyle = style;
            lastEffSeed = effSeed;
            lastOpacity = op;
            lastFrostedFill = frostedFill;

            int[] cols = panelGlassColorsForOpacity(style, effSeed, fillMode == 2, fillMode == 1, op, frostedFill);
            cachedTintTopArgb = cols[0];
            cachedTintBotArgb = cols[2];
            // Clean, uniform vertical glass gradient across all styles (no diagonal corner glare triangle).
            fillPaint.setShader(new LinearGradient(
                    r.left, r.top, r.left, r.bottom,
                    new int[]{cols[0], cols[1], cols[2]},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));

            if (style == STYLE_FROST) {
                outerShadowBorder.setColor(0x280F172A);
                rimPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xE6FFFFFF, 0x52FFFFFF, 0x220F172A, 0x380F172A},
                        new float[]{0f, 0.34f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            } else {
                outerShadowBorder.setColor(0x36000000);
                int bounce = tonalRimTint(effSeed);
                int topSpec = style == STYLE_OBSIDIAN ? 0x62FFFFFF
                        : (style == STYLE_LIQUID_CLEAR ? 0x8AFFFFFF : 0x76FFFFFF);
                rimPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{topSpec, 0x22FFFFFF, 0x18FFFFFF, (0x44 << 24) | bounce},
                        new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            }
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
                    | Math.round(ab + (bb - ab) * t);
        }

        private RefractionBackdrop resolveBackdrop(View host) {
            if (host == null || !host.isAttachedToWindow()) return null;
            RefractionBackdrop nested = findNestedBackdropFor(host);
            RefractionBackdrop bg = nested != null ? nested : activeBackdrop;
            if (bg == null || bg.sharp.isRecycled() || bg.blur.isRecycled()) return null;
            return bg;
        }

        private void computeScreenTransform(View host, RefractionBackdrop bg, float[] out) {
            View rootView = host.getRootView();
            rootView.getLocationOnScreen(scrLoc);
            int winOffX = scrLoc[0];
            int winOffY = scrLoc[1];
            if (winOffX == 0 && winOffY == 0
                    && rootView.getLayoutParams() instanceof WindowManager.LayoutParams) {
                WindowManager.LayoutParams wlp = (WindowManager.LayoutParams) rootView.getLayoutParams();
                int rw = rootView.getWidth();
                int rh = rootView.getHeight();
                int sw = bg.screenW;
                int sh = bg.screenH;
                if (rw > 0 && rh > 0 && sw > 0 && sh > 0 && (rw < sw - 2 || rh < sh - 2)) {
                    boolean subWindow = wlp.type >= WindowManager.LayoutParams.FIRST_SUB_WINDOW;
                    int rawGravity = wlp.gravity == Gravity.NO_GRAVITY
                            ? (subWindow ? (Gravity.TOP | Gravity.START) : Gravity.CENTER)
                            : wlp.gravity;
                    int g = Gravity.getAbsoluteGravity(rawGravity, rootView.getLayoutDirection());
                    int hg = g & Gravity.HORIZONTAL_GRAVITY_MASK;
                    int vg = g & Gravity.VERTICAL_GRAVITY_MASK;
                    if (hg == Gravity.RIGHT) {
                        winOffX = sw - rw - wlp.x;
                    } else if (hg == Gravity.CENTER_HORIZONTAL || (!subWindow && hg == 0)) {
                        winOffX = (sw - rw) / 2 + wlp.x;
                    } else {
                        winOffX = wlp.x;
                    }
                    if (vg == Gravity.BOTTOM) {
                        winOffY = sh - rh - wlp.y;
                    } else if (vg == Gravity.CENTER_VERTICAL || (!subWindow && vg == 0)) {
                        winOffY = (sh - rh) / 2 + wlp.y;
                    } else {
                        winOffY = wlp.y;
                    }
                }
            }
            if (useRestingCoords) {
                float rx = winOffX;
                float ry = winOffY;
                View cur = host;
                while (cur != null && cur != rootView) {
                    rx += cur.getLeft() - cur.getScrollX();
                    ry += cur.getTop() - cur.getScrollY();
                    ViewParent p = cur.getParent();
                    cur = p instanceof View ? (View) p : null;
                }
                out[0] = rx;
                out[1] = ry;
                out[2] = 1f;
                out[3] = 1f;
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                rootMatrix.reset();
                rootView.transformMatrixToGlobal(rootMatrix);
                rootMatrix.getValues(rootMatrixVals);
                tempMatrix.reset();
                host.transformMatrixToGlobal(tempMatrix);
                tempMatrix.getValues(matrixVals);
                out[0] = (matrixVals[Matrix.MTRANS_X] - rootMatrixVals[Matrix.MTRANS_X]) + winOffX;
                out[1] = (matrixVals[Matrix.MTRANS_Y] - rootMatrixVals[Matrix.MTRANS_Y]) + winOffY;
                out[2] = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_X]));
                out[3] = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_Y]));
            } else {
                // API 28 (Android 9) fallback: transformMatrixToGlobal was added in API 29.
                host.getLocationOnScreen(hostWinLoc);
                float sx = 1f;
                float sy = 1f;
                View cur = host;
                while (cur != null) {
                    sx *= cur.getScaleX();
                    sy *= cur.getScaleY();
                    ViewParent p = cur.getParent();
                    cur = p instanceof View ? (View) p : null;
                }
                out[0] = hostWinLoc[0];
                out[1] = hostWinLoc[1];
                out[2] = Math.max(0.05f, Math.abs(sx));
                out[3] = Math.max(0.05f, Math.abs(sy));
            }
        }

        private boolean drawLiquidGlass(Canvas canvas, RectF r, float rad, boolean interiorBlurOnly,
                                        boolean drewInteriorBlur, float interiorBlurRatio) {
            if (!liquidOpticsEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || liquidShaderFailed) return false;
            View host = hostRef != null ? hostRef.get() : null;
            RefractionBackdrop bg = resolveBackdrop(host);
            if (bg == null) return false;

            if (liquidShader == null) {
                liquidShader = acquireLiquidShader();
                boundBackdropKey = -1L;
                if (liquidShader == null) {
                    liquidShaderFailed = true;
                    return false;
                }
            }

            computeScreenTransform(host, bg, transformOut);
            float originX = transformOut[0];
            float originY = transformOut[1];
            float scaleX = transformOut[2];
            float scaleY = transformOut[3];

            fillPaint.setDither(true);
            rimPaint.setDither(true);
            float w = r.width();
            float h = r.height();
            boolean optical = liquidOpticsEnabled;
            float bezel = Math.min((optical ? 27.5f : 20.5f) * density, Math.min(w, h) * 0.27f);
            float refract = Math.min((optical ? 50f : 31f) * density, bezel * 1.95f);
            float chromatic = (optical ? 4.4f : 2.4f) * density;

            updateRimRgb();
            long bgKey = bg.shaderStateKey();
            if (boundBackdropKey != bgKey) {
                liquidShader.setInputShader("uSharp", bg.sharpShader);
                liquidShader.setInputShader("uBlur", bg.blurShader);
                boundBackdropKey = bgKey;
            }
            liquidShader.setFloatUniform("uPanelSize", w, h);
            liquidShader.setFloatUniform("uScreenOrigin", originX, originY);
            liquidShader.setFloatUniform("uScreenScale", scaleX, scaleY);
            liquidShader.setFloatUniform("uRadius", rad);
            liquidShader.setFloatUniform("uBezel", bezel);
            liquidShader.setFloatUniform("uRefract", refract);
            liquidShader.setFloatUniform("uChromatic", chromatic);
            boolean crystalSurface = activeGlassStyle == STYLE_LIQUID_CLEAR;
            boolean backdropIsBlurred = isNestedBackdrop(bg)
                    ? nestedMenuBlurEnabled
                    : (!overSharpBackdrop && bg.overHome);
            float effectiveBlurAmt = drewInteriorBlur
                    ? Math.max(0f, Math.min(1f, interiorBlurRatio))
                    : (backdropIsBlurred ? 1.0f : 0.0f);
            float effectiveInteriorDim = drewInteriorBlur
                    ? interiorDimForStyle(activeGlassStyle, glassOpacity)
                    : (backdropIsBlurred ? backdropVeilDimForStyle(activeGlassStyle) : (isLightGlass() ? 0.0f : 1.0f));
            float edgeClarity = interiorBlurOnly ? 0.0f
                    : (optical ? (crystalSurface ? 0.92f : 0.90f) : 0.16f);
            liquidShader.setFloatUniform("uEdgeClarity", edgeClarity);
            liquidShader.setFloatUniform("uInteriorFill", interiorBlurOnly ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uLiquidMode", optical ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uCrystalSurface", crystalSurface ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uSurfaceLight", isLightGlass() ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uInteriorDim", effectiveInteriorDim);
            liquidShader.setFloatUniform("uRimTint", rimR, rimG, rimB);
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
            liquidShader.setFloatUniform("uFrostedInterior", effectiveBlurAmt);
            liquidShader.setFloatUniform("uWobble", 0.0f);
            liquidShader.setFloatUniform("uPhase", 0.0f);

            liquidPaint.setShader(null);
            liquidPaint.setShader(liquidShader);
            liquidPaint.setAlpha(liquidAlpha);
            if (interiorBlurOnly) {
                canvas.drawRect(r, liquidPaint);
            } else {
                drawBezelRing(canvas, r.left, r.top, r.right, r.bottom, rad, bezel, liquidPaint);
            }
            return true;
        }

        @Override
        public void draw(Canvas canvas) {
            if (suppressDraw) return;
            Rect b = getBounds();
            if (b.isEmpty()) return;
            rect.set(b);
            float rad = effectiveRadiusPx(Math.min(cornerRadiusPx, Math.min(rect.width(), rect.height()) * 0.5f));

            View host = hostRef != null ? hostRef.get() : null;
            RefractionBackdrop resolvedBg = resolveBackdrop(host);

            int w = b.width();
            int h = b.height();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()
                    && w > 0 && h > 0 && w <= 4096 && h <= 4096) {
                long bgKey = resolvedBg != null ? resolvedBg.shaderStateKey() : -1L;
                int txKey = 0, tyKey = 0, sxKey = 1000, syKey = 1000;
                if (host != null && resolvedBg != null) {
                    computeScreenTransform(host, resolvedBg, transformOut);
                    txKey = Math.round(transformOut[0] * 4f);
                    tyKey = Math.round(transformOut[1] * 4f);
                    sxKey = Math.round(transformOut[2] * 1000f);
                    syKey = Math.round(transformOut[3] * 1000f);
                }
                boolean settled = (txKey == prevFrameTx && tyKey == prevFrameTy
                        && sxKey == prevFrameSx && syKey == prevFrameSy);
                prevFrameTx = txKey;
                prevFrameTy = tyKey;
                prevFrameSx = sxKey;
                prevFrameSy = syKey;

                if (settled) {
                    boolean isNestedOverSharp = resolvedBg != null && isNestedBackdrop(resolvedBg) && !nestedMenuBlurEnabled;
                    int radKey = Math.round(rad * 4f);
                    int seedKey = effectivePanelSeed(this.seedRgb);
                    int stateBits = (activeGlassStyle & 0xF)
                            | ((glassOpacity & 0xFF) << 4)
                            | (glassFrostedFillEnabled ? (1 << 12) : 0)
                            | (sharpCornersEnabled ? (1 << 13) : 0)
                            | (liquidOpticsEnabled ? (1 << 14) : 0)
                            | (nestedMenuBlurEnabled ? (1 << 15) : 0)
                            | (overSharpBackdrop ? (1 << 16) : 0)
                            | (isNestedOverSharp ? (1 << 17) : 0)
                            | (smoked ? (1 << 18) : 0)
                            | (richInteriorTint ? (1 << 19) : 0)
                            | ((liquidAlpha & 0xFF) << 20);
                    boolean hit = cacheNodeReady && panelCacheNode != null
                            && panelCacheNode.hasDisplayList()
                            && w == cacheW && h == cacheH && radKey == cacheRadKey && bgKey == cacheBgKey
                            && txKey == cacheTx && tyKey == cacheTy && sxKey == cacheSx && syKey == cacheSy
                            && stateBits == cacheStateBits && seedKey == cacheSeed;
                    if (!hit) {
                        if (panelCacheNode == null) {
                            panelCacheNode = new RenderNode("glasskit-panel-cache");
                        }
                        panelCacheNode.setPosition(0, 0, w, h);
                        panelCacheNode.setUseCompositingLayer(true, null);
                        localCacheRect.set(0f, 0f, w, h);
                        RecordingCanvas rc = panelCacheNode.beginRecording(w, h);
                        drawDirect(rc, localCacheRect, rad, host, resolvedBg);
                        panelCacheNode.endRecording();
                        cacheW = w;
                        cacheH = h;
                        cacheRadKey = radKey;
                        cacheBgKey = bgKey;
                        cacheTx = txKey;
                        cacheTy = tyKey;
                        cacheSx = sxKey;
                        cacheSy = syKey;
                        cacheStateBits = stateBits;
                        cacheSeed = seedKey;
                        cacheNodeReady = true;
                    }
                    if (b.left != 0 || b.top != 0) {
                        int save = canvas.save();
                        canvas.translate(b.left, b.top);
                        canvas.drawRenderNode(panelCacheNode);
                        canvas.restoreToCount(save);
                    } else {
                        canvas.drawRenderNode(panelCacheNode);
                    }
                    return;
                }
            }
            drawDirect(canvas, rect, rad, host, resolvedBg);
        }

        private ColorFilter blurFilterForStyle(int style, int opacity) {
            if (style == lastBlurFilterStyle && opacity == lastBlurFilterOpacity) return cachedBlurFilter;
            lastBlurFilterStyle = style;
            lastBlurFilterOpacity = opacity;
            cachedBlurFilter = createBackdropFilter(style, opacity);
            return cachedBlurFilter;
        }

        private void drawDirect(Canvas canvas, RectF drawRect, float rad, View host, RefractionBackdrop resolvedBg) {
            // Unified with Launcher: respect glassFrostedFillEnabled, global glassOpacity (30..100%),
            // liquidOpticsEnabled, and sharpCornersEnabled! Dedicated per-panel BitmapShader draws the
            // interior (~1.5 ms vs ~22 ms AGSL) while full AGSL prism optics shade the curved bezel rim below.
            boolean frostedFill = glassFrostedFillEnabled;
            boolean isNestedOverSharp = resolvedBg != null && isNestedBackdrop(resolvedBg) && !nestedMenuBlurEnabled;
            boolean overExternalApp = resolvedBg != null && !resolvedBg.overHome;
            boolean needInteriorBlur = frostedFill;
            boolean drewInteriorBlur = false;
            float interiorBlurRatio = 0f;
            if (needInteriorBlur && host != null && resolvedBg != null && !resolvedBg.blur.isRecycled()) {
                if (localBlurBmp != resolvedBg.blur || localBlurShader == null) {
                    localBlurBmp = resolvedBg.blur;
                    localBlurShader = new BitmapShader(resolvedBg.blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        localBlurShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    }
                    basicBlurPaint.setShader(localBlurShader);
                }
                computeScreenTransform(host, resolvedBg, transformOut);
                float sx = resolvedBg.screenW / (float) Math.max(1, resolvedBg.blur.getWidth());
                float sy = resolvedBg.screenH / (float) Math.max(1, resolvedBg.blur.getHeight());
                float invSx = 1f / Math.max(0.05f, transformOut[2]);
                float invSy = 1f / Math.max(0.05f, transformOut[3]);
                basicBlurMatrix.reset();
                basicBlurMatrix.setScale(sx, sy);
                resolvedBg.applyMotionPost(basicBlurMatrix, resolvedBg.screenW, resolvedBg.screenH);
                basicBlurMatrix.postTranslate(-transformOut[0], -transformOut[1]);
                basicBlurMatrix.postScale(invSx, invSy);
                localBlurShader.setLocalMatrix(basicBlurMatrix);
                basicBlurPaint.setColorFilter(liquidOpticsEnabled ? blurFilterForStyle(activeGlassStyle, glassOpacity) : null);
                basicBlurPaint.setAlpha(Math.max(0, Math.min(255, liquidAlpha)));
                canvas.drawRoundRect(drawRect, rad, rad, basicBlurPaint);
                boolean nestedOrExternal = isNestedBackdrop(resolvedBg) || overExternalApp;
                int sharpCrystalAlpha = liquidOpticsEnabled
                        ? panelInteriorSharpAlpha(activeGlassStyle, glassOpacity, nestedOrExternal) : 0;
                if (sharpCrystalAlpha > 0 && !resolvedBg.sharp.isRecycled()) {
                    if (localSharpBmp != resolvedBg.sharp || localSharpShader == null) {
                        localSharpBmp = resolvedBg.sharp;
                        localSharpShader = new BitmapShader(resolvedBg.sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            localSharpShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                        crystalSharpPaint.setShader(localSharpShader);
                    }
                    float ssx = resolvedBg.screenW / (float) Math.max(1, resolvedBg.sharp.getWidth());
                    float ssy = resolvedBg.screenH / (float) Math.max(1, resolvedBg.sharp.getHeight());
                    crystalSharpMatrix.reset();
                    crystalSharpMatrix.setScale(ssx, ssy);
                    resolvedBg.applyMotionPost(crystalSharpMatrix, resolvedBg.screenW, resolvedBg.screenH);
                    crystalSharpMatrix.postTranslate(-transformOut[0], -transformOut[1]);
                    crystalSharpMatrix.postScale(invSx, invSy);
                    localSharpShader.setLocalMatrix(crystalSharpMatrix);
                    crystalSharpPaint.setColorFilter(blurFilterForStyle(activeGlassStyle, glassOpacity));
                    crystalSharpPaint.setAlpha(Math.max(0, Math.min(255, Math.round(sharpCrystalAlpha * (liquidAlpha / 255f)))));
                    canvas.drawRoundRect(drawRect, rad, rad, crystalSharpPaint);
                    interiorBlurRatio = 1.0f - (sharpCrystalAlpha / 255f);
                } else {
                    interiorBlurRatio = 1.0f;
                }
                drewInteriorBlur = true;
            }

            // Layer 1: Unified Material 3 Expressive translucent/solid glass body (clean uniform vertical gradient).
            int fillMode = (smoked || (!liquidOpticsEnabled && !drewInteriorBlur)
                    || (needInteriorBlur && !drewInteriorBlur))
                    ? 2 : ((richInteriorTint || isNestedOverSharp || (!frostedFill && overSharpBackdrop)) ? 1 : 0);
            ensureShaders(drawRect, fillMode);
            canvas.drawRoundRect(drawRect, rad, rad, fillPaint);

            // Layer 2: Real-time Liquid Glass rim refraction + chromatic dispersion + Fresnel specular!
            if (drawLiquidGlass(canvas, drawRect, rad, false, drewInteriorBlur, interiorBlurRatio)) return;

            float halfOuter = outerShadowBorder.getStrokeWidth() * 0.5f;
            insetRect.set(drawRect.left + halfOuter, drawRect.top + halfOuter, drawRect.right - halfOuter, drawRect.bottom - halfOuter);
            canvas.drawRoundRect(insetRect, Math.max(0f, rad - halfOuter), Math.max(0f, rad - halfOuter), outerShadowBorder);

            float halfRim = rimPaint.getStrokeWidth() * 0.5f + halfOuter;
            insetRect.set(drawRect.left + halfRim, drawRect.top + halfRim, drawRect.right - halfRim, drawRect.bottom - halfRim);
            canvas.drawRoundRect(insetRect, Math.max(0f, rad - halfRim), Math.max(0f, rad - halfRim), rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            liquidAlpha = alpha;
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); invalidateSelf(); }
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---- Zero-dependency living wobbly Fresnel focus ring & damped spring controller -------------

    static final class FocusRing {
        private final FrameLayout host;
        private final View scope;
        private final float density;
        private final WobblyRingView glass;
        private final Rect workRect = new Rect();
        private View currentTarget;
        private boolean shown;
        private boolean attached;

        // Pure-Java damped harmonic spring (matches SpringForce stiffness=310, dampingRatio=0.68).
        private float posX, posY, targetX, targetY, velX, velY;
        private boolean springing;
        private long lastSpringNs;
        private final Runnable springTick = this::stepSpring;

        private final ViewTreeObserver.OnGlobalFocusChangeListener focusListener = this::onFocusChanged;
        private final ViewTreeObserver.OnScrollChangedListener scrollListener = this::onScrollChanged;
        private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::onGlobalLayout;

        FocusRing(FrameLayout host, View scope, float density) {
            this.host = host;
            this.scope = scope;
            this.density = density;
            host.setClipChildren(false);
            host.setClipToPadding(false);
            clipScrollContainers(scope);

            glass = new WobblyRingView(host.getContext());
            glass.setLightSurface(isLightGlass());
            glass.setAlpha(0f);
            glass.setFocusable(false);
            glass.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            host.addView(glass, new FrameLayout.LayoutParams(10, 10));

            host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { bind(); snapInitial(); }
                @Override public void onViewDetachedFromWindow(View v) { unbind(); }
            });
            if (host.isAttachedToWindow()) {
                bind();
                snapInitial();
            }
        }

        void setRenderEffect(RenderEffect effect) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                glass.setRenderEffect(effect);
            }
        }

        private void snapInitial() {
            host.post(() -> {
                View now = scope.findFocus();
                if (now != null && now != glass && isDescendantOf(now, scope)) moveTo(now, false);
            });
        }

        private void bind() {
            clipScrollContainers(scope);
            if (attached) return;
            ViewTreeObserver vto = host.getViewTreeObserver();
            if (!vto.isAlive()) return;
            attached = true;
            vto.addOnGlobalFocusChangeListener(focusListener);
            vto.addOnScrollChangedListener(scrollListener);
            vto.addOnGlobalLayoutListener(layoutListener);
        }

        private void unbind() {
            if (!attached) return;
            attached = false;
            stopSpring();
            glass.resetMotion();
            ViewTreeObserver vto = host.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnGlobalFocusChangeListener(focusListener);
                vto.removeOnScrollChangedListener(scrollListener);
                vto.removeOnGlobalLayoutListener(layoutListener);
            }
        }

        private void onFocusChanged(View oldF, View newF) {
            if (newF != null && newF != glass && isDescendantOf(newF, scope)) {
                noteAddonInteraction();
                moveTo(newF, true);
            } else if (newF == null || !isDescendantOf(newF, scope)) {
                hide();
            }
        }

        private void onScrollChanged() {
            if (shown && currentTarget != null && currentTarget.isAttachedToWindow()) {
                noteAddonInteraction();
                snapForScroll(currentTarget);
            }
        }

        private void onGlobalLayout() {
            if (currentTarget != null && currentTarget.isAttachedToWindow() && currentTarget.isFocused()) {
                if (!shown) moveTo(currentTarget, false);
                else snapForScroll(currentTarget);
            }
        }

        void refreshStyle() {
            glass.setLightSurface(isLightGlass());
            glass.invalidate();
        }

        void refresh() {
            glass.setLightSurface(isLightGlass());
            View f = scope.findFocus();
            if (f != null && f != glass && isDescendantOf(f, scope)) {
                moveTo(f, false);
            }
        }

        void hide() {
            currentTarget = null;
            if (!shown) return;
            shown = false;
            stopSpring();
            glass.resetMotion();
            glass.animate().cancel();
            if (animationsEnabled) {
                glass.animate().alpha(0f).setDuration(140L).start();
            } else {
                glass.setAlpha(0f);
            }
        }

        void moveTo(View target, boolean animate) {
            currentTarget = target;
            if (target.getWidth() <= 0 || target.getHeight() <= 0) {
                target.post(() -> {
                    if (target.isFocused() && target.getWidth() > 0 && target.isAttachedToWindow()) {
                        moveTo(target, animate);
                    }
                });
                return;
            }
            if (!locateInHost(host, target, workRect)) return;

            Spec spec = readSpec(target);
            float effScale = animationsEnabled ? spec.scale : 1f;
            float effLift = animationsEnabled ? spec.liftDp * density : 0f;
            float pad = INSET_DP * density;
            float targetW = workRect.width() * effScale;
            float targetH = workRect.height() * effScale;
            int gw = Math.round(targetW + 2f * pad);
            int gh = Math.round(targetH + 2f * pad);
            float radiusPx = resolveRadiusPx(spec, effScale, targetW, targetH, density);

            ViewGroup.LayoutParams lp = glass.getLayoutParams();
            if (lp.width != gw || lp.height != gh) {
                lp.width = gw;
                lp.height = gh;
                glass.setLayoutParams(lp);
            }
            glass.setLightSurface(isLightGlass());
            glass.setRadius(radiusPx);
            glass.setAccent(spec.accent);

            float x = workRect.exactCenterX() - gw / 2f;
            float y = workRect.exactCenterY() - gh / 2f - effLift;

            if (!shown || !animate || !animationsEnabled) {
                stopSpring();
                glass.resetMotion();
                posX = targetX = x;
                posY = targetY = y;
                glass.setTranslationX(x);
                glass.setTranslationY(y);
                glass.animate().cancel();
                if (!shown && animationsEnabled) glass.animate().alpha(1f).setDuration(150L).start();
                else glass.setAlpha(1f);
                shown = true;
            } else {
                glass.animate().cancel();
                glass.setAlpha(1f);
                glass.onJump(x - posX, y - posY);
                targetX = x;
                targetY = y;
                startSpring();
            }
        }

        private void snapForScroll(View target) {
            if (target.getWidth() <= 0 || target.getHeight() <= 0) return;
            if (!locateInHost(host, target, workRect)) return;
            Spec spec = readSpec(target);
            float effScale = animationsEnabled ? spec.scale : 1f;
            float effLift = animationsEnabled ? spec.liftDp * density : 0f;
            float pad = INSET_DP * density;
            float targetW = workRect.width() * effScale;
            float targetH = workRect.height() * effScale;
            int gw = Math.round(targetW + 2f * pad);
            int gh = Math.round(targetH + 2f * pad);
            ViewGroup.LayoutParams lp = glass.getLayoutParams();
            if (lp.width != gw || lp.height != gh) {
                lp.width = gw;
                lp.height = gh;
                glass.setLayoutParams(lp);
            }
            glass.setRadius(resolveRadiusPx(spec, effScale, targetW, targetH, density));
            glass.setAccent(spec.accent);
            float x = workRect.exactCenterX() - gw / 2f;
            float y = workRect.exactCenterY() - gh / 2f - effLift;
            targetX = x;
            targetY = y;
            if (!springing) {
                posX = x;
                posY = y;
                glass.setTranslationX(x);
                glass.setTranslationY(y);
            }
        }

        private void startSpring() {
            if (!springing) {
                springing = true;
                lastSpringNs = System.nanoTime();
                glass.postOnAnimation(springTick);
            }
        }

        private void stopSpring() {
            springing = false;
            velX = velY = 0f;
            glass.removeCallbacks(springTick);
        }

        private void stepSpring() {
            if (!springing) return;
            long nowNs = System.nanoTime();
            float defaultDt = 1f / displayRefreshRate(glass);
            float dt = lastSpringNs == 0L ? defaultDt : clamp((nowNs - lastSpringNs) * 1e-9f, 0.001f, 0.05f);
            lastSpringNs = nowNs;

            // Sub-stepped symplectic Euler (stiffness=310, dampingRatio=0.68) — identical feel across 50-240 Hz.
            final float k = 310f;
            final float c = 23.95f;
            float remaining = dt;
            while (remaining > 0f) {
                float step = Math.min(remaining, 0.004f);
                float ax = k * (targetX - posX) - c * velX;
                float ay = k * (targetY - posY) - c * velY;
                velX += ax * step;
                velY += ay * step;
                posX += velX * step;
                posY += velY * step;
                remaining -= step;
            }

            glass.setTranslationX(posX);
            glass.setTranslationY(posY);
            glass.setVelocity(velX, velY);

            if (Math.abs(targetX - posX) < 0.35f && Math.abs(targetY - posY) < 0.35f
                    && Math.abs(velX) < 4f && Math.abs(velY) < 4f) {
                posX = targetX;
                posY = targetY;
                velX = velY = 0f;
                springing = false;
                glass.setTranslationX(posX);
                glass.setTranslationY(posY);
                glass.setVelocity(0f, 0f);
            } else {
                glass.postOnAnimation(springTick);
            }
        }

        private static Spec readSpec(View v) {
            Spec s = SPECS.get(v);
            if (s != null) return s;
            return v instanceof EditText ? EDIT_TEXT_SPEC : DEFAULT_SPEC;
        }

        private static float resolveRadiusPx(Spec spec, float effScale, float scaledW, float scaledH, float density) {
            if (sharpCornersEnabled) return 0f;
            float halfMin = Math.min(scaledW, scaledH) * 0.5f;
            if (spec.radiusDp >= 0f) {
                return Math.min(halfMin, spec.radiusDp * density * effScale);
            }
            if (spec.radiusDp == RADIUS_CAPSULE) return halfMin;
            if (Math.abs(scaledW - scaledH) <= 2f * density || scaledH <= 54f * density) return halfMin;
            return Math.min(halfMin, 16f * density);
        }

        private static boolean locateInHost(View host, View target, Rect out) {
            float x = 0f, y = 0f;
            View cur = target;
            while (cur != null && cur != host) {
                x += cur.getLeft();
                y += cur.getTop();
                if (cur != target) {
                    x += cur.getTranslationX();
                    y += cur.getTranslationY();
                }
                ViewParent p = cur.getParent();
                if (!(p instanceof View)) return false;
                cur = (View) p;
                x -= cur.getScrollX();
                y -= cur.getScrollY();
            }
            if (cur != host) return false;
            int ix = Math.round(x);
            int iy = Math.round(y);
            out.set(ix, iy, ix + target.getWidth(), iy + target.getHeight());
            return true;
        }

        private static boolean isDescendantOf(View view, View ancestor) {
            View cur = view;
            while (cur != null) {
                if (cur == ancestor) return true;
                ViewParent p = cur.getParent();
                cur = p instanceof View ? (View) p : null;
            }
            return false;
        }
    }

    /** Exact optical Fresnel liquid-glass ring matching the launcher's GlassView (with pre-baked half-res GLOW_CACHE). */
    private static final class WobblyRingView extends View {
        private static final LinkedHashMap<String, Bitmap> GLOW_CACHE =
                new LinkedHashMap<String, Bitmap>(24, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                        return size() > 24;
                    }
                };

        private final Paint flightFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint clearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowBmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint contrastRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerCaustic = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF rect = new RectF();
        private final RectF workRect = new RectF();
        private final Path cardPath = new Path();
        private final float density;
        private float radius;
        private int primaryRgb = 0xEAF0FA;
        private int secondaryRgb = 0xDCE6F7;
        private int rawAccentArgb;
        private boolean accented;
        private boolean lightSurface;
        private int auraBaseAlpha = 0x5A;
        private int haloBaseAlpha = 0x42;
        private boolean shadersDirty = true;

        private Bitmap currentGlowBmp;
        private int cachedGlowW = -1, cachedGlowH = -1, cachedGlowR = -1;
        private int cachedGlowP, cachedGlowS, cachedGlowStyle;

        private boolean animActive;
        private float rawVx, rawVy, smoothVx, smoothVy;
        private float wobX, wobY, wobVx, wobVy, wavePhase, energy;
        private long lastFrameNs;
        private float frameE, frameSx, frameSy, frameCx, frameCy;
        private float frameBiasX, frameBiasY;
        private float frameTopDip, frameBotDip, frameLeftDip, frameRightDip;

        WobblyRingView(Context ctx) {
            super(ctx);
            density = ctx.getResources().getDisplayMetrics().density;
            radius = 16f * density;

            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(0x36000000);
            shadowPaint.setMaskFilter(new BlurMaskFilter(8.5f * density, BlurMaskFilter.Blur.NORMAL));

            auraPaint.setStyle(Paint.Style.STROKE);
            auraPaint.setStrokeWidth(6.5f * density);
            auraPaint.setMaskFilter(new BlurMaskFilter(11.5f * density, BlurMaskFilter.Blur.NORMAL));

            haloPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStrokeWidth(2.6f * density);
            haloPaint.setMaskFilter(new BlurMaskFilter(3.6f * density, BlurMaskFilter.Blur.NORMAL));

            clearPaint.setStyle(Paint.Style.FILL);
            clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));

            contrastRim.setStyle(Paint.Style.STROKE);
            contrastRim.setStrokeWidth(0.8f * density);
            contrastRim.setColor(0x2E000000);

            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(2.15f * density);
            rim.setColor(0xF5FFFFFF);

            innerCaustic.setStyle(Paint.Style.STROKE);
            innerCaustic.setStrokeWidth(0.9f * density);
        }

        void setVelocity(float vx, float vy) {
            rawVx = vx;
            rawVy = vy;
            if (Math.abs(vx) > 12f || Math.abs(vy) > 12f) wakeLiquid();
        }

        void onJump(float dxPx, float dyPx) {
            float norm = Math.max(1f, 200f * density);
            float jx = clamp(dxPx / norm, -1.25f, 1.25f);
            float jy = clamp(dyPx / norm, -1.25f, 1.25f);
            if (Math.abs(jx) < 0.04f && Math.abs(jy) < 0.04f) return;
            wobVx += jx * 7.5f;
            wobVy += jy * 7.5f;
            smoothVx += jx * 0.35f;
            smoothVy += jy * 0.35f;
            wakeLiquid();
        }

        void resetMotion() {
            rawVx = rawVy = smoothVx = smoothVy = wobX = wobY = wobVx = wobVy = energy = 0f;
            if (animActive) {
                animActive = false;
                invalidate();
            }
        }

        private void wakeLiquid() {
            if (!animActive) {
                animActive = true;
                lastFrameNs = System.nanoTime();
                postInvalidateOnAnimation();
            }
        }

        void setLightSurface(boolean light) {
            // Keep the luminous Liquid Glass focus ring unified across all glass styles (incl. low-opacity Frost).
            if (!lightSurface) return;
            lightSurface = false;
            recomputeAccentColors(true);
        }

        void setAccent(int argb) {
            rawAccentArgb = argb;
            recomputeAccentColors(false);
        }

        private void recomputeAccentColors(boolean forceDirty) {
            int nextP, nextS, nextA, nextH;
            boolean nextAcc;
            if (lightSurface) {
                if (rawAccentArgb == 0) {
                    nextP = 0x1E293B;
                    nextS = 0x334155;
                    nextAcc = false;
                    nextA = 0x48;
                    nextH = 0x40;
                } else {
                    nextP = refineLightFocusAccent(rawAccentArgb);
                    nextS = mixRgb(nextP, 0x0F172A, 0.22f);
                    nextAcc = true;
                    nextA = 0x64;
                    nextH = 0x50;
                }
            } else {
                if (rawAccentArgb == 0) {
                    nextP = 0xEAF0FA;
                    nextS = 0xDCE6F7;
                    nextAcc = false;
                    nextA = 0x5A;
                    nextH = 0x42;
                } else {
                    nextP = refineFocusAccent(rawAccentArgb);
                    nextS = mixRgb(nextP, 0xFFFFFF, 0.20f);
                    nextAcc = true;
                    nextA = 0xA2;
                    nextH = 0x6E;
                }
            }
            if (!forceDirty && nextP == primaryRgb && nextS == secondaryRgb
                    && nextAcc == accented && nextA == auraBaseAlpha && nextH == haloBaseAlpha) return;
            primaryRgb = nextP;
            secondaryRgb = nextS;
            accented = nextAcc;
            auraBaseAlpha = nextA;
            haloBaseAlpha = nextH;
            shadersDirty = true;
            cachedGlowW = -1;
            invalidate();
        }

        void setRadius(float px) {
            if (Math.abs(radius - px) < 0.05f) return;
            radius = px;
            cachedGlowW = -1;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shadersDirty = true;
            cachedGlowW = -1;
        }

        private void rebuildShaders(RectF r) {
            shadersDirty = false;
            if (lightSurface) {
                contrastRim.setColor(0x52FFFFFF);
                int c0 = accented ? (0xF2000000 | primaryRgb) : 0xF00F172A;
                int c1 = 0xDC000000 | primaryRgb;
                int c2 = accented ? (0x92000000 | primaryRgb) : 0x8A1E293B;
                int c3 = 0xCE000000 | secondaryRgb;
                int c4 = 0xEC000000 | secondaryRgb;
                rim.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                        new int[]{c0, c1, c2, c3, c4}, new float[]{0f, 0.24f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP));
                innerCaustic.setShader(new LinearGradient(r.left, r.top, r.left, r.top + Math.max(1f, r.height() * 0.25f),
                        0x92FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                LinearGradient glowGrad = new LinearGradient(r.left, r.top, r.right, r.bottom,
                        new int[]{0xFF000000 | primaryRgb, 0xFF000000 | secondaryRgb}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
                auraPaint.setShader(glowGrad);
                haloPaint.setShader(glowGrad);
                flightFill.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                        new int[]{0x180F172A, 0x060F172A, 0x12000000 | secondaryRgb}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                return;
            }
            contrastRim.setColor(0x2E000000);
            int c0 = 0xFCFFFFFF;
            int c1 = accented ? (0xC6000000 | primaryRgb) : 0xACFFFFFF;
            int c2 = 0x52FFFFFF;
            int c3 = accented ? (0xA4000000 | secondaryRgb) : 0x8AFFFFFF;
            int c4 = accented ? (0xEA000000 | secondaryRgb) : 0xE2FFFFFF;
            rim.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{c0, c1, c2, c3, c4}, new float[]{0f, 0.24f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            innerCaustic.setShader(new LinearGradient(r.left, r.top, r.left, r.top + Math.max(1f, r.height() * 0.25f),
                    0x64FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            LinearGradient glowGrad = new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0xFF000000 | primaryRgb, 0xFF000000 | secondaryRgb}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            auraPaint.setShader(glowGrad);
            haloPaint.setShader(glowGrad);
            flightFill.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0x1EFFFFFF, 0x06FFFFFF, 0x14000000 | secondaryRgb}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        }

        private void stepPhysics() {
            long nowNs = System.nanoTime();
            float defaultDt = 1f / displayRefreshRate(this);
            float dt = lastFrameNs == 0L ? defaultDt : clamp((nowNs - lastFrameNs) * 1e-9f, 0.001f, 0.05f);
            lastFrameNs = nowNs;
            float scale = Math.max(1f, 1500f * density);
            float targetNx = clamp(rawVx / scale, -1.35f, 1.35f);
            float targetNy = clamp(rawVy / scale, -1.35f, 1.35f);
            float prevVx = smoothVx, prevVy = smoothVy;
            float alpha = 1f - (float) Math.exp(-26.0 * dt);
            smoothVx += (targetNx - smoothVx) * alpha;
            smoothVy += (targetNy - smoothVy) * alpha;
            wobVx += -(smoothVx - prevVx) * 0.88f;
            wobVy += -(smoothVy - prevVy) * 0.88f;
            float decay = (float) Math.exp(-7.0 * dt);
            rawVx *= decay;
            rawVy *= decay;
            float remaining = dt;
            while (remaining > 0f) {
                float step = Math.min(remaining, 0.008f);
                wobVx += (-265f * wobX - 14.5f * wobVx) * step;
                wobVy += (-265f * wobY - 14.5f * wobVy) * step;
                wobX = clamp(wobX + wobVx * step, -1.2f, 1.2f);
                wobY = clamp(wobY + wobVy * step, -1.2f, 1.2f);
                remaining -= step;
            }
            wavePhase += dt * 15.0f;
            float speedE = (float) Math.hypot(smoothVx, smoothVy);
            float wobE = (float) Math.hypot(wobX, wobY) * 1.4f + (float) Math.hypot(wobVx, wobVy) * 0.05f;
            energy = Math.min(1.2f, Math.max(speedE, wobE));
            if (energy < 0.006f && Math.abs(rawVx) < 6f && Math.abs(rawVy) < 6f) {
                rawVx = rawVy = smoothVx = smoothVy = wobX = wobY = wobVx = wobVy = energy = 0f;
                animActive = false;
            } else {
                postInvalidateOnAnimation();
            }
        }

        /** Returns a cached half-res pre-blurred outer glow + lift shadow bitmap with 100% transparent interior. */
        private Bitmap getOrBuildGlowBitmap(int w, int h, RectF base, float effRadius) {
            int rKey = Math.round(effRadius * 2f);
            int styleBits = (accented ? 4 : 0) | (lightSurface ? 8 : 0);
            if (currentGlowBmp != null && !currentGlowBmp.isRecycled()
                    && w == cachedGlowW && h == cachedGlowH && rKey == cachedGlowR
                    && primaryRgb == cachedGlowP && secondaryRgb == cachedGlowS && styleBits == cachedGlowStyle) {
                return currentGlowBmp;
            }
            String key = w + "x" + h + ":" + rKey + ":" + primaryRgb + ":" + secondaryRgb + ":" + styleBits;
            Bitmap cached = GLOW_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) {
                cachedGlowW = w;
                cachedGlowH = h;
                cachedGlowR = rKey;
                cachedGlowP = primaryRgb;
                cachedGlowS = secondaryRgb;
                cachedGlowStyle = styleBits;
                currentGlowBmp = cached;
                return cached;
            }
            int bw = Math.max(2, (w + 1) / 2);
            int bh = Math.max(2, (h + 1) / 2);
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.scale(bw / (float) w, bh / (float) h);

            workRect.set(base.left - density, base.top + 2.5f * density,
                    base.right + density, base.bottom + 5.5f * density);
            float shadowR = effRadius <= 0.5f ? 0f : effRadius + density;
            shadowPaint.setAlpha(0x36);
            c.drawRoundRect(workRect, shadowR, shadowR, shadowPaint);

            float out = 2.0f * density;
            auraPaint.setAlpha(Math.min(255, auraBaseAlpha));
            workRect.set(base.left - out, base.top - out, base.right + out, base.bottom + out);
            float auraR = effRadius <= 0.5f ? 0f : effRadius + out;
            c.drawRoundRect(workRect, auraR, auraR, auraPaint);

            haloPaint.setAlpha(Math.min(255, haloBaseAlpha));
            c.drawRoundRect(base, effRadius, effRadius, haloPaint);

            // Cleanly punch out the interior so icons/text stay 100% sharp with zero glow haze.
            c.drawRoundRect(base, effRadius, effRadius, clearPaint);
            bmp.prepareToDraw();

            GLOW_CACHE.put(key, bmp);
            cachedGlowW = w;
            cachedGlowH = h;
            cachedGlowR = rKey;
            cachedGlowP = primaryRgb;
            cachedGlowS = secondaryRgb;
            cachedGlowStyle = styleBits;
            currentGlowBmp = bmp;
            return bmp;
        }

        private void prepareBlobFrame(RectF base) {
            frameE = Math.min(1f, energy);
            float halfW = Math.max(1f, base.width() * 0.5f);
            float halfH = Math.max(1f, base.height() * 0.5f);
            float maxSx = Math.min(0.16f, (11f * density) / halfW);
            float maxSy = Math.min(0.16f, (11f * density) / halfH);
            frameSx = clamp((Math.abs(smoothVx) * 0.14f - Math.abs(smoothVy) * 0.08f) + wobX * 0.13f - wobY * 0.06f, -maxSx * 0.85f, maxSx);
            frameSy = clamp((Math.abs(smoothVy) * 0.14f - Math.abs(smoothVx) * 0.08f) + wobY * 0.13f - wobX * 0.06f, -maxSy * 0.85f, maxSy);
            float lagX = clamp(smoothVx * 7f * density, -10f * density, 10f * density);
            float lagY = clamp(smoothVy * 7f * density, -10f * density, 10f * density);
            frameCx = base.centerX() - lagX * 0.28f;
            frameCy = base.centerY() - lagY * 0.28f;
            frameBiasX = clamp(smoothVx * 0.24f, -0.28f, 0.28f);
            frameBiasY = clamp(smoothVy * 0.24f, -0.28f, 0.28f);
            float edgeScaleH = clamp(halfH / (36f * density), 0.25f, 1f);
            float edgeScaleW = clamp(halfW / (36f * density), 0.25f, 1f);
            float waistH = -Math.abs(smoothVx) * 6.5f * density * edgeScaleH;
            float waistV = -Math.abs(smoothVy) * 6.5f * density * edgeScaleW;
            float waveAmpH = 4.0f * density * frameE * edgeScaleH;
            float waveAmpV = 4.0f * density * frameE * edgeScaleW;
            frameTopDip = waistH + waveAmpH * (float) Math.sin(wavePhase);
            frameBotDip = waistH + waveAmpH * (float) Math.sin(wavePhase + 1.85f);
            frameLeftDip = waistV + waveAmpV * (float) Math.cos(wavePhase + 0.75f);
            frameRightDip = waistV + waveAmpV * (float) Math.cos(wavePhase + 2.55f);
        }

        private void buildBlobPath(Path path, RectF base, float baseRadius, float expandPx) {
            float maxExtra = (INSET_DP - 6f) * density;
            float hw = Math.min(base.width() * 0.5f + maxExtra, base.width() * 0.5f * (1f + frameSx) + expandPx);
            float hh = Math.min(base.height() * 0.5f + maxExtra, base.height() * 0.5f * (1f + frameSy) + expandPx);
            float l = frameCx - hw, r = frameCx + hw, t = frameCy - hh, b = frameCy + hh;
            float fullR = Math.min(hw, hh);
            boolean sharp = baseRadius <= 0.5f;
            float flightTargetR = sharp ? 0f : Math.max(baseRadius, fullR * 0.80f);
            float liquidR = sharp ? 0f : (baseRadius + (flightTargetR - baseRadius) * Math.min(1f, frameE * 0.50f) + expandPx);
            float minR = sharp ? 0f : 4f;
            float rTL = clamp(liquidR * (1f - frameBiasX - frameBiasY), minR, fullR);
            float rTR = clamp(liquidR * (1f + frameBiasX - frameBiasY), minR, fullR);
            float rBR = clamp(liquidR * (1f + frameBiasX + frameBiasY), minR, fullR);
            float rBL = clamp(liquidR * (1f - frameBiasX + frameBiasY), minR, fullR);
            float cTL = rTL * KAPPA, cTR = rTR * KAPPA, cBR = rBR * KAPPA, cBL = rBL * KAPPA;
            float topSpan = (r - rTR) - (l + rTL);
            float rightSpan = (b - rBR) - (t + rTR);
            float botSpan = (r - rBR) - (l + rBL);
            float leftSpan = (b - rBL) - (t + rTL);
            float spanRef = 24f * density;

            path.reset();
            path.moveTo(l + rTL, t);
            if (topSpan > 1f) path.quadTo((l + r) * 0.5f, t + frameTopDip * Math.min(1f, topSpan / spanRef), r - rTR, t);
            if (rTR > 0.01f) path.cubicTo(r - rTR + cTR, t, r, t + rTR - cTR, r, t + rTR);
            if (rightSpan > 1f) path.quadTo(r - frameRightDip * Math.min(1f, rightSpan / spanRef), (t + b) * 0.5f, r, b - rBR);
            if (rBR > 0.01f) path.cubicTo(r, b - rBR + cBR, r - rBR + cBR, b, r - rBR, b);
            if (botSpan > 1f) path.quadTo((l + r) * 0.5f, b - frameBotDip * Math.min(1f, botSpan / spanRef), l + rBL, b);
            if (rBL > 0.01f) path.cubicTo(l + rBL - cBL, b, l, b - rBL + cBL, l, b - rBL);
            if (leftSpan > 1f) path.quadTo(l + frameLeftDip * Math.min(1f, leftSpan / spanRef), (t + b) * 0.5f, l, t + rTL);
            if (rTL > 0.01f) path.cubicTo(l, t + rTL - cTL, l + rTL - cTL, t, l + rTL, t);
            path.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (animActive) stepPhysics();
            int w = getWidth(), h = getHeight();
            float inset = INSET_DP * density;
            rect.set(inset, inset, w - inset, h - inset);
            if (rect.width() <= 1f || rect.height() <= 1f) return;
            if (shadersDirty) rebuildShaders(rect);

            boolean moving = animActive && energy >= 0.006f;
            float e = moving ? Math.min(1f, energy) : 0f;
            float settle = 1f - clamp(e * 4.5f, 0f, 1f);
            float effRadius = effectiveRadiusPx(radius);

            float glowL, glowT, glowR, glowB;
            if (moving) {
                prepareBlobFrame(rect);
                buildBlobPath(cardPath, rect, effRadius, 0f);
                float maxExtra = (INSET_DP - 6f) * density;
                float hw = Math.min(rect.width() * 0.5f + maxExtra, rect.width() * 0.5f * (1f + frameSx));
                float hh = Math.min(rect.height() * 0.5f + maxExtra, rect.height() * 0.5f * (1f + frameSy));
                glowL = frameCx - hw;
                glowT = frameCy - hh;
                glowR = frameCx + hw;
                glowB = frameCy + hh;
            } else {
                glowL = rect.left;
                glowT = rect.top;
                glowR = rect.right;
                glowB = rect.bottom;
            }

            // 1. Pre-baked 2-stage Gaussian bloom + lift shadow (single GPU texture blit, 0 BlurMaskFilter, 0 stencil).
            Bitmap glowBmp = getOrBuildGlowBitmap(w, h, rect, effRadius);
            if (moving) {
                float kx = (glowR - glowL) / rect.width();
                float ky = (glowB - glowT) / rect.height();
                workRect.set(glowL - inset * kx, glowT - inset * ky, glowR + inset * kx, glowB + inset * ky);
            } else {
                workRect.set(0f, 0f, w, h);
            }
            canvas.drawBitmap(glowBmp, null, workRect, glowBmpPaint);

            if (e > 0.03f) {
                flightFill.setAlpha(Math.round(e * 175f));
                canvas.drawPath(cardPath, flightFill);
            }

            float fineSettle = settle * settle;
            if (fineSettle > 0.02f) {
                contrastRim.setAlpha(Math.round((lightSurface ? 0x52 : 0x2E) * fineSettle));
                float outerOffset = rim.getStrokeWidth() * 0.5f + contrastRim.getStrokeWidth() * 0.5f;
                float outerR = effRadius <= 0.5f ? 0f : effRadius + outerOffset;
                canvas.drawRoundRect(rect.left - outerOffset, rect.top - outerOffset,
                        rect.right + outerOffset, rect.bottom + outerOffset,
                        outerR, outerR, contrastRim);
            }

            if (moving) {
                canvas.drawPath(cardPath, rim);
            } else {
                canvas.drawRoundRect(rect, effRadius, effRadius, rim);
            }

            if (fineSettle > 0.02f) {
                innerCaustic.setAlpha(Math.round(255f * fineSettle));
                float lip = rim.getStrokeWidth() * 0.5f + innerCaustic.getStrokeWidth() * 0.7f;
                workRect.set(rect.left + lip, rect.top + lip, rect.right - lip, rect.bottom - lip);
                float innerR = Math.max(0f, effRadius - lip);
                int cSave = canvas.save();
                canvas.clipRect(workRect.left, workRect.top, workRect.right, workRect.top + workRect.height() * 0.25f);
                canvas.drawRoundRect(workRect, innerR, innerR, innerCaustic);
                canvas.restoreToCount(cSave);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            resetMotion();
            super.onDetachedFromWindow();
        }
    }

    // ---- Color math utilities --------------------------------------------------------------------

    private static int tonalAccent800(int seedRgb) {
        float[] hsv = new float[3];
        rgbToHsv((seedRgb >> 16) & 0xFF, (seedRgb >> 8) & 0xFF, seedRgb & 0xFF, hsv);
        float sat = clamp(hsv[1] * 0.72f, 0.20f, 0.44f);
        float val = clamp(0.22f + hsv[2] * 0.09f, 0.22f, 0.31f);
        return hsvToRgb(hsv[0], sat, val);
    }

    private static int tonalAccent700(int seedRgb) {
        float[] hsv = new float[3];
        rgbToHsv((seedRgb >> 16) & 0xFF, (seedRgb >> 8) & 0xFF, seedRgb & 0xFF, hsv);
        float sat = clamp(hsv[1] * 0.86f, 0.28f, 0.62f);
        float val = clamp(0.32f + hsv[2] * 0.14f, 0.30f, 0.44f);
        return hsvToRgb(hsv[0], sat, val);
    }

    private static int tonalLightTint(int seedRgb) {
        float[] hsv = new float[3];
        rgbToHsv((seedRgb >> 16) & 0xFF, (seedRgb >> 8) & 0xFF, seedRgb & 0xFF, hsv);
        float sat = clamp(hsv[1] * 0.16f, 0.03f, 0.11f);
        return hsvToRgb(hsv[0], sat, 0.96f);
    }

    private static int tonalRimTint(int seedRgb) {
        float[] hsv = new float[3];
        rgbToHsv((seedRgb >> 16) & 0xFF, (seedRgb >> 8) & 0xFF, seedRgb & 0xFF, hsv);
        return hsvToRgb(hsv[0], clamp(hsv[1] * 0.38f, 0.08f, 0.28f), 0.92f);
    }

    private static int refineFocusAccent(int argb) {
        int rgb = argb & 0x00FFFFFF;
        if (rgb == 0) return 0xE8EEF8;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        if (hsv[1] < 0.08f) return 0xE8EEF8;
        hsv[1] = clamp(hsv[1] * 0.74f, 0.18f, 0.62f);
        hsv[2] = clamp(0.68f + hsv[2] * 0.24f, 0.68f, 0.94f);
        return mixRgb(hsvToRgb(hsv[0], hsv[1], hsv[2]), 0xF0F5FF, 0.24f);
    }

    private static int refineLightFocusAccent(int argb) {
        int rgb = argb & 0x00FFFFFF;
        if (rgb == 0) return 0x1E293B;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        if (hsv[1] < 0.08f) return 0x1E293B;
        hsv[1] = clamp(Math.max(hsv[1] * 0.92f, 0.52f), 0.52f, 0.88f);
        hsv[2] = clamp(0.28f + hsv[2] * 0.22f, 0.28f, 0.48f);
        return hsvToRgb(hsv[0], hsv[1], hsv[2]);
    }

    private static int[] panelGlassColors(int style, int seedRgb, boolean smoked, boolean frostedOverSharp) {
        switch (style) {
            case STYLE_OBSIDIAN: {
                int topBase = 0x07090D;
                int midBase = 0x020305;
                int botBase = 0x000002;
                if (smoked) {
                    return new int[]{(0xDC << 24) | topBase, (0xE4 << 24) | midBase, (0xEC << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0xC6 << 24) | topBase, (0xD4 << 24) | midBase, (0xE0 << 24) | botBase};
                }
                return new int[]{(0xBC << 24) | topBase, (0xCA << 24) | midBase, (0xD6 << 24) | botBase};
            }
            case STYLE_FROST: {
                int lightTint = tonalLightTint(seedRgb);
                int topBase = mixRgb(0xF8FAFF, lightTint, 0.35f);
                int midBase = mixRgb(0xEDF1F8, lightTint, 0.35f);
                int botBase = mixRgb(0xE0E6F2, lightTint, 0.30f);
                if (smoked) {
                    return new int[]{(0xE2 << 24) | topBase, (0xE8 << 24) | midBase, (0xEE << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0xC6 << 24) | topBase, (0xD0 << 24) | midBase, (0xDA << 24) | botBase};
                }
                return new int[]{(0xCE << 24) | topBase, (0xD6 << 24) | midBase, (0xDE << 24) | botBase};
            }
            case STYLE_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int topBase = mixRgb(0x1C2332, accent800, 0.22f);
                int midBase = mixRgb(0x121824, accent800, 0.16f);
                int botBase = mixRgb(0x0C101A, accent800, 0.12f);
                if (smoked) {
                    return new int[]{(0x86 << 24) | topBase, (0x92 << 24) | midBase, (0x9E << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0x36 << 24) | topBase, (0x40 << 24) | midBase, (0x4C << 24) | botBase};
                }
                return new int[]{(0x26 << 24) | topBase, (0x30 << 24) | midBase, (0x3A << 24) | botBase};
            }
            case STYLE_LIQUID_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int topBase = mixRgb(0x202838, accent800, 0.14f);
                int midBase = mixRgb(0x161D2A, accent800, 0.10f);
                int botBase = mixRgb(0x101622, accent800, 0.08f);
                if (smoked) {
                    return new int[]{(0x58 << 24) | topBase, (0x62 << 24) | midBase, (0x6C << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0x22 << 24) | topBase, (0x28 << 24) | midBase, (0x30 << 24) | botBase};
                }
                return new int[]{(0x12 << 24) | topBase, (0x18 << 24) | midBase, (0x1E << 24) | botBase};
            }
            case STYLE_CHROMATIC: {
                int accent700 = tonalAccent700(seedRgb);
                int accent800 = tonalAccent800(seedRgb);
                int topBase = mixRgb(0x18202E, accent700, 0.72f);
                int midBase = mixRgb(0x101622, accent800, 0.76f);
                int botBase = mixRgb(0x0A0E18, accent800, 0.80f);
                if (smoked) {
                    return new int[]{(0xB4 << 24) | topBase, (0xC0 << 24) | midBase, (0xCC << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0x88 << 24) | topBase, (0x94 << 24) | midBase, (0xA2 << 24) | botBase};
                }
                return new int[]{(0x78 << 24) | topBase, (0x84 << 24) | midBase, (0x92 << 24) | botBase};
            }
            case STYLE_TONAL:
            default: {
                int accent800 = tonalAccent800(seedRgb);
                int topBase = mixRgb(0x131720, accent800, 0.36f);
                int midBase = mixRgb(0x0B0E15, accent800, 0.28f);
                int botBase = mixRgb(0x07090E, accent800, 0.22f);
                if (smoked) {
                    return new int[]{(0xA4 << 24) | topBase, (0xB2 << 24) | midBase, (0xC0 << 24) | botBase};
                }
                if (frostedOverSharp) {
                    return new int[]{(0x76 << 24) | topBase, (0x84 << 24) | midBase, (0x92 << 24) | botBase};
                }
                return new int[]{(0x5C << 24) | topBase, (0x6A << 24) | midBase, (0x78 << 24) | botBase};
            }
        }
    }

    private static int[] solidOrClearSurfaceColors(int style, int seedRgb, int opacityPercent) {
        int[] base = panelGlassColors(style, seedRgb, true, false);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int minTop, maxTop, spread;
        switch (style) {
            case STYLE_LIQUID_CLEAR: minTop = 0x16; maxTop = 0x4E; spread = 0x0A; break;
            case STYLE_CLEAR:        minTop = 0x26; maxTop = 0x7E; spread = 0x10; break;
            case STYLE_TONAL:        minTop = 0x40; maxTop = 0xC4; spread = 0x12; break;
            case STYLE_CHROMATIC:    minTop = 0x48; maxTop = 0xCE; spread = 0x12; break;
            case STYLE_FROST:        minTop = 0x52; maxTop = 0xE2; spread = 0x10; break;
            case STYLE_OBSIDIAN:
            default:                 minTop = 0x60; maxTop = 0xF0; spread = 0x0C; break;
        }
        int topA;
        int effSpread;
        if (clamped <= 30) {
            float k = clamped / 30f;
            topA = Math.round(minTop * k);
            effSpread = Math.round(spread * k);
        } else {
            float t = (clamped - 30f) / 70f;
            topA = Math.round(minTop + t * (maxTop - minTop));
            effSpread = spread;
        }
        int midA = topA + (effSpread / 2);
        int botA = topA + effSpread;
        return new int[]{
                (Math.min(255, topA) << 24) | (base[0] & 0x00FFFFFF),
                (Math.min(255, midA) << 24) | (base[1] & 0x00FFFFFF),
                (Math.min(255, botA) << 24) | (base[2] & 0x00FFFFFF)
        };
    }

    private static int[] modalTranslucentSurfaceColors(int style, int seedRgb, int opacityPercent, boolean overSharpUi) {
        int[] base = panelGlassColors(style, seedRgb, true, false);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int minTop, maxTop, spread;
        switch (style) {
            case STYLE_LIQUID_CLEAR: minTop = 0x16; maxTop = 0x74; spread = 0x0C; break;
            case STYLE_CLEAR:        minTop = 0x24; maxTop = 0x8A; spread = 0x10; break;
            case STYLE_TONAL:        minTop = 0x3C; maxTop = 0xC4; spread = 0x12; break;
            case STYLE_CHROMATIC:    minTop = 0x44; maxTop = 0xCC; spread = 0x12; break;
            case STYLE_FROST:        minTop = 0x52; maxTop = 0xE2; spread = 0x10; break;
            case STYLE_OBSIDIAN:
            default:                 minTop = 0x58; maxTop = 0xEC; spread = 0x0C; break;
        }
        int topA;
        int effSpread;
        int boost;
        if (clamped <= 30) {
            float k = clamped / 30f;
            topA = Math.round(minTop * k);
            effSpread = Math.round(spread * k);
            boost = overSharpUi ? Math.round(0x16 * k) : 0;
        } else {
            float t = (clamped - 30f) / 70f;
            topA = Math.round(minTop + t * (maxTop - minTop));
            effSpread = spread;
            boost = overSharpUi ? 0x16 : 0;
        }
        topA = Math.min(0xE8, topA + boost);
        int midA = Math.min(0xEC, topA + (effSpread / 2));
        int botA = Math.min(0xF0, topA + effSpread);
        return new int[]{
                (topA << 24) | (base[0] & 0x00FFFFFF),
                (midA << 24) | (base[1] & 0x00FFFFFF),
                (botA << 24) | (base[2] & 0x00FFFFFF)
        };
    }

    private static int[] panelGlassColorsForOpacity(int style, int seedRgb, boolean smoked,
                                                    boolean frostedOverSharp, int opacityPercent, boolean frostedFill) {
        if (!frostedFill) {
            return modalTranslucentSurfaceColors(style, seedRgb, opacityPercent, frostedOverSharp);
        }
        int[] base = panelGlassColors(style, seedRgb, smoked, frostedOverSharp);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        if (style == STYLE_LIQUID_CLEAR || style == STYLE_CLEAR) {
            int minA;
            int maxA;
            if (style == STYLE_LIQUID_CLEAR) {
                minA = smoked ? 0x26 : 0x12;
                maxA = smoked ? 0x94 : (frostedOverSharp ? 0x7A : 0x66);
            } else {
                minA = smoked ? 0x38 : 0x1C;
                maxA = smoked ? 0xAC : (frostedOverSharp ? 0x92 : 0x7E);
            }
            int spread = style == STYLE_LIQUID_CLEAR ? 0x0E : 0x12;
            int topA;
            int effSpread;
            if (clamped <= 30) {
                float k = clamped / 30f;
                topA = Math.round(minA * k);
                effSpread = Math.round(spread * k);
            } else {
                float t = (clamped - 30f) / 70f;
                float curve = t * t * 0.35f + t * 0.65f;
                topA = Math.round(minA + curve * (maxA - minA));
                effSpread = spread;
            }
            int midA = Math.min(0xE8, topA + effSpread / 2);
            int botA = Math.min(0xEC, topA + effSpread);
            return new int[]{
                    (topA << 24) | (base[0] & 0x00FFFFFF),
                    (midA << 24) | (base[1] & 0x00FFFFFF),
                    (botA << 24) | (base[2] & 0x00FFFFFF)
            };
        }
        float scale = clamped <= 30
                ? (0.45f * (clamped / 30f))
                : (clamped <= 70
                    ? (0.45f + 0.50f * ((clamped - 30f) / 40f))
                    : (0.95f + 0.33f * ((clamped - 70f) / 30f)));
        int maxA = clamped >= 100 ? 0xF0 : 0xE6;
        int[] out = new int[base.length];
        for (int i = 0; i < base.length; i++) {
            int a = (base[i] >>> 24) & 0xFF;
            int scaledA = clamped == 0 ? 0 : Math.max(1, Math.min(maxA, Math.round(a * scale)));
            out[i] = (scaledA << 24) | (base[i] & 0x00FFFFFF);
        }
        return out;
    }

    private static int backdropAlphaForOpacity(int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        if (clamped <= 30) {
            return Math.max(0, Math.round(115f * (clamped / 30f)));
        }
        float t = (clamped - 30f) / 70f;
        return Math.max(96, Math.min(255, Math.round(115f + 140f * t)));
    }

    private static int panelInteriorSharpAlpha(int style, int opacityPercent, boolean nestedOverSharp) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int alpha;
        if (style == STYLE_LIQUID_CLEAR) {
            if (clamped <= 30) {
                alpha = Math.round(255f - 29f * (clamped / 30f));
            } else {
                float airy = 1f - ((clamped - 30f) / 70f);
                alpha = Math.round(52f + 174f * airy);
            }
            if (nestedOverSharp) alpha = Math.round(alpha * (clamped == 0 ? 0.70f : 0.50f));
        } else if (style == STYLE_CLEAR) {
            if (clamped <= 30) {
                alpha = Math.round(235f - 63f * (clamped / 30f));
            } else {
                float airy = 1f - ((clamped - 30f) / 70f);
                alpha = Math.round(30f + 142f * airy);
            }
            if (nestedOverSharp) alpha = Math.round(alpha * (clamped == 0 ? 0.65f : 0.50f));
        } else {
            return 0;
        }
        return Math.max(0, Math.min(255, alpha));
    }

    private static int[] innerSurfaceColors(int style, int seedRgb, boolean focused) {
        switch (style) {
            case STYLE_OBSIDIAN:
                return focused
                        ? new int[]{0x841B202C, 0x5AFFFFFF}
                        : new int[]{0x5611141B, 0x26FFFFFF};
            case STYLE_FROST: {
                int tint = focused ? tonalAccent700(seedRgb) : tonalAccent800(seedRgb);
                int fillRgb = mixRgb(0x0F172A, tint, focused ? 0.36f : 0.28f);
                int strokeRgb = mixRgb(0x0F172A, tint, focused ? 0.45f : 0.20f);
                return focused
                        ? new int[]{(0x26 << 24) | fillRgb, (0x54 << 24) | strokeRgb}
                        : new int[]{(0x15 << 24) | fillRgb, (0x24 << 24) | strokeRgb};
            }
            case STYLE_CLEAR:
                return focused
                        ? new int[]{0x32FFFFFF, 0x62FFFFFF}
                        : new int[]{0x1AFFFFFF, 0x2CFFFFFF};
            case STYLE_LIQUID_CLEAR:
                return focused
                        ? new int[]{0x3EFFFFFF, 0x86FFFFFF}
                        : new int[]{0x220C1320, 0x3AFFFFFF};
            case STYLE_CHROMATIC: {
                int a700 = tonalAccent700(seedRgb);
                int rim = tonalRimTint(seedRgb);
                int fillRgb = mixRgb(focused ? 0x2D3C54 : 0x1E283A, a700, focused ? 0.88f : 0.82f);
                int strokeRgb = focused ? mixRgb(0xFFFFFF, rim, 0.52f) : rim;
                return focused
                        ? new int[]{(0x84 << 24) | fillRgb, (0x88 << 24) | strokeRgb}
                        : new int[]{(0x5C << 24) | fillRgb, (0x4A << 24) | strokeRgb};
            }
            case STYLE_TONAL:
            default: {
                int a700 = tonalAccent700(seedRgb);
                int rim = tonalRimTint(seedRgb);
                int fillRgb = mixRgb(focused ? 0x2C384E : 0x1E2634, a700, focused ? 0.62f : 0.54f);
                int strokeRgb = mixRgb(focused ? 0xFFFFFF : 0xDCE6FA, rim, focused ? 0.35f : 0.48f);
                return focused
                        ? new int[]{(0x58 << 24) | fillRgb, (0x62 << 24) | strokeRgb}
                        : new int[]{(0x3A << 24) | fillRgb, (0x30 << 24) | strokeRgb};
            }
        }
    }

    static int adaptColorForLight(int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) return 0;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        float luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f;
        float[] hsv = new float[3];
        rgbToHsv(r, g, b, hsv);
        if (hsv[1] < 0.24f) {
            if (luma < 0.62f) return argb;
            if (a >= 215) return (a << 24) | 0x0F172A;
            if (a >= 145) return (Math.min(255, Math.max(a + 28, 196)) << 24) | 0x1E293B;
            return (Math.min(255, Math.max(a + 38, 152)) << 24) | 0x334155;
        }
        if (luma >= 0.48f || hsv[2] >= 0.62f) {
            float sat = clamp(Math.max(hsv[1], 0.72f), 0.72f, 0.94f);
            float val = clamp(hsv[2] * 0.50f, 0.34f, 0.48f);
            int deep = hsvToRgb(hsv[0], sat, val);
            return (Math.max(a, 0xDF) << 24) | deep;
        }
        return argb;
    }

    private static ColorStateList adaptColorStateListForLight(ColorStateList orig) {
        if (!orig.isStateful()) {
            return ColorStateList.valueOf(adaptColorForLight(orig.getDefaultColor()));
        }
        int def = orig.getDefaultColor();
        int[] fs = new int[]{android.R.attr.state_focused, android.R.attr.state_selected};
        int[] sel = new int[]{android.R.attr.state_selected};
        int[] foc = new int[]{android.R.attr.state_focused};
        int[] dis = new int[]{-android.R.attr.state_enabled};
        return new ColorStateList(
                new int[][]{dis, fs, sel, foc, new int[]{}},
                new int[]{
                        adaptColorForLight(orig.getColorForState(dis, def)),
                        adaptColorForLight(orig.getColorForState(fs, def)),
                        adaptColorForLight(orig.getColorForState(sel, def)),
                        adaptColorForLight(orig.getColorForState(foc, def)),
                        adaptColorForLight(def)
                });
    }

    private static int mixRgb(int a, int b, float t) {
        float k = clamp(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (clampByte(ar + (br - ar) * k) << 16) | (clampByte(ag + (bg - ag) * k) << 8) | clampByte(ab + (bb - ab) * k);
    }

    private static void rgbToHsv(int r, int g, int b, float[] out) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf)), min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min, h;
        if (delta <= 1e-5f) h = 0f;
        else if (max == rf) h = 60f * (((gf - bf) / delta) % 6f);
        else if (max == gf) h = 60f * (((bf - rf) / delta) + 2f);
        else h = 60f * (((rf - gf) / delta) + 4f);
        if (h < 0f) h += 360f;
        out[0] = h;
        out[1] = max <= 1e-5f ? 0f : delta / max;
        out[2] = max;
    }

    private static int hsvToRgb(float h, float s, float v) {
        float hh = ((h % 360f) + 360f) % 360f;
        float c = v * s, x = c * (1f - Math.abs(((hh / 60f) % 2f) - 1f)), m = v - c;
        float rf = 0f, gf = 0f, bf = 0f;
        if (hh < 60f) { rf = c; gf = x; }
        else if (hh < 120f) { rf = x; gf = c; }
        else if (hh < 180f) { gf = c; bf = x; }
        else if (hh < 240f) { gf = x; bf = c; }
        else if (hh < 300f) { rf = x; bf = c; }
        else { rf = c; bf = x; }
        return (clampByte((rf + m) * 255f) << 16) | (clampByte((gf + m) * 255f) << 8) | clampByte((bf + m) * 255f);
    }

    private static float clamp(float v, float min, float max) { return v < min ? min : (v > max ? max : v); }
    private static int clampByte(float v) { int i = Math.round(v); return i < 0 ? 0 : (i > 255 ? 255 : i); }
}
