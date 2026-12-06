# Toolchain and build

## Requirements

| Component | Requirement or configured version |
| --- | --- |
| Java | JDK 17 |
| Gradle wrapper | 8.7 |
| Android Gradle Plugin | 8.6.1 |
| Kotlin | 1.9.24 |
| Compose compiler | 1.5.14 |
| Compose BOM | 2024.06.00 |
| Kotlin serialization JSON | 1.6.3 |
| AndroidX Core KTX | 1.13.1 |
| AndroidX Lifecycle runtime KTX / ViewModel Compose | 2.8.4 |
| AndroidX Activity Compose | 1.9.1 |
| Gson | 2.10.1 |
| JUnit (test) | 4.13.2 |
| Android compile/target SDK | 35 |
| Minimum Android API | 29 (Android 10) |

Java 17 is the compilation target; the frozen 26.12.001 isolated regression also passed with JDK 21.0.9 and Gradle 8.7. Compose UI and Material3 versions are selected by the BOM. The table lists direct configured versions, not every resolved transitive dependency.

The versions above describe the current build configuration, not a guarantee of compatibility with every host environment.

## Build from a clean clone

1. Install JDK 17, Git, Android SDK Platform 35, SDK Build Tools and Platform Tools. Set JAVA_HOME to the JDK and ANDROID_HOME to the SDK directory. Alternatively configure the SDK in an untracked local.properties file.
2. Clone the public repository and check out the desired official tag. No private repository, runner, medical fixture, or maintainer signing key is needed.
3. Create your own signing key outside the clone (once). Keep it securely backed up and reuse it for your own subsequent builds.
4. Configure signing locally, download dependencies, run the tests and build.

### Windows PowerShell 5.1

```powershell
git clone https://github.com/ddamT3/PumpItApp.git
Set-Location PumpItApp
git checkout v26.12.002
java -version
.\gradlew.bat --version
```

The example tag must exist on the public repository before these commands can be used.

Generate a personal key (choose a new path; never overwrite an existing key):

```powershell
$key = Join-Path $env:USERPROFILE "PumpItApp-personal.jks"
if (Test-Path $key) { throw "Keystore already exists" }
keytool -genkeypair -keystore $key -alias tandem-personal -keyalg RSA -keysize 2048 -validity 10000 -storetype PKCS12
if ($LASTEXITCODE -ne 0) { throw "Key generation failed" }
```

Enter your own strong password and certificate details when prompted. For PKCS12 use the same password for the key and store. For future builds skip key generation and point to the existing key.

```powershell
$env:TANDEM_RELEASE_KEYSTORE = $key
$env:TANDEM_RELEASE_KEY_ALIAS = "tandem-personal"
$secret = Read-Host "Keystore password" -AsSecureString
$credential = New-Object System.Net.NetworkCredential("", $secret)
try {
    $env:TANDEM_RELEASE_STORE_PASSWORD = $credential.Password
    $env:TANDEM_RELEASE_KEY_PASSWORD = $credential.Password
    # Initial online build: populate Gradle and Android Lint caches.
    .\gradlew.bat :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed" }
    .\buildAPK.bat
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }
} finally {
    Remove-Item Env:TANDEM_RELEASE_STORE_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:TANDEM_RELEASE_KEY_PASSWORD -ErrorAction SilentlyContinue
    $secret.Dispose()
    Remove-Variable credential,secret -ErrorAction SilentlyContinue
}
```

Passwords are temporarily available in the process environment; do not log them. Repeat the local signing setup before subsequent builds. The BAT builds offline and creates app/build/outputs/apk/release/PumpItApp-vYY.MM.NNN.apk. No version increment is required for a personal build.

On Linux/macOS, configure the same four environment variables in a private shell and use ./gradlew :app:testReleaseUnitTest :app:assembleRelease. The Gradle output is app/build/outputs/apk/release/PumpItApp.apk; the BAT naming and installation helpers are Windows-specific.

### Verify and install

Use the Android SDK build-tools apksigner verify --verbose --print-certs and aapt dump badging commands on the resulting APK. Confirm package com.example.tandemapp.st, the intended version and your certificate. Calculate SHA-256 with Get-FileHash on Windows or sha256sum on Linux. Connect one authorized Android device with USB debugging enabled. Run .\installAPK.bat on Windows, or adb install -r with the APK path on other platforms.

A personally signed APK cannot update an existing official installation, and an official APK cannot update a personally signed installation. Android rejects incompatible signatures. Do not uninstall an existing application just to bypass this check: it can delete local data and preferences. Build and install on a separate test device if necessary. Automatic release checks do not replace the mandatory package, version and certificate checks. To update a personal installation, build a newer source version using the same personal key.

### Versioning and tests

The only canonical version is release_versionName in app/build.gradle.kts (YY.MM.NNN); versionCode is year * 100000 + month * 1000 + revision. buildAPK.bat -bump explicitly increments the version; -noincr and the default do not. The former -release flag is a compatibility alias. Normal build failure restores the original version file. No automatic commit, push or publication.

On Windows, run `runTests.bat` from the clone after the initial dependency download. This invokes `runTests.ps1` using Windows PowerShell 5.1 and runs the full offline JVM suite, debug build and SHA-256, archived extraction at 128/64/32 MiB heap, full cache update at 128/64 MiB heap, and payload descriptor benchmarks at 10,000/100,000/1,000,000 synthetic events with 128 MiB heap. The three configured benchmark tests are deferred during the initial JVM task and must pass their separate configurations. Unexpected skipped tests, failed assertions, missing benchmark measurements or integrity evidence cause failure. `REGRESSION=PASS` indicates successful completion; a failure returns a nonzero exit code. XML evidence is retained under `app/build/regression-evidence/`. No Python, signing key or connected Android device is required for the regression itself. If signing environment variables are set, Gradle requires all four to be configured consistently. Do not execute simultaneous Gradle test procedures against the same clone.

The Gradle wrapper also supports individual JVM tests on Windows, Linux and macOS. Review reports under `app/build/reports/tests` and XML results under `app/build/test-results`. The complete benchmark orchestration currently uses Windows PowerShell; running a single Gradle test task is not equivalent. A JVM test pass is not equivalent to Android device validation.

## Runtime data and privacy

Android private app storage contains the current validated chart generation, the latest pump settings and Sensor Set snapshots, preferences and bounded local diagnostics. The chart acquisition window is seven days. The current dump is replaced atomically by the next validated current batch; historical requests do not replace it.

Do not include local.properties, signing keys, credentials, tokens, cookies, exported medical data, diagnostic captures or generated build directories in source distributions.

## Distribution

Official source snapshots and corresponding APK assets are intended to be available through the public PumpItApp GitHub repository. Compilation from source does not reproduce the original signing key. Official updates require a compatible package identity, signature and version.
