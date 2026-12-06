# TVFILMS (UA Films for Android TV) 📺🎬

**TVFILMS** is a modern, native Android TV application for browsing and streaming movies and TV series. Built entirely with **Jetpack Compose for TV** and **Kotlin**, it offers a smooth, DPAD-friendly 10-foot user interface, real-time video stream discovery via Server-Sent Events (SSE), and high-performance playback powered by AndroidX Media3 ExoPlayer.

---

## ✨ Features

- 📺 **Native Android TV UI**: Designed specifically for TV screens with full DPAD remote control navigation, focus animations, and 10-foot experience using **Compose for TV** (`androidx.tv.material3`).
- 🎬 **Catalog & Search**: Explore trending, popular, and categorized movies and TV series with real-time search support.
- 📡 **Real-Time Stream Discovery (SSE)**: Fetches video providers and streaming links asynchronously using Server-Sent Events without blocking the UI.
- 🍿 **Continue Watching ("Продовжити перегляд")**: Automatically saves playback progress and lets users resume watching right from the home screen shelf.
- ⏯️ **Feature-Packed Player (Media3 ExoPlayer)**:
  - HLS stream playback support.
  - Quality selection & custom audio track switching.
  - Subtitle preference & track selection.
  - Playback speed control.
  - Season & episode quick-switcher for TV series.
- 🔑 **API Key & Rate Limit Management**: DataStore-backed API key configuration to bypass public API rate limits (10 requests/minute default).

---

## 🛠 Tech Stack & Dependencies

- **Language**: 100% [Kotlin](https://kotlinlang.org/)
- **UI Framework**: [Jetpack Compose for TV](https://developer.android.com/jetpack/androidx/releases/tv) (`androidx.tv.material3`, `androidx.tv.foundation`), Compose Navigation
- **Architecture**: Clean Architecture / MVVM pattern with custom dependency injection (`AppContainer`)
- **Media Engine**: [AndroidX Media3](https://developer.android.com/guide/topics/media/media3) (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui`)
- **Networking**: [Retrofit 2](https://square.github.io/retrofit/), [OkHttp 4](https://square.github.io/okhttp/), OkHttp SSE (EventSource)
- **Serialization**: `kotlinx.serialization.json`
- **Local Storage**: [Jetpack DataStore Preferences](https://developer.android.com/topic/libraries/architecture/datastore)
- **Image Loading**: [Coil Compose](https://coil-kt.github.io/coil/)
- **Asynchronous Flow**: Kotlin Coroutines & `StateFlow` / `CallbackFlow`

---

## 📂 Project Structure

```
TVFILMS/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/
│   └── libs.versions.toml             # Version catalog
└── tv/                                # Main Android TV application module
    └── src/main/java/com/pavlo/tvfilms/
        ├── UaFilmsApplication.kt      # Application class initializing AppContainer
        ├── MainActivity.kt            # Main TV Activity managing screens & backstack
        ├── core/                      # Core infrastructure
        │   ├── network/               # Auth interceptor, SSE client, HTTP setup
        │   ├── player/                # TvPlayerManager (ExoPlayer management)
        │   ├── storage/               # AppPreferences (DataStore implementation)
        │   └── ui/                    # Coil image loader setup
        ├── data/                      # Data layer
        │   ├── remote/                # Retrofit API interface & DTO models
        │   └── repository/            # Catalog repository implementation
        ├── di/                        # AppContainer for manual dependency injection
        ├── domain/                    # Domain layer
        │   ├── model/                 # Core domain models (Media, ContinueWatchingItem)
        │   └── repository/            # Catalog repository contract
        ├── presentation/              # UI layer (Compose TV Screens & ViewModels)
        │   ├── components/            # Reusable TV cards, rows, and buttons
        │   ├── details/               # Movie/Series Details screen
        │   ├── home/                  # Home catalog screen
        │   ├── navigation/            # Screen navigation definitions
        │   ├── player/                # Media player screen & TV overlay controls
        │   ├── search/                # Search screen
        │   └── settings/              # API Key settings dialog
        └── ui/theme/                  # TV Theme, Typography, and Colors
```

---

## 🚀 Getting Started

### Prerequisites

- **Android Studio**: Ladybug (2024.2.1+) or newer.
- **JDK**: Version 21.
- **SDK Build Tools**: `compileSdk = 36`, `minSdk = 23` (Android 6.0+).
- **Target Device**: Android TV device or Android TV Emulator.

### Building & Running

1. **Clone the Repository**:
   ```bash
   git clone https://github.com/your-username/TVFILMS.git
   cd TVFILMS
   ```

2. **Build the Debug APK**:
   ```bash
   ./gradlew :tv:assembleDebug
   ```

3. **Install on Android TV Device via ADB**:
   ```bash
   adb connect <YOUR_TV_IP_ADDRESS>:5555
   adb install tv/build/outputs/apk/debug/tv-debug.apk
   ```

---

## 📄 License

This project is created for educational and personal use.
