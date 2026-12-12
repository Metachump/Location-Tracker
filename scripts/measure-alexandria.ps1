# PowerShell 7. Run after installing the benchmark APK and both reviewed archives.
param(
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Serial
)
$ErrorActionPreference = 'Stop'
$adb = (Get-Command adb.exe -CommandType Application).Source
$location = & $adb -s $Serial shell cmd location is-location-enabled
if ($LASTEXITCODE -or "$location".Trim() -ne 'false') { throw 'Turn device location off before benchmarking.' }
$component = 'family.tracker.mapbenchmark/family.tracker.lab.MapBenchmarkActivity'
for ($pair = 1; $pair -le 3; $pair++) {
    $order = if ($pair % 2) { 14, 15 } else { 15, 14 }
    foreach ($zoom in $order) {
        $launch = (& $adb -s $Serial shell am start -W -S -n $component --ei zoom $zoom) -join "`n"
        if ($LASTEXITCODE -or $launch -notmatch 'Status: ok' -or $launch -notmatch 'LaunchState: COLD') {
            throw "Could not cold-start archive $zoom."
        }
        $amTime = [regex]::Match($launch, 'TotalTime: (\d+)').Groups[1].Value
        $timer = [Diagnostics.Stopwatch]::StartNew()
        do {
            $ui = (& $adb -s $Serial exec-out uiautomator dump /dev/tty) -join ''
            $reading = [regex]::Match($ui, 'Rendered in (\d+) ms · PSS (\d+) KiB')
        } until ($reading.Success -or $timer.Elapsed.TotalSeconds -ge 15)
        if (!$reading.Success) { throw "Archive $zoom did not report a rendered map." }
        [pscustomobject]@{
            Pair = $pair
            ArchiveZoom = $zoom
            AndroidActivityMs = [int]$amTime
            OnCreateToRenderedMs = [int]$reading.Groups[1].Value
            ProcessPssKiB = [int]$reading.Groups[2].Value
        }
    }
}
