package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Remote-friendly Apple tvOS / Android 17 Expressive frosted-glass Launcher Settings modal
 * floating over the live blurred Home screen; system settings stay one row away.
 */
public final class LauncherSettingsActivity extends Activity {

    private static final int SELECTED_ACCENT = 0xFF4ADE80;
    private static final int TAB_ACCENT = 0xFF38BDF8;
    static final int TAB_APPEARANCE = 0;
    static final int TAB_WALLPAPER = 1;
    static final int TAB_CONTENT = 2;
    static final int TAB_CONTROLS = 3;
    static final int TAB_SYSTEM = 4;
    static final String EXTRA_INITIAL_TAB = "com.gathin.tvhome.extra.INITIAL_TAB";
    static final String EXTRA_OPEN_DIAGNOSTICS = "com.gathin.tvhome.extra.OPEN_DIAGNOSTICS";
    @Nullable
    private static WeakReference<LauncherSettingsActivity> activeRef;

    @Nullable
    private static LauncherSettingsActivity active() {
        return activeRef != null ? activeRef.get() : null;
    }

    static boolean isLive() {
        LauncherSettingsActivity a = active();
        return a != null && a.resumed && !a.isFinishing() && !a.isDestroyed();
    }

    static void refreshBackdropIfOpen() {
        refreshBackdropIfOpen(false);
    }

    static void refreshBackdropIfOpen(boolean seedChangedImmediately) {
        LauncherSettingsActivity a = active();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            if (a.overHome) {
                a.refreshThemeIfSeedChanged(!seedChangedImmediately);
                ExpressiveGlass.invalidateLiquidPanels(a.backdrop);
                if (a.subDialog != null && a.subDialog.isShowing() && a.subDialog.getWindow() != null) {
                    ExpressiveGlass.invalidateLiquidPanels(a.subDialog.getWindow().getDecorView());
                }
                if (a.featureSettings != null) {
                    a.featureSettings.refreshActiveDialogBackdrop();
                }
            } else {
                a.applyCapturedBackdrop(false, false);
            }
        }
    }

    /** Re-themes the open Settings sheet immediately when the user switches Glass Material style. */
    static void refreshGlassStyleIfOpen() {
        LauncherSettingsActivity a = active();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            a.applyGlassThemeLive();
        }
    }

    /** Re-applies the active UI font live in the open Settings sheet (callable from TV UI or Phone QR thread). */
    static void refreshFontIfOpen() {
        LauncherSettingsActivity a = active();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (a.panel != null) UiFont.reapplyTree(a, a.panel);
                if (a.featureSettings != null) a.featureSettings.refresh();
            });
        }
    }

    @SuppressWarnings("deprecation")
    static void launch(android.content.Context ctx, boolean overHome, boolean seamlessHandoff) {
        launchWithTab(ctx, overHome, seamlessHandoff, TAB_APPEARANCE, false);
    }

    @SuppressWarnings("deprecation")
    static void launchWithTab(android.content.Context ctx, boolean overHome, boolean seamlessHandoff,
                              int initialTab, boolean openDiagnostics) {
        MainActivity.markSettingsLaunchPending();
        Runnable startNow = () -> {
            if (overHome) MainActivity.prepareSettingsBackdropBlur();
            else MainActivity.setSettingsOpen(true);
            Intent intent = new Intent(ctx, LauncherSettingsActivity.class)
                    .putExtra(ExpressiveGlass.EXTRA_OVER_HOME, overHome)
                    .putExtra(ExpressiveGlass.EXTRA_SEAMLESS_HANDOFF, seamlessHandoff)
                    .putExtra(EXTRA_INITIAL_TAB, initialTab)
                    .putExtra(EXTRA_OPEN_DIAGNOSTICS, openDiagnostics)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(intent);
                if (ctx instanceof Activity) {
                    ((Activity) ctx).overridePendingTransition(0, 0);
                }
            } catch (ActivityNotFoundException | SecurityException ignored) {
                MainActivity.clearSettingsLaunchPending();
                MainActivity.setSettingsOpen(false);
            }
        };
        if (overHome && !seamlessHandoff) {
            MainActivity.captureLiveHomeBackdropThen(false, startNow);
        } else {
            startNow.run();
        }
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    static final String EXTRA_REORDER = "com.gathin.tvhome.extra.REORDER_FROM_SETTINGS";
    private SharedPreferences choices;
    private final TextView[] columnChoices = new TextView[4];
    private final TextView[] rowChoices = new TextView[4];
    private static final int GLASS_OPACITY_STEP = 5;
    private static final int GLASS_OPACITY_STEP_COUNT = 21; // 0%, 5%, 10%, ..., 100%
    private LinearLayout glassOpacitySlider;
    private LinearLayout glassOpacityTrack;
    private View glassOpacityFill;
    private View glassOpacityRest;
    private TextView glassOpacityLeft;
    private TextView glassOpacityRight;
    private TextView glassOpacityValue;
    private int lastOpacitySliderThemeKey = -1;
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};
    private final TextView[] clockChoices = new TextView[CLOCK_FORMATS.length];
    private TextView wallpaperChoice;
    private TextView animationsChoice;
    private TextView advancedChoice;
    private TextView followThemeChoice;
    private TextView openOnStartChoice;
    private TextView settingsTitle;
    private TextView settingsSectionHeading;
    private ScrollView settingsScroll;
    private static final int[] TAB_TITLE_RES = {
            R.string.settings_tab_appearance,
            R.string.settings_tab_wallpaper,
            R.string.settings_tab_content,
            R.string.settings_tab_controls,
            R.string.settings_tab_system
    };
    private final TextView[] tabPills = new TextView[5];
    private final LinearLayout[] tabContainers = new LinearLayout[5];
    private int activeTab = TAB_APPEARANCE;
    private boolean openDiagnosticsOnReveal;
    private FrameLayout backdrop;
    @Nullable
    private FrameLayout backdropView;
    private FrameLayout panelStage;
    private LinearLayout panel;
    @Nullable
    private FocusRingController focusRing;
    @Nullable
    private Dialog subDialog;
    @Nullable
    private LauncherFeatureSettings featureSettings;
    private float density;
    private int columns;
    private int rowsBelowDock;
    private int dockOpacity;
    private String clockFormat;
    private boolean animations;
    private boolean advancedEffects;
    private boolean reducedMotion;
    private boolean overHome = true;
    private boolean seamlessHandoff;
    private int backdropGenOnCreate;
    private boolean closing;
    private boolean resumed;
    private boolean initialRevealDone;

    @Override
    protected void onCreate(Bundle state) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            UiFont.install(getLayoutInflater(), this);
        }
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        activeRef = new WeakReference<>(this);
        MainActivity.clearSettingsLaunchPending();
        density = getResources().getDisplayMetrics().density;
        Intent startIntent = getIntent();
        overHome = startIntent == null || !startIntent.hasExtra(ExpressiveGlass.EXTRA_OVER_HOME)
                ? MainActivity.isHomeVisible()
                : startIntent.getBooleanExtra(ExpressiveGlass.EXTRA_OVER_HOME, true);
        seamlessHandoff = startIntent != null
                && startIntent.getBooleanExtra(ExpressiveGlass.EXTRA_SEAMLESS_HANDOFF, false);
        backdropGenOnCreate = ExpressiveGlass.overlayBackdropGeneration();
        if (overHome) MainActivity.prepareSettingsBackdropBlur();
        else MainActivity.setSettingsOpen(true);
        if (QuickSettingsActivity.isLive()) {
            QuickSettingsActivity.finishForHandoff();
        }
        if (OverlayActivity.isLive()) {
            OverlayActivity.finishForHandoff();
        }

        boolean hasLiveBackdrop = !overHome && ExpressiveGlass.hasOverlayBackdrop();
        if (!overHome && !hasLiveBackdrop && ExpressiveGlass.isHomeBackdropBlurEnabled()) {
            ExpressiveGlass.applyWindowBlur(getWindow(), density, ExpressiveGlass.SHADE_BLUR_RADIUS_DP, 0.36f);
        } else {
            ExpressiveGlass.setWindowDimOnly(getWindow(), 0f);
        }

        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        Config config = Config.load(this);
        reducedMotion = config.reducedMotion;
        columns = config.columns;
        rowsBelowDock = config.rowsBelowDock;
        dockOpacity = config.dockOpacity;
        clockFormat = config.clockFormat;
        animations = config.animations;
        advancedEffects = config.animations && config.advancedEffects;

        backdrop = findViewById(R.id.settingsBackdrop);
        panelStage = findViewById(R.id.settingsPanelStage);
        panel = findViewById(R.id.settingsPanel);
        settingsTitle = findViewById(R.id.settingsTitle);
        settingsSectionHeading = findViewById(R.id.settingsSectionHeading);
        settingsScroll = findViewById(R.id.settingsScroll);
        openDiagnosticsOnReveal = startIntent != null
                && startIntent.getBooleanExtra(EXTRA_OPEN_DIAGNOSTICS, false);
        int requestedTab = startIntent != null
                ? startIntent.getIntExtra(EXTRA_INITIAL_TAB, TAB_APPEARANCE)
                : TAB_APPEARANCE;
        if (requestedTab < TAB_APPEARANCE || requestedTab > TAB_SYSTEM) requestedTab = TAB_APPEARANCE;
        if (openDiagnosticsOnReveal) requestedTab = TAB_SYSTEM;
        activeTab = requestedTab;
        PointerSupport.install(panel);
        UiClickSound.attachFocusSound(panel);
        if (hasLiveBackdrop) {
            applyCapturedBackdrop(!seamlessHandoff, seamlessHandoff);
        }

        // Fit floating split-pane modal sheet proportionally on any 720p/1080p/4K screen.
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int stagePad = FocusRingController.wrapInsetPx(density);
        int wantW = Math.min(dp(836), Math.max(dp(560), dm.widthPixels - dp(72)));
        int wantH = Math.min(dp(492), Math.max(dp(320), dm.heightPixels - dp(44)));
        ViewGroup.LayoutParams stageLp = panelStage.getLayoutParams();
        stageLp.width = wantW + 2 * stagePad;
        stageLp.height = wantH + 2 * stagePad;
        panelStage.setLayoutParams(stageLp);
        if (panel.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) panel.getLayoutParams()).setMargins(stagePad, stagePad, stagePad, stagePad);
        }
        ExpressiveGlass.applyPanelSurface(panel, density, 26f, !overHome && !hasLiveBackdrop, false);
        if (settingsTitle != null) {
            ExpressiveGlass.applyLuminousTitle(settingsTitle, density, false);
        }
        if (settingsSectionHeading != null) {
            ExpressiveGlass.applyLuminousTitle(settingsSectionHeading, density, false);
        }

        backdrop.setOnClickListener(v -> animateClose());
        panel.setOnClickListener(v -> { /* consume clicks inside modal sheet */ });

        focusRing = FocusRingController.attach(panelStage, panel, density, animations, reducedMotion);

        View reorderChoice = findViewById(R.id.reorderChoice);
        reorderChoice.setVisibility(config.launcherSettingsButton ? View.VISIBLE : View.GONE);
        reorderChoice.setOnClickListener(v -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            animateClose();
        });

        int[] ids = {R.id.columns4, R.id.columns5, R.id.columns6, R.id.columns7};
        for (int i = 0; i < ids.length; i++) {
            final int value = i + 4;
            columnChoices[i] = findViewById(ids[i]);
            columnChoices[i].setOnClickListener(v -> {
                Motion.pulseClick(v, animations ? 1.045f : 1f, reducedMotion || !animations);
                if (columns == value) return;
                columns = value;
                choices.edit().putInt("columns", value).apply();
                changed();
                refresh();
            });
        }
        int[] rowIds = {R.id.rows0, R.id.rows1, R.id.rows2, R.id.rows3};
        for (int i = 0; i < rowIds.length; i++) {
            final int value = i;
            rowChoices[i] = findViewById(rowIds[i]);
            rowChoices[i].setOnClickListener(v -> {
                Motion.pulseClick(v, animations ? 1.045f : 1f, reducedMotion || !animations);
                if (rowsBelowDock == value) return;
                rowsBelowDock = value;
                choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, value).apply();
                changed();
                refresh();
            });
        }
        glassOpacitySlider = findViewById(R.id.glassOpacitySlider);
        glassOpacityTrack = findViewById(R.id.glassOpacityTrack);
        glassOpacityFill = findViewById(R.id.glassOpacityFill);
        glassOpacityRest = findViewById(R.id.glassOpacityRest);
        glassOpacityLeft = findViewById(R.id.glassOpacityLeft);
        glassOpacityRight = findViewById(R.id.glassOpacityRight);
        glassOpacityValue = findViewById(R.id.glassOpacityValue);
        if (glassOpacitySlider != null) {
            glassOpacitySlider.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                boolean trackRtl = glassOpacityTrack != null
                        && glassOpacityTrack.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                boolean decKey = trackRtl ? keyCode == KeyEvent.KEYCODE_DPAD_RIGHT : keyCode == KeyEvent.KEYCODE_DPAD_LEFT;
                boolean incKey = trackRtl ? keyCode == KeyEvent.KEYCODE_DPAD_LEFT : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
                int returnToSidebarKey = isSidebarPhysicallyOnRight()
                        ? KeyEvent.KEYCODE_DPAD_RIGHT
                        : KeyEvent.KEYCODE_DPAD_LEFT;
                if (decKey) {
                    if (dockOpacity <= 0) {
                        // Already at 0%: let focus return cleanly to the sidebar when pressing toward it.
                        return keyCode != returnToSidebarKey;
                    }
                    int next = dockOpacity % GLASS_OPACITY_STEP == 0
                            ? Math.max(0, dockOpacity - GLASS_OPACITY_STEP)
                            : Math.max(0, (dockOpacity / GLASS_OPACITY_STEP) * GLASS_OPACITY_STEP);
                    UiClickSound.playMove(this);
                    setGlassOpacityValue(next);
                    return true;
                }
                if (incKey) {
                    if (dockOpacity >= 100) {
                        return keyCode != returnToSidebarKey;
                    }
                    int next = dockOpacity % GLASS_OPACITY_STEP == 0
                            ? Math.min(100, dockOpacity + GLASS_OPACITY_STEP)
                            : Math.min(100, ((dockOpacity / GLASS_OPACITY_STEP) + 1) * GLASS_OPACITY_STEP);
                    UiClickSound.playMove(this);
                    setGlassOpacityValue(next);
                    return true;
                }
                return false;
            });
            glassOpacitySlider.setOnClickListener(v -> {
                Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
                int next = dockOpacity >= 100
                        ? 0
                        : Math.min(100, ((dockOpacity / GLASS_OPACITY_STEP) + 1) * GLASS_OPACITY_STEP);
                setGlassOpacityValue(next);
            });
            if (glassOpacityLeft != null) {
                glassOpacityLeft.setOnClickListener(v -> {
                    if (dockOpacity > 0) {
                        int next = dockOpacity % GLASS_OPACITY_STEP == 0
                                ? Math.max(0, dockOpacity - GLASS_OPACITY_STEP)
                                : Math.max(0, (dockOpacity / GLASS_OPACITY_STEP) * GLASS_OPACITY_STEP);
                        UiClickSound.playMove(this);
                        setGlassOpacityValue(next);
                    }
                });
                glassOpacityLeft.setFocusable(false);
            }
            if (glassOpacityRight != null) {
                glassOpacityRight.setOnClickListener(v -> {
                    if (dockOpacity < 100) {
                        int next = dockOpacity % GLASS_OPACITY_STEP == 0
                                ? Math.min(100, dockOpacity + GLASS_OPACITY_STEP)
                                : Math.min(100, ((dockOpacity / GLASS_OPACITY_STEP) + 1) * GLASS_OPACITY_STEP);
                        UiClickSound.playMove(this);
                        setGlassOpacityValue(next);
                    }
                });
                glassOpacityRight.setFocusable(false);
            }
            PointerSupport.attachStepSlider(
                    glassOpacitySlider, glassOpacityTrack, GLASS_OPACITY_STEP_COUNT,
                    () -> Math.max(0, Math.min(GLASS_OPACITY_STEP_COUNT - 1, Math.round(dockOpacity / (float) GLASS_OPACITY_STEP))),
                    nextIdx -> {
                        int next = Math.max(0, Math.min(100, nextIdx * GLASS_OPACITY_STEP));
                        if (next != dockOpacity) {
                            UiClickSound.playMove(this);
                            setGlassOpacityValue(next);
                        }
                    });
        }
        int[] clockIds = {R.id.clockSystem, R.id.clock12, R.id.clock24};
        for (int i = 0; i < clockIds.length; i++) {
            final String value = CLOCK_FORMATS[i];
            clockChoices[i] = findViewById(clockIds[i]);
            clockChoices[i].setOnClickListener(v -> {
                Motion.pulseClick(v, animations ? 1.045f : 1f, reducedMotion || !animations);
                if (value.equals(clockFormat)) return;
                clockFormat = value;
                choices.edit().putString(Config.CLOCK_FORMAT_KEY, value).apply();
                changed();
                refresh();
            });
        }
        // Mirror text alignment without globally opting the launcher into RTL. Numeric rows
        // still need explicit ordering in Android's no-supportsRtl compatibility mode.
        if (getResources().getBoolean(R.bool.rtl_menu_bar)) {
            panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }
        if (getResources().getBoolean(R.bool.rtl_app_grid)) {
            reverseRow(columnChoices);
            reverseRow(rowChoices);
            reverseRow(clockChoices);
        }
        wallpaperChoice = findViewById(R.id.wallpaperChoice);
        wallpaperChoice.setOnClickListener(v -> showWallpaperPicker());
        animationsChoice = findViewById(R.id.animationsChoice);
        animationsChoice.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
            animations = !animations;
            if (!animations) advancedEffects = false;
            choices.edit().putBoolean("animations", animations)
                    .putBoolean("advanced_effects", advancedEffects).apply();
            if (focusRing != null) focusRing.setAnimationsEnabled(animations);
            if (featureSettings != null) featureSettings.setAnimationsEnabled(animations);
            changed();
            refresh();
        });
        advancedChoice = findViewById(R.id.advancedChoice);
        advancedChoice.setOnClickListener(v -> {
            if (advancedEffects) {
                Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
                setAdvanced(false);
            } else {
                showAdvancedConfirmDialog();
            }
        });
        openOnStartChoice = findViewById(R.id.openOnStartChoice);
        if (config.openOnStartChoice) {
            openOnStartChoice.setVisibility(View.VISIBLE);
            openOnStartChoice.setOnClickListener(v -> showOpenOnStartPicker());
        }
        followThemeChoice = findViewById(R.id.followThemeChoice);
        followThemeChoice.setOnClickListener(v -> {
            Motion.pulseClick(v, animations ? 1.018f : 1f, reducedMotion || !animations);
            if (!hasOnTvChoices()) return;
            choices.edit().remove("columns").remove(Config.ROWS_BELOW_DOCK_KEY).remove("animations")
                    .remove("advanced_effects").remove(Config.WALLPAPER_CHOICE_KEY)
                    .remove(Config.DOCK_OPACITY_KEY).remove(Config.CLOCK_FORMAT_KEY).remove(OpenOnStart.KEY).commit();
            Config current = Config.load(this);
            columns = current.columns;
            rowsBelowDock = current.rowsBelowDock;
            dockOpacity = current.dockOpacity;
            clockFormat = current.clockFormat;
            animations = current.animations;
            advancedEffects = current.animations && current.advancedEffects;
            if (focusRing != null) focusRing.setAnimationsEnabled(animations);
            if (featureSettings != null) featureSettings.setAnimationsEnabled(animations);
            MainActivity.applyDockOpacityPreference(dockOpacity);
            changed();
            refresh();
        });
        findViewById(R.id.defaultHomeChoice).setOnClickListener(v ->
                open(new Intent(this, HomeSettingsActivity.class)));
        findViewById(R.id.tvSettingsChoice).setOnClickListener(v ->
                open(SystemSettings.intent(this, Settings.ACTION_SETTINGS)));

        int[] tabIds = {R.id.tabAppearance, R.id.tabWallpaper, R.id.tabContent, R.id.tabControls, R.id.tabSystem};
        int[] containerIds = {
                R.id.tabAppearanceContainer, R.id.tabWallpaperContainer,
                R.id.tabContentContainer, R.id.tabControlsContainer, R.id.tabSystemContainer
        };
        for (int i = 0; i < tabIds.length; i++) {
            final int tabIndex = i;
            tabPills[i] = findViewById(tabIds[i]);
            tabContainers[i] = findViewById(containerIds[i]);
            tabPills[i].setOnFocusChangeListener((v, hasFocus) -> {
                if (animations) {
                    Motion.animateFocus(v, hasFocus, 1.025f, 1f, density, reducedMotion);
                }
                if (hasFocus && activeTab != tabIndex) {
                    selectTab(tabIndex, false);
                }
            });
            tabPills[i].setOnClickListener(v -> {
                Motion.pulseClick(v, animations ? 1.025f : 1f, reducedMotion || !animations);
                selectTab(tabIndex, true);
            });
            tabPills[i].setOnKeyListener((v, keyCode, event) -> {
                int enterContentKey = isSidebarPhysicallyOnRight()
                        ? KeyEvent.KEYCODE_DPAD_LEFT
                        : KeyEvent.KEYCODE_DPAD_RIGHT;
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == enterContentKey) {
                    focusFirstInTab(tabIndex);
                    return true;
                }
                return false;
            });
        }
        for (int i = 0; i < tabPills.length; i++) {
            if (tabPills[i] == null) continue;
            tabPills[i].setNextFocusUpId(tabPills[Math.max(0, i - 1)].getId());
            tabPills[i].setNextFocusDownId(tabPills[Math.min(tabPills.length - 1, i + 1)].getId());
        }

        LauncherFeatureSettings.TabHosts tabHosts = new LauncherFeatureSettings.TabHosts(
                findViewById(R.id.tabAppearanceDynamic),
                findViewById(R.id.tabWallpaperDynamic),
                findViewById(R.id.tabContentContainer),
                findViewById(R.id.tabControlsDynamic),
                findViewById(R.id.tabSystemTopDynamic),
                findViewById(R.id.tabSystemBottomDynamic)
        );
        featureSettings = new LauncherFeatureSettings(
                this, tabHosts, density, animations, reducedMotion,
                this::changed, this::setPanelContentBlur, this::refreshSystemTabBadge);

        attachTactileMotion(reorderChoice);
        selectTab(activeTab, false);
        refresh();
        applyGlassThemeLive();

        boolean reduce = reducedMotion || !animations;
        panelStage.setAlpha(0f);
        if (!reduce) {
            panelStage.setScaleX(0.94f);
            panelStage.setScaleY(0.94f);
            panelStage.setTranslationY(84f * density);
        }
        if (tabPills[activeTab] != null) tabPills[activeTab].requestFocus();
        else {
            View fallbackFocus = firstFocusableInTab(activeTab);
            if (fallbackFocus != null) fallbackFocus.requestFocus();
        }
        panelStage.post(() -> panelStage.postOnAnimation(() -> {
            if (closing || isFinishing() || isDestroyed()) return;
            initialRevealDone = true;
            panelStage.setPivotX(panelStage.getWidth() / 2f);
            panelStage.setPivotY(panelStage.getHeight() / 2f);
            if (overHome) {
                MainActivity.startBackdropBlurFadeInIfOpen();
            } else {
                ExpressiveGlass.startOverlayBackdropFadeIn(backdropView, reduce);
            }
            Motion.revealModal(panelStage, density, reduce);
            if (openDiagnosticsOnReveal && featureSettings != null) {
                openDiagnosticsOnReveal = false;
                panelStage.postDelayed(() -> {
                    if (!closing && !isFinishing() && !isDestroyed() && featureSettings != null) {
                        featureSettings.showDiagnosticsDialog();
                    }
                }, reduce ? 30L : 260L);
            }
        }));
    }

    private void selectTab(int tabIndex, boolean moveFocusToContent) {
        if (tabIndex < 0 || tabIndex >= tabContainers.length) return;
        activeTab = tabIndex;
        for (int i = 0; i < tabContainers.length; i++) {
            if (tabContainers[i] != null) {
                tabContainers[i].setVisibility(i == tabIndex ? View.VISIBLE : View.GONE);
            }
            if (tabPills[i] != null) {
                boolean sel = (i == tabIndex);
                tabPills[i].setSelected(sel);
                FocusRingController.configure(tabPills[i], 1.025f, 1f, 14f, sel ? TAB_ACCENT : 0);
            }
        }
        if (settingsSectionHeading != null && tabIndex < TAB_TITLE_RES.length) {
            settingsSectionHeading.setText(TAB_TITLE_RES[tabIndex]);
        }
        wireLeftEdgeReturnToSidebar(tabIndex);
        if (settingsScroll != null) settingsScroll.scrollTo(0, 0);
        if (moveFocusToContent) {
            focusFirstInTab(tabIndex);
        }
        if (focusRing != null) focusRing.refresh();
    }

    private boolean isSidebarPhysicallyOnRight() {
        return panel != null && panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /** Routes horizontal exit from the edge control of every row in the content pane back to the active sidebar tab. */
    private void wireLeftEdgeReturnToSidebar(int tabIndex) {
        LinearLayout container = tabContainers[tabIndex];
        TextView pill = tabPills[tabIndex];
        if (container == null || pill == null) return;
        int pillId = pill.getId();
        wireEdgeReturnRecursive(container, pillId, isSidebarPhysicallyOnRight());
    }

    private void wireEdgeReturnRecursive(ViewGroup group, int sidebarPillId, boolean rtl) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isFocusable()) {
                if (rtl) child.setNextFocusRightId(sidebarPillId);
                else child.setNextFocusLeftId(sidebarPillId);
                continue;
            }
            if (child instanceof ViewGroup) {
                ViewGroup sub = (ViewGroup) child;
                if (sub instanceof LinearLayout && ((LinearLayout) sub).getOrientation() == LinearLayout.HORIZONTAL) {
                    View edge = null;
                    if (rtl) {
                        for (int j = sub.getChildCount() - 1; j >= 0; j--) {
                            View hc = sub.getChildAt(j);
                            if (hc.getVisibility() == View.VISIBLE && hc.isFocusable()) {
                                edge = hc;
                                break;
                            }
                        }
                    } else {
                        for (int j = 0; j < sub.getChildCount(); j++) {
                            View hc = sub.getChildAt(j);
                            if (hc.getVisibility() == View.VISIBLE && hc.isFocusable()) {
                                edge = hc;
                                break;
                            }
                        }
                    }
                    if (edge != null) {
                        if (rtl) edge.setNextFocusRightId(sidebarPillId);
                        else edge.setNextFocusLeftId(sidebarPillId);
                    }
                } else {
                    wireEdgeReturnRecursive(sub, sidebarPillId, rtl);
                }
            }
        }
    }

    @Nullable
    private View firstFocusableInTab(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= tabContainers.length || tabContainers[tabIndex] == null) return null;
        return findFirstFocusable(tabContainers[tabIndex]);
    }

    @Nullable
    private View findFirstFocusable(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isFocusable()) return child;
            if (child instanceof ViewGroup) {
                View nested = findFirstFocusable((ViewGroup) child);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private void focusFirstInTab(int tabIndex) {
        View target = firstFocusableInTab(tabIndex);
        if (target != null) {
            target.requestFocus();
        }
    }

    private void refreshSystemTabBadge() {
        TextView sysPill = tabPills[TAB_SYSTEM];
        if (sysPill == null) return;
        String base = getString(R.string.settings_tab_system);
        boolean safeMode = CrashWatchdog.isSafeModeActive(this);
        boolean attention = SystemDiagnostics.hasAttentionNeeded(this);
        boolean pendingUpdate = FeaturePrefs.hasPendingUpdate(this);
        if (!safeMode && !attention && !pendingUpdate) {
            sysPill.setText(base);
            return;
        }
        String text = base + " \u2022";
        android.text.SpannableString sp = new android.text.SpannableString(text);
        int dotColor = safeMode ? 0xFFF87171 : (attention ? 0xFFFBBF24 : 0xFF38BDF8);
        sp.setSpan(new android.text.style.ForegroundColorSpan(dotColor),
                text.length() - 1, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sysPill.setText(sp);
    }

    private int lastThemeSeed = Integer.MIN_VALUE;
    private long lastThemeSeedRefreshMs;

    private void refreshThemeIfSeedChanged(boolean throttleDrift) {
        int curSeed = ExpressiveGlass.dynamicSeedRgb();
        int curStyle = ExpressiveGlass.glassStyle();
        boolean curSharp = ExpressiveGlass.isSharpCornersEnabled();
        long now = android.os.SystemClock.uptimeMillis();
        if (!AppAdapter.shouldRefreshFolderBanners(curStyle, curSeed, curSharp,
                curStyle, lastThemeSeed, curSharp, throttleDrift, now - lastThemeSeedRefreshMs, 1500L)) {
            return;
        }
        applyGlassThemeLive();
    }

    private void applyGlassThemeLive() {
        if (panel == null) return;
        lastThemeSeed = ExpressiveGlass.dynamicSeedRgb();
        lastThemeSeedRefreshMs = android.os.SystemClock.uptimeMillis();
        for (TextView tv : tabPills) {
            if (tv != null) tv.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, TAB_ACCENT));
        }
        for (TextView[] group : new TextView[][]{columnChoices, rowChoices, clockChoices}) {
            for (TextView tv : group) {
                if (tv != null) tv.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, SELECTED_ACCENT));
            }
        }
        if (glassOpacitySlider != null) {
            glassOpacitySlider.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, true));
        }
        View[] rows = {
                findViewById(R.id.reorderChoice), wallpaperChoice, animationsChoice, advancedChoice,
                openOnStartChoice, followThemeChoice,
                findViewById(R.id.defaultHomeChoice), findViewById(R.id.tvSettingsChoice)
        };
        for (View row : rows) {
            if (row != null) row.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 14f, SELECTED_ACCENT));
        }
        if (featureSettings != null) featureSettings.refreshTheme();
        if (settingsTitle != null) {
            ExpressiveGlass.applyLuminousTitle(settingsTitle, density, false);
        }
        if (settingsSectionHeading != null) {
            ExpressiveGlass.applyLuminousTitle(settingsSectionHeading, density, false);
        }
        ExpressiveGlass.applyAdaptiveContentTheme(panel);
        updateGlassOpacitySliderVisuals();
        panel.invalidateOutline();
        if (focusRing != null) focusRing.refreshStyle();
        if (!overHome && backdropView != null && backdropView.getChildCount() > 0
                && backdropView.getChildAt(0) instanceof android.widget.ImageView
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            backdropView.getChildAt(0).setRenderEffect(ExpressiveGlass.isHomeBackdropBlurEnabled()
                    ? ExpressiveGlass.createBackdropBlurEffect(
                            density, ExpressiveGlass.SHADE_BLUR_RADIUS_DP, true, Shader.TileMode.CLAMP)
                    : null);
        }
        ExpressiveGlass.invalidateLiquidPanels(backdrop);
    }

    private void applyCapturedBackdrop(boolean deferFadeStart, boolean startOpaque) {
        if (backdrop == null) return;
        backdropView = ExpressiveGlass.attachOverlayBackdrop(
                backdrop, backdropView, density, reducedMotion || !animations, deferFadeStart, startOpaque);
        if (backdropView != null) {
            backdropGenOnCreate = ExpressiveGlass.overlayBackdropGeneration();
            ExpressiveGlass.setWindowDimOnly(getWindow(), 0f);
            ExpressiveGlass.setPanelSmoked(panel, false);
        }
        ExpressiveGlass.invalidateLiquidPanels(backdrop);
    }

    private void attachTactileMotion(View reorderChoice) {
        boolean reduce = reducedMotion || !animations;
        for (int i = 0; i < tabPills.length; i++) {
            TextView tv = tabPills[i];
            if (tv != null) {
                FocusRingController.configure(tv, 1.025f, 1f, 14f, i == activeTab ? TAB_ACCENT : 0);
            }
        }
        for (TextView[] group : new TextView[][]{columnChoices, rowChoices, clockChoices}) {
            for (TextView tv : group) {
                Motion.attachPillFocus(tv, 1.045f, 1.5f, density, reduce);
                FocusRingController.configure(tv, 1.045f, 1.5f, 14f, 0);
            }
        }
        if (glassOpacitySlider != null) {
            Motion.attachPillFocus(glassOpacitySlider, 1.018f, 1f, density, reduce);
            FocusRingController.configure(glassOpacitySlider, 1.018f, 1f, 14f, 0);
        }
        View[] rows = {
                reorderChoice, wallpaperChoice, animationsChoice, advancedChoice,
                openOnStartChoice, followThemeChoice,
                findViewById(R.id.defaultHomeChoice), findViewById(R.id.tvSettingsChoice)
        };
        for (View row : rows) {
            if (row != null) {
                Motion.attachPillFocus(row, 1.018f, 1f, density, reduce);
                FocusRingController.configure(row, 1.018f, 1f, 14f, 0);
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        UiClickSound.onKeyEvent(this, event);
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                animateClose();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @SuppressWarnings("deprecation")
    private void animateClose() {
        if (closing) return;
        closing = true;
        dismissSubDialog();
        if (overHome) {
            MainActivity.fadeOutSettingsBlurNow();
        } else if (backdropView != null) {
            backdropView.animate().cancel();
            if (reducedMotion || !animations) {
                backdropView.setAlpha(0f);
            } else {
                backdropView.animate().alpha(0f).setDuration(175L).setInterpolator(Motion.easeInExit()).start();
            }
        }
        panelStage.setPivotX(panelStage.getWidth() / 2f);
        panelStage.setPivotY(panelStage.getHeight() / 2f);
        Motion.dismissModal(panelStage, density, reducedMotion || !animations, () -> {
            if (active() == this) activeRef = null;
            MainActivity.setSettingsOpen(false);
            super.finish();
            overridePendingTransition(0, 0);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        activeRef = new WeakReference<>(this);
        if (initialRevealDone && !closing && overHome) {
            MainActivity.setSettingsOpen(true);
        }
        if (featureSettings != null) featureSettings.refresh();
        refreshSystemTabBadge();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void finish() {
        dismissSubDialog();
        ExpressiveGlass.clearPanelContentBlurImmediate(panel, focusRing != null ? focusRing.glassView() : null);
        if (active() == this) activeRef = null;
        MainActivity.setSettingsOpen(false);
        super.finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        TraktClient.cancelDeviceSignIn();
        dismissSubDialog();
        ExpressiveGlass.clearPanelContentBlurImmediate(panel, focusRing != null ? focusRing.glassView() : null);
        if (backdropView != null) {
            ExpressiveGlass.releaseOverlayBackdrop(backdropView);
            backdropView = null;
        }
        if (active() == this) activeRef = null;
        MainActivity.setSettingsOpen(false);
        if (!overHome) {
            final int gen = backdropGenOnCreate;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (!isLive() && !MainActivity.isSettingsLaunchInFlight()
                        && !OverlayActivity.isLive() && !OverlayActivity.isLaunchInFlight()
                        && !QuickSettingsActivity.isLive() && !QuickSettingsActivity.isLaunchInFlight()) {
                    ExpressiveGlass.clearOverlayBackdropIfGeneration(gen);
                }
            }, 200L);
        }
        super.onDestroy();
    }

    private void reverseRow(TextView[] views) {
        LinearLayout row = (LinearLayout) views[0].getParent();
        row.removeAllViews();
        for (int i = views.length - 1; i >= 0; i--) row.addView(views[i]);
    }

    private void setPanelContentBlur(boolean blurred) {
        ExpressiveGlass.animatePanelContentBlur(panel, focusRing != null ? focusRing.glassView() : null,
                density, blurred, reducedMotion || !animations);
    }

    private void dismissSubDialog() {
        if (featureSettings != null) featureSettings.dismissActiveDialog();
        Dialog d = subDialog;
        subDialog = null;
        if (d != null && d.isShowing()) d.dismiss();
        setPanelContentBlur(false);
    }

    /** Frosted-glass picker dialog replacing stock Android AlertDialog for wallpaper & open-on-start lists. */
    private void showFrostedPicker(int titleRes, String[] labels, int checkedIndex,
                                   @Nullable String neutralLabel, @Nullable Runnable onNeutral,
                                   java.util.function.IntConsumer onPick) {
        dismissSubDialog();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.get(this, R.string.font_medium));
        title.setPadding(dp(10), 0, dp(10), dp(10));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(20));
        FocusRingController.clipScrollContainers(scroll);

        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(dp(6), dp(4), dp(6), dp(4));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));

        int maxScrollH = dp(300);
        int rowH = dp(42);
        int scrollH = labels.length * rowH > maxScrollH ? maxScrollH : ViewGroup.LayoutParams.WRAP_CONTENT;
        box.addView(scroll, new LinearLayout.LayoutParams(-1, scrollH));

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        int dialogPad = FocusRingController.wrapInsetPx(density);
        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];
        FrameLayout keyHost = new FrameLayout(this) {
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
        dialog.setContentView(keyHost);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            w.setLayout(dp(440) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setWindowAnimations(0);
        }

        java.util.function.Consumer<Runnable> animateCloseSub = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            setPanelContentBlur(false);
            if (!dialog.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dialog.isShowing()) dialog.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateCloseSub.accept(null);

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
            row.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 16f, false));
            row.findViewById(R.id.icon).setVisibility(View.GONE);
            View dot = row.findViewById(R.id.dot);
            dot.setVisibility(idx == checkedIndex ? View.VISIBLE : View.GONE);
            row.findViewById(R.id.status).setVisibility(View.GONE);
            TextView tv = row.findViewById(R.id.title);
            tv.setText(labels[i]);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.setOnClickListener(v -> animateCloseSub.accept(() -> onPick.accept(idx)));
            Motion.attachRowFocus(row, density, reduce);
            if (idx == checkedIndex) {
                FocusRingController.configure(row, 1.015f, 0f, 16f, SELECTED_ACCENT);
            }
            rows.addView(row);
        }

        if (neutralLabel != null && onNeutral != null) {
            LinearLayout footer = new LinearLayout(this);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.END);
            footer.setPadding(dp(6), dp(12), dp(6), dp(2));
            footer.setClipChildren(false);
            footer.setClipToPadding(false);

            TextView btnNeutral = makeDialogPill(neutralLabel);
            btnNeutral.setOnClickListener(v -> animateCloseSub.accept(onNeutral));
            footer.addView(btnNeutral, new LinearLayout.LayoutParams(-2, dp(38)));
            box.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        }
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        dialog.setOnDismissListener(d -> {
            Motion.cancelPanelAnim(keyHost);
            if (subDialog == dialog) {
                subDialog = null;
                setPanelContentBlur(false);
            }
        });
        subDialog = dialog;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dialog.show();
        int focusIdx = checkedIndex >= 0 && checkedIndex < rows.getChildCount() ? checkedIndex : 0;
        if (rows.getChildCount() > 0) rows.getChildAt(focusIdx).requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (subDialog != dialog || !dialog.isShowing() || dismissing[0] || closing || isFinishing() || isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            setPanelContentBlur(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private void showAdvancedConfirmDialog() {
        dismissSubDialog();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        ExpressiveGlass.applyPanelSurface(box, density, 24f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);
        box.setPadding(dp(24), dp(22), dp(24), dp(18));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText(R.string.advanced_effects);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setTypeface(UiFont.get(this, R.string.font_medium));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView msg = new TextView(this);
        msg.setText(R.string.advanced_effects_warning);
        msg.setTextColor(0xCCFFFFFF);
        msg.setTextSize(14.5f);
        msg.setTypeface(UiFont.get(this, R.string.font_body));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = dp(10);
        box.addView(msg, mlp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(dp(4), dp(16), dp(4), dp(2));
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final boolean reduce = reducedMotion || !animations;
        final boolean[] dismissing = {false};
        final Runnable[] dismissRunner = new Runnable[1];

        TextView btnCancel = makeDialogPill(getString(android.R.string.cancel));
        TextView btnEnable = makeDialogPill(getString(R.string.enable));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, dp(40));
        clp.rightMargin = dp(10);
        buttons.addView(btnCancel, clp);
        buttons.addView(btnEnable, new LinearLayout.LayoutParams(-2, dp(40)));
        box.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        ExpressiveGlass.applyAdaptiveContentTheme(box);

        int dialogPad = FocusRingController.wrapInsetPx(density);
        FrameLayout ringHost = FocusRingController.wrapPopup(box, density, animations, reducedMotion);
        FrameLayout keyHost = new FrameLayout(this) {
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
        dialog.setContentView(keyHost);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ExpressiveGlass.clearDialogShadow(w);
            w.setLayout(dp(460) + 2 * dialogPad, ViewGroup.LayoutParams.WRAP_CONTENT);
            ExpressiveGlass.setWindowDimOnly(w, 0f);
            w.setWindowAnimations(0);
        }
        java.util.function.Consumer<Runnable> animateCloseSub = afterDismiss -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            setPanelContentBlur(false);
            if (!dialog.isShowing()) {
                if (afterDismiss != null) afterDismiss.run();
                return;
            }
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            Motion.dismissModal(keyHost, density, reduce, () -> {
                if (dialog.isShowing()) dialog.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            });
        };
        dismissRunner[0] = () -> animateCloseSub.accept(null);
        btnCancel.setOnClickListener(v -> dismissRunner[0].run());
        btnEnable.setOnClickListener(v -> animateCloseSub.accept(() -> setAdvanced(true)));

        dialog.setOnDismissListener(d -> {
            Motion.cancelPanelAnim(keyHost);
            if (subDialog == dialog) {
                subDialog = null;
                setPanelContentBlur(false);
            }
        });
        subDialog = dialog;
        keyHost.setAlpha(0f);
        if (!reduce) {
            keyHost.setScaleX(0.94f);
            keyHost.setScaleY(0.94f);
            keyHost.setTranslationY(84f * density);
        }
        dialog.show();
        btnEnable.requestFocus();
        keyHost.post(() -> keyHost.postOnAnimation(() -> {
            if (subDialog != dialog || !dialog.isShowing() || dismissing[0] || closing || isFinishing() || isDestroyed()) return;
            keyHost.setPivotX(keyHost.getWidth() / 2f);
            keyHost.setPivotY(keyHost.getHeight() / 2f);
            setPanelContentBlur(true);
            Motion.revealModal(keyHost, density, reduce);
        }));
    }

    private TextView makeDialogPill(String label) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(14f);
        btn.setTypeface(UiFont.get(this, R.string.font_medium));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), 0, dp(16), 0);
        btn.setBackground(ExpressiveGlass.makeAdaptiveTileBg(density, 18f, 0));
        btn.setTextColor(ExpressiveGlass.adaptivePillTextColors());
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        Motion.attachPillFocus(btn, 1.06f, 1.5f, density, reducedMotion || !animations);
        return btn;
    }

    private void showWallpaperPicker() {
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        boolean isAerial = AerialCatalog.isChoiceAerial(current);
        boolean isLocalVideo = !isAerial && LocalVideoCatalog.isChoiceLocalVideo(current);
        boolean isLocalPhoto = !isAerial && !isLocalVideo && LocalPhotoCatalog.isChoiceLocalPhoto(current);
        boolean isPicsum = !isAerial && !isLocalVideo && !isLocalPhoto && PicsumWallpapers.isChoicePicsum(current);
        int cursor = 0;
        int aerialIdx = cursor++;
        int aerialNextIdx = isAerial ? cursor++ : -1;
        int localVideoIdx = cursor++;
        int localVideoNextIdx = isLocalVideo ? cursor++ : -1;
        int localPhotoIdx = cursor++;
        int localPhotoNextIdx = isLocalPhoto ? cursor++ : -1;
        int picsumIdx = cursor++;
        int picsumNextIdx = isPicsum ? cursor++ : -1;
        int noneIdx = cursor++;
        String[] labels = new String[cursor];
        labels[aerialIdx] = getString(R.string.wallpaper_aerial);
        if (aerialNextIdx >= 0) labels[aerialNextIdx] = getString(R.string.wallpaper_aerial_next);
        labels[localVideoIdx] = getString(R.string.wallpaper_local_video);
        if (localVideoNextIdx >= 0) labels[localVideoNextIdx] = getString(R.string.wallpaper_local_video_next);
        labels[localPhotoIdx] = getString(R.string.wallpaper_local_photo);
        if (localPhotoNextIdx >= 0) labels[localPhotoNextIdx] = getString(R.string.wallpaper_local_photo_next);
        labels[picsumIdx] = getString(R.string.wallpaper_picsum);
        if (picsumNextIdx >= 0) labels[picsumNextIdx] = getString(R.string.wallpaper_picsum_next);
        labels[noneIdx] = getString(R.string.wallpaper_none);
        int checked = isAerial ? aerialIdx
                : isLocalVideo ? localVideoIdx
                : isLocalPhoto ? localPhotoIdx
                : isPicsum ? picsumIdx
                : "none".equals(current) ? noneIdx
                : -1;
        showFrostedPicker(R.string.wallpaper_label, labels, checked,
                getString(R.string.wallpaper_theme_default), () -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    Config.invalidateCache();
                    changed();
                    MainActivity.applyLiveWallpaperChoice();
                    refresh();
                }, which -> {
                    if (which == aerialIdx) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, AerialCatalog.CHOICE_AERIAL).apply();
                        Config.invalidateCache();
                        changed();
                        MainActivity.applyLiveWallpaperChoice();
                        Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                        refresh();
                    } else if (which == aerialNextIdx || which == localVideoNextIdx) {
                        MainActivity.skipHomeAerial();
                        refresh();
                    } else if (which == localVideoIdx) {
                        if (!FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.localVideoTarget(this))) {
                            FeaturePrefs.setLocalVideoTarget(this, FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH);
                        }
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, LocalVideoCatalog.CHOICE_LOCAL_VIDEO).apply();
                        Config.invalidateCache();
                        changed();
                        MainActivity.applyLiveWallpaperChoice();
                        refresh();
                        final android.content.Context appCtx = getApplicationContext();
                        AmbientWeather.runAsync(() -> {
                            boolean empty = LocalVideoCatalog.scanAllVideos(appCtx).isEmpty();
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (empty && featureSettings != null) {
                                    featureSettings.openLocalVideoDialog();
                                } else {
                                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                                }
                            });
                        });
                    } else if (which == localPhotoNextIdx) {
                        MainActivity.skipHomePhoto();
                        refresh();
                    } else if (which == localPhotoIdx) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, LocalPhotoCatalog.CHOICE_LOCAL_PHOTO).apply();
                        Config.invalidateCache();
                        changed();
                        MainActivity.applyLiveWallpaperChoice();
                        refresh();
                        final android.content.Context appCtx = getApplicationContext();
                        AmbientWeather.runAsync(() -> {
                            boolean empty = LocalPhotoCatalog.scanAllPhotos(appCtx).isEmpty();
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (empty && featureSettings != null) {
                                    featureSettings.openLocalPhotoDialog();
                                } else {
                                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                                }
                            });
                        });
                    } else if (which == picsumIdx || which == picsumNextIdx) {
                        boolean forceNew = (which == picsumNextIdx) || !PicsumWallpapers.hasCached(this);
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, PicsumWallpapers.CHOICE_PICSUM).apply();
                        Config.invalidateCache();
                        changed();
                        MainActivity.applyLiveWallpaperChoice();
                        refresh();
                        if (forceNew) {
                            Toast.makeText(this, R.string.wallpaper_picsum_loading, Toast.LENGTH_SHORT).show();
                            final android.content.Context appCtx = getApplicationContext();
                            PicsumWallpapers.fetchFreshAsync(appCtx, file -> {
                                if (file != null && file.isFile()) {
                                    Config.invalidateCache();
                                    MainActivity.requestGracefulReload(appCtx, false);
                                    Toast.makeText(appCtx, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(appCtx, R.string.wallpaper_picsum_failed, Toast.LENGTH_LONG).show();
                                }
                            });
                        } else {
                            Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                        }
                    } else if (which == noneIdx) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, "none").apply();
                        Config.invalidateCache();
                        changed();
                        MainActivity.applyLiveWallpaperChoice();
                        Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                        refresh();
                    }
                });
    }

    /** Off, then every app with a TV entry point by name. Saved at once; it is read on the next boot. */
    private void showOpenOnStartPicker() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(tv, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean seen = false;
            for (String[] a : apps) seen |= a[1].equals(pkg);
            if (!seen) apps.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size() + 1];
        labels[0] = getString(R.string.off);
        String current = choices.getString(OpenOnStart.KEY, "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            labels[i + 1] = apps.get(i)[0];
            if (apps.get(i)[1].equals(current)) checked = i + 1;
        }
        showFrostedPicker(R.string.open_on_start_label, labels, checked, null, null, which -> {
            if (which == 0) choices.edit().remove(OpenOnStart.KEY).apply();
            else {
                OpenOnStart.skipThisBoot(this);
                choices.edit().putString(OpenOnStart.KEY, apps.get(which - 1)[1]).apply();
            }
            refresh();
        });
    }

    /** The picked app's name, its package when it is gone, or Off. */
    private String openOnStartLabel() {
        String pkg = choices.getString(OpenOnStart.KEY, "");
        if (pkg.isEmpty()) return getString(R.string.off);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static int indexOf(List<File> images, String name) {
        if (name == null) return -1;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getName().equals(name)) return i;
        }
        return -1;
    }

    /**
     * A choice was saved. Home rebuilds when it next resumes because the change count moved, whether these
     * settings are left with Back or with the remote's Home button (which cancels the activity result).
     */
    private void changed() {
        setResult(RESULT_OK);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    private void setGlassOpacityValue(int value) {
        int clamped = Math.max(0, Math.min(100, value));
        if (dockOpacity == clamped) return;
        dockOpacity = clamped;
        choices.edit().putInt(Config.DOCK_OPACITY_KEY, clamped).apply();
        MainActivity.applyDockOpacityPreference(clamped);
        changed();
        updateGlassOpacitySliderVisuals();
        if (followThemeChoice != null) {
            boolean following = !hasOnTvChoices();
            followThemeChoice.setSelected(following);
            FocusRingController.configure(followThemeChoice, 1.018f, 1f, 14f, following ? SELECTED_ACCENT : 0);
        }
        ExpressiveGlass.invalidateLiquidPanels(backdrop);
    }

    private void updateGlassOpacitySliderVisuals() {
        if (glassOpacitySlider == null) return;
        int clamped = Math.max(0, Math.min(100, dockOpacity));
        boolean light = ExpressiveGlass.isLightGlass();
        boolean sharp = ExpressiveGlass.isSharpCornersEnabled();
        int themeKey = (light ? 1 : 0) | (sharp ? 2 : 0);
        if (glassOpacityValue != null) {
            glassOpacityValue.setText(clamped + "%");
            glassOpacityValue.setTextColor(light ? 0xFF0369A1 : 0xFF7DD3FC);
        }
        if (themeKey != lastOpacitySliderThemeKey) {
            lastOpacitySliderThemeKey = themeKey;
            float r = ExpressiveGlass.effectiveRadiusPx(4f * density);
            if (glassOpacityTrack != null) {
                android.graphics.drawable.GradientDrawable trackBg = new android.graphics.drawable.GradientDrawable();
                trackBg.setColor(light ? 0x260F172A : 0x2EFFFFFF);
                trackBg.setCornerRadius(r);
                glassOpacityTrack.setBackground(trackBg);
            }
            if (glassOpacityFill != null) {
                android.graphics.drawable.GradientDrawable fillBg = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        light ? new int[]{0xFF0284C7, 0xFF0369A1} : new int[]{0xFF38BDF8, 0xFFE0F2FE});
                fillBg.setCornerRadius(r);
                glassOpacityFill.setBackground(fillBg);
            }
        }
        if (glassOpacityFill != null && glassOpacityRest != null) {
            float frac = clamped / 100f;
            ((LinearLayout.LayoutParams) glassOpacityFill.getLayoutParams()).weight = frac;
            ((LinearLayout.LayoutParams) glassOpacityRest.getLayoutParams()).weight = Math.max(0f, 1f - frac);
            glassOpacityFill.requestLayout();
        }
        int onArrow = light ? 0xCC0F172A : 0xD9FFFFFF;
        int offArrow = light ? 0x380F172A : 0x38FFFFFF;
        if (glassOpacityLeft != null) glassOpacityLeft.setTextColor(clamped > 0 ? onArrow : offArrow);
        if (glassOpacityRight != null) glassOpacityRight.setTextColor(clamped < 100 ? onArrow : offArrow);
    }

    private void setAdvanced(boolean enabled) {
        advancedEffects = enabled;
        choices.edit().putBoolean("advanced_effects", enabled).apply();
        changed();
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < columnChoices.length; i++) {
            boolean sel = columns == i + 4;
            columnChoices[i].setSelected(sel);
            FocusRingController.configure(columnChoices[i], 1.045f, 1.5f, 14f, sel ? SELECTED_ACCENT : 0);
        }
        for (int i = 0; i < rowChoices.length; i++) {
            boolean sel = rowsBelowDock == i;
            rowChoices[i].setSelected(sel);
            FocusRingController.configure(rowChoices[i], 1.045f, 1.5f, 14f, sel ? SELECTED_ACCENT : 0);
        }
        updateGlassOpacitySliderVisuals();
        for (int i = 0; i < clockChoices.length; i++) {
            boolean sel = CLOCK_FORMATS[i].equals(clockFormat);
            clockChoices[i].setSelected(sel);
            FocusRingController.configure(clockChoices[i], 1.045f, 1.5f, 14f, sel ? SELECTED_ACCENT : 0);
        }
        animationsChoice.setText(getString(R.string.animations_state,
                getString(animations ? R.string.on : R.string.off)));
        advancedChoice.setText(getString(R.string.advanced_effects_state,
                getString(advancedEffects ? R.string.on : R.string.off)));
        advancedChoice.setEnabled(animations);
        advancedChoice.setAlpha(animations ? 1f : 0.5f);
        String wallpaperCurrent = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        wallpaperChoice.setText(getString(R.string.wallpaper_state,
                AerialCatalog.isChoiceAerial(wallpaperCurrent) ? getString(R.string.wallpaper_aerial)
                        : LocalVideoCatalog.isChoiceLocalVideo(wallpaperCurrent) ? getString(R.string.wallpaper_local_video)
                        : LocalPhotoCatalog.isChoiceLocalPhoto(wallpaperCurrent) ? getString(R.string.wallpaper_local_photo)
                        : PicsumWallpapers.isChoicePicsum(wallpaperCurrent) ? getString(R.string.wallpaper_picsum)
                        : "none".equals(wallpaperCurrent) ? getString(R.string.wallpaper_none)
                        : wallpaperCurrent != null ? wallpaperCurrent
                        : getString(R.string.wallpaper_theme_default)));
        if (openOnStartChoice.getVisibility() == View.VISIBLE) {
            openOnStartChoice.setText(getString(R.string.open_on_start_state, openOnStartLabel()));
        }
        boolean following = !hasOnTvChoices();
        followThemeChoice.setSelected(following);
        FocusRingController.configure(followThemeChoice, 1.018f, 1f, 14f, following ? SELECTED_ACCENT : 0);
        refreshSystemTabBadge();
        if (focusRing != null) focusRing.refresh();
    }

    private boolean hasOnTvChoices() {
        return choices.contains("columns") || choices.contains(Config.ROWS_BELOW_DOCK_KEY)
                || choices.contains("animations") || choices.contains("advanced_effects")
                || choices.contains(Config.WALLPAPER_CHOICE_KEY) || choices.contains(Config.DOCK_OPACITY_KEY)
                || choices.contains(Config.CLOCK_FORMAT_KEY) || choices.contains(OpenOnStart.KEY);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LauncherFeatureSettings.REQ_VIDEO_PERMISSION && featureSettings != null) {
            featureSettings.onVideoPermissionResult();
        } else if (requestCode == LauncherFeatureSettings.REQ_PHOTO_PERMISSION && featureSettings != null) {
            featureSettings.onPhotoPermissionResult();
        }
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
