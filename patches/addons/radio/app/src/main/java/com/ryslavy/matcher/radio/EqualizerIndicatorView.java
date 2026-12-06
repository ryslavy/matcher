package com.ryslavy.matcher.radio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * Lightweight 3-bar animated live-playback indicator (zero RECORD_AUDIO permission, 0% CPU when idle).
 * Automatically adapts to Frost White light glass, Sharp Corners mode, and reduced-motion preference.
 */
final class EqualizerIndicatorView extends View {

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final float density;
    private boolean playing;
    private int accentRgb = 0xFB7185;
    private long startMs;

    private final Runnable frameTick = () -> {
        if (playing && isAttachedToWindow()) {
            invalidate();
        }
    };

    EqualizerIndicatorView(Context context) {
        super(context);
        this.density = context.getResources().getDisplayMetrics().density;
        barPaint.setStyle(Paint.Style.FILL);
    }

    void setAccentRgb(int rgb) {
        this.accentRgb = rgb & 0x00FFFFFF;
        invalidate();
    }

    void setPlaying(boolean active) {
        if (this.playing == active) return;
        this.playing = active;
        removeCallbacks(frameTick);
        if (active) {
            startMs = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frameTick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int color = GlassKit.isLightGlass()
                ? GlassKit.adaptiveAccentTextColor(0xFF000000 | accentRgb)
                : (0xFF000000 | accentRgb);
        barPaint.setColor(color);

        float gap = Math.max(2f, 2.5f * density);
        float barW = Math.max(2f, (w - gap * 2f) / 3f);
        float rad = GlassKit.effectiveRadiusPx(barW * 0.5f);
        boolean animate = playing && GlassKit.isAnimationsEnabled();

        float t = animate ? ((SystemClock.uptimeMillis() - startMs) / 1000f) : 0f;
        float[] heights = new float[3];
        if (animate) {
            heights[0] = 0.28f + 0.68f * (0.5f + 0.5f * (float) Math.sin(t * 7.2f + 0.2f));
            heights[1] = 0.34f + 0.64f * (0.5f + 0.5f * (float) Math.sin(t * 9.1f + 2.1f));
            heights[2] = 0.26f + 0.70f * (0.5f + 0.5f * (float) Math.sin(t * 6.4f + 4.0f));
        } else if (playing) {
            heights[0] = 0.58f;
            heights[1] = 0.92f;
            heights[2] = 0.44f;
        } else {
            heights[0] = 0.24f;
            heights[1] = 0.24f;
            heights[2] = 0.24f;
        }

        for (int i = 0; i < 3; i++) {
            float bh = Math.max(barW, h * heights[i]);
            float left = i * (barW + gap);
            barRect.set(left, h - bh, left + barW, h);
            if (rad > 0.5f) {
                canvas.drawRoundRect(barRect, rad, rad, barPaint);
            } else {
                canvas.drawRect(barRect, barPaint);
            }
        }

        if (animate && isAttachedToWindow()) {
            postDelayed(frameTick, 33L); // silky ~30 Hz minimal pulse
        }
    }
}
