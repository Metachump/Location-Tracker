# Use a disposable Tracker35 emulator with both debug APKs installed.
param([ValidatePattern('^emulator-[0-9]+$')][string]$Serial = 'emulator-5580')

$ErrorActionPreference = 'Stop'
$adb = (Get-Command adb.exe -CommandType Application).Source
$name = & $adb -s $Serial emu avd name
if ($LASTEXITCODE -or ($name | Select-Object -First 1).Trim() -ne 'Tracker35') {
    throw 'Select a Tracker35 virtual device.'
}
$location = & $adb -s $Serial shell cmd location is-location-enabled
if ($LASTEXITCODE -or "$location".Trim() -ne 'false') { throw 'Disable emulator location first.' }
$route = & $adb -s $Serial shell ip route
if ($LASTEXITCODE -or "$route".Trim()) { throw 'Disable emulator networking first.' }
$run = [guid]::NewGuid().ToString('N')
$runner = 'family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation'
foreach ($phase in 'enqueue','retry','revoke','verify') {
    & $adb -s $Serial shell am force-stop family.tracker.lab
    if ($LASTEXITCODE) { throw "Could not stop the disposable lab before $phase." }
    $result = & $adb -s $Serial shell am instrument -w -r -e phase $phase -e run $run $runner
    if ($LASTEXITCODE -or ($result -join "`n") -notmatch "storage_result=PASS $phase") {
        throw "Android journal check failed in phase $phase."
    }
    Write-Output "PASS $phase"
}
