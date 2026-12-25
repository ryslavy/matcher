package com.gathin.tvhome;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.Nullable;

/**
 * Shared remote, media-key, and mouse input controller used by both {@link ClockActivity}
 * (manual screensaver) and {@link ClockDream} (automatic Android TV DreamService screensaver)
 * so both screensavers behave identically:
 * <ul>
 *   <li>Volume keys pass through to Android audio without waking.</li>
 *   <li>When media is active: Left/Right/Media Prev/Next skip tracks, Down/PlayPause toggles
 *       playback, Up opens the active media app.</li>
 *   <li>When Aerial video is active: Left/Right (without media) or Channel/Info skips clips,
 *       Menu/Bookmark/Star or 500 ms Hold-OK pins/unpins the clip as a favorite.</li>
 *   <li>Mouse/Air-Mouse: clicking the Now Playing card controls prev/play-pause/next (or
 *       right-click opens the player); wheel skips track/Aerial; clicking elsewhere wakes.
 *       Microscopic hover jitter never wakes the screensaver accidentally.</li>
 * </ul>
 */
final class ClockInputController {

    interface Host {
        Context getContext();
        @Nullable ClockScene getScene();
        boolean isExiting();
        void dismissAnimated();
        void exitImmediatelyForAppLaunch();
    }

    static final long AERIAL_FAV_HOLD_MS = 500L;

    /** Logical outcome of a single key press, exposed for unit testing. */
    enum Action {
        PASS_THROUGH,
        CONSUME_ONLY,
        MEDIA_PREV,
        MEDIA_NEXT,
        MEDIA_PLAY_PAUSE,
        MEDIA_OPEN_APP,
        AERIAL_SKIP,
        AERIAL_TOGGLE_FAV,
        OPEN_FEATURED_OR_WAKE,
        WAKE
    }

    private final Host host;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    /** Guards against the finger-release UP of the remote hold key that opened the screensaver. */
    private boolean wakeKeyDownSeen;
    private boolean okFavHoldFired;
    private boolean pointerDownSeen;
    private boolean pointerDownSecondary;
    private boolean secondaryHandledInGeneric;

    private final Runnable okFavHoldTask;

    ClockInputController(Host host) {
        this.host = host;
        this.okFavHoldTask = () -> {
            ClockScene scene = this.host.getScene();
            if (!this.host.isExiting() && scene != null && scene.toggleCurrentAerialFavorite()) {
                okFavHoldFired = true;
                wakeKeyDownSeen = false;
            }
        };
    }

    void resetOnResume() {
        wakeKeyDownSeen = false;
        okFavHoldFired = false;
        pointerDownSeen = false;
        secondaryHandledInGeneric = false;
        mainHandler.removeCallbacks(okFavHoldTask);
    }

    void cancelPending() {
        mainHandler.removeCallbacks(okFavHoldTask);
    }

    static boolean isVolumeKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE;
    }

    static boolean isSystemPassThroughKey(int keyCode) {
        return isVolumeKey(keyCode)
                || keyCode == KeyEvent.KEYCODE_SLEEP
                || keyCode == KeyEvent.KEYCODE_POWER
                || keyCode == KeyEvent.KEYCODE_ASSIST
                || keyCode == KeyEvent.KEYCODE_SEARCH
                || keyCode == KeyEvent.KEYCODE_VOICE_ASSIST;
    }

    static boolean isMediaControlKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                || keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS;
    }

    static boolean isOkKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    /** Pure decision function for key-down routing (tested without Android instrumentation). */
    static Action classifyKeyDown(int keyCode, boolean hasActiveMedia, boolean aerialActive) {
        if (isSystemPassThroughKey(keyCode)) return Action.PASS_THROUGH;
        if (hasActiveMedia && isMediaControlKey(keyCode)) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return Action.MEDIA_OPEN_APP;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                return Action.MEDIA_PREV;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
                return Action.MEDIA_NEXT;
            }
            return Action.MEDIA_PLAY_PAUSE;
        }
        if (aerialActive && (keyCode == KeyEvent.KEYCODE_INFO
                || keyCode == KeyEvent.KEYCODE_CHANNEL_UP
                || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN
                || (!hasActiveMedia && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)))) {
            return Action.AERIAL_SKIP;
        }
        if (aerialActive && (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_BOOKMARK
                || keyCode == KeyEvent.KEYCODE_STAR)) {
            return Action.AERIAL_TOGGLE_FAV;
        }
        if (isOkKey(keyCode)) return Action.OPEN_FEATURED_OR_WAKE;
        return Action.WAKE;
    }

    boolean dispatchKeyEvent(KeyEvent event) {
        if (host.isExiting()) return true;
        int code = event.getKeyCode();
        ClockScene scene = host.getScene();
        boolean hasMedia = scene != null && scene.hasActiveMedia();
        boolean aerial = scene != null && scene.isAerialVideoActive();
        Action action = classifyKeyDown(code, hasMedia, aerial);

        if (action == Action.PASS_THROUGH) {
            return false;
        }
        if (action == Action.MEDIA_OPEN_APP || action == Action.MEDIA_PREV
                || action == Action.MEDIA_NEXT || action == Action.MEDIA_PLAY_PAUSE) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && scene != null) {
                if (action == Action.MEDIA_OPEN_APP) {
                    if (scene.openActiveMediaApp(host.getContext())) {
                        host.exitImmediatelyForAppLaunch();
                    }
                } else if (action == Action.MEDIA_PREV) {
                    scene.skipPrevious();
                } else if (action == Action.MEDIA_NEXT) {
                    scene.skipNext();
                } else {
                    scene.togglePlayPause();
                }
            }
            return true;
        }
        if (action == Action.AERIAL_SKIP) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && scene != null) {
                scene.skipAerial();
            }
            return true;
        }
        if (action == Action.AERIAL_TOGGLE_FAV) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && scene != null) {
                scene.toggleCurrentAerialFavorite();
            }
            return true;
        }
        if (action == Action.OPEN_FEATURED_OR_WAKE) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    wakeKeyDownSeen = true;
                    okFavHoldFired = false;
                    mainHandler.removeCallbacks(okFavHoldTask);
                    if (aerial) {
                        mainHandler.postDelayed(okFavHoldTask, AERIAL_FAV_HOLD_MS);
                    }
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                mainHandler.removeCallbacks(okFavHoldTask);
                if (okFavHoldFired) {
                    okFavHoldFired = false;
                    return true;
                }
                if (wakeKeyDownSeen) {
                    if (scene != null && scene.hasFeaturedPick() && scene.openFeaturedPick(host.getContext())) {
                        host.exitImmediatelyForAppLaunch();
                    } else {
                        host.dismissAnimated();
                    }
                }
                return true;
            }
            return true;
        }
        // Any other key (Back, Home, Escape, etc.) wakes cleanly once pressed inside the screensaver.
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            wakeKeyDownSeen = true;
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && wakeKeyDownSeen) {
            host.dismissAnimated();
        }
        return true;
    }

    /**
     * Handles mouse clicks & touch taps:
     * <ul>
     *   <li>Left-click on Now Playing card: left third = previous, center = play/pause, right third = next.</li>
     *   <li>Right-click on Now Playing card: opens the active media app.</li>
     *   <li>Click anywhere else: wakes the screensaver smoothly.</li>
     * </ul>
     */
    boolean dispatchTouchEvent(MotionEvent event) {
        if (host.isExiting()) return true;
        int masked = event.getActionMasked();
        if (masked == MotionEvent.ACTION_DOWN) {
            pointerDownSeen = true;
            pointerDownSecondary = (event.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0;
            secondaryHandledInGeneric = false;
            return true;
        }
        if (masked == MotionEvent.ACTION_UP && pointerDownSeen) {
            pointerDownSeen = false;
            boolean secondary = pointerDownSecondary || event.getActionButton() == MotionEvent.BUTTON_SECONDARY;
            pointerDownSecondary = false;
            if (secondary && secondaryHandledInGeneric) {
                secondaryHandledInGeneric = false;
                return true;
            }
            secondaryHandledInGeneric = false;
            ClockScene scene = host.getScene();
            if (scene != null && scene.hasActiveMedia()) {
                int zone = scene.hitMediaCardZone(event.getX(), event.getY());
                if (zone != Integer.MIN_VALUE) {
                    if (secondary) {
                        if (scene.openActiveMediaApp(host.getContext())) {
                            host.exitImmediatelyForAppLaunch();
                        }
                    } else if (zone < 0) {
                        scene.skipPrevious();
                    } else if (zone > 0) {
                        scene.skipNext();
                    } else {
                        scene.togglePlayPause();
                    }
                    return true;
                }
            }
            // Clicking outside the media card wakes the screensaver smoothly.
            host.dismissAnimated();
            return true;
        }
        if (masked == MotionEvent.ACTION_CANCEL) {
            pointerDownSeen = false;
        }
        return true;
    }

    /**
     * Handles pointer motion & scroll wheel without waking on accidental mouse hover jitter:
     * <ul>
     *   <li>Scroll wheel over active media skips next/previous track; over Aerial skips Aerial clip.</li>
     *   <li>Right-click (BUTTON_SECONDARY) on media card opens the active media app; elsewhere wakes.</li>
     *   <li>Passive hover movement does NOT dismiss the screensaver so an air-mouse on a table never wakes it.</li>
     * </ul>
     */
    boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (host.isExiting()) return true;
        int action = event.getActionMasked();
        boolean isPointer = (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0;
        if (action == MotionEvent.ACTION_SCROLL && isPointer) {
            float v = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            float h = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            float delta = h != 0f ? h : -v;
            if (Math.abs(delta) < 0.05f) return true;
            ClockScene scene = host.getScene();
            if (scene != null && scene.hasActiveMedia()) {
                if (delta > 0f) scene.skipNext();
                else scene.skipPrevious();
                return true;
            }
            if (scene != null && scene.isAerialVideoActive()) {
                scene.skipAerial();
                return true;
            }
            host.dismissAnimated();
            return true;
        }
        if (action == MotionEvent.ACTION_BUTTON_PRESS && isPointer
                && event.getActionButton() == MotionEvent.BUTTON_SECONDARY) {
            secondaryHandledInGeneric = true;
            ClockScene scene = host.getScene();
            if (scene != null && scene.hasActiveMedia()
                    && scene.hitMediaCardZone(event.getX(), event.getY()) != Integer.MIN_VALUE) {
                if (scene.openActiveMediaApp(host.getContext())) {
                    host.exitImmediatelyForAppLaunch();
                }
                return true;
            }
            host.dismissAnimated();
            return true;
        }
        // Ignore passive hover (ACTION_HOVER_ENTER / ACTION_HOVER_MOVE / ACTION_HOVER_EXIT) so resting
        // wireless mice / air-mice never wake the TV screensaver unexpectedly.
        return true;
    }
}
