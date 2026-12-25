package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.VectorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Android 16 QPR / Android 17 Material 3 Expressive frosted-glass engine ported to Android 14 (API 34).
 *
 * Derived directly from AOSP (temp-android16-plus):
 *  - SystemUI blur dimensions (dimens.xml): max_shade_window_blur_radius = 34dp, volume/dialog = 23dp.
 *  - RenderEngine KawaseBlurDualFilter / BlurFilter: 1/sqrt(3) sigma conversion (0.57735) + optical zoomScale.
 *  - SystemUI ShadeColors.kt: multi-layer dynamic frosted tinting (luminous #404040 lift + deep lStar=4
 *    neutral base + wallpaper-extracted system_accent1_800 dynamic tint) + anti-banding etched-glass grain.
 */
final class ExpressiveGlass {

    /** AOSP max_shade_window_blur_radius & global_actions_blur_radius (34dp). */
    static final float SHADE_BLUR_RADIUS_DP = 34f;
    /** Material 3 Expressive nested panel blur behind floating context menus & sub-dialogs (28dp -> ~32px sigma). */
    static final float NESTED_BLUR_RADIUS_DP = 28f;
    /** AOSP volume_dialog_background_surface_blur_radius (23dp). */
    static final float DIALOG_BLUR_RADIUS_DP = 23f;
    /** AOSP KawaseBlurDualFilter.cpp conversion factor (1 / sqrt(3)) to match Skia RenderEffect sigma. */
    static final float SKIA_SIGMA_FACTOR = 0.57735f;
    /** Subtle optical glass magnification behind floating frosted capsules (inspired by AOSP BlurFilter zoomScale). */
    static final float REFRACTION_ZOOM = 1.035f;
    /** AOSP core/res system_surface_effect_0_dark fallback seed when wallpaper is neutral or disabled. */
    static final int DEFAULT_SEED_RGB = 0x223050;

    /**
     * AGSL post-blur shader (API 33+): chains directly onto Skia's GPU blur pass and runs ONCE into Skia's
     * cached offscreen texture while modals animate at 60 fps.
     * Adds Material 3 Expressive vibrancy saturation boost, AOSP ShadeColors luminous dark lift + dynamic
     * wallpaper tint harmony, and Interleaved Gradient Noise (IGN) etched-glass dithering to kill 8-bit banding.
     */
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

    /**
     * Real-time Liquid Glass rim-refraction AGSL shader (API 33+):
     *  - On Home & Screensaver (uLiquidMode > 0.5): true Apple tvOS 26 / macOS 27 optical Liquid Glass lens
     *    sampling crisp hardware-bilinear uSharp along the curved thick bezel with Snell refraction,
     *    RGB prism dispersion, crisp directional Fresnel specular, and opposite-side internal bounce.
     *  - Over external apps (uLiquidMode <= 0.5): smooth frosted refraction sampling pre-blurred uBlur
     *    so compressed video/DRM streams never show macroblock artifacts.
     */
    static final String LIQUID_GLASS_PANEL_AGSL =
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

    /**
     * iOS 26 / visionOS Liquid Glass beveled clock typography shader (API 33+):
     * Uses precomputed glyph slope/height maps (R/G = surface normal, B = thickness) and crisp coverage mask
     * so clock digits optically refract the live wallpaper or screensaver video behind them with RGB prism
     * dispersion, top-lit pearl face sheen, and directional Fresnel rim highlights.
     */
    static final String LIQUID_GLASS_TEXT_AGSL =
            "uniform shader uBg;\n"
                    + "uniform shader uSlope;\n"
                    + "uniform shader uCover;\n"
                    + "uniform float2 uOrigin;\n"
                    + "uniform float2 uScale;\n"
                    + "uniform float2 uInk;\n"
                    + "uniform float uRefract;\n"
                    + "uniform float uSpecular;\n"
                    + "uniform float3 uRimTint;\n"
                    + "half4 main(float2 local) {\n"
                    + "    half a = uCover.eval(local).a;\n"
                    + "    if (a <= 0.002) return half4(0.0);\n"
                    + "    half3 s = uSlope.eval(local).rgb;\n"
                    + "    float2 n = (float2(s.r, s.g) - 0.5) * 2.0;\n"
                    + "    float bend = length(n);\n"
                    + "    float height = float(s.b);\n"
                    + "    float2 screenPos = uOrigin + local * uScale;\n"
                    + "    float2 p = screenPos + n * uRefract;\n"
                    + "    half3 bg;\n"
                    + "    if (bend > 0.02) {\n"
                    + "        float2 ca = n * (uRefract * 0.22);\n"
                    + "        bg = half3(uBg.eval(p + ca).r, uBg.eval(p).g, uBg.eval(p - ca).b);\n"
                    + "    } else {\n"
                    + "        bg = uBg.eval(p).rgb;\n"
                    + "    }\n"
                    + "    half l = dot(bg, half3(0.2126, 0.7152, 0.0722));\n"
                    + "    bg = mix(half3(l), bg, half(1.22));\n"
                    + "    float ty = clamp((local.y - uInk.x) / max(1.0, uInk.y), 0.0, 1.0);\n"
                    + "    half3 pearlTint = mix(half3(1.0), half3(uRimTint), half(0.24));\n"
                    + "    half3 col = mix(pearlTint * half(0.84 + 0.16 * (1.0 - ty)), bg * half(0.55) + pearlTint * half(0.52), half(0.36));\n"
                    + "    float2 dir = n / max(bend, 0.001);\n"
                    + "    float2 L = float2(-0.447, -0.894);\n"
                    + "    float facing = clamp(-dot(dir, L), 0.0, 1.0);\n"
                    + "    float back = clamp(dot(dir, L), 0.0, 1.0);\n"
                    + "    float edge = smoothstep(0.12, 0.55, bend);\n"
                    + "    float rim = (1.0 - smoothstep(0.45, 0.65, height)) * edge;\n"
                    + "    half3 specCol = mix(half3(1.0), half3(uRimTint), half(0.18));\n"
                    + "    col += specCol * half(rim * (0.14 + 0.34 * facing + 0.16 * back) * uSpecular);\n"
                    + "    float ign = fract(52.9829189 * fract(dot(local, float2(0.06711056, 0.00583715)))) - 0.5;\n"
                    + "    col = clamp(col + half3(ign * (1.4 / 255.0)), half3(0.0), half3(1.0));\n"
                    + "    return half4(col * a, a);\n"
                    + "}";

    static final String EXTRA_BACKDROP_JPEG = "com.gathin.tvhome.BACKDROP_JPEG";
    static final String EXTRA_OVER_HOME = "com.gathin.tvhome.OVER_HOME";
    static final String EXTRA_OVER_SHARP_BACKDROP = "com.gathin.tvhome.OVER_SHARP_BACKDROP";
    static final String EXTRA_NESTED_MENU_BLUR = "com.gathin.tvhome.NESTED_MENU_BLUR";
    static final String EXTRA_LIQUID_OPTICS = "com.gathin.tvhome.LIQUID_OPTICS";
    static final String EXTRA_LOCALE = "com.gathin.tvhome.LOCALE";
    static final String EXTRA_GLASS_STYLE = "com.gathin.tvhome.GLASS_STYLE";
    static final String EXTRA_WALLPAPER_SEED = "com.gathin.tvhome.WALLPAPER_SEED";
    static final String EXTRA_SEAMLESS_HANDOFF = "com.gathin.tvhome.SEAMLESS_HANDOFF";
    static final String EXTRA_LIVE_MOTION_REFRACTION = "com.gathin.tvhome.LIVE_MOTION_REFRACTION";
    static final String EXTRA_GLASS_OPACITY = "com.gathin.tvhome.GLASS_OPACITY";
    static final String EXTRA_GLASS_FROSTED_FILL = "com.gathin.tvhome.GLASS_FROSTED_FILL";
    static final String EXTRA_SHARP_CORNERS = "com.gathin.tvhome.SHARP_CORNERS";
    static final String EXTRA_ANIMATIONS = "com.gathin.tvhome.ANIMATIONS";
    static final String EXTRA_WINDOW_ANIM = "com.gathin.tvhome.WINDOW_ANIM";
    static final String EXTRA_FONT = "com.gathin.tvhome.FONT";
    static final String EXTRA_LIVE_SHM_BUNDLE = "com.gathin.tvhome.LIVE_SHM_BUNDLE";
    static final String EXTRA_LIVE_SHM_BINDER = "com.gathin.tvhome.LIVE_SHM_BINDER";
    static final String EXTRA_LIVE_SHM_SESSION = "com.gathin.tvhome.LIVE_SHM_SESSION";
    static final String EXTRA_WP_MOTION_ACTIVE = "com.gathin.tvhome.WP_MOTION_ACTIVE";
    static final String EXTRA_WP_MOTION_START_MS = "com.gathin.tvhome.WP_MOTION_START_MS";
    static final String EXTRA_WP_MOTION_SEED = "com.gathin.tvhome.WP_MOTION_SEED";
    static final String EXTRA_WP_MOTION_HZ = "com.gathin.tvhome.WP_MOTION_HZ";
    static final String EXTRA_REFRACT_MODAL_HZ = "com.gathin.tvhome.REFRACT_MODAL_HZ";
    static final String SHM_INTERFACE_TOKEN = "com.gathin.tvhome.ILiveBackdropShm";
    static final int SHM_TX_GET_HANDLE = android.os.IBinder.FIRST_CALL_TRANSACTION + 17;
    static final String ACTION_ADDON_DISMISSING = "com.gathin.tvhome.ACTION_ADDON_DISMISSING";
    static final String ACTION_ADDON_RESUMED = "com.gathin.tvhome.ACTION_ADDON_RESUMED";
    static final String ACTION_ADDON_INTERACTION = "com.gathin.tvhome.ACTION_ADDON_INTERACTION";
    static final String ACTION_ADDON_BACKDROP_UPDATED = "com.gathin.tvhome.ACTION_ADDON_BACKDROP_UPDATED";

    /** Cross-process SharedMemory header layout for live ~15 Hz Aerial video+UI backdrop streaming into add-ons. */
    static final int SHM_MAGIC = 0x4D544C47; // "MTLG"
    static final int SHM_VERSION = 1;
    static final int SHM_HEADER_BYTES = 64;
    static final int SHM_OFF_MAGIC = 0;
    static final int SHM_OFF_VERSION = 4;
    static final int SHM_OFF_WIDTH = 8;
    static final int SHM_OFF_HEIGHT = 12;
    static final int SHM_OFF_SLOT = 16;
    static final int SHM_OFF_SEQ = 20;
    static final int SHM_OFF_SESSION = 24;
    static final int SHM_OFF_SEED = 28;
    static final int SHM_OFF_SCREEN_W = 32;
    static final int SHM_OFF_SCREEN_H = 36;

    /** Unified Glass Material System style IDs (mirrored verbatim in GlassKit for all 8 add-ons). */
    static final int STYLE_TONAL = 0;
    static final int STYLE_OBSIDIAN = 1;
    static final int STYLE_FROST = 2;
    static final int STYLE_CLEAR = 3;
    static final int STYLE_CHROMATIC = 4;
    static final int STYLE_LIQUID_CLEAR = 5;

    static final int HOME_WALLPAPER_SHARP_W = 960;
    static final int HOME_WALLPAPER_SHARP_H = 540;
    static final int REFRACT_SHARP_W = 480;
    static final int REFRACT_SHARP_H = 270;
    static final int REFRACT_BLUR_W = 320;
    static final int REFRACT_BLUR_H = 180;

    static volatile boolean homeLiquidOpticsEnabled = true;
    static volatile boolean homeBackdropBlurEnabled = true;
    static volatile boolean nestedMenuBlurEnabled = true;
    static volatile boolean glassFrostedFillEnabled = true;
    static volatile int glassOpacity = 70;
    static volatile int glassStyle = STYLE_TONAL;

    static final class RefractionBackdrop {
        final Bitmap sharp;
        final Bitmap blur;
        final BitmapShader sharpShader;
        final BitmapShader blurShader;
        final int screenW;
        final int screenH;
        final int version;
        final boolean externalApp;
        private final Matrix sharpLocalMatrix = new Matrix();
        private final Matrix blurLocalMatrix = new Matrix();
        volatile int transformGen;
        private float motionScale = 1f;
        private float motionTx;
        private float motionTy;

        RefractionBackdrop(Bitmap sharp, Bitmap blur, int screenW, int screenH, int version) {
            this(sharp, blur, screenW, screenH, version, false);
        }

        RefractionBackdrop(Bitmap sharp, Bitmap blur, int screenW, int screenH, int version, boolean externalApp) {
            this.sharp = sharp;
            this.blur = blur;
            sharp.prepareToDraw();
            blur.prepareToDraw();
            this.screenW = Math.max(1, screenW);
            this.screenH = Math.max(1, screenH);
            this.version = version;
            this.externalApp = externalApp;
            this.sharpShader = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this.sharpShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            this.sharpLocalMatrix.setScale(this.screenW / (float) Math.max(1, sharp.getWidth()),
                    this.screenH / (float) Math.max(1, sharp.getHeight()));
            this.sharpShader.setLocalMatrix(this.sharpLocalMatrix);

            this.blurShader = new BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this.blurShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            this.blurLocalMatrix.setScale(this.screenW / (float) Math.max(1, blur.getWidth()),
                    this.screenH / (float) Math.max(1, blur.getHeight()));
            this.blurShader.setLocalMatrix(this.blurLocalMatrix);
        }

        /** Combined cache key covering both texture swaps and zero-copy Ken Burns matrix updates. */
        long shaderStateKey() {
            return (((long) version) << 32) | (transformGen & 0xFFFFFFFFL);
        }

        boolean isMotionActive() {
            return motionScale != 1f || motionTx != 0f || motionTy != 0f;
        }

        /** Zero-copy GPU shader matrix update matching WallpaperMotion's centered scale & translation. */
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

        /** Post-multiplies the active WallpaperMotion transform onto a target canvas/screen matrix. */
        void applyMotionPost(Matrix dst, int targetScreenW, int targetScreenH) {
            if (motionScale == 1f && motionTx == 0f && motionTy == 0f) return;
            float kx = targetScreenW / (float) Math.max(1, screenW);
            float ky = targetScreenH / (float) Math.max(1, screenH);
            dst.postScale(motionScale, motionScale, targetScreenW * 0.5f, targetScreenH * 0.5f);
            dst.postTranslate(motionTx * kx, motionTy * ky);
        }

        /** Restores blurShader's screen-space matrix after temporary local-space basic frosted drawing. */
        void restoreBlurMatrix() {
            blurShader.setLocalMatrix(blurLocalMatrix);
        }
    }

    private static volatile int dynamicSeedRgb = DEFAULT_SEED_RGB;
    @Nullable
    private static Bitmap sharedNoiseBitmap;
    @Nullable
    private static BitmapShader sharedNoiseShader;
    /** Live GPU HardwareBuffer screenshot captured by HomeKeyService when opening overlays over external apps. */
    @Nullable
    private static volatile Bitmap overlayBackdropBitmap;
    @Nullable
    private static volatile RefractionBackdrop overlayRefraction;
    private static volatile int overlayBackdropGen;
    @Nullable
    private static volatile RefractionBackdrop homeLiveRefraction;
    @Nullable
    private static volatile RefractionBackdrop homeWallpaperRefraction;
    /** Live double-buffered Apple TV Aerial video backdrop when Aerial live wallpaper is running on Home. */
    @Nullable
    private static volatile RefractionBackdrop homeAerialRefraction;
    /** Enables live per-frame Liquid Glass refraction as menus/modals glide open & closed. */
    private static volatile boolean liveMotionRefractionEnabled = true;
    /** Dynamic composite backdrop stack (Layer 3 / Layer 4) so stacked menus & dialogs always refract the exact layer underneath. */
    private static final class NestedLayer {
        final WeakReference<ViewGroup> source;
        final RefractionBackdrop backdrop;

        NestedLayer(ViewGroup source, RefractionBackdrop backdrop) {
            this.source = new WeakReference<>(source);
            this.backdrop = backdrop;
        }
    }

    private static final java.util.ArrayList<NestedLayer> NESTED_STACK = new java.util.ArrayList<>(4);
    @Nullable
    private static volatile RefractionBackdrop nestedRefraction;
    @Nullable
    private static volatile WeakReference<ViewGroup> nestedSourcePanel;

    private static boolean isNestedBackdrop(@Nullable RefractionBackdrop bg) {
        if (bg == null) return false;
        if (bg == nestedRefraction) return true;
        synchronized (NESTED_STACK) {
            for (int i = NESTED_STACK.size() - 1; i >= 0; i--) {
                if (NESTED_STACK.get(i).backdrop == bg) return true;
            }
        }
        return false;
    }

    @Nullable
    private static RefractionBackdrop findNestedBackdropFor(@Nullable View host) {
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
            nestedRefraction = top.backdrop;
            nestedSourcePanel = top.source;
            return;
        }
        nestedRefraction = null;
        nestedSourcePanel = null;
    }

    /** True when a live Home, Aerial, Overlay, or nested composite backdrop is available for floating submenus. */
    static boolean hasActiveBackdropForSubmenu() {
        if (findNestedBackdropFor(null) != null) return true;
        if (hasOverlayRefraction()) return true;
        if (homeAerialRefraction() != null && MainActivity.isHomeVisible()) return true;
        return activeRefractionBackdrop() != null;
    }
    private static volatile int backdropVersionCounter = 1;
    @Nullable
    private static volatile byte[] cachedJpegBytes;
    private static volatile int cachedJpegVersion = -1;
    @Nullable
    private static volatile ExecutorService refractExec;
    @Nullable
    private static volatile Handler mainHandler;
    private static final java.util.Map<Long, RenderEffect> EFFECT_CACHE = new java.util.HashMap<>();
    private static int effectCacheSeed = -1;
    private static int effectCacheStyle = -1;
    private static final java.util.ArrayDeque<RuntimeShader> LIQUID_SHADER_POOL = new java.util.ArrayDeque<>();
    private static final Object BLUR_SCRATCH_LOCK = new Object();
    @Nullable
    private static int[] blurPxScratch;
    @Nullable
    private static int[] blurTmpScratch;

    /** Pre-warms Skia's AGSL shaders and RenderEffect blur caches off the first menu/modal open. */
    static void warmUpLiquidShader() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        synchronized (LIQUID_SHADER_POOL) {
            while (LIQUID_SHADER_POOL.size() < 4) {
                try {
                    LIQUID_SHADER_POOL.addLast(new RuntimeShader(LIQUID_GLASS_PANEL_AGSL));
                } catch (RuntimeException ignored) {
                    return;
                }
            }
        }
    }

    /** Pre-warms all AGSL shaders + full-screen & nested Material 3 Expressive RenderEffects once after first frame. */
    static void warmUpResources(float density) {
        warmUpLiquidShader();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            createBackdropBlurEffect(density, SHADE_BLUR_RADIUS_DP, true, Shader.TileMode.CLAMP);
            createBackdropBlurEffect(density, NESTED_BLUR_RADIUS_DP, true, Shader.TileMode.DECAL);
        }
    }

    @Nullable
    static RuntimeShader acquireLiquidShader() {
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

    static void recycleLiquidShader(@Nullable RuntimeShader shader) {
        if (shader == null) return;
        synchronized (LIQUID_SHADER_POOL) {
            if (LIQUID_SHADER_POOL.size() < 8) LIQUID_SHADER_POOL.addLast(shader);
        }
    }

    /**
     * Draws only the outer curved bezel ring (4 non-overlapping edge strips) around the flat interior hole
     * where {@code distIn >= bezel}, skipping 50–85% of fragment shader pixels on modals, menus, and Dock.
     */
    static void drawBezelRing(Canvas canvas, float left, float top, float right, float bottom,
                              float radius, float bezel, Paint paint) {
        float w = right - left;
        float h = bottom - top;
        float holeInset = (float) Math.ceil(Math.max(bezel + 2f, (bezel + 2f) * 0.70711f + radius * 0.29289f));
        if (w <= 2f * holeInset + 4f || h <= 2f * holeInset + 4f) {
            canvas.drawRect(left, top, right, bottom, paint);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Punch out the transparent interior (distIn >= bezel) and draw the bezel as one
            // unbroken quad so fractional coordinates / AA never leave a 1px corner seam.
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

    private ExpressiveGlass() { }

    private static Handler mainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        return h;
    }

    private static ExecutorService refractExec() {
        ExecutorService e = refractExec;
        if (e == null) {
            synchronized (ExpressiveGlass.class) {
                e = refractExec;
                if (e == null) {
                    e = Executors.newSingleThreadExecutor(r -> {
                        Thread t = new Thread(r, "liquid-refract");
                        t.setPriority(Thread.NORM_PRIORITY);
                        return t;
                    });
                    refractExec = e;
                }
            }
        }
        return e;
    }

    static void setOverlayBackdrop(@Nullable Bitmap bitmap) {
        setOverlayBackdrop(bitmap, null);
    }

    static void setOverlayBackdrop(@Nullable Bitmap bitmap, @Nullable Runnable onRefractionReady) {
        Bitmap valid = (bitmap != null && !bitmap.isRecycled()) ? bitmap : null;
        overlayBackdropBitmap = valid;
        if (valid != null) {
            overlayBackdropGen++;
            final int sw = Math.max(1, valid.getWidth());
            final int sh = Math.max(1, valid.getHeight());
            refractExec().execute(() -> {
                if (overlayBackdropBitmap != valid || valid.isRecycled()) {
                    if (onRefractionReady != null) mainHandler().post(onRefractionReady);
                    return;
                }
                RefractionBackdrop built = buildRefractionBackdrop(valid, sw, sh, true);
                if (built != null && overlayBackdropBitmap == valid) {
                    overlayRefraction = built;
                    preEncodeJpegIfCurrent(built);
                    mainHandler().post(() -> {
                        MainActivity.refreshLiveLiquidPanels();
                        if (onRefractionReady != null) onRefractionReady.run();
                    });
                } else if (onRefractionReady != null) {
                    mainHandler().post(onRefractionReady);
                }
            });
        } else {
            overlayRefraction = null;
            if (onRefractionReady != null) mainHandler().post(onRefractionReady);
        }
    }

    static int overlayBackdropGeneration() {
        return overlayBackdropGen;
    }

    static boolean hasOverlayRefraction() {
        RefractionBackdrop ov = overlayRefraction;
        return ov != null && !ov.sharp.isRecycled() && !ov.blur.isRecycled();
    }

    static void clearOverlayBackdropIfGeneration(int expectedGen) {
        if (overlayBackdropGen == expectedGen) {
            clearOverlayBackdrop();
        }
    }

    static void setHomeWallpaperBackdrop(@Nullable Bitmap sharp, @Nullable Bitmap blur, int screenW, int screenH) {
        // Invalidate any prior Home live-window snapshot, nested backdrop & cached add-on JPEG so open
        // modals/popups (Media Mini-Player, Folders, Recents, Control Center, Settings) immediately switch
        // to the newly loaded wallpaper instead of clinging to a stale PixelCopy of the old wallpaper.
        homeLiveRefraction = null;
        nestedRefraction = null;
        nestedSourcePanel = null;
        cachedJpegBytes = null;
        cachedJpegVersion = -1;
        if (sharp == null || blur == null || sharp.isRecycled() || blur.isRecycled()) {
            homeWallpaperRefraction = null;
            return;
        }
        homeWallpaperRefraction = new RefractionBackdrop(sharp, blur, screenW, screenH, ++backdropVersionCounter, false);
    }

    /**
     * Publishes a freshly sampled live Home Aerial video frame for BOTH Layer-1 Home chrome
     * (Dock, Top Pills, Liquid Clock) and Layer-2 floating modals/menus over Home.
     */
    static void setHomeAerialLiveBackdrop(@Nullable Bitmap sharp, @Nullable Bitmap blur, int screenW, int screenH) {
        setHomeAerialLiveBackdrop(sharp, blur, sharp, blur, screenW, screenH);
    }

    /**
     * Separates Layer-1 Home chrome ({@code rawSharp}/{@code rawBlur} = pure moving video, so Dock/Pills/Clock
     * never refract themselves) from Layer-2 floating modals/menus/blur veil/add-ons ({@code compSharp}/{@code compBlur}
     * = moving video composited with Home icons, dock, and clock).
     */
    static void setHomeAerialLiveBackdrop(@Nullable Bitmap rawSharp, @Nullable Bitmap rawBlur,
                                          @Nullable Bitmap compSharp, @Nullable Bitmap compBlur,
                                          int screenW, int screenH) {
        if (rawSharp == null || rawBlur == null || rawSharp.isRecycled() || rawBlur.isRecycled()) {
            homeAerialRefraction = null;
            return;
        }
        RefractionBackdrop rawNext = new RefractionBackdrop(rawSharp, rawBlur, screenW, screenH, ++backdropVersionCounter, false);
        homeWallpaperRefraction = rawNext;
        if (compSharp != null && compBlur != null && !compSharp.isRecycled() && !compBlur.isRecycled()
                && (compSharp != rawSharp || compBlur != rawBlur)) {
            homeAerialRefraction = new RefractionBackdrop(compSharp, compBlur, screenW, screenH, ++backdropVersionCounter, false);
        } else {
            homeAerialRefraction = rawNext;
        }
    }

    static void clearHomeAerialLiveBackdrop() {
        homeAerialRefraction = null;
    }

    static boolean hasHomeAerialLiveBackdrop() {
        RefractionBackdrop a = homeAerialRefraction;
        return a != null && !a.sharp.isRecycled() && !a.blur.isRecycled();
    }

    @Nullable
    static RefractionBackdrop homeAerialRefraction() {
        RefractionBackdrop a = homeAerialRefraction;
        return (a != null && !a.sharp.isRecycled() && !a.blur.isRecycled()) ? a : null;
    }

    static boolean isLiveMotionRefractionEnabled() {
        return liveMotionRefractionEnabled;
    }

    static void setLiveMotionRefractionEnabled(boolean enabled) {
        liveMotionRefractionEnabled = enabled;
    }

    private static int modalMotionDepth;
    private static long modalMotionDeadlineMs;

    /**
     * Temporarily pauses 15 Hz CPU Aerial video sampling during the ~220-330 ms enter/exit glide of
     * a Liquid Glass panel so Mali-G310 dedicates 100% of those frames to 60 FPS motion refraction.
     * Protected by an upper deadline so it can never wedge if an animation is aborted unexpectedly.
     */
    static void beginModalMotion(long durationMs) {
        modalMotionDepth++;
        long cap = SystemClock.uptimeMillis() + Math.min(600L, Math.max(120L, durationMs + 80L));
        if (cap > modalMotionDeadlineMs) modalMotionDeadlineMs = cap;
    }

    static void endModalMotion() {
        if (modalMotionDepth > 0) modalMotionDepth--;
        if (modalMotionDepth == 0) {
            modalMotionDeadlineMs = 0L;
            MainActivity.requestImmediateAerialSample();
        }
    }

    static boolean isModalMotionActive() {
        if (!isModalMotionActiveAt(modalMotionDepth, SystemClock.uptimeMillis(), modalMotionDeadlineMs)) {
            modalMotionDepth = 0;
            modalMotionDeadlineMs = 0L;
            return false;
        }
        return true;
    }

    /** Pure-JVM helper for unit testing modal motion pause depth + deadline auto-expiry. */
    static boolean isModalMotionActiveAt(int depth, long nowMs, long deadlineMs) {
        return depth > 0 && nowMs <= deadlineMs;
    }

    /** Pure-JVM SharedMemory total byte size for double-buffered sharp+blur ARGB_8888 planes. */
    static int shmTotalBytes(int w, int h) {
        if (w <= 0 || h <= 0) return 0;
        int plane = w * h * 4;
        return SHM_HEADER_BYTES + plane * 4;
    }

    /** Pure-JVM byte offset of slot 0/1 sharp or blur ARGB_8888 plane inside SharedMemory. */
    static int shmPlaneOffset(int w, int h, int slot, boolean blurPlane) {
        int plane = w * h * 4;
        int s = (slot & 1);
        return SHM_HEADER_BYTES + s * (plane * 2) + (blurPlane ? plane : 0);
    }

    /**
     * Pure-JVM fast integer Porter-Duff SRC_OVER composite of a transparent Home UI foreground layer
     * ({@code uiPx}, straight ARGB_8888) over an opaque live Aerial video frame ({@code videoPx}).
     */
    static void compositeUiOverVideo(int[] videoPx, int[] uiPx, int[] dstPx, int count) {
        int n = Math.min(count, Math.min(videoPx.length, Math.min(uiPx.length, dstPx.length)));
        for (int i = 0; i < n; i++) {
            int fg = uiPx[i];
            int a = (fg >>> 24) & 0xFF;
            if (a == 0) {
                dstPx[i] = videoPx[i] | 0xFF000000;
            } else if (a == 255) {
                dstPx[i] = fg;
            } else {
                int inv = 255 - a;
                int bg = videoPx[i];
                int r = (((fg >> 16) & 0xFF) * a + ((bg >> 16) & 0xFF) * inv + 127) / 255;
                int g = (((fg >> 8) & 0xFF) * a + ((bg >> 8) & 0xFF) * inv + 127) / 255;
                int b = ((fg & 0xFF) * a + (bg & 0xFF) * inv + 127) / 255;
                dstPx[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
    }

    /**
     * Compact menus/submenus/dropdowns/mini-player run true 1:1 60 Hz live optical refraction during motion
     * (zero sawtooth jitter on Mali-G310). Larger sliding modals (Recents, Folders, Control Center, Settings,
     * All Apps) animate as a locked 60 FPS GPU layer with pre-solved resting coordinates + smooth 180 ms
     * GPU RenderNode crossfade whenever live Home UI captures settle behind the glass.
     */
    static boolean shouldUseLiveMotionRefraction(boolean featureEnabled, boolean liquidOpticsEnabled,
                                                 boolean homeBlurEnabled, boolean isCompactPanel,
                                                 boolean aerialActive) {
        return featureEnabled && liquidOpticsEnabled && isCompactPanel;
    }

    /**
     * Logical per-surface live refraction cadence (ms) based on window footprint so Dock/Pills & small
     * menus run at higher Hz while large modals stay locked at 60 FPS motion on Mali-G310:
     * - Tier 1 (compact menus, submenus, dropdowns, mini-player, <=14% screen area): 16 ms (~60 Hz)
     * - Tier 2 (medium panels: Control Center, Folders, Recents, add-on modals, <=42%): 33 ms (~30 Hz)
     * - Tier 3 (large full-screen windows: Settings, All Apps, Discover, >42%): 50 ms (~20 Hz)
     */
    static long liveMotionRefractionIntervalMs(int panelW, int panelH, int screenW, int screenH,
                                               boolean isCompactHint) {
        if (isCompactHint) return 16L;
        if (panelW <= 0 || panelH <= 0 || screenW <= 0 || screenH <= 0) return 33L;
        float areaRatio = ((float) panelW * (float) panelH) / ((float) screenW * (float) screenH);
        if (areaRatio <= 0.14f) return 16L;
        if (areaRatio <= 0.42f) return 33L;
        return 50L;
    }

    static final int REFRACT_RES_TIER_NATIVE = 6;
    static final int MAX_AERIAL_NATIVE_W = 1920;
    static final int MAX_AERIAL_NATIVE_H = 1080;
    static final int MAX_AERIAL_BLUR_W = 480;
    static final int MAX_AERIAL_BLUR_H = 270;
    static final int MAX_SHM_W = 960;
    static final int MAX_SHM_H = 540;

    static final int[] REFRACT_RES_W = {240, 320, 480, 640, 960, 1280, 0};
    static final int[] REFRACT_RES_H = {135, 180, 270, 360, 540, 720, 0};
    static final int[] REFRACT_BLUR_R = {8, 10, 14, 14, 14, 14, 14};
    static final int[] REFRACT_HZ_HOME_STEPS = {2, 4, 8, 12, 15, 20, 30, 45, 60};
    static final int[] REFRACT_HZ_MODALS_STEPS = {1, 2, 4, 5, 8, 12, 15, 20, 30, 45, 60};
    static final int[] REFRACT_HZ_BEHIND_STEPS = {0, 1, 2, 4, 5, 8, 12, 15, 20, 30, 60};
    static final int[] REFRACT_HZ_BASIC_STEPS = {1, 3, 5, 8, 12, 15, 20, 30, 60};

    private static volatile boolean sharpCornersEnabled = false;
    private static volatile int refractResolutionTier = 1;
    private static volatile int refractHomeHz = 12;
    private static volatile int refractModalHz = 5;
    private static volatile int refractBehindHz = 2;
    private static volatile int refractBasicHz = 8;
    private static volatile long modalInteractionUntilMs;
    @Nullable
    private static volatile Runnable modalInteractionListener;

    static void setModalInteractionListener(@Nullable Runnable listener) {
        modalInteractionListener = listener;
    }

    /** Temporarily yields background wallpaper/refraction ticks during active D-pad/scroll bursts inside modals. */
    static void noteModalInteraction() {
        modalInteractionUntilMs = SystemClock.uptimeMillis() + 450L;
        Runnable listener = modalInteractionListener;
        if (listener != null) listener.run();
    }

    static boolean isModalInteractionActive() {
        return SystemClock.uptimeMillis() < modalInteractionUntilMs;
    }

    static boolean isSharpCornersEnabled() {
        return sharpCornersEnabled;
    }

    static void setSharpCornersEnabled(boolean enabled) {
        if (sharpCornersEnabled == enabled) return;
        sharpCornersEnabled = enabled;
        GlassView.clearGlowCache();
    }

    static float effectiveRadiusPx(float radiusPx) {
        return sharpCornersEnabled ? 0f : Math.max(0f, radiusPx);
    }

    static float effectiveRadiusDp(float radiusDp) {
        return sharpCornersEnabled ? 0f : Math.max(0f, radiusDp);
    }

    static int clampRefractResolutionTier(int tier) {
        return Math.max(0, Math.min(REFRACT_RES_W.length - 1, tier));
    }

    static int clampToStep(int value, int[] steps) {
        if (steps == null || steps.length == 0) return Math.max(1, value);
        int best = steps[0];
        int bestDiff = Math.abs(value - best);
        for (int i = 1; i < steps.length; i++) {
            int d = Math.abs(value - steps[i]);
            if (d < bestDiff) {
                bestDiff = d;
                best = steps[i];
            }
        }
        return best;
    }

    static int stepIndex(int value, int[] steps) {
        int clamped = clampToStep(value, steps);
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == clamped) return i;
        }
        return 0;
    }

    static int refractResolutionTier() {
        return refractResolutionTier;
    }

    static void setRefractResolutionTier(int tier) {
        refractResolutionTier = clampRefractResolutionTier(tier);
    }

    static int aerialSampleWidthForTier(int tier) {
        return aerialSampleWidthForTier(tier, MAX_AERIAL_NATIVE_W, MAX_AERIAL_NATIVE_H);
    }

    static int aerialSampleHeightForTier(int tier) {
        return aerialSampleHeightForTier(tier, MAX_AERIAL_NATIVE_W, MAX_AERIAL_NATIVE_H);
    }

    static int aerialSampleWidthForTier(int tier, int screenW, int screenH) {
        int t = clampRefractResolutionTier(tier);
        int fixed = REFRACT_RES_W[t];
        if (fixed > 0) return fixed;
        int sw = screenW > 0 ? screenW : MAX_AERIAL_NATIVE_W;
        int sh = screenH > 0 ? screenH : MAX_AERIAL_NATIVE_H;
        float scale = Math.min(1f, Math.min(MAX_AERIAL_NATIVE_W / (float) sw, MAX_AERIAL_NATIVE_H / (float) sh));
        int w = Math.max(240, Math.round(sw * scale));
        return (w & ~1);
    }

    static int aerialSampleHeightForTier(int tier, int screenW, int screenH) {
        int t = clampRefractResolutionTier(tier);
        int fixed = REFRACT_RES_H[t];
        if (fixed > 0) return fixed;
        int sw = screenW > 0 ? screenW : MAX_AERIAL_NATIVE_W;
        int sh = screenH > 0 ? screenH : MAX_AERIAL_NATIVE_H;
        float scale = Math.min(1f, Math.min(MAX_AERIAL_NATIVE_W / (float) sw, MAX_AERIAL_NATIVE_H / (float) sh));
        int h = Math.max(135, Math.round(sh * scale));
        return (h & ~1);
    }

    static int aerialBlurRadiusForTier(int tier) {
        return REFRACT_BLUR_R[clampRefractResolutionTier(tier)];
    }

    /** Caps the soft blurred plane at 480x270 so even 720p / Native 1080p sharp sampling blurs in < 0.7 ms. */
    static int aerialBlurWidthForSample(int sampleW) {
        return Math.max(64, Math.min(sampleW, MAX_AERIAL_BLUR_W));
    }

    static int aerialBlurHeightForSample(int sampleH) {
        return Math.max(36, Math.min(sampleH, MAX_AERIAL_BLUR_H));
    }

    /** Caps cross-process add-on SharedMemory planes at 960x540 (compatible with GlassKit & low ashmem footprint). */
    static int shmWidthForSample(int sampleW) {
        return Math.max(64, Math.min(sampleW, MAX_SHM_W));
    }

    static int shmHeightForSample(int sampleH) {
        return Math.max(36, Math.min(sampleH, MAX_SHM_H));
    }

    /** Fast fixed-point nearest/center ARGB downsample (zero allocations, ~0.3 ms for 1920x1080 -> 480x270). */
    static void downsampleArgb(int[] src, int sw, int sh, int[] dst, int dw, int dh) {
        if (sw == dw && sh == dh) {
            System.arraycopy(src, 0, dst, 0, Math.min(src.length, dst.length));
            return;
        }
        int stepX = (sw << 16) / Math.max(1, dw);
        int stepY = (sh << 16) / Math.max(1, dh);
        int syFixed = stepY >> 1;
        for (int y = 0; y < dh; y++) {
            int sy = syFixed >>> 16;
            if (sy >= sh) sy = sh - 1;
            int srcRow = sy * sw;
            int dstRow = y * dw;
            int sxFixed = stepX >> 1;
            for (int x = 0; x < dw; x++) {
                int sx = sxFixed >>> 16;
                if (sx >= sw) sx = sw - 1;
                dst[dstRow + x] = src[srcRow + sx];
                sxFixed += stepX;
            }
            syFixed += stepY;
        }
    }

    static int aerialSampleWidth() {
        return aerialSampleWidthForTier(refractResolutionTier);
    }

    static int aerialSampleHeight() {
        return aerialSampleHeightForTier(refractResolutionTier);
    }

    static int aerialBlurRadius() {
        return aerialBlurRadiusForTier(refractResolutionTier);
    }

    static int refractHomeHz() {
        return refractHomeHz;
    }

    static void setRefractHomeHz(int hz) {
        refractHomeHz = clampToStep(hz, REFRACT_HZ_HOME_STEPS);
    }

    static int refractModalHz() {
        return refractModalHz;
    }

    static void setRefractModalHz(int hz) {
        refractModalHz = clampToStep(hz, REFRACT_HZ_MODALS_STEPS);
    }

    static int refractBehindHz() {
        return refractBehindHz;
    }

    static void setRefractBehindHz(int hz) {
        refractBehindHz = clampToStep(hz, REFRACT_HZ_BEHIND_STEPS);
    }

    /** Refresh interval (ms) for visible Home dock/pills behind open menus, or {@code Long.MAX_VALUE} when paused (0 Hz). */
    static long refractBehindIntervalMs() {
        return refractBehindHz <= 0 ? Long.MAX_VALUE : hzToIntervalMs(refractBehindHz);
    }

    static int refractBasicHz() {
        return refractBasicHz;
    }

    static void setRefractBasicHz(int hz) {
        refractBasicHz = clampToStep(hz, REFRACT_HZ_BASIC_STEPS);
    }

    static long hzToIntervalMs(int hz) {
        if (hz >= 60) return 0L;
        return Math.max(16L, Math.round(1000.0 / Math.max(1, hz)));
    }

    /**
     * Live Aerial video glass sampling cadence (ms): driven by user-configurable Home & Modal Hz sliders
     * when Live Motion Refraction is ON, and calm low-power updates (~3 Hz / ~2 Hz) when OFF.
     */
    static long aerialSampleIntervalMs(boolean hasOpenModalOrAddon) {
        if (liveMotionRefractionEnabled) {
            return hasOpenModalOrAddon ? hzToIntervalMs(refractModalHz) : hzToIntervalMs(refractHomeHz);
        }
        return hasOpenModalOrAddon ? 500L : 330L;
    }

    /** Basic-mode (Liquid Optics OFF, frosted fill / backdrop blur ON) Aerial sampling cadence (ms). */
    static long aerialBasicSampleIntervalMs(boolean hasOpenModalOrAddon) {
        int hz = hasOpenModalOrAddon ? Math.max(1, (refractBasicHz + 1) / 2) : refractBasicHz;
        return hzToIntervalMs(hz);
    }

    /** Effective refresh rate (Hz) for open modals and cross-process add-ons over moving Home wallpapers. */
    static int effectiveModalMotionHz() {
        if (!homeLiquidOpticsEnabled) {
            return Math.max(1, (refractBasicHz + 1) / 2);
        }
        return liveMotionRefractionEnabled ? refractModalHz : 2;
    }

    static boolean shouldUseLiveMotionRefraction(boolean isCompactPanel) {
        return shouldUseLiveMotionRefraction(
                liveMotionRefractionEnabled,
                homeLiquidOpticsEnabled,
                homeBackdropBlurEnabled,
                isCompactPanel,
                hasHomeAerialLiveBackdrop());
    }

    static boolean isHomeLiquidOpticsEnabled() {
        return homeLiquidOpticsEnabled;
    }

    static void setHomeLiquidOpticsEnabled(boolean enabled) {
        homeLiquidOpticsEnabled = enabled;
        if (!enabled) homeAerialRefraction = null;
    }

    static boolean isHomeBackdropBlurEnabled() {
        return homeBackdropBlurEnabled;
    }

    static void setHomeBackdropBlurEnabled(boolean enabled) {
        homeBackdropBlurEnabled = enabled;
    }

    static boolean isNestedMenuBlurEnabled() {
        return nestedMenuBlurEnabled;
    }

    static void setNestedMenuBlurEnabled(boolean enabled) {
        nestedMenuBlurEnabled = enabled;
    }

    static boolean isGlassFrostedFillEnabled() {
        return glassFrostedFillEnabled;
    }

    static void setGlassFrostedFillEnabled(boolean enabled) {
        glassFrostedFillEnabled = enabled;
    }

    static int glassOpacity() {
        return glassOpacity;
    }

    static void setGlassOpacity(int opacity) {
        glassOpacity = Math.max(0, Math.min(100, opacity));
    }

    static int glassStyle() {
        return glassStyle;
    }

    static void setGlassStyle(int style) {
        int clamped = (style >= STYLE_TONAL && style <= STYLE_LIQUID_CLEAR) ? style : STYLE_TONAL;
        if (glassStyle == clamped) return;
        glassStyle = clamped;
        synchronized (EFFECT_CACHE) {
            EFFECT_CACHE.clear();
            effectCacheStyle = -1;
        }
    }

    static boolean isLightGlass() {
        return glassStyle == STYLE_FROST;
    }

    static boolean isLightGlass(int style) {
        return style == STYLE_FROST;
    }

    static boolean isLiquidClear() {
        return glassStyle == STYLE_LIQUID_CLEAR;
    }

    static boolean isLiquidClear(int style) {
        return style == STYLE_LIQUID_CLEAR;
    }

    /** Always keeps uSharp crisp at the user's Live Refraction Quality tier across all 6 glass styles
     *  so Dock, Top Pills, Media Mini-Player, and Liquid Clock match large menus and context menus. */
    static boolean wantsCrispBackdrop() {
        return true;
    }

    static int styleFromKey(@Nullable String key) {
        if (FeaturePrefs.GLASS_OBSIDIAN.equals(key)) return STYLE_OBSIDIAN;
        if (FeaturePrefs.GLASS_FROST.equals(key)) return STYLE_FROST;
        if (FeaturePrefs.GLASS_CLEAR.equals(key)) return STYLE_CLEAR;
        if (FeaturePrefs.GLASS_LIQUID.equals(key)) return STYLE_LIQUID_CLEAR;
        if (FeaturePrefs.GLASS_CHROMATIC.equals(key)) return STYLE_CHROMATIC;
        return STYLE_TONAL;
    }

    static int resolveAutoStyle(boolean isDay) {
        return isDay ? STYLE_FROST : STYLE_TONAL;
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

    /**
     * Opacity-aware interior dim / frost lift scalar: preserves full style character across 30..100%
     * and smoothly relaxes toward neutral crystal/frosted glass (1.0 dark dim / 0.0 frost lift) as
     * opacity slides from 30% down to 0%.
     */
    static float interiorDimForStyle(int style, int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        float k = clamped >= 30 ? 1.0f : (clamped / 30f);
        if (style == STYLE_FROST) {
            return k;
        }
        float base = interiorDimForStyle(style);
        return 1.0f - (1.0f - base) * k;
    }

    /**
     * Matching brightness/lift scalar when {@code frostedFill == false} and the panel floats directly
     * over {@link #createBackdropBlurEffect}'s outer blurred veil (no per-panel interior blur pass).
     */
    static float backdropVeilDimForStyle(int style) {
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

    /**
     * Shared backdrop {@link android.graphics.LightingColorFilter} for Dock, Top Pills, and Modal Panels,
     * matched 1:1 with {@link #interiorDimForStyle(int, int)} so bezel and interior never diverge at any 0..100% stop.
     */
    @Nullable
    static android.graphics.ColorFilter createBackdropFilter(int style, int opacityPercent) {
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

    @Nullable
    private static volatile Bitmap homeAmbientBmp;
    private static volatile int homeAmbientColor;
    private static volatile float homeAmbientAlpha;
    @Nullable
    private static volatile Bitmap homeHeroArtBmp;
    private static volatile float homeHeroArtAlpha;
    private static volatile int homeAmbientGen;

    /**
     * Shares lightweight references to MainActivity's existing ambient-glow and hero-art bitmaps (0 extra RAM)
     * so compact popups over live Ken Burns motion (e.g. Media Mini-Player) still reflect the focused app's glow.
     */
    static void setHomeAmbientOverlay(@Nullable Bitmap ambientBmp, int ambientColorRgb, float ambientAlpha,
                                      @Nullable Bitmap heroArtBmp, float heroArtAlpha) {
        int c = ambientColorRgb & 0x00FFFFFF;
        float aa = Math.max(0f, Math.min(1f, ambientAlpha));
        float ha = Math.max(0f, Math.min(1f, heroArtAlpha));
        if (homeAmbientBmp == ambientBmp && homeAmbientColor == c
                && Math.abs(homeAmbientAlpha - aa) < 0.008f
                && homeHeroArtBmp == heroArtBmp
                && Math.abs(homeHeroArtAlpha - ha) < 0.008f) {
            return;
        }
        homeAmbientBmp = ambientBmp;
        homeAmbientColor = c;
        homeAmbientAlpha = aa;
        homeHeroArtBmp = heroArtBmp;
        homeHeroArtAlpha = ha;
        homeAmbientGen++;
    }

    static void clearHomeLiveBackdrop() {
        homeLiveRefraction = null;
    }

    static boolean hasFreshHomeLiveBackdrop() {
        RefractionBackdrop hl = homeLiveRefraction;
        return hl != null && !hl.sharp.isRecycled() && !hl.blur.isRecycled();
    }

    @Nullable
    static RefractionBackdrop homeLiveRefraction() {
        RefractionBackdrop hl = homeLiveRefraction;
        return (hl != null && !hl.sharp.isRecycled() && !hl.blur.isRecycled()) ? hl : null;
    }

    @Nullable
    static RefractionBackdrop homeWallpaperRefraction() {
        RefractionBackdrop b = homeWallpaperRefraction;
        return (b != null && !b.sharp.isRecycled() && !b.blur.isRecycled()) ? b : null;
    }

    /** Updates the static Home wallpaper shader matrices in place (zero copies/allocations) for Ken Burns motion. */
    static boolean applyHomeWallpaperMotionTransform(float scale, float tx, float ty) {
        RefractionBackdrop b = homeWallpaperRefraction;
        if (b == null || b.sharp.isRecycled() || b.blur.isRecycled()) return false;
        return b.setMotionTransform(scale, tx, ty);
    }

    /** Applies the active Home wallpaper motion transform to a caller's screen-space frosted blur matrix. */
    static void applyHomeWallpaperMotionToMatrix(Matrix dst, int screenW, int screenH) {
        if (homeAerialRefraction != null) return;
        RefractionBackdrop b = homeWallpaperRefraction;
        if (b != null) b.applyMotionPost(dst, screenW, screenH);
    }

    @Nullable
    static RefractionBackdrop activeRefractionBackdrop() {
        RefractionBackdrop ov = overlayRefraction;
        if (ov != null && !ov.sharp.isRecycled() && !ov.blur.isRecycled()) return ov;
        RefractionBackdrop hl = homeLiveRefraction;
        if (hl != null && !hl.sharp.isRecycled() && !hl.blur.isRecycled()) return hl;
        return homeWallpaperRefraction();
    }

    private static final Object CAPTURE_LOCK = new Object();
    private static boolean captureInFlight;
    private static final java.util.ArrayList<Runnable> CAPTURE_CALLBACKS = new java.util.ArrayList<>(4);

    private static void drainCaptureCallbacks() {
        final java.util.ArrayList<Runnable> toRun;
        synchronized (CAPTURE_LOCK) {
            captureInFlight = false;
            toRun = new java.util.ArrayList<>(CAPTURE_CALLBACKS);
            CAPTURE_CALLBACKS.clear();
        }
        for (int i = 0, n = toRun.size(); i < n; i++) {
            Runnable r = toRun.get(i);
            if (r != null) r.run();
        }
    }

    /** Captures the live Home window (including wallpaper, dock, and colorful icons) via GPU PixelCopy for dynamic glass refraction. */
    static void captureHomeWindowForRefraction(@Nullable Window window, @Nullable Runnable onReady) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            if (onReady != null) onReady.run();
            return;
        }
        View decor = window.peekDecorView();
        int sw = decor != null ? decor.getWidth() : 0;
        int sh = decor != null ? decor.getHeight() : 0;
        if (sw <= 0 || sh <= 0) {
            if (onReady != null) onReady.run();
            return;
        }
        synchronized (CAPTURE_LOCK) {
            if (onReady != null) CAPTURE_CALLBACKS.add(onReady);
            if (captureInFlight) return;
            captureInFlight = true;
        }
        try {
            // Always capture crisp uSharp respecting the user's Live Refraction Quality resolution tier so
            // curved Liquid Glass 2.0 bezels & crystal interiors stay seamless whether Home backdrop blur is ON or OFF.
            final int tierW = aerialSampleWidthForTier(refractResolutionTier, sw, sh);
            final int tierH = aerialSampleHeightForTier(refractResolutionTier, sw, sh);
            final int capW = Math.min(HOME_WALLPAPER_SHARP_W, tierW);
            final int capH = Math.min(HOME_WALLPAPER_SHARP_H, tierH);
            Bitmap dest = Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888);
            Handler main = mainHandler();
            PixelCopy.request(window, dest, result -> {
                if (result == PixelCopy.SUCCESS) {
                    refractExec().execute(() -> {
                        Bitmap blur = makeFastBlurred(dest, REFRACT_BLUR_W, REFRACT_BLUR_H, false);
                        if (blur != null) {
                            RefractionBackdrop built = new RefractionBackdrop(dest, blur, sw, sh, ++backdropVersionCounter, false);
                            homeLiveRefraction = built;
                            main.post(ExpressiveGlass::drainCaptureCallbacks);
                            preEncodeJpegIfCurrent(built);
                        } else {
                            dest.recycle();
                            main.post(ExpressiveGlass::drainCaptureCallbacks);
                        }
                    });
                } else {
                    dest.recycle();
                    drainCaptureCallbacks();
                }
            }, main);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            drainCaptureCallbacks();
        }
    }

    @Nullable
    private static byte[] compressBackdropForIntent(Bitmap sharp) {
        Bitmap scaled = null;
        try {
            Bitmap src = sharp;
            if (sharp.getWidth() > HOME_WALLPAPER_SHARP_W || sharp.getHeight() > HOME_WALLPAPER_SHARP_H) {
                float s = Math.min(HOME_WALLPAPER_SHARP_W / (float) sharp.getWidth(),
                        HOME_WALLPAPER_SHARP_H / (float) sharp.getHeight());
                int dw = Math.max(64, Math.round(sharp.getWidth() * s));
                int dh = Math.max(36, Math.round(sharp.getHeight() * s));
                scaled = Bitmap.createScaledBitmap(sharp, dw, dh, true);
                src = scaled;
            }
            int quality = src.getWidth() >= HOME_WALLPAPER_SHARP_W ? 72 : 76;
            ByteArrayOutputStream out = new ByteArrayOutputStream(40960);
            src.compress(Bitmap.CompressFormat.JPEG, quality, out);
            byte[] bytes = out.toByteArray();
            if (bytes.length > 180_000) {
                out.reset();
                src.compress(Bitmap.CompressFormat.JPEG, 56, out);
                bytes = out.toByteArray();
            }
            return bytes;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        } finally {
            if (scaled != null && scaled != sharp && !scaled.isRecycled()) {
                scaled.recycle();
            }
        }
    }

    private static void preEncodeJpegIfCurrent(RefractionBackdrop bg) {
        if (bg == null || bg.sharp.isRecycled() || cachedJpegVersion == bg.version) return;
        byte[] bytes = compressBackdropForIntent(bg.sharp);
        if (bytes != null) {
            cachedJpegBytes = bytes;
            cachedJpegVersion = bg.version;
        }
    }

    /** Encodes the active refraction backdrop into a compact JPEG for cross-process add-on Intents. */
    @Nullable
    static byte[] encodeActiveBackdropJpeg() {
        return encodeBackdropJpeg(activeRefractionBackdrop());
    }

    /**
     * Encodes the exact matching refraction backdrop for cross-process add-on Intents:
     * strictly uses Home backdrop when {@code overHome == true} and external-app backdrop when {@code overHome == false},
     * preventing stale external-app screenshots from leaking onto Home add-ons or Home wallpaper onto external apps.
     */
    @Nullable
    static byte[] encodeHomeWallpaperBackdropJpeg() {
        return encodeBackdropJpeg(homeWallpaperRefraction());
    }

    @Nullable
    static byte[] encodeActiveBackdropJpeg(boolean overHome) {
        RefractionBackdrop bg;
        if (overHome) {
            bg = homeAerialRefraction();
            if (bg == null) bg = homeLiveRefraction();
            if (bg == null) bg = homeWallpaperRefraction();
        } else {
            RefractionBackdrop ov = overlayRefraction;
            bg = (ov != null && !ov.sharp.isRecycled() && !ov.blur.isRecycled()) ? ov : null;
        }
        return encodeBackdropJpeg(bg);
    }

    @Nullable
    private static byte[] encodeBackdropJpeg(@Nullable RefractionBackdrop bg) {
        if (bg == null || bg.sharp.isRecycled()) return null;
        if (cachedJpegVersion == bg.version && cachedJpegBytes != null) {
            return cachedJpegBytes;
        }
        byte[] bytes = compressBackdropForIntent(bg.sharp);
        if (bytes != null) {
            cachedJpegBytes = bytes;
            cachedJpegVersion = bg.version;
        }
        return bytes;
    }

    @Nullable
    static RefractionBackdrop buildRefractionBackdrop(@Nullable Bitmap src, int screenW, int screenH) {
        return buildRefractionBackdrop(src, screenW, screenH, false);
    }

    @Nullable
    static RefractionBackdrop buildRefractionBackdrop(@Nullable Bitmap src, int screenW, int screenH, boolean externalApp) {
        if (src == null || src.isRecycled()) return null;
        Bitmap swCopy = null;
        try {
            Bitmap readable = src;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.getConfig() == Bitmap.Config.HARDWARE) {
                swCopy = src.copy(Bitmap.Config.ARGB_8888, false);
                if (swCopy == null) return null;
                readable = swCopy;
            }
            int targetW = externalApp ? 480 : REFRACT_SHARP_W;
            int targetH = externalApp ? 270 : REFRACT_SHARP_H;
            Bitmap sharp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(sharp);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(readable, null, new Rect(0, 0, targetW, targetH), p);
            Bitmap blur = makeFastBlurred(sharp, REFRACT_BLUR_W, REFRACT_BLUR_H, true);
            if (blur == null) {
                sharp.recycle();
                return null;
            }
            return new RefractionBackdrop(sharp, blur, screenW, screenH, ++backdropVersionCounter, externalApp);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        } finally {
            if (swCopy != null && !swCopy.isRecycled()) swCopy.recycle();
        }
    }

    /** Runs a background refraction blur job on the shared single-threaded worker. */
    static void runOnRefractThread(Runnable task) {
        refractExec().execute(task);
    }

    /** Zero-allocation 3-pass separable box blur from {@code sharp} into pre-allocated {@code dst} (same dimensions). */
    static boolean blurInto(Bitmap sharp, Bitmap dst, int[] px, int[] tmp, int radius) {
        if (sharp == null || dst == null || sharp.isRecycled() || dst.isRecycled()) return false;
        int w = sharp.getWidth();
        int h = sharp.getHeight();
        if (w <= 0 || h <= 0 || dst.getWidth() != w || dst.getHeight() != h || px.length < w * h || tmp.length < w * h) {
            return false;
        }
        try {
            sharp.getPixels(px, 0, w, 0, 0, w, h);
            return blurPixelsInto(px, dst, tmp, w, h, radius);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** Zero-allocation 3-pass separable box blur in-place on {@code px} and writes result into {@code dst}. */
    static boolean blurPixelsInto(int[] px, Bitmap dst, int[] tmp, int w, int h, int radius) {
        return blurPixelsInto(px, dst, tmp, w, h, radius, 3);
    }

    /** Zero-allocation configurable-pass separable box blur in-place on {@code px} and writes result into {@code dst}. */
    static boolean blurPixelsInto(int[] px, Bitmap dst, int[] tmp, int w, int h, int radius, int passes) {
        if (dst == null || dst.isRecycled() || w <= 0 || h <= 0 || passes <= 0
                || dst.getWidth() != w || dst.getHeight() != h || px.length < w * h || tmp.length < w * h) {
            return false;
        }
        try {
            for (int pass = 0; pass < passes; pass++) {
                boxBlurH(px, tmp, w, h, radius);
                boxBlurV(tmp, px, w, h, radius);
            }
            dst.setPixels(px, 0, w, 0, 0, w, h);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static RefractionBackdrop wrapBackdrop(Bitmap sharp, Bitmap blur, int screenW, int screenH) {
        return new RefractionBackdrop(sharp, blur, screenW, screenH, ++backdropVersionCounter, false);
    }

    /** Fast O(N) 3-pass fixed-point separable Gaussian-approximating blur (preserves caller's sharp bitmap untouched). */
    @Nullable
    static Bitmap makeFastBlurred(Bitmap sharp, int bw, int bh) {
        return makeFastBlurred(sharp, bw, bh, false);
    }

    /**
     * Fast O(N) 3-pass fixed-point separable Gaussian-approximating blur.
     * When {@code prefilterSharp} is true (external-app capture only, on a freshly allocated bitmap not yet
     * bound to any View), softens video macroblocks in uSharp; for Home/Screensaver keeps uSharp crisp.
     */
    @Nullable
    static Bitmap makeFastBlurred(Bitmap sharp, int bw, int bh, boolean prefilterSharp) {
        try {
            Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(sharp, null, new Rect(0, 0, bw, bh), new Paint(Paint.FILTER_BITMAP_FLAG));
            int sw = sharp.getWidth(), sh = sharp.getHeight();
            int needed = Math.max(bw * bh, (prefilterSharp && sharp.isMutable()) ? sw * sh : 0);
            int radius = Math.max(10, Math.round(bw * 22f / 640f));
            int sharpRadius = Math.max(4, Math.round(sw * 5.0f / 480f));
            synchronized (BLUR_SCRATCH_LOCK) {
                if (blurPxScratch == null || blurPxScratch.length < needed) {
                    blurPxScratch = new int[needed];
                    blurTmpScratch = new int[needed];
                }
                int[] px = blurPxScratch;
                int[] tmp = blurTmpScratch;
                if (prefilterSharp && sharp.isMutable() && sw > 0 && sh > 0) {
                    sharp.getPixels(px, 0, sw, 0, 0, sw, sh);
                    for (int pass = 0; pass < 2; pass++) {
                        boxBlurH(px, tmp, sw, sh, sharpRadius);
                        boxBlurV(tmp, px, sw, sh, sharpRadius);
                    }
                    sharp.setPixels(px, 0, sw, 0, 0, sw, sh);
                }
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

    /** Runs a lightweight background task (e.g. artwork decode) on the shared glass worker thread. */
    static void runBackground(Runnable task) {
        if (task != null) refractExec().execute(task);
    }

    /** Collects every PanelDrawable host view once at animation start so per-vsync invalidation is O(1). */
    static void collectLiquidPanels(@Nullable View v, java.util.List<View> out) {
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

    /**
     * Toggles resting-coordinate refraction on collected {@link PanelDrawable} hosts so hardware-layered
     * modal enter animations rasterize the final screen-aligned glass refraction ONCE on Frame 0 with zero
     * visual pop when the hardware layer is released at animation end.
     */
    static void setLiquidRestingCoords(java.util.List<View> targets, boolean resting) {
        for (int i = 0, n = targets.size(); i < n; i++) {
            Drawable bg = targets.get(i).getBackground();
            if (bg instanceof PanelDrawable) {
                ((PanelDrawable) bg).useRestingCoords = resting;
            }
        }
    }

    /**
     * Marks collected {@link PanelDrawable} hosts as actively gliding/scaling with live per-frame
     * refraction so {@link PanelDrawable#draw} bypasses {@code panelCacheNode} offscreen FBO thrashing
     * while in motion, then snaps back into its 0.15ms VRAM cache the instant the panel settles.
     */
    static void setLiquidLiveAnimating(java.util.List<View> targets, boolean animating) {
        setLiquidLiveAnimating(targets, animating, 0L);
    }

    static void setLiquidLiveAnimating(java.util.List<View> targets, boolean animating, long minIntervalMs) {
        for (int i = 0, n = targets.size(); i < n; i++) {
            Drawable bg = targets.get(i).getBackground();
            if (bg instanceof PanelDrawable) {
                PanelDrawable pd = (PanelDrawable) bg;
                pd.liveMinIntervalMs = animating ? Math.max(0L, minIntervalMs) : 0L;
                if (pd.animatingLive != animating) {
                    pd.animatingLive = animating;
                    pd.lastLiveRecordMs = 0L;
                    if (!animating) pd.cacheW = -1;
                }
            }
        }
    }

    /** Invalidates every PanelDrawable inside {@code root} during move/scale animations for live edge refraction. */
    static void invalidateLiquidPanels(@Nullable View v) {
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

    @Nullable
    static Bitmap overlayBackdrop() {
        Bitmap bmp = overlayBackdropBitmap;
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    static boolean hasOverlayBackdrop() {
        return overlayBackdrop() != null;
    }

    /** Releases the temporary GPU backdrop reference once no overlay Activity remains open. */
    static void clearOverlayBackdrop() {
        overlayBackdropBitmap = null;
        overlayRefraction = null;
        synchronized (NESTED_STACK) {
            NESTED_STACK.clear();
            syncTopNestedPointersLocked();
        }
    }

    /**
     * Attaches (or refreshes) a full-screen Android 17 AGSL blurred backdrop host behind an overlay panel
     * when floating over an external app. Returns the backdrop host View when live blur is active, or null.
     */
    @Nullable
    static FrameLayout attachOverlayBackdrop(FrameLayout root, @Nullable FrameLayout existing,
                                             float density, boolean reducedMotion) {
        return attachOverlayBackdrop(root, existing, density, reducedMotion, false, false);
    }

    @Nullable
    static FrameLayout attachOverlayBackdrop(FrameLayout root, @Nullable FrameLayout existing,
                                             float density, boolean reducedMotion, boolean deferFadeStart) {
        return attachOverlayBackdrop(root, existing, density, reducedMotion, deferFadeStart, false);
    }

    /**
     * Attaches (or refreshes) a 2-layer hardware-cached Android 17 AGSL blurred backdrop host behind an
     * overlay panel. When {@code startOpaque} is true (seamless cross-overlay handoff), displays at alpha=1
     * immediately on Frame 0 so switching Control Center <-> Recents <-> App Library <-> Settings never flashes.
     */
    @Nullable
    static FrameLayout attachOverlayBackdrop(FrameLayout root, @Nullable FrameLayout existing,
                                             float density, boolean reducedMotion,
                                             boolean deferFadeStart, boolean startOpaque) {
        Bitmap bmp = overlayBackdrop();
        if (bmp == null) return existing;
        FrameLayout host = existing;
        ImageView view;
        boolean fresh = host == null;
        if (fresh) {
            host = new FrameLayout(root.getContext());
            host.setClickable(false);
            host.setFocusable(false);
            host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view = new ImageView(root.getContext());
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.setClickable(false);
            view.setFocusable(false);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            host.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(host, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            view = (host.getChildCount() > 0 && host.getChildAt(0) instanceof ImageView)
                    ? (ImageView) host.getChildAt(0) : null;
            if (view == null) return host;
        }
        view.setImageBitmap(bmp);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isHomeBackdropBlurEnabled()) {
                view.setRenderEffect(createBackdropBlurEffect(density, SHADE_BLUR_RADIUS_DP, true, Shader.TileMode.CLAMP));
                view.setLayerType(View.LAYER_TYPE_NONE, null);
                host.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            } else {
                view.setRenderEffect(null);
                view.setLayerType(View.LAYER_TYPE_NONE, null);
                host.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        }
        if (fresh) {
            if (reducedMotion || startOpaque) {
                host.setAlpha(1f);
            } else if (deferFadeStart) {
                host.setAlpha(0.002f);
            } else {
                host.setAlpha(0f);
                host.animate().alpha(1f).setDuration(195L).setInterpolator(Motion.easeOutExpo()).start();
            }
        }
        return host;
    }

    /** Starts the cached-FBO fade-in of an external-app overlay backdrop on the exact modal reveal vsync. */
    static void startOverlayBackdropFadeIn(@Nullable View view, boolean reducedMotion) {
        if (view == null) return;
        view.animate().cancel();
        if (reducedMotion) {
            view.setAlpha(1f);
        } else if (view.getAlpha() < 0.999f) {
            view.animate().alpha(1f).setDuration(195L).setInterpolator(Motion.easeOutExpo()).start();
        }
    }

    /** Releases GPU RenderEffect + hardware layer resources for an attached overlay backdrop host. */
    static void releaseOverlayBackdrop(@Nullable FrameLayout host) {
        if (host == null) return;
        host.animate().cancel();
        host.setLayerType(View.LAYER_TYPE_NONE, null);
        if (host.getChildCount() > 0 && host.getChildAt(0) instanceof ImageView) {
            ImageView iv = (ImageView) host.getChildAt(0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) iv.setRenderEffect(null);
            iv.setImageDrawable(null);
        }
    }

    private static final java.util.WeakHashMap<ViewGroup, PanelBlurState> PANEL_BLUR_STATES = new java.util.WeakHashMap<>();

    private static final class PanelBlurState {
        float fraction;
        boolean targetBlurred;
        boolean highlightWasVisible;
        boolean blurSuppressed;
        @Nullable
        ExpressiveBlurVeilDrawable veilDrawable;
        @Nullable
        ValueAnimator animator;
    }

    /**
     * Hardware-cached Material 3 Expressive GPU RenderEffect blur veil mounted on {@code panel.getOverlay()}:
     *  - Inner {@link RenderNode} applies native Skia GPU Gaussian blur ({@link #NESTED_BLUR_RADIUS_DP}) chained
     *    with {@link #BACKDROP_AGSL} (vibrancy boost, dynamic wallpaper tonal accent1_800 tint, IGN anti-banding grain).
     *  - Outer {@link RenderNode} caches that blurred output ONCE into a GPU compositing layer
     *    ({@code setUseCompositingLayer(true, null)}) clipped cleanly inside {@code panel}'s rounded interior so
     *    the outer Liquid Glass 2.0 bezel stays razor-crisp while open/close fades run as ~0.25ms GPU quad blits
     *    at locked 60/120 FPS (zero per-frame RenderEffect rebuilds, zero stepping, zero CPU blur muddiness).
     */
    private static final class ExpressiveBlurVeilDrawable extends Drawable {
        private final Bitmap sharpChildren;
        @Nullable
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
        @Nullable
        private RenderNode effectNode;
        @Nullable
        private RenderNode cacheNode;
        private int builtW = -1, builtH = -1;
        private int curAlpha;
        private boolean released;

        ExpressiveBlurVeilDrawable(Bitmap sharpChildren, @Nullable Bitmap softwareFallback,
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
                RenderEffect fx = createBackdropBlurEffect(density, NESTED_BLUR_RADIUS_DP, true, Shader.TileMode.DECAL);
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
        public void draw(@NonNull Canvas canvas) {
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
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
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

    /**
     * Pure-JVM premultiplied-alpha 3-pass separable O(N) RGBA box blur (zero black fringing around
     * anti-aliased white icons/text over transparent Liquid Glass) with optional subtle depth dim (0..255).
     */
    static void blurPremulRgba(int[] px, int[] tmp, int w, int h, int radius, int dim255) {
        if (w <= 0 || h <= 0 || radius <= 0 || px.length < w * h || tmp.length < w * h) return;
        int n = w * h;
        // Convert unpremultiplied ARGB -> premultiplied ARGB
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
        // Unpremultiply back to ARGB for Bitmap.setPixels, applying optional depth dim to RGB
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

    /**
     * Captures {@code panel}'s live children ONCE at crisp native-grade resolution (~1.2 ms, zero CPU blur on API 31+)
     * to power BOTH:
     * 1) the hardware-cached Material 3 Expressive GPU {@link ExpressiveBlurVeilDrawable} for {@code panel}, and
     * 2) {@link #nestedRefraction} so the floating Layer 3 context menu / sub-dialog dynamically refracts
     *    {@code panel}'s real icons, cards, and colors right underneath it.
     */
    @Nullable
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

            // Build softly blurred 220px transient copy solely for Layer 3 nestedRefraction (< 0.3 ms),
            // leaving sharpChildren razor-crisp for Material 3 Expressive GPU RenderEffect!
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
            return new ExpressiveBlurVeilDrawable(sharpChildren, swFallback, rad, 1.5f * density, density,
                    dynamicSeedRgb, glassStyle);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    /**
     * Captures {@code panel}'s live razor-sharp children when nested parent blur is disabled so floating Layer 3
     * context menus & sub-dialogs still render an opaque frosted-blur interior + live crisp edge refraction
     * without blurring or dimming the parent panel behind them.
     */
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
                                                     @Nullable PanelDrawable pd, float density,
                                                     boolean sharpParent) {
        try {
            // Layer 4 stacks cleanly over Layer 3: prefer the highest active nested layer not owned by this panel.
            RefractionBackdrop base = findNestedBackdropFor(panel);
            if (base == null) base = activeRefractionBackdrop();
            android.util.DisplayMetrics dm = panel.getResources().getDisplayMetrics();
            int screenW = (base != null && base.screenW > 0) ? base.screenW : dm.widthPixels;
            int screenH = (base != null && base.screenH > 0) ? base.screenH : dm.heightPixels;
            if (screenW <= 0 || screenH <= 0) return;

            final int style = glassStyle;
            boolean baseIsNested = isNestedBackdrop(base);
            boolean sharpHomeOutside = !baseIsNested && !homeBackdropBlurEnabled
                    && base != null && !base.externalApp
                    && MainActivity.isHomeVisible();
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
                    // Match Home/overlay backdropBlurVeil's shade so area outside parent panel matches eye perception.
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
            boolean parentSmoked = pd != null && pd.smoked;
            int[] cols = panelGlassColorsForOpacity(style, dynamicSeedRgb, parentSmoked,
                    sharpHomeOutside && !parentSmoked, glassOpacity, glassFrostedFillEnabled);
            Paint glassFill = new Paint(Paint.ANTI_ALIAS_FLAG);
            glassFill.setShader(new LinearGradient(
                    dst.left, dst.top, dst.left, dst.bottom,
                    new int[]{cols[0], cols[1], cols[2]},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(dst, rad, rad, glassFill);
            c.drawBitmap(childrenBmp, null, dst, fp);
            if (!sharpParent) {
                // Match BlurVeilDrawable's depth scrim inside the parent panel when blurred.
                Paint scrimP = new Paint(Paint.ANTI_ALIAS_FLAG);
                scrimP.setColor(style == STYLE_FROST ? 0x36E8EEF8
                        : (style == STYLE_OBSIDIAN ? 0x4C020305
                        : (style == STYLE_CHROMATIC ? ((0x38 << 24) | tonalAccent800(dynamicSeedRgb)) : 0x3C080C14)));
                c.drawRoundRect(dst, rad, rad, scrimP);
            }

            Bitmap compBlur = makeFastBlurred(compSharp, 240, 135, false);
            if (compBlur != null) {
                RefractionBackdrop built = new RefractionBackdrop(
                        compSharp, compBlur, screenW, screenH, ++backdropVersionCounter, false);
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

    private static boolean isSameOrDescendant(@Nullable View host, @Nullable View ancestor) {
        if (host == null || ancestor == null) return false;
        View cur = host;
        while (cur != null) {
            if (cur == ancestor) return true;
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return false;
    }

    private static void applyPanelBlurFraction(ViewGroup panel, @Nullable View highlight,
                                               PanelBlurState state, float f) {
        state.fraction = f;
        boolean hasVeil = state.veilDrawable != null;
        // When nested parent blur is disabled, keep parent children 100% razor-sharp at full opacity.
        float childAlpha = state.blurSuppressed ? 1f : (hasVeil ? (1f - f) : (1f - 0.28f * f));
        for (int i = 0, n = panel.getChildCount(); i < n; i++) {
            panel.getChildAt(i).setAlpha(childAlpha);
        }
        if (state.veilDrawable != null) {
            state.veilDrawable.setBounds(0, 0, panel.getWidth(), panel.getHeight());
            state.veilDrawable.setAlpha(Math.max(0, Math.min(255, Math.round(255f * f))));
        }
        if (highlight != null && state.highlightWasVisible) {
            highlight.setAlpha(1f - 0.90f * f);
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

    /**
     * Smoothly animates a parent modal panel's inner content into/out of a hardware-cached Material 3 Expressive
     * GPU RenderEffect + AGSL vibrancy/tint blur veil at locked 60/120 Hz (blur runs ONCE into a RenderNode
     * compositing layer — zero per-frame Gaussian rebuilds!) while simultaneously publishing {@link #nestedRefraction}
     * so the floating context menu dynamically refracts the parent modal's live icons and colors right behind it.
     */
    static void animatePanelContentBlur(@Nullable ViewGroup panel, @Nullable View highlight,
                                        float density, boolean blurred, boolean reducedMotion) {
        if (panel == null) return;
        PanelBlurState state = PANEL_BLUR_STATES.get(panel);
        if (state == null) {
            if (!blurred) return;
            state = new PanelBlurState();
            state.highlightWasVisible = highlight != null && highlight.getAlpha() > 0.01f;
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
        float target = blurred ? 1f : 0f;
        if (reducedMotion) {
            applyPanelBlurFraction(panel, highlight, state, target);
            if (!blurred) {
                releasePanelBlurVeil(panel, state);
                PANEL_BLUR_STATES.remove(panel);
            }
            return;
        }
        final PanelBlurState st = state;
        float start = st.fraction;
        if (Math.abs(target - start) < 0.001f) {
            applyPanelBlurFraction(panel, highlight, st, target);
            if (!blurred) {
                releasePanelBlurVeil(panel, st);
                PANEL_BLUR_STATES.remove(panel);
            }
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(start, target);
        anim.setDuration(blurred ? 190L : 150L);
        anim.setInterpolator(blurred ? Motion.easeOutExpo() : Motion.easeInExit());
        anim.addUpdateListener(a -> applyPanelBlurFraction(panel, highlight, st, (float) a.getAnimatedValue()));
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
                    applyPanelBlurFraction(panel, highlight, st, target);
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

    /** Immediately clears any animated content blur during hard modal teardown. */
    static void clearPanelContentBlurImmediate(@Nullable ViewGroup panel, @Nullable View highlight) {
        if (panel == null) return;
        PanelBlurState state = PANEL_BLUR_STATES.remove(panel);
        if (state != null) {
            if (state.animator != null) {
                state.animator.cancel();
                state.animator = null;
            }
            releasePanelBlurVeil(panel, state);
        } else {
            clearNestedBackdropIfOwned(panel);
        }
        for (int i = 0, n = panel.getChildCount(); i < n; i++) {
            View child = panel.getChildAt(i);
            child.setAlpha(1f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) child.setRenderEffect(null);
        }
        if (highlight != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) highlight.setRenderEffect(null);
        }
    }

    /**
     * Suppresses Android's native opaque-caster elevation shadow polygon, which otherwise shines straight
     * through translucent frosted-glass views as an inset dark rectangle.
     */
    static void disableOutlineShadow(@Nullable View v) {
        if (v == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            v.setOutlineAmbientShadowColor(Color.TRANSPARENT);
            v.setOutlineSpotShadowColor(Color.TRANSPARENT);
        }
    }

    /** Clears Android's system Dialog window elevation shadow so translucent dialog panels show zero ghost box. */
    static void clearDialogShadow(@Nullable Window window) {
        if (window == null) return;
        window.setElevation(0f);
        disableOutlineShadow(window.getDecorView());
    }

    static void setDynamicSeedRgb(int rgb) {
        dynamicSeedRgb = (rgb == 0) ? DEFAULT_SEED_RGB : (rgb & 0x00FFFFFF);
    }

    static int dynamicSeedRgb() {
        return dynamicSeedRgb;
    }

    /**
     * TextView / TextClock that renders a true dark drop shadow first (shader cleared) and a luminous
     * top-lit vertical gradient second, preventing Android Skia from tinting the shadow with the white shader.
     */
    private interface LuminousTarget {
        void setSeparateShadow(float radiusPx, float dyPx, int color);
    }

    /**
     * Draws a TextView's {@link android.text.Layout} at its exact padding/gravity offset without
     * {@code TextView.onDraw()}'s internal {@code canvas.clipRect(compoundPaddingLeft, ...)}, so drop
     * shadows from {@code TextPaint.setShadowLayer} never get sliced on the left/top/right/bottom edge.
     */
    static boolean drawUnclippedTextLayout(TextView tv, Canvas canvas) {
        android.text.Layout layout = tv.getLayout();
        if (layout == null) return false;
        TextPaint tp = tv.getPaint();
        int prevColor = tp.getColor();
        tp.setColor(tv.getCurrentTextColor());
        tp.drawableState = tv.getDrawableState();
        float dx = tv.getCompoundPaddingLeft() - tv.getScrollX();
        int vGrav = tv.getGravity() & android.view.Gravity.VERTICAL_GRAVITY_MASK;
        float dy = tv.getExtendedPaddingTop() - tv.getScrollY();
        if (vGrav != android.view.Gravity.TOP) {
            int avail = tv.getHeight() - tv.getExtendedPaddingTop() - tv.getExtendedPaddingBottom();
            int diff = avail - layout.getHeight();
            if (diff > 0) {
                dy += (vGrav == android.view.Gravity.BOTTOM) ? diff : (diff / 2f);
            }
        }
        int save = canvas.save();
        canvas.translate(dx, dy);
        layout.draw(canvas);
        canvas.restoreToCount(save);
        tp.setColor(prevColor);
        return true;
    }

    public static final class LuminousTextView extends TextView implements LuminousTarget {
        private float shadowRadiusPx, shadowDyPx;
        private int shadowColor;

        public LuminousTextView(Context context) { super(context); }
        public LuminousTextView(Context context, @Nullable AttributeSet attrs) { super(context, attrs); }
        public LuminousTextView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
            super(context, attrs, defStyleAttr);
        }

        @Override
        public void setSeparateShadow(float radiusPx, float dyPx, int color) {
            this.shadowRadiusPx = radiusPx;
            this.shadowDyPx = dyPx;
            this.shadowColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            TextPaint tp = getPaint();
            Shader s = tp.getShader();
            if (s != null && shadowRadiusPx > 0f) {
                tp.setShader(null);
                tp.setShadowLayer(shadowRadiusPx, 0f, shadowDyPx, shadowColor);
                if (!drawUnclippedTextLayout(this, canvas)) super.onDraw(canvas);
                tp.clearShadowLayer();
                tp.setShader(s);
                super.onDraw(canvas);
            } else {
                super.onDraw(canvas);
            }
        }
    }

    public static final class LuminousTextClock extends TextClock implements LuminousTarget {
        private float shadowRadiusPx, shadowDyPx;
        private int shadowColor;

        public LuminousTextClock(Context context) { super(context); }
        public LuminousTextClock(Context context, @Nullable AttributeSet attrs) { super(context, attrs); }
        public LuminousTextClock(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
            super(context, attrs, defStyleAttr);
        }

        @Override
        public void setSeparateShadow(float radiusPx, float dyPx, int color) {
            this.shadowRadiusPx = radiusPx;
            this.shadowDyPx = dyPx;
            this.shadowColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            TextPaint tp = getPaint();
            Shader s = tp.getShader();
            if (s != null && shadowRadiusPx > 0f) {
                tp.setShader(null);
                tp.setShadowLayer(shadowRadiusPx, 0f, shadowDyPx, shadowColor);
                if (!drawUnclippedTextLayout(this, canvas)) super.onDraw(canvas);
                tp.clearShadowLayer();
                tp.setShader(s);
                super.onDraw(canvas);
            } else {
                super.onDraw(canvas);
            }
        }
    }

    private static final java.util.WeakHashMap<TextView, Boolean> LUMINOUS_TITLES = new java.util.WeakHashMap<>();
    @Nullable
    private static RenderEffect cachedTitleShadowEffect;
    private static int cachedTitleShadowDensityKey = -1;

    /**
     * Applies an Apple tvOS / visionOS top-lit luminous pearl gradient harmonized subtly with the active
     * wallpaper seed. On {@link LuminousTextView}/{@link LuminousTextClock}, also draws a clean separate
     * dark depth shadow underneath (never white-tinted by the shader).
     *
     * On API 31+ in Liquid Clear, modal titles keep their luminous pearl gradient and receive a pure-black
     * GPU {@link RenderEffect} drop shadow in {@link #applyAdaptiveContentTheme} (zero white shader tinting
     * and zero {@code TextView.onDraw} left/top/right/bottom clip cuts). On API < 31, plain TextView titles
     * fall back to crisp white + a tight dark shadow so Skia never tints the shadow white.
     */
    static void applyLuminousTitle(@Nullable TextView tv, float density, boolean displayHero) {
        if (tv == null) return;
        float d = density > 0f ? density : 2f;
        if (!displayHero) LUMINOUS_TITLES.put(tv, Boolean.TRUE);
        // TextView translates canvas by extendedPaddingTop before mLayout.draw(), so y=0 is always glyph top.
        float top = 0f;
        float span = Math.max(tv.getTextSize() * 1.15f, 16f * d);
        tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
        tv.getPaint().clearShadowLayer();
        if (!displayHero && glassStyle == STYLE_LIQUID_CLEAR && !isLightGlass()
                && !(tv instanceof LuminousTarget) && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            // Pre-API 31 fallback: Skia tints setShadowLayer() using any active LinearGradient shader on
            // plain TextViews, turning dark shadows into a white glow. Clear the shader for a crisp dark shadow.
            tv.getPaint().setShader(null);
            tv.setTextColor(Color.WHITE);
            float r = liquidClearShadowRadiusPx(d, true);
            float dy = liquidClearShadowDyPx(d, true);
            tv.setShadowLayer(r, 0f, dy, liquidClearShadowColor(true));
            tv.invalidate();
            return;
        }
        if (!displayHero && isLightGlass()) {
            int deepTint = mixRgb(0x2B374B, tonalAccent800(dynamicSeedRgb), 0.34f);
            tv.getPaint().setShader(new LinearGradient(
                    0f, top, 0f, top + span,
                    new int[]{0xFF0A101E, 0xFF172235, 0xFF000000 | deepTint},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
        } else {
            int softTint = mixRgb(0xD8E3F6, tonalRimTint(dynamicSeedRgb), 0.42f);
            int bottomColor = 0xFF000000 | softTint;
            tv.getPaint().setShader(new LinearGradient(
                    0f, top, 0f, top + span,
                    new int[]{0xFFFFFFFF, 0xFFF3F7FE, bottomColor},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP));
        }
        if (tv instanceof LuminousTarget) {
            if (displayHero) {
                ((LuminousTarget) tv).setSeparateShadow(2.0f * d, 0.8f * d, 0x58000000);
            } else if (glassStyle == STYLE_LIQUID_CLEAR && !isLightGlass()
                    && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                ((LuminousTarget) tv).setSeparateShadow(
                        liquidClearShadowRadiusPx(d, true),
                        liquidClearShadowDyPx(d, true),
                        liquidClearShadowColor(true));
            } else {
                ((LuminousTarget) tv).setSeparateShadow(0f, 0f, Color.TRANSPARENT);
            }
        } else if (tv instanceof LiquidClockView) {
            if (displayHero) {
                ((LiquidClockView) tv).setFallbackShadow(2.0f * d, 0.8f * d, 0x58000000);
            } else {
                ((LiquidClockView) tv).setFallbackShadow(0f, 0f, Color.TRANSPARENT);
            }
        }
        tv.invalidate();
    }

    static float liquidClearShadowRadiusPx(float density, boolean heading) {
        float d = density > 0f ? density : 2f;
        return (heading ? 2.0f : 1.0f) * d;
    }

    static float liquidClearShadowDyPx(float density, boolean heading) {
        float d = density > 0f ? density : 2f;
        return (heading ? 0.85f : 0.65f) * d;
    }

    static int liquidClearShadowColor(boolean heading) {
        return heading ? 0x9E000000 : 0x76000000;
    }

    /**
     * Builds (and caches) a pure-black GPU drop shadow {@link RenderEffect} for headings/titles in Liquid Clear.
     * Runs on the View's full padded {@link RenderNode} AFTER {@code TextView.onDraw}, bypassing both Skia's
     * shader-tinted {@code setShadowLayer} white-glow bug and AOSP {@code TextView.onDraw}'s tight
     * {@code clipLeft = padL - mShadowRadius} rectangular edge clipping.
     */
    @Nullable
    private static RenderEffect liquidTitleDropShadowEffect(float density) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        float d = density > 0f ? density : 2f;
        int key = Math.round(d * 100f);
        if (cachedTitleShadowEffect != null && cachedTitleShadowDensityKey == key) {
            return cachedTitleShadowEffect;
        }
        float blurPx = liquidClearShadowRadiusPx(d, true);
        float dyPx = liquidClearShadowDyPx(d, true);
        float alphaScale = ((liquidClearShadowColor(true) >>> 24) & 0xFF) / 255f;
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

    /**
     * Computes additional {left, top, right, bottom} padding needed so a TextView's Gaussian shadow tail
     * decays to zero strictly inside its own View bounds (preventing rectangular edge clipping on all 4 sides,
     * including tall Czech/Slovak/Hungarian diacritics and descenders).
     */
    static int[] computeShadowSafeInsets(int padL, int padT, int padR, int padB,
                                         float density, float radiusPx, float dyPx, boolean heading) {
        float d = density > 0f ? density : 2f;
        float sigmaPx = radiusPx * SKIA_SIGMA_FACTOR + 0.5f;
        int tailPx = (int) Math.ceil(sigmaPx * 3.5f) + 2;
        int minH = Math.round((heading ? 8f : 3f) * d);
        int minTop = Math.round((heading ? 9f : 4f) * d);
        int minBot = Math.round((heading ? 9f : 4f) * d);
        int needH = Math.max(minH, tailPx);
        int needTop = Math.max(minTop, Math.max(0, tailPx - (int) Math.floor(Math.max(0f, dyPx))) + Math.round(2f * d));
        int needBot = Math.max(minBot, tailPx + (int) Math.ceil(Math.max(0f, dyPx)) + Math.round(2f * d));
        return new int[]{
                Math.max(0, needH - padL),
                Math.max(0, needTop - padT),
                Math.max(0, needH - padR),
                Math.max(0, needBot - padB),
        };
    }

    /**
     * Adds a tight, natural optical contour shadow for floating wallpaper text whose Gaussian tail
     * decays to zero inside the glyph ascent/descent box (never clipping into a rectangular block).
     */
    static void applyReadableShadow(@Nullable TextView tv, float density, boolean small) {
        if (tv == null) return;
        float d = density > 0f ? density : 2f;
        tv.getPaint().setShader(null);
        tv.setShadowLayer(small ? 1.8f * d : 2.2f * d, 0f, small ? 0.7f * d : 0.9f * d, 0x58000000);
    }

    /** Converts AOSP blur radius in dp to a hardware-friendly Skia RenderEffect sigma in px. */
    static float backdropSigmaPx(float density, float radiusDp) {
        float d = density > 0f ? density : 2f;
        float sigma = radiusDp * d * SKIA_SIGMA_FACTOR;
        return clampFloat(sigma, 12f, 38f);
    }

    /**
     * Builds (or returns cached) Android 17 style vibrant frosted-glass RenderEffect chain
     * (Blur -> AGSL Vibrancy/Tint/IGN Grain), avoiding repeated RuntimeShader compilation on the UI thread.
     */
    @Nullable
    static RenderEffect createBackdropBlurEffect(float density, float radiusDp, boolean tintAndDim,
                                                 Shader.TileMode tileMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        int seed = dynamicSeedRgb;
        int style = glassStyle;
        float sigma = (style == STYLE_LIQUID_CLEAR)
                ? clampFloat(radiusDp * 0.48f * (density > 0f ? density : 2f) * SKIA_SIGMA_FACTOR, 8f, 20f)
                : backdropSigmaPx(density, radiusDp);
        long key = (((long) Math.round(sigma * 10f)) << 12)
                | ((long) style << 6)
                | ((long) tileMode.ordinal() << 2)
                | (tintAndDim ? 1L : 0L);
        synchronized (EFFECT_CACHE) {
            if (effectCacheSeed != seed || effectCacheStyle != style) {
                EFFECT_CACHE.clear();
                effectCacheSeed = seed;
                effectCacheStyle = style;
            }
            RenderEffect cached = EFFECT_CACHE.get(key);
            if (cached != null) return cached;
        }
        RenderEffect blur = RenderEffect.createBlurEffect(sigma, sigma, tileMode);
        RenderEffect built = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                RuntimeShader shader = new RuntimeShader(BACKDROP_AGSL);
                int tint;
                float sat, lift, dim, tintMix;
                if (tintAndDim) {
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
                } else {
                    tint = tonalAccent800(seed);
                    sat = 1.18f;
                    lift = 0.008f;
                    dim = 0.92f;
                    tintMix = 0.06f;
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
                RenderEffect post = RenderEffect.createRuntimeShaderEffect(shader, "content");
                built = RenderEffect.createChainEffect(post, blur);
            } catch (RuntimeException ignored) {
                // Fall back to vibrancy ColorMatrix chain below.
            }
        }
        if (built == null) {
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(tintAndDim ? 1.24f : 1.16f);
            RenderEffect sat = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
            built = RenderEffect.createChainEffect(sat, blur);
        }
        synchronized (EFFECT_CACHE) {
            if (effectCacheSeed == seed && effectCacheStyle == style) {
                if (EFFECT_CACHE.size() >= 12) EFFECT_CACHE.clear();
                EFFECT_CACHE.put(key, built);
            }
        }
        return built;
    }

    /** Applies AOSP 34dp SurfaceFlinger window blur behind overlays floating over external apps (API 31+). */
    static void applyWindowBlur(@Nullable Window window, float density, float blurDp, float dimAmount) {
        if (window == null) return;
        WindowManager.LayoutParams lp = window.getAttributes();
        lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.dimAmount = dimAmount;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            int radiusPx = Math.max(16, Math.min(80, Math.round(blurDp * density)));
            lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(radiusPx);
            window.setBackgroundBlurRadius(radiusPx);
        }
        window.setAttributes(lp);
    }

    /** Strips cross-window SurfaceFlinger blur and clears FLAG_DIM_BEHIND when dimAmount <= 0 (prevents double-dimming). */
    static void clearWindowBlur(@Nullable Window window, float dimAmount) {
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
            lp.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(0);
            window.setBackgroundBlurRadius(0);
        }
        window.setAttributes(lp);
    }

    /** Normalizes window dim when AGSL blur backdrop is already active (zero double-dimming over Home or apps). */
    static void setWindowDimOnly(@Nullable Window window, float dimAmount) {
        clearWindowBlur(window, dimAmount);
    }

    /**
     * Extracts a balanced atmospheric Material You seed hue (0xRRGGBB) from sampled ARGB pixels.
     * Pure integer/float math (JVM unit-testable with zero Android framework calls).
     */
    static int extractSeedRgb(@Nullable int[] argbPixels) {
        if (argbPixels == null || argbPixels.length == 0) return DEFAULT_SEED_RGB;
        float[] weight = new float[12];
        float[] sumR = new float[12];
        float[] sumG = new float[12];
        float[] sumB = new float[12];
        float[] hsv = new float[3];
        float total = 0f;
        int stride = Math.max(1, argbPixels.length / 1800);
        for (int i = 0; i < argbPixels.length; i += stride) {
            int p = argbPixels[i];
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            rgbToHsv(r, g, b, hsv);
            if (hsv[1] < 0.14f || hsv[2] < 0.14f || hsv[2] > 0.96f) continue;
            // Favor mid-tone atmospheric colors over clipped specular highlights or crushed blacks.
            float lumWeight = 1f - Math.abs(hsv[2] - 0.52f) * 1.15f;
            float w = hsv[1] * Math.max(0.15f, lumWeight);
            int bin = ((int) (hsv[0] / 30f)) % 12;
            if (bin < 0) bin += 12;
            weight[bin] += w;
            total += w;
            sumR[bin] += r * w;
            sumG[bin] += g * w;
            sumB[bin] += b * w;
        }
        if (total < 1.5f) return DEFAULT_SEED_RGB;
        int best = 0;
        for (int i = 1; i < 12; i++) {
            if (weight[i] > weight[best]) best = i;
        }
        if (weight[best] <= 0.001f) return DEFAULT_SEED_RGB;
        int r = clampByte(sumR[best] / weight[best]);
        int g = clampByte(sumG[best] / weight[best]);
        int b = clampByte(sumB[best] / weight[best]);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Maps any seed RGB into AOSP Material 3 dark tonal accent1_800 (deep, rich, never neon).
     * Pure JVM-testable math.
     */
    static int tonalAccent800(int seedRgb) {
        int rgb = seedRgb & 0x00FFFFFF;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        float sat = clampFloat(hsv[1] * 0.72f, 0.20f, 0.44f);
        float val = clampFloat(0.22f + hsv[2] * 0.09f, 0.22f, 0.31f);
        return hsvToRgb(hsv[0], sat, val);
    }

    /** Richer Material You accent1_700 for Chromatic panels and wallpaper-adaptive inner cards/tiles. */
    static int tonalAccent700(int seedRgb) {
        int rgb = seedRgb & 0x00FFFFFF;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        float sat = clampFloat(hsv[1] * 0.86f, 0.28f, 0.62f);
        float val = clampFloat(0.32f + hsv[2] * 0.14f, 0.30f, 0.44f);
        return hsvToRgb(hsv[0], sat, val);
    }

    /** Delicate pearl-tinted highlight hue derived from the wallpaper seed for Frost White glass. */
    static int tonalLightTint(int seedRgb) {
        int rgb = seedRgb & 0x00FFFFFF;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        float sat = clampFloat(hsv[1] * 0.16f, 0.03f, 0.11f);
        return hsvToRgb(hsv[0], sat, 0.96f);
    }

    /** Subtle light-catching specular tint derived from the dynamic wallpaper seed for glass rim bounce. */
    static int tonalRimTint(int seedRgb) {
        int rgb = seedRgb & 0x00FFFFFF;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        float sat = clampFloat(hsv[1] * 0.38f, 0.08f, 0.28f);
        return hsvToRgb(hsv[0], sat, 0.92f);
    }

    /**
     * Refines raw vivid tile/app colors (such as neon green #53FC18) into an optical glass prism highlight:
     * caps garish neon saturation, preserves recognizable brand hue, lifts muddy dark colors, and mixes
     * gently toward cool crystal light so focus rims look like refracted glass instead of neon paint.
     */
    static int refineFocusAccent(int argb) {
        int rgb = argb & 0x00FFFFFF;
        if (rgb == 0) return 0xE8EEF8;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        if (hsv[1] < 0.08f) {
            return 0xE8EEF8;
        }
        hsv[1] = clampFloat(hsv[1] * 0.74f, 0.18f, 0.62f);
        hsv[2] = clampFloat(0.68f + hsv[2] * 0.24f, 0.68f, 0.94f);
        int refined = hsvToRgb(hsv[0], hsv[1], hsv[2]);
        return mixRgb(refined, 0xF0F5FF, 0.24f);
    }

    /**
     * Deep, jewel-toned optical focus ring color for Frost White light-glass surfaces so the active
     * selection rim pops cleanly over luminous pearl glass (never white-on-white).
     */
    static int refineLightFocusAccent(int argb) {
        int rgb = argb & 0x00FFFFFF;
        if (rgb == 0) return 0x1E293B;
        float[] hsv = new float[3];
        rgbToHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        if (hsv[1] < 0.08f) {
            return 0x1E293B;
        }
        hsv[1] = clampFloat(Math.max(hsv[1] * 0.92f, 0.52f), 0.52f, 0.88f);
        hsv[2] = clampFloat(0.28f + hsv[2] * 0.22f, 0.28f, 0.48f);
        return hsvToRgb(hsv[0], hsv[1], hsv[2]);
    }

    /**
     * Computes AOSP ShadeColors-inspired 3-stop translucent frosted-glass panel gradient colors
     * for the active {@link #glassStyle}.
     */
    static int[] panelGlassColors(int seedRgb, boolean smoked) {
        return panelGlassColors(glassStyle, seedRgb, smoked, false);
    }

    /**
     * Computes 3-stop frosted-glass panel gradient colors for the active {@link #glassStyle}.
     * When {@code frostedOverSharp} is true (per-panel frosted glass floating over an unblurred sharp Home screen),
     * calibrates body translucency to match the readability contrast of full-screen blurred mode.
     */
    static int[] panelGlassColors(int seedRgb, boolean smoked, boolean frostedOverSharp) {
        return panelGlassColors(glassStyle, seedRgb, smoked, frostedOverSharp);
    }

    /** Explicit-style overload (pure JVM unit-testable across all 5 Glass Material styles × 3 backdrop modes). */
    static int[] panelGlassColors(int style, int seedRgb, boolean smoked, boolean frostedOverSharp) {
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

    /** Translucent Android 17 tint layered over the live vibrant blurred Home dock & top-bar pills. */
    static int[] dockGlassColors(int seedRgb) {
        return dockGlassColors(glassStyle, seedRgb);
    }

    static int[] dockGlassColors(int style, int seedRgb) {
        switch (style) {
            case STYLE_OBSIDIAN:
                return new int[]{0xB4090B10, 0xC0030406, 0xCC000002};
            case STYLE_FROST: {
                int lightTint = tonalLightTint(seedRgb);
                int top = mixRgb(0xF6F8FC, lightTint, 0.32f);
                int mid = mixRgb(0xEAEFF7, lightTint, 0.32f);
                int bot = mixRgb(0xDDE4F0, lightTint, 0.28f);
                return new int[]{(0xA8 << 24) | top, (0xA0 << 24) | mid, (0xB4 << 24) | bot};
            }
            case STYLE_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x222A38, accent800, 0.20f);
                int mid = mixRgb(0x141A24, accent800, 0.16f);
                int bot = mixRgb(0x0C1018, accent800, 0.16f);
                return new int[]{(0x2A << 24) | top, (0x20 << 24) | mid, (0x36 << 24) | bot};
            }
            case STYLE_LIQUID_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x1E2838, accent800, 0.14f);
                int mid = mixRgb(0x121824, accent800, 0.10f);
                int bot = mixRgb(0x0A0E18, accent800, 0.10f);
                return new int[]{(0x22 << 24) | top, (0x1C << 24) | mid, (0x2A << 24) | bot};
            }
            case STYLE_CHROMATIC: {
                int accent700 = tonalAccent700(seedRgb);
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x283244, accent700, 0.72f);
                int mid = mixRgb(0x161E2C, accent800, 0.76f);
                int bot = mixRgb(0x0E1420, accent800, 0.80f);
                return new int[]{(0x6C << 24) | top, (0x5C << 24) | mid, (0x78 << 24) | bot};
            }
            case STYLE_TONAL:
            default: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x2A303B, accent800, 0.36f);
                int mid = mixRgb(0x161A22, accent800, 0.28f);
                int bot = mixRgb(0x0E1218, accent800, 0.30f);
                return new int[]{(0x4E << 24) | top, (0x3E << 24) | mid, (0x5E << 24) | bot};
            }
        }
    }

    /**
     * Scales dock glass tint alpha cleanly for user-chosen {@code dock_opacity} (0..100%) across all 6 glass styles:
     * 0% = pure zero-tint glass (0.0x), 30% = airy crystal tint (0.55x), 70% = balanced Apple TV glass (~1.09x),
     * 100% = dense frost (1.50x).
     */
    static int[] dockGlassColors(int style, int seedRgb, int opacityPercent) {
        int[] base = dockGlassColors(style, seedRgb);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        float scale = clamped <= 30
                ? (0.55f * (clamped / 30f))
                : (0.55f + 0.95f * ((clamped - 30f) / 70f));
        int[] out = new int[base.length];
        for (int i = 0; i < base.length; i++) {
            int a = (base[i] >>> 24) & 0xFF;
            int scaledA = clamped == 0 ? 0 : Math.max(1, Math.min(0xEC, Math.round(a * scale)));
            out[i] = (scaledA << 24) | (base[i] & 0x00FFFFFF);
        }
        return out;
    }

    /**
     * Unified transparent-to-solid surface colors (used identically across Dock, Top Pills, and Modal Windows
     * when {@link #glassFrostedFillEnabled} is OFF). Sweeps continuously from 0% (pure clear glass) through
     * 30..100% while preserving each style's distinct opacity envelope.
     */
    static int[] solidOrClearSurfaceColors(int style, int seedRgb, int opacityPercent) {
        int[] base = panelGlassColors(style, seedRgb, true, false);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int minTop;
        int maxTop;
        int spread;
        switch (style) {
            case STYLE_LIQUID_CLEAR:
                minTop = 0x16;
                maxTop = 0x4E;
                spread = 0x0A;
                break;
            case STYLE_CLEAR:
                minTop = 0x26;
                maxTop = 0x7E;
                spread = 0x10;
                break;
            case STYLE_TONAL:
                minTop = 0x40;
                maxTop = 0xC4;
                spread = 0x12;
                break;
            case STYLE_CHROMATIC:
                minTop = 0x48;
                maxTop = 0xCE;
                spread = 0x12;
                break;
            case STYLE_FROST:
                minTop = 0x52;
                maxTop = 0xE2;
                spread = 0x10;
                break;
            case STYLE_OBSIDIAN:
            default:
                minTop = 0x60;
                maxTop = 0xF0;
                spread = 0x0C;
                break;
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

    /**
     * Lightweight hardware-translucent glass body for modal windows &amp; nested menus when
     * {@link #glassFrostedFillEnabled} is OFF: zero interior blur/shader passes, seamless transition
     * into the crisp liquid bezel, and calibrated contrast from 0% (pure clear) through 30..100%.
     */
    static int[] modalTranslucentSurfaceColors(int style, int seedRgb, int opacityPercent, boolean overSharpUi) {
        int[] base = panelGlassColors(style, seedRgb, true, false);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int minTop;
        int maxTop;
        int spread;
        switch (style) {
            case STYLE_LIQUID_CLEAR:
                minTop = 0x16;
                maxTop = 0x74;
                spread = 0x0C;
                break;
            case STYLE_CLEAR:
                minTop = 0x24;
                maxTop = 0x8A;
                spread = 0x10;
                break;
            case STYLE_TONAL:
                minTop = 0x3C;
                maxTop = 0xC4;
                spread = 0x12;
                break;
            case STYLE_CHROMATIC:
                minTop = 0x44;
                maxTop = 0xCC;
                spread = 0x12;
                break;
            case STYLE_FROST:
                minTop = 0x52;
                maxTop = 0xE2;
                spread = 0x10;
                break;
            case STYLE_OBSIDIAN:
            default:
                minTop = 0x58;
                maxTop = 0xEC;
                spread = 0x0C;
                break;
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

    /**
     * Scales frosted panel gradient alphas smoothly by the global {@code glassOpacity} (0..100%)
     * so Windows, Dock, and Top Pills respond in complete lockstep to the user's Glass Opacity slider.
     */
    static int[] panelGlassColorsForOpacity(int style, int seedRgb, boolean smoked,
                                            boolean frostedOverSharp, int opacityPercent, boolean frostedFill) {
        if (!frostedFill) {
            return modalTranslucentSurfaceColors(style, seedRgb, opacityPercent, frostedOverSharp);
        }
        int[] base = panelGlassColors(style, seedRgb, smoked, frostedOverSharp);
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        // Unified opacity sweep across ALL 6 glass styles:
        // 0% = pure zero-tint glass, 30% = ultra-airy crystal, 70% = balanced Apple TV glass,
        // 100% = crisp high-contrast readability (including bright external apps!).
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

    /** Blurred wallpaper backdrop alpha (0..255) inside the Liquid Glass Dock for {@code dock_opacity} (0..100%). */
    static int dockBackdropAlpha(int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        if (clamped <= 30) {
            return Math.max(0, Math.round(115f * (clamped / 30f)));
        }
        float t = (clamped - 30f) / 70f;
        return Math.max(96, Math.min(255, Math.round(115f + 140f * t)));
    }

    /**
     * Subtle fixed-function hardware crystal pass alpha (0..255) compositing {@code bg.sharp} directly
     * over opaque {@code bg.blur} inside {@code PanelDrawable} (~0.7 ms vs ~22 ms full-panel AGSL):
     * gives Liquid Clear &amp; Clear luminous crystal depth matched 1:1 with the refracted Liquid Glass rim
     * while preventing unblurred underlying Home/Settings text from bleeding through or breaking the rim.
     */
    static int panelInteriorSharpAlpha(int style, int opacityPercent, boolean nestedOverSharp) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int alpha;
        if (style == STYLE_LIQUID_CLEAR) {
            // Sweeps smoothly with Krytí skla: 0% -> 255 (100% pure crystal), 30% -> 226 (89%), 70% -> 126 (49%), 100% -> 52 (20%)
            if (clamped <= 30) {
                alpha = Math.round(255f - 29f * (clamped / 30f));
            } else {
                float airy = 1f - ((clamped - 30f) / 70f);
                alpha = Math.round(52f + 174f * airy);
            }
            if (nestedOverSharp) alpha = Math.round(alpha * (clamped == 0 ? 0.70f : 0.50f));
        } else if (style == STYLE_CLEAR) {
            // 0% -> 235 (92% crystal), 30% -> 172 (67%), 70% -> 91 (36%), 100% -> 30 (12%)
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

    /** Recessed translucent glass pocket for Home folder tiles so blurred dock glass shines through. */
    static int[] folderPocketColors(int seedRgb) {
        return folderPocketColors(glassStyle, seedRgb);
    }

    static int[] folderPocketColors(int style, int seedRgb) {
        switch (style) {
            case STYLE_OBSIDIAN:
                return new int[]{0xBA0B0E14, 0xC8040508, 0xD6010103};
            case STYLE_FROST: {
                int lightTint = tonalLightTint(seedRgb);
                int top = mixRgb(0xF2F5FA, lightTint, 0.30f);
                int mid = mixRgb(0xE4EAF4, lightTint, 0.28f);
                int bot = mixRgb(0xD8E0EE, lightTint, 0.26f);
                return new int[]{(0xBA << 24) | top, (0xC6 << 24) | mid, (0xD0 << 24) | bot};
            }
            case STYLE_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x202633, accent800, 0.20f);
                int mid = mixRgb(0x131720, accent800, 0.16f);
                int bot = mixRgb(0x0B0E15, accent800, 0.14f);
                return new int[]{(0x52 << 24) | top, (0x60 << 24) | mid, (0x70 << 24) | bot};
            }
            case STYLE_LIQUID_CLEAR: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x1A2230, accent800, 0.14f);
                int mid = mixRgb(0x101622, accent800, 0.10f);
                int bot = mixRgb(0x090D16, accent800, 0.10f);
                return new int[]{(0x34 << 24) | top, (0x3E << 24) | mid, (0x4A << 24) | bot};
            }
            case STYLE_CHROMATIC: {
                int accent700 = tonalAccent700(seedRgb);
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x202838, accent700, 0.70f);
                int mid = mixRgb(0x141B28, accent800, 0.74f);
                int bot = mixRgb(0x0C101A, accent800, 0.78f);
                return new int[]{(0x8C << 24) | top, (0x9A << 24) | mid, (0xAA << 24) | bot};
            }
            case STYLE_TONAL:
            default: {
                int accent800 = tonalAccent800(seedRgb);
                int top = mixRgb(0x202633, accent800, 0.30f);
                int mid = mixRgb(0x131720, accent800, 0.24f);
                int bot = mixRgb(0x0B0E15, accent800, 0.22f);
                return new int[]{(0x78 << 24) | top, (0x88 << 24) | mid, (0x9A << 24) | bot};
            }
        }
    }

    /**
     * Computes adaptive inner card/row/tile surface colors {@code [fillArgb, strokeArgb]} harmonized
     * with both the active {@link #glassStyle} and the live wallpaper seed (replaces flat generic grays).
     * Pure JVM-testable math.
     */
    static int[] innerSurfaceColors(int style, int seedRgb, boolean focused) {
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

    static int adaptiveDividerColor() {
        switch (glassStyle) {
            case STYLE_FROST:
                return 0x240F172A;
            case STYLE_OBSIDIAN:
                return 0x1EFFFFFF;
            case STYLE_CHROMATIC:
                return (0x34 << 24) | tonalRimTint(dynamicSeedRgb);
            case STYLE_CLEAR:
                return 0x26FFFFFF;
            case STYLE_LIQUID_CLEAR:
                return 0x34FFFFFF;
            case STYLE_TONAL:
            default:
                return (0x26 << 24) | mixRgb(0xFFFFFF, tonalRimTint(dynamicSeedRgb), 0.35f);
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

    static ColorStateList adaptivePillTextColors() {
        int focused = isLightGlass() ? 0xFF0A101E : 0xFFFFFFFF;
        int rest = isLightGlass() ? 0xDE0F172A : 0xE0FFFFFF;
        return new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                new int[]{focused, rest});
    }

    static ColorStateList adaptiveSubTextColors() {
        int focused = isLightGlass() ? 0xE61E293B : 0xEBFFFFFF;
        int rest = isLightGlass() ? 0xA8334155 : 0x9EFFFFFF;
        return new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                new int[]{focused, rest});
    }

    private static GradientDrawable makeAdaptiveSurfaceBox(float density, float cornerRadiusDp,
                                                           int fillArgb, int strokeArgb, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(effectiveRadiusDp(cornerRadiusDp) * density);
        g.setColor(fillArgb);
        if (strokeDp > 0f && ((strokeArgb >>> 24) & 0xFF) > 0) {
            g.setStroke(Math.max(1, Math.round(strokeDp * density)), strokeArgb);
        }
        return g;
    }

    /**
     * Adaptive inner tile/button background (Control Center tiles, media buttons, filter pills, action buttons).
     * When {@code accentColor != 0}, renders a subtle active-state tint harmonized with dark or Frost White glass.
     */
    static StateListDrawable makeAdaptiveTileBg(float density, float cornerRadiusDp, int accentColor) {
        int style = glassStyle;
        int seed = dynamicSeedRgb;
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        int restFill = rest[0], restStroke = rest[1];
        int focFill = foc[0], focStroke = foc[1];
        if (accentColor != 0) {
            int rgb = accentColor & 0x00FFFFFF;
            if (isLightGlass(style)) {
                int deep = refineLightFocusAccent(rgb);
                restFill = (0x24 << 24) | deep;
                restStroke = (0x7C << 24) | deep;
                focFill = (0x36 << 24) | deep;
                focStroke = (0xB8 << 24) | deep;
            } else {
                int ref = refineFocusAccent(rgb);
                restFill = (0x3A << 24) | rgb;
                restStroke = (0x84 << 24) | ref;
                focFill = (0x54 << 24) | rgb;
                focStroke = (0xB8 << 24) | ref;
            }
        }
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, focFill, focStroke, 1.1f));
        sl.addState(new int[]{},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, restFill, restStroke, 1.0f));
        return sl;
    }

    /**
     * Adaptive Settings choice pill / selectable row background supporting both {@code state_selected}
     * and {@code state_focused} states cleanly across all 5 Glass Material styles.
     */
    static StateListDrawable makeAdaptiveChoiceBg(float density, float cornerRadiusDp, int selectedAccentColor) {
        int style = glassStyle;
        int seed = dynamicSeedRgb;
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        int selRgb = (selectedAccentColor != 0 ? selectedAccentColor : 0x34C759) & 0x00FFFFFF;
        int selFill, selStroke, selFocFill, selFocStroke;
        if (isLightGlass(style)) {
            int deep = refineLightFocusAccent(selRgb);
            selFill = (0x26 << 24) | deep;
            selStroke = (0x92 << 24) | deep;
            selFocFill = (0x38 << 24) | deep;
            selFocStroke = (0xC6 << 24) | deep;
        } else {
            int ref = refineFocusAccent(selRgb);
            selFill = (0x3A << 24) | selRgb;
            selStroke = (0xA8 << 24) | ref;
            selFocFill = (0x52 << 24) | selRgb;
            selFocStroke = (0xD2 << 24) | ref;
        }
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_selected},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, selFocFill, selFocStroke, 1.25f));
        sl.addState(new int[]{android.R.attr.state_selected},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, selFill, selStroke, 1.2f));
        sl.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, foc[0], foc[1], 1.1f));
        sl.addState(new int[]{},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, rest[0], rest[1], 1.0f));
        return sl;
    }

    /**
     * Adaptive list / context-menu row background (e.g. {@code item_input}, popups, sub-menus, pickers).
     * When {@code cardRest} is false, uses a delicate subtle rest fill (~45% of card alpha) so context menus
     * stay airy while still clearly echoing the active glass material and wallpaper tint.
     */
    static StateListDrawable makeAdaptiveRowBg(float density, float cornerRadiusDp, boolean cardRest) {
        int style = glassStyle;
        int seed = dynamicSeedRgb;
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        int restFill;
        int restStroke;
        if (cardRest) {
            restFill = rest[0];
            restStroke = rest[1];
        } else {
            int a = Math.round(((rest[0] >>> 24) & 0xFF) * 0.44f);
            int sa = Math.round(((rest[1] >>> 24) & 0xFF) * 0.42f);
            restFill = (a << 24) | (rest[0] & 0x00FFFFFF);
            restStroke = (sa << 24) | (rest[1] & 0x00FFFFFF);
        }
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, foc[0], foc[1], 1.1f));
        sl.addState(new int[]{},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, restFill, restStroke, cardRest ? 1.0f : 0.85f));
        return sl;
    }

    /** Adaptive static container card background (e.g. info boxes, media strip, empty-state boxes, app cards). */
    static GradientDrawable makeAdaptiveCardBg(float density, float cornerRadiusDp, boolean elevated) {
        int[] cols = innerSurfaceColors(glassStyle, dynamicSeedRgb, elevated);
        return makeAdaptiveSurfaceBox(density, cornerRadiusDp, cols[0], cols[1], 1.0f);
    }

    /** Adaptive text input field background (Search, Folder name, HA config inputs). */
    static StateListDrawable makeAdaptiveInputBg(float density, float cornerRadiusDp) {
        int style = glassStyle;
        int seed = dynamicSeedRgb;
        int[] rest = innerSurfaceColors(style, seed, false);
        int[] foc = innerSurfaceColors(style, seed, true);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, foc[0], foc[1], 1.3f));
        sl.addState(new int[]{},
                makeAdaptiveSurfaceBox(density, cornerRadiusDp, rest[0], rest[1], 1.0f));
        return sl;
    }

    /**
     * Pure-JVM color adapter mapping dark-glass ink/accent colors to high-contrast equivalents for Frost White glass.
     * Preserves alpha structure and hue while transforming bright whites -> deep graphite (#0F172A/#1E293B/#334155)
     * and bright pastels (#93C5FD, #4ADE80, #FBBF24, #F87171) -> crisp deep jewel tones.
     */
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
            float sat = clampFloat(Math.max(hsv[1], 0.72f), 0.72f, 0.94f);
            float val = clampFloat(hsv[2] * 0.50f, 0.34f, 0.48f);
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

    private static final java.util.WeakHashMap<View, Boolean> PRESERVE_IMAGE_VIEWS = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<View, OrigViewTheme> ORIG_THEMES = new java.util.WeakHashMap<>();

    private static final class OrigViewTheme {
        @Nullable ColorStateList textColors;
        @Nullable ColorStateList hintColors;
        float shadowRadius;
        float shadowDx;
        float shadowDy;
        int shadowColor;
        boolean hadLuminousTitle;
        boolean padCaptured;
        boolean shadowPadApplied;
        boolean shadowEffectApplied;
        int padL, padT, padR, padB;
        int appliedAddL, appliedAddT, appliedAddR, appliedAddB;
        int lpWidth, lpHeight;
        boolean marginRelative;
        int mStart, mTop, mEnd, mBottom;
        int mLeft, mRight;
        @Nullable ColorStateList imageTint;
        boolean imageHadExplicitTint;
        boolean isDivider;
        int dividerColor;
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
        int[] add = computeShadowSafeInsets(orig.padL, orig.padT, orig.padR, orig.padB, d, radiusPx, dyPx, heading);
        if (add[0] == 0 && add[1] == 0 && add[2] == 0 && add[3] == 0) {
            if (orig.shadowPadApplied) restoreShadowSafePadding(tv, orig);
            return true;
        }
        if (orig.shadowPadApplied
                && orig.appliedAddL == add[0] && orig.appliedAddT == add[1]
                && orig.appliedAddR == add[2] && orig.appliedAddB == add[3]) {
            return true;
        }
        tv.setPadding(orig.padL + add[0], orig.padT + add[1], orig.padR + add[2], orig.padB + add[3]);
        // Preserve exact inner text area when a TextView uses an explicit fixed width/height (e.g. AppLibraryDialog title dp(36)).
        if (orig.lpWidth > 0) {
            lp.width = orig.lpWidth + add[0] + add[2];
        }
        if (orig.lpHeight > 0) {
            lp.height = orig.lpHeight + add[1] + add[3];
        }
        if (orig.marginRelative) {
            boolean rtl = tv.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            lp.setMarginStart(orig.mStart - (rtl ? add[2] : add[0]));
            lp.setMarginEnd(orig.mEnd - (rtl ? add[0] : add[2]));
        } else {
            lp.leftMargin = orig.mLeft - add[0];
            lp.rightMargin = orig.mRight - add[2];
        }
        lp.topMargin = orig.mTop - add[1];
        lp.bottomMargin = orig.mBottom - add[3];
        tv.setLayoutParams(lp);
        orig.appliedAddL = add[0];
        orig.appliedAddT = add[1];
        orig.appliedAddR = add[2];
        orig.appliedAddB = add[3];
        orig.shadowPadApplied = true;
        ViewParent p = tv.getParent();
        for (int depth = 0; depth < 4 && p instanceof ViewGroup; depth++) {
            ViewGroup vg = (ViewGroup) p;
            if (vg instanceof android.widget.ScrollView
                    || vg instanceof android.widget.HorizontalScrollView
                    || vg instanceof androidx.recyclerview.widget.RecyclerView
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

    /** Marks a colorful artwork/banner/icon/QR ImageView so Frost White theming never tints it monochrome. */
    static void markPreserveImage(@Nullable View v) {
        if (v != null) PRESERVE_IMAGE_VIEWS.put(v, Boolean.TRUE);
    }

    /**
     * Losslessly adapts text colors, hint colors, monochrome vector/tinted UI icons, luminous modal titles,
     * and hairline dividers across a panel hierarchy for the active {@link #glassStyle}.
     * Safe to invoke repeatedly during live style switching: original dark-mode colors are captured once
     * and restored verbatim whenever switching back from Frost White to any dark style.
     */
    static void applyAdaptiveContentTheme(@Nullable View root) {
        if (root == null) return;
        applyAdaptiveContentThemeRec(root, isLightGlass(), glassStyle == STYLE_LIQUID_CLEAR, adaptiveDividerColor());
    }

    private static void applyAdaptiveContentThemeRec(View v, boolean light, boolean liquidClear, int dividerColor) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            OrigViewTheme orig = ORIG_THEMES.get(tv);
            if (orig == null) {
                orig = new OrigViewTheme();
                orig.textColors = tv.getTextColors();
                orig.hintColors = tv.getHintTextColors();
                orig.shadowRadius = tv.getShadowRadius();
                orig.shadowDx = tv.getShadowDx();
                orig.shadowDy = tv.getShadowDy();
                orig.shadowColor = tv.getShadowColor();
                orig.hadLuminousTitle = Boolean.TRUE.equals(LUMINOUS_TITLES.get(tv))
                        || tv.getPaint().getShader() instanceof LinearGradient;
                ORIG_THEMES.put(tv, orig);
            } else if (Boolean.TRUE.equals(LUMINOUS_TITLES.get(tv))
                    || tv.getPaint().getShader() instanceof LinearGradient) {
                orig.hadLuminousTitle = true;
            }
            float d = tv.getResources().getDisplayMetrics().density;
            if (orig.textColors != null) {
                tv.setTextColor(light ? adaptColorStateListForLight(orig.textColors) : orig.textColors);
            }
            if (orig.hintColors != null) {
                tv.setHintTextColor(light ? adaptColorStateListForLight(orig.hintColors) : orig.hintColors);
            }
            boolean wantLiquidShadow = liquidClear && !light && (orig.shadowRadius <= 0.1f || orig.hadLuminousTitle);
            if (wantLiquidShadow) {
                boolean heading = orig.hadLuminousTitle || tv.getTextSize() >= 18f * d;
                float r = liquidClearShadowRadiusPx(d, heading);
                float dy = liquidClearShadowDyPx(d, heading);
                int sc = liquidClearShadowColor(heading);
                boolean padded = applyShadowSafePadding(tv, orig, d, r, dy, heading);
                if (orig.hadLuminousTitle) {
                    // Re-apply AFTER applyShadowSafePadding so the LinearGradient's top matches the updated paddingTop!
                    applyLuminousTitle(tv, d, false);
                }
                RenderEffect titleEffect = (heading && padded) ? liquidTitleDropShadowEffect(d) : null;
                if (titleEffect != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
                    tv.getPaint().clearShadowLayer();
                    if (tv instanceof LuminousTarget) {
                        ((LuminousTarget) tv).setSeparateShadow(0f, 0f, Color.TRANSPARENT);
                    }
                    tv.setRenderEffect(titleEffect);
                    orig.shadowEffectApplied = true;
                } else {
                    if (orig.shadowEffectApplied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        tv.setRenderEffect(null);
                        orig.shadowEffectApplied = false;
                    }
                    if (tv instanceof LuminousTarget) {
                        tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
                        ((LuminousTarget) tv).setSeparateShadow(r, dy, sc);
                    } else {
                        if (tv.getPaint().getShader() instanceof LinearGradient) {
                            tv.getPaint().setShader(null);
                            tv.setTextColor(Color.WHITE);
                        }
                        tv.setShadowLayer(r, 0f, dy, sc);
                    }
                }
            } else {
                if (orig.shadowEffectApplied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    tv.setRenderEffect(null);
                    orig.shadowEffectApplied = false;
                }
                restoreShadowSafePadding(tv, orig);
                if (orig.hadLuminousTitle) {
                    applyLuminousTitle(tv, d, false);
                    if (tv instanceof LuminousTarget) {
                        ((LuminousTarget) tv).setSeparateShadow(0f, 0f, Color.TRANSPARENT);
                    }
                    tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
                } else if (orig.shadowRadius <= 0.1f) {
                    tv.setShadowLayer(0f, 0f, 0f, 0);
                } else {
                    tv.setShadowLayer(orig.shadowRadius, orig.shadowDx, orig.shadowDy, orig.shadowColor);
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
                    ORIG_THEMES.put(iv, orig);
                }
                if (orig.imageHadExplicitTint && orig.imageTint != null) {
                    iv.setImageTintList(light ? adaptColorStateListForLight(orig.imageTint) : orig.imageTint);
                } else if (iv.getDrawable() instanceof VectorDrawable) {
                    iv.setImageTintList(light ? ColorStateList.valueOf(0xE60F172A) : null);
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
                    orig.dividerColor = ((ColorDrawable) bg).getColor();
                    ORIG_THEMES.put(v, orig);
                }
            }
            if (orig != null && orig.isDivider) {
                v.setBackgroundColor(dividerColor);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                applyAdaptiveContentThemeRec(vg.getChildAt(i), light, liquidClear, dividerColor);
            }
        }
    }

    /** Shared 128x128 uncorrelated monochrome noise texture (64 KB RAM) for seamless etched-glass micro-grain. */
    static BitmapShader noiseShader() {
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
            sharedNoiseBitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
            sharedNoiseShader = new BitmapShader(sharedNoiseBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return sharedNoiseShader;
    }

    /** Creates a preconfigured Paint drawing subtle etched frosted-glass micro-grain at the requested alpha (0..255). */
    static Paint createNoisePaint(int alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(noiseShader());
        p.setAlpha(alpha);
        return p;
    }

    /** Creates the unified Android 17 frosted-glass panel Drawable (zero allocations in draw()). */
    static Drawable createPanelDrawable(float density, float cornerRadiusDp, boolean smoked) {
        return new PanelDrawable(null, density, cornerRadiusDp * density, smoked, false);
    }

    /** Applies the Android 17 Liquid Glass panel Drawable (with live AGSL edge refraction on API 33+). */
    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked, boolean clipToOutline) {
        applyPanelSurface(panel, density, cornerRadiusDp, smoked, clipToOutline, false);
    }

    /** Applies the Android 17 Liquid Glass panel Drawable, optionally blurring a sharp live backdrop (e.g. screensaver video). */
    static void applyPanelSurface(View panel, float density, float cornerRadiusDp, boolean smoked,
                                  boolean clipToOutline, boolean overSharpBackdrop) {
        float radiusPx = cornerRadiusDp * density;
        Drawable existing = panel.getBackground();
        if (existing instanceof PanelDrawable) {
            ((PanelDrawable) existing).updateConfig(radiusPx, smoked, overSharpBackdrop);
        } else {
            panel.setBackground(new PanelDrawable(panel, density, radiusPx, smoked, overSharpBackdrop));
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

    /** Updates a panel's smoked fallback state in-place without recreating drawables or leaking listeners. */
    static void setPanelSmoked(@Nullable View panel, boolean smoked) {
        if (panel == null) return;
        Drawable bg = panel.getBackground();
        if (bg instanceof PanelDrawable) {
            ((PanelDrawable) bg).setSmoked(smoked);
            panel.invalidate();
        }
    }

    /** Sets (or clears) a live per-panel refraction backdrop (e.g. live Aerial video frames on screensaver). */
    static void setPanelBackdrop(@Nullable View panel, @Nullable RefractionBackdrop backdrop) {
        if (panel == null) return;
        Drawable bg = panel.getBackground();
        if (bg instanceof PanelDrawable) {
            ((PanelDrawable) bg).setCustomBackdrop(backdrop);
            panel.invalidate();
        }
    }

    /** Zero-allocation-per-frame Android 17 Liquid Glass panel background with live AGSL background refraction. */
    private static final class PanelDrawable extends Drawable {
        @Nullable
        private final WeakReference<View> hostRef;
        private final float density;
        private float cornerRadiusPx;
        private boolean smoked;
        private boolean overSharpBackdrop;
        @Nullable
        private volatile RefractionBackdrop customBackdrop;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerShadowBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF rect = new RectF();
        private final RectF localRect = new RectF();
        private final RectF insetRect = new RectF();
        private final int[] winLoc = new int[2];
        private final int[] scrLoc = new int[2];
        private final Matrix rootMatrix = new Matrix();
        private final float[] rootMatrixVals = new float[9];
        private final Matrix tempMatrix = new Matrix();
        private final float[] matrixVals = new float[9];
        private final float[] originOut = new float[2];
        @Nullable
        private RuntimeShader liquidShader;
        private boolean liquidShaderFailed;
        private long boundBackdropKey = -1L;
        private int lastRimSeed = -1;
        private float cachedRimR = 1f, cachedRimG = 1f, cachedRimB = 1f;
        private int liquidAlpha = 255;
        private int lastW = -1;
        private int lastH = -1;
        private int lastSeed = -1;
        private int lastFillMode = -1;
        private int lastStyle = -1;
        private int lastOpacity = -1;
        private boolean lastFrostedFill = true;
        private int cachedTintTopArgb;
        private int cachedTintBotArgb;
        private final Paint basicBlurPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Matrix basicBlurMatrix = new Matrix();
        @Nullable
        private Bitmap localBlurBmp;
        @Nullable
        private BitmapShader localBlurShader;
        private final Paint crystalSharpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Matrix crystalSharpMatrix = new Matrix();
        @Nullable
        private Bitmap localSharpBmp;
        @Nullable
        private BitmapShader localSharpShader;
        private final Paint ambientOverlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix ambientOverlayMatrix = new Matrix();
        @Nullable
        private Bitmap localAmbientBmp;
        @Nullable
        private BitmapShader localAmbientShader;
        private int localAmbientFilterRgb = -1;
        @Nullable
        private android.graphics.PorterDuffColorFilter localAmbientFilter;
        private final Paint heroOverlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix heroOverlayMatrix = new Matrix();
        @Nullable
        private Bitmap localHeroBmp;
        @Nullable
        private BitmapShader localHeroShader;
        private int lastBlurFilterStyle = -1;
        private int lastBlurFilterOpacity = -1;
        private android.graphics.ColorFilter cachedBlurFilter;
        @Nullable
        private RenderNode panelCacheNode;
        @Nullable
        private RenderNode fadeFromNode;
        private long backdropFadeStartMs;
        private boolean cacheWasLiveUi;
        private int cacheW = -1, cacheH = -1, cacheSeed = -1, cacheBgVer = -1, cacheFillMode = -1, cacheStyle = -1, cacheOpacity = -1, cacheAmbientGen = -1;
        private long cacheBgKey = -1L;
        private float cacheRad = -1f, cacheOriginX = Float.NaN, cacheOriginY = Float.NaN, cacheScaleX = -1f, cacheScaleY = -1f;
        private boolean cacheNeedInterior, cacheOptical, cacheSmoked, cacheFrostedFill;
        boolean useRestingCoords;
        boolean animatingLive;
        long liveMinIntervalMs;
        long lastLiveRecordMs;
        boolean suppressDraw;

        PanelDrawable(@Nullable View host, float density, float cornerRadiusPx, boolean smoked, boolean overSharpBackdrop) {
            this.hostRef = host != null ? new WeakReference<>(host) : null;
            this.density = density;
            this.cornerRadiusPx = cornerRadiusPx;
            this.smoked = smoked;
            this.overSharpBackdrop = overSharpBackdrop;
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
                        releasePanelCacheNode();
                    }
                });
            }

            outerShadowBorder.setStyle(Paint.Style.STROKE);
            outerShadowBorder.setStrokeWidth(0.85f * density);
            outerShadowBorder.setColor(0x36000000);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(1.25f * density);
        }

        private void releaseFadeFromNode() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && fadeFromNode != null) {
                fadeFromNode.setUseCompositingLayer(false, null);
                fadeFromNode.discardDisplayList();
                fadeFromNode = null;
            }
            backdropFadeStartMs = 0L;
        }

        private void releasePanelCacheNode() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && panelCacheNode != null) {
                panelCacheNode.setUseCompositingLayer(false, null);
                panelCacheNode.discardDisplayList();
                panelCacheNode = null;
            }
            releaseFadeFromNode();
            localBlurBmp = null;
            localBlurShader = null;
            basicBlurPaint.setShader(null);
            localSharpBmp = null;
            localSharpShader = null;
            crystalSharpPaint.setShader(null);
            cacheW = -1;
        }

        void setCustomBackdrop(@Nullable RefractionBackdrop backdrop) {
            this.customBackdrop = backdrop;
            this.cacheW = -1;
            invalidateSelf();
        }

        void setSmoked(boolean smoked) {
            if (this.smoked == smoked) return;
            this.smoked = smoked;
            this.lastSeed = -1;
            this.cacheW = -1;
            invalidateSelf();
        }

        void updateConfig(float radiusPx, boolean smoked, boolean overSharpBackdrop) {
            this.cornerRadiusPx = radiusPx;
            this.smoked = smoked;
            this.overSharpBackdrop = overSharpBackdrop;
            this.lastSeed = -1;
            this.cacheW = -1;
            invalidateSelf();
        }

        private void ensureShaders(RectF r, int fillMode) {
            int w = Math.round(r.width());
            int h = Math.round(r.height());
            int seed = dynamicSeedRgb;
            int style = glassStyle;
            int op = glassOpacity;
            boolean frostedFill = glassFrostedFillEnabled;
            if (w == lastW && h == lastH && seed == lastSeed && fillMode == lastFillMode
                    && style == lastStyle && op == lastOpacity && frostedFill == lastFrostedFill) return;
            lastW = w;
            lastH = h;
            lastSeed = seed;
            lastFillMode = fillMode;
            lastStyle = style;
            lastOpacity = op;
            lastFrostedFill = frostedFill;

            int[] cols = panelGlassColorsForOpacity(style, seed, fillMode == 2, fillMode == 1, op, frostedFill);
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
                int bounce = tonalRimTint(seed);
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

        @Nullable
        private RefractionBackdrop resolveBackdrop(@Nullable View host) {
            if (host == null || !host.isAttachedToWindow()) return null;
            // 4-Layer Liquid Glass Backdrop Hierarchy:
            // - Layer 0 (Base): Wallpaper / HeroArt (homeWallpaperRefraction) or External App (overlayRefraction).
            // - Layer 1 (Home Chrome): Dock, Top Pills, Liquid Clock -> strictly sample Layer 0 (Wallpaper/HeroArt).
            // - Layer 2 (Primary Modals / Overlays / Add-ons): Folder, All Apps, Recents, Control Center,
            //   Settings, Discover, direct Home popups -> sample homeLiveRefraction (Wallpaper + Dock + Home icons)
            //   over Home, or overlayRefraction over an external app.
            // - Layer 3 (Nested Context Menus & Sub-Dialogs above a Layer 2 modal): ALWAYS sample nestedRefraction
            //   (Layer 0 + Layer 1 + the live Layer 2 modal & its cards/icons behind them), while the Layer 2
            //   source panel itself stays locked to Layer 0/1 so it never refracts itself.
            RefractionBackdrop bg;
            RefractionBackdrop nested = findNestedBackdropFor(host);
            RefractionBackdrop aerial = homeAerialRefraction();
            if (customBackdrop != null) {
                bg = customBackdrop;
            } else if (nested != null) {
                bg = nested;
            } else if (smoked) {
                RefractionBackdrop ov = overlayRefraction;
                if (ov != null && !ov.sharp.isRecycled() && !ov.blur.isRecycled()) {
                    bg = ov;
                } else if (aerial != null && MainActivity.isHomeVisible()) {
                    bg = aerial;
                } else if (MainActivity.isHomeVisible()) {
                    bg = activeRefractionBackdrop();
                } else {
                    bg = null;
                }
            } else if (aerial != null && MainActivity.isHomeVisible() && !hasOverlayRefraction()) {
                bg = aerial;
            } else {
                bg = activeRefractionBackdrop();
            }
            if (bg == null || bg.sharp.isRecycled() || bg.blur.isRecycled()) return null;
            return bg;
        }

        private void resolveScreenTransform(View host, RefractionBackdrop bg, float[] outOriginScale) {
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
                outOriginScale[0] = rx;
                outOriginScale[1] = ry;
                outOriginScale[2] = 1f;
                outOriginScale[3] = 1f;
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                rootMatrix.reset();
                rootView.transformMatrixToGlobal(rootMatrix);
                rootMatrix.getValues(rootMatrixVals);
                tempMatrix.reset();
                host.transformMatrixToGlobal(tempMatrix);
                tempMatrix.getValues(matrixVals);
                computeScreenOrigin(
                        matrixVals[Matrix.MTRANS_X], matrixVals[Matrix.MTRANS_Y],
                        rootMatrixVals[Matrix.MTRANS_X], rootMatrixVals[Matrix.MTRANS_Y],
                        winOffX, winOffY, originOut);
                outOriginScale[0] = originOut[0];
                outOriginScale[1] = originOut[1];
                outOriginScale[2] = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_X]));
                outOriginScale[3] = Math.max(0.05f, Math.abs(matrixVals[Matrix.MSCALE_Y]));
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
                outOriginScale[0] = hostWinLoc[0];
                outOriginScale[1] = hostWinLoc[1];
                outOriginScale[2] = Math.max(0.05f, Math.abs(sx));
                outOriginScale[3] = Math.max(0.05f, Math.abs(sy));
            }
        }

        private final float[] transformTmp = new float[4];
        private final int[] hostWinLoc = new int[2];

        private boolean drawLiquidGlassPass(Canvas canvas, RectF r, float rad, @Nullable RefractionBackdrop bg,
                                            float originX, float originY, float scaleX, float scaleY,
                                            boolean interiorBlurOnly, boolean drewInteriorBlur, float interiorBlurRatio, int alpha) {
            if (!homeLiquidOpticsEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                    || liquidShaderFailed || bg == null) {
                return false;
            }
            if (liquidShader == null) {
                liquidShader = acquireLiquidShader();
                boundBackdropKey = -1L;
                if (liquidShader == null) {
                    liquidShaderFailed = true;
                    return false;
                }
            }

            fillPaint.setDither(true);
            rimPaint.setDither(true);
            float w = r.width();
            float h = r.height();
            boolean useOpticalLiquid = homeLiquidOpticsEnabled;
            float bezel = Math.min((useOpticalLiquid ? 27.5f : 20.5f) * density, Math.min(w, h) * 0.27f);
            float refract = Math.min((useOpticalLiquid ? 50f : 31f) * density, bezel * 1.95f);
            float chromatic = (useOpticalLiquid ? 4.4f : 2.4f) * density;
            int seed = dynamicSeedRgb;
            if (seed != lastRimSeed) {
                int rimTint = tonalRimTint(seed);
                cachedRimR = ((rimTint >> 16) & 0xFF) / 255f;
                cachedRimG = ((rimTint >> 8) & 0xFF) / 255f;
                cachedRimB = (rimTint & 0xFF) / 255f;
                lastRimSeed = seed;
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
            liquidShader.setFloatUniform("uRadius", rad);
            liquidShader.setFloatUniform("uBezel", bezel);
            liquidShader.setFloatUniform("uRefract", refract);
            liquidShader.setFloatUniform("uChromatic", chromatic);
            boolean crystalSurface = glassStyle == STYLE_LIQUID_CLEAR;
            boolean backdropIsBlurred = isNestedBackdrop(bg)
                    ? nestedMenuBlurEnabled
                    : (!overSharpBackdrop && homeBackdropBlurEnabled && !bg.externalApp);
            float effectiveBlurAmt = drewInteriorBlur
                    ? Math.max(0f, Math.min(1f, interiorBlurRatio))
                    : (backdropIsBlurred ? 1.0f : 0.0f);
            float effectiveInteriorDim = drewInteriorBlur
                    ? interiorDimForStyle(glassStyle, glassOpacity)
                    : (backdropIsBlurred ? backdropVeilDimForStyle(glassStyle) : (isLightGlass() ? 0.0f : 1.0f));
            float edgeClarity = interiorBlurOnly ? 0.0f
                    : (useOpticalLiquid ? (crystalSurface ? 0.92f : 0.90f) : 0.16f);
            liquidShader.setFloatUniform("uEdgeClarity", edgeClarity);
            liquidShader.setFloatUniform("uInteriorFill", interiorBlurOnly ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uLiquidMode", useOpticalLiquid ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uCrystalSurface", crystalSurface ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uSurfaceLight", isLightGlass() ? 1.0f : 0.0f);
            liquidShader.setFloatUniform("uInteriorDim", effectiveInteriorDim);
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
            liquidShader.setFloatUniform("uFrostedInterior", effectiveBlurAmt);
            liquidShader.setFloatUniform("uWobble", 0.0f);
            liquidShader.setFloatUniform("uPhase", 0.0f);

            liquidPaint.setShader(null);
            liquidPaint.setShader(liquidShader);
            liquidPaint.setAlpha(alpha);
            if (interiorBlurOnly) {
                canvas.drawRect(r, liquidPaint);
            } else {
                drawBezelRing(canvas, r.left, r.top, r.right, r.bottom, rad, bezel, liquidPaint);
            }
            return true;
        }

        @Nullable
        private android.graphics.ColorFilter blurFilterForStyle(int style, int opacity) {
            if (style == lastBlurFilterStyle && opacity == lastBlurFilterOpacity) return cachedBlurFilter;
            lastBlurFilterStyle = style;
            lastBlurFilterOpacity = opacity;
            cachedBlurFilter = createBackdropFilter(style, opacity);
            return cachedBlurFilter;
        }

        private void drawPanelContent(Canvas canvas, RectF r, float rad, @Nullable RefractionBackdrop bg,
                                      float originX, float originY, float scaleX, float scaleY,
                                      boolean richInteriorFill, boolean needInteriorBlur, int alpha) {
            boolean drewInteriorBlur = false;
            float interiorBlurRatio = 0f;
            boolean frostedFill = glassFrostedFillEnabled;
            if (frostedFill && needInteriorBlur && bg != null && !bg.blur.isRecycled()) {
                // Dedicated per-panel BitmapShader avoids mutating the shared bg.blurShader (0 JNI churn).
                if (localBlurBmp != bg.blur || localBlurShader == null) {
                    localBlurBmp = bg.blur;
                    localBlurShader = new BitmapShader(bg.blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        localBlurShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    }
                    basicBlurPaint.setShader(localBlurShader);
                }
                float sx = bg.screenW / (float) Math.max(1, bg.blur.getWidth());
                float sy = bg.screenH / (float) Math.max(1, bg.blur.getHeight());
                float invSx = 1f / Math.max(0.05f, scaleX);
                float invSy = 1f / Math.max(0.05f, scaleY);
                basicBlurMatrix.reset();
                basicBlurMatrix.setScale(sx, sy);
                bg.applyMotionPost(basicBlurMatrix, bg.screenW, bg.screenH);
                basicBlurMatrix.postTranslate(-originX, -originY);
                basicBlurMatrix.postScale(invSx, invSy);
                localBlurShader.setLocalMatrix(basicBlurMatrix);
                basicBlurPaint.setColorFilter(homeLiquidOpticsEnabled ? blurFilterForStyle(glassStyle, glassOpacity) : null);
                // Always replace sharp underlying pixels at 100% opacity so raw Home/Settings text never
                // collides with menu content or breaks continuity with the Liquid Glass rim.
                basicBlurPaint.setAlpha(Math.max(0, Math.min(255, alpha)));
                canvas.drawRoundRect(r, rad, rad, basicBlurPaint);
                // Zero-AGSL crystal clarity pass (~0.7 ms hardware blit) for Liquid Clear & Clear styles:
                // blends subtle sharp detail from the exact same backdrop as the Liquid Glass rim!
                boolean nestedOrExternal = isNestedBackdrop(bg) || bg.externalApp;
                int sharpCrystalAlpha = homeLiquidOpticsEnabled
                        ? panelInteriorSharpAlpha(glassStyle, glassOpacity, nestedOrExternal) : 0;
                if (sharpCrystalAlpha > 0 && !bg.sharp.isRecycled()) {
                    if (localSharpBmp != bg.sharp || localSharpShader == null) {
                        localSharpBmp = bg.sharp;
                        localSharpShader = new BitmapShader(bg.sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            localSharpShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                        crystalSharpPaint.setShader(localSharpShader);
                    }
                    float ssx = bg.screenW / (float) Math.max(1, bg.sharp.getWidth());
                    float ssy = bg.screenH / (float) Math.max(1, bg.sharp.getHeight());
                    crystalSharpMatrix.reset();
                    crystalSharpMatrix.setScale(ssx, ssy);
                    bg.applyMotionPost(crystalSharpMatrix, bg.screenW, bg.screenH);
                    crystalSharpMatrix.postTranslate(-originX, -originY);
                    crystalSharpMatrix.postScale(invSx, invSy);
                    localSharpShader.setLocalMatrix(crystalSharpMatrix);
                    crystalSharpPaint.setColorFilter(blurFilterForStyle(glassStyle, glassOpacity));
                    crystalSharpPaint.setAlpha(Math.max(0, Math.min(255, Math.round(sharpCrystalAlpha * (alpha / 255f)))));
                    canvas.drawRoundRect(r, rad, rad, crystalSharpPaint);
                    interiorBlurRatio = 1.0f - (sharpCrystalAlpha / 255f);
                } else {
                    interiorBlurRatio = 1.0f;
                }
                drewInteriorBlur = true;
            }

            // Layer 1: Single-pass Material 3 Expressive translucent glass body (with baked top specular caustic).
            // Unified with Dock & Top Pills: respects glassFrostedFillEnabled & global glassOpacity (0..100%).
            int fillMode = (smoked || (!homeLiquidOpticsEnabled && !drewInteriorBlur)
                    || (needInteriorBlur && !drewInteriorBlur))
                    ? 2 : (richInteriorFill ? 1 : 0);
            ensureShaders(r, fillMode);
            fillPaint.setAlpha(alpha);
            canvas.drawRoundRect(r, rad, rad, fillPaint);

            // Layer 2: Real-time Liquid Glass rim refraction + chromatic dispersion + Fresnel specular!
            boolean drewLiquid = drawLiquidGlassPass(
                    canvas, r, rad, bg, originX, originY, scaleX, scaleY, false, drewInteriorBlur, interiorBlurRatio, alpha);
            if (!drewLiquid) {
                float halfOuter = outerShadowBorder.getStrokeWidth() * 0.5f;
                insetRect.set(r.left + halfOuter, r.top + halfOuter, r.right - halfOuter, r.bottom - halfOuter);
                canvas.drawRoundRect(insetRect, Math.max(0f, rad - halfOuter), Math.max(0f, rad - halfOuter), outerShadowBorder);

                float halfRim = rimPaint.getStrokeWidth() * 0.5f + halfOuter;
                insetRect.set(r.left + halfRim, r.top + halfRim, r.right - halfRim, r.bottom - halfRim);
                rimPaint.setAlpha(alpha);
                canvas.drawRoundRect(insetRect, Math.max(0f, rad - halfRim), Math.max(0f, rad - halfRim), rimPaint);
            }

            // Compact floating popups over live Ken Burns motion (e.g. Media Mini-Player) sample raw
            // homeWallpaperRefraction; wash the focused app's spatial ambient glow & heroArt across the
            // full panel + bezel (identical to FrostedPillDrawable) with zero rim-to-interior seam!
            if (bg != null && bg == homeWallpaperRefraction) {
                float invSx = 1f / Math.max(0.05f, scaleX);
                float invSy = 1f / Math.max(0.05f, scaleY);
                float lightScale = isLightGlass() ? 0.55f : 0.90f;
                Bitmap heroBmp = homeHeroArtBmp;
                float heroA = homeHeroArtAlpha;
                if (heroBmp != null && !heroBmp.isRecycled() && heroA > 0.005f) {
                    if (localHeroBmp != heroBmp || localHeroShader == null) {
                        localHeroBmp = heroBmp;
                        localHeroShader = new BitmapShader(heroBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            localHeroShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                        heroOverlayPaint.setShader(localHeroShader);
                    }
                    heroOverlayMatrix.reset();
                    heroOverlayMatrix.setScale(bg.screenW / (float) Math.max(1, heroBmp.getWidth()),
                            bg.screenH / (float) Math.max(1, heroBmp.getHeight()));
                    heroOverlayMatrix.postTranslate(-originX, -originY);
                    heroOverlayMatrix.postScale(invSx, invSy);
                    localHeroShader.setLocalMatrix(heroOverlayMatrix);
                    int ha = Math.max(0, Math.min(255, Math.round(heroA * 0.78f * alpha)));
                    if (ha > 0) {
                        heroOverlayPaint.setAlpha(ha);
                        canvas.drawRoundRect(r, rad, rad, heroOverlayPaint);
                    }
                }
                Bitmap ambBmp = homeAmbientBmp;
                float ambA = homeAmbientAlpha;
                if (ambBmp != null && !ambBmp.isRecycled() && ambA > 0.005f) {
                    if (localAmbientBmp != ambBmp || localAmbientShader == null) {
                        localAmbientBmp = ambBmp;
                        localAmbientShader = new BitmapShader(ambBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            localAmbientShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                        ambientOverlayPaint.setShader(localAmbientShader);
                    }
                    int rgb = homeAmbientColor;
                    if (rgb != localAmbientFilterRgb || localAmbientFilter == null) {
                        localAmbientFilterRgb = rgb;
                        localAmbientFilter = new android.graphics.PorterDuffColorFilter(0xFF000000 | rgb, android.graphics.PorterDuff.Mode.SRC_IN);
                        ambientOverlayPaint.setColorFilter(localAmbientFilter);
                    }
                    ambientOverlayMatrix.reset();
                    ambientOverlayMatrix.setScale(bg.screenW / (float) Math.max(1, ambBmp.getWidth()),
                            bg.screenH / (float) Math.max(1, ambBmp.getHeight()));
                    ambientOverlayMatrix.postTranslate(-originX, -originY);
                    ambientOverlayMatrix.postScale(invSx, invSy);
                    localAmbientShader.setLocalMatrix(ambientOverlayMatrix);
                    int aa = Math.max(0, Math.min(255, Math.round(ambA * lightScale * alpha)));
                    if (aa > 0) {
                        ambientOverlayPaint.setAlpha(aa);
                        canvas.drawRoundRect(r, rad, rad, ambientOverlayPaint);
                    }
                }
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (suppressDraw) return;
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int w = b.width();
            int h = b.height();
            rect.set(b);
            float rad = effectiveRadiusPx(Math.min(cornerRadiusPx, Math.min(w, h) * 0.5f));

            View host = hostRef != null ? hostRef.get() : null;
            RefractionBackdrop bg = resolveBackdrop(host);
            float originX = 0f, originY = 0f, scaleX = 1f, scaleY = 1f;
            if (host != null && bg != null) {
                resolveScreenTransform(host, bg, transformTmp);
                originX = transformTmp[0];
                originY = transformTmp[1];
                scaleX = transformTmp[2];
                scaleY = transformTmp[3];
            }

            // Unify frosted glass rendering across BOTH Home backdrop blur ON and OFF (as well as nested
            // dialogs and external apps): when glassFrostedFillEnabled is ON, always paint the GPU-cached
            // per-panel backdrop (bg.blur + optional crystal sharp pass) from the exact same backdrop & filter
            // as the AGSL Liquid Glass rim so bezel and interior fuse with 0/255 seam across all 6 glass styles.
            boolean frostedFill = glassFrostedFillEnabled;
            boolean isNestedOverSharp = bg != null && isNestedBackdrop(bg) && !nestedMenuBlurEnabled;
            boolean sharpBackdropPanel = !overSharpBackdrop && !homeBackdropBlurEnabled
                    && (MainActivity.isHomeVisible() || (bg != null && bg.externalApp));
            boolean needInteriorBlur = frostedFill;
            boolean richInteriorFill = frostedFill
                    ? (sharpBackdropPanel || isNestedOverSharp)
                    : (overSharpBackdrop || sharpBackdropPanel || isNestedOverSharp);

            // Hardware RenderNode compositing cache (API 29+): rasterizes glass passes ONCE into GPU VRAM per
            // backdrop/motion tick so 60 FPS D-pad scrolling & wobbly focus ring glides blit in ~0.5 ms between ticks.
            boolean bypassCacheFor60Hz = animatingLive && liveMinIntervalMs <= 16L;
            boolean canCache = !bypassCacheFor60Hz
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    && host != null && canvas.isHardwareAccelerated()
                    && fillPaint.getColorFilter() == null
                    && w > 0 && h > 0 && w <= 4096 && h <= 4096;
            if (canCache) {
                int seed = dynamicSeedRgb;
                int style = glassStyle;
                int op = glassOpacity;
                int bgVer = bg != null ? bg.version : -1;
                long bgKey = bg != null ? bg.shaderStateKey() : -1L;
                boolean optical = homeLiquidOpticsEnabled;
                boolean hasBlurSource = bg != null && !bg.blur.isRecycled();
                int expectedFillMode = (smoked
                        || (!homeLiquidOpticsEnabled && !(needInteriorBlur && hasBlurSource))
                        || (needInteriorBlur && !hasBlurSource))
                        ? 2 : (richInteriorFill ? 1 : 0);
                int ambGen = (bg == homeWallpaperRefraction) ? homeAmbientGen : -1;
                boolean structuralDirty = panelCacheNode == null || !panelCacheNode.hasDisplayList()
                        || w != cacheW || h != cacheH || seed != cacheSeed || style != cacheStyle
                        || op != cacheOpacity || frostedFill != cacheFrostedFill || bgKey != cacheBgKey
                        || expectedFillMode != cacheFillMode || needInteriorBlur != cacheNeedInterior
                        || optical != cacheOptical || smoked != cacheSmoked || ambGen != cacheAmbientGen
                        || Math.abs(rad - cacheRad) > 0.25f;
                float posEps = animatingLive ? 1.25f : 0.25f;
                float scaleEps = animatingLive ? 0.004f : 0.002f;
                boolean transformDirty = Math.abs(originX - cacheOriginX) > posEps
                        || Math.abs(originY - cacheOriginY) > posEps
                        || Math.abs(scaleX - cacheScaleX) > scaleEps
                        || Math.abs(scaleY - cacheScaleY) > scaleEps;
                long nowMs = animatingLive ? SystemClock.uptimeMillis() : 0L;
                boolean dirty = structuralDirty
                        || (transformDirty && (!animatingLive || (nowMs - lastLiveRecordMs) >= liveMinIntervalMs));
                boolean isLiveUi = bg != null
                        && (bg == homeLiveRefraction || isNestedBackdrop(bg) || bg == homeAerialRefraction);
                if (dirty) {
                    boolean canCrossfade = panelCacheNode != null && panelCacheNode.hasDisplayList()
                            && w == cacheW && h == cacheH && cacheBgVer >= 0 && bgVer != cacheBgVer
                            && ((!cacheWasLiveUi && isLiveUi) || bg == homeLiveRefraction);
                    if (canCrossfade) {
                        RenderNode prev = panelCacheNode;
                        panelCacheNode = fadeFromNode;
                        fadeFromNode = prev;
                        backdropFadeStartMs = SystemClock.uptimeMillis();
                    } else if (w != cacheW || h != cacheH) {
                        releaseFadeFromNode();
                    }
                    if (panelCacheNode == null) {
                        panelCacheNode = new RenderNode("liquid-panel-cache");
                        panelCacheNode.setUseCompositingLayer(true, null);
                    }
                    panelCacheNode.setPosition(0, 0, w, h);
                    panelCacheNode.setAlpha(Math.max(0, Math.min(255, liquidAlpha)) / 255f);
                    localRect.set(0f, 0f, w, h);
                    RecordingCanvas rc = panelCacheNode.beginRecording(w, h);
                    drawPanelContent(rc, localRect, rad, bg, originX, originY, scaleX, scaleY,
                            richInteriorFill, needInteriorBlur, 255);
                    panelCacheNode.endRecording();
                    fillPaint.setAlpha(liquidAlpha);
                    rimPaint.setAlpha(liquidAlpha);
                    cacheW = w;
                    cacheH = h;
                    cacheSeed = seed;
                    cacheStyle = style;
                    cacheOpacity = op;
                    cacheAmbientGen = ambGen;
                    cacheFrostedFill = frostedFill;
                    cacheBgVer = bgVer;
                    cacheBgKey = bgKey;
                    cacheFillMode = expectedFillMode;
                    cacheNeedInterior = needInteriorBlur;
                    cacheOptical = optical;
                    cacheSmoked = smoked;
                    cacheRad = rad;
                    cacheOriginX = originX;
                    cacheOriginY = originY;
                    cacheScaleX = scaleX;
                    cacheScaleY = scaleY;
                    cacheWasLiveUi = isLiveUi;
                    if (animatingLive) lastLiveRecordMs = nowMs;
                }
                float baseAlpha = Math.max(0, Math.min(255, liquidAlpha)) / 255f;
                boolean crossfading = backdropFadeStartMs > 0L && fadeFromNode != null && fadeFromNode.hasDisplayList();
                if (crossfading) {
                    long elapsed = SystemClock.uptimeMillis() - backdropFadeStartMs;
                    if (elapsed < 180L) {
                        float t = Math.max(0f, elapsed / 180f);
                        float ease = 1f - (1f - t) * (1f - t);
                        fadeFromNode.setAlpha(baseAlpha * (1f - ease));
                        panelCacheNode.setAlpha(baseAlpha * ease);
                        host.postInvalidateOnAnimation();
                    } else {
                        releaseFadeFromNode();
                        crossfading = false;
                        panelCacheNode.setAlpha(baseAlpha);
                    }
                } else {
                    panelCacheNode.setAlpha(baseAlpha);
                }
                if (b.left != 0 || b.top != 0) {
                    int save = canvas.save();
                    canvas.translate(b.left, b.top);
                    if (crossfading) canvas.drawRenderNode(fadeFromNode);
                    canvas.drawRenderNode(panelCacheNode);
                    canvas.restoreToCount(save);
                } else {
                    if (crossfading) canvas.drawRenderNode(fadeFromNode);
                    canvas.drawRenderNode(panelCacheNode);
                }
                return;
            }

            drawPanelContent(canvas, rect, rad, bg, originX, originY, scaleX, scaleY,
                    richInteriorFill, needInteriorBlur, liquidAlpha);
        }

        @Override
        public void setAlpha(int alpha) {
            liquidAlpha = alpha;
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && panelCacheNode != null) {
                panelCacheNode.setAlpha(Math.max(0, Math.min(255, alpha)) / 255f);
            }
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            cacheW = -1;
            invalidateSelf();
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ---- Pure JVM-safe RGB/HSV & coordinate utilities (zero android.graphics.Color calls) ------

    /**
     * Computes exact screen-space origin without double-counting {@code winOffX/Y}: subtracting
     * {@code rootTransX/Y} cancels Android's {@code ViewRootImpl.transformMatrixToGlobal} window offset
     * on API 29-34 while staying exact when {@code rootTrans == 0} (pre-layout Frame 0 gravity fallback).
     */
    static void computeScreenOrigin(float hostTransX, float hostTransY,
                                    float rootTransX, float rootTransY,
                                    int winOffX, int winOffY, float[] outXY) {
        outXY[0] = (hostTransX - rootTransX) + winOffX;
        outXY[1] = (hostTransY - rootTransY) + winOffY;
    }

    static int mixRgb(int a, int b, float t) {
        float k = clampFloat(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = clampByte(ar + (br - ar) * k);
        int g = clampByte(ag + (bg - ag) * k);
        int bl = clampByte(ab + (bb - ab) * k);
        return (r << 16) | (g << 8) | bl;
    }

    static void rgbToHsv(int r, int g, int b, float[] out) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;
        float h;
        if (delta <= 1e-5f) {
            h = 0f;
        } else if (max == rf) {
            h = 60f * (((gf - bf) / delta) % 6f);
        } else if (max == gf) {
            h = 60f * (((bf - rf) / delta) + 2f);
        } else {
            h = 60f * (((rf - gf) / delta) + 4f);
        }
        if (h < 0f) h += 360f;
        float s = max <= 1e-5f ? 0f : delta / max;
        out[0] = h;
        out[1] = s;
        out[2] = max;
    }

    static int hsvToRgb(float h, float s, float v) {
        float hh = ((h % 360f) + 360f) % 360f;
        float c = v * s;
        float x = c * (1f - Math.abs(((hh / 60f) % 2f) - 1f));
        float m = v - c;
        float rf, gf, bf;
        if (hh < 60f) {
            rf = c; gf = x; bf = 0f;
        } else if (hh < 120f) {
            rf = x; gf = c; bf = 0f;
        } else if (hh < 180f) {
            rf = 0f; gf = c; bf = x;
        } else if (hh < 240f) {
            rf = 0f; gf = x; bf = c;
        } else if (hh < 300f) {
            rf = x; gf = 0f; bf = c;
        } else {
            rf = c; gf = 0f; bf = x;
        }
        int r = clampByte((rf + m) * 255f);
        int g = clampByte((gf + m) * 255f);
        int b = clampByte((bf + m) * 255f);
        return (r << 16) | (g << 8) | b;
    }

    private static float clampFloat(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static int clampByte(float v) {
        int i = Math.round(v);
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }
}
