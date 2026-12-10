# AGENTS.md — TVFILMS

## Огляд

TVFILMS — нативний Android TV застосунок для каталогу, пошуку, перегляду і відтворення фільмів/серіалів. Основні вимоги: DPAD, 10-foot UI, мінімум RAM і мережевого навантаження.

- Kotlin `2.2.10`, Gradle/AGP `9.2.1`, JDK 21.
- Android: `compileSdk=36`, `minSdk=23`, `targetSdk=36`.
- Jetpack Compose for TV; архітектура Clean Architecture + MVVM.
- Manual DI через `AppContainer`; Hilt/Koin немає.
- Пакет: `com.pavlo.tvfilms`.

## Модулі та розподіл обов'язків

- `:tv` — єдиний Gradle-модуль Android TV.
- Backend/Hono-директорія у workspace відсутня. Серверні source-файли не входять до репозиторію.
- Кожен користувач хостить власний API; його HTTPS base URL зберігається в DataStore
  та задається у Settings.
- `openapi.json` — локальна схема контрактів TMDB API для клієнта.
- Бекенд/API відповідає за TMDB-каталог, фіди, пошук, деталі, сезони та рекомендації.
- Клієнт самостійно робить нативний пошук джерел та озвучок, парсинг стрімів і плеєр:
  джерела/балансери, subtitles/audio, прогрес перегляду, останній перегляд,
  статистику жанрів/тем і налаштування.

## Ключові файли

- Entry/navigation:
  - `tv/src/main/java/com/pavlo/tvfilms/MainActivity.kt`
  - `presentation/navigation/Screen.kt`
- Екрани та ViewModel:
  - `presentation/home/HomeScreen.kt`, `HomeViewModel.kt`, `HomeUiState.kt`
  - `presentation/details/DetailsScreen.kt`, `DetailsViewModel.kt`, `DetailsUiState.kt`
  - `presentation/search/SearchScreen.kt`, `SearchViewModel.kt`
  - `presentation/player/PlayerScreen.kt`, `PlayerViewModel.kt`, `PlayerUiState.kt`, `PlayerControls.kt`
  - `presentation/settings/SettingsScreen.kt`
- UI-компоненти:
  - `presentation/components/MediaCard.kt`, `MediaRow.kt`
- Network/data:
  - `data/remote/TmdbApi.kt`
  - `data/remote/dto/CatalogDto.kt`, `StreamEventDto.kt`
  - `data/repository/CatalogRepositoryImpl.kt`
  - `domain/repository/CatalogRepository.kt`
- Domain-моделі:
  - `domain/model/MediaModels.kt`, `ContinueWatchingItem.kt`, `MediaSearchQuery.kt`
- Shared HTTP/player/storage:
  - `di/AppContainer.kt` — singleton-контейнер, спільний `OkHttpClient`
  - `core/network/SseClient.kt` — callbackFlow wrapper і кеш деталей
  - `core/network/NativeCommentsScraper.kt`
  - `core/player/TvPlayerManager.kt` — Media3/ExoPlayer HLS, tracks, release
  - `core/storage/AppPreferences.kt` — DataStore Preferences
- Нативні джерела:
  - `core/provider/NativeStreamAggregator.kt`
  - `core/provider/MediaProvider.kt`
  - `core/provider/PlayerJsExtractor.kt`
  - `core/provider/StreamBalancer.kt`
  - `core/provider/providers/*.kt`

## API-контракти

Основні методи `TmdbApi` і відповідні ендпоінти API:

- `GET feed/{section}`: sections `home|movies|series|cartoons|anime`;
  query `favGenres`, `favTags`, `includeAdult`, `language`.
  Відповідь: `FeedResponseDto(rows: List<FeedRowDto>)`.
- `POST home`: `HomeRequestDto(watchedIds, tab, adult)`;
  legacy/alternate контракт повертає `HomeResponseDto(shelves)`.
- `GET search`: query `q`, `type=all|movie|tv`, `page`, `adult`.
- `GET details/{type}/{id}`: `type=movie|tv`, TMDB ID.
- `GET tv/{id}/seasons/{season}`: список епізодів сезону.
- `GET recommendations/{type}/{id}`:
  query `page`, `language`, `adult`; коди типу `movie|tv`.

Інваріанти:
- DTO мають бути `@Serializable`; Retrofit DTO не протікають у Presentation.
- DTO мапляться у domain-моделі в `CatalogRepositoryImpl`.
- Для adult-фільтрації ім'я параметра різниться: feed використовує `includeAdult`,
  пошук/рекомендації в поточному Retrofit-клієнті використовують `adult`.
- `adultContentEnabled` у `AppPreferences` є єдиним джерелом правди про 18+.
  Не вводити друге сховище/override цього стану. Передача в REST суворо узгоджена:
  `feed` → `includeAdult`, пошук і рекомендації → `adult`; нові назви параметрів
  визначати лише після перевірки `TmdbApi` і `openapi.json`.
- Рядки `MediaCard`/`MediaRow` мають передавати коректний `mediaType`.
- `runtime` є в деталях і епізодах і може бути `null`.
- У стрімах зберігати `Referer`, `Origin`, `User-Agent` там, де вони потрібні;
  реалізація headers знаходиться переважно в `PlayerJsExtractor.kt`.
- Нативні джерела мають діяти як вузли потоку — не очікувати готовий кадр у UI.

Повний контракт `/feed`, `/home`, `/search`, `/details`, `/tv`, `/recommendations`
є у `openapi.json`.

## Локальний стан і кеш

- `AppPreferences` на DataStore Preferences зберігає:
  прогрес `continueWatching`, `subtitlePreference`, перемикач `adultContentEnabled`,
  `lastWatched`, жанрові/тематичні бали.
- `Adult=18+` миттєво змінює параметри запитів у фіді/пошуку/рекомендаціях.
- Genre/tags: +1 за відкриття картки/деталей, +3 за старт перегляду,
  +5 за перегляд >90%, зі старінням балів у сховищі.
- `HomeViewModel` тримає LinkedHashMap до 4 розділів, TTL 10 хвилин.
  Ключ включає section, adult, favGenres, favTags і останній перегляд.
  Повторне перемикання не має робити мережевий запит; новий запит — при cache miss,
  TTL, або зміні параметрів. На старті завантажується лише поточна вкладка.
- `SearchViewModel` тримає помірний in-memory LRU кеш пошуку.
- `SseClient.detailsCache` є легким LRU-кешем деталей (`LruCache`, 20 записів).
  Він кешує лише наявні доменні деталі для нативного пошуку стрімів і ключується
  повним/чистим TMDB ID. Не прив'язувати цей кеш назавжди до одного стану
  `continueWatching`; не зберігати тут поточний прогрес як частину деталей і не
  розширювати кеш подіями/повними списками джерел поза потребою RAM.
- SQLite і довготривалий дисковий кеш медіа-контенту не використовуються.

## Android TV/UI і D-Pad

- Використовувати `androidx.tv.material3.*` та `androidx.tv.foundation.*`,
  а не стандартні mobile Material-компоненти, де є TV-аналог.
- Усі інтерактивні елементи мають DPAD-фокус: `focusable`, `onFocusChanged`,
  `FocusRequester`, `onPreviewKeyEvent`/DPAD handlers.
- Порядок фокусу шапки: `Головна | Фільми | Серіали | Мультфільми | Аніме |
  Пошук | Налаштування`.
- Обрана вкладка є стартовою точкою фокусу після входу та перемикання;
  повернення з налаштувань/деталей не має скидати активну вкладку.
- Фокусні індикатори: суцільна рамка/фон, 10-foot розміри.
- Заборонено: тяжкі анімації, blur, glow, тіні, scale-анімації карток,
  додаткові анімації чи великі зображення поза розумним розміром.
- `DetailsScreen` використовує локальні Compose-кластери `BringIntoView`.
  Для полів/серій не видаляти `NoBringIntoViewSpec` і `DefaultBringIntoViewSpec`
  без перевірки прокрутки та DPAD.

## Стріми, плеєр і lifecycle

- Нативний пошук стрімів використовує `NativeStreamAggregator`.
- Максимальна конкурентність provider-пошуку: `Semaphore(3)`.
- Джерела дедуплікуються за повним `SourceKey`, потім сортуються за balancer,
  season/episode, voice/studio/provider/url.
- Пріоритетне групування та впорядкування варіантів базується на балансері
  (`Ashdi`, `Tortuga`, `Wormhole`, `HDVBua`, `BambooUA`, `MoonAnime` та інші)
  і далі враховує озвучку/серію, а не вибудовує джерела лише за сайтом-провайдером.
- Повний ключ дедуплікації має зберігати провайдера, джерело, balancer, озвучку,
  студію, audio tracks, quality/type, season/episode та HTTP headers.
  Не видаляти/об'єднувати джерела так, щоб пропали `Referer`, `Origin`, `User-Agent`
  або було втрачено прив'язку до провайдера й конкретного джерела.
- Не видаляйте дедуплікацію, провайдерське групування і фільтрацію HTTP URL.
- Скасувати stream/comments/recommendation jobs при виході або зміні запиту.
- `TvPlayerManager.release()` обов'язково викликається при виході/диспозі плеєра.
- `PlayerViewModel` скасовує active SSE, debounce, progress і menu jobs перед release.
- Не запускайте пошук усіх provider одночасно поза семафором і не обрізайте
  headers у `StreamSourceDto`.

## Архітектурні правила змін

- DTO -> Repository -> Domain -> ViewModel -> Compose UI.
- Не передавайте Retrofit DTO у UI.
- ViewModels expose immutable `StateFlow<UiState>`; не створювати Android-залежні UI state.
- Нові dependency/singleton реєструвати в `AppContainer` через `by lazy`.
- Нові екрани додавати у `Screen.kt` і стек `MainActivity`.
- Використовувати існуючі coroutine jobs і скасування старих запитів.
- Зберігати легкий in-memory state; не додавати SQLite/WebView/диск-кеш.
- Оформлення UI та кодові рядки переважно українською в доменному контексті.
- Коментарі лаконічні і пояснюють нетривіальну D-Pad/network/lifecycle логіку.

## Збірка та перевірка

```bash
./gradlew :tv:assembleDebug
./gradlew :tv:testDebugUnitTest
./gradlew :tv:assembleRelease
./gradlew clean
adb connect <TV_IP_ADDRESS>:5555
adb install tv/build/outputs/apk/debug/tv-debug.apk
```

Для Android змін мінімальна перевірка — успішний `:tv:assembleDebug`.
Backend-тестового workflow у workspace немає; окремого package/runner для бекенду немає.

## Типові пастки

- Не додавати одночасне завантаження всіх 5 вкладок Home.
- Не обирати всі елементи кешу як відносні до поточного `continueWatching`;
  кеш має ключ і окремий TTL.
- Не видаляти `CancelStreams` при виході з Details або змінах сезону/епізоду.
- Не змінювати формат `MediaItem.id`: він може використовувати чистий TMDB ID у картках
  і потребує нормалізації префіксів `tv_`/`movie_` у Details.
- Не відправляти різні назви adult-параметра (`includeAdult`/`include_adult`/`adult`)
  як взаємозамінні поза API-контрактом.
- Не ламати D-Pad фокус при повороті callback `onClick` та `onFocusChanged`.
- Не знижувати буфер/track-логіку плеєра для економії RAM без перевірки HLS playback.

## Чекліст перед завершенням задачі

- Не чіпати зайві файли поза конкретною задачею.
- При зміні API-контракту звірити `TmdbApi.kt` і `openapi.json`; не вигадувати параметри.
- Для Android-коду прогнати `./gradlew :tv:assembleDebug`.
- У звіті розділяти виконані зміни і припущення/речі, які не вдалося перевірити.
