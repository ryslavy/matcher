# AGENTS.md — Technical Context & Invariants for AI Coding Agents

This repository (**Matcher**) packages a heavily upgraded Apple tvOS 26–inspired **Liquid Glass** launcher, 9 matching frosted-glass modular add-ons (36 locales), seasonal/mood wallpapers, three-level remote keymaps, and automated cross-platform Python 3 (`*.py`) + Windows PowerShell (`*.ps1`) deployment scripts built on top of [`Gathin23/cleanyourtv`](https://github.com/Gathin23/cleanyourtv).

> **Operational Playbooks:** For step-by-step execution recipes (deploy, customize, edit code, add translations, debug overlays, rollback), see [`SKILL.md`](SKILL.md). For safe incremental updates or single-feature cherry-picking on an already configured TV (skipping debloat & preserving themes), see [`UPDATE.md`](UPDATE.md) and [`CHANGELOG.md`](CHANGELOG.md).

---

## 1. Reference Platform & Architecture

- **Primary Tested Target:** Xiaomi TV Box S 3rd Gen (`MiTV-AFMU0`, Amlogic `twilight`, Mali-G31 MP2, 2 GB RAM, 1920×1080 @ 60 Hz, Google TV on **Android 14 / SDK 34**). Compatible with other Android TV / Google TV devices (Android 13+ required for AGSL `RuntimeShader` Liquid Glass; graceful fallback on Android 12 and below).
- **Build Pattern (Overlay Patches):**
  - Upstream `Gathin23/cleanyourtv` (pinned by default to verified CleanYourTV `v3.7.0` commit `e48b6130`, overridable via `--upstream-ref` / `-UpstreamRef`) is cloned into `./cleanyourtv/` (gitignored) by `apply-setup.py` / `apply-setup.ps1`.
  - All custom code, resources, translations, and unit tests are tracked in `./patches/` (launcher files at `patches/*`, add-on overrides under `patches/addons/<addon>/...`, plus unified diff `patches/appletv-frosted-glass.patch`).
  - Whenever you edit files inside `./cleanyourtv/`, **always mirror every modified file back into `./patches/`** and regenerate `patches/appletv-frosted-glass.patch` before committing.
- **Cross-Platform Toolchain (Linux / macOS / Windows):**
  - Cross-platform Python 3 (`apply-setup.py`, `update.py`, `switch-theme.py`, `restore-all.py` — pure stdlib): auto-detects or downloads OS/arch-appropriate Google Platform-Tools (`adb`) and Microsoft OpenJDK 17 (verifying `version "17."` + `jlink`), writes forward-slash `sdk.dir` + Android SDK 34 licenses, and dispatches to upstream `./cleanyourtv/tools/*.sh` on Linux/macOS or `*.ps1` on Windows.
  - Windows PowerShell (`apply-setup.ps1`, `update.ps1`, `switch-theme.ps1`, `restore-all.ps1`): `JAVA_HOME = ./toolchain/jdk/jdk-17*` (Microsoft OpenJDK 17), `ANDROID_HOME = ./toolchain/android-sdk` (Android SDK 34), `adb = ./platform-tools/adb.exe` (or `./toolchain/android-sdk/platform-tools/adb.exe`).

---

## 2. Mandatory Device Discovery, Safety & Android 14 Invariants (READ BEFORE TOUCHING A TV!)

1. **Always Identify the User's Exact TV / Box Model First:**
   - Before running **any** debloat, keymap, or launcher switch, query the connected device over ADB:
     ```bash
     adb shell getprop ro.product.manufacturer
     adb shell getprop ro.product.model
     adb shell getprop ro.product.device
     adb shell getprop ro.build.version.release
     adb shell getprop ro.build.version.sdk
     ```
   - **Look up the exact model in upstream CleanYourTV's device docs:**
     - Local clone: `./cleanyourtv/docs/devices/` + `./cleanyourtv/docs/DOS-AND-DONTS.md` + `./cleanyourtv/docs/switches.md` + `./cleanyourtv/docs/REMOTE.md`
     - Online: `https://github.com/Gathin23/cleanyourtv/tree/main/docs/devices`
   - Check specifically for:
     - **HOME package allowlists** (certain Xiaomi / Oppo ColorOS TV firmwares require building with `-PlauncherApplicationId=<allowed.pkg>`).
     - **Vendor packages that must NEVER be disabled** (HDMI inputs, picture/HDR engine, TV tuner, Bluetooth, Wi-Fi, Cast, Play Services — especially critical on integrated Sony, TCL, Philips, Hisense, and Panasonic TVs).
     - **GPU/RAM limits** (`SDK < 33` falls back cleanly without AGSL `RuntimeShader`; weak GPUs like MediaTek MT5895 or 1–1.5 GB RAM TVs should enable `"reduced_motion": true` and `"glow_snap": true`).
   - **NEVER run `my-debloat.txt` on any device other than `MiTV-AFMU0`.** For all other devices, default to `-SkipDebloat` or assemble a model-verified list from CleanYourTV's device guide.
   - **Amazon Fire TV / Fire OS is a separate, experimental path:** do not run the full `apply-setup` deployment or any debloat list. Use `update.py <TV_IP> --launcher-only`, keep `com.amazon.tv.launcher` installed and enabled, and treat Home on Fire as an external accessibility redirect (not a system HOME replacement). Follow [`docs/amazon-fire-tv.md`](docs/amazon-fire-tv.md); never try to disable or uninstall Amazon's protected launcher.

2. **Backup Before Touching Anything & Reversible-Only Changes:**
   - Before disabling any package or modifying settings on a new TV, save a local recovery snapshot inside gitignored `./backup/` (`pm list packages -e`, `pm list packages -d`, `cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME`, and `settings get secure enabled_accessibility_services`).
   - **NEVER run `pm uninstall` on system packages** — always use reversible `pm disable-user --user 0 <pkg>` so `pm enable <pkg>` can restore every change cleanly.

3. **Wi-Fi Ownership Trap (`setupwraith` on Android 14 / Google TV):**
   - After factory setup, `com.google.android.tungsten.setupwraith` owns the saved Wi-Fi network.
   - **NEVER disable `setupwraith`** until `adb shell dumpsys wifi | grep -E "cname=|creatorName"` reports `android.uid.system:1000` (not `setupwraith`). Otherwise Android 14 deletes the Wi-Fi credentials immediately and drops ADB.
   - Fix: Instruct the user to **Forget** and **Reconnect** the Wi-Fi network on the TV first.

4. **Launcher Disable & Restore Order:**
   - HOME priority order: `com.google.android.apps.tv.launcherx` (2) > `setupwraith.RecoveryActivity` (1) > `com.gathin.tvhome` (0).
   - **Disable:** Always disable `setupwraith` **BEFORE** `com.google.android.apps.tv.launcherx` (otherwise `RecoveryActivity` takes over Home and causes a black screen / crash loop).
   - **Restore:** Always re-enable `com.google.android.apps.tv.launcherx` **BEFORE** `setupwraith`. (`LocalAdbClient.restoreStockLauncher` and `restore-all.ps1` enforce this.)

5. **Package-State Disk Flush (`WRITE_SETTINGS_DELAY`):**
   - After any `pm disable-user`, `pm enable`, or `settings put secure` change, run `adb shell sync` and advise waiting **15 seconds** before rebooting the TV box.

6. **Accessibility Services (`enabled_accessibility_services`):**
   - Must keep **both** services bound:
     ```text
     com.gathin.tvhome/.HomeKeyService:io.github.luyzfernando08.sleeptimer/.SleepService
     ```
   - Verify with `adb shell dumpsys accessibility | grep -E "Bound services|Service\[label=|Crashed"` — `Crashed services:{}` must be empty.
   - Launcher permissions required: `WRITE_SECURE_SETTINGS`, `ACCESS_FINE_LOCATION` (SSID on Android 14), `GET_USAGE_STATS`, `READ_TV_LISTINGS` (Watch Next), and notification listener `com.gathin.tvhome/.GuardRevival`.
   - Do not run third-party key mappers (e.g. Button Mapper) alongside `HomeKeyService` — they conflict with `FLAG_REQUEST_FILTER_KEY_EVENTS` and `gamepad_passthrough`.
   - For Android 14 Wireless Debugging, pair once (`adb pair <IP>:<PAIR_PORT>`) and pass `-TvHost <IP>:<CONNECT_PORT>`.

7. **Personalizing Visuals, Apps, Remote & Location for Any User:**
   - **No-rebuild toggles (in TV Settings / `FeaturePrefs`):** Vertical left-sidebar Launcher Settings, Glass style (7 presets incl. *Liquid Clear* with unified zero-seam bezel↔interior material & crisp rim optics across all 6 styles), continuous **Glass opacity slider (`0%–100%` in 5% steps)**, Frosted glass fill (`glass_frosted_fill`), Sharp corners (`sharp_corners`), **Wallpaper motion** (Ken Burns zoom/pan for static wallpapers + exact-frame video/motion pause sync behind menus, add-ons & Media Mini-Player glides), UI font picker (*Outfit / Inter / Manrope / System / Custom BYOF up to 35 MB via Phone QR with auto `opsz`*), Window animation style (6 GPU styles), Top bar & Control Center icon placement (incl. VPN) + per-pill Round/Wide toggle (unified LTR order `Inputs → Wi-Fi → Discover → Recents → App library`), Weather & screensaver city search + automatic Weather add-on sync (`WeatherLocationProvider`), Live refraction quality sliders (`240×135`–`Native 1080p`, up to `60 Hz`, plus *Behind-menu Hz*), Dock ambient glow (`dock_ambient_glow_mode`), Liquid Glass clock, Liquid Glass optics (`home_liquid_glass` — global across launcher, all 9 add-ons & quick bars), Home backdrop blur (`home_backdrop_blur`), Nested menu blur (`nested_menu_blur`), Live motion refraction, Aerial & Local/USB video/photo wallpapers + Picsum web photos, Universal `DreamService` screensaver picker (`ClockDream` / `dream_matcher.xml`), Always show Antenna / TNT in Inputs (`force_antenna_tnt`), in-app Remote button remapper (`RemoteKeys.sharedScan` TCL `KEY_UNKNOWN` support), UI click sounds, OLED screensaver drift, Watch from Screensaver, Discover region (`CZ/SK/DE/GB/US`), Reload launcher, OTA Updates.
   - **No-rebuild theme config (`my-theme/config.json` + `switch-theme.ps1`):** `dock_glass`, `dock_opacity`, `cinematic_home`, `ambient_glow`, `app_glow`, `glass_style`, `fade_rows`, `advanced_effects`, `reduced_motion`, `glow_snap`, `columns`, `dock_apps`, `app_labels`, `app_keys`, `wallpaper_moods`.
   - **Build-time config (`patches/launcher-config.xml`):** `latitude`, `longitude`, `weather_city` (lines 503–505, default `Prague`).
   - **Shader tuning (rebuild required):** Rim refraction/tint/opacity live in `LIQUID_GLASS_PANEL_AGSL` inside `ExpressiveGlass.java` (launcher) and all patched `GlassKit.java` copies (must stay synchronized and preserve `0 <= premul.rgb <= outA`).
   - **Modular Add-on Selection & Visual Matching (`cleanyourtv/addons/`):** The 8 bundled add-ons are only a customizable default — users may skip them (`-SkipAddons`), uninstall any subset, or add any of the **40+ upstream CleanYourTV add-ons** (`cleanyourtv/addons/README.md`). Before installing an upstream add-on, check its `README.md` for required permissions and OS/hardware compatibility (e.g., `bluetooth-toggle` is Android ≤12 only; `sources` targets integrated multi-HDMI TVs). To visually match a newly added add-on to Matcher's Liquid Glass 2.0 UI, copy `GlassKit.java` (changing only line 1 `package ...;`, UTF-8 without BOM), apply `Theme.GlassOverlay` + `GlassKit.installModal(...)` to its Activity/settings UI (leave full-screen Canvas screensavers/DreamServices untouched), mirror all changes under `patches/addons/<name>/`, and add its build/install/permissions to `apply-setup.ps1`. If removing `sleep-timer`, also remove `io.github.luyzfernando08.sleeptimer/.SleepService` from `enabled_accessibility_services` so `HomeKeyService` remains cleanly bound.

---

## 3. Liquid Glass & Rendering Invariants (DO NOT REGRESS!)

1. **Strict Porter-Duff Valid Premultiplied Alpha & Dark-TV Color Science in AGSL Shaders:**
   - In `LIQUID_GLASS_PANEL_AGSL` (both [`patches/ExpressiveGlass.java`](patches/ExpressiveGlass.java) and all 8 [`GlassKit.java`](patches/addons/brightness/app/src/main/java/io/github/maxhayim/brightness/GlassKit.java) copies), output RGB **MUST NEVER exceed output alpha** (`0 <= premul.rgb <= outA <= 1`).
   - Always combine specular & refracted glass using proper Porter-Duff `SrcOver`:
     ```glsl
     float outA = clamp(specAlpha + refractAlpha * (1.0 - specAlpha), 0.0, 0.96);
     half3 premul = clamp(specCol * half(specAlpha) + refracted * half(refractAlpha * (1.0 - specAlpha)), half3(0.0), half3(outA));
     ```
   - Violating `premul <= outA` causes hardware layer (`LAYER_TYPE_HARDWARE`) FBO compositing to look brighter than direct rendering and flash when animations end.
   - **No light-mode white lift on dark TV pixels:** `applyVibrancyAndAdapt` protects highlights above `luma > 0.68` without injecting white haze into dark pixels, keeping dark glass rims deep crystal.

2. **4-Layer Optical Backdrop Hierarchy & Frame-0 Invalidation:**
   - **Layer 0 (Base):** Wallpaper / HeroArt (`homeWallpaperRefraction`) or External App (`overlayRefraction`).
   - **Layer 1 (Home Chrome):** Dock (with interactive ripple), Top Pills, Liquid Clock → strictly sample Layer 0.
   - **Layer 2 (Primary Modals / Overlays / Add-ons):** Sample `homeLiveRefraction` over Home or `overlayRefraction` over external apps.
   - **Layer 3 (Nested Context Menus & Sub-Dialogs):** Sample `nestedRefraction` (composited Layer 0 + dimmed parent panel + softly blurred parent children). `Motion.glidePanel` and `GlassKit.glidePanel` **must always** call `invalidateCached(liquidTargets)` when `entering || !useHwLayer` (even with `LAYER_TYPE_HARDWARE`) so a popup shown before `setPanelContentBlur(true)` never freezes a stale Frame-0 RenderNode sampling Home icons.
   - **Sharp Home Mode (`home_backdrop_blur = false`, `v1.1.2`) & Sharp Nested Menu Mode (`nested_menu_blur = false`, `v1.2.1`):** When the user turns off full-screen Home backdrop blur in *Launcher Settings*, `MainActivity` skips `backdropBlurVeilHost` (leaving Home 100% razor-sharp, 0% dim); similarly, turning off **Nested menu blur** (`FeaturePrefs.KEY_NESTED_MENU_BLUR`) keeps parent modals 100% razor-sharp behind Layer-3 context menus/sub-dialogs. In both cases, every floating panel or nested popup automatically renders per-panel opaque frosted interior blur (`uInteriorFill = 1.0f`) + style-matched frosted body tint cached once in a hardware `RenderNode` compositing layer (`panelCacheNode`, released in `onViewDetachedFromWindow`) for 0.15 ms / 60 FPS D-pad navigation, paired with untouched crisp `960×540` / `640×360` optical rim refraction. `MainActivity.attachAddonBackdropExtras` forwards `EXTRA_OVER_SHARP_BACKDROP`, `EXTRA_NESTED_MENU_BLUR`, `EXTRA_LIQUID_OPTICS`, and `EXTRA_LOCALE` so all 8 `GlassKit` add-ons (including `QuickActivity` overlays) mirror launcher optics, blur preferences, and locale identically.
   - **60 FPS Dock Color Glides, Scroll Clip & No-Wallpaper Hygiene (`v1.2.1`):** `DockDecoration` separates ambient/HeroArt tint glides into a lightweight `DockTintOverlayView` above the `LAYER_TYPE_HARDWARE` `DockBackdropView` AGSL rim cache (`420 ms` cubic S-curve, 0 missed vsyncs) and syncs `setClipBounds` + `TopFade`-matched scroll fade on every scroll frame (`OnScrollListener`) so the Dock glass never overflows above the grid or lingers after its icons fade out. Switching to *No wallpaper* in `WallpaperPlayer` immediately clears `ExpressiveGlass.homeWallpaperRefraction` and resets the Material You seed (`DEFAULT_SEED_RGB`).
   - **3-Tier Seamless Reload & Post-OTA Recovery (`v1.2.1`):** Tier 1 hot-reloads wallpapers, Picsum, clock, animations, dock opacity, glow, and remote keys live on `MainActivity.onResume()` with zero flicker; Tier 2 (`smoothRecreate()`) crossfades structural layout changes (`columns`, `rowsBelowDock`, themes) while preserving exact focused tile slot; Tier 3 (`ReloadReceiver` `com.gathin.tvhome.ACTION_RELOAD` + `ServiceRepair.forceRebindAfterUpdate()`) handles Android 14 `MY_PACKAGE_REPLACED` post-OTA Accessibility service re-binding.

3. **Hardware-Cached Material 3 Expressive Nested Blur (`ExpressiveBlurVeilDrawable`):**
   - Both `ExpressiveGlass` and `GlassKit` render nested parent-panel defocus on API 31+ using a 2-`RenderNode` pipeline mounted on `panel.getOverlay()`: inner `effectNode` applies native Skia GPU Gaussian blur (`NESTED_BLUR_RADIUS_DP = 28dp`) chained with `BACKDROP_AGSL`, and outer `cacheNode` caches that output **once** via `setUseCompositingLayer(true, null)` with native `setOutline`/`setClipToOutline(true)`.
   - Never animate nested blur by mutating per-child `View.setRenderEffect(...)` radii frame-by-frame (causes Mali GPU rebuild stutter and visible stepping).

4. **Zero Home Wallpaper Leakage Over DRM / External Apps:**
   - In `ExpressiveGlass.PanelDrawable.drawLiquidGlass`:
     - When `smoked == true`, use `overlayRefraction` if available; fall back to Home's `activeRefractionBackdrop()` **ONLY when `MainActivity.isHomeVisible()` is `true`**. When an external/DRM app is in foreground (`!isHomeVisible()`), return `null` so smoked overlays never leak Home wallpaper colors.
   - All overlay Activities (launcher + all 8 add-ons) use `Theme.GlassOverlay` (`windowIsTranslucent=true`, `windowBackground=@android:color/transparent`, `windowAnimationStyle=@null`) and handle `onNewIntent` on `singleTask` launch modes.

5. **Zero Frame-0 Snap & Zero Scroll Jump on Floating Windows (`computeScreenOrigin`):**
   - On Android 14, `View.transformMatrixToGlobal` on floating `Dialog`/`PopupWindow` views already includes window origin `(winOffX, winOffY)` — adding `winOff` a second time shifts refraction during scroll/re-layout. Always compute screen origin via `(hostTrans - rootTrans) + winOff` (`ExpressiveGlass.computeScreenOrigin`), with `WindowManager.LayoutParams` gravity fallback when `scrLoc == (0, 0)` on Frame 0.
   - `MediaMiniPlayerDialog` uses a full-screen `MATCH_PARENT × MATCH_PARENT` transparent `backdrop` `PopupWindow` plus direct GPU drawing (`allowHwLayer = false` in `Motion.revealTopCornerCard`/`dismissTopCornerCard`).

6. **Seamless Backdrop Blur Handoffs, Input Parity & Shared `GlassKit.java`:**
   - Chained Home popups/modals (`Folder ↔ Add Apps / Rename`, `Tile Menu → Folder Picker → New Folder`, `Top Menu → Inputs / Settings`) must call `MainActivity.holdBackdropBlurForHandoff()` (and `OverlayActivity.finishForHandoff()` when leaving `OverlayActivity`).
   - Every standalone `PopupWindow` and `Dialog` must explicitly attach `PointerSupport.install(host)` and `UiClickSound.attachFocusSound(host)`.
   - All patched add-ons (the 8 defaults plus any added upstream add-ons) must contain identical `GlassKit.java` implementations differing **only in line 1 (`package ...;`)**. Sync across every patched add-on (UTF-8 without BOM) and mirror into `patches/addons/<name>/`.

7. **UI Font Roles (`UiFont.java`, theme `font`, live Settings picker & BYOF custom `.ttf`/`.otf`):**
   - Text built in code must take its typeface from `UiFont.get(ctx, R.string.font_*)`, or `UiFont.family(ctx, "sans-serif-medium", R.string.font_medium)` where a system family is the intended default — never `Typeface.create(...)` or `getFont(R.font.outfit_*)` directly — so any active font (`outfit` | `inter` | `manrope` | `system` | `custom`) reaches it. Layout XML keeps using the `@string/font_*` roles; `UiFont.install()` (from `TvHomeApp` and `ClockDream`) swaps them only while a non-default font is chosen, so the default path stays untouched. Custom user-uploaded fonts (`.ttf` / `.otf` via Phone QR or `custom-font.ttf` / `font.ttf` in theme dir) automatically detect OpenType `fvar` variable axes for full thin/light/regular/medium weight rendering.

---

## 4. Key Source Map (`patches/`)

| File(s) | Responsibility |
|---|---|
| `ExpressiveGlass.java`, `Motion.java`, `FocusRingController.java`, `GlassView.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `LiquidClockView.java` | 3D Liquid Glass AGSL shader engine, backdrop capture/blur veil, vsync glide curves, spring Fresnel focus ring, beveled clock |
| `MainActivity.java`, `AppAdapter.java`, `TileSheenDrawable.java`, `WallpaperPlayer.java`, `WallpaperMood.java`, `PicsumWallpapers.java`, `HeroArt.java`, `TileFitTest.java` | Home screen, dock, 16-layout (`4–7 × 0–3`) tile fit engine, 3D tile spring tilt/sway/sheen, seasonal/mood & Picsum.photos web wallpapers, tile/folder context menus, Add-Apps & Rename dialogs |
| `OverlayActivity.java`, `QuickSettingsActivity.java`, `LauncherSettingsActivity.java`, `LauncherFeatureSettings.java` | Translucent overlay hosts for Recents, App Library, Folders, Discover, Control Center, and Settings |
| `FolderDialog.java`, `AppLibraryDialog.java`, `RecentsDialog.java`, `MediaMiniPlayerDialog.java`, `DiscoverDialog.java`, `QrSetupDialog.java` | All major glass modals, carousels, mini-player, and nested popovers |
| `HomeKeyService.java`, `InputKeyService.java`, `RemoteKeys.java`, `RemoteMapperDialog.java`, `GamepadPassthrough.java`, `PointerSupport.java`, `UiClickSound.java` | Three-level (`tap`/`double:`/`hold:`) remote key interception, in-app "Learn Button" remapper, game controller passthrough, air-mouse hover, click sounds |
| `ClockScene.java`, `ClockActivity.java`, `ClockDream.java`, `dream_matcher.xml`, `AerialCatalog.java`, `AmbientWeather.java`, `ImmichSyncManager.java` | 4K HEVC / 1080p Aerial video & photo screensaver + Android TV `DreamService` registration, favorite loops, runtime-overridable weather/sunrise, OLED drift, Immich sync |
| `TvTunerInputs.java`, `TvTunerInputsTest.java` | Universal Android TV TIF broadcast tuner discovery (*Antenne TNT* / DVB-T / ATSC / Cable / Satellite), pseudo-tuner filtering, and clean display labels |
| `WatchNextRepository.java`, `TrendingPicksRepository.java`, `TraktClient.java`, `PlexClient.java`, `HomeAssistantClient.java`, `HaCameraOverlay.java`, `QrConfigServer.java`, `QrBitmap.java` | Discover providers, Home Assistant API client & live `camera.*` PiP overlay, ephemeral LAN QR setup web editor (keys, remote buttons, weather, labels, hidden apps, wallpaper upload, Picsum, `config.json` export/import) |
| `LocalAdbClient.java`, `CrashWatchdog.java`, `TvHomeApp.java`, `SelfUpdater.java`, `ServiceRepair.java`, `ReloadReceiver.java`, `FeaturePrefs.java` | Loopback ADB permission/restore client, crash-loop protection, OTA GitHub Releases updater (`manifest.json` + `MY_PACKAGE_REPLACED` `ServiceRepair`), 3-tier reload receiver, persistent preferences |
| `UiFont.java`, `UiFontTest.java`, `inter.ttf`, `inter_*.xml`, `INTER-OFL.txt`, `manrope.ttf`, `manrope_*.xml`, `MANROPE-OFL.txt` | UI font engine (`outfit` / `inter` / `manrope` / `system` / `custom` BYOF `.ttf`/`.otf`): `font_*` role mapping, OpenType `fvar` variable weight support, live preview picker & `LayoutInflater.Factory2` |
| `patches/locales/values*/strings_matcher.xml`, `patches/locales_config.xml`, `LocaleIntegrityTest.java` | Complete 31-locale Matcher string overlays beside untouched upstream `strings.xml` + automated format-specifier & XML validator test |

---

## 5. Build, Test & Verify Commands

```powershell
# 1. Run all 420 JVM unit tests + build release launcher APK
$env:JAVA_HOME = (Get-ChildItem .\toolchain\jdk\jdk-17* -Directory | Select-Object -First 1).FullName
$env:ANDROID_HOME = "$PWD\toolchain\android-sdk"
Push-Location .\cleanyourtv\launcher
.\gradlew.bat testReleaseUnitTest assembleRelease --no-daemon
Pop-Location

# 2. Build all 8 add-on release APKs
foreach ($a in @('brightness','sleep-timer','headphones','bluetooth-connect','quiet-hours','weather','world-clock','capacity-stats')) {
    Push-Location ".\cleanyourtv\addons\$a"
    .\gradlew.bat assembleRelease --no-daemon
    Pop-Location
}

# 3. Regenerate unified git diff after syncing modified files into patches/
git -C .\cleanyourtv diff --binary --output="$PWD\patches\appletv-frosted-glass.patch"
```

- Always write PowerShell-generated files as **UTF-8 without BOM** (`New-Object System.Text.UTF8Encoding($false)`).
- Never commit device dumps, serial numbers, personal LAN IPs, or personal API tokens.
- **Release-pinned visual gallery:** Screenshots live in `docs/gallery/v<release>/` and are indexed in `docs/GALLERY.md` (plus hero previews in `README.md` / `docs/README-cs.md`) explicitly tagged with the release version (`v1.2.5`, preserving the `v1.2.2`, `v1.1.2`, and 43-screen `v1.1.1` reference sets). When shipping a future UI-changing release, capture new/changed screens into `docs/gallery/v<new-release>/`, anonymize any personal city/IP/SSID, and update the gallery release tag so screenshots never go silently stale.

---

## 6. Sharing Bugs, Performance Findings & Fixes Upstream (Ask the User First)

When assisting a user on their own TV or box, if you uncover a **reproducible bug**, **performance / frame-rate / GPU jank finding**, **device-specific quirk** (e.g., new TV model compatibility, remote scancodes, or protected vendor packages), **translation fix**, or **code optimization** that could help other Matcher users:

- **Proactively — but politely — offer** to help the user share the finding upstream on `ryslavy/matcher` (**never** open issues, discussions, or PRs automatically without the user's explicit approval):
  - **Bugs, performance/FPS findings, or device compatibility reports:** Offer to draft an anonymized report for **[GitHub Issues](https://github.com/ryslavy/matcher/issues/new/choose)** (including device model, Android SDK, Matcher version, and sanitized `logcat` / `dumpsys gfxinfo` notes).
  - **Working code fixes, optimizations, translations, or device presets:** Offer to prepare a clean **[Pull Request](https://github.com/ryslavy/matcher/pulls)** following [`CONTRIBUTING.md`](CONTRIBUTING.md).
  - **Ideas, benchmarks, setup tips, or open feedback:** Point the user to **[GitHub Discussions](https://github.com/ryslavy/matcher/discussions)**.
- **Privacy first:** Before drafting any report or PR, always strip personal LAN IPs, Wi-Fi SSIDs, hometown coordinates, device serial numbers, and API keys/tokens.
