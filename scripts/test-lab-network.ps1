# Requires the lab and its androidTest APK, local demo services and virtual Ethernet.
param(
    [Parameter(Mandatory)][ValidateSet('accounting','renewal','renewal-expiry')][string]$Phase,
    [ValidateSet('emulator-5554','emulator-5556')][string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
$name = adb -s $Serial emu avd name
if ($LASTEXITCODE -or "$($name[0])".Trim() -ne 'Tracker35') { throw 'Require disposable Tracker35' }
$location = adb -s $Serial shell cmd location is-location-enabled
if ($LASTEXITCODE -or "$location".Trim() -ne 'false') { throw 'Require Location off' }
$route = adb -s $Serial shell ip route get 10.0.2.2
if ($LASTEXITCODE -or ($route -join ' ') -notmatch 'dev eth0 .*src 10\.0\.2\.15\b') {
    throw 'Require demo host via virtual Ethernet'
}
$runner = 'family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation'
$key = if ($Phase -eq 'accounting') { 'accounting' } else { 'renewal' }
if ($Phase -eq 'renewal-expiry') { Write-Output 'Waiting one real demo token lifetime (about an hour).' }
$result = adb -s $Serial shell am instrument -w -r -e phase $Phase $runner
if ($LASTEXITCODE -or !($result -match "^INSTRUMENTATION_RESULT: $key=PASS\s*$")) {
    throw "Failed $Phase"
}
if ($Phase -eq 'accounting') {
    $result -match '^INSTRUMENTATION_RESULT: (normal|reset|paced|padding\d+)=[0-9, ]+\s*$'
}
Write-Output "PASS $Phase"
