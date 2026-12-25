<p align="center">
  <img src="docs/gallery/v1.3.6/00-matcher-banner.jpg" alt="Matcher — Liquid Glass Android TV Launcher" width="760" />
</p>

# Matcher — Liquid Glass Android TV / Google TV Experience

**Matcher** is an ad-free, Apple tvOS 26–inspired Liquid Glass launcher, modular add-on suite, and automated deployment kit for **Android TV / Google TV** (Android 13/14+, built on top of [CleanYourTV](https://github.com/Gathin23/cleanyourtv)).

Designed to run smoothly even on 2 GB RAM streaming boxes (reference device: **Xiaomi TV Box S 3rd Gen**, `MiTV-AFMU0`, Android 14 / SDK 34), Matcher turns Google TV into a fast, clutter-free living-room interface with optical Liquid Glass refraction, system-wide overlays, smart-home controls, and zero sponsored home-screen ads.

> **Documentation hub:**
> - **Incremental Updates (Users & AI Agents — Skip Debloat!):** [`UPDATE.md`](UPDATE.md) & [`CHANGELOG.md`](CHANGELOG.md)
> - **Amazon Fire TV (experimental, redirect-only):** [`docs/amazon-fire-tv.md`](docs/amazon-fire-tv.md)
> - **Visual Gallery (`v1.3.5` — Live 4K Aerial *Liquid Clear*, 2-Row Top Pills, `3×2` Control Center, Discover & Radio + `v1.2.5` + `v1.2.2` + `v1.1.2` + 43 `v1.1.1` shots):** [`docs/GALLERY.md`](docs/GALLERY.md)
> - **Users (Czech guide):** [`docs/README-cs.md`](docs/README-cs.md)
> - **Contributors & Translators:** [`CONTRIBUTING.md`](CONTRIBUTING.md)
> - **AI Coding Agents:** [`AGENTS.md`](AGENTS.md) and [`SKILL.md`](SKILL.md)

---

## Visual Showcase (`v1.3.5` — Live 4K Aerial *Liquid Clear*, 2-Row Top Pills, `3×2` Control Center & Radio)

[![Gallery Release](https://img.shields.io/badge/Gallery-v1.3.5_(67_Screenshots)-38BDF8?style=flat-square)](docs/GALLERY.md)

| New in `v1.3.5` — Live 4K Aerial Home, 2-Row Pills & Spinning Vinyl | New in `v1.3.5` — `3×2` Control Center Over Live 4K Aerial |
|---|---|
| ![v1.3.5 Home Screen](docs/gallery/v1.3.5/01-home-aerial-2row-pills.jpg) | ![v1.3.5 Control Center](docs/gallery/v1.3.5/05-control-center-3x2-header.jpg) |

| New in `v1.3.5` — Discover & Watch Next (Ad-Free Trending) | New in `v1.3.5` — 6-Column 16:9 App Library & Bidirectional Sort |
|---|---|
| ![v1.3.5 Discover](docs/gallery/v1.3.5/07-discover-watch-next.jpg) | ![v1.3.5 App Library](docs/gallery/v1.3.5/09-app-library-6col-sort.jpg) |

| New in `v1.3.5` — Floating Media Mini-Player | New in `v1.3.5` — Matcher Radio Add-on (9th Official Add-on) |
|---|---|
| ![v1.3.5 Media Mini-Player](docs/gallery/v1.3.5/03-media-mini-player-vinyl.jpg) | ![v1.3.5 Matcher Radio](docs/gallery/v1.3.5/04-radio-addon-liquid-clear.jpg) |

👉 **[Explore the full `v1.3.5` Photo Gallery (all 67 screens, Control Center drawer, folders, sharp corners & add-ons) → `docs/GALLERY.md`](docs/GALLERY.md)**

---

## Highlights & Features

### 1. Real-Time Liquid Glass 2.0, 7-Style Glass Material System, Typography Engine & Live Video Glass (`v1.2.0` – `v1.3.6`)
- **Unified Zero-Seam Liquid Glass Material, `0%–100%` Opacity Slider, Ken Burns Wallpaper Motion, Vertical Settings Sidebar & New Liquid Ribbon "M" Identity (`v1.3.6`):** Unified Liquid Glass 2.0 bezel↔interior compositing across all 6 glass styles, both *Home backdrop blur* modes, Dock, Top Pills, Media Mini-Player, nested context menus, external-app overlays, and all 9 modular add-ons (`GlassKit`) — eliminating transition seams, removing 3-shade Obsidian Dock banding, keeping `uSharp` crisp for sharp curved-bezel prism refraction everywhere, aligning `Clear` crystal clarity 1:1, and fixing ambient glow propagation in Media Mini-Player, Settings long-press context menus, and live toggles; upgraded **Glass opacity** to a smooth 21-stop **`0%–100%` slider (5% steps)** synced across Launcher and all 9 add-ons; added **Wallpaper motion** (gentle Ken Burns slow zoom & pan for static wallpapers on Home & Screensaver with zero-copy GPU live refraction, **Behind-menu refraction Hz** slider, and exact-frame pause/resume sync for both Ken Burns motion and Aerial/Local videos behind menus, add-ons, and Mini-Player focus glides); refreshed Matcher's app icon & TV banner to the new iOS-style **Liquid Glass Ribbon "M"** squircle; moved **Launcher Settings** navigation into a scrollable **left vertical sidebar**; overhauled **Local & USB photo/video** dialogs (zero edge clipping, right-side Delete button with confirmation, unified naming across 36 locales, Close button); and integrated 7 upstream CleanYourTV reliability fixes plus a full codebase stability/security/performance audit (`486/486` Launcher unit tests + Radio tests + `315/315` add-on locale validations).
- **Language-Proof 2-Row Responsive Top Bar, Auto-Size Hero Titles & Universal Control Center Wallpaper/Video Skip (`v1.3.5`):** Rebuilt Home's top-bar layout solver (`computeSmartTopBarPlan`) into a 5-stage responsive layout that automatically stacks the date cleanly below the clock across the full header width whenever wide pills need room (eliminating `"MONDA…"` clipping and aligning `PM`/`|`/`date` on one baseline when inline), fits all 7 English wide pills in one sleek compact row, and **automatically wraps into 2 balanced right-aligned rows (`82 dp` tall ≤ `99.5 dp` left clock+date column = zero extra vertical height!)** for longer locales (`cs`, `de`, `fr`, `ru`, `el`, `pt`, etc.) and when the Media Vinyl pill appears — with full 2D D-pad navigation, dead-centered Vinyl (`26 dp`) & top-bar app icons in both 1-row and 2-row modes, and a strict No-Gibberish Invariant (never `"I…"`/`"R…"` stubs or empty wide boxes); added smooth **auto-size scaling for long Hero app & folder titles** above the Dock (`computeHeroTitleSp`, keeping short titles at `68 sp` while fitting long titles like *"Screen Recording App"* cleanly with zero `"…"` and zero vertical bounce); removed the intrusive `aerialQuickRow` strip from Control Center's tile grid and moved a **universal live-skip action** into Control Center's expandable **Settings** drawer supporting **Apple Aerial**, **Local/USB videos** (even advancing cleanly when a single file was picked if 2+ videos exist), **Picsum web photos**, **Local/USB photo galleries**, and multi-file themes without closing Control Center; and fixed `GlassView`'s focus ring freezing mid-glide when clicking top-bar pills with a mouse/air-mouse (`snapGlassToTarget`).
- **Local & USB Video/Photo Wallpapers, Phone QR Media Manager, Universal Screensaver Picker, Bidirectional App Library Sorting, Recents Grid & 2-Row CC Header + VPN Icon (`v1.3.4`):** Added **Local & USB background videos** (`.mp4`/`.mov`/`.mkv`/`.webm`/`.m4v` with 4-state *Home & Screensaver / Home only / Screensaver only / Off* target) and **Local & USB photo wallpapers** (`.jpg`/`.png`/`.webp` with configurable `5 min – 24 h` rotation) alongside a **Phone QR Media Manager** (multi-photo gallery upload + 250 MB disk-streamed video upload with 150 MB TV free-space safety guard & 1-click Play/Use/Delete); upgraded **Default screensaver** into a universal `DreamService` picker that respects custom system screensavers on manual triggers; added bidirectional **A–Z ↔ Z–A** & **↓ Newest ↔ ↑ Oldest** sorting in App Library, optional **Grid** layout in Recents, a compact 2-row top-right Control Center shortcut grid (`2+2`/`2+3`/`3+3` beside the clock, fitting all 6 tiles & bottom actions without scrolling), customizable **VPN** placement & Round/Wide pill style in *Top bar & Control Center icons*, independent live **Liquid glass clock** toggle, live spinning Vinyl while the Mini-Player is open, and fixes for Home sharp corners (non-banner icons & folders), full `matcher-backup.json` restore (including 7-column layouts & Home visibility), Diagnostics 9-addon count, and Remote buttons focus ring.
- **6-Column 16:9 App Library & Adaptive Folders, Standardized Home/CC Icons, Wallpaper-None Blur Fix & TCL Key Learning (`v1.3.3`):** Redesigned **App Library** (`AppLibraryDialog`) into a uniform **6-column 16:9 TV banner grid** (matching Home & Folders, with centered icon fallback on a dark gradient card for non-banner apps, sheen, 3D tilt, and wobbly `GlassView` focus ring) and upgraded **Folders** (`FolderDialog`) to an **adaptive 1–6 columns per row** 16:9 layout (larger cards & compact panel for 1–5 apps, capping at 6 apps/row to match App Library); unified left-to-right shortcut order across Home, Control Center, and Settings to **`Inputs → Wi-Fi → Discover → Recents → App library`** and brought live green/orange/red Wi-Fi status tinting to Control Center; added a 3-mode **Media mini-player** visibility option (*Playing & paused / Only while playing / Hidden*) in all 36 languages so paused background sessions (such as Spotify) can be hidden cleanly; fixed Home backdrop blur disappearing when Wallpaper is set to **None**; and merged **PR #7 (`@artlp`)** so TCL BT remote buttons sharing Linux `KEY_UNKNOWN` (`scanCode 240`) learn by keycode instead of colliding.
- **Customizable Home & Control Center Icons, Round/Wide Pill Styles, Weather Sync & World Clock Blur Fix (`v1.3.2`):** Independently place **Inputs**, **Wi-Fi**, **Discover**, **Recents**, and **App library** on **Home**, **Control Center**, **Both**, or **Hidden** and toggle **Round (icon only)** vs **Wide (icon + short label)** per Home pill with automatic header overflow protection (`fitTopButtonsToHeader`); added automatic `WeatherLocationProvider` city/coordinate sync from the Weather add-on plus on-TV Open-Meteo city search; and fixed backdrop blur restoration after returning from World Clock / add-on fullscreen previews (`ACTION_ADDON_RESUMED`).
- **Typography Engine — Bundled Variable Inter, Live TV Font Picker & 35 MB Streamed BYOF Upload (`v1.3.0` – `v1.3.1`):** Added bundled variable **Inter** (`opsz` + `wght`, SIL OFL 1.1) alongside **Outfit**, **Manrope**, and **System**, a live-preview TV font picker (*Settings → Appearance → UI font*), and a **35 MB** 16 KB disk-streamed Phone QR custom `.ttf`/`.otf` uploader with automatic OpenType `opsz` optical sizing for variable fonts (e.g., `SF-Pro.ttf`).
- **CleanYourTV `v3.7.0` Sync, 36 Languages, Vivid Netflix/YouTube Glow, USB `wait_storage` & Safety Guards (`v1.2.9`):** Expanded localization to **36 languages** across Matcher Launcher and all 9 add-ons (adding Japanese `ja`, Greek `el`, and Slovenian `sl` — `315/315` add-on locale sets validated); upgraded `AppAdapter.vividColor` to `32×32` so Netflix/YouTube banners radiate vivid red instead of grey; integrated upstream `sleep-timer` late-alarm recovery (`Timer.due` / `Timer.retryOnce`), adopted USB storage `wait_storage` auto-refresh, Fire TV Appstore tile (`com.amazon.venezia`), Google TV 14 `pano.action.SLEEP` screensaver fallback, and Skyworth/Coocaa multi-user + Amlogic stock-launcher safety guards in `LocalAdbClient`.
- **Scrollable Overflow Dock, Interactive Auto-Screensaver, Full Mouse Support, 6 Window Animations & Android 14 Reliability (`v1.2.8`):** Pin up to **16** apps in the Dock (horizontal carousel with auto-hiding directional chevron + ambient-reactive bottom liquid scrollbar, one-time exceed explanation, and live overflow support in *Replace*, *Edit dock*, and *Move*); full interactive parity between automatic Android TV `ClockDream` and manual Screensaver (music skip/play-pause, Aerial skip/pin, volume pass-through); comprehensive single-click, right-click, wheel, and drag-slider **Mouse / Air-Mouse** support across Launcher, Screensaver, and all 9 add-ons; **6 GPU 60 FPS window animation styles** (*Liquid Rise*, *Depth Zoom*, *Side Slide*, *Elastic Pop*, *Soft Fade*, *Instant Fade*) localized in all 33 languages; autonomous Android 14 post-update `HomeKeyService` self-healing (eliminating 500 ms key-filter lag/repeat bursts); seamless Liquid Glass backdrop handoff & caching when opening Radio/add-ons from the Media Mini-Player arrow or external intents; and unclipped focused Radio station rows.
- **9th Official Add-on (BYOS Internet Radio), 60 FPS `GlassKit`, Spatial Pill Glow & Phone QR App Rename Fix (`v1.2.7`):** Added **Matcher Radio** (`com.ryslavy.matcher.radio` — zero preloaded stations, Phone QR CSV/M3U/PLS/ASX web editor, optional Radio Browser search, background `MediaSession` + live ICY track metadata, crisp vector media controls, 33 locales); ported Launcher's pre-baked `GLOW_CACHE` and GPU `RenderNode` FBO panel caching to all 9 `GlassKit` add-ons for locked 60 FPS D-pad navigation; unified spatial ambient glow sampling across both top status pills and Dock; and fixed Phone QR custom app labels (propagated everywhere including App Library & module cards) + hidden app overrides with instant reload.
- **Live Home & Screensaver Aerial Video Glass, Native / 60 Hz Refraction Sliders & Instant Wallpaper Sync (`v1.2.5` – `v1.2.6`):** Play Apple TV 4K HEVC / 1080p slow-motion Aerials live behind Home and the Screensaver with real-time Skia-accelerated blurred + sharp video refraction across Dock, top pills, modals, Media Mini-Player, Screensaver Now Playing card, and all 8 add-ons (over zero-copy Android `SharedMemory`), plus 4 D-pad sliders in *Settings → Appearance → Live refraction quality* scaling from `240×135` up to **`Native (1920×1080)`** and **`60 Hz`** (with safe `320×180 · 12/5/8 Hz` defaults for 2 GB boxes), live wallpaper updates across all open popups/add-ons without reopening, photo/Picsum fallback in the Screensaver when video is off, and universal **v1+v2+v3** signed APKs with Android 9 (Mi Box S) OTA/add-on installer compatibility.
- **Sharp Corners Mode, Frosted Fill Toggle & Unified Add-on Glass (`v1.2.5`):** Toggle **Sharp corners** (`0 dp` 90° edges everywhere — tiles, folders, Dock, pills, modals, living focus ring & all 8 add-ons), toggle **Frosted glass fill** vs clean transparent/solid glass, and adjust unified **Glass opacity (`30%–100%`)** across the entire launcher and every `GlassKit` add-on (with diagonal corner glare eliminated on all modals & floating QuickBars).
- **Android TV Default Screensaver (`DreamService`) & Antenna / TNT Inputs (`v1.2.5`):** Register Matcher directly in Android TV's *Screen Saver* picker (with 1-click Google TV setter/restore via `WRITE_SECURE_SETTINGS` or loopback ADB) and automatically discover hardware broadcast tuners (*Antenne TNT* / DVB-T / ATSC / Cable / Satellite) in the Inputs menu (with an optional *Always show Antenna / TNT in Inputs* toggle).
- **7-Preset Glass Material Design System (`v1.2.0` – `v1.2.5`):** Switch live in *Launcher Settings → Glass style* between **Frosted Tonal**, **Pure Black (OLED)**, **Frost White** (full light-glass inversion with dark graphite text, dark icons & dark Fresnel focus ring), **Clear Crystal**, **Liquid Clear** *(full-surface crystal glass with 4-tap RGSS optical transparency on Dock & pills, GPU `RenderEffect` title drop shadows, and curved edge refraction across every modal & add-on)*, **Chromatic Tint (Material You)**, and **Auto (Day / Night)** — synchronized live across Home, Dock, top circular pills, all overlays/menus, and all 8 modular add-ons (`GlassKit`), with **3-mode Dock ambient glow** (*Full / Glow only / Off*) and **theme UI fonts** (`outfit` / `manrope` / `system`).
- **4-Layer Optical Refraction & Locked 60 FPS Dock (`v1.2.0` + `v1.2.1`):** Custom Android 13/14 AGSL `RuntimeShader` (`ExpressiveGlass`) renders curved meniscus refraction with 5-tap corner-weighted RGB prism dispersion, dark-TV highlight protection, and directional Fresnel speculars across all 4 tiers: Wallpaper/HeroArt (Layer 0) → Hardware-cached `DockBackdropView` + dedicated `DockTintOverlayView` (`420 ms` cubic S-curve color glides & scroll-clipped `TopFade` sync), Top Pills & Clock (Layer 1) → Modals, Overlays & Add-ons (Layer 2) → Nested Context Menus & Pickers (Layer 3 via `nestedRefraction`). Asynchronous `O(W·H)` `HeroArt` blur + `LAYER_TYPE_HARDWARE` Dock caching keep D-pad focus glides locked at **60 FPS (0.00% jank)** on 2 GB RAM Mali-G31 TV boxes.
- **Optional Sharp Home Mode, Nested Menu Blur Toggle & Global Liquid Glass Optics (`v1.1.2` + `v1.2.1`):** Toggle **Home backdrop blur** off in *Launcher Settings* to keep Home 100% razor-sharp (0% dim), and independently toggle **Nested menu blur** (`nested_menu_blur`) to keep parent modals 100% sharp behind Layer-3 context menus and sub-dialogs. Floating panels and nested popups automatically engage **GPU `RenderNode`-cached opaque frosted interior blur** (`uInteriorFill = 1.0f` — locked 60 FPS, zero bleed-through) paired with **untouched crisp `960×540` / `640×360` optical rim refraction** across modals, Dock, top-right pills, beveled clock, and all 8 glass add-ons. The renamed **Liquid Glass optics** toggle now applies globally across the launcher, all 8 add-ons, and Brightness / Sleep Timer floating quick bars.
- **Random Web Wallpapers (`picsum.photos`), 3-Tier Seamless Reload & Full 16-Grid Layout Fit (`v1.2.1`):** Pick **Random web photo (Picsum)** right in *Launcher Settings → Wallpaper* (or Phone QR Web Editor) for automatic hourly 1920×1080 CC0/Unsplash photography with offline Frame-0 caching, and zero stale refraction when switching to *No wallpaper*. Settings and wallpaper changes hot-reload in place with zero black flicker (Tier 1), layout changes crossfade seamlessly preserving exact tile focus (Tier 2), all **16** `4–7 cols × 0–3 rows below dock` layouts fit 1080p cleanly without clipping, *Module Cards* cleanly hide add-on icons across both Home and App Library, Control Center *Settings* collapses symmetrically, and post-OTA `ServiceRepair` automatically re-binds Accessibility services on Android 14.
- **60/120 FPS Material 3 Expressive Nested Blur:** Opening a context menu or picker over any modal smoothly crossfades the parent panel into a hardware-cached 2-`RenderNode` GPU Skia Gaussian + `BACKDROP_AGSL` veil (vibrancy, wallpaper-derived tonal tint, IGN anti-banding grain) rasterized **once** into a compositing layer while keeping the parent's outer Liquid Glass rim razor-crisp.
- **3D Tactile Tile Physics & GPU Pre-Warming:** Spring-damped 3D tile tilt, subtle living focus sway, tilt-coupled specular sheen (`TileSheenDrawable`), instant animation freeze on app launch (`prepareForAppLaunch`), and eager GPU `prepareToDraw()` uploads across wallpapers, hero art, and clock maps.
- **Smart Context Adaptation:** Automatically switches to smooth frosted glass over external video/DRM apps (Netflix, YouTube, Disney+, etc.) so Home wallpaper colors never leak onto live playback.
- **Optional iOS 26 Beveled Clock (`LiquidClockView`):** Toggleable in *Settings → Liquid Glass clock*; defaults to crisp luminous typography.
- **Living Fresnel Focus Ring:** Spring-damped wobbly glass focus highlight that dynamically adapts to tile/app colors.

### 2. Apple tvOS-Style System Overlays (Accessible Over Any App)
- **Control Center** *(Hold Home ~0.55 s or Gear button)*: Media controls, Brightness, Sleep Timer, Quiet Hours, Good Night scene, Bluetooth / Headphones, Aerial Video Screensaver, Home Assistant smart-home & live camera grid, and direct jumps to App Library, Discover, Recents, Settings, and Standby.
- **App Library** *(Apps key)*: Unified **6-column 16:9 TV banner grid** (matching Home & Folders, with clean icon-card fallback for non-banner apps and sortable order), keeping the Home screen clean and minimal.
- **App Switcher / Recents** *(Hold Back ~0.5 s)*: Horizontal card carousel with swipe/OK app switching, force-stop management, and a 3-mode **Add-ons in Recents** filter (*Hidden / Module cards / Show all*).
- **Folders** *(Hold OK on any tile → Add to folder)*: Multi-app **6-column 16:9** glass folders with instant *Add apps*, *Rename*, *Reorder*, *Move to another folder*, *Dissolve*, and clean right-aligned folder counts & dock dots across all `0–3` row grids.
- **Media Mini-Player** *(Spinning Vinyl disc in top bar)*: Multi-session switcher, album art, live scrubbable seek bar, and zero-flicker opening.
- **Ambient & 4K HEVC Aerial Video Screensaver:** Apple TV 4K HEVC Aerial streams (with automatic 1080p SDR fallback), favorite loop pinning (`★`), live time/date, Open-Meteo local weather + sunrise/sunset, Now Playing card, optional OLED pixel drift, and one-press launch.

### 3. Discover, Smart Home, Live Camera PiP, Photos & Phone QR Setup
- **Discover Overlay** *(Compass icon in Control Center)*:
  - **Continue Watching:** Reads Android TV Watch Next & preview channels (with 1-click local ADB `READ_TV_LISTINGS` grant right from the TV).
  - **Unsponsored Trending Picks:** TMDB + Trakt + Plex filtered to your installed apps, with region selector (`CZ/SK/DE/GB/US`), animation filter, optional direct `nuvio://tmdb/...` deep-linking, and a **Hold OK / Menu → Open in…** app picker showing every TMDB-matched installed streaming service with real app icons.
- **Configure Everything From Your Phone via QR Code (`QrConfigServer`):** Spins up an ephemeral 5-minute LAN web UI with a scannable QR code on TV so you can map **remote buttons** (from a live dropdown of your TV's installed apps), set your **weather city/coordinates**, customize **app labels & hidden apps**, upload a **custom wallpaper directly from your phone gallery**, export/import **`config.json`**, or paste **TMDB, Trakt, Plex, Home Assistant, Immich, and GitHub Releases** settings without typing on a TV remote.
- **In-App "Learn Remote Button" Remapper (`v1.2.0`):** Open *Launcher Settings → Remote buttons → Learn remote button* on any Android TV remote, press any physical shortcut button (Netflix, YouTube, Prime, Apps, color keys, etc.) to auto-detect its `keyCode` & `scanCode`, and assign independent **Tap**, **Double-Tap**, and **Hold (0.5 s)** actions — zero ADB or JSON editing required.
- **Home Assistant Smart Home & Live Camera PiP (`HaCameraOverlay`):** Fast toggle tiles for lights, switches, and scenes plus floating smoked-glass live PiP previews for `camera.*` entities directly from Control Center over any app or Home.
- **Immich Photo Sync:** Periodically syncs a chosen album from your self-hosted Immich server for wallpapers/screensaver.

### 4. Ergonomics, Safety & Recovery
- **Three-Level Remote Remapping (`HomeKeyService` / `InputKeyService`):** Separate Tap, Double-Tap (`double:`), and Long-Press (`hold:`, ~0.5 s) actions for every shortcut button (zero added tap delay on keys without `double:`), support for `action:<intent>` vendor shortcuts (e.g. `action:android.settings.DISPLAY_SETTINGS` for TCL picture settings), automatic **Gamepad Passthrough** for Moonlight / game streaming, and `stock_home_redirect` recheck for TVs where stock Google TV launcher cannot be disabled.
- **Soft UI Click Sounds, Auto-Fading Captions & Air-Mouse / Pointer Support** across every screen, popup, and dialog (plus sRGB wallpaper decoding for zero per-frame GPU color conversion on Mali/Android TV).
- **Crash-Loop Recovery Watchdog** (`CrashWatchdog`), **1-Click Default Home Setup & Restore** via loopback ADB (`LocalAdbClient`, with Android 14 `setupwraith` Wi-Fi safety guard & automatic rollback), and **On-TV Accessibility Home Redirect** for locked TV boxes that block disabling the stock launcher.

### 5. Modular Glass Add-ons (9 Included by Default, 40+ Available Upstream)
All 9 default add-ons ship with **all 36 locales** (matching the launcher) and share GPU-accelerated [`GlassKit.java`](patches/addons/brightness/app/src/main/java/io/github/maxhayim/brightness/GlassKit.java) (`Theme.GlassOverlay` + `RenderNode`-cached Liquid Glass 2.0 AGSL + 7 Glass Styles incl. *Liquid Clear* + 2-`RenderNode` Material 3 Expressive nested blur + `GLOW_CACHE` living Fresnel focus ring):
1. **Brightness** — Dim screen below TV hardware minimum + warm night filter + floating quick bar.
2. **Sleep Timer** — 15–120 min timer, weekly wake/sleep schedule, exclusion dates, HDMI-CEC standby + quick bar.
3. **Headphones** — Battery level + auto-pause & mute TV speakers when Bluetooth headphones disconnect.
4. **Bluetooth Connect** — 1-click connect/disconnect for paired BT audio devices.
5. **Quiet Hours** — Scheduled night-time volume cap.
6. **Weather** — 3-day Open-Meteo forecast & air quality index.
7. **World Clock** — Up to 6 world clocks + optional screensaver.
8. **Capacity Stats** — Live RAM and storage breakdown.
9. **Radio** — Clean BYOS internet radio player (zero preloaded streams, Phone QR CSV/M3U/PLS/ASX manager, optional Radio Browser search, live ICY metadata & background `MediaSession`).

> **Fully Modular — Add or Remove Anything You Want:** You do **not** have to install all 9 add-ons. Pass `-SkipAddons` to `apply-setup.ps1`, hide/uninstall any add-on you don't need, or pick **any of the 40+ community add-ons** from [`Gathin23/cleanyourtv/tree/main/addons`](https://github.com/Gathin23/cleanyourtv/tree/main/addons) (such as **Ad Blocking** for Pi-hole/AdGuard Home, **TV Hub** IPTV/HDHomeRun, **Frigate Glance**, **Game Day**, **Remote Access**, **Scoreboard**, **Files card**, **Floating Clock**, **Winter Cabin**, **Koi Pond**, **Neon Dream**, **News screensaver**, etc.). Any newly added add-on can be styled to match Matcher's Liquid Glass 2.0 aesthetic automatically using `GlassKit.java` — see [`SKILL.md`](SKILL.md#playbook-4--adding-visually-matching-glasskit-or-removing-modular-add-ons).

---

## Languages & Translations

| Component | Languages Included | Notes |
|---|---|---|
| **Launcher (`com.gathin.tvhome`)** | **All 36 locales** (`en`, `cs`, `sk`, `pl`, `hu`, `de`, `es`, `es-419`, `fr`, `it`, `pt`, `pt-PT`, `nl`, `ru`, `uk`, `tr`, `ar`, `iw`, `ko`, `ja`, `zh-CN`, `zh-TW`, `da`, `sv`, `nb`, `fi`, `ca`, `ast`, `el`, `sl`, `sr-Latn`, `th`, `vi`, `in`, `bn`, `uz`) | Clean `strings_matcher.xml` overlays beside upstream `strings.xml`, guarded by `LocaleIntegrityTest` (valid XML + 100% placeholder parity). Community translation refinements welcome via PR! |
| **9 Modular Add-ons** | **All 36 locales** (`en` + same 35 languages across `brightness`, `sleep-timer`, `headphones`, `bluetooth-connect`, `quiet-hours`, `weather`, `world-clock`, `capacity-stats`, `radio`) | 100% localized add-on UIs (including all upstream strings extracted in `brightness`, `quiet-hours`, and `bluetooth-connect` + runtime locale forwarding); validated by [`tools/validate-addon-locales.py`](tools/validate-addon-locales.py) (`315/315` checks). Native-speaker refinements welcome via [`CONTRIBUTING.md`](CONTRIBUTING.md#3-adding-or-improving-translations)! |

---

## Updating an Existing Installation (Without Re-Running Debloat)

Already have Matcher installed? See [`UPDATE.md`](UPDATE.md) and [`CHANGELOG.md`](CHANGELOG.md):
- **On TV (OTA, no PC):** *Launcher Settings → Updates (GitHub Releases)* (for signed Release APKs `v1.2.0+`, automatically restores `HomeKeyService` after upgrade; also compatible with **Obtainium** matching `matcher-launcher-*.apk`).
- **Fast binary install/update via ADB (no JDK / SDK):** `python3 update.py <TV_IP>` (Linux / macOS / Windows — add `--install-addons` to also install all 9 signed add-ons!), `./update.sh <TV_IP>` (macOS / Linux), or `powershell -ExecutionPolicy Bypass -File .\update.ps1 -TvHost <TV_IP>` (Windows).
- **AI Agent source update / single-feature cherry-pick:** Tell your agent *"Read `UPDATE.md` and `CHANGELOG.md` from `ryslavy/matcher` and update my launcher (or apply only feature X) without touching debloat or `my-theme/config.json`."*

---

## How Matcher Works & Where the Rest of the Source Lives

Matcher is packaged as an **overlay patch kit** built on top of upstream [**`Gathin23/cleanyourtv`**](https://github.com/Gathin23/cleanyourtv) (verified against CleanYourTV `v3.7.0`, commit [`e48b613`](https://github.com/Gathin23/cleanyourtv/commit/e48b6130)). That is why `patches/` contains only our new and modified files — Gradle build scripts, base launcher classes, add-on projects, themes, and 500+ TV profiles live upstream and are fetched automatically by [`apply-setup.py`](apply-setup.py) / [`apply-setup.ps1`](apply-setup.ps1).

| What you are looking for | Where it lives |
|---|---|
| **Base launcher project & Gradle build (`build.gradle`, `gradlew`, `build-and-install.*`)** | [`Gathin23/cleanyourtv/tree/main/launcher`](https://github.com/Gathin23/cleanyourtv/tree/main/launcher) |
| **All modular add-on source repos (8 matched by default + 32+ more upstream)** | [`Gathin23/cleanyourtv/tree/main/addons`](https://github.com/Gathin23/cleanyourtv/tree/main/addons) |
| **33+ ready-made themes** | [`Gathin23/cleanyourtv/tree/main/themes`](https://github.com/Gathin23/cleanyourtv/tree/main/themes) |
| **504+ TV / Box device profiles & debloat lists** | [`Gathin23/cleanyourtv/tree/main/docs/devices`](https://github.com/Gathin23/cleanyourtv/tree/main/docs/devices) & [`examples/`](https://github.com/Gathin23/cleanyourtv/tree/main/examples) |
| **Remote scancode / keycode guide** | [`Gathin23/cleanyourtv/blob/main/docs/REMOTE.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/REMOTE.md) |
| **Safety rules, config switches & troubleshooting** | [`DOS-AND-DONTS.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/DOS-AND-DONTS.md), [`switches.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/switches.md), [`TROUBLESHOOTING.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/TROUBLESHOOTING.md) |
| **Matcher's Liquid Glass 2.0, Control Center, Folders, Discover, Camera PiP & add-on overrides** | [`patches/`](patches/) in this repository (applied automatically by `apply-setup.ps1`) |

> **Reproducible builds:** `apply-setup.py` / `apply-setup.ps1` pin the verified upstream commit (`e48b61303a96f5b1af30b9b879355d3d8863c72a`) by default so future upstream refactors will not break your build. To test against the latest upstream `main`, pass `--upstream-ref main` / `-UpstreamRef main`.

---

## Quick Start (ADB Deployment)

### Prerequisites
- **Linux, macOS, or Windows** with **Git** and **Python 3** installed (pure Python 3 standard library — no `pip` needed for the root scripts!). `apply-setup.py` (and `apply-setup.ps1` on Windows) automatically detects or downloads **Google ADB Platform-Tools**, portable **Microsoft OpenJDK 17**, **Android SDK 34** licenses, and clones the verified upstream `Gathin23/cleanyourtv` commit. *(On Debian/Ubuntu, make sure `python3-venv` is installed.)*
- **No-compile fast install/update:** Prefer pre-built signed APKs from GitHub Releases without JDK/SDK? Just install `adb` and run `python3 update.py <TV_IP> --install-addons`.
- **Enable ADB on your TV / Box (same LAN):**
  1. On your TV, go to **Settings → System → About → Android TV OS build** and press **OK 7 times** until *Developer options* unlocks.
  2. Go to **Settings → System → Developer options** and enable **USB debugging** (or **Wireless debugging** on Android 14).
  3. Find your TV's IP address in **Settings → Network & Internet**.

### Step 0 — Clone Matcher & Identify Your TV / Box Model First (Important!)
```powershell
git clone https://github.com/ryslavy/matcher.git
cd matcher
```
Matcher is tested primarily on **Xiaomi TV Box S 3rd Gen** (`MiTV-AFMU0`, Android 14). **Every TV brand and firmware has its own quirks** (some integrated TVs like Sony, TCL, Philips, and Hisense tie HDMI inputs, picture settings, or tuners to vendor packages, and certain Xiaomi/Oppo firmwares enforce a HOME package allowlist requiring `-PlauncherApplicationId=...`).

Before running any debloat or replacing your stock launcher:
1. Check your exact device model and Android version over ADB:
   ```powershell
   adb shell getprop ro.product.manufacturer
   adb shell getprop ro.product.model
   adb shell getprop ro.build.version.sdk
   ```
2. **Look up your TV / box model in upstream CleanYourTV's device database:**
   - Device profiles: [`Gathin23/cleanyourtv/tree/main/docs/devices`](https://github.com/Gathin23/cleanyourtv/tree/main/docs/devices) *(also cloned locally to `./cleanyourtv/docs/devices/`)*
   - Safety rules & firmware pitfalls: [`docs/DOS-AND-DONTS.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/DOS-AND-DONTS.md) and [`docs/switches.md`](https://github.com/Gathin23/cleanyourtv/blob/main/docs/switches.md)
3. **Never apply `my-debloat.txt` to a different TV/box model** — always use `-SkipDebloat` on non-`MiTV-AFMU0` devices (or build a model-specific list from CleanYourTV's device doc after backing up `pm list packages -e`).

### Amazon Fire TV (Experimental)

Fire OS protects Amazon's launcher as the system HOME activity. Matcher can be sideloaded, but it cannot reliably replace that protected activity. The documented Fire TV method uses the separate [Home on Fire](https://github.com/toolicious/home-on-fire) app to redirect the remote's Home button and optionally launch Matcher at boot. This is a redirect, not a true system-default change; keep `com.amazon.tv.launcher` installed and enabled.

Do not run the full `apply-setup.py` / `apply-setup.ps1` deployment or any debloat list on Fire TV. Use the launcher-only update path and follow the [Fire TV guide](docs/amazon-fire-tv.md), which documents the tested device, setup, limitations, and rollback.

### Compatibility by Android Version & GPU

| Device Tier | Experience | Recommended Tweaks |
|---|---|---|
| **Android 13 / 14+ (`SDK 33+`), 2 GB+ RAM** | Full real-time 3D AGSL Liquid Glass refraction, blur veils & beveled clock | Works out of the box |
| **Android 8 – 12 (`SDK 26–32`)** | Automatic clean frosted/translucent fallback (no AGSL `RuntimeShader`) | Everything else works identically |
| **Older / weak GPUs (e.g. MediaTek MT5895, 1–1.5 GB RAM)** | Smooth with reduced-motion profile | Set `"reduced_motion": true` and `"glow_snap": true` in `my-theme/config.json`, and turn off *Liquid Glass optics* / *Liquid Glass clock* in Settings |

### Critical Pre-Flight Check (Android 14 / Google TV!)
> **WARNING — Do NOT skip this if running debloat!**
> On Android 14 Google TV boxes, the initial setup wizard (`com.google.android.tungsten.setupwraith`) owns your Wi-Fi profile. Disabling `setupwraith` while it still owns the Wi-Fi network causes Android 14 to **immediately delete your Wi-Fi credentials and drop ADB**.
>
> **Before running `apply-setup.ps1`:** On your TV, go to **Settings → Network & Internet → your Wi-Fi → Forget**, then reconnect to it once. (`apply-setup.ps1` automatically checks `dumpsys wifi` and aborts safely if `setupwraith` still owns the network.)

### Deploy Everything in One Command

**Option A — Any Android TV / Google TV box (recommended safe default — skips Xiaomi debloat list):**
```bash
# Linux / macOS / Windows (Python 3):
python3 apply-setup.py <TV_IP> --skip-debloat
```
```powershell
# Windows (PowerShell):
powershell -ExecutionPolicy Bypass -File .\apply-setup.ps1 -TvHost <TV_IP> -SkipDebloat
```

**Option B — Xiaomi TV Box S 3rd Gen (`MiTV-AFMU0`) full debloat + launcher + 9 add-ons + theme:**
```bash
# Linux / macOS / Windows (Python 3):
python3 apply-setup.py <TV_IP>
```
```powershell
# Windows (PowerShell):
powershell -ExecutionPolicy Bypass -File .\apply-setup.ps1 -TvHost <TV_IP>
```

> **Android 14 Wireless Debugging tip:** Pair once with `adb pair <TV_IP>:<PAIR_PORT>`, then pass the active connection port as `<TV_IP>:<CONNECT_PORT>` (note that Android 14 rotates the wireless port after reboot).

After deployment finishes, **wait 15 seconds before rebooting** so Android flushes package states to disk.

---

## Everyday Customization (No Code or With Your Own AI)

Matcher is intentionally opinionated, and **most visual elements can be toggled off or customized** without touching Java — or handed directly to your AI coding agent (`AGENTS.md` + `SKILL.md` are ready out of the box):

| What you want to change | Where to change it | Rebuild needed? |
|---|---|---|
| Toggle **Glass style (7 presets)**, **Dock bar opacity (30–100%)**, **Dock ambient glow (Full / Glow only / Off)**, **Add-ons in Recents**, **Liquid Glass clock**, **Liquid Glass optics** (global across launcher & add-ons), **Home backdrop blur**, **Nested menu blur**, **Random web photo (Picsum)**, **Remote buttons**, **UI click sounds**, **OLED drift**, **Discover region**, **Reload launcher**, **OTA Updates** | On TV: **Control Center → Settings → Launcher settings** | No |
| Toggle **Dock glass/opacity**, **Cinematic top shelf**, **Ambient/App glow**, **Grid columns**, **Reduced motion**, **Glow snap**, **Wallpapers**, **Dock apps**, **Remote buttons** | Edit [`my-theme/config.json`](my-theme/config.json) → run `python3 switch-theme.py my-theme <TV_IP>` (or `.\switch-theme.ps1 my-theme -TvHost <TV_IP>`) | No |
| Switch to any of **30+ upstream themes** (keeping your dock & remote keys) | `python3 switch-theme.py --list` → `python3 switch-theme.py <name> <TV_IP>` | No |
| Change the **UI font** everywhere (Home clock, greeting & date, tiles, Settings, Control Center, glass modals, Clock screensaver): built-in **Outfit**, **Inter**, **Manrope**, **System**, or upload your own **Custom** `.ttf` / `.otf` | On TV: **Control Center → Settings → Appearance → UI font** (with live typographic preview), upload `.ttf` / `.otf` via *Phone QR setup*, or set `"font": "inter"` / `"manrope"` / `"system"` / `"custom"` in [`my-theme/config.json`](my-theme/config.json) | No |
| Configure **TMDB, Trakt, Plex, Home Assistant, Immich** | On TV: **Control Center → Settings → Phone QR setup** | No |
| Add or remove **modular add-ons** (from 40+ upstream add-ons) and visually match new ones with **Liquid Glass 2.0** | Hide in TV *Settings → Module cards*, uninstall via ADB, pass `-SkipAddons`, or drop `GlassKit.java` into any upstream add-on (see [`SKILL.md`](SKILL.md#playbook-4--adding-visually-matching-glasskit-or-removing-modular-add-ons)) | Only for new/patched add-on APKs |
| Change **local weather city & sunrise/sunset coordinates** (defaults to `Prague`) | Edit `latitude`, `longitude`, `weather_city` in [`patches/launcher-config.xml`](patches/launcher-config.xml) (lines 503–505) | Yes (launcher APK) |
| Tone down/remove shader refraction, add a language, map a new remote, or create a device preset | Ask your AI agent (Claude Code, Codex, Gemini, Antigravity, Cursor) — it reads [`AGENTS.md`](AGENTS.md) & [`SKILL.md`](SKILL.md) automatically | Depends on change |

### 1. Replace Default Apps, Add-ons, Remote Keys & City With Yours
`my-theme/config.json` ships with a sample app dock and Xiaomi remote scancodes. After connecting ADB, either edit [`my-theme/config.json`](my-theme/config.json) manually or tell your AI agent:
> *"Read `AGENTS.md` and `SKILL.md`, detect my TV model against `cleanyourtv/docs/devices/`, inspect my installed apps and remote keys, set my weather city to `<Your City>`, remove World Clock, add `ad-blocking` and `game-day` from `cleanyourtv/addons/` matched to Liquid Glass with `GlassKit.java`, and deploy safely."*

### 2. Safe Full Rollback to Stock Google TV
```bash
# Linux / macOS / Windows (Python 3):
python3 restore-all.py <TV_IP>
```
```powershell
# Windows (PowerShell):
powershell -ExecutionPolicy Bypass -File .\restore-all.ps1 -TvHost <TV_IP>
```
Or directly on the TV without a PC: **Control Center → Settings → Restore stock Google TV launcher (ADB)**.

---

## Repository Layout

```text
matcher/
├── README.md                                  # Project overview & quick start (this file)
├── UPDATE.md                                  # Safe incremental update & cherry-pick guide
├── CHANGELOG.md                               # Release history & Feature -> Files Map
├── AGENTS.md                                  # Architecture, invariants & commands for AI agents
├── CONTRIBUTING.md                            # Developer workflow, Glass rules & translation guide
├── SKILL.md                                   # Reusable AI Agent Skill playbooks
├── LICENSE                                    # MIT License
├── apply-setup.py / apply-setup.ps1           # Full 1-command bootstrap, patch, build & deploy (Linux/macOS/Win)
├── update.py / update.ps1 / update.sh         # Fast no-SDK binary installer/updater via GitHub Releases
├── switch-theme.py / switch-theme.ps1         # Switch themes while preserving dock & remote keys
├── restore-all.py / restore-all.ps1           # Safe rollback to stock Google TV launcher
├── tools/validate-addon-locales.py            # Validator for all 9 add-ons x 36 locales
├── my-debloat.txt                             # Reference safe debloat list (Xiaomi TV Box S 3rd Gen)
├── my-theme/                                  # Active theme config.json + seasonal/mood wallpapers
├── presets/xiaomi-tv-box-s-3rd-gen/           # Device preset (debloat list & remote keymap)
├── docs/
│   ├── amazon-fire-tv.md                      # Experimental Fire OS redirect setup & rollback
│   ├── GALLERY.md                             # Version-pinned v1.2.2 visual gallery (54 screenshots)
│   ├── gallery/v1.2.2/                        # 1920x1080 Liquid Clear & new UI showcase shots (v1.2.2)
│   ├── gallery/v1.1.2/                        # 1920x1080 Sharp Home & crisp-edge shots (v1.1.2)
│   ├── gallery/v1.1.1/                        # Full 43-screen reference gallery (v1.1.1)
│   └── README-cs.md                           # Czech user & remote-control manual
└── patches/                                   # All launcher & add-on source/resource overrides
    ├── *.java / *.xml                         # Launcher Java classes, layouts, drawables & 36-locale overlays
    ├── *Test.java                             # JVM unit test suites (incl. 36-locale integrity, ADB safety & Liquid Glass tests)
    ├── appletv-frosted-glass.patch            # Unified git diff against upstream cleanyourtv
    └── addons/                                # GlassKit, manifests, styles & all 36 locales for 9 add-ons
```

---

## Credits & License
Built on top of [`Gathin23/cleanyourtv`](https://github.com/Gathin23/cleanyourtv) and its modular add-on ecosystem, released under the **MIT License** ([`LICENSE`](LICENSE)).

The optional **Inter** UI font (`"font": "inter"`) is © The Inter Project Authors, licensed under the **SIL Open Font License 1.1** ([`patches/INTER-OFL.txt`](patches/INTER-OFL.txt)).

The optional **Manrope** UI font (`"font": "manrope"`) is © The Manrope Project Authors, licensed under the **SIL Open Font License 1.1** ([`patches/MANROPE-OFL.txt`](patches/MANROPE-OFL.txt)).
