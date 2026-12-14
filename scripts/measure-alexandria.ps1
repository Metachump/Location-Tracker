# PowerShell 7. Run after installing the benchmark APK and both reviewed archives.
param(
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Serial,
    [ValidateSet(14,15)][int]$FirstZoom = 14
)
$ErrorActionPreference = 'Stop'
$adb = (Get-Command adb.exe -CommandType Application).Source
$component = 'family.tracker.mapbenchmark/family.tracker.lab.MapBenchmarkActivity'
$secondZoom = if ($FirstZoom -eq 14) { 15 } else { 14 }
for ($pair = 1; $pair -le 3; $pair++) {
    $order = if ($pair % 2) { $FirstZoom, $secondZoom } else { $secondZoom, $FirstZoom }
    foreach ($zoom in $order) {
        $location = & $adb -s $Serial shell cmd location is-location-enabled
        if ($LASTEXITCODE -or "$location".Trim() -ne 'false') { throw 'Turn device location off before benchmarking.' }
        $launch = (& $adb -s $Serial shell am start -W -S -n $component --ei zoom $zoom) -join "`n"
        if ($LASTEXITCODE -or $launch -notmatch 'Status: ok' -or $launch -notmatch 'LaunchState: COLD') {
            throw "Could not cold-start archive $zoom."
        }
        $amTime = [regex]::Match($launch, 'TotalTime: (\d+)').Groups[1].Value
        if (!$amTime) { throw "Missing Android launch time for archive $zoom." }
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
