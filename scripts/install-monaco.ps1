# PowerShell 7. Only for the signed-out debug lab on a Tracker35 emulator.
param(
    [ValidatePattern('^emulator-[0-9]+$')][string]$Serial = 'emulator-5580',
    [string]$Archive = (Join-Path $PSScriptRoot '../.gradle/monaco54/urban.pmtiles')
)
$ErrorActionPreference = 'Stop'
$expected = '61d9fb6f16e561d865cce0ec2bad6aa208f06ab5098b9401fce25508586acf0a'
if ((Get-FileHash -LiteralPath $Archive -Algorithm SHA256).Hash -ne $expected) {
    throw 'Expected the reviewed Monaco extract.'
}
$adb = (Get-Command adb.exe -CommandType Application).Source
$name = & $adb -s $Serial emu avd name
if ($LASTEXITCODE -or ($name | Select-Object -First 1).Trim() -ne 'Tracker35') {
    throw 'Select a Tracker35 virtual device.'
}
$location = & $adb -s $Serial shell cmd location is-location-enabled
if ($LASTEXITCODE -or $location.Trim() -ne 'false') { throw 'Disable emulator location first.' }
# Stream directly into app-private storage. Never stage the file in shared Downloads.
$start = [Diagnostics.ProcessStartInfo]::new($adb)
$start.UseShellExecute = $false
$start.RedirectStandardInput = $true
foreach ($arg in @('-s',$Serial,'exec-in',"run-as family.tracker.lab sh -c 'cat > files/monaco.tmp'")) {
    $start.ArgumentList.Add($arg)
}
$process = [Diagnostics.Process]::Start($start)
$stream = [IO.File]::OpenRead((Resolve-Path -LiteralPath $Archive).Path)
try { $stream.CopyTo($process.StandardInput.BaseStream) }
finally { $stream.Dispose(); $process.StandardInput.Close() }
if (!$process.WaitForExit(30000) -or $process.ExitCode -ne 0) { throw 'ADB transfer failed.' }
$check = & $adb -s $Serial shell run-as family.tracker.lab sha256sum files/monaco.tmp
if ($LASTEXITCODE -or ($check -split '\s+')[0] -ne $expected) { throw 'Device checksum mismatch.' }
& $adb -s $Serial shell run-as family.tracker.lab mv files/monaco.tmp files/monaco.pmtiles
if ($LASTEXITCODE) { throw 'Installation failed.' }
Write-Output 'Verified Monaco archive installed. Open Explore Monaco offline in the signed-out lab.'
