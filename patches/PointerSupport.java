package com.gathin.tvhome;

import android.os.Build;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Complete USB / Bluetooth mouse &amp; Air-Mouse support across Matcher:
 * <ul>
 *   <li>Hover-to-focus that stays active even after Android enters touch mode
 *       ({@code setFocusableInTouchMode(true)} on interactive TV views).</li>
 *   <li>Single-click launch without the double-tap focus trap (focus primed on pointer
 *       {@link MotionEvent#ACTION_DOWN} so {@code ACTION_UP} always fires {@code performClick}).</li>
 *   <li>Right-click ({@link MotionEvent#BUTTON_SECONDARY}) opens the Hold-OK context menu on any
 *       long-clickable tile/row, and falls through to Android's native Back navigation everywhere else.</li>
 *   <li>Smooth scroll-wheel scrolling for vertical/horizontal {@link ScrollView},
 *       {@link HorizontalScrollView}, and {@link RecyclerView} containers.</li>
 *   <li>Direct click, drag-scrub, and scroll-wheel adjustment for custom step sliders.</li>
 * </ul>
 */
final class PointerSupport {

    private static final float SCROLL_STEP_DP = 76f;
    private static final int TAG_POINTER_INSTALLED = 0x7F0A5010;
    private static final int TAG_CUSTOM_TOUCH = 0x7F0A5011;
    private static final int TAG_POINTER_INTERACTIVE = 0x7F0A5012;
    private static final int TAG_POINTER_SCROLL = 0x7F0A5013;

    private static final RecyclerView.OnChildAttachStateChangeListener SHARED_RV_LISTENER =
            new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View view) {
                    install(view);
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View view) { }
            };

    private static final ViewGroup.OnHierarchyChangeListener SHARED_HIERARCHY_LISTENER =
            new ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(View parent, View child) {
                    install(child);
                }

                @Override
                public void onChildViewRemoved(View parent, View child) { }
            };

    private static final View.OnTouchListener SHARED_TOUCH_FOCUS = (v, event) -> {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                && (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0
                && v.isFocusable() && v.isEnabled() && !v.isFocused()) {
            if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
            v.requestFocus();
        }
        return false;
    };

    private static final View.OnHoverListener SHARED_HOVER_FOCUS = (v, event) -> {
        int action = event.getActionMasked();
        if ((action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE)
                && (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0
                && v.isFocusable() && v.isEnabled() && !v.isFocused()) {
            if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
            v.requestFocus();
        }
        return false;
    };

    private static final View.OnContextClickListener SHARED_CONTEXT_CLICK = v -> {
        if (!v.isEnabled() || !v.isLongClickable()) return false;
        if (v.isFocusable() && !v.isFocused()) {
            if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
            v.requestFocus();
        }
        return v.performLongClick();
    };

    private static final View.OnGenericMotionListener SHARED_WHEEL_SCROLL = (v, event) -> {
        if (event.getAction() != MotionEvent.ACTION_SCROLL
                || (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) == 0) {
            return false;
        }
        float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
        float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
        if (vScroll == 0f && hScroll == 0f) return false;
        float density = v.getResources().getDisplayMetrics().density;
        int step = Math.round(SCROLL_STEP_DP * density);
        if (v instanceof ScrollView) {
            ((ScrollView) v).smoothScrollBy(0, Math.round(-vScroll * step));
            return true;
        }
        if (v instanceof HorizontalScrollView) {
            float delta = hScroll != 0f ? hScroll : -vScroll;
            ((HorizontalScrollView) v).smoothScrollBy(Math.round(delta * step), 0);
            return true;
        }
        if (v instanceof RecyclerView) {
            RecyclerView rv = (RecyclerView) v;
            RecyclerView.LayoutManager lm = rv.getLayoutManager();
            if (lm != null && lm.canScrollHorizontally() && !lm.canScrollVertically()) {
                float delta = hScroll != 0f ? hScroll : -vScroll;
                int px = Math.round(delta * step);
                if (px != 0 && rv.canScrollHorizontally(px > 0 ? 1 : -1)) {
                    rv.smoothScrollBy(px, 0);
                    return true;
                }
                return hScroll != 0f;
            } else {
                rv.smoothScrollBy(0, Math.round(-vScroll * step));
            }
            return true;
        }
        return false;
    };

    private PointerSupport() { }

    /** Recursively enables full mouse support on {@code root} and all current &amp; future descendants. */
    static void install(@Nullable View root) {
        if (root == null) return;
        attachView(root);
        if (root instanceof RecyclerView) {
            RecyclerView rv = (RecyclerView) root;
            if (!Boolean.TRUE.equals(rv.getTag(TAG_POINTER_INSTALLED))) {
                rv.setTag(TAG_POINTER_INSTALLED, Boolean.TRUE);
                rv.addOnChildAttachStateChangeListener(SHARED_RV_LISTENER);
            }
            for (int i = 0; i < rv.getChildCount(); i++) {
                install(rv.getChildAt(i));
            }
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                install(vg.getChildAt(i));
            }
            if (!Boolean.TRUE.equals(vg.getTag(TAG_POINTER_INSTALLED))) {
                vg.setTag(TAG_POINTER_INSTALLED, Boolean.TRUE);
                vg.setOnHierarchyChangeListener(SHARED_HIERARCHY_LISTENER);
            }
        }
    }

    /**
     * Enables touch-mode hover-to-focus, single-click activation, and right-click context menu on a single view.
     * Safe to call repeatedly (e.g. when a recycled tile switches from an empty dock slot to a real app).
     */
    static void attachInteractive(@Nullable View view) {
        if (view == null || view instanceof EditText) return;
        if (view.isFocusable() && !view.isFocusableInTouchMode()) {
            view.setFocusableInTouchMode(true);
        }
        if (Boolean.TRUE.equals(view.getTag(TAG_POINTER_INTERACTIVE))) return;
        view.setTag(TAG_POINTER_INTERACTIVE, Boolean.TRUE);
        attachHoverFocus(view);
        if (!Boolean.TRUE.equals(view.getTag(TAG_CUSTOM_TOUCH))) {
            view.setOnTouchListener(SHARED_TOUCH_FOCUS);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            view.setOnContextClickListener(SHARED_CONTEXT_CLICK);
        }
    }

    static void attachHoverFocus(@Nullable View view) {
        if (view == null || view instanceof EditText) return;
        view.setOnHoverListener(SHARED_HOVER_FOCUS);
    }

    private static void attachView(View view) {
        if (view.isFocusable() || view.isClickable() || view.isLongClickable()) {
            attachInteractive(view);
        }
        if (view instanceof ScrollView || view instanceof HorizontalScrollView || view instanceof RecyclerView) {
            attachWheelScroll(view);
        }
    }

    static void attachWheelScroll(@Nullable View scrollable) {
        if (scrollable == null || Boolean.TRUE.equals(scrollable.getTag(TAG_POINTER_SCROLL))) return;
        scrollable.setTag(TAG_POINTER_SCROLL, Boolean.TRUE);
        scrollable.setOnGenericMotionListener(SHARED_WHEEL_SCROLL);
    }

    /** Maps a normalized horizontal touch fraction {@code [0..1]} to a discrete step index {@code [0..stepCount-1]}. */
    static int stepIndexForFraction(float fraction, int stepCount) {
        if (stepCount <= 1) return 0;
        float clamped = Math.max(0f, Math.min(1f, fraction));
        return Math.max(0, Math.min(stepCount - 1, Math.round(clamped * (stepCount - 1))));
    }

    /**
     * Adds scroll-wheel stepping and direct pointer click/scrubbing along {@code track} to a stepped slider row.
     */
    static void attachStepSlider(@Nullable View sliderRow, @Nullable View track, int stepCount,
                                 @NonNull IntSupplier getIndex, @NonNull IntConsumer setIndex) {
        if (sliderRow == null || stepCount <= 1) return;
        sliderRow.setOnGenericMotionListener((v, event) -> {
            if (event.getAction() != MotionEvent.ACTION_SCROLL
                    || (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) == 0) {
                return false;
            }
            float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            float delta = hScroll != 0f ? hScroll : vScroll;
            if (Math.abs(delta) < 0.05f) return false;
            int cur = getIndex.getAsInt();
            int next = Math.max(0, Math.min(stepCount - 1, cur + (delta > 0f ? 1 : -1)));
            if (next != cur) setIndex.accept(next);
            return true;
        });
        if (track != null) {
            track.setTag(TAG_CUSTOM_TOUCH, Boolean.TRUE);
            track.setOnTouchListener((tv, ev) -> {
                if ((ev.getSource() & InputDevice.SOURCE_CLASS_POINTER) == 0) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_UP) {
                    if (sliderRow.isFocusable() && !sliderRow.isFocused()) {
                        if (!sliderRow.isFocusableInTouchMode()) sliderRow.setFocusableInTouchMode(true);
                        sliderRow.requestFocus();
                    }
                    int w = tv.getWidth();
                    if (w > 0) {
                        float frac = ev.getX() / (float) w;
                        if (tv.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) frac = 1f - frac;
                        int next = stepIndexForFraction(frac, stepCount);
                        if (next != getIndex.getAsInt()) setIndex.accept(next);
                    }
                    return true;
                }
                return false;
            });
        }
    }
}
