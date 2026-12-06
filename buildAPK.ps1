[CmdletBinding(PositionalBinding=$false)]
param(
    [switch]$Release,
    [switch]$Bump,
    [switch]$NoIncr
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$versionFile = Join-Path $PSScriptRoot 'app\build.gradle.kts'
$changed = $false
$original = $null
$success = $false
try {
    if ($Bump -and $NoIncr) { throw 'Bump e NoIncr incompatibili' }
    if (-not (Test-Path '.\gradlew.bat')) { throw 'Gradle wrapper non trovato' }
    if (-not $env:ANDROID_HOME) {
        $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }
    $variant = 'release'
    $task = 'assembleRelease'
    foreach ($name in @('TANDEM_RELEASE_KEYSTORE','TANDEM_RELEASE_STORE_PASSWORD','TANDEM_RELEASE_KEY_ALIAS','TANDEM_RELEASE_KEY_PASSWORD')) {
            if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
                throw 'Configurazione firma release incompleta'
            }
        }
    if (-not (Test-Path -LiteralPath $env:TANDEM_RELEASE_KEYSTORE -PathType Leaf)) { throw 'Keystore non trovato' }
    $original = [IO.File]::ReadAllBytes($versionFile)
    $source = [IO.File]::ReadAllText($versionFile)
    $pattern = '(?m)^val release_versionName = "(\d{2})\.(0[1-9]|1[0-2])\.(\d{3})"(?=\r?$)'
    $found = [regex]::Matches($source,$pattern)
    if ($found.Count -ne 1) { throw 'Versione canonica non univoca' }
    $m = $found[0]
    $version = $m.Groups[1].Value + '.' + $m.Groups[2].Value + '.' + $m.Groups[3].Value
    $rev = [int]$m.Groups[3].Value
    if ($rev -lt 1) { throw 'Revisione non valida' }
    if ($Bump) {
        $month = (Get-Date).ToString('yy.MM',[Globalization.CultureInfo]::InvariantCulture)
        $previousMonth = $version.Substring(0,5)
        if ([string]::CompareOrdinal($month,$previousMonth) -lt 0) { throw 'Data locale precedente alla versione corrente' }
        if ($month -eq $previousMonth) {
            if ($rev -ge 999) { throw 'Progressivo esaurito per il mese corrente' }
            $rev++
        } else { $rev = 1 }
        $next = '{0}.{1:000}' -f $month,$rev
        $updated = $source.Substring(0,$m.Index) + 'val release_versionName = "' + $next + '"' + $source.Substring($m.Index+$m.Length)
        $changed = $true
        [IO.File]::WriteAllText($versionFile,$updated,(New-Object System.Text.UTF8Encoding($false)))
        Write-Host "Bump esplicito: $version -> $next"
        $version = $next
    }
    & .\gradlew.bat ":app:$task" --offline
    if ($LASTEXITCODE -ne 0) { throw 'Build fallita' }
    $apk = "app\build\outputs\apk\$variant\PumpItApp.apk"
    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'APK non trovato' }
    $output = "app\build\outputs\apk\$variant\PumpItApp-v$version.apk"
    Copy-Item -LiteralPath $apk -Destination $output -Force
    $success = $true
    Write-Host ("APK {0}: {1}" -f $variant,$output)
    Write-Host 'BUILD SUCCESSFUL'
    if (-not $Bump) { Write-Host 'Versione invariata.' }
    Write-Host 'Nessun commit, push o deploy.'
} catch {
    Write-Host "BUILD FAILED: $($_.Exception.Message)"
} finally {
    if ($changed -and -not $success) {
        [IO.File]::WriteAllBytes($versionFile,$original)
        Write-Host 'Versione precedente ripristinata.'
    }
}
if (-not $success) { exit 1 }
exit 0
