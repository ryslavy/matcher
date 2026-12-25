#!/usr/bin/env python3
"""Complete cross-platform (Linux / macOS / Windows) build & deployment script for Matcher.

Pure Python 3 standard library — no third-party packages required to run this script.
Bootstraps Google Platform-Tools (if adb is not on PATH), portable Microsoft OpenJDK 17
(if JDK 17 with jlink is not already installed), Android SDK 34 licenses, the pinned
Gathin23/cleanyourtv base, Matcher patches, optional debloat with Android 14
setupwraith Wi-Fi ownership guard, launcher + 9 Liquid Glass add-ons, and theme deployment.

Examples:
  python3 apply-setup.py 192.168.1.50 --skip-debloat
  python3 apply-setup.py 192.168.1.50
  python3 apply-setup.py 192.168.1.50:36977 --skip-debloat --skip-addons
  python3 apply-setup.py --tv-host 192.168.1.50 --debloat-file presets/xiaomi-tv-box-s-3rd-gen/debloat.txt
"""

from __future__ import annotations

import argparse
import os
import platform
import shutil
import stat
import subprocess
import sys
import tarfile
import time
import urllib.request
import zipfile
from pathlib import Path

DEFAULT_UPSTREAM_REF = "e48b61303a96f5b1af30b9b879355d3d8863c72a"
UPSTREAM_REPO_URL = "https://github.com/Gathin23/cleanyourtv.git"
ANDROID_SDK_LICENSE = (
    "8933bad161af4178b1185d1a37fbf41ea5269c55\n"
    "d56f5187479451eabf01fb78af6dfcb131a6481e\n"
    "24333f8a63b6825ea9c5514f83c2829b004d1fee\n"
)

JAVA_FILES = [
    "Config.java", "Motion.java", "ExpressiveGlass.java", "FocusRingController.java",
    "Folders.java", "FolderDialog.java", "FrostedPillDrawable.java", "HeroArt.java",
    "TopFade.java", "VinylDiscDrawable.java", "MediaSessionTracker.java",
    "MediaMiniPlayerDialog.java", "AppForceStopper.java", "RecentApps.java",
    "RecentsDialog.java", "AmbientWeather.java", "AerialCatalog.java",
    "LocalVideoCatalog.java", "LocalPhotoCatalog.java",
    "NightAudioController.java", "TileSheenDrawable.java", "ClockScene.java",
    "ClockActivity.java", "ClockDream.java", "ClockInputController.java", "QuickSettingsActivity.java",
    "OverlayActivity.java", "LauncherSettingsActivity.java", "RemoteKeys.java",
    "RemoteMapperDialog.java", "GamepadPassthrough.java", "HomeKeyService.java",
    "InputKeyService.java", "ServiceRepair.java", "ReloadReceiver.java",
    "AppAdapter.java", "LibraryApps.java", "WallpaperMood.java",
    "PicsumWallpapers.java", "WallpaperMotion.java", "WallpaperPlayer.java", "DockDecoration.java",
    "DockOverflowIndicatorView.java", "GlassView.java", "AppLibraryDialog.java", "MainActivity.java",
    "FeaturePrefs.java", "LiquidClockView.java", "UiClickSound.java",
    "PointerSupport.java", "LocalAdbClient.java", "CrashWatchdog.java",
    "TvHomeApp.java", "QrBitmap.java", "QrConfigServer.java", "QrSetupDialog.java",
    "HomeAssistantClient.java", "HaCameraOverlay.java", "ImmichSyncManager.java",
    "WatchNextRepository.java", "TraktClient.java", "PlexClient.java",
    "TrendingPicksRepository.java", "DiscoverDialog.java", "SelfUpdater.java",
    "LauncherFeatureSettings.java", "UiFont.java", "SystemDiagnostics.java", "BackupManager.java",
    "TvTunerInputs.java",
]

TEST_FILES = [
    "ExpressiveGlassTest.java", "FoldersTest.java", "MediaSessionsTest.java",
    "RecentAppsTest.java", "AmbientScreensaverTest.java", "TvOsFeaturesTest.java",
    "WallpaperMoodTest.java", "NewFeaturesTest.java", "RemoteKeysTest.java",
    "LocaleIntegrityTest.java", "TileFitTest.java", "UiFontTest.java", "ReliabilityAndBackupTest.java",
    "TvTunerInputsTest.java", "V128FeaturesTest.java", "DockOpacityTest.java",
]

ANIM_FILES = [
    "app_open_enter.xml", "app_open_exit.xml", "tile_enter.xml", "dropdown_exit.xml",
    "modal_enter.xml", "modal_exit.xml", "settings_enter.xml", "settings_exit.xml",
]

COLOR_FILES = [
    "pill_text.xml", "pill_icon_online.xml", "pill_icon_offline.xml",
    "pill_icon_no_internet.xml",
]

DRAWABLE_FILES = [
    "glass_panel.xml", "input_row_bg.xml", "pill_bg.xml", "pill_text_mid.xml",
    "settings_choice_bg.xml", "ic_launcher_bg.xml", "ic_media_play.xml",
    "ic_media_pause.xml", "ic_media_prev.xml", "ic_media_next.xml",
    "ic_media_open.xml", "ic_recents.xml", "ic_discover.xml", "ic_ha_home.xml",
    "ic_ha_camera.xml", "ic_weather_sun.xml", "ic_weather_moon.xml",
    "ic_weather_partly.xml", "ic_weather_cloud.xml", "ic_weather_rain.xml",
    "ic_weather_snow.xml", "ic_weather_storm.xml", "ic_weather_fog.xml",
    "ic_ambient_sun_up.xml", "ic_ambient_sun_down.xml", "ic_ambient_headphones.xml",
    "ic_cc_bedtime.xml", "ic_cc_night_audio.xml", "ic_cc_aerial.xml",
    "ic_cc_sleep_timer.xml", "ic_cc_brightness.xml", "ic_cc_power.xml",
    "ic_cc_screensaver.xml", "ic_cc_location.xml", "ic_download.xml",
]

LAYOUT_FILES = [
    "activity_main.xml", "activity_launcher_settings.xml",
    "activity_quick_settings.xml", "dialog_card_prompt.xml", "item_app.xml",
    "popup_cards.xml", "popup_inputs.xml", "dream_clock.xml",
]

FONT_FILES = [
    "manrope.ttf", "manrope_extralight.xml", "manrope_light.xml",
    "manrope_regular.xml", "manrope_medium.xml",
    "inter.ttf", "inter_extralight.xml", "inter_light.xml",
    "inter_regular.xml", "inter_medium.xml",
]

STD_ADDONS = [
    "headphones", "bluetooth-connect", "quiet-hours", "brightness",
    "weather", "world-clock", "capacity-stats", "radio",
]
ALL_ADDONS = STD_ADDONS + ["sleep-timer"]


def is_windows() -> bool:
    return platform.system().lower() == "windows"


def normalize_arch(machine: str | None = None) -> str:
    m = (machine or platform.machine()).lower()
    if m in ("x86_64", "amd64", "x64"):
        return "x64"
    if m in ("aarch64", "arm64"):
        return "aarch64"
    return m


def platform_tools_url(system_name: str | None = None) -> str:
    sys_name = (system_name or platform.system()).lower()
    if sys_name == "windows":
        return "https://dl.google.com/android/repository/platform-tools-latest-windows.zip"
    if sys_name == "darwin":
        return "https://dl.google.com/android/repository/platform-tools-latest-darwin.zip"
    if sys_name == "linux":
        return "https://dl.google.com/android/repository/platform-tools-latest-linux.zip"
    raise RuntimeError(f"Unsupported OS for Google Platform-Tools download: {sys_name}")


def jdk17_download_info(
    system_name: str | None = None, machine: str | None = None
) -> tuple[str, str]:
    sys_name = (system_name or platform.system()).lower()
    arch = normalize_arch(machine)
    if sys_name == "windows" and arch in ("x64", "aarch64"):
        return (
            f"https://aka.ms/download-jdk/microsoft-jdk-17-windows-{arch}.zip",
            "zip",
        )
    if sys_name == "darwin" and arch in ("x64", "aarch64"):
        return (
            f"https://aka.ms/download-jdk/microsoft-jdk-17-macos-{arch}.tar.gz",
            "tar.gz",
        )
    if sys_name == "linux" and arch in ("x64", "aarch64"):
        return (
            f"https://aka.ms/download-jdk/microsoft-jdk-17-linux-{arch}.tar.gz",
            "tar.gz",
        )
    raise RuntimeError(
        f"No automatic portable JDK 17 archive for {sys_name}/{arch}. "
        "Install OpenJDK 17 manually and set JAVA_HOME."
    )


def format_adb_target(tv_host: str) -> str:
    host = tv_host.strip()
    return host if ":" in host else f"{host}:5555"


def run(
    cmd: list[str],
    *,
    cwd: Path | None = None,
    env: dict[str, str] | None = None,
    check: bool = True,
    capture: bool = False,
) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        cwd=str(cwd) if cwd else None,
        env=env,
        check=check,
        capture_output=capture,
        text=True,
        encoding="utf-8",
        errors="replace",
    )


def download_file(url: str, dest: Path) -> None:
    print(f"Downloading {url} ...")
    req = urllib.request.Request(url, headers={"User-Agent": "Matcher-Setup"})
    with urllib.request.urlopen(req, timeout=120) as resp, dest.open("wb") as out:
        shutil.copyfileobj(resp, out)


def _ensure_within(dest_resolved: Path, target: Path, member_name: str) -> None:
    try:
        target.relative_to(dest_resolved)
    except ValueError as exc:
        raise RuntimeError(f"Unsafe archive member path: {member_name}") from exc


def extract_zip_preserving_perms(zip_path: Path, dest_dir: Path) -> None:
    dest_resolved = dest_dir.resolve()
    with zipfile.ZipFile(zip_path, "r") as zf:
        for info in zf.infolist():
            target = (dest_dir / info.filename).resolve()
            _ensure_within(dest_resolved, target, info.filename)
            zf.extract(info, dest_dir)
            if not is_windows() and not info.is_dir():
                unix_mode = info.external_attr >> 16
                if unix_mode & 0o111:
                    os.chmod(target, unix_mode & 0o777)


def extract_tar_gz_safe(tar_path: Path, dest_dir: Path) -> None:
    dest_resolved = dest_dir.resolve()
    with tarfile.open(tar_path, "r:gz") as tf:
        if sys.version_info >= (3, 12):
            tf.extractall(dest_dir, filter="data")
            return
        for member in tf.getmembers():
            target = (dest_dir / member.name).resolve()
            _ensure_within(dest_resolved, target, member.name)
        tf.extractall(dest_dir)


def ensure_executable(path: Path) -> None:
    if is_windows() or not path.exists():
        return
    mode = path.stat().st_mode
    os.chmod(path, mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def ensure_adb(root: Path) -> str:
    exe = "adb.exe" if is_windows() else "adb"
    candidates = [
        root / "platform-tools" / exe,
        root / "toolchain" / "android-sdk" / "platform-tools" / exe,
    ]
    for cand in candidates:
        if cand.is_file():
            ensure_executable(cand)
            return str(cand)
    on_path = shutil.which("adb")
    if on_path:
        return on_path

    url = platform_tools_url()
    zip_path = root / "platform-tools-latest.zip"
    print("Downloading Google Android Platform-Tools...")
    download_file(url, zip_path)
    try:
        extract_zip_preserving_perms(zip_path, root)
    finally:
        zip_path.unlink(missing_ok=True)
    adb_path = root / "platform-tools" / exe
    if not adb_path.is_file():
        raise RuntimeError(f"Expected {adb_path} after extracting Platform-Tools.")
    ensure_executable(adb_path)
    return str(adb_path)


def is_valid_jdk17(home: Path) -> bool:
    exe = ".exe" if is_windows() else ""
    java_bin = home / "bin" / f"java{exe}"
    jlink_bin = home / "bin" / f"jlink{exe}"
    if not java_bin.is_file() or not jlink_bin.is_file():
        return False
    try:
        proc = run([str(java_bin), "-version"], check=False, capture=True)
    except OSError:
        return False
    combined = (proc.stdout or "") + "\n" + (proc.stderr or "")
    return 'version "17.' in combined


def find_existing_jdk17(jdk_root: Path) -> Path | None:
    candidates: list[Path] = []
    if jdk_root.is_dir():
        for child in sorted(jdk_root.glob("jdk-17*")):
            candidates.append(child / "Contents" / "Home")
            candidates.append(child)

    env_home = os.environ.get("JAVA_HOME")
    if env_home:
        candidates.append(Path(env_home))

    if platform.system().lower() == "darwin":
        proc = run(["/usr/libexec/java_home", "-v", "17"], check=False, capture=True)
        if proc.returncode == 0 and proc.stdout.strip():
            candidates.append(Path(proc.stdout.strip()))
        candidates.extend([
            Path("/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"),
            Path("/opt/homebrew/opt/openjdk@17"),
            Path("/usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"),
            Path("/usr/local/opt/openjdk@17"),
        ])
    elif platform.system().lower() == "linux":
        jvm_dir = Path("/usr/lib/jvm")
        if jvm_dir.is_dir():
            for entry in sorted(jvm_dir.iterdir()):
                if "17" in entry.name:
                    candidates.append(entry)

    java_on_path = shutil.which("java")
    if java_on_path:
        try:
            resolved = Path(java_on_path).resolve()
            if resolved.parent.name == "bin":
                candidates.append(resolved.parent.parent)
        except OSError:
            pass

    seen: set[str] = set()
    for cand in candidates:
        key = str(cand)
        if key in seen:
            continue
        seen.add(key)
        if is_valid_jdk17(cand):
            return cand
    return None


def ensure_jdk17(jdk_root: Path) -> Path:
    existing = find_existing_jdk17(jdk_root)
    if existing:
        print(f"Using JDK 17: {existing}")
        return existing

    url, kind = jdk17_download_info()
    jdk_root.mkdir(parents=True, exist_ok=True)
    archive = jdk_root.parent / f"jdk.{kind}"
    print("Downloading portable Microsoft OpenJDK 17...")
    download_file(url, archive)
    try:
        if kind == "zip":
            extract_zip_preserving_perms(archive, jdk_root)
        else:
            extract_tar_gz_safe(archive, jdk_root)
    finally:
        archive.unlink(missing_ok=True)

    found = find_existing_jdk17(jdk_root)
    if not found:
        raise RuntimeError(f"Downloaded JDK 17 under {jdk_root} could not be located.")
    print(f"Using portable JDK 17: {found}")
    return found


def ensure_upstream_and_venv(cyt: Path, upstream_ref: str) -> Path:
    if not (cyt / ".git").exists():
        print(f"Cloning Gathin23/cleanyourtv ({upstream_ref})...")
        if not shutil.which("git"):
            raise RuntimeError("git not found in PATH. Install Git and re-run.")
        run(["git", "init", str(cyt)])
        run(["git", "-C", str(cyt), "remote", "add", "origin", UPSTREAM_REPO_URL])
        run(["git", "-C", str(cyt), "fetch", "--depth", "1", "origin", upstream_ref])
        run(["git", "-C", str(cyt), "checkout", "-B", "main", "FETCH_HEAD"])

    venv_dir = cyt / "tools" / "venv"
    py = venv_dir / ("Scripts/python.exe" if is_windows() else "bin/python")
    pip = venv_dir / ("Scripts/pip.exe" if is_windows() else "bin/pip")
    if not py.is_file():
        print("Creating CleanYourTV Python virtual environment...")
        proc = run([sys.executable, "-m", "venv", str(venv_dir)], check=False)
        if proc.returncode != 0:
            raise RuntimeError(
                "Failed to create Python venv. On Debian/Ubuntu install it first:\n"
                "  sudo apt install python3-venv"
            )
        run([str(pip), "install", "-r", str(cyt / "tools" / "requirements.txt")])
    return py


def sync_adb_keys() -> None:
    home = Path.home()
    android_key = home / ".android" / "adbkey"
    if not android_key.is_file():
        return
    dest_dir = home / ".cleanyourtv"
    dest_dir.mkdir(parents=True, exist_ok=True)
    for name in ("adbkey", "adbkey.pub"):
        src = home / ".android" / name
        if src.is_file():
            dst = dest_dir / name
            shutil.copy2(src, dst)
            if not is_windows() and name == "adbkey":
                os.chmod(dst, 0o600)


def copy_file(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)


def apply_launcher_patches(root: Path, cyt: Path, sdk_dir: Path) -> None:
    print("Applying Matcher launcher patches...")
    patches = root / "patches"
    res = cyt / "launcher" / "app" / "src" / "main" / "res"
    java_dir = cyt / "launcher" / "app" / "src" / "main" / "java" / "com" / "gathin" / "tvhome"
    test_dir = cyt / "launcher" / "app" / "src" / "test" / "java" / "com" / "gathin" / "tvhome"

    copy_file(patches / "launcher-app-build.gradle", cyt / "launcher" / "app" / "build.gradle")
    copy_file(patches / "launcher-config.xml", res / "values" / "config.xml")
    copy_file(patches / "AndroidManifest.xml", cyt / "launcher" / "app" / "src" / "main" / "AndroidManifest.xml")

    for name in ("network_security_config.xml", "home_key_service.xml", "locales_config.xml", "dream_matcher.xml"):
        copy_file(patches / name, res / "xml" / name)
    for name in COLOR_FILES:
        copy_file(patches / name, res / "color" / name)
    copy_file(patches / "pill_text.xml", res / "drawable" / "pill_text.xml")
    copy_file(patches / "ids.xml", res / "values" / "ids.xml")
    copy_file(patches / "styles.xml", res / "values" / "styles.xml")

    for name in JAVA_FILES:
        copy_file(patches / name, java_dir / name)
    for name in TEST_FILES:
        copy_file(patches / name, test_dir / name)
    for name in ANIM_FILES:
        copy_file(patches / name, res / "anim" / name)
    for name in DRAWABLE_FILES:
        copy_file(patches / name, res / "drawable" / name)

    # Matcher Liquid Glass adaptive icon & 16:9 Android TV banner
    copy_file(patches / "ic_launcher.jpg", res / "mipmap-xhdpi" / "ic_launcher.jpg")
    copy_file(patches / "ic_launcher_fg.jpg", res / "drawable-nodpi" / "ic_launcher_fg.jpg")
    copy_file(patches / "banner.jpg", res / "drawable-nodpi" / "banner.jpg")
    copy_file(patches / "ic_matcher_squircle.png", res / "drawable-nodpi" / "ic_matcher_squircle.png")
    copy_file(patches / "adaptive_ic_launcher.xml", res / "mipmap-anydpi-v26" / "ic_launcher.xml")

    for name in LAYOUT_FILES:
        copy_file(patches / name, res / "layout" / name)
    for name in FONT_FILES:
        copy_file(patches / name, res / "font" / name)

    copy_file(patches / "activity_main-iw.xml", res / "layout-iw" / "activity_main.xml")
    copy_file(patches / "dream_clock.xml", res / "layout-iw" / "dream_clock.xml")

    locales_root = patches / "locales"
    if locales_root.is_dir():
        for locale_dir in sorted(p for p in locales_root.iterdir() if p.is_dir()):
            target_dir = res / locale_dir.name
            for xml_file in sorted(locale_dir.glob("*.xml")):
                copy_file(xml_file, target_dir / xml_file.name)

    sdk_posix = sdk_dir.resolve().as_posix()
    (cyt / "launcher" / "local.properties").write_text(
        f"sdk.dir={sdk_posix}\n", encoding="ascii"
    )
    ensure_executable(cyt / "launcher" / "gradlew")


def run_upstream_script(
    script_unix: Path,
    script_win: Path,
    *,
    tv_host: str,
    extra_args_unix: list[str] | None = None,
    extra_args_win: list[str] | None = None,
    extra_env: dict[str, str] | None = None,
) -> None:
    env = os.environ.copy()
    env["TV_HOST"] = tv_host
    if extra_env:
        env.update(extra_env)

    if is_windows():
        cmd = [
            "powershell",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(script_win),
            "-TvHost",
            tv_host,
        ] + (extra_args_win or [])
    else:
        ensure_executable(script_unix)
        cmd = ["bash", str(script_unix)] + (extra_args_unix or [])

    proc = run(cmd, env=env, check=False)
    if proc.returncode != 0:
        raise RuntimeError(f"Upstream script failed ({proc.returncode}): {' '.join(cmd)}")


def build_and_install_addons(
    root: Path, cyt: Path, sdk_dir: Path, adb: str, tv_host: str, dev: str, build_env: dict[str, str]
) -> None:
    addons_root = cyt / "addons"
    addon_patches = root / "patches" / "addons"
    if addon_patches.is_dir():
        for src in addon_patches.rglob("*"):
            if src.is_file():
                rel = src.relative_to(addon_patches)
                copy_file(src, addons_root / rel)

    sdk_posix = sdk_dir.resolve().as_posix()
    for name in ALL_ADDONS:
        (addons_root / name / "local.properties").write_text(
            f"sdk.dir={sdk_posix}\n", encoding="ascii"
        )
        ensure_executable(addons_root / name / "gradlew")

    gradle_bin = "gradlew.bat" if is_windows() else "./gradlew"
    for name in STD_ADDONS:
        print(f"Building add-on: {name}...")
        addon_dir = addons_root / name
        proc = run(
            [str(addon_dir / gradle_bin) if is_windows() else gradle_bin,
             "assembleRelease", "--no-daemon", "-q", "--console=plain"],
            cwd=addon_dir,
            env=build_env,
            check=False,
        )
        if proc.returncode != 0:
            raise RuntimeError(f"Build failed for add-on: {name}")

    run([adb, "connect", dev], check=False)
    for name in STD_ADDONS:
        apk = addons_root / name / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
        print(f"Installing add-on: {name}...")
        run([adb, "-s", dev, "push", str(apk), "/data/local/tmp/addon.apk"])
        inst = run(
            [
                adb, "-s", dev, "shell",
                "pm install -r /data/local/tmp/addon.apk; rc=$?; rm -f /data/local/tmp/addon.apk; exit $rc",
            ],
            check=False,
            capture=True,
        )
        out = ((inst.stdout or "") + "\n" + (inst.stderr or "")).strip()
        if inst.returncode != 0 or "Success" not in out:
            raise RuntimeError(f"Install failed for add-on {name}: {out}")

    grants = [
        "pm grant io.github.maxhayim.headphones android.permission.BLUETOOTH_CONNECT",
        "cmd appops set io.github.maxhayim.headphones APP_AUTO_START allow 2>/dev/null; true",
        "pm grant com.gathin.btconnect android.permission.BLUETOOTH_CONNECT",
        "cmd appops set io.github.maxhayim.quiethours APP_AUTO_START allow 2>/dev/null; true",
        "appops set io.github.maxhayim.brightness SYSTEM_ALERT_WINDOW allow",
        "cmd appops set io.github.maxhayim.brightness APP_AUTO_START allow 2>/dev/null; true",
        "cmd appops set com.ryslavy.matcher.radio APP_AUTO_START allow 2>/dev/null; true",
    ]
    for g in grants:
        run([adb, "-s", dev, "shell", g], check=False)

    # Free port 5555 before CleanYourTV's tv.py connects for sleep-timer
    run([adb, "kill-server"], check=False, capture=True)

    run_upstream_script(
        addons_root / "sleep-timer" / "build-and-install.sh",
        addons_root / "sleep-timer" / "build-and-install.ps1",
        tv_host=tv_host,
        extra_env=build_env,
    )


def build_parser() -> argparse.ArgumentParser:
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Cross-platform build & deployment script for Matcher (Linux / macOS / Windows).",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=(
            "Examples:\n"
            "  python3 apply-setup.py 192.168.1.50 --skip-debloat\n"
            "  python3 apply-setup.py 192.168.1.50\n"
            "  python3 apply-setup.py 192.168.1.50:36977 --skip-debloat --skip-addons\n"
        ),
    )
    parser.add_argument(
        "tv_host_pos",
        nargs="?",
        metavar="TV_HOST",
        help="TV IP address or IP:PORT (e.g. 192.168.1.50 or 192.168.1.50:36977)",
    )
    parser.add_argument(
        "--tv-host",
        dest="tv_host_opt",
        help="TV IP address or IP:PORT (alternative to positional TV_HOST)",
    )
    parser.add_argument(
        "--debloat-file",
        default=str(root / "my-debloat.txt"),
        help="Path to debloat package list (default: ./my-debloat.txt)",
    )
    parser.add_argument(
        "--upstream-ref",
        default=DEFAULT_UPSTREAM_REF,
        help=f"Upstream Gathin23/cleanyourtv commit or branch (default: {DEFAULT_UPSTREAM_REF[:10]})",
    )
    parser.add_argument(
        "--skip-debloat",
        action="store_true",
        help="Skip package debloat (recommended on non-Xiaomi devices or already-debloated boxes)",
    )
    parser.add_argument(
        "--skip-addons",
        action="store_true",
        help="Skip building and installing the 9 optional Liquid Glass add-ons",
    )
    parser.add_argument(
        "--skip-theme",
        action="store_true",
        help="Skip pushing my-theme/config.json and wallpapers",
    )
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    tv_host = args.tv_host_opt or args.tv_host_pos
    if not tv_host:
        parser.error("TV_HOST is required (e.g. python3 apply-setup.py 192.168.1.50 --skip-debloat)")

    root = Path(__file__).resolve().parent
    cyt = root / "cleanyourtv"
    dev = format_adb_target(tv_host)

    # 1. ADB
    adb = ensure_adb(root)
    print(f"Using ADB: {adb}")

    # 2. Upstream repo + CleanYourTV venv
    ensure_upstream_and_venv(cyt, args.upstream_ref)

    # 3. Verify ADB authorization & Android 14 setupwraith Wi-Fi ownership guard
    run([adb, "connect", dev], check=False)
    state_proc = run([adb, "-s", dev, "get-state"], check=False, capture=True)
    state = (state_proc.stdout or "").strip()
    if state != "device":
        raise RuntimeError(
            f"ADB is not authorized ({state or state_proc.stderr.strip()}). "
            "Accept the debugging prompt on your TV and re-run."
        )

    sync_adb_keys()

    if not args.skip_debloat:
        wifi_proc = run([adb, "-s", dev, "shell", "dumpsys wifi"], check=False, capture=True)
        if wifi_proc.returncode != 0 or not (wifi_proc.stdout or "").strip():
            raise RuntimeError(
                "STOP: Could not verify Wi-Fi profile ownership (dumpsys wifi failed). "
                "Refusing to run debloat for safety."
            )
        for line in (wifi_proc.stdout or "").splitlines():
            if ("cname=" in line or "creatorName" in line) and "setupwraith" in line:
                raise RuntimeError(
                    "STOP: Your Wi-Fi profile is owned by com.google.android.tungsten.setupwraith! "
                    "Forget and reconnect your Wi-Fi network in TV Settings -> Network & Internet first, "
                    "otherwise disabling setupwraith on Android 14 will delete your Wi-Fi connection."
                )

    # 4. JDK 17 & Android SDK 34 licenses
    tc = root / "toolchain"
    jdk_root = tc / "jdk"
    env_sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    sdk_dir = Path(env_sdk) if env_sdk else (tc / "android-sdk")
    try:
        (sdk_dir / "licenses").mkdir(parents=True, exist_ok=True)
        lic_file = sdk_dir / "licenses" / "android-sdk-license"
        if not lic_file.is_file() or "24333f8a63b6825ea9c5514f83c2829b004d1fee" not in lic_file.read_text(encoding="ascii", errors="ignore"):
            lic_file.write_text(ANDROID_SDK_LICENSE, encoding="ascii")
    except OSError:
        # System ANDROID_HOME may be read-only (e.g. /opt/android-sdk); fall back to local writable SDK dir
        sdk_dir = tc / "android-sdk"
        (sdk_dir / "licenses").mkdir(parents=True, exist_ok=True)
        (sdk_dir / "licenses" / "android-sdk-license").write_text(ANDROID_SDK_LICENSE, encoding="ascii")

    java_home = ensure_jdk17(jdk_root)
    build_env = os.environ.copy()
    build_env["JAVA_HOME"] = str(java_home)
    build_env["ANDROID_HOME"] = str(sdk_dir.resolve())
    build_env["ANDROID_SDK_ROOT"] = str(sdk_dir.resolve())
    build_env["PATH"] = f"{java_home / 'bin'}{os.pathsep}{build_env.get('PATH', '')}"

    # 5. Optional Debloat
    if not args.skip_debloat:
        debloat_path = Path(args.debloat_file).resolve()
        if not debloat_path.is_file():
            raise RuntimeError(f"Debloat list not found: {debloat_path}")
        run([adb, "kill-server"], check=False, capture=True)
        run_upstream_script(
            cyt / "tools" / "disable.sh",
            cyt / "tools" / "disable.ps1",
            tv_host=tv_host,
            extra_args_unix=[str(debloat_path)],
            extra_args_win=[str(debloat_path)],
            extra_env=build_env,
        )

    # 6. Patch, build & install Matcher launcher
    apply_launcher_patches(root, cyt, sdk_dir)
    gradle_bin = "gradlew.bat" if is_windows() else "./gradlew"
    launcher_dir = cyt / "launcher"
    print("Building Matcher launcher...")
    build_proc = run(
        [str(launcher_dir / gradle_bin) if is_windows() else gradle_bin,
         "assembleRelease", "--no-daemon", "-q", "--console=plain"],
        cwd=launcher_dir,
        env=build_env,
        check=False,
    )
    if build_proc.returncode != 0:
        raise RuntimeError("Matcher launcher compilation failed.")
    # Dismiss any active ClockDream & reset userActivity timeout right before install so
    # force-stopping the launcher cannot trigger immediate sleep + HDMI-CEC Standby on idle TVs.
    run([adb, "connect", dev], check=False, capture=True)
    run([adb, "-s", dev, "shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False, capture=True)
    time.sleep(0.5)
    run([adb, "kill-server"], check=False, capture=True)
    launcher_env = dict(build_env)
    launcher_env["HOME_KEY_SERVICE"] = "1"
    launcher_env["RESTORE_KEY_SERVICES"] = "1"
    launcher_env["SKIP_BUILD"] = "1"
    run_upstream_script(
        cyt / "launcher" / "build-and-install.sh",
        cyt / "launcher" / "build-and-install.ps1",
        tv_host=tv_host,
        extra_args_win=["-HomeKeyService", "-RestoreKeyServices"],
        extra_env=launcher_env,
    )

    # Always grant launcher runtime permissions regardless of --skip-addons
    run([adb, "connect", dev], check=False, capture=True)
    for g in (
        "cmd notification allow_listener com.gathin.tvhome/.GuardRevival 2>/dev/null; true",
        "cmd appops set com.gathin.tvhome GET_USAGE_STATS allow 2>/dev/null; true",
        "cmd appops set com.gathin.tvhome APP_AUTO_START allow 2>/dev/null; true",
        "pm grant com.gathin.tvhome android.permission.READ_TV_LISTINGS 2>/dev/null; true",
    ):
        run([adb, "-s", dev, "shell", g], check=False, capture=True)

    # 7. Optional 9 Liquid Glass add-ons
    if not args.skip_addons:
        build_and_install_addons(root, cyt, sdk_dir, adb, tv_host, dev, build_env)

    # 8. Optional Theme push
    if not args.skip_theme:
        run([adb, "kill-server"], check=False, capture=True)
        my_theme = str((root / "my-theme").resolve())
        run_upstream_script(
            cyt / "tools" / "theme.sh",
            cyt / "tools" / "theme.ps1",
            tv_host=tv_host,
            extra_args_unix=[my_theme],
            extra_args_win=[my_theme],
            extra_env=build_env,
        )

    run([adb, "connect", dev], check=False, capture=True)
    run([adb, "-s", dev, "shell", "sync"], check=False, capture=True)
    print("Done! Wait 15 seconds before rebooting your TV box so Android flushes package & settings state to disk.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
