package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Appends modular opt-in feature rows into {@link LauncherSettingsActivity}'s scroll container:
 * Liquid Glass optics & clock, UI click sounds, OLED screensaver drift, Discover / Watch Next /
 * Trakt / Nuvio, QR phone setup, Home Assistant, Immich photos, Crash Watchdog, GitHub Updates,
 * and safe 1-click loopback ADB stock launcher restore.
 */
final class LauncherFeatureSettings {

    static final int REQ_VIDEO_PERMISSION = 4912;
    static final int REQ_PHOTO_PERMISSION = 4913;
    private static final String[] REGIONS = {"CZ", "SK", "DE", "GB", "US"};

    static final class TabHosts {
        final LinearLayout appearanceDynamic;
        final LinearLayout wallpaperDynamic;
        final LinearLayout contentContainer;
        final LinearLayout controlsDynamic;
        final LinearLayout systemTopDynamic;
        final LinearLayout systemBottomDynamic;

        TabHosts(LinearLayout appearanceDynamic, LinearLayout wallpaperDynamic,
                 LinearLayout contentContainer, LinearLayout controlsDynamic,
                 LinearLayout systemTopDynamic, LinearLayout systemBottomDynamic) {
            this.appearanceDynamic = appearanceDynamic;
            this.wallpaperDynamic = wallpaperDynamic;
            this.contentContainer = contentContainer;
            this.controlsDynamic = controlsDynamic;
            this.systemTopDynamic = systemTopDynamic;
            this.systemBottomDynamic = systemBottomDynamic;
        }
    }

    private final Activity activity;
    private final TabHosts tabHosts;
    private LinearLayout activeTarget;
    private final float density;
    private boolean animations;
    private final boolean reducedMotion;
    private final Runnable onPreferenceChanged;
    @Nullable private final Consumer<Boolean> onBlurParent;
    @Nullable private final Runnable onBadgeChanged;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Runnable> refreshers = new ArrayList<>();
    private final List<View> actionRows = new ArrayList<>();
    @Nullable private Dialog activeDialog;
    @Nullable private Dialog stackedDialog;
    @Nullable private ViewGroup stackedParentBox;
    private boolean repairInFlight;
    private boolean reopenLocalVideoAfterPerm;
    private boolean reopenLocalPhotoAfterPerm;

    LauncherFeatureSettings(Activity activity, LinearLayout container, float density,
                            boolean animations, boolean reducedMotion, Runnable onPreferenceChanged) {
        this(activity, container, density, animations, reducedMotion, onPreferenceChanged, null);
    }

    LauncherFeatureSettings(Activity activity, LinearLayout container, float density,
                            boolean animations, boolean reducedMotion, Runnable onPreferenceChanged,
                            @Nullable Consumer<Boolean> onBlurParent) {
        this(activity, new TabHosts(container, container, container, container, container, container),
                density, animations, reducedMotion, onPreferenceChanged, onBlurParent, null);
    }

    LauncherFeatureSettings(Activity activity, TabHosts tabHosts, float density,
                            boolean animations, boolean reducedMotion, Runnable onPreferenceChanged,
                            @Nullable Consumer<Boolean> onBlurParent,
                            @Nullable Runnable onBadgeChanged) {
        this.activity = activity;
        this.tabHosts = tabHosts;
        this.activeTarget = tabHosts.appearanceDynamic;
        this.density = density;
        this.animations = animations;
        this.reducedMotion = reducedMotion;
        this.onPreferenceChanged = onPreferenceChanged;
        this.onBlurParent = onBlurParent;
        this.onBadgeChanged = onBadgeChanged;
        buildAll();
    }

    void setAnimationsEnabled(boolean enabled) {
        this.animations = enabled;
    }

    void refresh() {
        for (Runnable r : refreshers) r.run();
    }

    /** Rebuilds adaptive inner-row backgrounds live when the user switches Glass Material style. */
    void refreshTheme() {
        for (View row : actionRows) {
            row.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
        }
        refresh();
    }

    void dismissActiveDialog() {
        if (stackedDialog != null) {
            try { stackedDialog.dismiss(); } catch (Exception ignored) { }
            stackedDialog = null;
        }
        if (stackedParentBox != null) {
            ExpressiveGlass.clearPanelContentBlurImmediate(stackedParentBox, null);
            stackedParentBox = null;
        }
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Exception ignored) { }
            activeDialog = null;
        }
    }

    void refreshActiveDialogBackdrop() {
        Dialog d = activeDialog;
        if (d != null && d.isShowing() && d.getWindow() != null) {
            ExpressiveGlass.invalidateLiquidPanels(d.getWindow().getDecorView());
        }
    }

    private void buildAll() {
        // ---- Tab 0: Appearance & Liquid Glass ----
        activeTarget = tabHosts.appearanceDynamic;
        addSectionHeader(R.string.fs_sec_glass);
        addActionRow(R.string.fs_glass_material,
                () -> glassMaterialLabel(FeaturePrefs.glassMaterial(activity)),
                this::showGlassStylePicker);
        addActionRow(R.string.fs_window_anim,
                () -> windowAnimLabel(FeaturePrefs.windowAnimationStyle(activity)),
                this::showWindowAnimPicker);
        addActionRow(R.string.fs_ui_font,
                () -> uiFontLabel(Config.load(activity).uiFont),
                this::showUiFontPicker);
        addActionRow(R.string.fs_top_bar_icons,
                this::topBarIconsSummary,
                this::showTopBarIconsDialog);
        addToggleRow(R.string.fs_glass_frosted_fill,
                () -> FeaturePrefs.isGlassFrostedFillEnabled(activity),
                v -> {
                    FeaturePrefs.setGlassFrostedFillEnabled(activity, v);
                    MainActivity.applyGlassFrostedFillPreference(v);
                    onPreferenceChanged.run();
                });
        addToggleRow(R.string.fs_sharp_corners,
                () -> FeaturePrefs.isSharpCornersEnabled(activity),
                v -> {
                    FeaturePrefs.setSharpCornersEnabled(activity, v);
                    MainActivity.applySharpCornersPreference(v);
                    onPreferenceChanged.run();
                });
        addToggleRow(R.string.fs_home_liquid,
                () -> FeaturePrefs.isHomeLiquidOpticsEnabled(activity),
                v -> {
                    FeaturePrefs.setHomeLiquidOpticsEnabled(activity, v);
                    ExpressiveGlass.setHomeLiquidOpticsEnabled(!CrashWatchdog.isSafeModeActive(activity) && v);
                    MainActivity.refreshLiveLiquidPanels();
                    onPreferenceChanged.run();
                });
        addToggleRow(R.string.fs_home_backdrop_blur,
                () -> FeaturePrefs.isHomeBackdropBlurEnabled(activity),
                v -> {
                    FeaturePrefs.setHomeBackdropBlurEnabled(activity, v);
                    MainActivity.applyHomeBackdropBlurPreference(v);
                });
        addToggleRow(R.string.fs_nested_menu_blur,
                () -> FeaturePrefs.isNestedMenuBlurEnabled(activity),
                v -> {
                    FeaturePrefs.setNestedMenuBlurEnabled(activity, v);
                    ExpressiveGlass.setNestedMenuBlurEnabled(v);
                });
        View liveMotionRow = addToggleRow(R.string.fs_live_motion_refraction,
                () -> FeaturePrefs.isHomeLiquidOpticsEnabled(activity)
                        && FeaturePrefs.isLiveMotionRefractionEnabled(activity),
                v -> {
                    if (!FeaturePrefs.isHomeLiquidOpticsEnabled(activity)) return;
                    FeaturePrefs.setLiveMotionRefractionEnabled(activity, v);
                    ExpressiveGlass.setLiveMotionRefractionEnabled(!CrashWatchdog.isSafeModeActive(activity) && v);
                });
        addActionRow(R.string.fs_refract_quality,
                this::refractQualitySummary,
                this::showRefractionQualityDialog);
        final boolean themeAmbientGlowDefault = Config.load(activity).ambientGlow;
        addActionRow(R.string.fs_dock_ambient_glow,
                () -> dockGlowLabel(FeaturePrefs.dockAmbientGlowMode(activity, themeAmbientGlowDefault)),
                () -> {
                    String next = FeaturePrefs.nextDockAmbientGlowMode(
                            FeaturePrefs.dockAmbientGlowMode(activity, themeAmbientGlowDefault));
                    FeaturePrefs.setDockAmbientGlowMode(activity, next);
                    MainActivity.applyDockAmbientGlowPreference(next);
                    refresh();
                });
        addToggleRow(R.string.fs_liquid_clock,
                () -> FeaturePrefs.isLiquidClockEnabled(activity),
                v -> {
                    FeaturePrefs.setLiquidClockEnabled(activity, v);
                    MainActivity.applyLiquidClockPreference(v);
                });
        Runnable syncOpticsDependents = () -> {
            boolean opticsOn = FeaturePrefs.isHomeLiquidOpticsEnabled(activity);
            liveMotionRow.setEnabled(opticsOn);
            liveMotionRow.setAlpha(opticsOn ? 1f : 0.45f);
        };
        refreshers.add(syncOpticsDependents);
        syncOpticsDependents.run();

        // ---- Tab 1: Wallpaper, Aerial, Screensaver & Immich ----
        activeTarget = tabHosts.wallpaperDynamic;
        addToggleRow(R.string.fs_aerial_screensaver,
                () -> AerialCatalog.isEnabled(activity),
                v -> AerialCatalog.setEnabled(activity, v));
        addActionRow(R.string.fs_aerial_quality,
                () -> activity.getString(FeaturePrefs.isAerial4kEnabled(activity)
                        ? R.string.fs_aerial_4k : R.string.fs_aerial_1080p),
                () -> {
                    FeaturePrefs.setAerial4kEnabled(activity, !FeaturePrefs.isAerial4kEnabled(activity));
                    MainActivity.refreshHomeAerialQuality();
                    refresh();
                });
        addActionRow(R.string.fs_aerial_favorites_only, () -> {
            int count = AerialCatalog.favoriteCount(activity);
            boolean on = FeaturePrefs.isAerialFavoritesOnly(activity);
            String state = activity.getString(on ? R.string.cc_on : R.string.cc_off);
            return count > 0 ? state + " (\u2605 " + count + ")" : state;
        }, () -> {
            FeaturePrefs.setAerialFavoritesOnly(activity, !FeaturePrefs.isAerialFavoritesOnly(activity));
            MainActivity.refreshHomeAerialQuality();
            refresh();
        });
        addActionRow(R.string.fs_local_videos,
                this::localVideosSummary,
                this::openLocalVideoDialog);
        addActionRow(R.string.fs_local_photos,
                this::localPhotosSummary,
                this::openLocalPhotoDialog);
        addToggleRow(R.string.fs_wallpaper_motion,
                () -> FeaturePrefs.isWallpaperMotionEnabled(activity),
                v -> {
                    FeaturePrefs.setWallpaperMotionEnabled(activity, v);
                    MainActivity.refreshHomeWallpaperMotion();
                });
        addToggleRow(R.string.fs_oled_drift,
                () -> FeaturePrefs.isOledDriftEnabled(activity),
                v -> FeaturePrefs.setOledDriftEnabled(activity, v));
        addToggleRow(R.string.fs_watch_saver,
                () -> FeaturePrefs.watchFromScreensaver(activity),
                v -> FeaturePrefs.setWatchFromScreensaver(activity, v));
        addActionRow(R.string.fs_default_screensaver,
                this::defaultScreensaverSummary,
                this::showScreensaverDefaultDialog);
        addActionRow(R.string.fs_weather_location,
                this::weatherLocationSummary,
                this::showWeatherLocationDialog);
        addActionRow(R.string.fs_immich_toggle, () -> {
            boolean on = FeaturePrefs.isImmichEnabled(activity);
            if (!on) return activity.getString(R.string.cc_off);
            int photos = ImmichSyncManager.listLocalPhotos(activity).size();
            return activity.getString(R.string.cc_on) + " (" + photos + ")";
        }, () -> {
            boolean next = !FeaturePrefs.isImmichEnabled(activity);
            if (next && (FeaturePrefs.immichUrl(activity).isEmpty() || FeaturePrefs.immichKey(activity).isEmpty())) {
                Toast.makeText(activity, R.string.fs_qr_setup, Toast.LENGTH_SHORT).show();
                openQrSetupDialog();
                return;
            }
            FeaturePrefs.setImmichEnabled(activity, next);
            ImmichSyncManager.scheduleIfEnabled(activity);
            refresh();
        });
        addActionRow(R.string.fs_immich_album, () -> {
            String name = FeaturePrefs.immichAlbumName(activity);
            return name.isEmpty() ? activity.getString(R.string.fs_immich_all_albums) : name;
        }, this::pickImmichAlbum);
        addActionRow(R.string.fs_immich_sync, () -> "", () -> {
            Toast.makeText(activity, "Immich\u2026", Toast.LENGTH_SHORT).show();
            ImmichSyncManager.syncNow(activity, (added, total, err) -> {
                String msg = err != null ? err : ("Immich: " + total);
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                refresh();
            });
        });

        // ---- Tab 2: Content, Discovery & Smart Home ----
        activeTarget = tabHosts.contentContainer;
        addActionRow(R.string.fs_qr_setup, () -> "QR", this::openQrSetupDialog);
        addSectionHeader(R.string.fs_sec_content);
        addActionRow(R.string.fs_open_discover, () -> "", () -> {
            OverlayActivity.launch(activity, OverlayActivity.MODE_DISCOVER, true);
            main.postDelayed(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) activity.finish();
            }, 140L);
        });
        addActionRow(R.string.fs_watch_next, () -> {
            boolean on = FeaturePrefs.isWatchNextEnabled(activity);
            if (!on) return activity.getString(R.string.cc_off);
            return WatchNextRepository.hasPermission(activity)
                    ? activity.getString(R.string.cc_on)
                    : activity.getString(R.string.discover_grant_adb_btn);
        }, () -> {
            if (!FeaturePrefs.isWatchNextEnabled(activity)) {
                FeaturePrefs.setWatchNextEnabled(activity, true);
                refresh();
            } else if (!WatchNextRepository.hasPermission(activity)) {
                grantWatchNextViaAdb();
            } else {
                FeaturePrefs.setWatchNextEnabled(activity, false);
                refresh();
            }
        });
        addToggleRow(R.string.fs_open_nuvio,
                () -> FeaturePrefs.openPicksInNuvio(activity),
                v -> FeaturePrefs.setOpenPicksInNuvio(activity, v));
        addToggleRow(R.string.fs_hide_animation,
                () -> FeaturePrefs.hideAnimationPicks(activity),
                v -> FeaturePrefs.setHideAnimationPicks(activity, v));
        addActionRow(R.string.fs_region,
                () -> FeaturePrefs.tmdbRegion(activity),
                () -> {
                    String cur = FeaturePrefs.tmdbRegion(activity);
                    int idx = 0;
                    for (int i = 0; i < REGIONS.length; i++) {
                        if (REGIONS[i].equalsIgnoreCase(cur)) {
                            idx = (i + 1) % REGIONS.length;
                            break;
                        }
                    }
                    FeaturePrefs.setTmdbRegion(activity, REGIONS[idx]);
                    refresh();
                });
        addActionRow(R.string.fs_trakt,
                () -> TraktClient.isSignedIn(activity)
                        ? activity.getString(R.string.cc_on)
                        : (TraktClient.hasClientId(activity) ? activity.getString(R.string.cc_off) : "QR"),
                this::handleTraktRowClick);
        addSectionHeader(R.string.fs_sec_smart);
        addActionRow(R.string.fs_ha_toggle, () -> {
            boolean on = FeaturePrefs.isHomeAssistantEnabled(activity);
            int n = HomeAssistantClient.parseEntities(FeaturePrefs.homeAssistantEntities(activity)).size();
            if (!on) return activity.getString(R.string.cc_off);
            return n > 0 ? (activity.getString(R.string.cc_on) + " (" + n + ")") : activity.getString(R.string.cc_on);
        }, () -> {
            boolean next = !FeaturePrefs.isHomeAssistantEnabled(activity);
            if (next && (FeaturePrefs.homeAssistantUrl(activity).isEmpty()
                    || FeaturePrefs.homeAssistantToken(activity).isEmpty())) {
                Toast.makeText(activity, R.string.fs_qr_setup, Toast.LENGTH_SHORT).show();
                openQrSetupDialog();
                return;
            }
            FeaturePrefs.setHomeAssistantEnabled(activity, next);
            refresh();
        });

        // ---- Tab 3: Remote & Controls ----
        activeTarget = tabHosts.controlsDynamic;
        addActionRow(R.string.fs_remote_buttons, () -> {
            int count = FeaturePrefs.customRemoteMappings(activity).size();
            return count > 0 ? String.valueOf(count) : "+";
        }, () -> {
            dismissActiveDialog();
            activeDialog = RemoteMapperDialog.show(
                    activity, density, animations, reducedMotion, this::refresh, onBlurParent);
        });
        addActionRow(R.string.fs_recents_layout,
                () -> activity.getString(FeaturePrefs.isRecentsGrid(activity)
                        ? R.string.fs_recents_grid : R.string.fs_recents_carousel),
                () -> {
                    String next = FeaturePrefs.isRecentsGrid(activity)
                            ? FeaturePrefs.RECENTS_LAYOUT_CAROUSEL : FeaturePrefs.RECENTS_LAYOUT_GRID;
                    FeaturePrefs.setRecentsLayout(activity, next);
                    refresh();
                });
        addActionRow(R.string.fs_recents_addons,
                () -> recentsAddonsLabel(FeaturePrefs.recentsAddonsMode(activity)),
                () -> {
                    String next = FeaturePrefs.nextRecentsAddonsMode(FeaturePrefs.recentsAddonsMode(activity));
                    FeaturePrefs.setRecentsAddonsMode(activity, next);
                    refresh();
                });
        addToggleRow(R.string.fs_ui_sounds,
                () -> FeaturePrefs.isUiSoundsEnabled(activity),
                v -> {
                    FeaturePrefs.setUiSoundsEnabled(activity, v);
                    UiClickSound.refreshEnabled(activity);
                });
        addToggleRow(R.string.fs_force_antenna_tnt,
                () -> FeaturePrefs.isForceAntennaTntEnabled(activity),
                v -> {
                    FeaturePrefs.setForceAntennaTntEnabled(activity, v);
                    MainActivity.refreshInputsPill();
                });

        // ---- Tab 4: System, Diagnostics & Recovery ----
        activeTarget = tabHosts.systemTopDynamic;
        addActionRow(R.string.fs_diagnostics, () -> {
            if (CrashWatchdog.isSafeModeActive(activity)) {
                return activity.getString(R.string.diag_badge_safe_mode);
            }
            if (SystemDiagnostics.hasAttentionNeeded(activity) || CrashWatchdog.hasCrashLog(activity)) {
                return activity.getString(R.string.diag_badge_attention);
            }
            return activity.getString(R.string.diag_badge_ok);
        }, this::showDiagnosticsDialog);
        addActionRow(R.string.fs_check_updates, () -> {
            String ver = "v" + SelfUpdater.installedVersionName(activity);
            if (FeaturePrefs.hasPendingUpdate(activity)) {
                return ver + " \u2022 " + activity.getString(R.string.fs_update_badge_new);
            }
            return ver;
        }, this::showUpdatesDialog);
        addToggleRow(R.string.fs_watchdog,
                () -> FeaturePrefs.isCrashWatchdogEnabled(activity),
                v -> FeaturePrefs.setCrashWatchdogEnabled(activity, v));
        addActionRow(R.string.settings_reload_launcher, () -> "", () -> {
            Config.invalidateCache();
            HomeKeyService.reloadRemoteKeys();
            ServiceRepair.restore(activity.getApplicationContext());
            MainActivity.requestGracefulReload(activity.getApplicationContext(), true);
            activity.finish();
        });
        addActionRow(R.string.fs_set_default_home,
                () -> FeaturePrefs.isMatcherDefaultHome(activity)
                        ? activity.getString(R.string.fs_default_home_active)
                        : "ADB",
                this::confirmSetDefaultLauncher);
        addActionRow(R.string.fs_home_redirect_a11y, () -> {
            if (!FeaturePrefs.isHomeRedirectEnabled(activity)) return activity.getString(R.string.cc_off);
            return HomeKeyService.isServiceRunning()
                    ? activity.getString(R.string.cc_on)
                    : activity.getString(R.string.fs_home_redirect_enable);
        }, this::handleHomeRedirectClick);

        activeTarget = tabHosts.systemBottomDynamic;
        addActionRow(R.string.fs_restore_stock, () -> "ADB", this::confirmRestoreStockLauncher);
    }

    private void addSectionHeader(int titleRes) {
        TextView tv = new TextView(activity);
        tv.setText(titleRes);
        tv.setTextColor(0x99FFFFFF);
        tv.setTextSize(12.5f);
        tv.setAllCaps(true);
        tv.setLetterSpacing(0.08f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = activeTarget.getChildCount() == 0 ? dp(4) : dp(16);
        lp.bottomMargin = dp(6);
        lp.leftMargin = dp(4);
        activeTarget.addView(tv, lp);
    }

    private interface BoolSupplier { boolean get(); }
    private interface BoolConsumer { void accept(boolean v); }
    private interface StrSupplier { String get(); }

    private View addToggleRow(int labelRes, BoolSupplier getter, BoolConsumer setter) {
        return addActionRow(labelRes,
                () -> activity.getString(getter.get() ? R.string.cc_on : R.string.cc_off),
                () -> {
                    setter.accept(!getter.get());
                    refresh();
                });
    }

    private View addActionRow(int labelRes, StrSupplier valueSupplier, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
        actionRows.add(row);

        TextView label = new TextView(activity);
        label.setText(labelRes);
        label.setTextColor(Color.WHITE);
        label.setTextSize(15f);
        label.setTypeface(UiFont.family(label.getContext(), "sans-serif-medium", R.string.font_medium));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView value = new TextView(activity);
        value.setTextColor(0xCC93C5FD);
        value.setTextSize(13.5f);
        value.setTypeface(UiFont.family(value.getContext(), "sans-serif-medium", R.string.font_medium));
        row.addView(value, new LinearLayout.LayoutParams(-2, -2));

        Runnable update = () -> {
            String text = valueSupplier.get();
            value.setText(text);
            value.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
        };
        refreshers.add(update);
        update.run();

        row.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
            onClick.run();
        });
        Motion.attachPillFocus(row, 1.018f, 1f, density, reducedMotion || !animations);
        FocusRingController.configure(row, 1.018f, 1f, 14f, 0);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = activeTarget.getChildCount() == 0 ? dp(4) : dp(8);
        activeTarget.addView(row, lp);
        return row;
    }

    private void grantWatchNextViaAdb() {
        Toast.makeText(activity, R.string.adb_connecting, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String err = null;
            try {
                LocalAdbClient.grantTvPermissions(activity, () -> main.post(() ->
                        Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fErr = err;
            main.post(() -> {
                if (fErr == null) {
                    Toast.makeText(activity, R.string.discover_grant_success, Toast.LENGTH_SHORT).show();
                    refresh();
                } else {
                    Toast.makeText(activity, fErr, Toast.LENGTH_LONG).show();
                }
            });
        }, "adb-grant-watchnext").start();
    }

    private void handleTraktRowClick() {
        if (TraktClient.isSignedIn(activity)) {
            TraktClient.signOut(activity);
            Toast.makeText(activity, R.string.fs_trakt_signed_out, Toast.LENGTH_SHORT).show();
            refresh();
            return;
        }
        if (!TraktClient.hasClientId(activity)) {
            dismissActiveDialog();
            activeDialog = QrSetupDialog.show(activity, this::refresh, onBlurParent);
            return;
        }
        Toast.makeText(activity, "Trakt…", Toast.LENGTH_SHORT).show();
        TraktClient.startDeviceSignIn(activity, new TraktClient.DeviceSignInListener() {
            @Override
            public void onCodeReady(String verificationUrl, String userCode) {
                main.post(() -> Toast.makeText(activity,
                        activity.getString(R.string.fs_trakt_code_msg, verificationUrl, userCode),
                        Toast.LENGTH_LONG).show());
            }

            @Override
            public void onSuccess(String username) {
                main.post(() -> {
                    Toast.makeText(activity,
                            activity.getString(R.string.fs_trakt_signed_in, username),
                            Toast.LENGTH_LONG).show();
                    refresh();
                });
            }

            @Override
            public void onError(String message) {
                main.post(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
            }
        });
    }

    private void pickImmichAlbum() {
        ImmichSyncManager.loadAlbums(activity, (albums, err) -> {
            if (err != null) {
                Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                return;
            }
            if (albums.isEmpty()) {
                FeaturePrefs.setImmichAlbum(activity, "", "");
                refresh();
                return;
            }
            // Cycle cleanly through "All photos" + fetched albums on TV remote OK
            String curId = FeaturePrefs.immichAlbumId(activity);
            int curIdx = -1;
            for (int i = 0; i < albums.size(); i++) {
                if (albums.get(i).id.equals(curId)) {
                    curIdx = i;
                    break;
                }
            }
            int nextIdx = curIdx + 1;
            if (nextIdx >= albums.size()) {
                FeaturePrefs.setImmichAlbum(activity, "", "");
            } else {
                ImmichSyncManager.Album a = albums.get(nextIdx);
                FeaturePrefs.setImmichAlbum(activity, a.id, a.name);
            }
            refresh();
        });
    }

    void showDiagnosticsDialog() {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);

        TextView title = new TextView(activity);
        title.setText(R.string.diag_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView metaTv = new TextView(activity);
        metaTv.setTextColor(0xB3FFFFFF);
        metaTv.setTextSize(12.5f);
        metaTv.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(metaTv, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView rowsScroll = new android.widget.ScrollView(activity);
        rowsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rowsScroll.setVerticalScrollBarEnabled(false);
        rowsScroll.setVerticalFadingEdgeEnabled(true);
        rowsScroll.setFadingEdgeLength(dp(20));
        rowsScroll.setSmoothScrollingEnabled(true);
        rowsScroll.setFocusable(false);
        rowsScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(rowsScroll);

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(6));
        rowsScroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(rowsScroll, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(600) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            rows.removeAllViews();
            SystemDiagnostics.Report report = SystemDiagnostics.inspect(activity);
            metaTv.setText("Matcher v" + report.versionName + " (" + report.versionCode + ") \u00b7 "
                    + report.deviceModel + " \u00b7 Android API " + report.sdkInt);

            for (SystemDiagnostics.CheckItem item : report.items) {
                LinearLayout card = new LinearLayout(activity);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(12), dp(8), dp(12), dp(8));
                card.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 12f, false));

                TextView dot = new TextView(activity);
                dot.setText("\u25cf");
                dot.setTextSize(13f);
                int c = item.severity == SystemDiagnostics.Severity.ERROR ? 0xFFF87171
                        : (item.severity == SystemDiagnostics.Severity.WARN ? 0xFFFBBF24 : 0xFF4ADE80);
                dot.setTextColor(c);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-2, -2);
                dLp.rightMargin = dp(10);
                card.addView(dot, dLp);

                TextView t = new TextView(activity);
                t.setText(item.title);
                t.setTextColor(Color.WHITE);
                t.setTextSize(13.5f);
                t.setTypeface(UiFont.family(t.getContext(), "sans-serif-medium", R.string.font_medium));
                card.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView det = new TextView(activity);
                det.setText(item.detail);
                det.setTextColor(c);
                det.setTextSize(12.5f);
                det.setGravity(Gravity.END);
                det.setMaxLines(2);
                LinearLayout.LayoutParams detLp = new LinearLayout.LayoutParams(-2, -2);
                detLp.leftMargin = dp(10);
                card.addView(det, detLp);

                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
                if (rows.getChildCount() > 0) cardLp.topMargin = dp(5);
                rows.addView(card, cardLp);
            }

            View firstFocus = null;
            if (report.safeModeActive) {
                View exitSafe = makeModalRow(rows,
                        activity.getString(R.string.safe_mode_exit_btn),
                        "", 0xFF4ADE80, () -> {
                            CrashWatchdog.exitSafeMode(activity);
                            Toast.makeText(activity, R.string.safe_mode_exited, Toast.LENGTH_SHORT).show();
                            animateClose.run();
                            MainActivity.requestGracefulReload(activity.getApplicationContext(), true);
                            activity.finish();
                        });
                ((LinearLayout.LayoutParams) exitSafe.getLayoutParams()).topMargin = dp(12);
                firstFocus = exitSafe;
            }

            View repairRow = makeModalRow(rows,
                    activity.getString(R.string.diag_repair_adb),
                    "ADB", 0xFF38BDF8, () -> {
                        if (repairInFlight) return;
                        repairInFlight = true;
                        Toast.makeText(activity, R.string.adb_connecting, Toast.LENGTH_SHORT).show();
                        new Thread(() -> {
                            LocalAdbClient.RepairSummary sum = null;
                            String err = null;
                            try {
                                sum = LocalAdbClient.repairAllPermissionsAndAddons(activity, () -> main.post(() ->
                                        Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
                            } catch (Exception e) {
                                err = e.getMessage();
                            }
                            final LocalAdbClient.RepairSummary fSum = sum;
                            final String fErr = err;
                            main.post(() -> {
                                repairInFlight = false;
                                if (fErr != null) {
                                    Toast.makeText(activity, fErr, Toast.LENGTH_LONG).show();
                                } else {
                                    int n = fSum != null ? fSum.addonsRepaired : 0;
                                    Toast.makeText(activity,
                                            activity.getString(R.string.diag_repair_done, n),
                                            Toast.LENGTH_LONG).show();
                                    refresh();
                                    if (onBadgeChanged != null) onBadgeChanged.run();
                                    if (dlg.isShowing()) rebuild[0].run();
                                }
                            });
                        }, "adb-repair-all").start();
                    });
            if (firstFocus == null) {
                ((LinearLayout.LayoutParams) repairRow.getLayoutParams()).topMargin = dp(12);
                firstFocus = repairRow;
            }

            if (report.hasCrashLog) {
                makeModalRow(rows,
                        activity.getString(R.string.diag_view_crash_log),
                        "", 0xFFFBBF24, () -> showCrashLogDialog(this::showDiagnosticsDialog));
            }

            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int maxScrollH = Math.min(dp(360), Math.max(dp(200), screenH - dp(190)));
            int estH = rows.getChildCount() * dp(44) + dp(24);
            ViewGroup.LayoutParams slp = rowsScroll.getLayoutParams();
            if (slp != null) {
                int wantH = estH > maxScrollH ? maxScrollH : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (slp.height != wantH) {
                    slp.height = wantH;
                    rowsScroll.setLayoutParams(slp);
                }
            }
            ExpressiveGlass.applyAdaptiveContentTheme(box);
            if (firstFocus != null) {
                final View f = firstFocus;
                box.post(() -> {
                    f.requestFocus();
                    ExpressiveGlass.invalidateLiquidPanels(box);
                });
            }
        };

        rebuild[0].run();
        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void showCrashLogDialog(@Nullable Runnable onReturn) {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.diag_crash_log_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(8));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView logScroll = new android.widget.ScrollView(activity);
        logScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        logScroll.setVerticalFadingEdgeEnabled(true);
        logScroll.setFadingEdgeLength(dp(18));
        logScroll.setFocusable(true);
        TextView logTv = new TextView(activity);
        String logText = CrashWatchdog.readLastCrashLog(activity);
        logTv.setText(logText.isEmpty() ? activity.getString(R.string.diag_crash_log_empty) : logText);
        logTv.setTextColor(0xE6DCE8F8);
        logTv.setTextSize(11.5f);
        logTv.setTypeface(Typeface.MONOSPACE);
        logTv.setPadding(dp(12), dp(10), dp(12), dp(10));
        logTv.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 12f, false));
        logScroll.addView(logTv, new FrameLayout.LayoutParams(-1, -2));
        int logH = Math.min(dp(280), Math.max(dp(150),
                activity.getResources().getDisplayMetrics().heightPixels - dp(250)));
        box.addView(logScroll, new LinearLayout.LayoutParams(-1, logH));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(dp(4), dp(14), dp(4), dp(2));
        actions.setClipChildren(false);
        actions.setClipToPadding(false);

        TextView clearBtn = makeDialogBtn(R.string.diag_clear_crash_log, 0xFFF87171);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(-2, -2);
        clrLp.rightMargin = dp(10);
        actions.addView(clearBtn, clrLp);

        TextView closeBtn = makeDialogBtn(R.string.close, 0);
        actions.addView(closeBtn);
        box.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(640) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = after -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) {
                if (after != null) after.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (after != null) after.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(onReturn);
        closeBtn.setOnClickListener(v -> animateClose.accept(onReturn));
        clearBtn.setOnClickListener(v -> {
            CrashWatchdog.clearLastCrashLog(activity);
            CrashWatchdog.clearHistory(activity);
            refresh();
            if (onBadgeChanged != null) onBadgeChanged.run();
            Toast.makeText(activity, R.string.diag_crash_log_cleared, Toast.LENGTH_SHORT).show();
            animateClose.accept(onReturn);
        });

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        closeBtn.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void showUpdatesDialog() {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_updates_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView statusTv = new TextView(activity);
        statusTv.setText(activity.getString(R.string.fs_updates_current,
                "v" + SelfUpdater.installedVersionName(activity), FeaturePrefs.updaterRepo(activity)));
        statusTv.setTextColor(0xB3FFFFFF);
        statusTv.setTextSize(13f);
        statusTv.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));

        TextView notesTv = new TextView(activity);
        notesTv.setTextColor(0xCCFFFFFF);
        notesTv.setTextSize(12.5f);
        notesTv.setMaxLines(3);
        notesTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        notesTv.setPadding(dp(8), 0, dp(8), dp(10));
        notesTv.setVisibility(View.GONE);
        box.addView(notesTv, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView rowsScroll = new android.widget.ScrollView(activity);
        rowsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rowsScroll.setVerticalScrollBarEnabled(false);
        rowsScroll.setVerticalFadingEdgeEnabled(true);
        rowsScroll.setFadingEdgeLength(dp(20));
        rowsScroll.setSmoothScrollingEnabled(true);
        rowsScroll.setFocusable(false);
        rowsScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(rowsScroll);

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(6));
        rowsScroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(rowsScroll, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(560) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            SelfUpdater.setSessionResultListener(null);
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;

        final SelfUpdater.CheckResult[] latest = {null};
        final boolean[] busy = {false};
        final Runnable[] rebuild = new Runnable[1];

        final SelfUpdater.ProgressCallback progressCb = (pct, downloaded, total) -> {
            if (!dlg.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
            if (pct >= 0) {
                statusTv.setText(activity.getString(R.string.fs_updates_downloading_pct, pct));
            } else {
                statusTv.setText(R.string.fs_updates_downloading);
            }
        };

        final Runnable triggerCheck = () -> {
            if (busy[0]) return;
            statusTv.setText(R.string.fs_updates_checking);
            SelfUpdater.checkNow(activity, r -> {
                if (!dlg.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                latest[0] = r;
                if (r.error != null) {
                    statusTv.setText(r.error);
                    notesTv.setVisibility(View.GONE);
                } else if (r.updateAvailable || !r.addonUpdates.isEmpty()) {
                    statusTv.setText(activity.getString(R.string.fs_update_found, r.latestTag));
                    if (!r.releaseNotes.isEmpty()) {
                        notesTv.setText(r.releaseNotes);
                        notesTv.setVisibility(View.VISIBLE);
                    }
                } else {
                    statusTv.setText(activity.getString(R.string.fs_update_uptodate, r.latestTag));
                    notesTv.setVisibility(View.GONE);
                }
                refresh();
                if (onBadgeChanged != null) onBadgeChanged.run();
                rebuild[0].run();
            });
        };

        final Runnable[] runNextQueued = new Runnable[1];
        final List<SelfUpdater.AddonUpdate> queuedAddons = new ArrayList<>();
        final boolean[] queueInstallLauncherLast = {false};
        final int[] queueStep = {0};
        final int[] queueTotal = {0};

        runNextQueued[0] = () -> {
            if (!dlg.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                busy[0] = false;
                SelfUpdater.setSessionResultListener(null);
                return;
            }
            if (!queuedAddons.isEmpty()) {
                SelfUpdater.AddonUpdate next = queuedAddons.remove(0);
                queueStep[0]++;
                statusTv.setText(activity.getString(R.string.fs_updates_queue_step,
                        queueStep[0], queueTotal[0], next.displayName));
                SelfUpdater.setSessionResultListener((ok, msg) -> {
                    SelfUpdater.setSessionResultListener(null);
                    if (ok && dlg.isShowing()) {
                        runNextQueued[0].run();
                    } else {
                        busy[0] = false;
                        if (dlg.isShowing()) triggerCheck.run();
                    }
                });
                SelfUpdater.downloadAndInstallAddon(activity, next, progressCb, (launched, err) -> {
                    if (!launched) {
                        SelfUpdater.setSessionResultListener(null);
                        busy[0] = false;
                        if (err != null) {
                            statusTv.setText(err);
                            Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                        }
                    }
                });
                return;
            }
            SelfUpdater.CheckResult res = latest[0];
            if (queueInstallLauncherLast[0] && res != null && res.updateAvailable && res.apkUrl != null) {
                queueInstallLauncherLast[0] = false;
                queueStep[0]++;
                statusTv.setText(activity.getString(R.string.fs_updates_queue_step,
                        queueStep[0], queueTotal[0], "Matcher " + res.latestTag));
                SelfUpdater.downloadAndInstall(activity, res, progressCb, (launched, err) -> {
                    busy[0] = false;
                    if (!launched && err != null) {
                        statusTv.setText(err);
                        Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                    } else {
                        animateClose.run();
                    }
                });
                return;
            }
            busy[0] = false;
            SelfUpdater.setSessionResultListener(null);
            triggerCheck.run();
        };

        rebuild[0] = () -> {
            rows.removeAllViews();
            SelfUpdater.CheckResult res = latest[0];
            View firstRow = null;

            View checkRow = makeModalRow(rows, activity.getString(R.string.fs_updates_check_now), "", 0xFF38BDF8, triggerCheck);
            firstRow = checkRow;

            int pendingTotal = 0;
            if (res != null) {
                if (res.updateAvailable && res.apkUrl != null) pendingTotal++;
                pendingTotal += res.addonUpdates.size();
            }

            if (res != null && pendingTotal >= 2) {
                View allRow = makeModalRow(rows,
                        activity.getString(R.string.fs_updates_update_all, pendingTotal),
                        "", 0xFF4ADE80, () -> {
                            if (busy[0]) return;
                            busy[0] = true;
                            queuedAddons.clear();
                            queuedAddons.addAll(res.addonUpdates);
                            queueInstallLauncherLast[0] = res.updateAvailable && res.apkUrl != null;
                            queueStep[0] = 0;
                            queueTotal[0] = queuedAddons.size() + (queueInstallLauncherLast[0] ? 1 : 0);
                            runNextQueued[0].run();
                        });
                firstRow = allRow;
            }

            if (res != null && res.updateAvailable && res.apkUrl != null) {
                View installRow = makeModalRow(rows,
                        activity.getString(R.string.fs_updates_install_launcher, res.latestTag),
                        formatApkSize(res.apkSize),
                        0xFF4ADE80, () -> {
                            if (busy[0]) return;
                            busy[0] = true;
                            statusTv.setText(R.string.fs_updates_downloading);
                            SelfUpdater.downloadAndInstall(activity, res, progressCb, (launched, err) -> {
                                busy[0] = false;
                                if (!launched && err != null) {
                                    statusTv.setText(err);
                                    Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                                } else {
                                    animateClose.run();
                                }
                            });
                        });
                if (pendingTotal < 2) firstRow = installRow;
            }

            // Full On-TV Add-ons Catalog & Manager (Install / Update / Installed ✓)
            if (res != null && !res.catalogAddons.isEmpty()) {
                TextView catHeader = new TextView(activity);
                catHeader.setText(R.string.fs_addons_catalog_header);
                catHeader.setTextColor(0x99FFFFFF);
                catHeader.setTextSize(12f);
                catHeader.setAllCaps(true);
                catHeader.setLetterSpacing(0.08f);
                catHeader.setTypeface(UiFont.family(catHeader.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
                hLp.topMargin = dp(12);
                hLp.bottomMargin = dp(4);
                hLp.leftMargin = dp(4);
                rows.addView(catHeader, hLp);

                for (SelfUpdater.CatalogAddon ca : res.catalogAddons) {
                    String verLabel = ca.version != null && !ca.version.startsWith("v")
                            ? ("v" + ca.version) : (ca.version != null ? ca.version : "");
                    if (ca.updateAvailable) {
                        makeModalRow(rows,
                                activity.getString(R.string.fs_updates_install_addon, ca.displayName, verLabel),
                                formatApkSize(ca.apkSize), 0xFF38BDF8, () -> {
                                    if (busy[0]) return;
                                    busy[0] = true;
                                    statusTv.setText(R.string.fs_updates_downloading);
                                    SelfUpdater.setSessionResultListener((ok, msg) -> {
                                        SelfUpdater.setSessionResultListener(null);
                                        busy[0] = false;
                                        if (ok && dlg.isShowing()) triggerCheck.run();
                                    });
                                    SelfUpdater.downloadAndInstallAddon(activity, ca.toAddonUpdate(), progressCb, (launched, err) -> {
                                        if (!launched) {
                                            SelfUpdater.setSessionResultListener(null);
                                            busy[0] = false;
                                            if (err != null) {
                                                statusTv.setText(err);
                                                Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                                            }
                                        }
                                    });
                                });
                    } else if (!ca.installed) {
                        makeModalRow(rows,
                                activity.getString(R.string.fs_addons_install_new, ca.displayName),
                                formatApkSize(ca.apkSize), 0xFF4ADE80, () -> {
                                    if (busy[0]) return;
                                    busy[0] = true;
                                    statusTv.setText(R.string.fs_updates_downloading);
                                    SelfUpdater.setSessionResultListener((ok, msg) -> {
                                        SelfUpdater.setSessionResultListener(null);
                                        busy[0] = false;
                                        if (ok && dlg.isShowing()) triggerCheck.run();
                                    });
                                    SelfUpdater.downloadAndInstallAddon(activity, ca.toAddonUpdate(), progressCb, (launched, err) -> {
                                        if (!launched) {
                                            SelfUpdater.setSessionResultListener(null);
                                            busy[0] = false;
                                            if (err != null) {
                                                statusTv.setText(err);
                                                Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                                            }
                                        }
                                    });
                                });
                    } else {
                        makeModalRow(rows,
                                ca.displayName,
                                activity.getString(R.string.fs_addons_installed),
                                0, () -> Toast.makeText(activity,
                                        activity.getString(R.string.fs_update_uptodate, verLabel),
                                        Toast.LENGTH_SHORT).show());
                    }
                }
            }

            boolean autoOn = FeaturePrefs.isAutoUpdateEnabled(activity);
            makeModalRow(rows,
                    activity.getString(R.string.fs_updates_weekly),
                    activity.getString(autoOn ? R.string.cc_on : R.string.cc_off),
                    0, () -> {
                        boolean next = !FeaturePrefs.isAutoUpdateEnabled(activity);
                        FeaturePrefs.setAutoUpdateEnabled(activity, next);
                        SelfUpdater.scheduleWeeklyIfEnabled(activity);
                        rebuild[0].run();
                    });

            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int maxScrollH = Math.min(dp(350), Math.max(dp(190), screenH - dp(210)));
            int estRowsH = rows.getChildCount() * dp(48) + dp(12);
            ViewGroup.LayoutParams slp = rowsScroll.getLayoutParams();
            if (slp != null) {
                int wantH = estRowsH > maxScrollH ? maxScrollH : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (slp.height != wantH) {
                    slp.height = wantH;
                    rowsScroll.setLayoutParams(slp);
                }
            }
            rowsScroll.scrollTo(0, 0);

            ExpressiveGlass.applyAdaptiveContentTheme(box);
            if (firstRow != null) {
                final View f = firstRow;
                box.post(() -> {
                    f.requestFocus();
                    ExpressiveGlass.invalidateLiquidPanels(box);
                });
            }
        };

        rebuild[0].run();

        dlg.setOnDismissListener(d1 -> {
            SelfUpdater.setSessionResultListener(null);
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
            triggerCheck.run();
        }));
    }

    private static String formatApkSize(long bytes) {
        if (bytes <= 0L) return "";
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f));
        }
        return String.format(java.util.Locale.US, "%d KB", Math.max(1L, Math.round(bytes / 1024.0)));
    }

    private View makeModalRow(LinearLayout parent, String labelText, String rightText, int accentRgb, Runnable onClick) {
        boolean reduce = reducedMotion || !animations;
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setBackground(accentRgb != 0
                ? ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, accentRgb)
                : ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));

        TextView lbl = new TextView(activity);
        lbl.setText(labelText);
        lbl.setTextColor(Color.WHITE);
        lbl.setTextSize(14.5f);
        lbl.setTypeface(UiFont.family(lbl.getContext(), "sans-serif-medium", R.string.font_medium));
        row.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));

        if (rightText != null && !rightText.isEmpty()) {
            TextView r = new TextView(activity);
            r.setText(rightText);
            r.setTextColor(accentRgb != 0 ? (0xFF000000 | accentRgb) : 0xCC93C5FD);
            r.setTextSize(13f);
            r.setTypeface(UiFont.family(r.getContext(), "sans-serif-medium", R.string.font_medium));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, -2);
            rLp.leftMargin = dp(10);
            row.addView(r, rLp);
        }

        row.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
            onClick.run();
        });
        Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
        FocusRingController.configure(row, 1.018f, 1f, 14f, accentRgb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) lp.topMargin = dp(6);
        parent.addView(row, lp);
        return row;
    }

    private String dockGlowLabel(String mode) {
        switch (FeaturePrefs.normalizeDockAmbientGlowMode(mode)) {
            case FeaturePrefs.DOCK_GLOW_SOFT:
                return activity.getString(R.string.fs_dock_glow_only);
            case FeaturePrefs.DOCK_GLOW_OFF:
                return activity.getString(R.string.cc_off);
            default:
                return activity.getString(R.string.fs_dock_glow_full);
        }
    }

    private String recentsAddonsLabel(String mode) {
        switch (FeaturePrefs.normalizeRecentsAddonsMode(mode)) {
            case FeaturePrefs.RECENTS_ADDONS_CARDS:
                return activity.getString(R.string.fs_recents_addons_cards);
            case FeaturePrefs.RECENTS_ADDONS_ALL:
                return activity.getString(R.string.fs_recents_addons_all);
            default:
                return activity.getString(R.string.fs_recents_addons_hide);
        }
    }

    private String windowAnimLabel(String key) {
        if (FeaturePrefs.ANIM_DEPTH_ZOOM.equals(key)) return activity.getString(R.string.window_anim_depth_zoom);
        if (FeaturePrefs.ANIM_SIDE_SLIDE.equals(key)) return activity.getString(R.string.window_anim_side_slide);
        if (FeaturePrefs.ANIM_ELASTIC_POP.equals(key)) return activity.getString(R.string.window_anim_elastic_pop);
        if (FeaturePrefs.ANIM_SOFT_FADE.equals(key)) return activity.getString(R.string.window_anim_soft_fade);
        if (FeaturePrefs.ANIM_INSTANT_FADE.equals(key)) return activity.getString(R.string.window_anim_instant_fade);
        return activity.getString(R.string.window_anim_liquid_rise);
    }

    private void showWindowAnimPicker() {
        dismissActiveDialog();
        final String[] keys = {
                FeaturePrefs.ANIM_LIQUID_RISE,
                FeaturePrefs.ANIM_DEPTH_ZOOM,
                FeaturePrefs.ANIM_SIDE_SLIDE,
                FeaturePrefs.ANIM_ELASTIC_POP,
                FeaturePrefs.ANIM_SOFT_FADE,
                FeaturePrefs.ANIM_INSTANT_FADE
        };
        final int[] titles = {
                R.string.window_anim_liquid_rise,
                R.string.window_anim_depth_zoom,
                R.string.window_anim_side_slide,
                R.string.window_anim_elastic_pop,
                R.string.window_anim_soft_fade,
                R.string.window_anim_instant_fade
        };
        final int[] subs = {
                R.string.window_anim_liquid_rise_sub,
                R.string.window_anim_depth_zoom_sub,
                R.string.window_anim_side_slide_sub,
                R.string.window_anim_elastic_pop_sub,
                R.string.window_anim_soft_fade_sub,
                R.string.window_anim_instant_fade_sub
        };
        String currentKey = FeaturePrefs.windowAnimationStyle(activity);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_window_anim_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(8), 0, dp(8), dp(10));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(436);
                int hMode = View.MeasureSpec.getMode(heightMeasureSpec);
                int hSize = View.MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (hMode == View.MeasureSpec.UNSPECIFIED || hSize > maxH)
                        ? View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
                        : heightMeasureSpec;
                super.onMeasure(widthMeasureSpec, bounded);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(scroll);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(6));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FocusRingController.clipScrollContainers(scroll);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(500) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(null);

        int focusIdx = 0;
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            boolean selected = key.equals(currentKey);
            if (selected) focusIdx = i;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);
            row.setSelected(selected);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));

            LinearLayout col = new LinearLayout(activity);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView t = new TextView(activity);
            t.setText(titles[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(15f);
            t.setTypeface(UiFont.family(t.getContext(), "sans-serif-medium", R.string.font_medium));
            col.addView(t);

            TextView sub = new TextView(activity);
            sub.setText(subs[i]);
            sub.setTextColor(0xA6FFFFFF);
            sub.setTextSize(12f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = dp(2);
            col.addView(sub, sLp);

            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            if (selected) {
                TextView check = new TextView(activity);
                check.setText("\u2713");
                check.setTextColor(0xFF38BDF8);
                check.setTextSize(16f);
                check.setTypeface(UiFont.family(check.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(-2, -2);
                ckLp.leftMargin = dp(10);
                row.addView(check, ckLp);
            }

            row.setOnClickListener(v -> {
                FeaturePrefs.setWindowAnimationStyle(activity, key);
                Motion.setWindowAnimationStyle(Motion.windowAnimFromKey(key));
                refresh();
                animateClose.accept(null);
            });
            Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
            FocusRingController.configure(row, 1.018f, 1f, 14f, selected ? 0xFF38BDF8 : 0);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rLp.topMargin = dp(6);
            rows.addView(row, rLp);
        }
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        dlg.show();
        if (focusIdx < rows.getChildCount()) rows.getChildAt(focusIdx).requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void openQrSetupDialog() {
        dismissActiveDialog();
        activeDialog = QrSetupDialog.show(activity, () -> {
            ImmichSyncManager.scheduleIfEnabled(activity);
            onPreferenceChanged.run();
            refresh();
        }, onBlurParent);
    }

    private boolean isPillWideEffective(Config cfg, String key) {
        boolean defWide;
        if (FeaturePrefs.KEY_PILL_STYLE_INPUTS.equals(key)) {
            defWide = !cfg.iconOnlyInputs && !cfg.iconOnlyButtons;
        } else if (FeaturePrefs.KEY_PILL_STYLE_WIFI.equals(key)) {
            defWide = !cfg.iconOnlyButtons || cfg.wifiLabelWidth > 0;
        } else if (FeaturePrefs.KEY_PILL_STYLE_VPN.equals(key)) {
            defWide = !cfg.iconOnlyButtons && !cfg.iconOnlyVpn;
        } else {
            defWide = !cfg.iconOnlyButtons;
        }
        return FeaturePrefs.isPillWide(activity, key, defWide);
    }

    private String topBarIconsSummary() {
        Config cfg = Config.load(activity);
        int wideCount = 0;
        int homeCount = 0;
        if (FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementInputs(activity, cfg.showInputsPill))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_INPUTS)) wideCount++;
        }
        if (FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementWifi(activity, cfg.showNetworkPill))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_WIFI)) wideCount++;
        }
        if (FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementVpn(activity, cfg.vpnPill))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_VPN)) wideCount++;
        }
        if (FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementRecents(activity))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_RECENTS)) wideCount++;
        }
        if (cfg.appLibrary && FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementLibrary(activity, cfg.libraryButton && cfg.appLibrary))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_LIBRARY)) wideCount++;
        }
        if (FeaturePrefs.showOnHome(FeaturePrefs.iconPlacementDiscover(activity))) {
            homeCount++;
            if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_DISCOVER)) wideCount++;
        }
        homeCount++; // Settings always stays on Home
        if (isPillWideEffective(cfg, FeaturePrefs.KEY_PILL_STYLE_SETTINGS)) wideCount++;

        if (wideCount == 0) return activity.getString(R.string.pill_style_round_short);
        if (wideCount == homeCount) return activity.getString(R.string.pill_style_wide_short);
        return activity.getString(R.string.ui_font_custom);
    }

    private String iconPlacementLabel(String placement) {
        if (FeaturePrefs.ICON_PLACE_CC.equals(placement)) return activity.getString(R.string.icon_place_cc);
        if (FeaturePrefs.ICON_PLACE_BOTH.equals(placement)) return activity.getString(R.string.icon_place_both);
        if (FeaturePrefs.ICON_PLACE_HIDDEN.equals(placement)) return activity.getString(R.string.icon_place_hidden);
        return activity.getString(R.string.icon_place_home);
    }

    private String mediaMiniPlayerModeLabel(String mode) {
        if (FeaturePrefs.MEDIA_MODE_PLAYING.equals(mode)) return activity.getString(R.string.media_mode_playing);
        if (FeaturePrefs.MEDIA_MODE_HIDDEN.equals(mode)) return activity.getString(R.string.icon_place_hidden);
        return activity.getString(R.string.media_mode_always);
    }

    private void showTopBarIconsDialog() {
        dismissActiveDialog();
        final Config cfg = Config.load(activity);
        final boolean reduce = reducedMotion || !animations;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_top_bar_icons);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(8), 0, dp(8), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView note = new TextView(activity);
        note.setText(R.string.fs_top_bar_icons_note);
        note.setTextColor(0xA6FFFFFF);
        note.setTextSize(12.5f);
        note.setPadding(dp(8), 0, dp(8), dp(10));
        box.addView(note, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(436);
                int hMode = View.MeasureSpec.getMode(heightMeasureSpec);
                int hSize = View.MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (hMode == View.MeasureSpec.UNSPECIFIED || hSize > maxH)
                        ? View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
                        : heightMeasureSpec;
                super.onMeasure(widthMeasureSpec, bounded);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(scroll);

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(6));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FocusRingController.clipScrollContainers(scroll);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(600) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;

        final List<Runnable> rowSyncs = new ArrayList<>();
        Runnable notifyIconsChanged = () -> {
            for (Runnable r : rowSyncs) r.run();
            onPreferenceChanged.run();
            MainActivity.requestGracefulReload(activity, false);
            refresh();
        };

        class IconRowAdder {
            View firstFocus;

            void addIconRow(int labelRes, @Nullable StrSupplier placementSup, @Nullable Runnable onCyclePlacement,
                            String styleKey, int topGapDp) {
                LinearLayout line = new LinearLayout(activity);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setClipChildren(false);
                line.setClipToPadding(false);

                // Left cell: Shortcut name + Placement (Home / CC / Both / Hidden; fixed Home for Settings)
                LinearLayout placeBtn = new LinearLayout(activity);
                placeBtn.setOrientation(LinearLayout.HORIZONTAL);
                placeBtn.setGravity(Gravity.CENTER_VERTICAL);
                placeBtn.setPadding(dp(14), dp(11), dp(14), dp(11));
                boolean movable = placementSup != null && onCyclePlacement != null;
                placeBtn.setFocusable(movable);
                placeBtn.setFocusableInTouchMode(movable);
                placeBtn.setClickable(movable);
                placeBtn.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));

                TextView lbl = new TextView(activity);
                lbl.setText(labelRes);
                lbl.setTextColor(Color.WHITE);
                lbl.setTextSize(15f);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.END);
                lbl.setTypeface(UiFont.family(lbl.getContext(), "sans-serif-medium", R.string.font_medium));
                placeBtn.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView placeVal = new TextView(activity);
                placeVal.setTextColor(movable ? 0xCC93C5FD : 0x80FFFFFF);
                placeVal.setTextSize(13f);
                placeVal.setSingleLine(true);
                placeVal.setTypeface(UiFont.family(placeVal.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(-2, -2);
                pvLp.leftMargin = dp(10);
                placeBtn.addView(placeVal, pvLp);

                if (movable) {
                    placeBtn.setOnClickListener(v -> {
                        Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
                        onCyclePlacement.run();
                    });
                    Motion.attachPillFocus(placeBtn, 1.018f, 1f, density, reduce);
                    FocusRingController.configure(placeBtn, 1.018f, 1f, 14f, 0);
                    if (firstFocus == null) firstFocus = placeBtn;
                } else {
                    placeBtn.setAlpha(0.82f);
                }
                line.addView(placeBtn, new LinearLayout.LayoutParams(0, -2, 1f));

                // Right cell: Per-pill Home shape toggle (Round <-> Wide)
                TextView shapeBtn = new TextView(activity);
                shapeBtn.setGravity(Gravity.CENTER);
                shapeBtn.setMinWidth(dp(112));
                shapeBtn.setPadding(dp(14), dp(11), dp(14), dp(11));
                shapeBtn.setTextColor(Color.WHITE);
                shapeBtn.setTextSize(13.5f);
                shapeBtn.setSingleLine(true);
                shapeBtn.setTypeface(UiFont.family(shapeBtn.getContext(), "sans-serif-medium", R.string.font_medium));
                shapeBtn.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));
                shapeBtn.setFocusable(true);
                shapeBtn.setFocusableInTouchMode(true);
                shapeBtn.setClickable(true);
                shapeBtn.setOnClickListener(v -> {
                    Motion.pulseClick(v, animations ? 1.028f : 1f, reduce);
                    boolean curWide = isPillWideEffective(cfg, styleKey);
                    FeaturePrefs.setPillStyle(activity, styleKey,
                            curWide ? FeaturePrefs.PILL_STYLE_ROUND : FeaturePrefs.PILL_STYLE_WIDE);
                    notifyIconsChanged.run();
                });
                Motion.attachPillFocus(shapeBtn, 1.028f, 1f, density, reduce);
                FocusRingController.configure(shapeBtn, 1.028f, 1f, 14f, 0);
                LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-2, -2);
                sbLp.leftMargin = dp(8);
                line.addView(shapeBtn, sbLp);

                Runnable sync = () -> {
                    String placement = movable ? placementSup.get() : FeaturePrefs.ICON_PLACE_HOME;
                    placeVal.setText(iconPlacementLabel(placement));
                    boolean onHome = FeaturePrefs.showOnHome(placement);
                    boolean wide = isPillWideEffective(cfg, styleKey);
                    shapeBtn.setText(activity.getString(wide
                            ? R.string.pill_style_wide_short : R.string.pill_style_round_short));
                    shapeBtn.setEnabled(onHome);
                    shapeBtn.setFocusable(onHome);
                    shapeBtn.setFocusableInTouchMode(onHome);
                    shapeBtn.setClickable(onHome);
                    shapeBtn.setAlpha(onHome ? 1f : 0.34f);
                };
                rowSyncs.add(sync);
                sync.run();

                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-1, -2);
                if (rows.getChildCount() > 0) lLp.topMargin = dp(topGapDp);
                rows.addView(line, lLp);
            }

            void addCycleRow(int labelRes, StrSupplier valueLabelSup, Runnable onCycle, int topGapDp) {
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setFocusable(true);
                row.setFocusableInTouchMode(true);
                row.setClickable(true);
                row.setPadding(dp(14), dp(11), dp(14), dp(11));
                row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));

                TextView lbl = new TextView(activity);
                lbl.setText(labelRes);
                lbl.setTextColor(Color.WHITE);
                lbl.setTextSize(15f);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.END);
                lbl.setTypeface(UiFont.family(lbl.getContext(), "sans-serif-medium", R.string.font_medium));
                row.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView val = new TextView(activity);
                val.setTextColor(0xCC93C5FD);
                val.setTextSize(13f);
                val.setSingleLine(true);
                val.setTypeface(UiFont.family(val.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(-2, -2);
                vLp.leftMargin = dp(10);
                row.addView(val, vLp);

                row.setOnClickListener(v -> {
                    Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
                    onCycle.run();
                });
                Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
                FocusRingController.configure(row, 1.018f, 1f, 14f, 0);

                Runnable sync = () -> val.setText(valueLabelSup.get());
                rowSyncs.add(sync);
                sync.run();

                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                if (rows.getChildCount() > 0) rLp.topMargin = dp(topGapDp);
                rows.addView(row, rLp);
            }

            void addResetRow(int labelRes, Runnable onClick, int topGapDp) {
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setFocusable(true);
                row.setFocusableInTouchMode(true);
                row.setClickable(true);
                row.setPadding(dp(14), dp(11), dp(14), dp(11));
                row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFFF87171));

                TextView lbl = new TextView(activity);
                lbl.setText(labelRes);
                lbl.setTextColor(0xFFFCA5A5);
                lbl.setTextSize(15f);
                lbl.setTypeface(UiFont.family(lbl.getContext(), "sans-serif-medium", R.string.font_medium));
                row.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));

                row.setOnClickListener(v -> {
                    Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
                    onClick.run();
                });
                Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
                FocusRingController.configure(row, 1.018f, 1f, 14f, 0);

                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                if (rows.getChildCount() > 0) rLp.topMargin = dp(topGapDp);
                rows.addView(row, rLp);
            }
        }

        IconRowAdder adder = new IconRowAdder();
        adder.addIconRow(R.string.inputs,
                () -> FeaturePrefs.iconPlacementInputs(activity, cfg.showInputsPill),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(
                            FeaturePrefs.iconPlacementInputs(activity, cfg.showInputsPill));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_INPUTS, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_INPUTS, 6);

        adder.addIconRow(R.string.wifi,
                () -> FeaturePrefs.iconPlacementWifi(activity, cfg.showNetworkPill),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(
                            FeaturePrefs.iconPlacementWifi(activity, cfg.showNetworkPill));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_WIFI, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_WIFI, 6);

        adder.addIconRow(R.string.vpn,
                () -> FeaturePrefs.iconPlacementVpn(activity, cfg.vpnPill),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(
                            FeaturePrefs.iconPlacementVpn(activity, cfg.vpnPill));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_VPN, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_VPN, 6);

        adder.addIconRow(R.string.discover_continue_watching,
                () -> FeaturePrefs.iconPlacementDiscover(activity),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(FeaturePrefs.iconPlacementDiscover(activity));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_DISCOVER, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_DISCOVER, 6);

        adder.addIconRow(R.string.recents_title,
                () -> FeaturePrefs.iconPlacementRecents(activity),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(FeaturePrefs.iconPlacementRecents(activity));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_RECENTS, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_RECENTS, 6);

        adder.addIconRow(R.string.app_library,
                () -> FeaturePrefs.iconPlacementLibrary(activity, cfg.libraryButton && cfg.appLibrary),
                () -> {
                    String next = FeaturePrefs.nextIconPlacement(
                            FeaturePrefs.iconPlacementLibrary(activity, cfg.libraryButton && cfg.appLibrary));
                    FeaturePrefs.setIconPlacement(activity, FeaturePrefs.KEY_ICON_PLACE_LIBRARY, next);
                    notifyIconsChanged.run();
                }, FeaturePrefs.KEY_PILL_STYLE_LIBRARY, 6);

        adder.addIconRow(R.string.settings, null, null, FeaturePrefs.KEY_PILL_STYLE_SETTINGS, 6);

        adder.addCycleRow(R.string.fs_media_mini_player,
                () -> mediaMiniPlayerModeLabel(FeaturePrefs.mediaMiniPlayerMode(activity)),
                () -> {
                    String next = FeaturePrefs.nextMediaMiniPlayerMode(FeaturePrefs.mediaMiniPlayerMode(activity));
                    FeaturePrefs.setMediaMiniPlayerMode(activity, next);
                    notifyIconsChanged.run();
                }, 10);

        adder.addResetRow(R.string.fs_top_bar_icons_reset, () -> {
            FeaturePrefs.resetTopBarIconsDefaults(activity);
            notifyIconsChanged.run();
        }, 12);

        ExpressiveGlass.applyAdaptiveContentTheme(box);

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        dlg.show();
        if (adder.firstFocus != null) adder.firstFocus.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private String weatherLocationSummary() {
        String city = FeaturePrefs.weatherCity(activity);
        if (city.isEmpty()) return "\u2014";
        if (FeaturePrefs.isUsingWeatherAddonLocation(activity)) {
            return city + " \u00B7 " + activity.getString(R.string.fs_weather_synced_tag);
        }
        return city;
    }

    private GradientDrawable makeGlassInputBg(boolean focused) {
        boolean light = ExpressiveGlass.isLightGlass();
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(dp(12)));
        bg.setColor(light ? (focused ? 0x220F172A : 0x120F172A) : (focused ? 0x2AFFFFFF : 0x16FFFFFF));
        bg.setStroke(Math.max(1, dp(focused ? 2 : 1)),
                focused ? 0xFF38BDF8 : (light ? 0x330F172A : 0x38FFFFFF));
        return bg;
    }

    private void showWeatherLocationDialog() {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;
        final int[] searchSeq = {0};

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_weather_location);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView currentTv = new TextView(activity);
        String curCity = FeaturePrefs.weatherCity(activity);
        String curLat = FeaturePrefs.weatherLatitude(activity);
        String curLon = FeaturePrefs.weatherLongitude(activity);
        String curMeta = curCity + (curLat.isEmpty() || curLon.isEmpty() ? "" : (" (" + curLat + ", " + curLon + ")"));
        if (FeaturePrefs.isUsingWeatherAddonLocation(activity)) {
            curMeta += " \u00B7 " + activity.getString(R.string.fs_weather_synced_tag);
        }
        currentTv.setText(curMeta);
        currentTv.setTextColor(0xA6FFFFFF);
        currentTv.setTextSize(12.5f);
        currentTv.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(currentTv, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout searchBar = new LinearLayout(activity);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setClipChildren(false);
        searchBar.setClipToPadding(false);

        EditText cityInput = new EditText(activity);
        cityInput.setSingleLine(true);
        cityInput.setHint(R.string.fs_weather_search_hint);
        cityInput.setTextColor(ExpressiveGlass.adaptivePrimaryTextColor());
        cityInput.setHintTextColor(ExpressiveGlass.adaptiveSecondaryTextColor());
        cityInput.setTextSize(15.5f);
        cityInput.setTypeface(UiFont.family(cityInput.getContext(), "sans-serif-medium", R.string.font_medium));
        cityInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        cityInput.setBackground(makeGlassInputBg(false));
        cityInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        cityInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        cityInput.setOnFocusChangeListener((v, focused) -> cityInput.setBackground(makeGlassInputBg(focused)));
        FocusRingController.configure(cityInput, 1.0f, 0f, 12f, 0xFF38BDF8);
        searchBar.addView(cityInput, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView searchBtn = new TextView(activity);
        searchBtn.setText(R.string.fs_weather_search_btn);
        searchBtn.setTextColor(Color.WHITE);
        searchBtn.setTextSize(14.5f);
        searchBtn.setTypeface(UiFont.family(searchBtn.getContext(), "sans-serif-medium", R.string.font_medium));
        searchBtn.setGravity(Gravity.CENTER);
        searchBtn.setPadding(dp(18), dp(10), dp(18), dp(10));
        searchBtn.setFocusable(true);
        searchBtn.setFocusableInTouchMode(true);
        searchBtn.setClickable(true);
        searchBtn.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 12f, 0xFF38BDF8));
        Motion.attachPillFocus(searchBtn, 1.04f, 1f, density, reduce);
        FocusRingController.configure(searchBtn, 1.04f, 1f, 12f, 0xFF38BDF8);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-2, -2);
        sbLp.leftMargin = dp(10);
        searchBar.addView(searchBtn, sbLp);
        box.addView(searchBar, new LinearLayout.LayoutParams(-1, -2));

        TextView statusTv = new TextView(activity);
        statusTv.setTextColor(0xB3FFFFFF);
        statusTv.setTextSize(13f);
        statusTv.setPadding(dp(6), dp(8), dp(6), dp(2));
        statusTv.setVisibility(View.GONE);
        box.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView resultsScroll = new android.widget.ScrollView(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(200);
                int hMode = View.MeasureSpec.getMode(heightMeasureSpec);
                int hSize = View.MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (hMode == View.MeasureSpec.UNSPECIFIED || hSize > maxH)
                        ? View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
                        : heightMeasureSpec;
                super.onMeasure(widthMeasureSpec, bounded);
            }
        };
        resultsScroll.setVerticalScrollBarEnabled(false);
        resultsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        resultsScroll.setFocusable(false);
        resultsScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        resultsScroll.setVisibility(View.GONE);
        FocusRingController.clipScrollContainers(resultsScroll);

        LinearLayout resultsList = new LinearLayout(activity);
        resultsList.setOrientation(LinearLayout.VERTICAL);
        resultsList.setClipChildren(false);
        resultsList.setClipToPadding(false);
        resultsList.setPadding(dp(4), dp(8), dp(4), dp(4));
        resultsScroll.addView(resultsList, new FrameLayout.LayoutParams(-1, -2));
        box.addView(resultsScroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(4), dp(12), dp(4), dp(2));
        box.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FocusRingController.clipScrollContainers(resultsScroll);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(540) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(42);
            w.setAttributes(lp);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            searchSeq[0]++;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;

        Runnable runSearch = () -> {
            String q = cityInput.getText() == null ? "" : cityInput.getText().toString().trim();
            if (q.isEmpty()) {
                cityInput.requestFocus();
                return;
            }
            int seq = ++searchSeq[0];
            resultsList.removeAllViews();
            resultsScroll.setVisibility(View.GONE);
            statusTv.setText(R.string.fs_weather_searching);
            statusTv.setVisibility(View.VISIBLE);
            AmbientWeather.searchPlaces(q, places -> {
                if (seq != searchSeq[0] || !dlg.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                if (places == null) {
                    statusTv.setText(R.string.fs_weather_search_error);
                    statusTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (places.isEmpty()) {
                    statusTv.setText(R.string.fs_weather_no_results);
                    statusTv.setVisibility(View.VISIBLE);
                    return;
                }
                statusTv.setVisibility(View.GONE);
                resultsList.removeAllViews();
                for (int i = 0; i < places.size(); i++) {
                    final AmbientWeather.Place p = places.get(i);
                    LinearLayout item = new LinearLayout(activity);
                    item.setOrientation(LinearLayout.HORIZONTAL);
                    item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setFocusable(true);
                    item.setFocusableInTouchMode(true);
                    item.setClickable(true);
                    item.setPadding(dp(14), dp(10), dp(14), dp(10));
                    item.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 12f, 0xFF38BDF8));

                    TextView nameTv = new TextView(activity);
                    nameTv.setText(p.displayLabel());
                    nameTv.setTextColor(ExpressiveGlass.adaptivePrimaryTextColor());
                    nameTv.setTextSize(14.5f);
                    nameTv.setSingleLine(true);
                    nameTv.setEllipsize(TextUtils.TruncateAt.END);
                    nameTv.setTypeface(UiFont.family(nameTv.getContext(), "sans-serif-medium", R.string.font_medium));
                    item.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1f));

                    TextView coordsTv = new TextView(activity);
                    coordsTv.setText(p.latString() + ", " + p.lonString());
                    coordsTv.setTextColor(ExpressiveGlass.adaptiveSecondaryTextColor());
                    coordsTv.setTextSize(11.5f);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
                    cLp.leftMargin = dp(10);
                    item.addView(coordsTv, cLp);

                    item.setOnClickListener(v -> {
                        FeaturePrefs.setWeatherLocation(activity, p.name, p.latString(), p.lonString());
                        AmbientWeather.clearCache(activity);
                        Toast.makeText(activity,
                                activity.getString(R.string.fs_weather_saved_toast, p.name),
                                Toast.LENGTH_SHORT).show();
                        refresh();
                        animateClose.run();
                    });
                    Motion.attachPillFocus(item, 1.018f, 1f, density, reduce);
                    FocusRingController.configure(item, 1.018f, 1f, 12f, 0xFF38BDF8);

                    LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, -2);
                    if (i > 0) iLp.topMargin = dp(6);
                    resultsList.addView(item, iLp);
                }
                resultsScroll.setVisibility(View.VISIBLE);
                if (resultsList.getChildCount() > 0) resultsList.getChildAt(0).requestFocus();
            });
        };

        searchBtn.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.04f : 1f, reduce);
            runSearch.run();
        });
        cityInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_UP)) {
                runSearch.run();
                return true;
            }
            return false;
        });

        LinearLayout syncRow = new LinearLayout(activity);
        syncRow.setOrientation(LinearLayout.HORIZONTAL);
        syncRow.setGravity(Gravity.CENTER_VERTICAL);
        syncRow.setFocusable(true);
        syncRow.setFocusableInTouchMode(true);
        syncRow.setClickable(true);
        syncRow.setPadding(dp(14), dp(11), dp(14), dp(11));
        syncRow.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));
        TextView syncLbl = new TextView(activity);
        syncLbl.setText(R.string.fs_weather_sync_addon);
        syncLbl.setTextColor(Color.WHITE);
        syncLbl.setTextSize(14.5f);
        syncLbl.setTypeface(UiFont.family(syncLbl.getContext(), "sans-serif-medium", R.string.font_medium));
        syncRow.addView(syncLbl, new LinearLayout.LayoutParams(0, -2, 1f));
        syncRow.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
            AmbientWeather.runAsync(() -> {
                String synced = FeaturePrefs.syncFromWeatherAddon(activity);
                main.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (synced != null && !synced.isEmpty()) {
                        FeaturePrefs.clearWeatherLocationOverride(activity, false);
                        AmbientWeather.clearCache(activity);
                        Toast.makeText(activity,
                                activity.getString(R.string.fs_weather_synced_toast, synced),
                                Toast.LENGTH_SHORT).show();
                        refresh();
                        animateClose.run();
                    } else {
                        Toast.makeText(activity, R.string.fs_weather_addon_empty, Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
        Motion.attachPillFocus(syncRow, 1.018f, 1f, density, reduce);
        FocusRingController.configure(syncRow, 1.018f, 1f, 14f, 0);
        actions.addView(syncRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout resetRow = new LinearLayout(activity);
        resetRow.setOrientation(LinearLayout.HORIZONTAL);
        resetRow.setGravity(Gravity.CENTER_VERTICAL);
        resetRow.setFocusable(true);
        resetRow.setFocusableInTouchMode(true);
        resetRow.setClickable(true);
        resetRow.setPadding(dp(14), dp(11), dp(14), dp(11));
        resetRow.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFFF87171));
        TextView resetLbl = new TextView(activity);
        resetLbl.setText(R.string.fs_weather_reset);
        resetLbl.setTextColor(0xFFFCA5A5);
        resetLbl.setTextSize(14.5f);
        resetLbl.setTypeface(UiFont.family(resetLbl.getContext(), "sans-serif-medium", R.string.font_medium));
        resetRow.addView(resetLbl, new LinearLayout.LayoutParams(0, -2, 1f));
        resetRow.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reduce);
            FeaturePrefs.clearWeatherLocationOverride(activity, true);
            AmbientWeather.clearCache(activity);
            String defCity = FeaturePrefs.weatherCity(activity);
            Toast.makeText(activity,
                    activity.getString(R.string.fs_weather_saved_toast, defCity),
                    Toast.LENGTH_SHORT).show();
            refresh();
            animateClose.run();
        });
        Motion.attachPillFocus(resetRow, 1.018f, 1f, density, reduce);
        FocusRingController.configure(resetRow, 1.018f, 1f, 14f, 0);
        LinearLayout.LayoutParams rstLp = new LinearLayout.LayoutParams(-1, -2);
        rstLp.topMargin = dp(6);
        actions.addView(resetRow, rstLp);

        ExpressiveGlass.applyAdaptiveContentTheme(box);
        // Restore light/dark input text ink after adaptive theme pass so EditText hint stays subtle.
        cityInput.setTextColor(ExpressiveGlass.adaptivePrimaryTextColor());
        cityInput.setHintTextColor(ExpressiveGlass.adaptiveSecondaryTextColor());

        dlg.setOnDismissListener(d1 -> {
            searchSeq[0]++;
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        dlg.show();
        cityInput.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private String uiFontLabel(String key) {
        if (UiFont.INTER.equals(key)) return "Inter";
        if (UiFont.MANROPE.equals(key)) return "Manrope";
        if (UiFont.SYSTEM.equals(key)) return activity.getString(R.string.ui_font_system);
        if (UiFont.CUSTOM.equals(key)) {
            File custom = UiFont.customFontFile(activity);
            if (custom != null) {
                String name = FeaturePrefs.customFontName(activity);
                if (name.isEmpty()) name = custom.getName();
                return activity.getString(R.string.ui_font_custom) + " (" + name + ")";
            }
            return activity.getString(R.string.ui_font_custom);
        }
        return "Outfit";
    }

    private void showUiFontPicker() {
        dismissActiveDialog();
        final String currentKey = Config.load(activity).uiFont;
        final File customFile = UiFont.customFontFile(activity);
        final boolean hasCustom = customFile != null;
        String customName = FeaturePrefs.customFontName(activity);
        if (customName.isEmpty() && customFile != null) customName = customFile.getName();

        final String[] keys = {
                UiFont.OUTFIT,
                UiFont.INTER,
                UiFont.MANROPE,
                UiFont.SYSTEM,
                UiFont.CUSTOM
        };
        final String[] titles = {
                "Outfit",
                "Inter",
                "Manrope",
                activity.getString(R.string.ui_font_system),
                hasCustom ? (activity.getString(R.string.ui_font_custom) + " \u2022 " + customName)
                        : activity.getString(R.string.ui_font_custom)
        };
        final String[] subs = {
                activity.getString(R.string.ui_font_outfit_sub),
                activity.getString(R.string.ui_font_inter_sub),
                activity.getString(R.string.ui_font_manrope_sub),
                activity.getString(R.string.ui_font_system_sub),
                hasCustom ? activity.getString(R.string.ui_font_custom_sub_installed)
                        : activity.getString(R.string.ui_font_custom_sub_empty)
        };

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_ui_font_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(8), 0, dp(8), dp(10));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(436);
                int hMode = View.MeasureSpec.getMode(heightMeasureSpec);
                int hSize = View.MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (hMode == View.MeasureSpec.UNSPECIFIED || hSize > maxH)
                        ? View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
                        : heightMeasureSpec;
                super.onMeasure(widthMeasureSpec, bounded);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(scroll);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(6));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FocusRingController.clipScrollContainers(scroll);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(520) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(null);

        int focusIdx = 0;
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            boolean selected = key.equals(currentKey);
            if (selected) focusIdx = i;
            boolean canPreview = !UiFont.CUSTOM.equals(key) || hasCustom;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);
            row.setSelected(selected);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));

            LinearLayout col = new LinearLayout(activity);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView t = new TextView(activity);
            t.setText(titles[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(15.5f);
            if (canPreview) {
                t.setTypeface(UiFont.preview(activity, key, R.string.font_medium));
                t.setTag(R.id.ui_font_preview_locked, Boolean.TRUE);
            } else {
                t.setTypeface(UiFont.family(t.getContext(), "sans-serif-medium", R.string.font_medium));
            }
            col.addView(t);

            TextView sub = new TextView(activity);
            sub.setText(subs[i]);
            sub.setTextColor(0xA6FFFFFF);
            sub.setTextSize(12f);
            if (canPreview) {
                sub.setTypeface(UiFont.preview(activity, key, R.string.font_regular));
                sub.setTag(R.id.ui_font_preview_locked, Boolean.TRUE);
            }
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = dp(2);
            col.addView(sub, sLp);

            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            if (canPreview) {
                TextView sample = new TextView(activity);
                sample.setText("12:45");
                sample.setTextColor(0xCCFFFFFF);
                sample.setTextSize(17f);
                sample.setTypeface(UiFont.preview(activity, key, R.string.font_light));
                sample.setTag(R.id.ui_font_preview_locked, Boolean.TRUE);
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-2, -2);
                spLp.leftMargin = dp(10);
                row.addView(sample, spLp);
            }

            if (selected) {
                TextView check = new TextView(activity);
                check.setText("\u2713");
                check.setTextColor(0xFF38BDF8);
                check.setTextSize(16f);
                check.setTypeface(UiFont.family(check.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(-2, -2);
                ckLp.leftMargin = dp(10);
                row.addView(check, ckLp);
            }

            row.setOnClickListener(v -> {
                if (UiFont.CUSTOM.equals(key) && !hasCustom) {
                    animateClose.accept(this::openQrSetupDialog);
                    return;
                }
                FeaturePrefs.setUiFontOverride(activity, key);
                Config.invalidateCache();
                UiFont.remember(Config.load(activity).uiFont);
                onPreferenceChanged.run();
                MainActivity.requestGracefulReload(activity, false);
                LauncherSettingsActivity.refreshFontIfOpen();
                refresh();
                animateClose.accept(null);
            });
            Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
            FocusRingController.configure(row, 1.018f, 1f, 14f, selected ? 0xFF38BDF8 : 0);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rLp.topMargin = dp(6);
            rows.addView(row, rLp);
        }

        if (hasCustom) {
            LinearLayout qrRow = new LinearLayout(activity);
            qrRow.setOrientation(LinearLayout.HORIZONTAL);
            qrRow.setGravity(Gravity.CENTER_VERTICAL);
            qrRow.setFocusable(true);
            qrRow.setFocusableInTouchMode(true);
            qrRow.setClickable(true);
            qrRow.setPadding(dp(14), dp(10), dp(14), dp(10));
            qrRow.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF38BDF8));

            TextView qrLabel = new TextView(activity);
            qrLabel.setText(R.string.ui_font_upload_qr);
            qrLabel.setTextColor(Color.WHITE);
            qrLabel.setTextSize(14f);
            qrLabel.setTypeface(UiFont.family(qrLabel.getContext(), "sans-serif-medium", R.string.font_medium));
            qrRow.addView(qrLabel, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView qrTag = new TextView(activity);
            qrTag.setText("QR");
            qrTag.setTextColor(0xFF38BDF8);
            qrTag.setTextSize(13f);
            qrTag.setTypeface(UiFont.family(qrTag.getContext(), "sans-serif-medium", R.string.font_medium));
            qrRow.addView(qrTag, new LinearLayout.LayoutParams(-2, -2));

            qrRow.setOnClickListener(v -> animateClose.accept(this::openQrSetupDialog));
            Motion.attachPillFocus(qrRow, 1.018f, 1f, density, reduce);
            FocusRingController.configure(qrRow, 1.018f, 1f, 14f, 0);

            LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(-1, -2);
            qrLp.topMargin = dp(10);
            rows.addView(qrRow, qrLp);
        }
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        dlg.show();
        if (focusIdx < rows.getChildCount()) rows.getChildAt(focusIdx).requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private String glassMaterialLabel(String key) {
        if (FeaturePrefs.GLASS_OBSIDIAN.equals(key)) return activity.getString(R.string.glass_style_obsidian);
        if (FeaturePrefs.GLASS_FROST.equals(key)) return activity.getString(R.string.glass_style_frost);
        if (FeaturePrefs.GLASS_CLEAR.equals(key)) return activity.getString(R.string.glass_style_clear);
        if (FeaturePrefs.GLASS_LIQUID.equals(key)) return activity.getString(R.string.glass_style_liquid);
        if (FeaturePrefs.GLASS_CHROMATIC.equals(key)) return activity.getString(R.string.glass_style_chromatic);
        if (FeaturePrefs.GLASS_AUTO.equals(key)) return activity.getString(R.string.glass_style_auto);
        return activity.getString(R.string.glass_style_tonal);
    }

    private void showGlassStylePicker() {
        dismissActiveDialog();
        final String[] keys = {
                FeaturePrefs.GLASS_TONAL,
                FeaturePrefs.GLASS_OBSIDIAN,
                FeaturePrefs.GLASS_FROST,
                FeaturePrefs.GLASS_CLEAR,
                FeaturePrefs.GLASS_LIQUID,
                FeaturePrefs.GLASS_CHROMATIC,
                FeaturePrefs.GLASS_AUTO
        };
        final int[] titles = {
                R.string.glass_style_tonal,
                R.string.glass_style_obsidian,
                R.string.glass_style_frost,
                R.string.glass_style_clear,
                R.string.glass_style_liquid,
                R.string.glass_style_chromatic,
                R.string.glass_style_auto
        };
        final int[] subs = {
                R.string.glass_style_tonal_sub,
                R.string.glass_style_obsidian_sub,
                R.string.glass_style_frost_sub,
                R.string.glass_style_clear_sub,
                R.string.glass_style_liquid_sub,
                R.string.glass_style_chromatic_sub,
                R.string.glass_style_auto_sub
        };
        String currentKey = FeaturePrefs.glassMaterial(activity);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_glass_material_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(8), 0, dp(8), dp(10));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(436);
                int hMode = View.MeasureSpec.getMode(heightMeasureSpec);
                int hSize = View.MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (hMode == View.MeasureSpec.UNSPECIFIED || hSize > maxH)
                        ? View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
                        : heightMeasureSpec;
                super.onMeasure(widthMeasureSpec, bounded);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FocusRingController.clipScrollContainers(scroll);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(4), dp(2), dp(4), dp(4));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FocusRingController.clipScrollContainers(scroll);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(500) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(null);

        int focusIdx = 0;
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            boolean selected = key.equals(currentKey);
            if (selected) focusIdx = i;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);
            row.setSelected(selected);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, 0xFF4ADE80));

            LinearLayout col = new LinearLayout(activity);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView t = new TextView(activity);
            t.setText(titles[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(15f);
            t.setTypeface(UiFont.family(t.getContext(), "sans-serif-medium", R.string.font_medium));
            col.addView(t);

            TextView sub = new TextView(activity);
            sub.setText(subs[i]);
            sub.setTextColor(0xA6FFFFFF);
            sub.setTextSize(12f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = dp(2);
            col.addView(sub, sLp);

            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            if (selected) {
                TextView check = new TextView(activity);
                check.setText("\u2713");
                check.setTextColor(0xFF4ADE80);
                check.setTextSize(16f);
                check.setTypeface(UiFont.family(check.getContext(), "sans-serif-medium", R.string.font_medium));
                LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(-2, -2);
                ckLp.leftMargin = dp(10);
                row.addView(check, ckLp);
            }

            row.setOnClickListener(v -> animateClose.accept(() -> {
                MainActivity.applyGlassMaterialPreference(key);
                refresh();
            }));
            Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
            FocusRingController.configure(row, 1.018f, 1f, 14f, selected ? 0xFF4ADE80 : 0);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rLp.topMargin = dp(6);
            rows.addView(row, rLp);
        }
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        if (focusIdx < rows.getChildCount()) rows.getChildAt(focusIdx).requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void handleHomeRedirectClick() {
        boolean currentlyOn = FeaturePrefs.isHomeRedirectEnabled(activity);
        if (!currentlyOn) {
            FeaturePrefs.setHomeRedirectEnabled(activity, true);
            HomeKeyService.reloadConfig();
            refresh();
            if (!HomeKeyService.isServiceRunning()) {
                showHomeRedirectAccessibilityPrompt();
            }
            return;
        }
        if (!HomeKeyService.isServiceRunning()) {
            showHomeRedirectAccessibilityPrompt();
            return;
        }
        FeaturePrefs.setHomeRedirectEnabled(activity, false);
        HomeKeyService.reloadConfig();
        refresh();
    }

    private void showHomeRedirectAccessibilityPrompt() {
        showConfirmDialog(
                R.string.fs_home_redirect_dialog_title,
                R.string.fs_home_redirect_dialog_msg,
                R.string.rm_open_a11y,
                0xFF38BDF8,
                () -> {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception ignored) {
                        Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void confirmSetDefaultLauncher() {
        showConfirmDialog(
                R.string.fs_set_default_confirm_title,
                R.string.fs_set_default_confirm_msg,
                R.string.fs_set_default_ok,
                0xFF38BDF8,
                () -> {
                    Toast.makeText(activity, R.string.adb_connecting, Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        LocalAdbClient.DefaultHomeResult res = null;
                        String err = null;
                        try {
                            res = LocalAdbClient.setAsDefaultLauncher(activity, () -> main.post(() ->
                                    Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
                        } catch (Exception e) {
                            err = e.getMessage();
                        }
                        final LocalAdbClient.DefaultHomeResult fRes = res;
                        final String fErr = err;
                        main.post(() -> {
                            if (fErr != null) {
                                Toast.makeText(activity, fErr, Toast.LENGTH_LONG).show();
                            } else if (fRes == LocalAdbClient.DefaultHomeResult.ALREADY_DEFAULT) {
                                Toast.makeText(activity, R.string.fs_set_default_already, Toast.LENGTH_LONG).show();
                            } else if (fRes == LocalAdbClient.DefaultHomeResult.WIFI_OWNED_BY_SETUPWRAITH) {
                                Toast.makeText(activity, R.string.fs_set_default_wifi_trap, Toast.LENGTH_LONG).show();
                            } else if (fRes == LocalAdbClient.DefaultHomeResult.BLOCKED_USE_ACCESSIBILITY) {
                                Toast.makeText(activity, R.string.fs_set_default_blocked, Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(activity, R.string.fs_set_default_done, Toast.LENGTH_LONG).show();
                            }
                            refresh();
                        });
                    }, "adb-set-default-home").start();
                });
    }

    private void confirmRestoreStockLauncher() {
        showConfirmDialog(
                R.string.fs_restore_confirm_title,
                R.string.fs_restore_confirm_msg,
                R.string.fs_restore_ok,
                0xFFEF4444,
                () -> {
                    Toast.makeText(activity, R.string.adb_connecting, Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        String err = null;
                        try {
                            LocalAdbClient.restoreStockLauncher(activity, () -> main.post(() ->
                                    Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
                        } catch (Exception e) {
                            err = e.getMessage();
                        }
                        final String fErr = err;
                        main.post(() -> {
                            Toast.makeText(activity,
                                    fErr != null ? fErr : activity.getString(R.string.fs_restore_done),
                                    Toast.LENGTH_LONG).show();
                            refresh();
                        });
                    }, "adb-restore-stock").start();
                });
    }

    private void showConfirmDialog(int titleRes, int msgRes, int okRes, int okAccent, Runnable onConfirm) {
        dismissActiveDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(24), dp(20), dp(24), dp(18));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(titleRes);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title);

        TextView msg = new TextView(activity);
        msg.setText(msgRes);
        msg.setTextColor(0xD0DCE8F8);
        msg.setTextSize(14f);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
        mLp.topMargin = dp(8);
        mLp.bottomMargin = dp(18);
        box.addView(msg, mLp);

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);

        TextView cancel = makeDialogBtn(R.string.fs_cancel, 0);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.rightMargin = dp(10);
        buttons.addView(cancel, cLp);

        TextView confirm = makeDialogBtn(okRes, okAccent);
        buttons.addView(confirm);
        box.addView(buttons);
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(480) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(null);

        cancel.setOnClickListener(v -> dismissRunner[0].run());
        confirm.setOnClickListener(v -> animateClose.accept(onConfirm));

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        cancel.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    /** Adds a selectable media file row paired with a right-side red delete (×) button for D-pad / pointer use. */
    private void addMediaFileRow(LinearLayout rows, List<View> actionViews, String label,
                                 Runnable onSelect, Runnable onDelete) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14.5f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setPadding(dp(15), dp(11), dp(15), dp(11));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
        tv.setOnClickListener(v -> onSelect.run());
        if (animations) {
            Motion.attachPillFocus(tv, 1.015f, 1f, density, reducedMotion);
            FocusRingController.configure(tv, 1.015f, 1f, 14f, 0);
        }
        wrap.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView delBtn = new TextView(activity);
        delBtn.setText("\u00D7");
        delBtn.setContentDescription(activity.getString(R.string.fs_media_delete_btn));
        delBtn.setTextColor(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[0]},
                new int[]{Color.WHITE, 0xFFFCA5A5}));
        delBtn.setTextSize(18f);
        delBtn.setTypeface(UiFont.family(delBtn.getContext(), "sans-serif-medium", R.string.font_medium));
        delBtn.setGravity(Gravity.CENTER);
        delBtn.setIncludeFontPadding(false);
        delBtn.setFocusable(true);
        delBtn.setFocusableInTouchMode(true);
        delBtn.setClickable(true);
        delBtn.setBackground(ExpressiveGlass.makeAdaptiveTileBg(density, 14f, 0xFFEF4444));
        delBtn.setOnClickListener(v -> onDelete.run());
        if (animations) {
            Motion.attachPillFocus(delBtn, 1.04f, 1f, density, reducedMotion);
            FocusRingController.configure(delBtn, 1.04f, 1f, 14f, 0xFFEF4444);
        }
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(44), -1);
        delLp.setMarginStart(dp(8));
        wrap.addView(delBtn, delLp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = rows.getChildCount() == 0 ? 0 : dp(7);
        rows.addView(wrap, rowLp);
        actionViews.add(tv);
    }

    /** Opens a stacked Layer-4 confirmation modal above an existing Layer-3 dialog with proper parent blur & refraction. */
    private void showConfirmStacked(@Nullable ViewGroup parentBox, String titleText, String msgText,
                                    int okRes, int okAccent, Runnable onConfirm) {
        if (stackedDialog != null) {
            try { stackedDialog.dismiss(); } catch (Exception ignored) { }
            stackedDialog = null;
        }
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(24), dp(20), dp(24), dp(18));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title);

        TextView msg = new TextView(activity);
        msg.setText(msgText);
        msg.setTextColor(0xD0DCE8F8);
        msg.setTextSize(14f);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
        mLp.topMargin = dp(8);
        mLp.bottomMargin = dp(18);
        box.addView(msg, mLp);

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);

        TextView cancel = makeDialogBtn(R.string.fs_cancel, 0);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.setMarginEnd(dp(10));
        buttons.addView(cancel, cLp);

        TextView confirm = makeDialogBtn(okRes, okAccent);
        buttons.addView(confirm);
        box.addView(buttons);
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, parentBox != null ? 0f : 0.35f);
            w.setLayout(dp(460) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Consumer<Runnable> animateClose = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (parentBox != null) {
                ExpressiveGlass.animatePanelContentBlur(parentBox, null, density, false, reduce);
            }
            if (!dlg.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateClose.accept(null);

        cancel.setOnClickListener(v -> dismissRunner[0].run());
        confirm.setOnClickListener(v -> animateClose.accept(onConfirm));

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (stackedDialog == dlg) {
                stackedDialog = null;
                if (stackedParentBox == parentBox && parentBox != null) {
                    ExpressiveGlass.animatePanelContentBlur(parentBox, null, density, false, reduce);
                    stackedParentBox = null;
                }
            }
        });
        stackedDialog = dlg;
        stackedParentBox = parentBox;

        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(60f * density);
        }
        dlg.show();
        cancel.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (stackedDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (parentBox != null) {
                ExpressiveGlass.animatePanelContentBlur(parentBox, null, density, true, reduce);
            }
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private TextView makeDialogBtn(int textRes, int accentColor) {
        TextView tv = new TextView(activity);
        tv.setText(textRes);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14.5f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setMinHeight(dp(40));
        tv.setMinWidth(dp(72));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(ExpressiveGlass.makeAdaptiveTileBg(density, 16f, accentColor));
        tv.setPadding(dp(22), dp(9), dp(22), dp(11));
        Motion.attachPillFocus(tv, 1.06f, 1.5f, density, reducedMotion || !animations);
        FocusRingController.configure(tv, 1.06f, 1.5f, 16f, accentColor);
        return tv;
    }

    private String refractQualitySummary() {
        android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int tier = FeaturePrefs.refractResolutionTier(activity);
        int w = ExpressiveGlass.aerialSampleWidthForTier(tier, dm.widthPixels, dm.heightPixels);
        int h = ExpressiveGlass.aerialSampleHeightForTier(tier, dm.widthPixels, dm.heightPixels);
        return w + "\u00D7" + h + " \u00B7 "
                + FeaturePrefs.refractHomeHz(activity) + "/"
                + FeaturePrefs.refractModalHz(activity) + "/"
                + FeaturePrefs.refractBehindHz(activity) + "/"
                + FeaturePrefs.refractBasicHz(activity) + " Hz";
    }

    /** Frosted-glass dialog with D-pad Left/Right sliders tuning live refraction resolution & refresh rates. */
    private void showRefractionQualityDialog() {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(14), dp(22), dp(14));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_refract_quality);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19.5f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(3));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(activity);
        hint.setText(R.string.fs_refract_quality_hint);
        hint.setTextColor(0xB3FFFFFF);
        hint.setTextSize(12f);
        hint.setPadding(dp(6), 0, dp(6), dp(8));
        box.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(4), dp(2), dp(4), dp(2));
        box.addView(rows, new LinearLayout.LayoutParams(-1, -2));

        final List<Runnable> sliderRefreshers = new ArrayList<>();
        Runnable applyLive = () -> {
            MainActivity.applyRefractQualityPreference(
                    FeaturePrefs.refractResolutionTier(activity),
                    FeaturePrefs.refractHomeHz(activity),
                    FeaturePrefs.refractModalHz(activity),
                    FeaturePrefs.refractBehindHz(activity),
                    FeaturePrefs.refractBasicHz(activity));
            for (Runnable r : sliderRefreshers) r.run();
            refresh();
        };

        final android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        final int[] resIndices = {0, 1, 2, 3, 4, 5, 6};
        final int[] resLabelRes = {
                R.string.fs_refract_res_low,
                R.string.fs_refract_res_balanced,
                R.string.fs_refract_res_high,
                R.string.fs_refract_res_ultra
        };
        View firstSlider = addQualitySliderRow(rows, R.string.fs_refract_res_label, resIndices,
                () -> FeaturePrefs.refractResolutionTier(activity),
                idx -> {
                    int w = ExpressiveGlass.aerialSampleWidthForTier(idx, dm.widthPixels, dm.heightPixels);
                    int h = ExpressiveGlass.aerialSampleHeightForTier(idx, dm.widthPixels, dm.heightPixels);
                    String name;
                    if (idx < resLabelRes.length) {
                        name = activity.getString(resLabelRes[idx]);
                    } else if (idx == 4) {
                        name = "qHD";
                    } else if (idx == 5) {
                        name = "HD";
                    } else {
                        name = activity.getString(R.string.fs_refract_res_native);
                    }
                    return name + " (" + w + "\u00D7" + h + ")";
                },
                val -> {
                    FeaturePrefs.setRefractResolutionTier(activity, val);
                    applyLive.run();
                }, sliderRefreshers);

        addQualitySliderRow(rows, R.string.fs_refract_hz_home_label, ExpressiveGlass.REFRACT_HZ_HOME_STEPS,
                () -> ExpressiveGlass.stepIndex(FeaturePrefs.refractHomeHz(activity), ExpressiveGlass.REFRACT_HZ_HOME_STEPS),
                idx -> ExpressiveGlass.REFRACT_HZ_HOME_STEPS[idx] + " Hz",
                val -> {
                    FeaturePrefs.setRefractHomeHz(activity, val);
                    applyLive.run();
                }, sliderRefreshers);

        addQualitySliderRow(rows, R.string.fs_refract_hz_modals_label, ExpressiveGlass.REFRACT_HZ_MODALS_STEPS,
                () -> ExpressiveGlass.stepIndex(FeaturePrefs.refractModalHz(activity), ExpressiveGlass.REFRACT_HZ_MODALS_STEPS),
                idx -> ExpressiveGlass.REFRACT_HZ_MODALS_STEPS[idx] + " Hz",
                val -> {
                    FeaturePrefs.setRefractModalHz(activity, val);
                    applyLive.run();
                }, sliderRefreshers);

        addQualitySliderRow(rows, R.string.fs_refract_hz_behind_label, ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS,
                () -> ExpressiveGlass.stepIndex(FeaturePrefs.refractBehindHz(activity), ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS),
                idx -> {
                    int hz = ExpressiveGlass.REFRACT_HZ_BEHIND_STEPS[idx];
                    return hz <= 0 ? activity.getString(R.string.fs_refract_paused) : (hz + " Hz");
                },
                val -> {
                    FeaturePrefs.setRefractBehindHz(activity, val);
                    applyLive.run();
                }, sliderRefreshers);

        addQualitySliderRow(rows, R.string.fs_refract_hz_basic_label, ExpressiveGlass.REFRACT_HZ_BASIC_STEPS,
                () -> ExpressiveGlass.stepIndex(FeaturePrefs.refractBasicHz(activity), ExpressiveGlass.REFRACT_HZ_BASIC_STEPS),
                idx -> ExpressiveGlass.REFRACT_HZ_BASIC_STEPS[idx] + " Hz",
                val -> {
                    FeaturePrefs.setRefractBasicHz(activity, val);
                    applyLive.run();
                }, sliderRefreshers);

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btnBar.setClipChildren(false);
        btnBar.setClipToPadding(false);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(-1, -2);
        bbLp.topMargin = dp(8);
        box.addView(btnBar, bbLp);

        TextView resetBtn = makeDialogBtn(R.string.fs_refract_reset, 0);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(-2, -2);
        rbLp.setMarginEnd(dp(10));
        btnBar.addView(resetBtn, rbLp);

        TextView doneBtn = makeDialogBtn(android.R.string.ok, 0xFF38BDF8);
        btnBar.addView(doneBtn, new LinearLayout.LayoutParams(-2, -2));

        ExpressiveGlass.applyAdaptiveContentTheme(box);
        for (Runnable r : sliderRefreshers) r.run();

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(600) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;

        resetBtn.setOnClickListener(v -> {
            FeaturePrefs.resetRefractQualityDefaults(activity);
            applyLive.run();
        });
        doneBtn.setOnClickListener(v -> animateClose.run());

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        if (firstSlider != null) firstSlider.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private View addQualitySliderRow(LinearLayout parent, int titleRes, int[] steps,
                                     java.util.function.IntSupplier currentIndexSupplier,
                                     java.util.function.IntFunction<String> labelFormatter,
                                     java.util.function.IntConsumer onValueSelected,
                                     List<Runnable> sliderRefreshers) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(8), dp(14), dp(8));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(top, new LinearLayout.LayoutParams(-1, -2));

        TextView nameTv = new TextView(activity);
        nameTv.setText(titleRes);
        nameTv.setTextColor(Color.WHITE);
        nameTv.setTextSize(14.5f);
        nameTv.setTypeface(UiFont.family(nameTv.getContext(), "sans-serif-medium", R.string.font_medium));
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView valTv = new TextView(activity);
        valTv.setTextColor(0xFF7DD3FC);
        valTv.setTextSize(13.5f);
        valTv.setTypeface(UiFont.family(valTv.getContext(), "sans-serif-medium", R.string.font_medium));
        valTv.setSingleLine(true);
        valTv.setPadding(dp(10), 0, 0, 0);
        top.addView(valTv, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout trackRow = new LinearLayout(activity);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        trackRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, -2);
        trLp.topMargin = dp(5);
        row.addView(trackRow, trLp);

        TextView leftArrow = new TextView(activity);
        leftArrow.setText("\u25C0");
        leftArrow.setTextSize(10f);
        leftArrow.setPadding(0, 0, dp(8), 0);
        trackRow.addView(leftArrow, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout track = new LinearLayout(activity);
        track.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(ExpressiveGlass.isLightGlass() ? 0x260F172A : 0x2EFFFFFF);
        trackBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(4f * density));
        track.setBackground(trackBg);
        trackRow.addView(track, new LinearLayout.LayoutParams(0, dp(7), 1f));

        View fill = new View(activity);
        GradientDrawable fillBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                ExpressiveGlass.isLightGlass()
                        ? new int[]{0xFF0284C7, 0xFF0369A1}
                        : new int[]{0xFF38BDF8, 0xFFE0F2FE});
        fillBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(4f * density));
        fill.setBackground(fillBg);
        View rest = new View(activity);
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f));
        track.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f));

        TextView rightArrow = new TextView(activity);
        rightArrow.setText("\u25B6");
        rightArrow.setTextSize(10f);
        rightArrow.setPadding(dp(8), 0, 0, 0);
        trackRow.addView(rightArrow, new LinearLayout.LayoutParams(-2, -2));

        Runnable update = () -> {
            int idx = Math.max(0, Math.min(steps.length - 1, currentIndexSupplier.getAsInt()));
            valTv.setText(labelFormatter.apply(idx));
            float frac = steps.length <= 1 ? 1f
                    : (steps[0] == 0 && idx == 0 ? 0f : (0.06f + 0.94f * (idx / (float) (steps.length - 1))));
            ((LinearLayout.LayoutParams) fill.getLayoutParams()).weight = frac;
            ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = Math.max(0f, 1f - frac);
            fill.requestLayout();
            boolean light = ExpressiveGlass.isLightGlass();
            int onArrow = light ? 0xCC0F172A : 0xD9FFFFFF;
            int offArrow = light ? 0x380F172A : 0x38FFFFFF;
            leftArrow.setTextColor(idx > 0 ? onArrow : offArrow);
            rightArrow.setTextColor(idx < steps.length - 1 ? onArrow : offArrow);
            valTv.setTextColor(light ? 0xFF0369A1 : 0xFF7DD3FC);
        };
        sliderRefreshers.add(update);

        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int idx = currentIndexSupplier.getAsInt();
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (idx > 0) {
                    UiClickSound.playMove(activity);
                    onValueSelected.accept(steps[idx - 1]);
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (idx < steps.length - 1) {
                    UiClickSound.playMove(activity);
                    onValueSelected.accept(steps[idx + 1]);
                }
                return true;
            }
            return false;
        });
        row.setOnClickListener(v -> {
            int idx = currentIndexSupplier.getAsInt();
            int next = (idx + 1) % steps.length;
            Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
            onValueSelected.accept(steps[next]);
        });
        leftArrow.setOnClickListener(v -> {
            int idx = currentIndexSupplier.getAsInt();
            if (idx > 0) {
                UiClickSound.playMove(activity);
                onValueSelected.accept(steps[idx - 1]);
            }
        });
        rightArrow.setOnClickListener(v -> {
            int idx = currentIndexSupplier.getAsInt();
            if (idx < steps.length - 1) {
                UiClickSound.playMove(activity);
                onValueSelected.accept(steps[idx + 1]);
            }
        });
        PointerSupport.attachStepSlider(row, track, steps.length, currentIndexSupplier::getAsInt, nextIdx -> {
            UiClickSound.playMove(activity);
            onValueSelected.accept(steps[nextIdx]);
        });
        if (animations) {
            Motion.attachPillFocus(row, 1.018f, 1f, density, reducedMotion);
            FocusRingController.configure(row, 1.018f, 1f, 14f, 0);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = parent.getChildCount() == 0 ? dp(2) : dp(6);
        parent.addView(row, lp);
        return row;
    }

    private String defaultScreensaverSummary() {
        String active = LocalAdbClient.activeScreensaverLabel(activity);
        if (active != null && !active.isEmpty()) return active;
        return activity.getString(LocalAdbClient.isMatcherDefaultScreensaver(activity)
                ? R.string.fs_screensaver_active : R.string.fs_screensaver_set);
    }

    private String localVideosSummary() {
        String wpChoice = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        String target = FeaturePrefs.localVideoTarget(activity);
        if (FeaturePrefs.LOCAL_VIDEO_TARGET_OFF.equals(target)) {
            return activity.getString(R.string.cc_off);
        }
        boolean saverOnly = FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER.equals(target);
        boolean active = LocalVideoCatalog.isChoiceLocalVideo(wpChoice) || saverOnly;
        if (!active) return activity.getString(R.string.fs_local_videos_browse);
        String src = FeaturePrefs.localVideoSource(activity);
        String name;
        if (src.startsWith(LocalVideoCatalog.PREFIX_URI)) {
            name = LocalVideoCatalog.displayTitleForFileName(src.substring(LocalVideoCatalog.PREFIX_URI.length()));
        } else if (src.startsWith(LocalVideoCatalog.PREFIX_DIR)) {
            String dir = src.substring(LocalVideoCatalog.PREFIX_DIR.length());
            int slash = dir.lastIndexOf('/');
            name = slash >= 0 && slash < dir.length() - 1 ? dir.substring(slash + 1) : dir;
        } else {
            name = activity.getString(R.string.fs_local_videos_all_short);
        }
        return saverOnly
                ? activity.getString(R.string.fs_local_videos_target_screensaver) + " \u00B7 " + name
                : name;
    }

    private String localVideoTargetLabel(String target) {
        switch (FeaturePrefs.normalizeLocalVideoTarget(target)) {
            case FeaturePrefs.LOCAL_VIDEO_TARGET_HOME:
                return activity.getString(R.string.fs_local_videos_target_home);
            case FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER:
                return activity.getString(R.string.fs_local_videos_target_screensaver);
            case FeaturePrefs.LOCAL_VIDEO_TARGET_OFF:
                return activity.getString(R.string.cc_off);
            default:
                return activity.getString(R.string.fs_local_videos_target_both);
        }
    }

    void onVideoPermissionResult() {
        if (reopenLocalVideoAfterPerm) {
            reopenLocalVideoAfterPerm = false;
            main.post(this::openLocalVideoDialog);
        }
    }

    private String localPhotosSummary() {
        String wpChoice = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        boolean active = LocalPhotoCatalog.isChoiceLocalPhoto(wpChoice);
        if (!active) return activity.getString(R.string.fs_local_videos_browse);
        String src = FeaturePrefs.localPhotoSource(activity);
        if (src.startsWith(LocalPhotoCatalog.PREFIX_URI)) {
            return LocalPhotoCatalog.displayTitleForFileName(src.substring(LocalPhotoCatalog.PREFIX_URI.length()));
        }
        if (src.startsWith(LocalPhotoCatalog.PREFIX_DIR)) {
            String dir = src.substring(LocalPhotoCatalog.PREFIX_DIR.length());
            int slash = dir.lastIndexOf('/');
            return slash >= 0 && slash < dir.length() - 1 ? dir.substring(slash + 1) : dir;
        }
        return activity.getString(R.string.fs_local_photos_all_short);
    }

    private String localPhotoIntervalLabel(int minutes) {
        switch (FeaturePrefs.normalizeLocalPhotoInterval(minutes)) {
            case 0: return activity.getString(R.string.cc_off);
            case 5: return "5 min";
            case 15: return "15 min";
            case 30: return "30 min";
            case 60: return "1 h";
            case 180: return "3 h";
            case 1440: return "24 h";
            default: return "15 min";
        }
    }

    void onPhotoPermissionResult() {
        if (reopenLocalPhotoAfterPerm) {
            reopenLocalPhotoAfterPerm = false;
            main.post(this::openLocalPhotoDialog);
        }
    }

    void openLocalPhotoDialog() {
        final Context appCtx = activity.getApplicationContext();
        AmbientWeather.runAsync(() -> {
            List<LocalPhotoCatalog.PhotoEntry> scanned = LocalPhotoCatalog.scanAllPhotos(appCtx);
            main.post(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    showLocalPhotoDialogWithEntries(scanned);
                }
            });
        });
    }

    private void showLocalPhotoDialogWithEntries(List<LocalPhotoCatalog.PhotoEntry> allPhotos) {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;
        final boolean hasPerm = LocalPhotoCatalog.hasImagePermission(activity);
        final List<LocalPhotoCatalog.FolderGroup> folders = LocalPhotoCatalog.groupFolders(allPhotos);
        final String currentSource = FeaturePrefs.localPhotoSource(activity);
        final String wpChoice = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        final boolean isLocalActive = LocalPhotoCatalog.isChoiceLocalPhoto(wpChoice);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_local_photos);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView desc = new TextView(activity);
        desc.setText(R.string.fs_local_photos_desc);
        desc.setTextColor(0xB3FFFFFF);
        desc.setTextSize(12.5f);
        desc.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(12), dp(10), dp(12), dp(12));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        int mediaScrollH = Math.min(dp(286), Math.max(dp(150),
                activity.getResources().getDisplayMetrics().heightPixels - dp(254)));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, mediaScrollH));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];
        final List<View> actionViews = new ArrayList<>();

        java.util.function.BiConsumer<String, Runnable> addRow = (text, action) -> {
            TextView tv = new TextView(activity);
            tv.setText(text);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(14.5f);
            tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setPadding(dp(15), dp(11), dp(15), dp(11));
            tv.setFocusable(true);
            tv.setFocusableInTouchMode(true);
            tv.setClickable(true);
            tv.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
            tv.setOnClickListener(v -> action.run());
            if (animations) {
                Motion.attachPillFocus(tv, 1.015f, 1f, density, reducedMotion);
                FocusRingController.configure(tv, 1.015f, 1f, 14f, 0);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = rows.getChildCount() == 0 ? 0 : dp(7);
            rows.addView(tv, lp);
            actionViews.add(tv);
        };

        Runnable activateSource = () -> {
            activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(Config.WALLPAPER_CHOICE_KEY, LocalPhotoCatalog.CHOICE_LOCAL_PHOTO)
                    .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                    .apply();
            Config.invalidateCache();
            MainActivity.applyLiveWallpaperChoice();
            refresh();
        };

        if (!hasPerm) {
            addRow.accept(activity.getString(R.string.fs_local_photos_grant), () -> {
                reopenLocalPhotoAfterPerm = true;
                if (dismissRunner[0] != null) dismissRunner[0].run();
                activity.requestPermissions(new String[]{LocalPhotoCatalog.requiredImagePermission()}, REQ_PHOTO_PERMISSION);
            });
        }

        final int[] curInterval = {FeaturePrefs.localPhotoIntervalMinutes(activity)};
        final TextView[] intervalRowRef = new TextView[1];
        addRow.accept(activity.getString(R.string.fs_local_photos_interval, localPhotoIntervalLabel(curInterval[0])), () -> {
            curInterval[0] = FeaturePrefs.nextLocalPhotoIntervalMinutes(curInterval[0]);
            FeaturePrefs.setLocalPhotoIntervalMinutes(activity, curInterval[0]);
            Config.invalidateCache();
            if (isLocalActive) MainActivity.applyLiveWallpaperChoice();
            if (intervalRowRef[0] != null) {
                intervalRowRef[0].setText(activity.getString(
                        R.string.fs_local_photos_interval, localPhotoIntervalLabel(curInterval[0])));
            }
            refresh();
        });
        intervalRowRef[0] = (TextView) actionViews.get(actionViews.size() - 1);

        final boolean[] seqOrder = {FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL.equals(FeaturePrefs.localPhotoOrder(activity))};
        final TextView[] orderRowRef = new TextView[1];
        addRow.accept(activity.getString(R.string.fs_local_videos_order,
                activity.getString(seqOrder[0] ? R.string.fs_local_videos_sequential : R.string.fs_local_videos_shuffle)), () -> {
            seqOrder[0] = !seqOrder[0];
            String next = seqOrder[0] ? FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL : FeaturePrefs.LOCAL_VIDEO_ORDER_SHUFFLE;
            FeaturePrefs.setLocalPhotoOrder(activity, next);
            if (isLocalActive) MainActivity.applyLiveWallpaperChoice();
            if (orderRowRef[0] != null) {
                orderRowRef[0].setText(activity.getString(R.string.fs_local_videos_order,
                        activity.getString(seqOrder[0] ? R.string.fs_local_videos_sequential : R.string.fs_local_videos_shuffle)));
            }
            refresh();
        });
        orderRowRef[0] = (TextView) actionViews.get(actionViews.size() - 1);

        if (allPhotos.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(R.string.fs_local_photos_empty);
            empty.setTextColor(0xA6FFFFFF);
            empty.setTextSize(13f);
            empty.setPadding(dp(8), dp(14), dp(8), dp(8));
            rows.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        } else {
            String allPrefix = (isLocalActive && currentSource.isEmpty()) ? "\u2713  " : "";
            addRow.accept(allPrefix + activity.getString(R.string.fs_local_photos_all, allPhotos.size()), () -> {
                FeaturePrefs.setLocalPhotoSource(activity, "");
                activateSource.run();
                Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                if (dismissRunner[0] != null) dismissRunner[0].run();
            });

            if (folders.size() > 1) {
                for (LocalPhotoCatalog.FolderGroup fg : folders) {
                    String token = LocalPhotoCatalog.PREFIX_DIR + fg.folderKey;
                    String prefix = (isLocalActive && token.equals(currentSource)) ? "\u2713  " : "";
                    addRow.accept(prefix + fg.label + " (" + fg.count + ")", () -> {
                        FeaturePrefs.setLocalPhotoSource(activity, token);
                        activateSource.run();
                        Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                        if (dismissRunner[0] != null) dismissRunner[0].run();
                    });
                }
            }

            int maxFiles = Math.min(allPhotos.size(), 40);
            for (int i = 0; i < maxFiles; i++) {
                LocalPhotoCatalog.PhotoEntry pe = allPhotos.get(i);
                String token = LocalPhotoCatalog.PREFIX_URI + pe.uri;
                String prefix = (isLocalActive && token.equals(currentSource)) ? "\u2713  " : "";
                String suffix = pe.isRemovable ? "  [USB]" : "";
                addMediaFileRow(rows, actionViews, prefix + pe.title + suffix, () -> {
                    FeaturePrefs.setLocalPhotoSource(activity, token);
                    activateSource.run();
                    Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    if (dismissRunner[0] != null) dismissRunner[0].run();
                }, () -> showConfirmStacked(
                        box,
                        activity.getString(R.string.fs_media_delete_title),
                        activity.getString(R.string.fs_media_delete_body, pe.title),
                        R.string.fs_media_delete_btn,
                        0xFFEF4444,
                        () -> {
                            boolean ok = LocalPhotoCatalog.deletePhoto(activity, pe);
                            if (!ok) {
                                Toast.makeText(activity, R.string.fs_media_delete_failed, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (token.equals(FeaturePrefs.localPhotoSource(activity))) {
                                FeaturePrefs.setLocalPhotoSource(activity, "");
                            }
                            Toast.makeText(activity, R.string.fs_media_deleted_toast, Toast.LENGTH_SHORT).show();
                            final Context appCtx = activity.getApplicationContext();
                            AmbientWeather.runAsync(() -> {
                                List<LocalPhotoCatalog.PhotoEntry> remaining = LocalPhotoCatalog.scanAllPhotos(appCtx);
                                main.post(() -> {
                                    if (activity.isFinishing() || activity.isDestroyed()) return;
                                    if (isLocalActive) {
                                        if (remaining.isEmpty()) {
                                            activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                                                    .edit()
                                                    .remove(Config.WALLPAPER_CHOICE_KEY)
                                                    .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                                                    .apply();
                                        }
                                        Config.invalidateCache();
                                        MainActivity.applyLiveWallpaperChoice();
                                        refresh();
                                    }
                                    showLocalPhotoDialogWithEntries(remaining);
                                });
                            });
                        }));
            }
        }

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(-1, -2);
        bbLp.topMargin = dp(10);
        box.addView(btnBar, bbLp);
        TextView closeBtn = makeDialogBtn(R.string.close, 0);
        btnBar.addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));

        ExpressiveGlass.applyAdaptiveContentTheme(box);
        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(560) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;
        closeBtn.setOnClickListener(v -> animateClose.run());

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        if (!actionViews.isEmpty()) actionViews.get(0).requestFocus();
        else closeBtn.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    void openLocalVideoDialog() {
        final Context appCtx = activity.getApplicationContext();
        AmbientWeather.runAsync(() -> {
            List<LocalVideoCatalog.VideoEntry> scanned = LocalVideoCatalog.scanAllVideos(appCtx);
            main.post(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    showLocalVideoDialogWithEntries(scanned);
                }
            });
        });
    }

    private void showLocalVideoDialogWithEntries(List<LocalVideoCatalog.VideoEntry> allVideos) {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;
        final boolean hasPerm = LocalVideoCatalog.hasVideoPermission(activity);
        final List<LocalVideoCatalog.FolderGroup> folders = LocalVideoCatalog.groupFolders(allVideos);
        final String currentSource = FeaturePrefs.localVideoSource(activity);
        final String curTarget = FeaturePrefs.localVideoTarget(activity);
        final String wpChoice = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getString(Config.WALLPAPER_CHOICE_KEY, null);
        final boolean isLocalActive = !FeaturePrefs.LOCAL_VIDEO_TARGET_OFF.equals(curTarget)
                && (LocalVideoCatalog.isChoiceLocalVideo(wpChoice)
                        || FeaturePrefs.LOCAL_VIDEO_TARGET_SCREENSAVER.equals(curTarget));

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_local_videos);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView desc = new TextView(activity);
        desc.setText(R.string.fs_local_videos_desc);
        desc.setTextColor(0xB3FFFFFF);
        desc.setTextSize(12.5f);
        desc.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(12), dp(10), dp(12), dp(12));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        int mediaScrollH = Math.min(dp(286), Math.max(dp(150),
                activity.getResources().getDisplayMetrics().heightPixels - dp(254)));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, mediaScrollH));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];
        final List<View> actionViews = new ArrayList<>();

        java.util.function.BiConsumer<String, Runnable> addRow = (text, action) -> {
            TextView tv = new TextView(activity);
            tv.setText(text);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(14.5f);
            tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setPadding(dp(15), dp(11), dp(15), dp(11));
            tv.setFocusable(true);
            tv.setFocusableInTouchMode(true);
            tv.setClickable(true);
            tv.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
            tv.setOnClickListener(v -> action.run());
            if (animations) {
                Motion.attachPillFocus(tv, 1.015f, 1f, density, reducedMotion);
                FocusRingController.configure(tv, 1.015f, 1f, 14f, 0);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = rows.getChildCount() == 0 ? 0 : dp(7);
            rows.addView(tv, lp);
            actionViews.add(tv);
        };

        Runnable activateSource = () -> {
            String tNow = FeaturePrefs.localVideoTarget(activity);
            if (FeaturePrefs.LOCAL_VIDEO_TARGET_OFF.equals(tNow)) {
                tNow = FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH;
                FeaturePrefs.setLocalVideoTarget(activity, tNow);
            }
            SharedPreferences wpPrefs = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            if (FeaturePrefs.localVideoAppliesToHome(tNow)) {
                wpPrefs.edit()
                        .putString(Config.WALLPAPER_CHOICE_KEY, LocalVideoCatalog.CHOICE_LOCAL_VIDEO)
                        .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                        .apply();
                Config.invalidateCache();
                MainActivity.applyLiveWallpaperChoice();
                MainActivity.refreshHomeAerialQuality();
            } else if (LocalVideoCatalog.isChoiceLocalVideo(wpPrefs.getString(Config.WALLPAPER_CHOICE_KEY, null))) {
                wpPrefs.edit()
                        .remove(Config.WALLPAPER_CHOICE_KEY)
                        .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                        .apply();
                Config.invalidateCache();
                MainActivity.applyLiveWallpaperChoice();
            }
            refresh();
        };

        if (!hasPerm) {
            addRow.accept(activity.getString(R.string.fs_local_videos_grant), () -> {
                reopenLocalVideoAfterPerm = true;
                if (dismissRunner[0] != null) dismissRunner[0].run();
                activity.requestPermissions(new String[]{LocalVideoCatalog.requiredVideoPermission()}, REQ_VIDEO_PERMISSION);
            });
        }

        final boolean[] seqOrder = {FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL.equals(FeaturePrefs.localVideoOrder(activity))};
        final TextView[] orderRowRef = new TextView[1];
        addRow.accept(activity.getString(R.string.fs_local_videos_order,
                activity.getString(seqOrder[0] ? R.string.fs_local_videos_sequential : R.string.fs_local_videos_shuffle)), () -> {
            seqOrder[0] = !seqOrder[0];
            String next = seqOrder[0] ? FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL : FeaturePrefs.LOCAL_VIDEO_ORDER_SHUFFLE;
            FeaturePrefs.setLocalVideoOrder(activity, next);
            MainActivity.refreshHomeAerialQuality();
            if (orderRowRef[0] != null) {
                orderRowRef[0].setText(activity.getString(R.string.fs_local_videos_order,
                        activity.getString(seqOrder[0] ? R.string.fs_local_videos_sequential : R.string.fs_local_videos_shuffle)));
            }
            refresh();
        });
        orderRowRef[0] = (TextView) actionViews.get(actionViews.size() - 1);

        final String[] targetRef = {curTarget};
        final TextView[] targetRowRef = new TextView[1];
        addRow.accept(activity.getString(R.string.fs_local_videos_target, localVideoTargetLabel(targetRef[0])), () -> {
            String prevTarget = targetRef[0];
            String nextTarget = FeaturePrefs.nextLocalVideoTarget(prevTarget);
            targetRef[0] = nextTarget;
            FeaturePrefs.setLocalVideoTarget(activity, nextTarget);
            SharedPreferences wpPrefs = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            boolean homeWasLocal = LocalVideoCatalog.isChoiceLocalVideo(wpPrefs.getString(Config.WALLPAPER_CHOICE_KEY, null));
            if (!FeaturePrefs.localVideoAppliesToHome(nextTarget) && homeWasLocal) {
                wpPrefs.edit()
                        .remove(Config.WALLPAPER_CHOICE_KEY)
                        .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                        .apply();
                Config.invalidateCache();
                MainActivity.applyLiveWallpaperChoice();
            } else if (FeaturePrefs.localVideoAppliesToHome(nextTarget)
                    && FeaturePrefs.LOCAL_VIDEO_TARGET_OFF.equals(prevTarget)
                    && !allVideos.isEmpty()) {
                wpPrefs.edit()
                        .putString(Config.WALLPAPER_CHOICE_KEY, LocalVideoCatalog.CHOICE_LOCAL_VIDEO)
                        .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                        .apply();
                Config.invalidateCache();
                MainActivity.applyLiveWallpaperChoice();
                MainActivity.refreshHomeAerialQuality();
            }
            if (targetRowRef[0] != null) {
                targetRowRef[0].setText(activity.getString(
                        R.string.fs_local_videos_target, localVideoTargetLabel(nextTarget)));
            }
            refresh();
        });
        targetRowRef[0] = (TextView) actionViews.get(actionViews.size() - 1);

        if (allVideos.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(R.string.fs_local_videos_empty);
            empty.setTextColor(0xA6FFFFFF);
            empty.setTextSize(13f);
            empty.setPadding(dp(8), dp(14), dp(8), dp(8));
            rows.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        } else {
            String allPrefix = (isLocalActive && currentSource.isEmpty()) ? "\u2713  " : "";
            addRow.accept(allPrefix + activity.getString(R.string.fs_local_videos_all, allVideos.size()), () -> {
                FeaturePrefs.setLocalVideoSource(activity, "");
                activateSource.run();
                Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                if (dismissRunner[0] != null) dismissRunner[0].run();
            });

            if (folders.size() > 1) {
                for (LocalVideoCatalog.FolderGroup fg : folders) {
                    String token = LocalVideoCatalog.PREFIX_DIR + fg.folderKey;
                    String prefix = (isLocalActive && token.equals(currentSource)) ? "\u2713  " : "";
                    addRow.accept(prefix + fg.label + " (" + fg.count + ")", () -> {
                        FeaturePrefs.setLocalVideoSource(activity, token);
                        activateSource.run();
                        Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                        if (dismissRunner[0] != null) dismissRunner[0].run();
                    });
                }
            }

            int maxFiles = Math.min(allVideos.size(), 40);
            for (int i = 0; i < maxFiles; i++) {
                LocalVideoCatalog.VideoEntry ve = allVideos.get(i);
                String token = LocalVideoCatalog.PREFIX_URI + ve.uri;
                String prefix = (isLocalActive && token.equals(currentSource)) ? "\u2713  " : "";
                String suffix = ve.isRemovable ? "  [USB]" : "";
                addMediaFileRow(rows, actionViews, prefix + ve.title + suffix, () -> {
                    FeaturePrefs.setLocalVideoSource(activity, token);
                    activateSource.run();
                    Toast.makeText(activity, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    if (dismissRunner[0] != null) dismissRunner[0].run();
                }, () -> showConfirmStacked(
                        box,
                        activity.getString(R.string.fs_media_delete_title),
                        activity.getString(R.string.fs_media_delete_body, ve.title),
                        R.string.fs_media_delete_btn,
                        0xFFEF4444,
                        () -> {
                            boolean ok = LocalVideoCatalog.deleteVideo(activity, ve);
                            if (!ok) {
                                Toast.makeText(activity, R.string.fs_media_delete_failed, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (token.equals(FeaturePrefs.localVideoSource(activity))) {
                                FeaturePrefs.setLocalVideoSource(activity, "");
                            }
                            Toast.makeText(activity, R.string.fs_media_deleted_toast, Toast.LENGTH_SHORT).show();
                            final Context appCtx = activity.getApplicationContext();
                            AmbientWeather.runAsync(() -> {
                                List<LocalVideoCatalog.VideoEntry> remaining = LocalVideoCatalog.scanAllVideos(appCtx);
                                main.post(() -> {
                                    if (activity.isFinishing() || activity.isDestroyed()) return;
                                    if (isLocalActive) {
                                        SharedPreferences wpPrefs = activity.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
                                        if (remaining.isEmpty() && LocalVideoCatalog.isChoiceLocalVideo(
                                                wpPrefs.getString(Config.WALLPAPER_CHOICE_KEY, null))) {
                                            wpPrefs.edit()
                                                    .remove(Config.WALLPAPER_CHOICE_KEY)
                                                    .putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis())
                                                    .apply();
                                        }
                                        Config.invalidateCache();
                                        MainActivity.applyLiveWallpaperChoice();
                                        MainActivity.refreshHomeAerialQuality();
                                        refresh();
                                    }
                                    showLocalVideoDialogWithEntries(remaining);
                                });
                            });
                        }));
            }
        }

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(-1, -2);
        bbLp.topMargin = dp(10);
        box.addView(btnBar, bbLp);
        TextView closeBtn = makeDialogBtn(R.string.close, 0);
        btnBar.addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));

        ExpressiveGlass.applyAdaptiveContentTheme(box);
        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(560) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;
        closeBtn.setOnClickListener(v -> animateClose.run());

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        if (!actionViews.isEmpty()) actionViews.get(0).requestFocus();
        else closeBtn.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    /**
     * Universal DreamService picker: lets Android TV &amp; Google TV 14 users pick ANY installed screensaver
     * (Matcher, Google Ambient, Aerial Views, or a user's own custom DreamService app) and choose whether
     * manual triggers (Back / Control Center) launch the TV's selected system screensaver or always Matcher.
     */
    private void showScreensaverDefaultDialog() {
        dismissActiveDialog();
        final boolean reduce = reducedMotion || !animations;
        final String activeComp = LocalAdbClient.activeSystemScreensaverComponent(activity);
        final List<LocalAdbClient.ScreensaverOption> installed = LocalAdbClient.listInstalledScreensavers(activity);
        final boolean forceMatcher = FeaturePrefs.SAVER_LAUNCH_MATCHER.equals(FeaturePrefs.screensaverLaunchMode(activity));

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        ExpressiveGlass.applyPanelSurface(box, density, 24f, true, false);

        TextView title = new TextView(activity);
        title.setText(R.string.fs_default_screensaver);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setPadding(dp(6), 0, dp(6), dp(4));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView desc = new TextView(activity);
        desc.setText(R.string.fs_screensaver_desc);
        desc.setTextColor(0xB3FFFFFF);
        desc.setTextSize(13f);
        desc.setPadding(dp(6), 0, dp(6), dp(10));
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(12), dp(10), dp(12), dp(12));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        int screenCapH = Math.min(dp(286), Math.max(dp(150),
                activity.getResources().getDisplayMetrics().heightPixels - dp(254)));
        int listMaxH = Math.min(screenCapH, Math.max(dp(160), (installed.size() + 3) * dp(54)));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, listMaxH));

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int dialogPad = FocusRingController.wrapInsetPx(density);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        final List<View> actionViews = new ArrayList<>();
        java.util.function.BiConsumer<String, Runnable> addChoice = (labelText, action) -> {
            TextView tv = new TextView(activity);
            tv.setText(labelText);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(15f);
            tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setPadding(dp(16), dp(12), dp(16), dp(12));
            tv.setFocusable(true);
            tv.setFocusableInTouchMode(true);
            tv.setClickable(true);
            tv.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
            tv.setOnClickListener(v -> action.run());
            if (animations) {
                Motion.attachPillFocus(tv, 1.02f, 1f, density, reducedMotion);
                FocusRingController.configure(tv, 1.02f, 1f, 14f, 0);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = rows.getChildCount() == 0 ? 0 : dp(8);
            rows.addView(tv, lp);
            actionViews.add(tv);
        };

        // 1. Manual trigger behavior: Follow system screensaver (default) vs Always Matcher clock (in-place update, zero blur flicker)
        final boolean[] forceMatcherRef = {forceMatcher};
        final TextView[] modeRowRef = new TextView[1];
        addChoice.accept(activity.getString(R.string.fs_screensaver_launch_mode,
                activity.getString(forceMatcherRef[0]
                        ? R.string.fs_screensaver_mode_matcher : R.string.fs_screensaver_mode_system)), () -> {
            forceMatcherRef[0] = !forceMatcherRef[0];
            FeaturePrefs.setScreensaverLaunchMode(activity,
                    forceMatcherRef[0] ? FeaturePrefs.SAVER_LAUNCH_MATCHER : FeaturePrefs.SAVER_LAUNCH_SYSTEM);
            if (modeRowRef[0] != null) {
                modeRowRef[0].setText(activity.getString(R.string.fs_screensaver_launch_mode,
                        activity.getString(forceMatcherRef[0]
                                ? R.string.fs_screensaver_mode_matcher : R.string.fs_screensaver_mode_system)));
            }
            refresh();
        });
        modeRowRef[0] = (TextView) actionViews.get(actionViews.size() - 1);

        // 2. Every installed DreamService app on the TV (Matcher, Google Ambient, custom user apps, etc.)
        for (LocalAdbClient.ScreensaverOption opt : installed) {
            boolean isActive = LocalAdbClient.matchesScreensaverComponent(activeComp, opt.component);
            String prefix = isActive ? "\u2713  " : "";
            addChoice.accept(prefix + opt.label, () -> {
                if (dismissRunner[0] != null) dismissRunner[0].run();
                applyDefaultScreensaverComponentAsync(opt.component, opt.label);
            });
        }

        // 3. Fallback Android system Screen Saver settings shortcut (where supported)
        Intent sysDream = new Intent(Settings.ACTION_DREAM_SETTINGS);
        if (sysDream.resolveActivity(activity.getPackageManager()) != null) {
            addChoice.accept(activity.getString(R.string.fs_screensaver_open_system), () -> {
                if (dismissRunner[0] != null) dismissRunner[0].run();
                try {
                    activity.startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
                }
            });
        }

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(-1, -2);
        bbLp.topMargin = dp(12);
        box.addView(btnBar, bbLp);
        TextView closeBtn = makeDialogBtn(R.string.close, 0);
        btnBar.addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));

        ExpressiveGlass.applyAdaptiveContentTheme(box);

        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && dismissRunner[0] != null) {
                        dismissRunner[0].run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        keyHost.setClipChildren(false);
        keyHost.setClipToPadding(false);
        keyHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(keyHost);
        UiClickSound.attachFocusSound(keyHost);
        dlg.setContentView(keyHost);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setLayout(dp(560) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(0);
        }

        Runnable animateClose = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (onBlurParent != null) onBlurParent.accept(false);
            if (!dlg.isShowing()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dlg.isShowing()) dlg.dismiss();
            });
        };
        dismissRunner[0] = animateClose;
        closeBtn.setOnClickListener(v -> animateClose.run());

        dlg.setOnDismissListener(d1 -> {
            Motion.cancelPanelAnim(keyHost);
            if (activeDialog == dlg) activeDialog = null;
            if (onBlurParent != null) onBlurParent.accept(false);
        });

        activeDialog = dlg;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dlg.show();
        if (!actionViews.isEmpty()) actionViews.get(0).requestFocus();
        else closeBtn.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (activeDialog != dlg || !dlg.isShowing() || dismissing[0]
                    || activity.isFinishing() || activity.isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            if (onBlurParent != null) onBlurParent.accept(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void applyDefaultScreensaverComponentAsync(String component, String label) {
        new Thread(() -> {
            String err = null;
            try {
                LocalAdbClient.setSystemScreensaverComponent(activity, component, () -> main.post(() ->
                        Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fErr = err;
            main.post(() -> {
                if (fErr == null) {
                    Toast.makeText(activity,
                            activity.getString(R.string.fs_screensaver_selected_ok, label),
                            Toast.LENGTH_LONG).show();
                    refresh();
                } else {
                    Toast.makeText(activity, fErr, Toast.LENGTH_LONG).show();
                }
            });
        }, "adb-set-screensaver").start();
    }

    private int dp(int v) {
        return Math.round(v * density);
    }
}
