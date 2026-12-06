# Architecture

## Components

### Android Layer
- Kotlin
- Jetpack Compose
- MVVM

### Authentication Layer
- Native Kotlin OAuth 2.0 authorization-code flow
- PKCE, cookies, redirects and JWT-expiry handling
- Pumper ID discovery and API validation

### Data Layer
- Native Kotlin HTTP repositories
- Tandem Source BFF JSON adapters
- Pump-event dataset generation
- Streaming pump-log capture into private files, with indexed original payloads
- Latest validated chart-dataset generation and atomic publication
- Latest pump-settings cache
- Latest Sensor Set cache
- Android Calendar reminder repository
- Raw diagnostic JSON exports

## Data Flow

UI → ViewModel → Kotlin OAuth/API → BFF JSON → Kotlin Adapter → Dataset → UI

For optional calendar reminders, current Sensor Set data follows a separate
output path:

Sensor Set snapshot → Calendar reminder repository → Android Calendar Provider
→ selected calendar account and calendar notifications

## Cache Policy

- Cache files are created at runtime in Android private app storage.
- The current acquisition window is configured centrally (currently seven days).
- A single validated current generation is retained at rest; a temporary candidate is allowed during replacement.
- Original requested response bytes, event indices, payload references and clock metadata are preserved. Different polls are never merged.
- A valid cache is replaced only by the next successfully acquired and validated complete current batch, regardless of whether its maximum event timestamp is earlier.
- Historical requests use temporary processing/storage and do not replace the published current generation.
- Cached files, credentials, `LocalAssets`, and diagnostic JSON exports are
  not packaged in APK or source-delivery archives.

## Calendar Reminder State

- Calendar synchronization is opt-in and stored in private app preferences.
- The Android event IDs created by PumpItApp are retained locally.
- A stable marker in each managed event allows recovery when a stored ID no
  longer exists and prevents duplicate events.
- Event creation, update, and deletion are followed by Calendar Provider
  change notifications. Non-local calendar accounts also receive an explicit
  synchronization request.
- The Calendar Provider and calendar application deliver notifications after
  synchronization; PumpItApp does not schedule its own background alarm.


## Source map

The paths below are relative to app/src/main/java/com/example/tandemapp/.

| Responsibility | Source entry points |
| --- | --- |
| Android activity and application orchestration | MainActivity.kt, ui/AppRoot.kt |
| Sign-in and session acquisition | data/TandemAuthProvider.kt |
| API repositories | data/EmbeddedTandemRepository.kt, data/PumpEventsRepository.kt, data/PumpSettingsRepository.kt |
| Event acquisition scope | config/AppConfig.kt, data/PumpLogsQuery.kt, data/HistoryWindow.kt |
| Streaming and source payload indexing | data/PumpPayloadCapture.kt, data/PumpPayloadStreamParser.kt, data/PumpPayloadDescriptor.kt |
| Event adaptation | data/PumpEventsAdapter.kt, data/PumpArchivedDataset.kt |
| Chart-cache lifecycle | data/ArchivedChartRepository.kt, data/ChartCacheStore.kt, data/ChartCacheTransaction.kt, data/ChartCacheRecovery.kt |
| Domain models and UI state | model/, viewmodel/HomeViewModel.kt |
| Settings and sensor summaries | data/PumpSettingsRepository.kt, data/SensorSetRepository.kt |
| Calendar output | data/CalendarReminderRepository.kt |
| Release updates | data/AppUpdateRepository.kt, data/GitHubRelease.kt, ui/AppUpdateControls.kt |
| Presentation | ui/HomeScreen.kt, ui/LoginScreen.kt, ui/PumpSettingsScreen.kt, ui/SensorSetScreen.kt, ui/CalendarScreen.kt |

## Logical component diagram

The diagram shows logical responsibilities, not a complete class dependency graph.

```mermaid
flowchart TD
    Cloud["Tandem Source cloud"]
    Auth["OAuth / PKCE"]
    API["Native HTTP repositories"]
    Decode["Streaming capture and Kotlin adapters"]
    Cache["Private validated chart generation"]
    Model["Domain models and ViewModel"]
    UI["Jetpack Compose UI"]
    Settings["Pump settings and Sensor Set snapshots"]
    Calendar["Android Calendar Provider"]
    Cloud <--> Auth
    Auth --> API
    Cloud <--> API
    API --> Decode
    Decode --> Cache
    Cache --> Model
    Decode --> Model
    API --> Settings
    Settings --> Model
    Settings --> Calendar
    Model --> UI
    UI --> Model
```

## Current acquisition and publication

```mermaid
sequenceDiagram
    participant UI
    participant R as Application repositories
    participant T as Tandem Source
    participant S as Private storage
    UI->>R: Open or request current data
    R->>S: Inspect existing validated generation
    S-->>R: Valid cache or unavailable
    R-->>UI: Cached data when available and authorized
    R->>T: Authenticated current data requests
    T-->>R: Requested response bytes
    R->>S: Stage payloads and normalized dataset
    Note over R,S: Validate references and integrity
    alt Successful current acquisition
        R->>S: Publish validated generation
        R-->>UI: Updated data
    else Failure or incomplete batch
        R-->>UI: Error; retain valid prior data
    end
```

Historical browsing does not publish a replacement current generation. Pump settings and Sensor Set snapshots have separate persistence lifecycles. No cloud service operated by this project is required.

## Boundaries and limitations

The Tandem API behavior is partly established by observation rather than a supported public API contract. The logical architecture does not guarantee that upstream interfaces remain stable. The application is for retrospective viewing and research, not treatment decisions or emergency monitoring. See [Known limitations](known_limitations.md), [Data model](data_model.md) and [Authentication and backend](authentication_and_backend.md).
