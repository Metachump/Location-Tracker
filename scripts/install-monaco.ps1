# PowerShell 7. Installs a reviewed public archive into a debug APK's private storage.
param(
    [ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Serial = 'emulator-5580',
    [string]$Archive,
    [ValidateSet('Monaco','Alexandria14','Alexandria15')][string]$Region = 'Monaco',
    [switch]$Benchmark
)
$ErrorActionPreference = 'Stop'
$nameByRegion = @{
    Monaco = 'monaco.pmtiles'
    Alexandria14 = 'alexandria-z14.pmtiles'
    Alexandria15 = 'alexandria-z15.pmtiles'
}
$hashByRegion = @{
    Monaco = '61d9fb6f16e561d865cce0ec2bad6aa208f06ab5098b9401fce25508586acf0a'
    Alexandria14 = 'e63c1ce19be6fa243e07f26e19e144723a3563419928722d02497df8bafd83f6'
    Alexandria15 = '9542ff55307f13eb5db73e2518008981e6692e33f921f1ff5c8848da4245eb83'
}
$archiveName = $nameByRegion[$Region]
$expected = $hashByRegion[$Region]
if (!$Archive) {
    $relative = if ($Region -eq 'Monaco') { '../.gradle/monaco54/urban.pmtiles' }
        else { "../.gradle/alexandria/$archiveName" }
    $Archive = Join-Path $PSScriptRoot $relative
}
if ((Get-FileHash -LiteralPath $Archive -Algorithm SHA256).Hash -ne $expected) {
    throw 'Expected the reviewed archive for the selected region.'
}
$adb = (Get-Command adb.exe -CommandType Application).Source
$package = 'family.tracker.lab'
if ($Benchmark) {
    if ($Region -eq 'Monaco') { throw 'The benchmark supports the Alexandria archives.' }
    $package = 'family.tracker.mapbenchmark'
} else {
    $name = & $adb -s $Serial emu avd name
    if ($LASTEXITCODE -or ($name | Select-Object -First 1).Trim() -ne 'Tracker35') {
        throw 'Select a Tracker35 virtual device.'
    }
}
$location = & $adb -s $Serial shell cmd location is-location-enabled
if ($LASTEXITCODE -or "$location".Trim() -ne 'false') { throw 'Disable device location first.' }
# Stream directly into app-private storage. Never stage the file in shared Downloads.
& $adb -s $Serial shell run-as $package mkdir -p files
if ($LASTEXITCODE) { throw 'Could not prepare app-private storage.' }
$start = [Diagnostics.ProcessStartInfo]::new($adb)
$start.UseShellExecute = $false
$start.RedirectStandardInput = $true
foreach ($arg in @('-s',$Serial,'exec-in',"run-as $package sh -c 'cat > files/$archiveName.tmp'")) {
    $start.ArgumentList.Add($arg)
}
$process = [Diagnostics.Process]::Start($start)
$stream = [IO.File]::OpenRead((Resolve-Path -LiteralPath $Archive).Path)
try { $stream.CopyTo($process.StandardInput.BaseStream) }
finally { $stream.Dispose(); $process.StandardInput.Close() }
if (!$process.WaitForExit(30000) -or $process.ExitCode -ne 0) { throw 'ADB transfer failed.' }
$verified = $false
for ($attempt = 0; $attempt -lt 10; $attempt++) {
    $check = & $adb -s $Serial shell run-as $package sha256sum "files/${archiveName}.tmp"
    if ($LASTEXITCODE -eq 0 -and (($check -join ' ').Trim() -split '\s+')[0] -eq $expected) {
        $verified = $true
        break
    }
    Start-Sleep -Milliseconds 200
}
if (!$verified) { throw 'Device checksum mismatch.' }
& $adb -s $Serial shell run-as $package mv "files/${archiveName}.tmp" "files/$archiveName"
if ($LASTEXITCODE) { throw 'Installation failed.' }
Write-Output "Verified $Region archive installed."
