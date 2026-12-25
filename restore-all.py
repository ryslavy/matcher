#!/usr/bin/env python3
"""Safely restore the stock Google TV Launcher and re-enable any debloated packages in safe order
(re-enables launcherx BEFORE setupwraith, then syncs disk).

Works natively on Linux, macOS, and Windows (pure Python 3 stdlib).

Examples:
  python3 restore-all.py 192.168.1.50
  python3 restore-all.py 192.168.1.50 --keep-launcher-installed
  python3 restore-all.py --tv-host 192.168.1.50 --stock com.google.android.tvlauncher
"""

from __future__ import annotations

import argparse
import os
import platform
import stat
import subprocess
import sys
from pathlib import Path

DEFAULT_STOCK_LAUNCHER = "com.google.android.apps.tv.launcherx"


def is_windows() -> bool:
    return platform.system().lower() == "windows"


def find_cyt_python(cyt_tools: Path) -> Path:
    candidates = (
        [cyt_tools / "venv" / "Scripts" / "python.exe", cyt_tools / "venv" / "bin" / "python"]
        if is_windows()
        else [cyt_tools / "venv" / "bin" / "python", cyt_tools / "venv" / "Scripts" / "python.exe"]
    )
    for cand in candidates:
        if cand.is_file():
            return cand
    raise RuntimeError(
        "CleanYourTV Python venv not found in cleanyourtv/tools/venv/. "
        "Run `python3 apply-setup.py` first or create it with:\n"
        "  python3 -m venv cleanyourtv/tools/venv && "
        "cleanyourtv/tools/venv/bin/pip install -r cleanyourtv/tools/requirements.txt"
    )


def build_parser() -> argparse.ArgumentParser:
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Safely restore stock Google TV launcher and re-enable debloated packages.",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=(
            "Examples:\n"
            "  python3 restore-all.py 192.168.1.50\n"
            "  python3 restore-all.py 192.168.1.50 --keep-launcher-installed\n"
        ),
    )
    parser.add_argument(
        "tv_host_pos",
        nargs="?",
        metavar="TV_HOST",
        help="TV IP address or IP:PORT (e.g. 192.168.1.50)",
    )
    parser.add_argument(
        "--tv-host",
        dest="tv_host_opt",
        help="TV IP address or IP:PORT (alternative to positional TV_HOST)",
    )
    parser.add_argument(
        "--debloat-file",
        default=str(root / "my-debloat.txt"),
        help="Path to the debloat package list used during setup (default: ./my-debloat.txt)",
    )
    parser.add_argument(
        "--stock",
        default=DEFAULT_STOCK_LAUNCHER,
        help=f"Stock launcher package name (default: {DEFAULT_STOCK_LAUNCHER})",
    )
    parser.add_argument(
        "--keep-launcher-installed",
        action="store_true",
        help="Restore stock Home without uninstalling com.gathin.tvhome",
    )
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    tv_host = args.tv_host_opt or args.tv_host_pos
    if not tv_host:
        parser.error("TV_HOST is required (e.g. python3 restore-all.py 192.168.1.50)")

    root = Path(__file__).resolve().parent
    cyt_tools = root / "cleanyourtv" / "tools"
    debloat_file = str(Path(args.debloat_file).resolve())
    py = find_cyt_python(cyt_tools)
    tv_py = cyt_tools / "tv.py"

    env = os.environ.copy()
    env["TV_HOST"] = tv_host

    print(f"Re-enabling stock launcher ({args.stock}) BEFORE setupwraith on {tv_host}...")
    pre = subprocess.run([str(py), "-I", str(tv_py), f"pm enable --user 0 {args.stock}"], env=env, check=False)
    if pre.returncode != 0:
        raise RuntimeError(f"Failed to re-enable stock launcher {args.stock} ({pre.returncode}) - aborting before setupwraith.")

    print(f"Restoring stock launcher ({args.stock}) and re-enabling packages on {tv_host}...")
    if is_windows():
        restore_script = cyt_tools / "restore.ps1"
        cmd = [
            "powershell",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(restore_script),
            "-TvHost",
            tv_host,
            debloat_file,
            "-Stock",
            args.stock,
        ]
    else:
        restore_script = cyt_tools / "restore.sh"
        os.chmod(restore_script, restore_script.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
        cmd = ["bash", str(restore_script), debloat_file, args.stock]

    proc = subprocess.run(cmd, env=env, check=False)
    if proc.returncode != 0:
        raise RuntimeError(f"Restore via {restore_script.name} failed ({proc.returncode}).")

    if not args.keep_launcher_installed:
        print("Uninstalling Matcher / CleanYourTV Launcher (com.gathin.tvhome)...")
        subprocess.run([str(py), "-I", str(tv_py), "pm uninstall com.gathin.tvhome"], env=env, check=False)

    subprocess.run([str(py), "-I", str(tv_py), "sync"], env=env, check=False)
    print("Done. Wait 15 seconds before rebooting your TV box or disabling ADB debugging.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
