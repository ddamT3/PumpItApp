# Third-party notices

PumpItApp's original code is provided under the MIT license in LICENSE. Third-party components remain subject to their own licenses. This document identifies the currently declared dependencies and technical references; it is not an exhaustive inventory of resolved or packaged artifacts.

## Application dependencies

| Component | Declared version | Upstream license | Source |
| --- | --- | --- | --- |
| Kotlin | 1.9.24 | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Kotlin serialization JSON | 1.6.3 | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization |
| AndroidX Core KTX | 1.13.1 | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| AndroidX Lifecycle runtime KTX and ViewModel Compose | 2.8.4 | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| AndroidX Activity Compose | 1.9.1 | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| Jetpack Compose UI, Material 3, UI tooling preview | BOM 2024.06.00 | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| Gson | 2.10.1 | Apache-2.0 | https://github.com/google/gson |

## Build and test components

| Component | Declared version | Upstream license | Source |
| --- | --- | --- | --- |
| Gradle and Gradle Wrapper | 8.7 | Apache-2.0 | https://github.com/gradle/gradle |
| Android Gradle Plugin | 8.6.1 | Apache-2.0 | https://android.googlesource.com/platform/tools/base/ |
| Kotlin Gradle and serialization plugins | 1.9.24 | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Compose compiler | 1.5.14 | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| JUnit | 4.13.2 | EPL-1.0 | https://github.com/junit-team/junit4 |

The Compose BOM selects dependency versions; it is not itself a runtime implementation. Build and test dependencies are listed separately from application dependencies. The exact resolved transitive dependencies and the contents of the release APK must be checked before release. Applicable upstream copyright, license and NOTICE files must be retained and supplied with the relevant distribution. The upstream links and license identifiers above do not substitute for required license texts.

## Resolved release runtime inventory

The Gradle releaseRuntimeClasspath report for source revision dbfa77d resolved 88 unique group/artifact coordinates, including three BOMs and platform/variant coordinates. Dependency constraints and repeated tree entries are not counted separately. This is a classpath inventory, not a byte-level APK inventory.

| Group or component family | Resolved versions | Upstream license family |
| --- | --- | --- |
| AndroidX Activity | 1.9.1 | Apache-2.0 |
| AndroidX Annotation | 1.8.0; experimental 1.4.0 | Apache-2.0 |
| AndroidX Arch Core | 2.2.0 | Apache-2.0 |
| AndroidX Autofill | 1.0.0 | Apache-2.0 |
| AndroidX Collection | 1.4.0 | Apache-2.0 |
| Compose BOM | 2024.06.00 | Apache-2.0 |
| Compose Animation, Foundation, Material icons/ripple, Runtime and UI | 1.6.8 | Apache-2.0 |
| Compose Material 3 | 1.2.1 | Apache-2.0 |
| AndroidX Concurrent Futures | 1.1.0 | Apache-2.0 |
| AndroidX Core | 1.13.1 | Apache-2.0 |
| AndroidX CustomView pooling container | 1.0.0 | Apache-2.0 |
| AndroidX Emoji2 | 1.3.0 | Apache-2.0 |
| AndroidX Interpolator | 1.0.0 | Apache-2.0 |
| AndroidX Lifecycle | 2.8.4 | Apache-2.0 |
| AndroidX ProfileInstaller | 1.3.1 | Apache-2.0 |
| AndroidX SavedState | 1.2.1 | Apache-2.0 |
| AndroidX Startup | 1.1.1 | Apache-2.0 |
| AndroidX Tracing | 1.0.0 | Apache-2.0 |
| AndroidX VersionedParcelable | 1.1.1 | Apache-2.0 |
| Gson | 2.10.1 | Apache-2.0 |
| Google Guava ListenableFuture | 1.0 | Apache-2.0 |
| JetBrains Java Annotations | 23.0.0 | Apache-2.0 |
| Kotlin standard library | 1.9.24; JDK7/JDK8 compatibility modules 1.8.20 | Apache-2.0 |
| Kotlin Coroutines | 1.7.3 | Apache-2.0 |
| Kotlin Serialization | 1.6.3 | Apache-2.0 |

Additional upstream references:
- https://central.sonatype.com/artifact/org.jetbrains.kotlinx/kotlinx-coroutines-android/1.7.3
- https://github.com/Kotlin/kotlinx.coroutines
- https://github.com/JetBrains/java-annotations
- https://central.sonatype.com/artifact/org.jetbrains/annotations/23.0.0
- https://central.sonatype.com/artifact/com.google.guava/listenablefuture/1.0

License families above are preliminary classifications; version-specific artifact license and NOTICE files, bundled materials and final APK contents still require review. JUnit and build tooling are not listed in this release runtime graph.

## Collected upstream license texts

The following files are supplied with the source distribution:

| File | Upstream source revision |
| --- | --- |
| [AndroidX license](licenses/AndroidX-LICENSE.txt) | androidx/androidx, androidx-main (general reference) |
| [Gradle Wrapper license](licenses/Gradle-Wrapper-LICENSE.txt) | gradle/gradle, v9.0.0 (wrapper binary reference; distribution is 8.7) |
| [Gson license](licenses/Gson-LICENSE.txt) | google/gson, gson-parent-2.10.1 |
| [Guava license](licenses/Guava-LICENSE.txt) | google/guava, v19.0 (general reference; ListenableFuture 1.0 artifact still to be checked) |
| [Hamcrest license](licenses/Hamcrest-LICENSE.txt) | hamcrest/JavaHamcrest, hamcrest-java-1.3 (test dependency) |
| [JUnit license](licenses/JUnit-LICENSE.txt) | junit-team/junit4, r4.13.2 |
| [JetBrains Annotations license](licenses/JetBrains-Annotations-LICENSE.txt) | JetBrains/java-annotations, 23.0.0 |
| [Kotlin Coroutines license](licenses/Kotlin-Coroutines-LICENSE.txt) | Kotlin/kotlinx.coroutines, 1.7.3 |
| [Kotlin license](licenses/Kotlin-LICENSE.txt) and [NOTICE](licenses/Kotlin-NOTICE.txt) | JetBrains/kotlin, v1.9.24 |
| [Kotlin Serialization license](licenses/Kotlin-Serialization-LICENSE.txt) | Kotlin/kotlinx.serialization, v1.6.3 |

These texts supplement, rather than replace, the version-specific notices in resolved artifacts. The absence of a NOTICE at a queried upstream path does not establish that no attribution is required. Review the resolved runtime JAR/AAR contents (including nested JARs), the distributed wrapper and the final APK. Preserve additional required notices with the distribution.

## Technical reference: tconnectsync

Project: https://github.com/jwoglom/tconnectsync

PumpItApp acknowledges tconnectsync as an independent technical reference for Tandem integration. The following original license is reproduced as a conservative attribution. This notice does not establish which, if any, source portions were reused.

```text
MIT License

Copyright (c) 2021 James Woglom 

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

Source: https://github.com/jwoglom/tconnectsync/blob/master/LICENSE.md

## Service and trademarks

PumpItApp is an independent project. Tandem and associated product names identify the upstream products and services; no affiliation or endorsement is implied. Open-source licensing does not grant authorization to access third-party services, reuse third-party trademarks or distribute third-party artwork. Applicable service terms and artwork provenance must be reviewed separately.

## Project artwork

The former TandemSourceRT logo (`app/src/main/res/drawable/logo.png`) was created specifically for this project through human design and AI-assisted generation, as confirmed by the project maintainer on 2026-12-03. It was removed during the PumpItApp rename and is no longer part of the current application or public snapshot. This historical provenance statement does not establish trademark clearance or guarantee exclusive copyright protection.
