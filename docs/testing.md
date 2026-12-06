# Testing and regression

## Scope

The PC-based regression suite uses Kotlin/JVM tests and synthetic benchmark data. It requires no Tandem account, real medical data, Python runtime, Android device or maintainer signing key. It is not a substitute for Android device qualification or clinical validation.

## Prerequisites and execution

On Windows, install a compatible JDK, Android SDK Platform 35 and Windows PowerShell 5.1. Set JAVA_HOME and ANDROID_HOME (or ANDROID_SDK_ROOT); the script also checks the standard local SDK directory. See [Toolchain and build](toolchain.md) for initial dependency preparation. On a clean machine, download the Gradle distribution and populate dependencies using the online wrapper before running the offline suite.

From the source root:

```powershell
.\runTests.bat
```

The BAT delegates to runTests.ps1 and propagates its exit code. Do not run simultaneous test procedures in the same source directory. No version bump, installation or publication is performed.

## Mandatory procedure

| Stage | Configuration | Required evidence |
| --- | --- | --- |
| Toolchain | Java, SDK 35, Gradle offline | Successful preflight |
| JVM unit tests | testDebugUnitTest, no build cache, rerun tasks | XML counts, no failures or errors, only permitted benchmark deferrals |
| Debug APK | assembleDebug offline | Successful build and SHA-256 |
| Archived extraction | 128, 64, 32 MiB heap | One passed test per setting, capture/extract phases, integrity |
| Full cache update | 128, 64 MiB heap | One passed test per setting, capture_1/update_2/reopen phases, integrity |
| Payload descriptor | 10,000, 100,000, 1,000,000 events at 128 MiB | One passed test per setting, describe/readEvent phases, event count, integrity |

The three parameterized benchmark classes can be skipped during the initial JVM task only because they are executed separately. A benchmark run must not skip its test. Heap limits refer to JVM maximum heap, not total process memory or Android device RAM.

## Results and evidence

A complete successful run prints REGRESSION=PASS and exits with code zero. Any detected failure returns a nonzero exit code. XML evidence from successful stages is preserved under app/build/regression-evidence/ in a separate directory for each run. Standard Gradle reports are also available under app/build/reports/tests and app/build/test-results; subsequent filtered test tasks may replace those reports.

The validated baseline for version 26.12.001 contains 44 Kotlin test classes: 429 initial JVM cases, 426 passed and three deferred, followed by eight successful benchmark configurations. This is a reference inventory, not a fixed test-count requirement for future development.

## Individual tests

Individual JVM tests can also be executed with the Gradle wrapper, for example:

```powershell
.\gradlew.bat :app:testDebugUnitTest --offline --tests '*HistoryWindowTest'
```

On Linux/macOS, the equivalent wrapper command uses ./gradlew. The full orchestration script currently targets Windows PowerShell; individual Gradle commands do not constitute the full regression.

## Android qualification

Release qualification additionally requires a signed APK with verified package, version, certificate and SHA-256, and appropriate device checks for startup, cache, refresh, navigation and explicit exports. Do not include real account credentials, exported medical data or personal diagnostics in public test evidence. See [Known limitations](known_limitations.md).
