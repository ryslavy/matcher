# Matcher Fast Binary Updater (Windows) - No JDK, No Android SDK, No Gradle required!
# Downloads manifest.json & only changed signed APKs from GitHub Releases, verifies SHA-256,
# installs in-place via `adb install -r`, preserves theme/debloat/folders/keys, and re-binds Accessibility services.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\update.ps1 -TvHost 192.168.1.50
#   powershell -ExecutionPolicy Bypass -File .\update.ps1 -TvHost 192.168.1.50:37891 -LauncherOnly
#   powershell -ExecutionPolicy Bypass -File .\update.ps1 -TvHost 192.168.1.50 -Force
param(
    [Parameter(Mandatory = $true)][string]$TvHost,
    [string]$Repo = 'ryslavy/matcher',
    [switch]$LauncherOnly,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch {}

function Invoke-AdbRaw {
    param([string]$AdbPath, [string[]]$AdbArgs)
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = & $AdbPath @AdbArgs 2>&1
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    return @{ Output = (($out | ForEach-Object { "$_" }) -join "`n"); ExitCode = $code }
}

function Find-Adb {
    $candidates = @(
        (Join-Path $root 'toolchain\android-sdk\platform-tools\adb.exe'),
        (Join-Path $root 'platform-tools\adb.exe')
    )
    foreach ($c in $candidates) { if (Test-Path $c) { return $c } }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "adb not found. Install Android Platform-Tools or place adb.exe in .\platform-tools\."
}

function Get-InstalledVersionCode([string]$adbPath, [string]$target, [string]$pkg) {
    $r = Invoke-AdbRaw $adbPath @('-s', $target, 'shell', "dumpsys package $pkg 2>/dev/null | grep -m1 'versionCode='")
    if ($r.Output -match 'versionCode=(\d+)') { return [int64]$Matches[1] }
    return -1
}

function Verify-Sha256([string]$filePath, [string]$expected) {
    if (-not $expected) { return }
    $actual = (Get-FileHash -Path $filePath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $expected.ToLowerInvariant()) {
        Remove-Item -Force -ErrorAction SilentlyContinue $filePath
        throw "SHA-256 mismatch for $(Split-Path -Leaf $filePath)! Expected $expected, got $actual."
    }
}

$target = if ($TvHost -match ':') { $TvHost } else { "${TvHost}:5555" }
$adb = Find-Adb
Write-Host "Using ADB: $adb"
$null = Invoke-AdbRaw $adb @('connect', $target)
$stateRes = Invoke-AdbRaw $adb @('-s', $target, 'get-state')
$state = $stateRes.Output.Trim()
if ($state -notmatch 'device') {
    throw "Cannot connect to $target via ADB (state: $state). Check IP/port and Wireless Debugging."
}

Write-Host "Fetching latest release info from github.com/$Repo ..."
$headers = @{ 'Accept' = 'application/vnd.github+json'; 'User-Agent' = 'Matcher-Updater' }
$rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers $headers
$manifestAsset = $rel.assets | Where-Object { $_.name -eq 'manifest.json' } | Select-Object -First 1
if (-not $manifestAsset) {
    throw "Latest release $($rel.tag_name) has no manifest.json asset yet."
}
$manifest = Invoke-RestMethod -Uri $manifestAsset.browser_download_url -Headers @{ 'User-Agent' = 'Matcher-Updater' }
Write-Host "Latest release: $($manifest.tag) (Launcher versionCode $($manifest.launcher.versionCode))"

# Save exact existing Accessibility services BEFORE installing anything
$prevA11y = (Invoke-AdbRaw $adb @('-s', $target, 'shell', 'settings get secure enabled_accessibility_services')).Output.Trim()

$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("matcher-update-" + [guid]::NewGuid().ToString('N').Substring(0, 8))
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
$updatedCount = 0

try {
    # 1. Launcher
    $lPkg = $manifest.launcher.packageName
    $curCode = Get-InstalledVersionCode $adb $target $lPkg
    $remCode = [int64]$manifest.launcher.versionCode
    if ($Force -or $curCode -lt $remCode) {
        Write-Host "Updating Launcher ($curCode -> $remCode): $($manifest.launcher.apk) ..."
        $apkPath = Join-Path $tmpDir $manifest.launcher.apk
        Invoke-WebRequest -Uri $manifest.launcher.url -OutFile $apkPath -UseBasicParsing
        Verify-Sha256 $apkPath $manifest.launcher.sha256
        # Dismiss any active ClockDream & reset userActivity timeout so force-stopping
        # the launcher during `adb install -r` cannot trigger immediate sleep + HDMI-CEC Standby.
        $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', 'input keyevent KEYCODE_WAKEUP')
        Start-Sleep -Milliseconds 500
        $res = Invoke-AdbRaw $adb @('-s', $target, 'install', '-r', $apkPath)
        Write-Host $res.Output
        if ($res.ExitCode -ne 0 -or $res.Output -notmatch 'Success') {
            throw "Launcher install failed. If INSTALL_FAILED_UPDATE_INCOMPATIBLE, the installed build uses a different signing key."
        }
        $updatedCount++
    } else {
        Write-Host "Launcher is already up to date (versionCode $curCode)."
    }

    # 2. Only installed Add-ons
    if (-not $LauncherOnly -and $manifest.addons) {
        foreach ($addon in $manifest.addons) {
            $aCur = Get-InstalledVersionCode $adb $target $addon.packageName
            if ($aCur -lt 0) { continue } # Not installed on this TV - skip!
            $aRem = [int64]$addon.versionCode
            if ($Force -or $aCur -lt $aRem) {
                Write-Host "Updating add-on $($addon.name) ($aCur -> $aRem): $($addon.apk) ..."
                $apkPath = Join-Path $tmpDir $addon.apk
                Invoke-WebRequest -Uri $addon.url -OutFile $apkPath -UseBasicParsing
                Verify-Sha256 $apkPath $addon.sha256
                $res = Invoke-AdbRaw $adb @('-s', $target, 'install', '-r', $apkPath)
                Write-Host $res.Output
                if ($res.ExitCode -ne 0 -or $res.Output -notmatch 'Success') {
                    Write-Warning "Skipping add-on $($addon.name) due to install error (different signing key?)."
                } else {
                    $updatedCount++
                }
            }
        }
    }

    if ($updatedCount -gt 0) {
        # Re-assert launcher runtime permissions safely (no debloat or theme touched)
        $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', 'pm grant com.gathin.tvhome android.permission.WRITE_SECURE_SETTINGS 2>/dev/null; pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION 2>/dev/null; cmd notification allow_listener com.gathin.tvhome/.GuardRevival 2>/dev/null; pm grant com.gathin.tvhome android.permission.READ_TV_LISTINGS 2>/dev/null; pm grant com.gathin.tvhome com.android.providers.tv.permission.READ_EPG_DATA 2>/dev/null; pm grant com.gathin.tvhome com.android.providers.tv.permission.WRITE_EPG_DATA 2>/dev/null; cmd appops set com.gathin.tvhome GET_USAGE_STATS allow 2>/dev/null; cmd appops set com.gathin.tvhome APP_AUTO_START allow 2>/dev/null; true')
        if ($prevA11y -and $prevA11y -ne 'null') {
            Write-Host "Re-binding Accessibility services: $prevA11y"
            $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', "settings put secure enabled_accessibility_services ''")
            Start-Sleep -Seconds 1
            $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', "settings put secure enabled_accessibility_services '$prevA11y'; settings put secure accessibility_enabled 1; sync")
        } else {
            $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', 'sync')
        }
        Start-Sleep -Seconds 2
        $null = Invoke-AdbRaw $adb @('-s', $target, 'shell', 'am broadcast -a com.gathin.tvhome.ACTION_RELOAD -p com.gathin.tvhome --ez tiles true 2>/dev/null; am start -n com.gathin.tvhome/.MainActivity')
        Write-Host "`n=== Accessibility Check ==="
        $a11yCheck = Invoke-AdbRaw $adb @('-s', $target, 'shell', "dumpsys accessibility | grep -E 'Bound services|Service\[label=|Crashed services'")
        Write-Host $a11yCheck.Output
        Write-Host "`nDone! Updated $updatedCount package(s). Wait 15 seconds before rebooting your TV."
    } else {
        Write-Host "`nEverything installed on $target is already up to date!"
    }
} finally {
    Remove-Item -Recurse -Force -ErrorAction SilentlyContinue $tmpDir
}
