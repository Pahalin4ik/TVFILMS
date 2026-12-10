# TVFILMS

Нативний Android TV-застосунок для перегляду каталогу фільмів, серіалів, мультфільмів та аніме. Інтерфейс побудований на Jetpack Compose for TV з повною DPAD-навігацією і адаптований для режиму 10-foot UI.

Клієнт отримує каталог і метадані через публічний TMDB API, а джерела відео та озвучення знаходить безпосередньо в застосунку.

## Можливості

- Головна, фільми, серіали, мультфільми та аніме
- Пошук фільмів і серіалів
- Деталі, сезони, серії, рейтинги та рекомендації
- Продовження перегляду з збереженням позиції
- Нативний пошук стрімів та озвучень з дедуплікацією джерел
- Відтворення HLS через AndroidX Media3 / ExoPlayer
- Аудіодоріжки, субтитри, якість і швидкість відтворення
- Фільтрація дорослого контенту
- Персональні бали жанрів і тем
- Повна навігація пультом Android TV

## Технології

- Kotlin 2.2.10
- Gradle 9.2.1 та Android Gradle Plugin 9.2.1
- JDK 21
- Jetpack Compose for TV
- AndroidX TV Foundation і TV Material 3
- MVVM і Clean Architecture
- Manual DI через `AppContainer`
- Kotlin Coroutines і `StateFlow`
- Retrofit, OkHttp та kotlinx.serialization
- AndroidX Media3 / ExoPlayer
- Coil
- DataStore Preferences

## Мінімальні вимоги

- Android 6.0 (API 23) або новіша версія
- `compileSdk` / `targetSdk`: 36
- Android TV пристрій або Android TV Emulator
- JDK 21
- Android Studio з підтримкою Android SDK 36

## Швидкий старт

### Збірка debug-версії

```bash
./gradlew :tv:assembleDebug
```

APK буде створено в:

```text
tv/build/outputs/apk/debug/tv-debug.apk
```

### Збірка release-версії

```bash
./gradlew :tv:assembleRelease
```

### Встановлення через ADB

```bash
adb connect <TV_IP_ADDRESS>:5555
adb install -r tv/build/outputs/apk/debug/tv-debug.apk
```

Запустити застосунок на підключеному пристрої можна через launcher або командою:

```bash
adb shell am start -n com.pavlo.tvfilms/.MainActivity
```

## Перевірка проєкту

```bash
# Unit-тести
./gradlew :tv:testDebugUnitTest

# Debug-сбірка
./gradlew :tv:assembleDebug

# Повне очищення
./gradlew clean
```

Для Android-змін мінімальна перевірка — успішна збірка `:tv:assembleDebug`.

## Структура проєкту

```text
TVFILMS/
├── tv/                             # Єдиний Android TV-модуль
│   └── src/main/java/com/pavlo/tvfilms/
│       ├── core/
│       │   ├── network/            # HTTP, SSE-клієнт і мережеві утиліти
│       │   ├── player/             # TvPlayerManager і Media3
│       │   ├── provider/           # Нативні провайдери та пошук стрімів
│       │   ├── storage/            # DataStore Preferences
│       │   └── ui/                 # Зображення й спільні UI-утиліти
│       ├── data/
│       │   ├── remote/             # Retrofit API і DTO
│       │   └── repository/         # Реалізація репозиторіїв
│       ├── di/                     # AppContainer
│       ├── domain/
│       │   ├── model/              # Доменні моделі
│       │   └── repository/         # Інтерфейси репозиторіїв
│       ├── presentation/
│       │   ├── components/         # MediaCard, MediaRow та компоненти TV UI
│       │   ├── details/            # Екран деталей і ViewModel
│       │   ├── home/               # Головний каталог і ViewModel
│       │   ├── navigation/         # Маршрути
│       │   ├── player/             # Екран плеєра й керування
│       │   ├── search/             # Пошук
│       │   └── settings/           # Налаштування
│       └── ui/theme/               # Тема, кольори та типографіка
├── openapi.json                    # Локальна схема API-контрактів
├── gradle/libs.versions.toml       # Каталог версій залежностей
└── build.gradle.kts                # Налаштування кореневого build
```

## Архітектура

Потік даних проєкту:

```text
Retrofit DTO → CatalogRepositoryImpl → Domain Model
→ ViewModel / StateFlow → Compose for TV
```

Retrofit DTO не передаються у Presentation-слой. Нові singleton-залежності реєструються в `AppContainer`. Екрани взаємодіють через immutable `UiState` та корутини.

Основні мережеві контракти описані в `openapi.json`. Кожен користувач розміщує власний сумісний API-сервер і задає його HTTPS-адресу в розділі «Налаштування». Адреса зберігається локально у DataStore Preferences.

Параметри дорослого контенту узгоджені за контрактом:

- `feed` → `includeAdult`
- пошук і рекомендації → `adult`

## Локальний стан

Застосунок зберігає дані локально через DataStore Preferences:

- прогрес перегляду
- останній перегляд
- обрана мовна перевага субтитрів
- перемикач дорослого контенту
- бали жанрів і тематичних тегів

SQLite та довготривалий дисковий кеш медіа-контенту не використовуються. Дані каталогу тримаються у легких in-memory кешах із обмеженим TTL/LRU.

## Навігація та TV UX

- Розділи верхньої навігації: Головна, Фільми, Серіали, Мультфільми, Аніме
- Пошук і налаштування доступні з шапки застосунку
- Усі кнопки та картки мають DPAD-фокус
- Активна вкладка зберігається при поверненні з деталей або налаштувань
- Для плеєра передбачено керування відтворенням у 10-foot інтерфейсі
- Компоненти використовують `androidx.tv.foundation` та `androidx.tv.material3`

## Відтворення й джерела

Нативний пошук джерел реалізовано через `NativeStreamAggregator`. Провайдери використовують обмежену конкурентність і повертають потоки в процесі пошуку, а не очікують готовий кадр в UI.

Джерела дедуплікуються за повним ключем і впорядковуються з урахуванням:

- провайдера і balancer
- озвучки або студії
- сезону й епізоду
- якості
- типу аудіо і tracks
- повного набору HTTP headers

При виході з деталей, зміни сезону або епізоду та закритті плеєра активні мережеві jobs скасовуються. `TvPlayerManager.release()` обов'язково викликається при диспозі плеєра.

## Відповідальне використання

Додаток є клієнтом контентних каталогів і здійснює власний пошук стрімінгових джерел. Користувач несе відповідальність за дотримання авторських прав і правових обмежень у своєму регіоні.
