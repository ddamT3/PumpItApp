<p align="center">
  <img src="app/src/main/res/drawable-nodpi/pumpitapp_wordmark.png" alt="PumpItApp" width="320">
</p>

# PumpItApp

Independent Android application for viewing insulin pump and CGM data retrieved from Tandem Source, designed for European users.

Native Android application for downloading and visualizing Tandem t:slim X2 pump data from Tandem Source. Authentication, data adaptation and visualization run on the Android device in Kotlin; no custom backend or embedded Python runtime is required.

## Why PumpItApp?

PumpItApp is a free, independent, open-source project for people interested in understanding and retrospectively exploring their Tandem insulin pump and continuous glucose monitoring (CGM) data in the context of diabetes (diabete). Its aim is to make the data available through a native Android interface, with local storage and transparent, inspectable processing rather than a separate project-operated cloud service. The focus is European Tandem Source accounts; compatibility with every region, pump, or account configuration is not established.

The application reads data from Tandem Source; it does not control insulin delivery, modify pump therapy settings, or replace official devices or applications. It is not intended for treatment decisions, real-time alarms, or emergencies.

## Download and installation

1. On Android 10 or later, open [GitHub Releases](https://github.com/ddamT3/PumpItApp/releases) and choose an official published version.
2. Download its versioned APK (for example, `PumpItApp-v26.12.002.apk`) and review the release notes and accompanying license notices.
3. Open the APK and follow Android's installation prompts. If required, permit installation from the specific trusted browser or file manager; disable that permission afterward.
4. Open PumpItApp, read the [user guide](docs/user_guide_en.md), and sign in with your own Tandem Source account. Use only accounts you are authorized to access.

For updates, retain the existing installation and use the matching official signing identity. Do not uninstall merely to bypass a signature mismatch. No Google Play distribution is provided by this project.

## Features

- Tandem Source OAuth/PKCE sign-in.
- Dashboard for CGM, basal, bolus, IOB, carbohydrates and device events.
- Current and historical data navigation, with a seven-day acquisition window.
- Local storage of the latest validated current dataset and its original requested pump-log responses, plus independent pump settings and Sensor Set snapshots.
- Cached data display before a successful online refresh; historical requests do not replace the current dump.
- Pump settings and Sensor Set summaries, optional Android Calendar reminders and explicit file exports.
- Manual update checks and optional automatic release checks; installation requires user action.

## Software architecture

Native Kotlin / Jetpack Compose, with MVVM presentation, OAuth/PKCE authentication, HTTP repositories, streaming JSON decoding and validated local cache publication.

```mermaid
flowchart LR
    T[Tandem Source] --> A[OAuth and HTTP repositories]
    A --> D[Streaming decoder]
    D --> C[Local validated cache]
    C --> V[ViewModel]
    V --> U[Compose UI]
```

See the [architecture and source map](docs/architecture.md) for component responsibilities and cache lifecycle. No Python runtime or project-operated backend is required.

## Documentation

User guides: [English](docs/user_guide_en.md) | [Italiano](docs/user_guide_it.md)

Support: [GitHub Issues](https://github.com/ddamT3/PumpItApp/issues/new/choose) for bugs and feature requests. Issues are public; never include credentials, medical data, identifiers, cache files, unreviewed logs or personal screenshots.

Read the technical documentation in this suggested order:

- [Overview](docs/overview.md)
- [Architecture](docs/architecture.md)
- [Toolchain and build](docs/toolchain.md)
- [Testing and regression](docs/testing.md)
- [Authentication and backend](docs/authentication_and_backend.md)
- [Data model](docs/data_model.md)
- [Decoder](docs/decoder.md)
- [Event reference](docs/event_reference.md)
- [Device state](docs/device_state.md)
- [Multi-pump support](docs/multi_pump_support.md)
- [Android application](docs/android_application.md)
- [UI and visualization](docs/ui_and_visualization.md)
- [Known limitations](docs/known_limitations.md)
- [Reverse engineering findings](docs/reverse_engineering_findings.md)
- [References](docs/references.md)

## Build from source

Requirements: JDK 17 (Java 17 compilation target), Android SDK 35, Gradle 8.7 wrapper (included), Kotlin 1.9.24, Android Gradle Plugin 8.6.1 and Android 10 or later. Configure ANDROID_HOME or local.properties. Initial dependency download may require network access. The [toolchain guide](docs/toolchain.md) lists configured library versions and complete clean-clone, personal signing and build instructions. A local JDK 21.0.9 was used successfully for the frozen source regression; this does not change the Java 17 compilation target.

Windows commands:

| Command | Action |
| --- | --- |
| `runTests.bat` | Full offline regression: JVM tests, debug build and benchmark matrices |
| `buildAPK.bat` | Build the single signed APK offline, no bump |
| `buildAPK.bat -bump` | Explicit increment and build |
| `installAPK.bat` | Install the existing versioned APK |

`-noincr` explicitly selects the default no-bump behavior. The old `-release` option is accepted as an alias without changing the build. Signing configuration is local; see [toolchain guide](docs/toolchain.md). The single application ID is `com.example.tandemapp.st` and version format is YY.MM.NNN. No automatic Git or publication operations. Run `runTests.bat` for the complete Windows regression procedure; the Gradle wrapper can also run individual JVM tests. Official signing credentials are not distributed with the sources.

## Distribution

Official validated versions are intended for distribution through [GitHub Releases](https://github.com/ddamT3/PumpItApp/releases), with a matching source snapshot, tag, versioned APK and release notes. Use the release matching the desired source tag; release availability and notes are shown on GitHub.

The updater checks release metadata and validates the downloaded APK before offering manual installation. Do not remove an existing installation merely to bypass a signing or package mismatch, as this can remove local data and preferences.

## Related projects and alternatives

Tandem Diabetes Care and Tandem Source (TandemSource, historically t:connect branding) form the upstream product ecosystem. See [Tandem Diabetes Care](https://www.tandemdiabetes.com/) and [Tandem Source](https://source.tandemdiabetes.com/). PumpItApp focuses on Tandem t:slim X2 data; Tandem Mobi support has not been verified.

Other independent diabetes data projects include [tconnectsync](https://github.com/jwoglom/tconnectsync), [xDrip+](https://github.com/NightscoutFoundation/xDrip) and [Nightscout](https://github.com/nightscout). These are ecosystem references, not claims of interoperability, code reuse or endorsement.

[PumpDash](https://pumpdash.app/) is another independent application for viewing Tandem insulin pump and CGM data. It offers a different approach to data acquisition and visualization and may be considered an alternative to PumpItApp. See its [technical showcase](https://github.com/Lisa-Mays/PumpDash-Showcase). This reference does not imply affiliation, equivalent functionality, regional compatibility or authorization to access third-party services.

## Testing and contributions

The shared regression uses synthetic data, JVM tests and memory/integrity benchmarks. See [testing](docs/testing.md). For the frozen 26.12.001 source, isolated regression reported 431 passed, zero failures/errors, three configured benchmark skips followed by eight successful separate benchmark configurations, and a successful debug build. This is not exhaustive clinical or device validation.

Report reproducible bugs or propose improvements through [GitHub Issues](https://github.com/ddamT3/PumpItApp/issues/new/choose). Keep reports free of personal and medical data. Contributions should preserve provenance, use synthetic test inputs and avoid exposing credentials or real patient records.

## License

Original project code: [MIT](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) and [license texts](licenses/) for dependency information and technical reference attribution. The applicable license and attribution documents accompany the release distribution separately from the APK.

## Privacy and limitations

Local data and credentials are not part of the source distribution. Explicit exports can contain sensitive medical data; keep them private. This application depends on unofficial Tandem Source interfaces, which may change without notice. Cached or historical data is not necessarily current; sensor session end and reminder times may be estimates.

This independent project is not affiliated with, endorsed by or supported by Tandem Diabetes Care. It is intended for personal research and educational purposes, not for treatment decisions, emergency monitoring or replacement of the pump, CGM or their official applications.
