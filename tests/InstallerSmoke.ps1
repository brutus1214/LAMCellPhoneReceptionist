# Run on Linux with pwsh. Mocks all downloads and adb calls; no phone is used.
param([string]$Scenario = 'all')
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
if ($Scenario -eq 'all') {
    foreach ($case in @('success','none','multiple','unauthorized','checksum','install-failure')) {
        & (Join-Path $PSHOME 'pwsh') -NoLogo -NoProfile -File $PSCommandPath -Scenario $case
        if ($LASTEXITCODE -ne 0) { throw "Installer scenario failed: $case" }
    }
    Write-Host 'All 6 installer scenarios passed.'
    exit 0
}
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ('lam-installer-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path (Join-Path $testRoot 'LAMReceptionist/platform-tools') -Force > $null
$fakeAdb = Join-Path $testRoot 'LAMReceptionist/platform-tools/adb.exe'
Copy-Item (Join-Path $PSScriptRoot 'fake-adb.sh') $fakeAdb
& chmod +x $fakeAdb
$env:LOCALAPPDATA = $testRoot
$env:OS = 'Windows_NT'
$env:LAM_TEST_SCENARIO = $Scenario
function Invoke-RestMethod {
    param($Headers, $Uri)
    [pscustomobject]@{ tag_name='v0.1.0'; assets=@(
        [pscustomobject]@{ name='LAMReceptionist.apk'; browser_download_url='https://example.invalid/app' },
        [pscustomobject]@{ name='SHA256SUMS.txt'; browser_download_url='https://example.invalid/sums' }
    ) }
}
function Invoke-WebRequest {
    param([switch]$UseBasicParsing, $Headers, $Uri, $OutFile)
    if ($Uri -eq 'https://example.invalid/app') { [IO.File]::WriteAllText($OutFile,'test APK fixture') }
    elseif ($Uri -eq 'https://example.invalid/sums') {
        $hash=(Get-FileHash -Algorithm SHA256 (Join-Path (Split-Path $OutFile) 'LAMReceptionist.apk')).Hash
        if ($Scenario -eq 'checksum') { $hash='0' * 64 }
        [IO.File]::WriteAllText($OutFile,"$hash  LAMReceptionist.apk")
    } else { throw "Unexpected download: $Uri" }
}
$failed=$false
try { & (Join-Path $root 'setup.ps1') }
catch { $failed=$true }
finally { Remove-Item -LiteralPath $testRoot -Recurse -Force }
if (($Scenario -eq 'success') -eq $failed) { throw "Unexpected result for $Scenario (failed=$failed)" }
Write-Host "PASS: $Scenario"
