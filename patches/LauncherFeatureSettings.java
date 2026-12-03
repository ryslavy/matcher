package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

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

    private static final String[] REGIONS = {"CZ", "SK", "DE", "GB", "US"};

    private final Activity activity;
    private final LinearLayout container;
    private final float density;
    private final boolean animations;
    private final boolean reducedMotion;
    private final Runnable onPreferenceChanged;
    @Nullable private final Consumer<Boolean> onBlurParent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Runnable> refreshers = new ArrayList<>();
    private final List<View> actionRows = new ArrayList<>();
    @Nullable private Dialog activeDialog;

    LauncherFeatureSettings(Activity activity, LinearLayout container, float density,
                            boolean animations, boolean reducedMotion, Runnable onPreferenceChanged) {
        this(activity, container, density, animations, reducedMotion, onPreferenceChanged, null);
    }

    LauncherFeatureSettings(Activity activity, LinearLayout container, float density,
                            boolean animations, boolean reducedMotion, Runnable onPreferenceChanged,
                            @Nullable Consumer<Boolean> onBlurParent) {
        this.activity = activity;
        this.container = container;
        this.density = density;
        this.animations = animations;
        this.reducedMotion = reducedMotion;
        this.onPreferenceChanged = onPreferenceChanged;
        this.onBlurParent = onBlurParent;
        buildAll();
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
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Exception ignored) { }
            activeDialog = null;
        }
    }

    private void buildAll() {
        // ---- Section 1: Liquid Glass & Experience ----
        addSectionHeader(R.string.fs_sec_glass);
        addToggleRow(R.string.fs_liquid_clock,
                () -> FeaturePrefs.isLiquidClockEnabled(activity),
                v -> {
                    FeaturePrefs.setLiquidClockEnabled(activity, v);
                    onPreferenceChanged.run();
                });
        addToggleRow(R.string.fs_home_liquid,
                () -> FeaturePrefs.isHomeLiquidOpticsEnabled(activity),
                v -> {
                    FeaturePrefs.setHomeLiquidOpticsEnabled(activity, v);
                    ExpressiveGlass.setHomeLiquidOpticsEnabled(v);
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
        addToggleRow(R.string.fs_live_motion_refraction,
                () -> FeaturePrefs.isLiveMotionRefractionEnabled(activity),
                v -> {
                    FeaturePrefs.setLiveMotionRefractionEnabled(activity, v);
                    ExpressiveGlass.setLiveMotionRefractionEnabled(v);
                });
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
        addActionRow(R.string.fs_glass_material,
                () -> glassMaterialLabel(FeaturePrefs.glassMaterial(activity)),
                this::showGlassStylePicker);
        addActionRow(R.string.fs_remote_buttons, () -> {
            int count = FeaturePrefs.customRemoteMappings(activity).size();
            return count > 0 ? String.valueOf(count) : "+";
        }, () -> {
            dismissActiveDialog();
            activeDialog = RemoteMapperDialog.show(
                    activity, density, animations, reducedMotion, this::refresh, onBlurParent);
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
        addToggleRow(R.string.fs_oled_drift,
                () -> FeaturePrefs.isOledDriftEnabled(activity),
                v -> FeaturePrefs.setOledDriftEnabled(activity, v));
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

        // ---- Section 2: Content & Discovery ----
        addSectionHeader(R.string.fs_sec_content);
        addActionRow(R.string.fs_open_discover, () -> "", () -> {
            OverlayActivity.launch(activity, OverlayActivity.MODE_DISCOVER, true);
            activity.finish();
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
        addToggleRow(R.string.fs_watch_saver,
                () -> FeaturePrefs.watchFromScreensaver(activity),
                v -> FeaturePrefs.setWatchFromScreensaver(activity, v));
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

        // ---- Section 3: Smart Home, Photos & Phone Setup ----
        addSectionHeader(R.string.fs_sec_smart);
        addActionRow(R.string.fs_qr_setup, () -> "QR", () -> {
            dismissActiveDialog();
            activeDialog = QrSetupDialog.show(activity, () -> {
                ImmichSyncManager.scheduleIfEnabled(activity);
                onPreferenceChanged.run();
                refresh();
            }, onBlurParent);
        });
        addActionRow(R.string.fs_ha_toggle, () -> {
            boolean on = FeaturePrefs.isHomeAssistantEnabled(activity);
            int n = HomeAssistantClient.parseEntities(FeaturePrefs.homeAssistantEntities(activity)).size();
            if (!on) return activity.getString(R.string.cc_off);
            return n > 0 ? (activity.getString(R.string.cc_on) + " (" + n + ")") : activity.getString(R.string.cc_on);
        }, () -> {
            FeaturePrefs.setHomeAssistantEnabled(activity, !FeaturePrefs.isHomeAssistantEnabled(activity));
            refresh();
        });
        addActionRow(R.string.fs_immich_toggle, () -> {
            boolean on = FeaturePrefs.isImmichEnabled(activity);
            if (!on) return activity.getString(R.string.cc_off);
            int photos = ImmichSyncManager.listLocalPhotos(activity).size();
            return activity.getString(R.string.cc_on) + " (" + photos + ")";
        }, () -> {
            boolean next = !FeaturePrefs.isImmichEnabled(activity);
            FeaturePrefs.setImmichEnabled(activity, next);
            ImmichSyncManager.scheduleIfEnabled(activity);
            refresh();
        });
        addActionRow(R.string.fs_immich_album, () -> {
            String name = FeaturePrefs.immichAlbumName(activity);
            return name.isEmpty() ? activity.getString(R.string.fs_immich_all_albums) : name;
        }, this::pickImmichAlbum);
        addActionRow(R.string.fs_immich_sync, () -> "", () -> {
            Toast.makeText(activity, "Immich…", Toast.LENGTH_SHORT).show();
            ImmichSyncManager.syncNow(activity, (added, total, err) -> {
                String msg = err != null ? err : ("Immich: " + total + " fotek");
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                refresh();
            });
        });

        // ---- Section 4: Safety & Recovery ----
        addSectionHeader(R.string.fs_sec_system);
        addActionRow(R.string.fs_check_updates,
                () -> "v" + SelfUpdater.installedVersionName(activity),
                this::showUpdatesDialog);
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
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(6);
        lp.leftMargin = dp(4);
        container.addView(tv, lp);
    }

    private interface BoolSupplier { boolean get(); }
    private interface BoolConsumer { void accept(boolean v); }
    private interface StrSupplier { String get(); }

    private void addToggleRow(int labelRes, BoolSupplier getter, BoolConsumer setter) {
        addActionRow(labelRes,
                () -> activity.getString(getter.get() ? R.string.cc_on : R.string.cc_off),
                () -> {
                    setter.accept(!getter.get());
                    refresh();
                });
    }

    private void addActionRow(int labelRes, StrSupplier valueSupplier, Runnable onClick) {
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
        if (animations) {
            Motion.attachPillFocus(row, 1.018f, 1f, density, reducedMotion);
            FocusRingController.configure(row, 1.018f, 1f, 14f, 0);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        container.addView(row, lp);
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
            w.setLayout(dp(540) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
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

        final SelfUpdater.CheckResult[] latest = {null};
        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            rows.removeAllViews();
            SelfUpdater.CheckResult res = latest[0];
            View firstRow = null;

            View checkRow = makeModalRow(rows, activity.getString(R.string.fs_updates_check_now), "", 0xFF38BDF8, () -> {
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
                    rebuild[0].run();
                });
            });
            firstRow = checkRow;

            if (res != null && res.updateAvailable && res.apkUrl != null) {
                View installRow = makeModalRow(rows,
                        activity.getString(R.string.fs_updates_install_launcher, res.latestTag),
                        formatApkSize(res.apkSize),
                        0xFF4ADE80, () -> {
                            statusTv.setText(R.string.fs_updates_downloading);
                            SelfUpdater.downloadAndInstall(activity, res, (launched, err) -> {
                                if (!launched && err != null) {
                                    statusTv.setText(err);
                                    Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                                } else {
                                    animateClose.run();
                                }
                            });
                        });
                firstRow = installRow;
            }
            if (res != null && !res.addonUpdates.isEmpty()) {
                for (int i = 0; i < res.addonUpdates.size(); i++) {
                    SelfUpdater.AddonUpdate au = res.addonUpdates.get(i);
                    String verLabel = au.version != null && !au.version.startsWith("v")
                            ? ("v" + au.version) : (au.version != null ? au.version : "");
                    View addonRow = makeModalRow(rows,
                            activity.getString(R.string.fs_updates_install_addon, au.displayName, verLabel),
                            formatApkSize(au.apkSize), 0xFF38BDF8, () -> {
                                statusTv.setText(R.string.fs_updates_downloading);
                                SelfUpdater.downloadAndInstallAddon(activity, au, (launched, err) -> {
                                    if (!launched && err != null) {
                                        statusTv.setText(err);
                                        Toast.makeText(activity, err, Toast.LENGTH_LONG).show();
                                    }
                                });
                            });
                    if (i == 0 && (res.apkUrl == null || !res.updateAvailable)) {
                        firstRow = addonRow;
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

            // Cap scrollable list height cleanly so all 8+ add-on APKs remain reachable via D-pad on 720p/1080p TVs.
            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int maxScrollH = Math.min(dp(330), Math.max(dp(190), screenH - dp(215)));
            int estRowsH = rows.getChildCount() * dp(50) + dp(12);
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

    private TextView makeDialogBtn(int textRes, int accentColor) {
        TextView tv = new TextView(activity);
        tv.setText(textRes);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14.5f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setPadding(dp(20), dp(10), dp(20), dp(10));
        tv.setBackground(ExpressiveGlass.makeAdaptiveTileBg(density, 16f, accentColor));
        Motion.attachPillFocus(tv, 1.06f, 1.5f, density, reducedMotion || !animations);
        FocusRingController.configure(tv, 1.06f, 1.5f, 16f, accentColor);
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * density);
    }
}
