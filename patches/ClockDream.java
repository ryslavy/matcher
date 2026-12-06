package com.gathin.tvhome;

import android.service.dreams.DreamService;
import android.view.View;
import android.view.ViewGroup;

/**
 * Android TV &amp; Google TV system screensaver ({@link DreamService}): runs Matcher's full
 * ambient {@link ClockScene} (4K Aerials, Immich photos, wallpapers, weather, live Now Playing
 * media card, and OLED drift) whenever the TV goes idle. Selectable natively under Android TV
 * Settings &gt; Device Preferences &gt; Screen saver, or enabled with 1 click on Google TV via
 * Matcher Settings / Local ADB.
 */
public class ClockDream extends DreamService {

    private ClockScene scene;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);   // any remote key wakes the TV cleanly back to where it was
        setFullscreen(true);
        setScreenBright(true);   // full brightness for Aerial videos & photos (OLED drift prevents burn-in)
        UiFont.install(getWindow().getLayoutInflater(), this);
        setContentView(R.layout.dream_clock);
        Config cfg = Config.load(this);
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
        ViewGroup content = findViewById(android.R.id.content);
        View root = content != null && content.getChildCount() > 0 ? content.getChildAt(0) : getWindow().getDecorView();
        scene = new ClockScene(root);
        scene.useHomeWallpaper(this, false, cfg);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (scene != null) scene.start();
    }

    @Override
    public void onDreamingStopped() {
        if (scene != null) scene.pauseForExit();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (scene != null) scene.releaseResources();
        super.onDetachedFromWindow();
    }
}
