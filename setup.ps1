# LAM Receptionist USB installer. Works in Windows PowerShell 5.1 and PowerShell 7.
# Install command: irm https://raw.githubusercontent.com/brutus1214/LAMCellPhoneReceptionist/main/setup.ps1 | iex
[CmdletBinding()]
param([string]$Serial, [string]$ApkPath)
$ErrorActionPreference = 'Stop'
$repo = 'brutus1214/LAMCellPhoneReceptionist'
$package = 'com.lamart.receptionist'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$headers = @{ 'User-Agent' = 'LAM-Receptionist-USB-Installer'; 'Accept' = 'application/vnd.github+json' }
$work = Join-Path $env:LOCALAPPDATA 'LAMReceptionist'
New-Item -ItemType Directory -Force -Path $work | Out-Null
try {
    if ($env:OS -ne 'Windows_NT') { throw 'This installer is for Windows. Use adb install -r on macOS/Linux.' }
    Write-Host 'LAM Receptionist - USB install' -ForegroundColor Cyan
    $adb = Join-Path $work 'platform-tools\adb.exe'
    if (-not (Test-Path -LiteralPath $adb)) {
        Write-Host 'Downloading Android USB tools from Google...'
        $toolsZip = Join-Path $work 'platform-tools.zip'
        Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $toolsZip
        Expand-Archive -LiteralPath $toolsZip -DestinationPath $work -Force
        Remove-Item -LiteralPath $toolsZip
    }
    & $adb start-server | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'Could not start Android USB tools.' }
    $deviceOutput = @(& $adb devices)
    if ($LASTEXITCODE -ne 0) { throw 'Could not list Android phones.' }
    $ready = @($deviceOutput | Where-Object { $_ -match '^\S+\s+device$' } | ForEach-Object { ($_ -split '\s+')[0] })
    if ($Serial) {
        if ($ready -notcontains $Serial) { throw "Phone $Serial is not connected and authorized." }
    } elseif ($ready.Count -eq 1) { $Serial = $ready[0] }
    elseif ($ready.Count -gt 1) { throw 'More than one phone is connected. Disconnect the others and run again.' }
    else {
        & $adb devices | Out-Host
        throw 'Connect one phone with a data USB cable. Enable Developer options > USB debugging, unlock the phone, and tap Allow USB debugging. If it is still missing, install your phone manufacturer USB driver.'
    }
    $target = @('-s', $Serial)
    if ($ApkPath) {
        $apk = (Resolve-Path -LiteralPath $ApkPath).Path
        Write-Host 'Installing the local APK you selected.'
    } else {
        Write-Host 'Finding the latest GitHub release...'
        $release = Invoke-RestMethod -Headers $headers "https://api.github.com/repos/$repo/releases/latest"
        $asset = @($release.assets | Where-Object { $_.name -eq 'LAMReceptionist.apk' })
        $checksum = @($release.assets | Where-Object { $_.name -eq 'SHA256SUMS.txt' })
        if ($asset.Count -ne 1 -or $checksum.Count -ne 1) { throw 'The latest release must contain LAMReceptionist.apk and SHA256SUMS.txt.' }
        $apk = Join-Path $work 'LAMReceptionist.apk'
        $sumFile = Join-Path $work 'SHA256SUMS.txt'
        Invoke-WebRequest -UseBasicParsing -Headers $headers $asset[0].browser_download_url -OutFile $apk
        Invoke-WebRequest -UseBasicParsing -Headers $headers $checksum[0].browser_download_url -OutFile $sumFile
        $line = @(Get-Content -LiteralPath $sumFile | Where-Object { $_ -match '^([a-fA-F0-9]{64})\s+\*?LAMReceptionist\.apk$' })
        if ($line.Count -ne 1) { throw 'Release checksum file is invalid.' }
        $expected = ($line[0] -split '\s+')[0]
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash
        if ($actual -ne $expected) { throw 'APK checksum mismatch. Installation stopped.' }
        Write-Host "Verified release $($release.tag_name)."
    }
    $sdk = ((& $adb @target shell getprop ro.build.version.sdk) -join '').Trim()
    if ($LASTEXITCODE -ne 0 -or [int]$sdk -lt 26) { throw 'Android 8.0 or newer is required.' }
    & $adb @target install -r $apk | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'Installation failed. Check the phone for a confirmation prompt. An existing install with a different signing key cannot be updated; do not uninstall it without saving your customer records.' }
    & $adb @target shell am start -n "$package/.MainActivity" | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'App installed, but could not open automatically. Open LAM Receptionist on the phone.' }
    Write-Host 'Installed! Choose Main Phone or Employee Phone, enter both numbers and the same pairing code, grant SMS permissions, then enable.' -ForegroundColor Green
    Write-Host 'Repeat this command with the second phone. No customer app is needed.'
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    throw
}
