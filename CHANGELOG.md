# Changelog & Feature → Files Map

All notable Matcher releases, with an explicit **Feature → Files Map** so users and AI agents following [`UPDATE.md`](UPDATE.md) can either update everything cleanly or cherry-pick a single feature without re-running debloat or touching personal themes.

---

## `v1.3.6` — Unified Zero-Seam Liquid Glass Material, 0–100% Opacity Slider, Ken Burns Wallpaper Motion, Vertical Settings Sidebar, New Liquid Ribbon "M" Icon & Codebase Audit

### Highlights
- **Unified Zero-Seam Liquid Glass 2.0 Material & Consistent Crisp Rim Optics (`ExpressiveGlass`, `DockDecoration`, `FrostedPillDrawable`, `GlassKit` across all 9 add-ons, `MainActivity`, `ExpressiveGlassTest`):**
  - Unified bezel↔interior rendering across **all 6 glass styles** (*Frosted Tonal*, *Pure Black / Obsidian*, *Frost White*, *Clear Crystal*, *Chromatic Tint*, and *Liquid Clear*), both **Home backdrop blur ON & OFF**, nested Layer-3 context menus, external-app overlays, and **all 9 modular add-ons** (`GlassKit`) — eliminating bezel↔interior transition seams, removing 3-shade black banding on the Obsidian Dock, and keeping overlay text sharp and legible over external apps.
  - Kept `uSharp` crisp across all 6 glass styles (even when *Home backdrop blur* is ON) AND on **Screensaver static wallpapers** (`ClockScene.buildWallpaperRefraction`, fixing `prefilterSharp = false`, preserving Ken Burns motion on rotations, and seeding Home wallpaper before Frame-0 media binding) so **Dock, Top Pills, Media Mini-Player, Screensaver Now Playing card, and Liquid Clock** get identical crisp Liquid Glass prism refraction on curved bezels as large menus, context menus, and screensaver video; also aligned `Clear` (`STYLE_CLEAR`) proportional crystal clarity 1:1 across Dock, Top Pills, and Panels.
  - Fixed **Dock ambient glow** (*Barevná záře za dockem*) propagation so Media Mini-Player, top-bar Settings long-press context menus, and live toggling inside Settings reflect the focused app's ambient glow immediately.
  - Added **live Material You color synchronization** across Home Dock/grid folder icons (`AppAdapter.refreshFolderBanners` in-place via `PAYLOAD_FOLDER_BANNER` on wallpaper changes, live video scene shifts, and resume), Control Center tiles/pills/drawer rows, and Launcher Settings when skipping or changing wallpapers (clearing stale `homeLiveRefraction` behind the blurred veil), and unified the luminous Liquid Glass Fresnel focus ring across all 6 glass styles (including Frost White at low opacity) in both Launcher (`GlassView`) and all 9 add-ons (`GlassKit`).
- **Continuous `0%–100%` Glass Opacity Slider (`Config`, `LauncherSettingsActivity`, `activity_launcher_settings.xml`, `ExpressiveGlass`, `DockDecoration`, `FrostedPillDrawable`, `GlassKit`, `DockOpacityTest`):**
  - Replaced the discrete `30%–100%` opacity choice with a smooth 21-stop **`0%–100%` slider (5% steps)** driving continuous opacity curves across Launcher, Dock, Top Pills, all modals/overlays, and all 9 modular add-ons live.
- **Ken Burns Wallpaper Motion, Behind-Menu Hz Slider & Exact-Frame Video/Motion Pause Sync (`WallpaperMotion`, `WallpaperPlayer`, `ClockScene`, `ExpressiveGlass`, `MainActivity`, `GlassKit`, `FeaturePrefs`, `LauncherFeatureSettings`, `V128FeaturesTest`):**
  - Added a **Wallpaper motion** toggle (gentle Ken Burns slow zoom & pan for static wallpapers on Home & Screensaver — never applied to video wallpapers) backed by zero-copy GPU matrix live Liquid Glass refraction across Home Dock, Top Pills, Liquid Clock, Media Mini-Player, modals, and all 9 add-ons.
  - Added a **Behind-menu refraction Hz** slider in *Settings → Appearance → Live refraction quality* so users can tune background refresh rate behind open popups/menus.
  - Added **exact-frame pause & resume synchronization** for both static Ken Burns motion and live Aerial / Local & USB video wallpapers behind large menus, all 9 add-ons, and during Media Mini-Player wobbly focus glides — resuming smoothly from the exact same frame without skipping forward.
- **New Liquid Glass Ribbon "M" Brand Identity & Vertical-Sidebar Launcher Settings (`ic_matcher_squircle.png`, `ic_launcher.jpg`, `ic_launcher_fg.jpg`, `banner.jpg`, `docs/gallery/v1.3.6/00-matcher-banner.jpg`, `activity_launcher_settings.xml`, `LauncherSettingsActivity`):**
  - Replaced Matcher's icon and 16:9 Android TV banner with the new iOS-style **Liquid Glass Ribbon "M"** squircle identity.
  - Redesigned **Launcher Settings** from a crowded horizontal top tab bar into a **scrollable left vertical sidebar** for faster 2D D-pad navigation and room for upcoming sections.
- **Local & USB Photo/Video Dialog Overhaul (`LauncherFeatureSettings`, `LocalPhotoCatalog`, `LocalVideoCatalog`, 36 locales):**
  - Eliminated focus/item edge clipping inside Local & USB photo and video pickers, added right-side **Delete** (`×`) buttons with confirmation for local/QR media, unified **Local & USB** naming across all 36 languages, and replaced *Cancel* with properly centered **Close** buttons.
- **Hebrew / RTL Horizontal D-Pad Navigation Fixes (`FocusRingController`, `RecentsDialog`, `MediaMiniPlayerDialog`, `QuickSettingsActivity`, `LauncherSettingsActivity`, `RecentAppsTest`, `MediaSessionsTest` — fixes [#8](https://github.com/ryslavy/matcher/issues/8)):**
  - Replaced `rtl_app_grid`/`rtl_menu_bar`-inverted edge-consumption logic on horizontal `LinearLayout` rows with physical rendered X-center neighbor resolution (`FocusRingController.moveHorizontalFocusInRow` / `findPhysicalHorizontalNeighborIndex`), eliminating the Hebrew/RTL D-pad focus trap on the **Recents** carousel footer (`Close app · App info · Close all`, mirrored to RTL reading order in Hebrew) as well as **Media Mini-Player** transport controls & source chips and progress-bar scrubbing.
  - Aligned **Control Center** 2-column tile reordering (`FocusRingController.twoColumnGridMoveTarget`) and **Launcher Settings** sidebar/opacity-slider horizontal navigation with each container's actual rendered layout direction so horizontal keys always match on-screen direction without `android:supportsRtl`.
- **Codebase Stability, Security & Performance Audit + 7 Upstream CleanYourTV Fixes (`apply-setup.*`, `update.*`, `restore-all.*`, `.github/workflows/release.yml`, Launcher & all 9 add-ons):**
  - Integrated 7 upstream CleanYourTV reliability fixes (including `sleep-timer` `Schedule` and `quiet-hours` `CapService` updates) alongside a full codebase bug, resource-leak, lifecycle, and concurrency audit across Launcher, all 9 add-ons, and deployment scripts (safe `launcherx`-before-`setupwraith` restore guard, 9-addon + `HomeKeyService` preservation in `update.*`, and `36`-locale validation).
  - **`492/492`** Launcher JVM unit tests + Radio add-on unit tests + **`315/315`** add-on locale validations passing (`36` languages, `27/27` synced `GlassKit.java`, `0` UTF-8 BOM, Launcher signed **v1+v2+v3** at `versionCode 103063` and all 9 add-ons at `versionCode 103062`).

### Feature → Files Map (`v1.3.6`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Unified Liquid Glass Material, Crisp Rim Optics & 0–100% Opacity Slider** | `ExpressiveGlass.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `Config.java`, `MainActivity.java`, `LauncherSettingsActivity.java`, `activity_launcher_settings.xml`, `ExpressiveGlassTest.java`, `DockOpacityTest.java`, `patches/addons/*/GlassKit.java` | **Yes (all 9)** |
| **Ken Burns Wallpaper Motion, Behind-Menu Hz & Synced Video/Motion Pause** | `WallpaperMotion.java`, `WallpaperPlayer.java`, `ClockScene.java`, `ExpressiveGlass.java`, `MainActivity.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `V128FeaturesTest.java`, `patches/addons/*/GlassKit.java` | **Yes (all 9)** |
| **New Liquid Ribbon "M" Icon/Banner & Vertical Settings Sidebar** | `ic_matcher_squircle.png`, `ic_launcher.jpg`, `ic_launcher_fg.jpg`, `banner.jpg`, `ic_launcher_bg.xml`, `activity_launcher_settings.xml`, `LauncherSettingsActivity.java`, `docs/gallery/v1.3.6/00-matcher-banner.jpg` | No |
| **Local & USB Media Dialog Overhaul (Delete, Clipping Fix, Unified Naming)** | `LauncherFeatureSettings.java`, `LocalPhotoCatalog.java`, `LocalVideoCatalog.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Hebrew / RTL Horizontal D-Pad Navigation Fixes (#8)** | `FocusRingController.java`, `RecentsDialog.java`, `MediaMiniPlayerDialog.java`, `QuickSettingsActivity.java`, `LauncherSettingsActivity.java`, `RecentAppsTest.java`, `MediaSessionsTest.java` | No |
| **Upstream Reliability Fixes & Codebase Audit** | `apply-setup.py`, `apply-setup.ps1`, `update.py`, `update.ps1`, `update.sh`, `restore-all.py`, `restore-all.ps1`, `patches/addons/sleep-timer/.../Schedule.java`, `patches/addons/quiet-hours/.../CapService.java`, Launcher & add-on bugfixes | **Yes (all 9)** |

---

## `v1.3.5` — Language-Proof 2-Row Responsive Top Bar, Auto-Size Hero Titles, Universal Control Center Backdrop Skip & Visual Gallery Refresh

### Highlights
- **Language-Proof 5-Stage Responsive Top Bar & Auto-Stacked Date (`MainActivity`, `activity_main.xml`, `activity_main-iw.xml`, `V128FeaturesTest`):**
  - Replaced the fixed `256 dp` left-block width estimate with live clock/AM-PM/date measurement and a 5-stage layout solver (`computeSmartTopBarPlan`) enforcing a strict **No-Gibberish Invariant** — eliminating `"MONDA…"` date truncation, 1-letter wide-pill stubs (`I…`, `R…`, `S…`), and empty wide rectangles.
  - Automatically stacks the date cleanly below the clock across the full header width whenever wide pills need room (reclaiming ~`200+ dp` while keeping `PM`, `|`, and `date` aligned on one crisp baseline when inline).
  - Fits all 7 English wide pills in one sleek compact row, and **automatically wraps into 2 balanced right-aligned rows (`82 dp` tall ≤ `99.5 dp` left clock+date column = zero extra vertical height!)** for longer locales (`cs`, `de`, `fr`, `ru`, `el`, `pt`, etc.) or when the 8th Media Vinyl pill appears — with full 2D D-pad navigation (`↑/↓/←/→`) and dead-centered Vinyl (`26 dp`) and `top_bar_apps` (`22 dp`) padding in both 1-row (`42 dp`) and 2-row (`38 dp`) modes.
- **Responsive Auto-Size Hero Titles Above the Dock (`MainActivity`, `V128FeaturesTest`):**
  - Added `computeHeroTitleSp` + locked bottom-baseline `minHeight` on `heroName` so short app & folder titles keep full dramatic `68 sp` (Cinematic) / `48 sp` typography while longer titles (e.g., *"Screen Recording App"*) scale down smoothly without `"…"` truncation or vertical shelf bounce.
- **Universal Wallpaper & Video Skip + Save Current Web Photo Inside Control Center's Settings Drawer (`QuickSettingsActivity`, `WallpaperPlayer`, `PicsumWallpapers`, `LocalVideoCatalog`, `MainActivity`, `V128FeaturesTest`):**
  - Removed the intrusive `aerialQuickRow` strip from between Control Center's 6 tiles and bottom bar so Control Center's main panel stays clean, symmetrical, and scroll-free (even when a live Media strip is shown).
  - Added a contextual first row inside the expandable **Settings** drawer at the bottom of Control Center covering all 5 rotatable wallpaper/video modes: **Next Aerial video**, **Next local video** (now advancing cleanly across your local/USB video library even if a single `uri:` file was previously picked when 2+ clips exist), **Load new web photo now** (Picsum), and **Next photo** (Local/USB galleries & multi-file themes) — crossfading live behind Control Center without closing it, and hiding automatically when nothing can be skipped.
  - Added a contextual **Save current web photo** (`ic_download`) row right beneath it whenever **Picsum random web wallpapers** is active and cached: saves the exact currently displayed 1080p photo in one click directly into Matcher's **Local & USB photos** gallery (`wallpapers/picsum-<id>.jpg`, also accessible via Phone QR Setup), with duplicate protection and a live **`Saved ✓`** status badge that clears automatically when you load a new photo.
- **Recents Silent Batch Force-Stop & Focus Overhaul (`LocalAdbClient`, `RecentApps`, `RecentsDialog`, `AppForceStopper`, `HomeKeyService`, `RecentAppsTest`):**
  - Added single-socket silent loopback ADB batch force-stop (`LocalAdbClient.forceStopBatchSilent`) for **Close all** (~150–250 ms, zero Android TV Settings screen flashes when loopback ADB is authorized), serialized single-app & batch kills on a dedicated executor, re-stamped dismissal timestamps post-kill so overlay-closed apps never bounce back into Recents, and aligned `LocalAdbClient.isSafeForceStopPackageName` to never kill system Settings (`com.android.tv.settings`, `com.android.settings`, `com.xiaomi.mitv.settings`).
  - Fixed single-app **Close app** in `RecentsDialog` so focus and the `GlassView` focus ring immediately advance to the next card (or cleanly switch to the empty state), live-refresh Free RAM after kill, and eliminate the Hold-OK context-menu dismiss race; hardened the non-ADB `AppForceStopper` fallback so cancelling with Back consumes the key and exits Settings cleanly.
- **Focus Ring Snap & Inputs Handoff Fix + `v1.3.5` Gallery (`MainActivity`, `docs/gallery/v1.3.5/`):**
  - Added `snapGlassToTarget()` on `onPause()` / `onWindowFocusChanged(false)` (completing `alpha = 1f` cleanly) plus `restoreGlassAfterWindowFocus()` and `glass.setAlpha(1f)` in `onTileFocused()` so clicking top pills via mouse/air-mouse or dismissing **Inputs** opened from Control Center overlay never leaves `GlassView` invisible or faint until revisiting the top bar.
  - Added 9 fresh 1080p **`v1.3.5`** screenshots in `docs/gallery/v1.3.5/` (showcasing live 4K Aerial *Liquid Clear*, 2-row wide pills, `3×2` Control Center + drawer skip, Media Mini-Player, Radio add-on, Discover, Recents, Folders, and 6-column App Library), with **`464/464`** launcher JVM unit tests passing.

### Feature → Files Map (`v1.3.5`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **5-Stage Responsive Top Bar, 2-Row Wrap & Baseline Fix** | `MainActivity.java`, `activity_main.xml`, `activity_main-iw.xml`, `V128FeaturesTest.java` | No |
| **Responsive Auto-Size Hero Title & Focus Ring Visibility/Snap** | `MainActivity.java`, `V128FeaturesTest.java` | No |
| **Universal Backdrop Skip & Save Current Picsum Photo in CC Drawer** | `QuickSettingsActivity.java`, `WallpaperPlayer.java`, `PicsumWallpapers.java`, `LocalVideoCatalog.java`, `MainActivity.java`, `ic_download.xml`, `locales/*/strings_matcher.xml`, `V128FeaturesTest.java` | No |
| **Recents Silent Batch ADB Force-Stop & Focus Overhaul** | `LocalAdbClient.java`, `RecentApps.java`, `RecentsDialog.java`, `AppForceStopper.java`, `HomeKeyService.java`, `RecentAppsTest.java` | No |

---

## `v1.3.4` — Local & USB Video/Photo Wallpapers, Phone QR Media Manager, Universal Screensaver Picker, Bidirectional App Library Sorting, Recents Grid & Polish

### Highlights
- **Local & USB Background Videos + Local & USB Photo Wallpapers + Phone QR Media Manager — Idea by `u/Issam-khalaf` (`LocalVideoCatalog`, `LocalPhotoCatalog`, `WallpaperPlayer`, `ClockScene`, `QrConfigServer`, `LauncherSettingsActivity`, `LauncherFeatureSettings`, `FeaturePrefs`, `Config`, `AndroidManifest`):**
  - Added **Local & USB videos** (`.mp4`, `.mov`, `.mkv`, `.webm`, `.m4v`): play background videos from TV internal storage, QR uploads, or USB flash drives (USB folders sorted first, Shuffle / Sequential order, single file / folder / all videos) with a **4-state placement target** (**Home & Screensaver / Home only / Screensaver only / Off**) so you can even play custom videos exclusively on the Screensaver while keeping a calm photo on Home — or turn them off in one click to return to Apple Aerial.
  - Added **Local & USB photos** (`.jpg`, `.jpeg`, `.png`, `.webp`): browse and rotate photos from TV storage, QR gallery uploads, or USB flash drives with configurable rotation intervals (`Off`, `5 min`, `15 min`, `30 min`, `1 h`, `3 h`, `24 h`), Shuffle / Sequential order, full Liquid Glass refraction & dynamic color seed, and cold-start Screensaver fallback.
  - Upgraded **Phone QR Setup** (`QrConfigServer`) with **multi-photo gallery upload** (up to 15 MB/photo), **250 MB disk-streamed background video upload** (fixed 16 KB buffer for 2 GB TVs, container magic validation, live `%` upload progress bar), a live TV free-storage indicator with an automatic **150 MB safety reserve**, and 1-click **Use / Play / Delete** management for every uploaded photo and video.
  - Added an **Aerial videos (screensaver)** toggle directly in **Settings → Wallpaper** (matching Control Center) and cleaned up **Settings → Wallpaper → Wallpaper** to show only clean top-level wallpaper sources with zero UI-thread disk scan.
- **Universal System Screensaver Picker & Respecting Custom Screensavers — Report by `u/Issam-khalaf` (`LocalAdbClient`, `RemoteKeys`, `LauncherFeatureSettings`, `FeaturePrefs`, `AndroidManifest`):**
  - Upgraded **Default screensaver** into a universal `DreamService` picker listing every installed screensaver on Android TV / Google TV 14 (Matcher, Google Ambient, Aerial Views, or custom third-party apps).
  - Manual screensaver triggers (Back, Control Center, remote shortcut) now respect the TV's chosen system screensaver by default (`Somnambulator` → Google TV 14 `pano.action.SLEEP` → Matcher fallback), with an optional toggle to always force Matcher's built-in clock.
- **Bidirectional App Library Sorting (`A–Z ↔ Z–A` & Install Date `↓ Newest ↔ ↑ Oldest`) — Idea by `@webipsum` (`AppLibraryDialog`, `LibraryApps`, `FocusRingController`):**
  - Added persistent bidirectional **A–Z ↔ Z–A** and **↓ Newest ↔ ↑ Oldest** (by `firstInstallTime`, alphabetical tie-break) header pills in App Library; focus stays on the pill so a second click reverses direction immediately, and fixed `GlassView` focus-ring resizing when a focused pill changes text width during layout.
- **Optional Recents Grid Layout (`Carousel / Grid`) — Suggestion by `@webipsum` (`RecentsDialog`, `FeaturePrefs`, `LauncherFeatureSettings`):**
  - Added **Settings → Controls → Recent apps layout** (*Carousel* or adaptive 1–4 column *Grid*). In Grid mode, single-app footer buttons are hidden (keeping centered *Close all* + subtle *Hold OK* hint) so scrolling down across rows never acts on the wrong app.
- **Home Sharp Corners, Full Backup/Restore, Diagnostics, Vinyl, Liquid Clock & Focus Ring Fixes — Reports by `@webipsum` (`AppAdapter`, `MainActivity`, `BackupManager`, `LibraryApps`, `Config`, `QuickSettingsActivity`, `SystemDiagnostics`, `RemoteMapperDialog`, `LiquidClockView`, `VinylDiscDrawable`):**
  - Fixed Home non-banner icons and Home folders ignoring **Sharp corners** (`AppAdapter` now uses a sharp-aware `ColorDrawable` instead of `tile_bg`'s hardcoded 16 dp corners, and toggling Sharp corners refreshes folder banners & overflow Dock outlines live).
  - Fixed **`matcher-backup.json`** to export & restore explicit Home additions/removals (`library_apps.txt` / `library_home_removed.txt`), dock/tile order (`Order`), and 7-column layouts without `Config.syncThemeChoices()` wiping restored preferences on reload.
  - Added live green/orange/red Wi-Fi status icon tinting on Control Center's **Network** row, redesigned the Control Center top-right shortcut area into a compact 2-row grid beside the clock (`2+2`, `2+3`, or `3+3` for 4–6 icons, saving ~`48 dp` vertically so all 6 tiles and bottom actions fit cleanly on screen without scrolling), and added **VPN** to **Settings → Appearance → Top bar & Control Center icons** (*Home / Control Center / Both / Hidden* + *Round / Wide* pill style on Home, with an interactive lock shortcut in Control Center that turns green when connected and opens your configured VPN app or Android VPN Settings).
  - Fixed **Vinyl disc** freezing while `MediaMiniPlayerDialog` is open over sharp Home (keeps spinning live and responds to Play/Pause in real time), fixed **Diagnostics** official add-on count (`9` including Matcher Radio), fixed **Remote buttons** focus-ring flash on scroll/focus, and decoupled **Liquid glass clock** from *Liquid glass optics* with instant live toggling on Home & Screensaver (including live video sampling when Optics is off).
- **36-Language Coverage & Expanded Unit Tests (`V128FeaturesTest`):**
  - Added native translations for all 36 new strings across all **36 launcher locales** (`0` BOM, valid XML), with **`459/459`** launcher JVM unit tests passing.

### Feature → Files Map (`v1.3.4`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Local & USB Videos / Photos & Phone QR Media Manager** | `LocalVideoCatalog.java`, `LocalPhotoCatalog.java`, `WallpaperPlayer.java`, `ClockScene.java`, `QrConfigServer.java`, `Config.java`, `FeaturePrefs.java`, `MainActivity.java`, `LauncherSettingsActivity.java`, `LauncherFeatureSettings.java`, `AndroidManifest.xml`, `patches/locales/values*/strings_matcher.xml` | No |
| **Universal `DreamService` Screensaver Picker** | `LocalAdbClient.java`, `RemoteKeys.java`, `LauncherFeatureSettings.java`, `FeaturePrefs.java`, `AndroidManifest.xml` | No |
| **Bidirectional App Library Sorting (`A–Z`/`Z–A` & Date)** | `AppLibraryDialog.java`, `LibraryApps.java`, `FocusRingController.java` | No |
| **Recents Grid Layout, 2-Row CC Header Grid, VPN Icon & Network Tint** | `RecentsDialog.java`, `QuickSettingsActivity.java`, `MainActivity.java`, `Config.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java` | No |
| **Sharp Corners, Backup/Restore, Vinyl, Liquid Clock & Diagnostics Fixes** | `AppAdapter.java`, `MainActivity.java`, `BackupManager.java`, `Config.java`, `LibraryApps.java`, `VinylDiscDrawable.java`, `LiquidClockView.java`, `SystemDiagnostics.java`, `RemoteMapperDialog.java` | No |

---

## `v1.3.3` — Unified 6-Column 16:9 App Library & Folders, Consistent Home/Control Center Icons, Wallpaper-None Blur Fix & TCL Remote Key Learning

### Highlights
- **TCL Remote App Button Learning Fix — PR #7 by `@artlp` (`RemoteKeys`, `RemoteKeysTest`):**
  - Added `RemoteKeys.sharedScan(keyCode, scanCode)` so Bluetooth remotes whose vendor app buttons all report Linux `KEY_UNKNOWN` (`scanCode == 240`, e.g. TCL `BT_RC833A_B5`) are learned and labeled by their distinct Android keycode instead of colliding on `scan:240` (while preserving scancode disambiguation for Sony BRAVIA and other remotes).
- **Unified 6-Column 16:9 Tile Grid in App Library & Folders — Issues #4 & #6 by `@webipsum` (`AppLibraryDialog`, `FolderDialog`, `AppAdapter`):**
  - Upgraded **App Library** to render uniform **16:9 TV banner cards** (matching Home & Folders, with centered icon fallback on a sleek gradient card for non-banner apps, label underneath, `TileSheenDrawable`, 3D tilt, and wobbly `GlassView` focus ring) at **6 apps per row**, and fixed HWUI `saveLayer` clipping when dropping or refocusing tiles during reorder by applying dim opacity directly to card/label views (with `hasOverlappingRendering = false` on the tile container) in both App Library and Folders.
  - Upgraded **Folders** (`FolderDialog`) to an adaptive **1–6 columns per row** 16:9 grid (1–2 apps render large `232×131 dp` cards in a compact `580 dp` glass panel, scaling smoothly through 3 / 4 / 5 columns up to **6 apps per row** at `120×68 dp` matching App Library, and resizing live when adding/removing apps).
- **Standardized Home & Control Center Icon Order + Status-Colored Wi-Fi + Media Mini-Player Mode — Issue #3 by `@webipsum` & feedback from `u/drkoskr` (`activity_main.xml`, `activity_main-iw.xml`, `QuickSettingsActivity`, `LauncherFeatureSettings`, `FeaturePrefs`, `MediaSessionTracker`, `MainActivity`):**
  - Aligned left-to-right shortcut order across Home, Control Center, and Settings to **`Inputs → Wi-Fi → Discover → Recents → App library`** *(followed by Settings on Home; RTL-mirrored in `activity_main-iw.xml`)*.
  - Added live Wi-Fi / Ethernet icon and online green / no-internet orange / offline red status tinting to the Control Center Wi-Fi button, matching Home.
  - Added a 3-mode **Media mini-player** setting inside **Top bar & Control Center icons** (*Playing & paused / Only while playing / Hidden*, localized in all 36 languages) so users can automatically hide lingering paused background sessions (such as Spotify) or disable the mini-player completely with zero app-specific hacks.
- **Wallpaper = "None" Backdrop Blur & Post-Update Refraction Sync Fix — Issue #5 by `@webipsum` (`MainActivity`, `WallpaperPlayer`):**
  - Fixed Home's backdrop blur disappearing when Wallpaper is set to **None** (both immediately when selecting *None* in Settings and when returning from fullscreen add-on previews such as World Clock) by collapsing the empty veil and applying the GPU `RenderEffect` cleanly onto `root` without racing `PixelCopy`.
  - Prevented post-update/reload launches on Android 14 from creating a duplicate `MainActivity` in a `type=standard` task alongside the `type=home` task (which could desync static `ExpressiveGlass.homeWallpaperRefraction` between visible wallpaper and Dock/top pills after wallpaper rotation), with instance deduplication and `WallpaperPlayer.start()` refraction self-healing.

- **Discover Polish & Long-Press "Open in…" App Chooser (`DiscoverDialog`, `TrendingPicksRepository`, `LauncherFeatureSettings`):**
  - Expanded `TrendingPicksRepository` to keep **all** TMDB-detected installed streaming services per title (plus Nuvio direct `nuvio://tmdb/...` deep-link when installed) instead of only the first match.
  - Added a frosted Liquid Glass **Hold OK / Menu → Open in…** context menu on every Discover poster showing real app icons for each matched installed app (and a *Direct* tag for direct deep-links).
  - Fixed focused episode & poster cards clipping under Discover's scroll edges (generous strip padding, fading edges, and automatic padded focus scrolling) and centered pill text vertically/horizontally inside Discover filter tabs (`All / Movies / TV`) and Settings dialog buttons (`Reset defaults / OK`).

### Feature → Files Map (`v1.3.3`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **TCL `KEY_UNKNOWN` (scan 240) Key Learning (PR #7)** | `RemoteKeys.java`, `RemoteKeysTest.java` | No |
| **Wallpaper = "None" Backdrop Blur Fix (#5)** | `MainActivity.java` | No |
| **Unified Icon Order, CC Wi-Fi Tint & Media Mini-Player Mode (#3)** | `activity_main.xml`, `activity_main-iw.xml`, `QuickSettingsActivity.java`, `LauncherFeatureSettings.java`, `FeaturePrefs.java`, `MediaSessionTracker.java`, `MainActivity.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **6-Column 16:9 Folders & App Library Redesign (#4, #6)** | `FolderDialog.java`, `AppLibraryDialog.java`, `AppAdapter.java` | No |

---

## `v1.3.2` — Customizable Home & Control Center Icons, Round/Wide Pill Styles, Weather Add-on Location Sync & World Clock Blur Fix

### Highlights
- **Customizable Home & Control Center Shortcuts + Per-Pill Round/Wide Styles (`FeaturePrefs`, `MainActivity`, `QuickSettingsActivity`, `LauncherFeatureSettings`, `activity_main.xml`):**
  - Added **Launcher Settings → Appearance → Top bar & Control Center icons**: independently place **Inputs**, **Wi-Fi**, **Recent apps**, **App library**, and **Continue Watching / Discover** on **Home**, in **Control Center**, **Both**, or **Hidden** (while **Settings** always stays on Home), and independently choose **Round (icon only)** (`42×42 dp` frosted circle) or **Wide (icon + short label)** for each of the 6 Home pills.
  - Added dynamic top-bar width budgeting (`fitTopButtonsToHeader`) so even enabling wide pills across multiple shortcuts never crushes the clock/date header, squashes Settings, or pushes the Dock off-screen.
  - Unified the default **Inputs** pill (`icon_only_inputs = true`) to match the exact round `42×42 dp` frosted glass shape of the other Home top-bar pills, and enabled placing the **Discover / Continue Watching** compass directly on the Home screen.
- **Automatic Weather Add-on Location Sync + On-TV City Search (`WeatherLocationProvider`, `AmbientWeather`, `FeaturePrefs`, `ClockScene`, `TvHomeApp`, `LauncherFeatureSettings`):**
  - Added a read-only `WeatherLocationProvider` to the **Weather** add-on (`io.github.sumyabazar1.weather`) so Matcher Launcher automatically mirrors the Weather add-on's configured city and coordinates for screensaver weather, sunrise/sunset, and day/night wallpapers.
  - Added **Launcher Settings → Wallpaper → Weather & screensaver location** with direct on-TV Open-Meteo city search (no API key, no phone needed), one-click **Sync from Weather add-on**, and **Reset to default**.
- **World Clock & Add-on Preview-Return Blur Fix (`GlassKit`, `MainActivity`, `ExpressiveGlass`):**
  - Fixed Home's blurred backdrop disappearing after returning from fullscreen sub-activities inside translucent add-ons (such as **World Clock → Preview screensaver → Back**) by broadcasting `ACTION_ADDON_RESUMED` from `GlassKit.Modal.onResume()` and restoring the backdrop blur veil in `MainActivity.onStart()`.
- **36-Language Coverage & Expanded Unit Tests (`V128FeaturesTest`, `LocaleIntegrityTest`):**
  - Added native translations for all 25 new top-bar, icon placement, and weather location strings across all **36 launcher languages** (`0` BOM), plus JVM unit tests for pill/icon placement helpers and pure-JVM Open-Meteo geocoding parsing.

### Feature → Files Map (`v1.3.2`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Round/Wide Pills & Home/Control Center Icon Placement** | `FeaturePrefs.java`, `Config.java`, `MainActivity.java`, `QuickSettingsActivity.java`, `LauncherFeatureSettings.java`, `activity_main.xml`, `activity_main-iw.xml`, `ic_discover.xml`, `launcher-config.xml`, `patches/locales/values*/strings_matcher.xml` | No |
| **Weather Add-on Location Sync & On-TV City Search** | `AmbientWeather.java`, `FeaturePrefs.java`, `TvHomeApp.java`, `ClockScene.java`, `QrConfigServer.java`, `LauncherFeatureSettings.java`, `AndroidManifest.xml`, `patches/addons/weather/.../WeatherLocationProvider.java`, `WeatherActivity.java`, `AndroidManifest.xml` | Yes (`weather`) |
| **World Clock / Add-on Preview-Return Blur Fix** | `ExpressiveGlass.java`, `MainActivity.java`, `GlassKit.java` (all 9 add-ons) | Yes (all 9 add-ons) |

---

## `v1.3.1` — 35 MB Streamed Custom Font Upload & Automatic Optical Sizing (`opsz`) for Variable Fonts

### Highlights
- **35 MB Disk-Streamed Custom Font Upload (`QrConfigServer`, `UiFont`, `UiFontTest`):**
  - Raised the Phone QR BYOF custom font limit from **20 MB → 35 MB** so full, unmodified multi-script variable fonts (such as ~21 MB `SF-Pro.ttf` or large CJK fonts) upload cleanly without requiring external subsetting.
  - Replaced in-memory `byte[]` buffering in `QrConfigServer.handleFontUpload` with a **16 KB disk-streaming pipeline** (`streamBodyToFile` + `UiFont.isValidFontFile` header-only SFNT validation + 90 s timeout), keeping RAM overhead constant even on 2 GB TV boxes.
- **Automatic Optical Sizing (`opsz`) for Custom Variable Fonts (`UiFont`):**
  - Inspects the OpenType `fvar` axis directory of uploaded variable fonts for the `'opsz'` axis — automatically applying Display optical sizing (`opsz 32` / `28`) to hero clocks & headers and Text optical sizing (`opsz 17`) to body/button UI labels when supported (with graceful fallback to `'wght'`-only).

### Feature → Files Map (`v1.3.1`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **35 MB Streamed Font Upload & `opsz` Axis Support** | `UiFont.java`, `UiFontTest.java`, `QrConfigServer.java` | No |

---

## `v1.3.0` — Typography Engine: Bundled Inter Variable Font, Live-Preview TV Font Picker & Custom Font Upload (BYOF `.ttf`/`.otf`)

### Highlights
- **Bundled Variable Inter Font (`inter.ttf`, `inter_{extralight,light,regular,medium}.xml`, `INTER-OFL.txt`, `UiFont`):**
  - Added official Google Fonts variable **Inter** (`wght` 100–900 + optical sizing `opsz` 14–32, SIL OFL 1.1) alongside existing **Outfit** (default), **Manrope** (PR #1), and **System** fonts — providing crisp display sizing (`opsz 32`) for the hero TV clock and legible UI sizing (`opsz 16`) across all 36 languages (including full Czech, Slovak, Polish, Greek, Cyrillic, and Vietnamese glyph coverage).
- **Live-Preview TV UI Font Picker (`LauncherFeatureSettings`, `LauncherSettingsActivity`, `UiFont`, `LiquidClockView`, all 36 locales):**
  - Added **Launcher Settings → Appearance → UI font** with all 5 choices (**Outfit**, **Inter**, **Manrope**, **System**, **Custom**) rendering each option and a `12:45` clock sample directly in its real typeface before selection.
  - Switching fonts applies instantaneously in-place across the open Settings sheet (`UiFont.reapplyTree()`, zero teardown or focus loss), triggers a smooth structural crossfade rebuild on Home, and invalidates `LiquidClockView` bevel normal maps automatically.
- **Bring Your Own Font — Custom `.ttf` / `.otf` Upload via Phone QR (`QrConfigServer`, `UiFont`, `FeaturePrefs`, `Config`):**
  - Added a **UI Font & Custom Font (.ttf / .otf)** card in Phone QR Setup supporting live font switching, custom font uploads (up to 20 MB, SFNT magic-byte validation + native `Typeface.Builder` decode verification before atomic commit), and one-click removal.
  - Automatically inspects the OpenType `fvar` table: variable fonts render native thin/light/regular/medium weights (`200`/`300`/`400`/`500`) from a single `.ttf`/`.otf` file, while static fonts synthesize weights cleanly on Android 9+ and always fall back gracefully on error. Also supports `font.ttf` / `font.otf` / `custom-font.ttf` / `custom-font.otf` in the theme directory.
- **36-Language Coverage & Expanded Unit Tests (`UiFontTest`, `LocaleIntegrityTest`):**
  - Localized all 11 new UI font strings across all **36 launcher languages** (`441/441` launcher JVM unit tests passing, `0` BOM).

### Feature → Files Map (`v1.3.0`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Inter Variable Font + BYOF Custom Font Engine** | `UiFont.java`, `UiFontTest.java`, `Config.java`, `FeaturePrefs.java`, `LiquidClockView.java`, `ids.xml`, `launcher-config.xml`, `inter.ttf`, `inter_*.xml`, `INTER-OFL.txt` | No |
| **Live-Preview TV Font Picker** | `LauncherFeatureSettings.java`, `LauncherSettingsActivity.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Phone QR Font Selector & `.ttf`/`.otf` Upload** | `QrConfigServer.java` | No |

---

## `v1.2.9` — CleanYourTV `v3.7.0` Sync, 36 Languages (`ja`/`el`/`sl`), Netflix/YouTube Glow Fix, Adopted USB `wait_storage`, Sleep Timer Late-Alarm Fix & Multi-User Safety Guards

### Highlights
- **36 Languages Across Launcher & All 9 Add-ons (`values-ja`, `values-el`, `values-sl`, `locales_config.xml`, `LocaleIntegrityTest`, `validate-addon-locales.py`):**
  - Added full native **Japanese (`ja`)**, **Greek (`el`)**, and **Slovenian (`sl`)** translations across Matcher Launcher (`strings_matcher.xml`) and all 9 modular GlassKit add-ons (`315/315` add-on locale resource sets + `36` launcher locales validated, `0` BOM, `100%` placeholder & CLDR plural parity).
  - Rebased cleanly onto upstream **CleanYourTV `v3.7.0`** (`e48b6130`), upgrading Slovak (`sk`), Latin American Spanish (`es-419`), and European Portuguese (`pt-PT`) base strings directly from upstream.
- **Vivid Netflix & YouTube Ambient Glow Fix (`AppAdapter`, `VividColorTest` — CleanYourTV PR #4675):**
  - Increased `AppAdapter.vividColor()` sampling resolution from `12×12` to `32×32` so thin red logos on white banners (Netflix, YouTube) preserve saturated red accents instead of averaging out to neutral grey.
- **Sleep Timer Late-Alarm Reliability Fix (`sleep-timer`: `AlarmReceiver`, `Timer` — CleanYourTV PR #4515):**
  - Added a 10-minute grace window (`Timer.due()`) and single-retry 60-second warning (`Timer.retryOnce()`) so Android TV devices under Doze or without exact-alarm grants no longer silently drop late sleep alarms and leave the TV on overnight.
- **Adopted USB Storage Support (`wait_storage` — CleanYourTV PR #4843):**
  - Added opt-in `wait_storage` switch (`Config`, `MainActivity`, `launcher-config.xml`, `WaitStorageTest`) so apps installed on adopted external USB storage automatically refresh once `ACTION_MEDIA_MOUNTED` fires (or after a 10 s timeout) without delaying Home startup.
- **Fire TV Appstore Tile & Google TV 14 Native Screensaver Fallback (`AndroidManifest`, `AppAdapter`, `RemoteKeys` — CleanYourTV PR #4658, #4813, #4698):**
  - Added Fire TV Appstore (`com.amazon.venezia`) discovery & launch support honoring custom `launch_actions` overrides.
  - Added `com.google.android.pano.action.SLEEP` fallback before `ClockActivity` in `RemoteKeys` for Google TV 14 devices whose native screensaver uses the Pano sleep action.
- **Hardware Safety Guards & Add-on Permission Polish (`LocalAdbClient`, `V128FeaturesTest`, upstream installers — CleanYourTV PR #4132, #4817):**
  - Added the **Skyworth/Coocaa multi-user crash guard** (`com.smartdevice.global.service` + `2+` Android users → keeps `launcherx` untouched and directs to Accessibility redirect instead of triggering RescueParty resets).
  - Verified Amlogic (`com.droidlogic.mboxlauncher`) & Coocaa (`com.coocaa.tvhome`) stock launcher recognition and wired Matcher Radio (`com.ryslavy.matcher.radio`) `APP_AUTO_START` into 1-click `LocalAdbClient` permission repair.

### Feature → Files Map (`v1.2.9`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **36 Languages (`ja`, `el`, `sl` + upstream `v3.7.0` `sk`/`es-419`/`pt-PT`)** | `locales_config.xml`, `LocaleIntegrityTest.java`, `patches/locales/values-{ja,el,sl}/strings_matcher.xml`, `patches/addons/*/…/values-{ja,el,sl}/*.xml`, `tools/validate-addon-locales.py` | Yes (all 9 add-ons) |
| **Netflix/YouTube `32×32` Vivid Ambient Glow Fix** | `AppAdapter.java` (+ upstream `VividColorTest.java`) | No |
| **Sleep Timer Late-Alarm Fix & CleanYourTV `v3.7.0` Base Sync** | `.github/workflows/release.yml` (`UPSTREAM_REF=e48b6130`) | Yes (`sleep-timer`, `bluetooth-connect`, `brightness`, `headphones`) |
| **Adopted USB `wait_storage` Switch** | `Config.java`, `MainActivity.java`, `launcher-config.xml` (+ upstream `WaitStorageTest.java`) | No |
| **Fire TV Appstore Tile & Google TV 14 Screensaver Fallback** | `AndroidManifest.xml`, `AppAdapter.java`, `RemoteKeys.java` | No |
| **Skyworth/Coocaa Multi-User & Amlogic Safety Guards + Radio Repair** | `LocalAdbClient.java`, `V128FeaturesTest.java` | No |

---

## `v1.2.8` — Scrollable Overflow Dock, Interactive System Screensaver, Full Mouse/Air-Mouse Support, 6 GPU Window Animations & Post-Update Reliability Fixes

### Highlights
- **Scrollable Overflow Dock (`DockOverflowIndicatorView`, `AppAdapter`, `DockDecoration`, `MainActivity`, `FeaturePrefs`, all 33 locales):**
  - Pin more apps to the Dock than the layout's column count (up to **16** apps) — turns the Dock into a smooth horizontal carousel with `calculateExtraLayoutSpace` (`2 × cellWidthPx`) so 3D tile tilt, wobbly `GlassView` focus ring, and color glides stay silky on every single step.
  - Shows a clean **Exceed dock slots?** dialog (*Add to dock* / *Replace existing slot* / *Cancel*) with a one-time explanation (`dock_overflow_hint_shown`) shown only on first use, plus *Remove from dock* in the tile menu.
  - Ultra-minimal auto-hiding scroll indicator: a single bare etched chevron (`‹` or `›`) shown **only** in the active movement direction (zero pill box, zero drop shadow) paired with an ambient-accent-reactive bottom liquid scrollbar that fades out cleanly at rest (`~900 ms`) or when leaving the Dock.
  - **Live Overflow Dock in *Replace existing slot*, *Edit dock*, and *Move / Reorder* modes:** Keeps the horizontal Dock carousel intact without flattening exceeded slots into Row 1 — `←`/`→` moves/selects cleanly across all pinned slots (including exceeded ones) and `↑`/`↓` crosses smoothly between Dock and Grid while preserving the current Dock slot count.
- **Interactive Automatic Android TV Screensaver (`ClockInputController`, `ClockDream`, `ClockActivity`, `ClockScene`):**
  - Unified manual Ambient Screensaver (`ClockActivity`) and automatic system Android TV `DreamService` (`ClockDream`, `setInteractive(true)`) via shared `ClockInputController`: skipping tracks (`←`/`→`), play/pause (`↓` / media keys), opening the active media app (`↑`), Aerial video skip/favorite (`★`), volume pass-through, and mouse control on the Now Playing card now work identically when the screensaver launches automatically on idle instead of immediately waking.
- **Full Mouse & Air-Mouse Support Across Launcher, Screensaver & All 9 Add-ons (`PointerSupport`, `AppAdapter`, `LauncherFeatureSettings`, `GlassKit`, Brightness & Sleep Timer `QuickActivity` / `Row`):**
  - Eliminated Android touch-mode's hover-to-focus double-tap trap so single left-clicks activate tiles, buttons, toggles, context menu items, and dock-edit slots immediately; right-click opens tile context menus or triggers native Back; mouse wheel scrolls lists/grids/carousels; and D-pad step sliders support direct click, drag-scrub, and wheel adjustments everywhere.
- **6 GPU 60 FPS Window Animation Styles (`Motion`, `FeaturePrefs`, `ExpressiveGlass`, `TvHomeApp`, `MainActivity`, `QuickSettingsActivity`, `LauncherFeatureSettings`, `GlassKit`, all 33 locales):**
  - Selectable live in *Settings → Appearance → Window animation* and synced across Launcher modals, Control Center, and all 9 `GlassKit` add-ons: **Liquid Rise**, **Depth Zoom**, **Side Slide**, **Elastic Pop**, **Soft Fade**, and **Instant Fade**.
- **Android 14 Post-Update Remote Lag & Runaway Key-Repeat Fix (`ServiceRepair`, `SelfUpdater`, `HomeKeyService`):**
  - Fixed a subtle Android 14 bug where replacing the launcher APK left `HomeKeyService` simultaneously in `Bound services` and `Crashed services`, causing `KeyEventDispatcher` to stall every remote key for `500 ms` and trigger synthetic 4–5× repeat jumps.
  - `ServiceRepair` now tracks `PackageInfo.lastUpdateTime`, performs a clean post-settle off/clear/re-enable cycle (`goAsync()` in `SelfUpdater`), and `HomeKeyService` includes an automatic `>= 430 ms` stale-filter watchdog.
- **Seamless Add-on Glass Backdrop & Radio Row Clipping Fixes (`MediaSessionTracker`, `MediaMiniPlayerDialog`, `GlassKit`, `RadioActivity`):**
  - Opening Matcher Radio (or any Glass add-on) from the **Media Mini-Player arrow (`↗`)** or Screensaver now captures and forwards Home's live blur/SharedMemory backdrop and glass theme identically to launching from the Dock; added `onNewIntent` forwarding to `RadioActivity` (`singleTask`) and persistent theme + wallpaper backdrop caching in `GlassKit` so external launches (ADB / Assistant / third-party intents) keep the user's glass style and blurred backdrop instead of rendering raw transparent.
  - Fixed focused/playing station rows in `RadioActivity` clipping on the left/right window edges when elevated (`12 dp` / `10 dp` horizontal inset padding).

### Feature → Files Map (`v1.2.8`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Scrollable Overflow Dock (Indicator + Live Replace & Move)** | `DockOverflowIndicatorView.java`, `DockDecoration.java`, `AppAdapter.java`, `MainActivity.java`, `FeaturePrefs.java`, `V128FeaturesTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Interactive Automatic System Screensaver (`ClockDream` parity)** | `ClockInputController.java`, `ClockDream.java`, `ClockActivity.java`, `ClockScene.java`, `V128FeaturesTest.java` | No |
| **Full Mouse & Air-Mouse Support** | `PointerSupport.java`, `AppAdapter.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `patches/addons/*/…/GlassKit.java`, `brightness/Row.java`, `brightness/QuickActivity.java`, `sleep-timer/QuickActivity.java` | Yes (all 9 add-ons) |
| **6 GPU Window Animation Styles** | `Motion.java`, `FeaturePrefs.java`, `ExpressiveGlass.java`, `TvHomeApp.java`, `MainActivity.java`, `QuickSettingsActivity.java`, `LauncherFeatureSettings.java`, `patches/addons/*/…/GlassKit.java`, `patches/locales/values*/strings_matcher.xml` | Yes (all 9 add-ons) |
| **Post-Update Accessibility Key-Filter Self-Healing Fix** | `ServiceRepair.java`, `SelfUpdater.java`, `HomeKeyService.java`, `V128FeaturesTest.java` | No |
| **Media Mini-Player / External Add-on Glass Backdrop & Radio Row Fix** | `MediaSessionTracker.java`, `MediaMiniPlayerDialog.java`, `patches/addons/*/…/GlassKit.java`, `patches/addons/radio/…/RadioActivity.java` | Yes (all 9 add-ons) |

---

## `v1.2.7` — 9th Official Add-on: BYOS Internet Radio, 60 FPS GPU-Accelerated `GlassKit`, Spatial Pill Ambient Glow & Phone QR App Rename Fix

### Highlights
- **New 9th Official Modular Add-on — Matcher Radio (`com.ryslavy.matcher.radio`, `patches/addons/radio/`, 33 locales):**
  - Clean Bring-Your-Own-Stream (BYOS) internet radio player with **zero preloaded stations** and zero external runtime dependencies (~198 KB APK, v1+v2+v3 signed).
  - Three effortless ways to add streams: **Phone QR local web editor** (token-protected ephemeral LAN server with CSV/M3U/M3U8/PLS/ASX playlist import/export and live TV station control), **manual URL entry** on TV, and optional on-demand **Radio Browser API search** (`de1/de2/fi1.api.radio-browser.info`, with *Preview* and 1-click *+ Add*).
  - Full background playback (`RadioService` foreground service + system `MediaSession` integrated with Matcher's spinning Home vinyl disc, Media Mini-Player, 4K Aerial Screensaver Now Playing card, Sleep Timer, and Headphones), loopback `IcyStreamProxy` for live `StreamTitle` artist/track metadata, `.m3u`/`.pls`/`.asx`/HLS `.m3u8` stream resolution, auto-reconnect, crisp vector media controls (0 emoji), subtle 3-bar live equalizer (`EqualizerIndicatorView`, zero `RECORD_AUDIO`), and glitch-free in-place station row updates.
  - Wired into `MainActivity.GLASS_ADDON_PACKAGES` for live `SharedMemory` Liquid Glass 2.0 refraction, validated across all **33 locales** (`288/288` add-on locale sets via `validate-addon-locales.py`), and covered by 6 JVM unit tests (`RadioAddonTest`).
- **60 FPS GPU-Accelerated `GlassKit` Across All 9 Add-ons (`GlassKit.java`):**
  - Ported Launcher `GlassView`'s pre-baked half-res **`GLOW_CACHE`** (24-entry LRU, `PorterDuff.Mode.CLEAR` interior cutout) to `GlassKit.WobblyRingView` — eliminating 3 live `BlurMaskFilter` passes, `clipOutPath` stencil masking, and `LAYER_TYPE_HARDWARE ↔ NONE` churn on every D-pad focus animation frame.
  - Added GPU VRAM **`RenderNode` compositing-layer caching** (`setUseCompositingLayer(true, null)`) to `GlassKit.PanelDrawable` (API 33+) so stationary panels blit in ~0.1 ms instead of re-executing `LIQUID_GLASS_PANEL_AGSL` while focus rings glide, lists scroll, clocks tick, or equalizers animate (automatically refreshing on Aerial `SharedMemory` frames, glide motion, or theme changes).
  - Fixed D-pad focus-trap bug in `GlassKit.installModal(...)` where `backdrop`/`panel` click listeners implicitly made containers focusable on API 26+.
- **Physically Accurate Spatial Ambient Glow on Top Pills & Dock (`FrostedPillDrawable`, `DockDecoration`, `MainActivity`):**
  - Sampled the live `ambient` `BitmapDrawable` spatial gradient directly via `BitmapShader` + `PorterDuffColorFilter(SRC_IN)` above the glass fill and AGSL curved rim in both `FrostedPillDrawable` and `DockDecoration`, eliminating washed-out neutral cutouts inside the top-right radial glow hotspot and smoothing pill tint refresh to ~42 FPS.
- **Fixed Custom App Labels & Hidden Apps from Phone QR Editor (`Config`, `AppAdapter`, `AppLibraryDialog`, `QrConfigServer`, `NewFeaturesTest`):**
  - Fixed a `:` vs `=` delimiter mismatch in `Config.java` that caused custom app labels saved in the Phone QR editor to be ignored by `Config.packageMap()`.
  - Propagated custom `app_labels` consistently across Home tiles, folders, module cards, **App Library** (`AppLibraryDialog`), Recents, Media Mini-Player, and Screensaver; made QR-hidden packages override previously pinned Home shortcuts; and upgraded the Phone QR web UI with **+ Add to Rename** / **+ Add to Hidden** buttons, automatic override-checkbox activation on edit, and immediate live Home reload.

### Feature → Files Map (`v1.2.7`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Matcher Radio Add-on (BYOS + Phone QR + Radio Browser)** | `MainActivity.java` (`GLASS_ADDON_PACKAGES`), `patches/addons/radio/**` | New 9th add-on (`com.ryslavy.matcher.radio`) |
| **60 FPS `GlassKit` (`GLOW_CACHE`, `RenderNode` FBO, focus fix)** | `patches/addons/*/…/GlassKit.java` | Yes (all 9 add-ons) |
| **Spatial Ambient Glow on Top Pills & Dock** | `FrostedPillDrawable.java`, `DockDecoration.java`, `MainActivity.java` | No |
| **Phone QR Custom App Labels & Hidden Apps Fix + Library Labels** | `Config.java`, `AppAdapter.java`, `AppLibraryDialog.java`, `QrConfigServer.java`, `NewFeaturesTest.java` | No |

---

## `v1.2.6` — Instant Live Wallpaper Sync, Native / 60 Hz Refraction, Skia Video Sampler, Screensaver Refraction Link & Android 9 OTA Signing Fix

### Highlights
- **Android 9 (API 28) / Mi Box S In-App Add-on & OTA Signing Fix (`SelfUpdater`, `launcher-app-build.gradle`, `release.yml`):**
  - Fixed `"Downloaded APK has no readable signing certificate"` on Android 9 (API 28, e.g. Xiaomi Mi Box S / Mi Box 4) caused by AOSP's `ApplicationPackageManager.getPackageArchiveInfo()` ignoring `GET_SIGNING_CERTIFICATES` unless `GET_SIGNATURES` is passed alongside it.
  - Added combined signature lookup flags (`GET_SIGNING_CERTIFICATES | GET_SIGNATURES`), multi-flag `PackageManager` fallback, and a pure-Java X.509 certificate extractor reading APK Signing Block v2/v3 (`0x7109871a` / `0xf05368c0`) and JAR v1 directly.
  - Unified all 9 release APKs (Launcher + all 8 add-ons) on **v1 + v2 + v3** APK signatures for seamless compatibility across Android 8–15.
- **Instant Live Wallpaper Propagation Across Every Open Surface (`ExpressiveGlass`, `WallpaperPlayer`, `MainActivity`, `LauncherSettingsActivity`, `LauncherFeatureSettings`, all 8 `GlassKit` add-ons):**
  - Fixed open overlays (Home Media Mini-Player, Folders, Context Menus, Inputs, Recents, App Library, Control Center, Settings + nested sub-dialogs, `LiquidClockView`, and open add-ons) staying pinned to the previous wallpaper until closed & reopened.
  - `ExpressiveGlass.setHomeWallpaperBackdrop(...)` now clears stale `homeLiveRefraction`, `nestedRefraction`, and `cachedJpegBytes` immediately; `WallpaperPlayer` adds an `onWallpaperSettled` callback firing after the 280 ms crossfade overlay clears so sharp-Home `PixelCopy` never captures the fading old frame; and open add-ons over static wallpapers receive live `ACTION_ADDON_BACKDROP_UPDATED` broadcasts while Aerial add-on `SharedMemory` polling speeds up from `68 ms` to `16 ms`.
- **Expanded Live Refraction Quality Sliders — Up to Native (`1920×1080`) & `60 Hz` (`ExpressiveGlass`, `LauncherFeatureSettings`, `WallpaperPlayer`, `ClockScene`, all 33 locales):**
  - Expanded sampling resolution from 4 tiers to **7 tiers**: `240×135`, `320×180` (default), `480×270`, `640×360`, `qHD (960×540)`, `HD (1280×720)`, and **`Native`** (display resolution capped at `1920×1080`, localized across all 33 languages via `fs_refract_res_native`), while keeping the soft blur plane decoupled at `<= 480×270` and add-on `SharedMemory` capped at `<= 960×540`.
  - Expanded all 3 refresh-rate sliders up to **`60 Hz`** (`0 ms` unthrottled 1:1 interval): Home (`2–60 Hz`), Windows/Menus/Add-ons (`1–60 Hz`), and Basic mode (`1–60 Hz`), preserving safe defaults (`320×180 · 12/5/8 Hz`) for 2 GB RAM boxes.
- **Native Skia Aerial Video Sampling & Zero Full-Res `int[]` Copies (`WallpaperPlayer`):**
  - Eliminated ~41 MB of full-resolution Java `int[]` buffers (`aerialPxScratch`, `aerialRawPxCopy`, `aerialCompPxScratch`, `aerialUiPxA/B`), replacing full-res Java pixel loops with native Skia C++/SIMD `Canvas.drawBitmap` (`SRC` + `SrcOver`) UI composition and `<= 480×270` blur staging, and skipping the redundant raw Home blur pass when Home is covered by the blurred backdrop veil behind an open window.
- **Screensaver Media Card & Clock Linked to Refraction Sliders + Photo Fallback (`ClockScene`):**
  - Connected `ClockScene` (both manual Ambient Screensaver and system Android TV `ClockDream`) to the user's *Live refraction quality* resolution & Hz sliders with the same decoupled `<= 480×270` Skia blur stage (skipping blur entirely when only the glass clock is shown).
  - When Aerial video is off, loading, or unavailable, the screensaver now automatically uses the active photo backdrop (local collection, Immich with portrait `FIT_CENTER` alignment, or Home's active online Picsum photo via `ExpressiveGlass.homeWallpaperRefraction()`, falling back to album-art wash when no photo is configured).
- **423 Passing Unit Tests & 256/256 Add-on Locale Validations:** Added tests in `NewFeaturesTest`, `ExpressiveGlassTest`, and `AmbientScreensaverTest` (`423/423` JVM unit tests passing across 57 suites).

### Feature → Files Map (`v1.2.6`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Android 9 / Mi Box S OTA & Add-on Signing Fix + v1/v2/v3** | `SelfUpdater.java`, `launcher-app-build.gradle`, `NewFeaturesTest.java` (+ `.github/workflows/release.yml`) | Rebuild/re-sign with v1+v2+v3 |
| **Instant Live Wallpaper Sync Across All Open Surfaces** | `ExpressiveGlass.java`, `WallpaperPlayer.java`, `MainActivity.java`, `LauncherSettingsActivity.java`, `LauncherFeatureSettings.java` | Yes (all 8 `patches/addons/*/…/GlassKit.java`) |
| **Native (`1920×1080`) & `60 Hz` Refraction Sliders + Skia Sampler** | `ExpressiveGlass.java`, `WallpaperPlayer.java`, `LauncherFeatureSettings.java`, `ExpressiveGlassTest.java`, `patches/locales/values*/strings_matcher.xml` | Yes (all 8 `GlassKit.java` `SHM_POLL_MS = 16L`) |
| **Screensaver Refraction Slider Sync & Photo Backdrop Fallback** | `ClockScene.java`, `AmbientScreensaverTest.java` | No |

---

## `v1.2.5` — Live Home Aerial Video Glass, Sharp Corners Mode, Refraction Quality Sliders, Unified Add-ons, Android TV Screensaver & Antenna TNT Inputs

### Highlights
- **Live Home Aerial Video Wallpapers & Real-Time Video Glass Refraction (`WallpaperPlayer`, `ExpressiveGlass`, `MainActivity`, `GlassKit`):**
  - Pick **Aerial video** right from *Launcher Settings → Wallpaper* to play Apple TV 4K HEVC / 1080p slow-motion Aerials live behind Home, with real-time blurred + sharp video sampling piped across the Dock, top pills, floating modals, context menus, and all 8 add-ons (over zero-copy Android `SharedMemory` for add-ons).
  - Fixed stale Dock/pill refraction when switching wallpapers or Aerial loops, and upgraded non-AGSL basic mode with silky `0.1 ms` blurred video backdrop blits.
- **Live Refraction Quality Sliders (`LauncherFeatureSettings`, `FeaturePrefs`, `ExpressiveGlass`, `WallpaperPlayer`):**
  - Added *Settings → Appearance → Live refraction quality* with 4 D-pad Left/Right visual sliders + *Reset defaults*:
    - **Sampling resolution:** `240×135`, `320×180`, `480×270`, or `640×360` (reallocates buffers & SharedMemory live).
    - **Home Dock & Pills refresh rate:** `2 / 4 / 8 / 12 / 15 / 20 Hz`.
    - **Windows, Menus & Add-ons refresh rate:** `1 / 2 / 4 / 5 / 8 / 12 Hz`.
    - **Basic mode (Liquid Optics OFF) refresh rate:** `1 / 3 / 5 / 8 / 12 Hz`.
  - Smooth locked 60 FPS GPU `LAYER_TYPE_HARDWARE` motion on large modals (eliminating sawtooth text jitter while opening Recents/Folders/Settings) with true 1:1 60 Hz live refraction on compact menus, dropdowns, and QuickBars.
- **Sharp Corners Mode (`Ostré hrany`), Frosted Fill Toggle & Unified Glass Opacity (`ExpressiveGlass`, `GlassView`, `FocusRingController`, `DockDecoration`, `FrostedPillDrawable`, `AppAdapter`, `ClockScene`, all modals & all 8 add-ons):**
  - Added global **Sharp corners** toggle in *Settings → Appearance* applying crisp `0 dp` 90° corners uniformly across Home tiles, folder thumbnails, Dock, top pills, living Fresnel focus ring (`GlassView` + `WobblyRingView` even mid-wobble), Settings, Control Center, Recents, Folders, App Library, Discover, Media Mini-Player, Screensaver, Camera PiP, QR dialog, nested blur veils, and all 8 add-ons.
  - Added **Frosted glass fill** toggle (*Frosted blur* vs clean transparent/solid glass fill) and unified **Glass opacity (`30%–100%`)** across Dock, pills, modals, and all 8 add-ons.
- **Full Add-on Visual Unification & QuickBar Glare Fix (All 8 `GlassKit` Add-ons):**
  - Removed the diagonal top-left corner glare triangle from `ExpressiveGlass` and all 8 `GlassKit` add-ons (including floating *Brightness* and *Sleep Timer* `QuickActivity` bars).
  - Forwarded `EXTRA_GLASS_OPACITY`, `EXTRA_GLASS_FROSTED_FILL`, `EXTRA_SHARP_CORNERS`, `EXTRA_ANIMATIONS`, and `EXTRA_FONT` from `MainActivity` so every add-on matches the launcher's exact opacity, frosted fill, sharp corners, animations, optics, brighter *Liquid Clear* tuning, and locale.
- **Android TV Default Screensaver (`DreamService`) Support (`dream_matcher.xml`, `AndroidManifest.xml`, `ClockDream`, `LocalAdbClient`, `LauncherFeatureSettings`):**
  - Registered `ClockDream` properly with `<meta-data android:name="android.service.dreams" android:resource="@xml/dream_matcher" />`, official *Matcher* name & icon, exported `LauncherSettingsActivity` for the system screensaver gear icon, and `setScreenBright(true)`.
  - Added *Settings → Wallpaper & Screensaver → Default system screensaver* opening Android TV's native Screensaver picker AND offering 1-click Google TV setter/restore via `WRITE_SECURE_SETTINGS` or loopback ADB (preserving the previous screensaver).
- **Antenna / TNT / Broadcast Tuner Support in Inputs (`TvTunerInputs`, `MainActivity`, `LauncherFeatureSettings`):**
  - Added universal Android TV TIF broadcast tuner discovery (`TvTunerInputs.java`) detecting hardware `HW*` and DVB-T / TNT / ATSC / ISDB / Cable / Satellite tuners while filtering out software pseudo-tuners (AirPlay, Cast, Pluto, Plex, Tubi, Xumo), plus OEM Live TV package fallback and an optional *Always show Antenna / TNT in Inputs* toggle in *Settings → Remote & Controls*.
- **Animation & Polish Fixes (`AppAdapter`, `Motion`, `LauncherSettingsActivity`, `FocusRingController`):**
  - Fixed random non-scaling tiles when navigating rapidly (`RecycledViewPool` stale motion cache + `stopAllFocusMotion`), boosted 3D tile spring tilt & sway, made toggling *Animations* live inside Settings update focus ring springs & sub-dialogs immediately, and aligned the focus ring cleanly around top pills when animations are OFF.
- **5-Tab Settings, System Diagnostics, Full Backup & Restore, Safe Mode & OTA Add-ons Manager (`LauncherSettingsActivity`, `SystemDiagnostics`, `BackupManager`, `QrConfigServer`, `SelfUpdater`):**
  - Reorganized Launcher Settings into 5 clean horizontal tabs (*Appearance*, *Wallpaper*, *Content*, *Controls*, *System*) with live status badges.
  - Added *System Diagnostics & 1-Click ADB Permission Repair* (grants all core + add-on permissions and atomically rebinds `HomeKeyService` + `SleepService`), automatic *Safe Mode* banner recovery, full single-file JSON *Backup & Restore* in the Phone QR Web Editor, and an on-TV *Updates & Add-ons* installer.
- **33 Locales & 420 Passing Unit Tests:** Translated all 25 new strings across all 33 locales (`LocaleIntegrityTest` + `256/256` add-on locale validations + `420/420` JVM unit tests passing across 57 suites, including new `TvTunerInputsTest` and expanded `ExpressiveGlassTest`).

### Feature → Files Map (`v1.2.5`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Live Home Aerial Video Glass & Refraction Quality Sliders** | `ExpressiveGlass.java`, `WallpaperPlayer.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `TvHomeApp.java`, `ExpressiveGlassTest.java`, `patches/locales/values*/strings_matcher.xml` | Yes (all 8 `patches/addons/*/…/GlassKit.java`) |
| **Sharp Corners Mode (`Ostré hrany`) & Frosted Fill / Unified Opacity** | `ExpressiveGlass.java`, `GlassView.java`, `FocusRingController.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `AppAdapter.java`, `MainActivity.java`, `LauncherSettingsActivity.java`, `LauncherFeatureSettings.java`, `QuickSettingsActivity.java`, `RecentsDialog.java`, `FolderDialog.java`, `AppLibraryDialog.java`, `DiscoverDialog.java`, `MediaMiniPlayerDialog.java`, `ClockScene.java`, `HaCameraOverlay.java`, `QrSetupDialog.java`, `activity_launcher_settings.xml` | Yes (all 8 `GlassKit.java` + `brightness/{QuickActivity,Row}.java`, `quiet-hours/Row.java`, `sleep-timer/{QuickActivity,Ui}.java`, `capacity-stats/StatsActivity.java`, `weather/WeatherActivity.java`) |
| **Android TV Default Screensaver (`DreamService`)** | `dream_matcher.xml`, `AndroidManifest.xml`, `ClockDream.java`, `LocalAdbClient.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `TvTunerInputsTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Antenna / TNT / Broadcast Tuner in Inputs** | `TvTunerInputs.java`, `TvTunerInputsTest.java`, `AndroidManifest.xml`, `MainActivity.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **3D Tile Tilt Boost, Random Tile-Zoom Fix & Live Settings Toggle Sync** | `AppAdapter.java`, `Motion.java`, `FocusRingController.java`, `LauncherSettingsActivity.java`, `LauncherFeatureSettings.java`, `MainActivity.java` | No |

---

## `v1.2.4` — Liquid Clear GPU Drop Shadows, Screensaver Media Widget Polish & Mini-Player Cleanup

### Highlights
- **Liquid Clear Menu Title Shadow Fix (Launcher + All 8 GlassKit Add-ons):**
  - Replaced Skia `setShadowLayer` on headings/titles (`>= 18sp` / luminous titles) on Android 12+ (API 31+) with a cached pure-black GPU `RenderEffect` drop shadow (`ColorMatrixColorFilter` → `createBlurEffect(..., DECAL)` → `createOffsetEffect` → `BlendMode.SRC_OVER`) applied after `TextView.onDraw()`. Eliminates both Skia's white-tinted shader shadow glow on launcher luminous titles and AOSP `TextView.onDraw()`'s hard four-edge clipping across launcher dialogs and all 8 GlassKit add-ons (with a crisp shader-cleared dark `setShadowLayer` fallback on Android 9–11).
  - Added reversible 4-sided shadow-safe padding (`applyShadowSafePadding` / `restoreShadowSafePadding`) with symmetric `9dp` vertical / `8dp` horizontal padding and exact fixed-size (`lp.width`/`lp.height`) preservation so fixed-height titles (such as *App Library*) never clip or shift, and restoring original metrics verbatim when switching away from *Liquid Clear*.
  - Added JVM unit test `liquidClearShadowSpecsAndSafeInsetsPreventEdgeClipping` in `ExpressiveGlassTest.java` (`401/401` passing).
- **Screensaver Now Playing Card Polish (`ClockScene.java`, `dream_clock.xml`):**
  - Merged playback control feedback (*Playing*, *Paused*, *Next track*, *Previous track* + action icon) smoothly inline into the existing top-right status slot with an alpha cross-fade, eliminating the jarring vertical card expansion/collapse snap on remote media key presses.
  - Fixed *Frost White* (*Light Glass*) dark ink & icon contrast across all screensaver media status text, control feedback icons, status dots, live badge, and artwork rim, and ensured `ClockScene` syncs `FeaturePrefs.resolveGlassStyle()` on cold Daydream startup.
- **Home Media Mini-Player Cleanup (`MediaMiniPlayerDialog.java`):**
  - Removed the permanent multi-source helper footer hint when 2+ media apps are active (keeping the card compact and clean) and added *Frost White* contrast colors for playing/paused status dots.

### Feature → Files Map (`v1.2.4`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Liquid Clear GPU `RenderEffect` Title Shadows + Fixed-Size Safe Padding** | `ExpressiveGlass.java`, `ExpressiveGlassTest.java` | Yes (all 8 `patches/addons/*/…/GlassKit.java`) |
| **Screensaver Inline Control Feedback & Frost White Ink Contrast** | `ClockScene.java`, `dream_clock.xml` | No |
| **Home Media Mini-Player Multi-Source Hint Removal & Frost Dots** | `MediaMiniPlayerDialog.java` | No |

---

## `v1.2.3` — Out-of-the-Box Standalone Liquid Glass Defaults, On-TV Default Home Setup, Python 3 Scripts, Upstream Sync (`b3ba652`) & 32nd Locale (Hungarian)

### Highlights
- **Out-of-the-Box Standalone APK Visual Defaults (`launcher-config.xml`, `Config.java`, `FeaturePrefs.java`):** Sideloading the standalone launcher APK without pushing `my-theme/config.json` now immediately delivers the showcase Liquid Glass look — round icon-only top buttons (`icon_only_buttons`), status-colored Wi-Fi icon (`wifi_status_color`/`wifi_status_warnings`), 6-column translucent `dock_glass` (`30%` opacity, `dock_even_padding`), `cinematic_home` (`scrim=22`, `art=16`), `app_library` + top-bar Library button, `header_white`, `advanced_effects`, `fade_rows`, `wallpaper_true_color`, deep `#0A0814` cinema background, and *Liquid Clear* glass default. *(Explicit `config.json` overrides and non-glass upstream themes still preserve their own defaults.)*
- **On-TV Default Launcher Setup (Local ADB) & Home Button Redirect (Accessibility) (`LocalAdbClient`, `FeaturePrefs`, `Config`, `HomeKeyService`, `LauncherFeatureSettings`):**
  - **Set as default launcher (ADB):** One-click option in *Launcher Settings → Safety & Recovery* that verifies the Android 14 `setupwraith` Wi-Fi ownership guard first, disables `setupwraith` → stock launcher in safe order (with automatic rollback if firmware blocks it), sets Matcher as Home, grants core permissions (`WRITE_SECURE_SETTINGS`, `ACCESS_FINE_LOCATION`, `GET_USAGE_STATS`, `READ_TV_LISTINGS`), binds `HomeKeyService`, and runs `sync`. Also remembers the exact stock launcher package so *Restore stock launcher* works across all Android TV / Google TV brands.
  - **Home button redirect (Accessibility):** One-click toggle for locked TV boxes that refuse changing the default launcher — auto-detects the device's stock launcher package via `PackageManager` (zero ADB needed), routes `stock_home_redirect` live to `HomeKeyService.reloadConfig()`, and offers a 1-click jump to TV Accessibility settings if `HomeKeyService` isn't enabled yet.
- **Cross-Platform Pure Python 3 Scripts (`apply-setup.py`, `update.py`, `switch-theme.py`, `restore-all.py`):** Full Linux / macOS / Windows parity using pure Python 3 stdlib (zero third-party deps), auto-detecting/downloading OS-appropriate Google Platform-Tools + OpenJDK 17 (`jlink`), plus `--install-addons` in `update.py` for no-SDK signed installs.
- **Launcher Upstream Bugfixes (`Gathin23/cleanyourtv` → `b3ba652f`):**
  - **Low-RAM Tile Release on `onStop()` (PR #4532):** Queries `ActivityManager.getMyMemoryState()` when Home leaves foreground so tile bitmaps are freed under memory pressure even while `HomeKeyService` keeps the process in foreground.
  - **Accurate Idle CPU Stat Line (PR #4671):** Removed the blocking `Thread.sleep(200)` in `readStatsLine()` that sampled inside Home's draw-burst and falsely reported 77–99% idle CPU; extracted `MainActivity.parseProcStatLine()` (guarded by upstream `CpuStatTest`).
  - **Coocaa OS `stock_home_redirect` Support (PR #4313):** Added `STOCK_HOME_CATEGORIES` (`HOME.CC`, `HOME.CC_MAIN`) and `bootHomeActivity()` (`persist.service.homepage.pkg`/`cls`) in `HomeKeyService` (guarded by `HomeKeyServiceTest`).
  - **Upstream Base Improvements:** Slimmer `outfit.ttf` (-9 KB), completed German/Turkish base strings, opt-in `LAUNCHER_APPLICATION_ID` in `launcher/build-and-install.*`, updated TV profiles, `addons/releases` (Sonarr/Radarr), and `themes/bursa`.
- **Bundled Add-on Upstream Bugfixes:**
  - **Sleep Timer (PR #4509, #4510):** Re-arms running sleep timer alarms after a TV reboot (`Timer.restore()` in `ScheduleBootReceiver`), and auto-dismisses the 1-minute `WarningActivity` when the timer is pushed back from the quick bar or picker.
  - **Brightness (PR #4584, #4585):** Keeps `DimService` running when night mode only changes the TV's own picture settings (`tvNightNow` in `Dimming.needsService()` + `DimmingTest`), alongside our existing `stopIfIdle` race guard.
  - **Bluetooth Connect (PR #4578, #4579):** Added `BLUETOOTH_ADMIN` (`maxSdkVersion="30"`) for Android 9–11 support (alongside our existing `pending.clear()` fix in `onPause()`).
  - **Headphones (PR #4580):** Preserves manual mute (`isStreamMute`) so reconnecting headphones no longer unmutes a TV muted by the owner.
- **32nd Locale — Hungarian (`values-hu`) Across Launcher & All 8 Add-ons:** Added complete Hungarian translations (`patches/locales/values-hu/strings_matcher.xml`, `locales_config.xml`, and `values-hu/*.xml` across all 8 add-ons — `399/399` JVM launcher tests + `256/256` add-on locale validations passing).

### Feature → Files Map (`v1.2.3`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Standalone APK Out-of-the-Box Visual Defaults** | `launcher-config.xml`, `Config.java`, `FeaturePrefs.java` | No |
| **On-TV Default Launcher (ADB) & Accessibility Home Redirect** | `LocalAdbClient.java`, `FeaturePrefs.java`, `Config.java`, `HomeKeyService.java`, `LauncherFeatureSettings.java`, `LauncherSettingsActivity.java`, `NewFeaturesTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Low-RAM Tile Release (`onStop`) + Idle CPU Stat Fix** | `MainActivity.java` (+ upstream `CpuStatTest.java`) | No |
| **Coocaa OS `stock_home_redirect`** | `HomeKeyService.java` (+ upstream `HomeKeyServiceTest.java`) | No |
| **Sleep Timer Reboot Restore & Warning Dismiss** | — | Yes (`sleep-timer`: `WarningActivity.java` + upstream `Timer.java`, `ScheduleBootReceiver.java`) |
| **Brightness Night TV Picture Service Keep-Alive** | — | Yes (`brightness`: upstream `Dimming.java`, `DimmingTest.java`) |
| **Bluetooth Connect Android 9–11 (`BLUETOOTH_ADMIN`)** | — | Yes (`bluetooth-connect`: `AndroidManifest.xml` + upstream `Link.java`) |
| **Headphones Preserve Manual Mute** | — | Yes (`headphones`: upstream `QuietReceiver.java`) |
| **Hungarian (`hu`, 32nd Locale)** | `locales_config.xml`, `patches/locales/values-hu/strings_matcher.xml` | Yes (all 8 `patches/addons/*/…/values-hu/*.xml`) |

---

## `v1.2.2` — Liquid Clear Glass Style, Matcher Branding, 3-Mode Dock Glow, Recents Add-on Filter, Dock Header Polish & Theme UI Fonts

### Highlights
- **7th Glass Material Style — *Liquid Clear* (`STYLE_LIQUID_CLEAR`, key `"liquid"`):** Full-surface crystal-clear optical glass across the Dock and top-right pills (Cutefish-inspired 4-tap RGSS sharp crystal interior with subtle magnification & diagonal luminous sheen), paired with harmonized modals/menus/add-ons that respect both *Home backdrop blur* and *Nested menu blur* toggles (lighter ~48% Skia backdrop blur `8–20 px`, softer backdrop-matched `uEdgeClarity` `0.62` blurred / `0.86` sharp, reversible 2.6 dp text readability shadow, and unified L2 rounded corners across launcher + all 8 `GlassKit` add-ons).
- **Subtly Wider Liquid Glass Curved Edges Across All Surfaces:** Slightly widened optical Liquid Glass refraction bezels across panels/modals & all 8 add-ons (`27.5 / 20.5 dp`), Dock (`27.5 / 18.5 dp`), and top-right pills (`16.5 / 12 dp`) for richer curved edge optics across every glass style.
- **Official Matcher Branding in Android TV (OTA-Safe):** Displays **Matcher** (`matcher_app_name`, `translatable="false"`) across all 32 locales in Android TV Apps, Default Home picker, and APK installer, paired with a new Liquid Glass **"M"** Android 14 adaptive icon (`mipmap-anydpi-v26/ic_launcher.xml` — zero legacy white frame) and matching `640×360` 16:9 Android TV banner (`drawable-nodpi/banner.jpg`). Keeps `applicationId` `com.gathin.tvhome` and the stable signing key untouched so in-place OTA updates continue seamlessly.
- **3-Mode Dock Ambient Glow (`Full` / `Glow only` / `Off`):** Upgraded *Launcher Settings → Dock ambient glow* (`dock_ambient_glow_mode`, backward-compatible with previous boolean) to control both the single-color `ambient` radial glow **and** the blurred tile/folder artwork wash (`heroArt` / `cinematic_art`) behind the Dock and inside Dock/pill glass live without reload.
- **Add-ons in Recents Filter (`Hidden` / `Module cards` / `Show all`):** Added *Launcher Settings → Add-ons in Recents* (`recents_addons_mode`, default `Hidden`) to keep modular add-ons (all 8 GlassKit add-ons + any upstream `DOCK_CARD` add-on, including `QuickActivity` quick bars) out of the Recents App Switcher — or link visibility directly to *Module Cards* (`cards.json` `HIDDEN` decisions).
- **Right-Aligned Dock Position Dots & Folder Count + `4×3` Stale Count Fix:** Moved dock position dots (`heroDots`) and folder app count / *Last opened* (`heroMeta`) onto the right side of the title bar in one clean horizontal row (pinned dots no longer blink during focus glides; zero extra vertical height across `0–3` rows below dock), and fixed the `4×3` bug where folder app counts froze until reopening a folder.
- **Selectable Theme UI Font (`"font"`: `outfit` | `manrope` | `system`, PR #1 by `@Toasbi`):** Themes can now pick `outfit` (default), `manrope` (bundled SIL OFL 1.1 variable font), or `system` across layout XML (`LayoutInflater.Factory2`, zero cost when default) and code-built text (`UiFont`).
- **31-Locale Parity, Visual Gallery & Unit Tests:** Translated all new UI strings across all 32 launcher locales (`389/389` passing JVM unit tests + `248/248` add-on locale validations) and added the 7-shot `v1.2.2` Liquid Clear showcase gallery in [`docs/GALLERY.md`](docs/GALLERY.md).

### Feature → Files Map (`v1.2.2`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **7th Glass Style (*Liquid Clear*) + Wider Bezel Optics** | `ExpressiveGlass.java`, `FeaturePrefs.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `WallpaperPlayer.java`, `MainActivity.java`, `LauncherFeatureSettings.java`, `ExpressiveGlassTest.java`, `patches/locales/values*/strings_matcher.xml` | Yes (`patches/addons/*/…/GlassKit.java`) |
| **Official Matcher Branding (Name, Adaptive Icon & 16:9 Banner)** | `AndroidManifest.xml`, `ic_launcher.jpg`, `ic_launcher_fg.jpg`, `ic_launcher_bg.xml`, `adaptive_ic_launcher.xml`, `banner.jpg`, `patches/locales/values/strings_matcher.xml` (+ `apply-setup.ps1`, `.github/workflows/release.yml`) | No |
| **3-Mode Dock Ambient Glow (`ambient` + `heroArt`)** | `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `ExpressiveGlassTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Add-ons in Recents Filter (`Hidden` / `Module cards` / `All`)** | `FeaturePrefs.java`, `RecentApps.java`, `LauncherFeatureSettings.java`, `RecentAppsTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Right-Aligned Dock Dots & Folder Count + `4×3` Fix** | `activity_main.xml`, `activity_main-iw.xml`, `MainActivity.java` | No |
| **Theme UI Font Option (`outfit` / `manrope` / `system`)** | `UiFont.java`, `Config.java`, `TvHomeApp.java`, `ClockDream.java`, `launcher-config.xml`, `DiscoverDialog.java`, `LauncherFeatureSettings.java`, `QrSetupDialog.java`, `HaCameraOverlay.java`, `RemoteMapperDialog.java`, `UiFontTest.java`, `manrope.ttf`, `manrope_*.xml`, `MANROPE-OFL.txt` (+ `apply-setup.ps1`, `.github/workflows/release.yml`) | No |

---

## `v1.2.1` — Picsum.photos Web Wallpapers, Sharp Nested Menu Mode, Seamless Tiered Live Reload, Smooth 60 FPS Dock Color Glides & Mirror Control Center Collapse

### Highlights
- **Random Web Wallpapers via `picsum.photos/1920/1080` (`PicsumWallpapers`):** Pick **Random web photo (Picsum)** right at the top of *Launcher Settings → Wallpaper* (plus **Load new web photo now** when active, and a 1-click button in the Phone QR Web Editor). Downloads crisp 1920×1080 CC0/Unsplash photography with strict HTTPS-only redirect validation, JPEG/PNG/WebP magic-byte verification, atomic offline Frame-0 disk cache, and automatic hourly rotation — giving clean APK-only installs instant Liquid Glass vibrancy with zero bundled third-party art.
- **Zero Stale Refraction on "No Wallpaper":** Fixed `WallpaperPlayer` so switching to *No wallpaper* immediately clears `ExpressiveGlass.homeWallpaperRefraction` and resets the Material You seed (`DEFAULT_SEED_RGB`), eliminating lingering ghost reflections on Dock edges and top-right circular pills (while keeping clean ambient tint & neutral glass rims).
- **Silky 60 FPS Dock Color Glides Under Folders & Apps:** Separated Dock ambient color & `HeroArt` wash into a dedicated lightweight `DockTintOverlayView` above the `LAYER_TYPE_HARDWARE` `DockBackdropView` AGSL rim cache, extending folder/app ambient crossfade to a lush `420 ms` cubic S-curve (`PathInterpolator(0.25, 0.10, 0.25, 1.0)`) updated smoothly frame-by-frame with **0 missed vsyncs** and **11 ms GPU p50 / 14 ms p99** on Xiaomi TV Box S 3rd Gen.
- **Symmetrical Control Center Settings Collapse Animation:** Closing the *Settings* drawer in Control Center (`QuickSettingsActivity`) now mirrors the expand animation — smoothly gliding focus back to the *Settings* pill, fading/lifting rows bottom-to-top, and smoothly collapsing panel height & scroll to zero instead of snapping.
- **3-Tier Seamless Launcher Reload & Automatic Post-OTA Recovery:**
  - **Tier 1 (Zero-Flicker In-Place Hot-Reload):** Wallpaper, Picsum, "No wallpaper", QR wallpaper upload, clock format, animations, advanced effects, dock opacity, remote keys, ambient glow, sky, and background color now apply live on `MainActivity.onResume()` with smooth wallpaper crossfade and zero `Activity.recreate()` black flash.
  - **Tier 2 (Seamless Crossfade Rebuild):** Structural layout changes (`columns`, `rowsBelowDock`, `festival`, theme switches) use `smoothRecreate()`, preserving the exact focused tile key/slot, skipping cold-start tile bounce, and crossfading cleanly.
  - **Tier 3 (Graceful `ACTION_RELOAD` + Reliable Post-OTA Recovery):** Added top-level `ReloadReceiver` (`com.gathin.tvhome.ACTION_RELOAD`), an on-TV **Reload launcher** action in Settings, and fixed the Android 14 `onUnbind()` race in `ServiceRepair.forceRebindAfterUpdate()` so `HomeKeyService` + `SleepService` automatically re-bind after `MY_PACKAGE_REPLACED` and relaunch Home with a *"Matcher updated to vX.Y.Z"* confirmation toast.
- **Optional Nested Menu Blur Toggle (`nested_menu_blur`):** Added a live **Nested menu blur** toggle right under *Home backdrop blur* in *Launcher Settings* (`FeaturePrefs.KEY_NESTED_MENU_BLUR`, default `true`) and forwarded `EXTRA_NESTED_MENU_BLUR` across all 8 `GlassKit` add-ons. When disabled, parent modals stay 100% razor-sharp at full opacity behind Layer-3 context menus and sub-dialogs, while the floating context menu/sub-dialog itself automatically engages GPU `RenderNode`-cached opaque frosted interior blur (`uInteriorFill = 1.0f`) + rich style tint + crisp `640×360` optical edge refraction across all 6 Glass Styles — ensuring zero transparent bleed-through.
- **Optional Dock Ambient Glow Toggle (`dock_ambient_glow`):** Added a live **Dock ambient glow** toggle in *Launcher Settings* (`FeaturePrefs.KEY_DOCK_AMBIENT_GLOW`, inheriting theme `ambient_glow` by default) to turn the app-colored radial glow behind the Dock (and its matching Dock/pill ambient tint wash) on or off immediately without reload.
- **Global Liquid Glass Optics Across All 8 Add-ons & Quick Overlays:** Forwarded `EXTRA_LIQUID_OPTICS` (and `EXTRA_LOCALE`) from `MainActivity.attachAddonBackdropExtras` to `GlassKit` across all 8 add-ons (including *Brightness* and *Sleep Timer* `QuickActivity` overlays) and renamed *Home liquid glass optics* → **Liquid Glass optics** across all 32 launcher locales so disabling optical lens refraction applies uniformly everywhere.
- **100% Localized Add-on UIs (`brightness`, `quiet-hours`, `bluetooth-connect`):** Extracted all 81 remaining upstream hardcoded English strings in `brightness`, `quiet-hours`, and `bluetooth-connect` into `R.string.*` and translated them across all 31 locales (`248/248` add-on/locale sets verified), eliminating English screens on localized TVs.
- **Rows-Below-Dock Layout (`4–7 × 0–3`) & Scroll-Clipped Dock Glass:** Scaled hero title spacing proportionally (`44/30/22 sp`), switched `2–3` rows below dock to compact `32 dp` row spacing with collapsed (`View.GONE`) hidden dock labels and an `80 dp` tile width floor, capped `DockDecoration` bottom clearance (`18 dp` / `14 dp`) so the Dock pill never overlaps Row 1, initialized `rowsBelowDock` before hero/shelf layout with shared `syncGridPadding` (`grid` + `hero`), and synced `DockBackdropView` / `DockTintOverlayView` on every scroll frame with strict `setClipBounds` and `TopFade`-matched alpha fade — ensuring all **16** (`4–7 cols × 0–3 rows`) combinations fit 1080p cleanly (`0` rows unchanged) and the Dock glass never overflows above the grid or lingers after its icons fade out.
- **Liquid Glass Dock Opacity (`30%–100%`) Across All 6 Styles:** Wired the existing *Dock bar opacity* setting (`30% / 50% / 70% / 100%`) directly into Liquid Glass docks (`ExpressiveGlass.dockGlassColors(..., opacity)` + `dockBackdropAlpha(opacity)`) with live real-time preview so users can smoothly tune frosted density from airy crystal glass to rich frost across all 6 Glass Styles.
- **Module Cards Hide Icons Cleanly Across Home & App Library:** Fixed *Module Cards* (`Cards.State.HIDDEN`) so toggling a module add-on to *Hidden* hides its launcher icon on **both** Home (grid/dock/folders) and App Library while keeping Control Center, remote shortcuts, and re-enabling via *Module Cards* intact.
- **Scrollable OTA Updates Dialog:** Wrapped update rows in a bounded `ScrollView` with fading edges, `FocusRingController.clipScrollContainers`, and per-APK file size labels so all launcher + 8 add-on updates remain smoothly D-pad scrollable on 1080p/4K TVs.
- **31-Locale Parity & Unit Tests:** Added all 8 new UI strings across all 32 launcher locale files (`values` + 31 `values-<lang>`), guarded by `382/382` passing JVM unit tests (`LocaleIntegrityTest` + `TileFitTest` across all 16 column×row combinations + `PicsumWallpapers`, `nested_menu_blur`, `dock_ambient_glow`, and `Config.requiresStructuralRebuild` tests).

### Feature → Files Map (`v1.2.1`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Picsum.photos Random Web Wallpapers** | `PicsumWallpapers.java`, `Config.java`, `WallpaperPlayer.java`, `LauncherSettingsActivity.java`, `QrConfigServer.java`, `NewFeaturesTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Nested Menu Blur Toggle (Sharp Parent + Frosted Popup)** | `ExpressiveGlass.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `OverlayActivity.java`, `NewFeaturesTest.java`, `patches/locales/values*/strings_matcher.xml` | Yes (`patches/addons/*/…/GlassKit.java`) |
| **Dock Ambient Glow Toggle** | `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `NewFeaturesTest.java`, `patches/locales/values*/strings_matcher.xml` | No |
| **Global Liquid Glass Optics & Locale Forwarding** | `ExpressiveGlass.java`, `MainActivity.java`, `patches/locales/values*/strings_matcher.xml` | Yes (`patches/addons/*/…/GlassKit.java`) |
| **Full 31-Locale Add-on UI Extraction (`brightness`, `quiet-hours`, `bluetooth-connect`)** | — | Yes (`patches/addons/{brightness,quiet-hours,bluetooth-connect}/…/{MainActivity.java,res/values*/strings.xml}`) |
| **Rows-Below-Dock Layout & Dock Scroll Clip/Fade Fix** | `AppAdapter.java`, `DockDecoration.java`, `MainActivity.java`, `TileFitTest.java` | No |
| **Liquid Glass Dock Opacity (`30%–100%`)** | `ExpressiveGlass.java`, `DockDecoration.java`, `LauncherSettingsActivity.java`, `MainActivity.java`, `ExpressiveGlassTest.java` | No |
| **Module Cards Hide Across Home & App Library** | `AppAdapter.java`, `MainActivity.java`, `OverlayActivity.java` | No |
| **Scrollable OTA Updates Dialog** | `LauncherFeatureSettings.java`, `SelfUpdater.java` | No |
| **No-Wallpaper Stale Refraction Fix** | `WallpaperPlayer.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `MainActivity.java` | No |
| **Smooth 60 FPS Dock Color Glides** | `DockDecoration.java`, `MainActivity.java` | No |
| **Mirror Control Center Settings Collapse** | `QuickSettingsActivity.java` | No |
| **3-Tier Seamless Reload & Post-OTA Auto-Recovery** | `MainActivity.java`, `Config.java`, `ReloadReceiver.java`, `ServiceRepair.java`, `SelfUpdater.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `AndroidManifest.xml`, `update.ps1`, `update.sh` | No |

---

## `v1.2.0` — Universal Release APKs, 31 Locales, In-App Remote Remapper, 6 Glass Styles & 60 FPS Dock

### Highlights
- **6-Preset Glass Material Design System (`GlassStyle`):** Switch live between *Frosted Tonal*, *Pure Black (OLED)*, *Frost White* (full light-glass inversion with dark graphite text/icons & dark Fresnel focus ring), *Clear Crystal*, *Chromatic Tint (Material You)*, and *Auto (Day / Night)* across Home, Dock, top pills, all modals/popups, and all 8 add-ons (`GlassKit`).
- **Locked 60 FPS Home & Dock Performance Fix:** Eliminated a 30 ms/frame CPU bitmap rebuild in `DockDecoration.invalidateBackdrop()`, fixed the `DockBackdropView` `View.GONE` layout deadlock so the Dock stays 100% GPU-cached in `LAYER_TYPE_HARDWARE` VRAM, removed per-frame `ambientAnimator` / `triggerRipple` FBO thrashing, and moved `HeroArt` blur off the UI thread with an `O(W·H)` running-sum box blur (`39.87%` jank → `0.00%` jank on Xiaomi TV Box S 3rd Gen 4K60).
- **In-App "Learn Button" Remote Remapper (No PC / No ADB Needed):** Map any physical button on any Android TV remote right from *Launcher Settings → Remote buttons* with independent **Tap**, **Double-tap**, and **Hold** actions across installed apps and built-in overlays (Control Center, App Library, Recents, Screensaver, Brightness, Sleep Timer, Inputs, etc.).
- **Expanded Phone QR Config Editor (`QrConfigServer`):** Configure remote buttons (with live dropdown of the TV's installed apps), custom app labels (`app_labels`), hidden apps (`hidden_apps`), weather city/coordinates, upload a custom wallpaper directly from your phone gallery, and export/import `config.json`.
- **All 31 Locales Across BOTH Launcher & All 8 Add-ons:** Full translations for all 30 upstream CleanYourTV locales + Slovak (`sk`) — including Polish (`pl`), Czech (`cs`), German (`de`), Spanish (`es`, `es-419`), French (`fr`), Italian (`it`), Portuguese (`pt`, `pt-PT`), Dutch (`nl`), Russian (`ru`), Ukrainian (`uk`), Turkish (`tr`), Arabic (`ar`), Hebrew (`iw`), Korean (`ko`), Chinese (`zh-CN`, `zh-TW`), and more — stored in clean `strings_matcher.xml` overlays beside upstream `strings.xml` in the launcher (`LocaleIntegrityTest`) and across all 8 GlassKit add-ons (`tools/validate-addon-locales.py`, `248/248` checks in CI).
- **Universal Signed Release APKs, Synchronized Add-on Versioning, OTA `SelfUpdater` & No-SDK Update Scripts:**
  - GitHub Actions release pipeline (`.github/workflows/release.yml`) validating all 31 launcher + 8×31 add-on locales, automatically syncing release `versionCode`/`versionName` across all 8 add-on APKs (so OTA & scripts reliably detect GlassKit/translation updates), signing everything with a stable release key, and publishing `manifest.json` + `SHA256SUMS.txt`.
  - Re-enabled in-app OTA **Updates** in *Launcher Settings* with `BuildConfig.MATCHER_VERSION` comparison, `manifest.json` support (launcher + individual changed add-ons), and automatic `MY_PACKAGE_REPLACED` `ServiceRepair` to keep `HomeKeyService` bound after OTA updates.
  - Lightweight `update.ps1` (Windows) & `update.sh` (macOS/Linux) for 1-command binary updates via ADB without JDK/SDK.
  - Added [`UPDATE.md`](UPDATE.md) for safe AI-agent incremental updates & cherry-picking.
- **UI Polish:** Control Center *Settings → Reorder tiles* now uses opposed swap arrows (`ic_swap_vert`) instead of duplicating the Apps grid icon.

### Feature → Files Map (`v1.2.0`)
| Feature (for Path D cherry-picking) | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **60 FPS Dock & HeroArt Performance Fix** | `DockDecoration.java`, `MainActivity.java`, `HeroArt.java`, `GlassView.java` | No |
| **6-Preset Glass Material System (`GlassStyle`)** | `ExpressiveGlass.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `LauncherSettingsActivity.java`, `MainActivity.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `GlassView.java`, `FocusRingController.java`, `AppAdapter.java`, `AppLibraryDialog.java`, `FolderDialog.java`, `QuickSettingsActivity.java`, `RecentsDialog.java`, `MediaMiniPlayerDialog.java`, `DiscoverDialog.java`, `QrSetupDialog.java`, `ClockScene.java`, `ExpressiveGlassTest.java` | Yes (`patches/addons/*/…/GlassKit.java` + add-on activities) |
| **In-App "Learn Button" Remote Remapper** | `RemoteKeys.java`, `FeaturePrefs.java`, `HomeKeyService.java`, `InputKeyService.java`, `Config.java`, `RemoteMapperDialog.java`, `LauncherFeatureSettings.java`, `RemoteKeysTest.java` | No |
| **Expanded Phone QR Web Editor** | `QrConfigServer.java`, `FeaturePrefs.java`, `Config.java`, `AmbientWeather.java`, `MainActivity.java`, `ClockScene.java`, `NewFeaturesTest.java` | No |
| **31-Locale System (Launcher + 8 Add-ons)** | `patches/locales/values*/*.xml`, `patches/locales_config.xml`, `LocaleIntegrityTest.java`, `tools/validate-addon-locales.py`, `apply-setup.ps1` | Yes (`patches/addons/*/app/src/main/res/values-*/`) |
| **OTA `SelfUpdater` + `MY_PACKAGE_REPLACED` Repair** | `SelfUpdater.java`, `TvHomeApp.java`, `AndroidManifest.xml`, `LauncherFeatureSettings.java`, `FeaturePrefs.java`, `NewFeaturesTest.java`, `.github/workflows/release.yml`, `update.ps1`, `update.sh` | Yes (CI syncs add-on `versionCode`/`versionName` & signs all 8 APKs) |
| **Control Center Reorder Tiles Icon (`ic_swap_vert`)** | `QuickSettingsActivity.java` (line ~973) | No |

---

## `v1.1.2` — Sharp Home Mode, GPU `RenderNode` Panel Cache & Crisp `960×540` Rims

### Highlights
- Added live **Home backdrop blur** toggle in *Launcher Settings* (`FeaturePrefs.KEY_HOME_BACKDROP_BLUR`) so users can disable full-screen Home dimming/blur behind modals.
- Added GPU `RenderNode`-cached per-panel frosted interior blur (`uInteriorFill = 1.0f`) paired with untouched `960×540` `uSharp` optical rim refraction across modals, context menus, Dock, top circular pills, beveled clock, and all 8 add-ons (`EXTRA_OVER_SHARP_BACKDROP`).
- Added 4-screenshot `v1.1.2` visual showcase in [`docs/GALLERY.md`](docs/GALLERY.md).

### Feature → Files Map (`v1.1.2`)
| Feature | Files in `patches/` | Add-ons affected? |
|---|---|---|
| **Sharp Home Mode & `960×540` Crisp Rims** | `ExpressiveGlass.java`, `FeaturePrefs.java`, `LauncherFeatureSettings.java`, `MainActivity.java`, `DockDecoration.java`, `FrostedPillDrawable.java`, `LiquidClockView.java`, `QuickSettingsActivity.java`, `OverlayActivity.java`, `LauncherSettingsActivity.java`, `AppLibraryDialog.java`, `FolderDialog.java`, `RecentsDialog.java`, `MediaMiniPlayerDialog.java`, `DiscoverDialog.java`, `QrSetupDialog.java` | Yes (`patches/addons/*/…/GlassKit.java`) |

---

## `v1.1.1` — Full 43-Shot Gallery, Add-on Modularity Docs & Pinned Upstream CleanYourTV 3.6+

### Highlights
- Pinned upstream `Gathin23/cleanyourtv` to commit `be6087056a1c7d4f08f3f1cc778d92374d86ef27` (`-UpstreamRef` flag in `apply-setup.ps1`).
- Documented adding/removing any of 40+ upstream add-ons and visually matching them with `GlassKit.java`.
- Added 43-screenshot full-UI visual gallery (`docs/gallery/v1.1.1/`).

---

## `v1.1.0` — Liquid Glass 2.0, Material 3 Expressive Nested Blur, 4K Aerials, Double-Tap Keys & HA Camera PiP

### Highlights
- 4-layer AGSL Liquid Glass 2.0 optical refraction with 2-`RenderNode` Material 3 Expressive GPU nested blur.
- 3D tactile tile tilt physics + `TileSheenDrawable`.
- 4K HEVC Apple TV Aerial streams + favorite loop pinning (`★`).
- Three-level remote key mapping (`tap` / `double:` / `hold:`).
- Home Assistant live `camera.*` PiP overlay (`HaCameraOverlay`) + Discover & Phone QR setup.

---

## `v1.0.0` — Initial Public Release

- Initial Liquid Glass Android TV / Google TV launcher overlay on CleanYourTV + 8 GlassKit-styled modular add-ons + automated ADB setup and safe rollback scripts.
