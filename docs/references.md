# References

## Tandem and upstream interfaces

- [Tandem Diabetes Care](https://www.tandemdiabetes.com/) — manufacturer and official product documentation.
- [Tandem Source](https://source.tandemdiabetes.com/) — upstream service. This project uses observed service interfaces; their availability and behavior are not guaranteed by a public API contract.
- [tconnectsync](https://github.com/jwoglom/tconnectsync) — independent reference project for Tandem integration. A reference does not establish that particular source code was reused. See the project license and applicable attribution requirements before reuse.

## Related projects and alternatives

- [xDrip+](https://github.com/NightscoutFoundation/xDrip) — independent diabetes data application.
- [Nightscout](https://github.com/nightscout) — open-source diabetes data ecosystem.
- Tandem Mobi is a different pump model in the Tandem ecosystem; PumpItApp compatibility is not verified. These references do not imply integration.

- [PumpDash](https://pumpdash.app/) — another independent application for viewing Tandem insulin pump and CGM data; a possible alternative to PumpItApp.
- [PumpDash technical showcase](https://github.com/Lisa-Mays/PumpDash-Showcase) — public architecture descriptions for comparative review. Implementation and regional compatibility have not been independently verified. Publication of another client does not establish permission to access Tandem services.

## Standards

- [RFC 6749 — OAuth 2.0](https://www.rfc-editor.org/rfc/rfc6749)
- [RFC 7636 — Proof Key for Code Exchange](https://www.rfc-editor.org/rfc/rfc7636)
- [RFC 7519 — JSON Web Token](https://www.rfc-editor.org/rfc/rfc7519)
- [RFC 8259 — JSON](https://www.rfc-editor.org/rfc/rfc8259)

## Android and Kotlin

- [Android application architecture](https://developer.android.com/topic/architecture)
- [Jetpack Compose](https://developer.android.com/develop/ui/compose)
- [Android app-specific storage](https://developer.android.com/training/data-storage/app-specific)
- [Android Calendar Provider](https://developer.android.com/identity/providers/calendar-provider)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
- [Android apksigner](https://developer.android.com/tools/apksigner)
- [Kotlin documentation](https://kotlinlang.org/docs/home.html)
- [Kotlin serialization](https://github.com/Kotlin/kotlinx.serialization)
- [Gson](https://github.com/google/gson)

## Build, verification and distribution

- [Gradle Wrapper](https://docs.gradle.org/8.7/userguide/gradle_wrapper.html)
- [Android Gradle Plugin](https://developer.android.com/build/releases/gradle-plugin)
- [JUnit 4](https://junit.org/junit4/)
- [GitHub Releases API](https://docs.github.com/en/rest/releases/releases)

## Project-specific findings

See [Authentication and backend](authentication_and_backend.md), [Data model](data_model.md), [Event reference](event_reference.md), and [Known limitations](known_limitations.md). Observed event semantics and undocumented endpoints are project findings, not official Tandem specifications. References do not imply endorsement or affiliation. Dependency versions are recorded in the [toolchain guide](toolchain.md) and Gradle configuration.
