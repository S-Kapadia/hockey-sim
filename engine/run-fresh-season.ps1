param(
    [Parameter(Mandatory = $true)][int]$Seed,
    [string]$ReportPath
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$engineDir = Join-Path $repoRoot 'engine'
$reportsDir = Join-Path $repoRoot 'data/reports'
$savesDir = Join-Path $reportsDir 'saves'
New-Item -ItemType Directory -Force -Path $reportsDir | Out-Null
New-Item -ItemType Directory -Force -Path $savesDir | Out-Null
if (-not $ReportPath) { $ReportPath = Join-Path $reportsDir "e2-fresh-seed$Seed.txt" }
$ReportPath = [System.IO.Path]::GetFullPath($ReportPath)
$timestamp = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff')
$savePath = Join-Path $savesDir "e2-fresh-seed$Seed-$timestamp.sqlite"
$cli = Join-Path $engineDir 'cli/build/install/cli/bin/cli.bat'
$gradleHome = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $engineDir '.gradle-local' }
$env:GRADLE_USER_HOME = $gradleHome

Push-Location $engineDir
try {
    & .\gradlew.bat :cli:installDist --no-daemon --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle installDist failed with exit code $LASTEXITCODE" }
} finally { Pop-Location }

$commit = (& git -C $repoRoot rev-parse HEAD).Trim()
Set-Content -LiteralPath $ReportPath -Value @("commit=$commit", "seed=$Seed", "save=$savePath") -Encoding utf8
$savedErrorPreference = $ErrorActionPreference
try {
    $ErrorActionPreference = 'Continue'
    $createOutput = & $cli create league --seed $Seed --out $savePath --params (Join-Path $repoRoot 'params') 2>&1
    $createExitCode = $LASTEXITCODE
    $createOutput | ForEach-Object { $_.ToString() } | Add-Content -LiteralPath $ReportPath
    if ($createExitCode -ne 0) { throw "Fresh league creation failed with exit code $createExitCode" }
    $simulationOutput = & $cli simulate season $savePath --params (Join-Path $repoRoot 'params') --report-only 2>&1
    $simulationExitCode = $LASTEXITCODE
    $simulationOutput | ForEach-Object { $_.ToString() } | Add-Content -LiteralPath $ReportPath
    if ($simulationExitCode -ne 0) { throw "Report-only season run failed with exit code $simulationExitCode" }
} finally { $ErrorActionPreference = $savedErrorPreference }
Write-Output "Wrote fresh report: $ReportPath"
