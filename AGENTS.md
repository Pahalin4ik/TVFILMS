# AGENTS.md — AI Agent Guidelines for TVFILMS

This document provides guidelines, architectural principles, coding standards, and operational instructions for AI agents (and developers) working on the **TVFILMS** repository.

---

## 📌 Project Overview

**TVFILMS** is a native **Android TV** application designed for browsing, searching, and streaming movies and TV series with Ukrainian localization.

- **Primary Target**: Android TV devices (SDK 23+, `compileSdk` 36, 10-foot UI experience).
- **Core Focus**: DPAD remote control navigation, real-time video stream discovery via Server-Sent Events (SSE), and ExoPlayer HLS video playback.
- **Architecture**: Clean Architecture + MVVM with manual Dependency Injection (`AppContainer`).

---

## 🛠 Tech Stack & Tooling

| Component | Technology | Version / Specification |
| :--- | :--- | :--- |
| **Language** | Kotlin | `2.2.10` |
| **Build System** | Gradle (KTS) / AGP | `9.2.1` |
| **Java Compatibility** | JDK | `21` |
| **SDK Config** | `compileSdk` / `minSdk` / `targetSdk` | `36` / `23` / `36` |
| **UI Framework** | Jetpack Compose for TV | `androidx.tv.material3:1.0.0-alpha10`, `androidx.tv.foundation:1.0.0-alpha10` |
| **Media Player** | AndroidX Media3 (ExoPlayer) | `1.5.1` (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui`) |
| **Networking** | Retrofit 2 + OkHttp 4 | `2.11.0` / `4.12.0` (`okhttp-sse` for EventSource) |
| **Serialization** | `kotlinx.serialization` | `1.7.3` |
| **Storage** | DataStore Preferences | `1.1.2` |
| **Image Loading** | Coil Compose | `2.7.0` |

---

## 📂 Architecture & Directory Structure

The project strictly adheres to **Clean Architecture** combined with **MVVM** and **Manual DI**.

```
TVFILMS/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/libs.versions.toml
└── tv/                                # Main Android TV Application module
    └── src/main/java/com/pavlo/tvfilms/
        ├── UaFilmsApplication.kt      # Application entrypoint & Coil ImageLoader initialization
        ├── MainActivity.kt            # Root Activity managing UI state stack & navigation
        ├── core/                      # Infrastructure & Utilities
        │   ├── network/               # AuthInterceptor, SseClient, NetworkUtils
        │   ├── player/                # TvPlayerManager (ExoPlayer wrapper & lifecycle)
        │   ├── storage/               # AppPreferences (DataStore wrapper)
        │   └── ui/                    # Coil setup for Android TV
        ├── data/                      # Data Layer
        │   ├── remote/                # Retrofit API definitions & DTOs
        │   │   ├── dto/               # CatalogDto, StreamEventDto, StreamSourceDto
        │   │   └── UaFilmsApi.kt
        │   └── repository/            # Repository implementations (e.g., CatalogRepositoryImpl)
        ├── di/                        # Dependency Injection
        │   └── AppContainer.kt        # App-scoped dependencies container
        ├── domain/                    # Domain Layer
        │   ├── model/                 # Domain entities (MediaItem, ContinueWatchingItem)
        │   └── repository/            # Repository contracts (CatalogRepository)
        ├── presentation/              # Presentation / UI Layer
        │   ├── components/            # Reusable TV UI components (MediaCard, MediaRow)
        │   ├── details/               # Movie/Series Details screen & ViewModel
        │   ├── home/                  # Home screen catalog & ViewModel
        │   ├── navigation/            # Screen sealed class definitions
        │   ├── player/                # Media3 Player screen, UI state & custom controls
        │   ├── search/                # Catalog Search screen & ViewModel
        │   └── settings/              # Settings & API key configuration dialog
        └── ui/theme/                  # TV Material 3 Theme, Typography, Colors
```

---

## 🧱 Dependency Injection Pattern

The app uses **Manual Dependency Injection** via `AppContainer` (no Hilt/Koin).

1. **`AppContainer` Scope**: Holds singletons (`AppPreferences`, `SseClient`, `Retrofit`, `UaFilmsApi`, `CatalogRepository`).
2. **Accessing Dependencies**:
   ```kotlin
   val app = context.applicationContext as UaFilmsApplication
   val catalogRepository = app.container.catalogRepository
   val appPreferences = app.container.appPreferences
   ```
3. **ViewModel Injection**: Pass dependencies via custom `ViewModelProvider.Factory` created inside each ViewModel's `companion object`.

When adding new services or repositories:
- Declare them in [AppContainer.kt](file:///Users/admin/AndroidStudioProjects/TVFILMS/tv/src/main/java/com/pavlo/tvfilms/di/AppContainer.kt) using `by lazy`.

---

## 📺 Android TV UI & DPAD Rules

When building or updating UI components:

1. **Use TV Material 3**:
   - Always prefer `androidx.tv.material3.*` (e.g., `Surface`, `Button`, `Text`, `Carousel`, `Card`) over standard mobile `androidx.compose.material3.*`.
2. **DPAD Focus Management**:
   - All interactive elements **MUST** handle DPAD focus (`Modifier.focusable()`, `onFocusChanged`, or TV components' builtin focus handling).
   - Ensure clear focus visual indications (scaling, border, or glow on focus).
   - Avoid mouse/touch assumptions — test navigation with arrow keys (`DPAD_UP`, `DPAD_DOWN`, `DPAD_LEFT`, `DPAD_RIGHT`, `DPAD_CENTER`/`ENTER`).
3. **10-Foot UI Experience**:
   - Maintain readable text sizes, large focus targets, and comfortable padding for viewing from a distance.

---

## 📡 Networking & Real-Time Streams (SSE)

- **REST API Base URL**: `https://films.aartzz.pp.ua/`
- **Auth Interceptor**: Automatically attaches `X-Api-Key` header if configured in `AppPreferences`.
- **Server-Sent Events (SSE)**: Real-time stream search is handled asynchronously via [SseClient.kt](file:///Users/admin/AndroidStudioProjects/TVFILMS/tv/src/main/java/com/pavlo/tvfilms/core/network/SseClient.kt). Use Kotlin `callbackFlow` to stream events to ViewModels.

---

## 🍿 Media3 ExoPlayer Management

- Video playback is encapsulated inside [TvPlayerManager.kt](file:///Users/admin/AndroidStudioProjects/TVFILMS/tv/src/main/java/com/pavlo/tvfilms/core/player/TvPlayerManager.kt).
- **Features**: HLS stream playback, audio track switching, subtitle track selection, speed adjustment, and position tracking.
- **Lifecycle Rule**: `TvPlayerManager.release()` **MUST** be called when player screens are disposed or activity is stopped.

---

## ⚙️ Build, Test, & Execution Commands

Run Gradle commands using the wrapper script `./gradlew`:

- **Assemble Debug APK**:
  ```bash
  ./gradlew :tv:assembleDebug
  ```
- **Assemble Release APK**:
  ```bash
  ./gradlew :tv:assembleRelease
  ```
- **Run Unit Tests**:
  ```bash
  ./gradlew :tv:testDebugUnitTest
  ```
- **Clean Build**:
  ```bash
  ./gradlew clean
  ```
- **Install on Android TV Device via ADB**:
  ```bash
  adb connect <TV_IP_ADDRESS>:5555
  adb install tv/build/outputs/apk/debug/tv-debug.apk
  ```

---

## 🤖 Instructions & Rules for AI Agents

When implementing features, fixing bugs, or refactoring code:

1. **Maintain Architectural Boundaries**:
   - Do not leak Retrofit DTOs into the Presentation layer; map DTOs to Domain models in Repositories.
   - Keep ViewModels decoupled from Android UI views; exposure state strictly using immutable `StateFlow<UiState>`.
2. **Follow Existing Conventions**:
   - Preserve existing Kotlin idioms, package naming, and state management patterns.
   - Write clear, concise code with comments explaining non-trivial logic (e.g. DPAD key interceptors, SSE flow handling).
3. **Never Edit Files via Shell Scripts**:
   - Use built-in IDE file editing tools (`write_file`, `replace_file_content`, `multi_replace_file_content`).
4. **Build & Verify Before Completion**:
   - Always run `./gradlew :tv:assembleDebug` to verify that code compiles cleanly without errors.
