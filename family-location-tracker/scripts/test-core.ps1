$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
try {
    New-Item -ItemType Directory -Path $tmp | Out-Null
    $files = @(Get-ChildItem core/src/main/kotlin/family/tracker/core/*.kt; Get-ChildItem core/src/test/kotlin/family/tracker/core/*.kt) | ForEach-Object { $_.FullName }
    & kotlinc @files -include-runtime -d (Join-Path $tmp 'checks.jar')
    if ($LASTEXITCODE -ne 0) { throw 'Kotlin compilation failed' }
    & java -jar (Join-Path $tmp 'checks.jar')
    if ($LASTEXITCODE -ne 0) { throw 'Core checks failed' }
} finally { Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue; Pop-Location }
