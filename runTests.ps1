# Windows PowerShell 5.1; shared offline regression procedure.
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = $PSScriptRoot
$results = Join-Path $root 'app\build\test-results\testDebugUnitTest'
$runDir = $null
$rc = 0

function Invoke-Gradle {
    param([string[]]$Arguments)
    & (Join-Path $root 'gradlew.bat') @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE): $($Arguments -join ' ')" }
}

function Read-Evidence {
    param([string]$ExpectedClass = '')
    $files = @(Get-ChildItem -LiteralPath $results -Filter 'TEST-*.xml' -File -ErrorAction SilentlyContinue)
    if (-not $files.Count) { throw 'No test XML' }
    $total = 0; $fail = 0; $errors = 0; $skip = 0
    $skippedClasses = @()
    foreach ($file in $files) {
        [xml]$doc = Get-Content -LiteralPath $file.FullName -Raw
        $suite = $doc.testsuite
        $total += [int]$suite.tests
        $fail += [int]$suite.failures
        $errors += [int]$suite.errors
        $skip += [int]$suite.skipped
        if ([int]$suite.skipped -gt 0) {
            $skippedClasses += [string]$suite.name
            if ([int]$suite.skipped -ne 1 -or [int]$suite.tests -ne 1) { throw "Unexpected skipped tests: $($suite.name)" }
        }
    }
    Write-Host "TOTAL=$total PASS=$($total-$fail-$errors-$skip) FAIL=$fail ERROR=$errors SKIP=$skip"
    if ($total -eq 0 -or $fail -or $errors) { throw 'Test evidence failed' }
    if ($ExpectedClass) {
        if ($files.Count -ne 1 -or $total -ne 1 -or $skip -ne 0 -or
            $files[0].Name -cne "TEST-com.example.tandemapp.data.$ExpectedClass.xml") {
            throw "Unexpected benchmark evidence: $ExpectedClass"
        }
    } else {
        $allowed = @(
            'com.example.tandemapp.data.PumpArchivedDatasetBenchmarkTest',
            'com.example.tandemapp.data.ChartCacheUpdateBenchmarkTest',
            'com.example.tandemapp.data.PumpPayloadDescriptorBenchmarkTest'
        )
        foreach ($class in $skippedClasses) {
            if ($class -cnotin $allowed) { throw "Unexpected skip: $class" }
        }
        Write-Host 'Configured benchmarks are executed separately below.'
    }
}

function Invoke-Benchmark {
    param([string]$Class, [int]$Heap, [string[]]$Phases, [int]$Events = 0)
    $name = "$Class-$Heap"
    if ($Events) { $name += "-$Events" }
    $dir = Join-Path $runDir $name
    New-Item -ItemType Directory -Path $dir | Out-Null
    $arguments = @(':app:testDebugUnitTest','--offline','--no-build-cache','--rerun-tasks',
        '--init-script',$init,"-Dtandem.heap=$Heap","-Dtandem.directory=$dir",
        '--tests',"*$Class")
    if ($Events) { $arguments += "-Dtandem.events=$Events" }
    Write-Host "BENCHMARK=$Class HEAP_REQUESTED_MIB=$Heap EVENTS=$Events"
    Invoke-Gradle -Arguments $arguments
    Read-Evidence -ExpectedClass $Class
    [xml]$doc = Get-Content -LiteralPath (Join-Path $results "TEST-com.example.tandemapp.data.$Class.xml") -Raw
    $node = $doc.SelectSingleNode('/testsuite/system-out')
    if ($null -eq $node) { throw 'Missing benchmark output' }
    $output = $node.InnerText
    foreach ($phase in $Phases) {
        if ($output -notmatch ("PHASE=" + [regex]::Escape($phase) + " HEAP_MAX_BYTES=(\d+)")) {
            throw "Missing benchmark phase: $phase"
        }
        if ([long]$Matches[1] -gt ([long]$Heap * 1048576)) { throw "Heap exceeded: $phase" }
    }
    if ($output -notmatch 'INTEGRITY=PASS') { throw 'Missing benchmark integrity evidence' }
    if ($Events -and $output -notmatch "EVENTS=$Events PAYLOAD_BYTES=") { throw 'Missing descriptor event count' }
    Write-Host $output
    Copy-Item -LiteralPath (Join-Path $results "TEST-com.example.tandemapp.data.$Class.xml") -Destination (Join-Path $runDir "$name.xml")
}

Push-Location $root
try {
    & java -version
    if ($LASTEXITCODE -ne 0) { throw 'Java unavailable' }
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (-not (Test-Path -LiteralPath (Join-Path $sdk 'platforms\android-35\android.jar'))) {
        throw 'Android SDK 35 unavailable'
    }
    $env:ANDROID_HOME = $sdk
    Invoke-Gradle -Arguments @('--offline','--version')
    $runDir = Join-Path $root ('app\build\regression-evidence\' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $runDir -Force | Out-Null
    $init = Join-Path $runDir 'benchmark.init.gradle'
    @'
allprojects {
  tasks.withType(Test).configureEach {
    if (name == 'testDebugUnitTest') {
      maxHeapSize = System.getProperty('tandem.heap') + 'm'
      systemProperty 'tandem.benchmark.maxHeapMiB', System.getProperty('tandem.heap')
      systemProperty 'tandem.descriptor.directory', System.getProperty('tandem.directory')
      if (System.getProperty('tandem.events') != null) {
        systemProperty 'tandem.descriptor.events', System.getProperty('tandem.events')
      }
    }
  }
}
'@ | Set-Content -LiteralPath $init -Encoding ASCII
    Invoke-Gradle -Arguments @(':app:testDebugUnitTest','--offline','--no-build-cache','--rerun-tasks')
    Read-Evidence
    $unitDir = Join-Path $runDir 'unit'
    New-Item -ItemType Directory -Path $unitDir | Out-Null
    Get-ChildItem -LiteralPath $results -Filter 'TEST-*.xml' -File | Copy-Item -Destination $unitDir
    Invoke-Gradle -Arguments @(':app:assembleDebug','--offline')
    Get-FileHash -LiteralPath 'app\build\outputs\apk\debug\PumpItApp.apk' -Algorithm SHA256 | Format-List
    foreach ($heap in @(128,64,32)) {
        Invoke-Benchmark -Class 'PumpArchivedDatasetBenchmarkTest' -Heap $heap -Phases @('capture','extract')
    }
    foreach ($heap in @(128,64)) {
        Invoke-Benchmark -Class 'ChartCacheUpdateBenchmarkTest' -Heap $heap -Phases @('capture_1','update_2','reopen')
    }
    foreach ($events in @(10000,100000,1000000)) {
        Invoke-Benchmark -Class 'PumpPayloadDescriptorBenchmarkTest' -Heap 128 -Phases @('describe','readEvent') -Events $events
    }
    Write-Host 'REGRESSION=PASS'
} catch {
    $rc = 1
    Write-Host "REGRESSION=FAIL: $($_.Exception.Message)"
} finally {
    if ($runDir) {
        Remove-Item -LiteralPath (Join-Path $runDir 'benchmark.init.gradle') -ErrorAction SilentlyContinue
        Write-Host "Evidence: $runDir"
    }
    Pop-Location
}
exit $rc
