# Сериалы в kwbooktrack (ручное добавление) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Третья вкладка библиотеки — «Сериалы»: ручное добавление сериала, карточка как у фильма плюс число сезонов/эпизодов и раскрывающийся список эпизодов по сезонам, прогресс «остановился на сезоне N, эпизоде M», календарь и статистика по просмотренным эпизодам, счётчики в «Информации о библиотеке», сериалы в zip-бэкапе и в Tellico-экспорте.

**Часть 1 из 2.** Поиск сериалов через внешние API в этот план **не входит** — он в `docs/superpowers/plans/2026-12-08-series-catalog-lookup.md` (вторая часть, делается в ветке `kwbooktrack-isbn-lookup`).

**Architecture:** Сериалы живут в **той же таблице `movies`** (та же карточка, те же поля) с новой колонкой-дискриминатором `kind`. Сезоны, эпизоды и просмотры — три новые таблицы; просмотры ключуются парой `(series_id, season_number, episode_number)`, поэтому перезапись сезонов не стирает прогресс. Владелец заметок/фото/тегов/дат — пара `(media_id, media_type)`; в `MediaType` добавляется `SERIALS`. Сезоны и эпизоды в этой части вводятся **руками** в форме сериала.

**Tech Stack:** Kotlin 1.9, Jetpack Compose (Material3), Hilt, Room 2.x (KSP), kotlinx.serialization, Robolectric + JUnit4 + Truth + coroutines-test. minSdk 31, JVM 17.

**Spec:** отдельной спеки нет — требования из запроса пользователя.

## Global Constraints

- Версия БД: 14 → **15** одной миграцией `Migrate14To15` (`data/db/migration/Migrate14To15.kt`), регистрация в `data/di/DatabaseModule.kt` в `.addMigrations(...)`. `exportSchema = false`, `autoMigrations = []`, `fallbackToDestructiveMigration` **не использовать**.
- Существующие строки `movies` после миграции получают `kind = 'MOVIE'`; данные не теряются.
- Комментарии, KDoc и тексты в коде — **по-русски**; идентификаторы и имена файлов — как есть.
- Новые строки — в **обоих** `app/src/main/res/values/strings.xml` и `values-en/strings.xml`, порядок ключей совпадает.
- Тесты: JUnit4 + Robolectric (`@RunWith(RobolectricTestRunner::class)`) для БД, Truth (`com.google.common.truth.Truth.assertThat`), `kotlinx.coroutines.test.runTest`.
- Сборка/тесты: `./gradlew testDebugUnitTest` (точечно — `--tests "пакет.Класс"`). **Никогда** не запускать `--production` / `yarn build`.
- **Каждый коммит** обязан менять `versionCode` **и** `versionName` в `app/build.gradle.kts` (хук `hooks/pre-commit`, `git config core.hooksPath hooks`): `versionCode` = 142 + k, `versionName` = `"0.10.<k>"`, где `k` — номер коммита плана (1…12). Перед коммитом сверять с текущим значением в файле: если ветка уже ушла вперёд, бампать от фактического.
- **Длительность эпизода не нормализуем** — что ввёл пользователь, то и сохраняем.
- Сериалы входят в **zip-бэкап** (экспорт и импорт) и в **Tellico-экспорт** (`.tc`, коллекция `type="3"`). Импорт сериалов **из** `.tc` — вне объёма.
- Старые zip-бэкапы (без колонки `kind` в `movies.csv`, без секции `series` в `extra.json`) читаются как раньше.
- **Ручное редактирование сезонов/эпизодов удаляет просмотры удалённых пар** `(season, episode)`; перезапись сезонов без удаления (для будущего импорта из каталога) — отдельный метод с флагом.

## Review Focus

1. **Сериал без сезонов** — карточка сохраняется, показывает «0 сезонов · 0 эпизодов», прогресс не ставится и не падает. → Task 4, Task 6.
2. **Удаление сезона/эпизода в форме** — просмотры удалённых пар уходят вместе с ними, остальные сохраняются. → Task 2, Task 5.
3. **Отметка прогресса на более ранний эпизод** не снимает уже просмотренные; «текущий» = максимум по `(season, episode)`. → Task 2, Task 6.
4. **Удаление сериала** — заметки, фото, теги, даты (`media_type = 'SERIALS'`) и сезоны/эпизоды/просмотры не остаются сиротами. → Task 4.
5. **Старый zip-бэкап** (без `kind` и без секции `series`) импортируется без ошибки. → Task 11.
6. **Старый `.tc` с фильмами** продолжает читаться после добавления полей сериалов. → Task 12.
7. **Round-trip** — сериал не теряет сезоны, эпизоды и прогресс в zip-бэкапе. → Task 10, Task 11.
8. **Пустая форма** — сезон без номера и эпизод без номера не сохраняются молча: форма показывает ошибку, как у неверной даты. → Task 5.

---

## File Structure

**Новые файлы:**

| Файл | Ответственность |
|---|---|
| `data/db/entity/SeriesSeasonEntity.kt` | Таблица `series_seasons` |
| `data/db/entity/SeriesEpisodeEntity.kt` | Таблица `series_episodes` |
| `data/db/entity/EpisodeWatchEntity.kt` | Таблица `series_episode_watches` — прогресс |
| `data/db/dao/SeriesDao.kt` | Сезоны, эпизоды, просмотры |
| `data/db/migration/Migrate14To15.kt` | `movies.kind` + три новые таблицы |
| `data/repository/SeriesRepository.kt` | Сезоны/эпизоды/прогресс, `setProgress`, `pruneWatches`, удаление |
| `data/repository/SaveSeriesUseCase.kt` | Сериал + сезоны + эпизоды одной транзакцией |
| `data/stats/SeriesStatsCalculator.kt` | Агрегаты: эпизоды и минуты по месяцам/годам |
| `ui/series/SeriesSeasonsSection.kt` | Раскрывающиеся сезоны + список эпизодов с пометкой текущего |

**Изменяемые файлы:** `data/db/entity/Enums.kt`, `data/db/converter/Converters.kt`, `data/db/entity/MovieEntity.kt`, `data/db/KwBooktrackDatabase.kt`, `data/di/DatabaseModule.kt`, `data/db/dao/MovieDao.kt`, `data/repository/MovieRepository.kt`, `data/snapshot/LibrarySnapshot.kt`, `data/snapshot/KwBooktrackArchive.kt`, `data/snapshot/SnapshotBuilder.kt`, `data/snapshot/SnapshotApplier.kt`, `data/exporter/ExportZipUseCase.kt`, `data/exporter/ExportTellicoTcUseCase.kt`, `data/tellico/TellicoXmlWriter.kt`, `data/importer/ImportKwBooktrackZipUseCase.kt`, `ui/common/MediaTypeLabels.kt`, `ui/movies/MovieEditViewModel.kt`, `ui/movies/MovieEditScreen.kt`, `ui/movies/MovieDetailViewModel.kt`, `ui/movies/MovieDetailScreen.kt`, `ui/navigation/KwBooktrackNavHost.kt`, `ui/library/LibraryViewModel.kt`, `ui/library/LibraryScreen.kt`, `ui/calendar/CalendarViewModel.kt`, `ui/calendar/CalendarScreen.kt`, `ui/stats/StatisticsViewModel.kt`, `ui/stats/StatisticsScreen.kt`, `ui/about/AboutScreen.kt`, `ui/about/AboutExportViewModel.kt`, оба `strings.xml`.

---

### Task 1: Схема БД — `kind`, сезоны, эпизоды, просмотры

**Files:**
- Modify: `data/db/entity/Enums.kt`, `data/db/converter/Converters.kt`, `data/db/entity/MovieEntity.kt`, `data/db/KwBooktrackDatabase.kt`, `data/di/DatabaseModule.kt`
- Create: `data/db/entity/SeriesSeasonEntity.kt`, `data/db/entity/SeriesEpisodeEntity.kt`, `data/db/entity/EpisodeWatchEntity.kt`, `data/db/dao/SeriesDao.kt`, `data/db/migration/Migrate14To15.kt`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/db/migration/Migrate14To15Test.kt`, `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/db/dao/SeriesDaoTest.kt`

**Interfaces:**
- Produces:
  - `enum class MediaKind { MOVIE, SERIES }` (в `Enums.kt`); конвертеры `fromMediaKind`/`toMediaKind` (неизвестное значение → `MOVIE`).
  - `MovieEntity.kind: MediaKind = MediaKind.MOVIE` (`@ColumnInfo(name = "kind")`).
  - `SeriesSeasonEntity(id: Long = 0, seriesId: Long, number: Int, title: String? = null, episodesCount: Int = 0, airDate: Long? = null)` — таблица `series_seasons`, индекс по `series_id`.
  - `SeriesEpisodeEntity(id: Long = 0, seasonId: Long, seriesId: Long, number: Int, title: String? = null, originalTitle: String? = null, durationMin: Int? = null, airDate: Long? = null, description: String? = null)` — таблица `series_episodes`, индексы по `season_id` и `series_id`.
  - `EpisodeWatchEntity(seriesId: Long, seasonNumber: Int, episodeNumber: Int, watchedAt: Long)` — таблица `series_episode_watches`, **составной PK** `(series_id, season_number, episode_number)`, индекс по `watched_at`.
  - `SeriesDao`:
    - `fun observeSeasons(seriesId: Long): Flow<List<SeriesSeasonEntity>>` (ORDER BY number)
    - `fun observeEpisodes(seriesId: Long): Flow<List<SeriesEpisodeEntity>>` (ORDER BY season_id, number)
    - `fun observeWatches(seriesId: Long): Flow<List<EpisodeWatchEntity>>`
    - `fun observeAllWatches(): Flow<List<EpisodeWatchEntity>>`
    - `suspend fun getSeasons(): List<SeriesSeasonEntity>`, `suspend fun getEpisodes(): List<SeriesEpisodeEntity>`, `suspend fun getWatches(): List<EpisodeWatchEntity>`
    - `suspend fun insertSeasons(seasons: List<SeriesSeasonEntity>): List<Long>`
    - `suspend fun insertEpisodes(episodes: List<SeriesEpisodeEntity>): List<Long>`
    - `suspend fun deleteSeasons(seriesId: Long): Int` (удаляет и эпизоды этой серии)
    - `suspend fun deleteWatches(seriesId: Long): Int`
    - `suspend fun deleteWatchesNotIn(seriesId: Long, kept: List<Pair<Int, Int>>): Int`
    - `suspend fun insertWatchesIgnoring(watches: List<EpisodeWatchEntity>)` (`@Insert(onConflict = IGNORE)`)
    - `suspend fun countWatchedEpisodes(): Int`
    - `fun observeWatchedEpisodesCount(): Flow<Int>`
  - `KwBooktrackDatabase.seriesDao(): SeriesDao`, `version = 15`.

- [ ] **Step 1: Написать падающий тест миграции** `Migrate14To15Test` (по образцу `Migrate13To14Test`): собрать базу v14 (схема v9 + `Migrate9To10…Migrate13To14`), вставить фильм, применить `Migrate14To15`, открыть через `Room.databaseBuilder(...).addMigrations(Migrate14To15)` и проверить: `db.movieDao().getAll().single().kind == MediaKind.MOVIE`, `db.seriesDao().observeSeasons(1L).first()` пуст, таблицы `series_seasons`/`series_episodes`/`series_episode_watches` существуют (`SELECT name FROM sqlite_master`).

- [ ] **Step 2: Запустить тест — убедиться, что падает**

Run: `./gradlew testDebugUnitTest --tests "*Migrate14To15Test"`
Expected: FAIL (нет `Migrate14To15`/`seriesDao`).

- [ ] **Step 3: Реализовать сущности, `MediaKind`, конвертеры, колонку `kind`, `SeriesDao`, `Migrate14To15`**

`Migrate14To15`: `ALTER TABLE movies ADD COLUMN kind TEXT NOT NULL DEFAULT 'MOVIE'`; `CREATE TABLE` для трёх таблиц с индексами, имена индексов — как генерирует Room (`index_series_seasons_series_id`, `index_series_episodes_season_id`, `index_series_episodes_series_id`, `index_series_episode_watches_watched_at`). Зарегистрировать миграцию в `DatabaseModule`, добавить `provideSeriesDao`, поднять `version` до 15, добавить три сущности в `@Database(entities = [...])`.

- [ ] **Step 4: Написать тест `SeriesDaoTest`** (Robolectric + `TestDb.createInMemory()`): вставка сезона и двух эпизодов → `observeSeasons`/`observeEpisodes` отдают по порядку; `insertWatchesIgnoring` с тем же ключом дважды не создаёт дубль и **не меняет** `watchedAt` первого; `deleteSeasons` удаляет и эпизоды; `deleteWatchesNotIn` оставляет только переданные пары; `countWatchedEpisodes()` считает строки.

- [ ] **Step 5: Запустить тесты задачи**

Run: `./gradlew testDebugUnitTest --tests "*Migrate14To15Test" --tests "*SeriesDaoTest"`
Expected: PASS.

- [ ] **Step 6: Коммит** (`versionCode 143`, `versionName "0.10.1"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: схема сериалов — kind, сезоны, эпизоды, просмотры"
```

---

### Task 2: `SeriesRepository` — сезоны, эпизоды, прогресс

**Files:**
- Create: `data/repository/SeriesRepository.kt`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/repository/SeriesRepositoryTest.kt`

**Interfaces:**
- Consumes: `SeriesDao` (Task 1), `KwBooktrackDatabase`.
- Produces:
```kotlin
/** Сезон вместе со своими эпизодами — форма записи в репозиторий. */
data class SeasonWithEpisodes(
    val season: SeriesSeasonEntity,
    val episodes: List<SeriesEpisodeEntity>,
)

@Singleton
class SeriesRepository @Inject constructor(
    private val seriesDao: SeriesDao,
    private val database: KwBooktrackDatabase,
) {
    fun observeSeasons(seriesId: Long): Flow<List<SeriesSeasonEntity>>
    fun observeEpisodes(seriesId: Long): Flow<List<SeriesEpisodeEntity>>
    fun observeWatches(seriesId: Long): Flow<List<EpisodeWatchEntity>>
    fun observeAllWatches(): Flow<List<EpisodeWatchEntity>>
    fun observeWatchedEpisodesCount(): Flow<Int>
    /** Перезаписывает сезоны и эпизоды; прогресс не трогает. */
    suspend fun replaceSeasons(seriesId: Long, seasons: List<SeasonWithEpisodes>)
    /** Убирает просмотры пар, которых больше нет в наборе сезонов. */
    suspend fun pruneWatches(seriesId: Long, seasons: List<SeasonWithEpisodes>)
    /** Отмечает просмотренными все эпизоды с (season, episode) ≤ заданного. Возвращает число новых отметок. */
    suspend fun setProgress(seriesId: Long, seasonNumber: Int, episodeNumber: Int, watchedAt: Long): Int
    suspend fun clearProgress(seriesId: Long)
    suspend fun deleteForSeries(seriesId: Long)
}
```

- [ ] **Step 1: Написать падающие тесты** `SeriesRepositoryTest` (Robolectric, `TestDb`):
  - `setProgressMarksAllEpisodesUpToGiven`: S1E1–E3 и S2E1–E2; `setProgress(seriesId, 1, 2, date)` → watches S1E1, S1E2; S2 не тронут.
  - `setProgressDoesNotResetEarlierWatches`: повторный `setProgress` с более ранней датой на S1E1 не меняет `watchedAt` у S1E1 и не удаляет S1E2.
  - `setProgressBeyondLastEpisodeMarksAll`: `setProgress(seriesId, 99, 99, date)` → все 5 эпизодов.
  - `replaceSeasonsKeepsProgress`: отметить S1E2, `replaceSeasons` с новым набором (другие id) → watches на месте.
  - `pruneWatchesRemovesOnlyDeletedPairs` (Review Focus №2): после `pruneWatches` с набором без S2 → watches S2 удалены, S1 остались.
  - `clearProgressRemovesAllWatches`.

- [ ] **Step 2: Запустить — убедиться, что падает**

Run: `./gradlew testDebugUnitTest --tests "*SeriesRepositoryTest"`
Expected: FAIL (нет класса).

- [ ] **Step 3: Реализовать `SeriesRepository`** — `replaceSeasons`, `pruneWatches` и `setProgress` в `database.withTransaction { … }`; «не больше заданного» считается сравнением пар `(season.number, episode.number)` в Kotlin; вставка отметок — через `insertWatchesIgnoring`, возвращается число вставленных строк.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*SeriesRepositoryTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 144`, `versionName "0.10.2"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: репозиторий сериалов — сезоны, эпизоды и прогресс"
```

---

### Task 3: `MediaType.SERIALS` и тип-специфичные места

**Files:**
- Modify: `data/db/entity/Enums.kt`, `ui/common/MediaTypeLabels.kt`, `data/db/dao/MovieDao.kt`, `data/repository/MovieRepository.kt`, `ui/about/AboutScreen.kt`, `ui/about/AboutExportViewModel.kt`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/db/dao/MediaContentDeletionTest.kt` (дописать)

**Interfaces:**
- Produces: `MediaType.SERIALS`; `MovieDao.deleteWithContent(mediaId: Long, mediaType: String)` (вместо зашитого `'MOVIES'`); `MovieRepository.deleteById(id: Long, mediaType: MediaType = MediaType.MOVIES)`; `MediaType.mediaLabelRes` для `SERIALS`; подпись успеха экспорта `.tc` — по `exportedMediaType`.

- [ ] **Step 1: Дописать падающий тест** в `MediaContentDeletionTest`: сериал (`kind = SERIES`) с заметкой, фото, тегом и датой; `movieRepository.deleteById(id, MediaType.SERIALS)` → строк в `notes`/`photos`/`media_tags`/`media_dates` с `media_type = 'SERIALS'` не осталось, строки книги с тем же `media_id` не тронуты.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*MediaContentDeletionTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать**: `SERIALS` в enum; `when` в `mediaLabelRes`; параметризовать `deleteWithContent` и четыре `DELETE`-запроса в `MovieDao` (`:mediaType` вместо литерала `'MOVIES'`); `MovieRepository.deleteById` передаёт `mediaType.name` и читает фото по этому типу; в `AboutExportViewModel` подпись успеха `.tc` — по типу коллекции (книги/фильмы/сериалы).

- [ ] **Step 4: Собрать — компилятор покажет оставшиеся `when` по `MediaType`**

Run: `./gradlew compileDebugKotlin`
Expected: ошибки в `LibraryViewModel`, `CalendarViewModel`, `StatisticsViewModel` — добавить ветки `SERIALS` (реализация — в Task 7–9; здесь достаточно ветки, которая ведёт себя как фильмы, чтобы проект собирался).

- [ ] **Step 5: Запустить тесты задачи**

Run: `./gradlew testDebugUnitTest --tests "*MediaContentDeletionTest" --tests "*ConvertersTest"`
Expected: PASS.

- [ ] **Step 6: Коммит** (`versionCode 145`, `versionName "0.10.3"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: тип носителя SERIALS и тип-специфичное удаление контента"
```

---

### Task 4: Сохранение и удаление сериала

**Files:**
- Create: `data/repository/SaveSeriesUseCase.kt`
- Modify: `data/repository/MovieRepository.kt` (`search` получает `kind`)
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/repository/SaveSeriesUseCaseTest.kt`

**Interfaces:**
- Consumes: `SeriesRepository` (Task 2), `MovieRepository`, `MediaDateRepository`.
- Produces:
```kotlin
class SaveSeriesUseCase @Inject constructor(
    private val database: KwBooktrackDatabase,
    private val movieRepository: MovieRepository,
    private val seriesRepository: SeriesRepository,
    private val mediaDateRepository: MediaDateRepository,
) {
    /**
     * Сериал + сезоны/эпизоды + доп. даты одной транзакцией. Возвращает id или -1.
     * [pruneWatches] — убрать прогресс пар, которых больше нет в [seasons].
     */
    suspend operator fun invoke(
        series: MovieEntity,
        seasons: List<SeasonWithEpisodes>,
        dates: List<Long>,
        pruneWatches: Boolean = true,
    ): Long
}
```
  - `MovieRepository.search(query: String, extraIds: Set<Long> = emptySet(), kind: MediaKind = MediaKind.MOVIE): Flow<List<MovieEntity>>` — фильтр `AND kind = ?`.

- [ ] **Step 1: Написать падающие тесты**:
  - `savesSeriesWithSeasonsAndEpisodes` — строка в `movies` с `kind = SERIES`, 2 сезона, эпизоды на месте.
  - `savesSeriesWithoutSeasons` (Review Focus №1) — `seasons = emptyList()` → сериал сохранён, `observeSeasons` пуст.
  - `pruneRemovesWatchesOfDeletedEpisodes` (Review Focus №2) — отметить S1E1 и S2E1, сохранить без S2 → watches S2E1 удалены, S1E1 остался.
  - `pruneDisabledKeepsProgress` — `pruneWatches = false` сохраняет все отметки.
  - `deleteRemovesEverything` (Review Focus №4) — `movieRepository.deleteById(id, MediaType.SERIALS)` + `seriesRepository.deleteForSeries(id)` → нет строк в `movies`, `series_seasons`, `series_episodes`, `series_episode_watches`, `notes`/`photos`/`media_tags`/`media_dates` с типом `SERIALS`.
  - `searchFiltersByKind` — `search("", kind = SERIES)` отдаёт только сериалы.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*SaveSeriesUseCaseTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** `SaveSeriesUseCase` (вставка/обновление строки `movies`, `seriesRepository.replaceSeasons`, при `pruneWatches` — `seriesRepository.pruneWatches`, затем `mediaDateRepository.replaceFor(id, MediaType.SERIALS, dates)` — всё в `database.withTransaction`) и параметр `kind` в `MovieRepository.search`.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*SaveSeriesUseCaseTest" --tests "*MovieDaoTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 146`, `versionName "0.10.4"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: сохранение и удаление сериала с сезонами и эпизодами"
```

---

### Task 5: Ручное добавление и редактирование сериала

**Files:**
- Modify: `ui/movies/MovieEditViewModel.kt`, `ui/movies/MovieEditScreen.kt`, `ui/navigation/KwBooktrackNavHost.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/movies/SeriesEditViewModelTest.kt`

**Interfaces:**
- Consumes: `SaveSeriesUseCase` (Task 4).
- Produces:
```kotlin
data class EpisodeForm(val number: String = "", val title: String = "", val originalTitle: String = "",
    val duration: String = "", val airDate: String = "")
data class SeasonForm(val number: String = "", val title: String = "", val episodes: List<EpisodeForm> = emptyList())
```
  - `MovieEditState` получает `val seasons: List<SeasonForm> = emptyList()` и `val kind: MediaKind = MediaKind.MOVIE`.
  - `MovieEditError` получает `INVALID_SEASON` (сезон без номера / эпизод без номера / дубликат номера) — Review Focus №8.
  - `MovieEditViewModel`: `addSeason()`, `removeSeason(index)`, `setSeasonNumber(index, value)`, `setSeasonTitle(index, value)`, `addEpisode(seasonIndex)`, `removeEpisode(seasonIndex, episodeIndex)`, `setEpisodeNumber/Title/OriginalTitle/Duration/AirDate(seasonIndex, episodeIndex, value)`.
  - `kind` и id читаются из `SavedStateHandle`: `KEY_MEDIA_KIND = "kind"` (default `MOVIE`), id — из `movieId` **или** `seriesId`.
  - Маршруты: `Routes.ADD_SERIES = "series/new"`, `Routes.EDIT_SERIES = "series/{seriesId}/edit"`, `fun seriesDetail(seriesId: Long)`; оба с аргументом `kind` (default `"SERIES"`).
  - Строки: `media_type_series`, `search_hint_series`, `empty_library_series`, `cd_add_series`, `series_detail_title`, `series_seasons_title`, `action_add_season`, `action_add_episode`, `series_error_invalid_season`.

- [ ] **Step 1: Написать падающие тесты** `SeriesEditViewModelTest`:
  - `addSeasonAndEpisodeFillsState` — `addSeason()`, `addEpisode(0)`, заполнить поля → `state.seasons` содержит сезон и эпизод.
  - `saveWritesSeriesWithSeasons` — `save()` создаёт строку `kind = SERIES` и сезоны в БД.
  - `saveWithoutSeasonsStillWorks` (Review Focus №1).
  - `saveRejectsEpisodeWithoutNumber` (Review Focus №8) — `error == INVALID_SEASON`, запись не создаётся.
  - `saveRejectsDuplicateEpisodeNumbers`.
  - `editingSeriesLoadsSeasons` — при открытии существующего сериала форма заполнена его сезонами и эпизодами.
  - `savePrunesWatchesOfRemovedEpisodes` (Review Focus №2).

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*SeriesEditViewModelTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** ветку `SERIES` в `MovieEditViewModel` (загрузка сезонов, форма, валидация, сохранение через `SaveSeriesUseCase`), секцию «Сезоны и эпизоды» в `MovieEditScreen`, маршруты в `KwBooktrackNavHost`, строки в обоих `strings.xml`.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*SeriesEditViewModelTest" --tests "*MovieEdit*"`
Expected: PASS (старые тесты формы фильма не сломаны).

- [ ] **Step 5: Коммит** (`versionCode 147`, `versionName "0.10.5"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: ручное добавление и редактирование сериала с сезонами"
```

---

### Task 6: Карточка сериала — сезоны, эпизоды, прогресс

**Files:**
- Create: `ui/series/SeriesSeasonsSection.kt`
- Modify: `ui/movies/MovieDetailViewModel.kt`, `ui/movies/MovieDetailScreen.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/movies/SeriesDetailViewModelTest.kt`

**Interfaces:**
- Consumes: `SeriesRepository` (Task 2).
- Produces:
```kotlin
data class SeriesEpisodeUi(val number: Int, val title: String?, val originalTitle: String?,
    val durationMin: Int?, val watched: Boolean, val isCurrent: Boolean)
data class SeriesSeasonUi(val number: Int, val title: String?, val episodes: List<SeriesEpisodeUi>,
    val watchedCount: Int)
data class SeriesProgressUi(val seasonsCount: Int, val episodesCount: Int, val watchedCount: Int,
    val currentSeason: Int?, val currentEpisode: Int?)
```
  - `MovieDetailUiState` получает `seriesProgress: SeriesProgressUi? = null` и `seasons: List<SeriesSeasonUi> = emptyList()`.
  - `MovieDetailViewModel.setProgress(seasonNumber: Int, episodeNumber: Int)` и `clearProgress()` — активны только при `kind == SERIES`; для сериала все обращения к заметкам/фото/тегам/датам идут с `MediaType.SERIALS`.

- [ ] **Step 1: Написать падающие тесты**:
  - `stateListsSeasonsWithWatchedFlags` — 2 сезона, прогресс S1E2 → у S1 `watchedCount == 2`, эпизод 2 `isCurrent == true`, эпизод 1 `watched == true`.
  - `setProgressMarksAndUpdatesCurrent` — `setProgress(2, 1)` → `currentSeason == 2`, `currentEpisode == 1`.
  - `setProgressBackwardsKeepsWatches` (Review Focus №3).
  - `clearProgressResets`.
  - `seriesWithoutEpisodesShowsZero` (Review Focus №1) — `setProgress` не падает.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*SeriesDetailViewModelTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** состояние и действия в `MovieDetailViewModel`; `SeriesSeasonsSection` — карточка «N сезонов · M эпизодов», по каждому сезону раскрывающийся заголовок (тап — expand/collapse), внутри список эпизодов: номер, название, длительность (`formatDuration`), у просмотренных — `Icons.Filled.Check`, у текущего — фон `MaterialTheme.colorScheme.secondaryContainer` и подпись «здесь остановился»; тап по эпизоду → `setProgress`; кнопка «Сбросить прогресс» → `clearProgress()`.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*SeriesDetailViewModelTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 148`, `versionName "0.10.6"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: карточка сериала — сезоны, эпизоды и отметка прогресса"
```

---

### Task 7: Вкладка «Сериалы» в списке библиотеки

**Files:**
- Modify: `ui/library/LibraryViewModel.kt`, `ui/library/LibraryScreen.kt`, `ui/navigation/KwBooktrackNavHost.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/library/LibrarySeriesTest.kt`

**Interfaces:**
- Consumes: `MovieRepository.search(kind = …)` (Task 4), `SeriesRepository.observeAllWatches()` (Task 2).
- Produces: `enum class SeriesFilterType { ALL, WATCHING, WATCHED, UNWATCHED }` (`labelRes`); `LibraryItem.Series(movie: MovieEntity, watchedEpisodes: Int, totalEpisodes: Int, currentSeason: Int?, currentEpisode: Int?)`; `LibraryFilterState.seriesType`, `setSeriesFilter`, `currentSeriesFilter`.

- [ ] **Step 1: Написать падающие тесты**: `seriesTabListsOnlySeries`; `seriesItemCarriesProgress` (S2E5, 12 из 62); `watchingFilterKeepsStartedSeries`; `unwatchedFilterKeepsSeriesWithoutProgress`; `periodFiltersByWatchDates`.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*LibrarySeriesTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** ветку `SERIALS` в `LibraryViewModel.load`, фильтр, `LibraryItem.Series`, карточки списка/плитки с «S2E5 · 12/62» и полосой прогресса, переходы в `KwBooktrackNavHost`.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*LibrarySeriesTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 149`, `versionName "0.10.7"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: вкладка «Сериалы» в списке библиотеки с прогрессом"
```

---

### Task 8: Календарь — обложки сериалов и число эпизодов

**Files:**
- Modify: `ui/calendar/CalendarViewModel.kt`, `ui/calendar/CalendarScreen.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/calendar/CalendarSeriesTest.kt`

**Interfaces:**
- Consumes: `SeriesRepository.observeAllWatches()`.
- Produces: `CalendarDay.episodes: Int = 0`; ветка `SERIALS` в `buildStateForMonth`; в режиме `VALUE` для сериалов показывается число эпизодов.

- [ ] **Step 1: Написать падающие тесты**: `dayCountsWatchedEpisodes`; `dayWithoutWatchesIsEmpty`; `episodesSummedPerDay`.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*CalendarSeriesTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** ветку сериалов и рендер значения (`calendar_title_series`, `calendar_prompt_series`).

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*CalendarSeriesTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 150`, `versionName "0.10.8"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: календарь сериалов — обложки и число просмотренных эпизодов"
```

---

### Task 9: Статистика сериалов и «Информация о библиотеке»

**Files:**
- Create: `data/stats/SeriesStatsCalculator.kt`
- Modify: `ui/stats/StatisticsViewModel.kt`, `ui/stats/StatisticsScreen.kt`, `ui/about/AboutScreen.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/stats/SeriesStatsCalculatorTest.kt`

**Interfaces:**
- Produces:
```kotlin
data class SeriesStats(val totalEpisodes: Int = 0, val totalMinutes: Int = 0,
    val monthlyWatched: List<MonthlyBooks> = emptyList(), val monthlyMinutes: List<MonthlyPages> = emptyList(),
    val yearlyWatched: List<YearlyBooks> = emptyList(), val yearlyMinutes: List<YearlyPages> = emptyList(),
    val minYear: Int = 0, val maxYear: Int = 0)
object SeriesStatsCalculator {
    fun compute(watches: List<EpisodeWatchEntity>, episodes: List<SeriesEpisodeEntity>): SeriesStats
}
```
  - `StatisticsData.Series(stats: SeriesStats)`; ветка `SERIALS` в `StatisticsViewModel.stats`; `AboutInfo.totalSeries`, `AboutInfo.watchedEpisodes`; строки `about_total_series`, `about_watched_episodes`.

- [ ] **Step 1: Написать падающие тесты** `SeriesStatsCalculatorTest`: `countsEpisodesAndMinutesByMonth`; `episodeWithoutDurationCountsWithoutMinutes`; `emptyWatchesGivesZeroStats`.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*SeriesStatsCalculatorTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** калькулятор, ветку в `StatisticsViewModel`, рендер в `StatisticsScreen`, счётчики в `AboutViewModel`/`AboutScreen`.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*SeriesStatsCalculatorTest"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 151`, `versionName "0.10.9"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: статистика сериалов и счётчики в информации о библиотеке"
```

---

### Task 10: Сериалы в zip-бэкапе — экспорт

**Files:**
- Modify: `data/snapshot/LibrarySnapshot.kt`, `data/snapshot/KwBooktrackArchive.kt`, `data/snapshot/SnapshotBuilder.kt`, `data/exporter/ExportZipUseCase.kt`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/exporter/ExportZipSeriesTest.kt`

**Interfaces:**
- Produces:
```kotlin
// LibrarySnapshot.kt
data class SeasonSnapshot(val number: Int, val title: String? = null, val episodesCount: Int = 0,
    val airDate: Long? = null, val episodes: List<EpisodeSnapshot> = emptyList())
data class EpisodeSnapshot(val number: Int, val title: String? = null, val originalTitle: String? = null,
    val durationMin: Int? = null, val airDate: Long? = null, val description: String? = null)
data class WatchSnapshot(val seasonNumber: Int, val episodeNumber: Int, val watchedAt: Long)
data class SeriesSnapshot(val series: MovieEntity, val dates: List<Long> = emptyList(),
    val notes: List<NoteSnapshot> = emptyList(), val tags: List<String> = emptyList(),
    val photos: List<PhotoSnapshot> = emptyList(), val extraFields: Map<String, ExtraField> = emptyMap(),
    val seasons: List<SeasonSnapshot> = emptyList(), val watches: List<WatchSnapshot> = emptyList())

// KwBooktrackArchive.kt
@Serializable data class SeriesExtras(val dates: List<Long> = emptyList(), val notes: List<NoteJson> = emptyList(),
    val tags: List<String> = emptyList(), val photos: List<PhotoJson> = emptyList(),
    val extraFields: Map<String, ExtraField> = emptyMap(),
    val seasons: List<SeasonJson> = emptyList(), val watches: List<WatchJson> = emptyList())
@Serializable data class SeasonJson(val number: Int, val title: String? = null, val episodesCount: Int = 0,
    val airDate: Long? = null, val episodes: List<EpisodeJson> = emptyList())
@Serializable data class EpisodeJson(val number: Int, val title: String? = null, val originalTitle: String? = null,
    val durationMin: Int? = null, val airDate: Long? = null, val description: String? = null)
@Serializable data class WatchJson(val seasonNumber: Int, val episodeNumber: Int, val watchedAt: Long = 0L)
```
  - `ExtraArchive` получает `val series: Map<String, SeriesExtras> = emptyMap()`; `ExportCounts` — `val series: Int = 0`, `val episodeWatches: Int = 0` (значения по умолчанию — чтобы старые бэкапы читались).
  - `SnapshotBuilder.buildSeries(): List<SeriesSnapshot>` — строки `movies` с `kind = SERIES`, заметки/фото/теги/даты по `MediaType.SERIALS`; `namePhotos` принимает третий список.
  - `MOVIES_HEADER` дополняется **последней** колонкой `kind`; сериалы пишутся в тот же `movies.csv`, их секция в `extra.json` — `series`.

- [ ] **Step 1: Написать падающие тесты**: `archiveContainsSeriesRowWithKind`; `extraJsonHasSeriesSectionWithSeasonsAndWatches`; `manifestCountsSeriesAndWatches`; `moviesCsvStillContainsFilms`; `episodeDurationSurvivesRoundTrip`.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*ExportZipSeriesTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** снимок сериалов, секцию `series` в `extra.json`, колонку `kind` в `movies.csv`, счётчики манифеста.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*ExportZipSeriesTest" --tests "*ExportZip*" --tests "*ImportKwBooktrackZip*"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 152`, `versionName "0.10.10"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: сериалы в zip-бэкапе — сезоны, эпизоды и прогресс"
```

---

### Task 11: Сериалы в zip-бэкапе — импорт

**Files:**
- Modify: `data/snapshot/SnapshotApplier.kt`, `data/importer/ImportKwBooktrackZipUseCase.kt`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportKwBooktrackZipSeriesTest.kt`

**Interfaces:**
- Consumes: `SeriesExtras`/`SeriesSnapshot` (Task 10), `SeriesRepository` (Task 2).
- Produces: `SnapshotApplier.apply(snapshot: SeriesSnapshot, assets: ImportAssets): ApplyStats` — строка через `upsertFromImport` с `kind = SERIES`, заметки/теги/фото/даты по `MediaType.SERIALS`, затем `replaceSeasons` и вставка просмотров через `insertWatchesIgnoring`; импортёр различает строки по колонке `kind`.

- [ ] **Step 1: Написать падающие тесты**:
  - `importsSeriesWithSeasonsAndWatches`.
  - `importWithoutKindColumnTreatsRowsAsMovies` (Review Focus №5).
  - `repeatedImportDoesNotDuplicateSeries` (Review Focus №7).
  - `importKeepsNotesTagsPhotosOfSeries`.

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*ImportKwBooktrackZipSeriesTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** `apply(SeriesSnapshot, …)` и ветку сериалов в импортёре.

- [ ] **Step 4: Запустить тесты**

Run: `./gradlew testDebugUnitTest --tests "*ImportKwBooktrackZipSeriesTest" --tests "*ImportKwBooktrackZip*"`
Expected: PASS.

- [ ] **Step 5: Коммит** (`versionCode 153`, `versionName "0.10.11"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: импорт сериалов из zip-бэкапа"
```

---

### Task 12: Сериалы в Tellico-экспорте (`.tc`)

**Files:**
- Modify: `data/exporter/ExportTellicoTcUseCase.kt`, `data/tellico/TellicoXmlWriter.kt`, оба `strings.xml`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/exporter/ExportTellicoSeriesTest.kt`

**Interfaces:**
- Consumes: `SeriesSnapshot` (Task 10), `SnapshotBuilder.buildSeries()`.
- Produces: `TcSeriesEntry(snapshot: SeriesSnapshot, coverArchiveName: String? = null)`; `TellicoXmlWriter.writeSeries(entries: List<TcSeriesEntry>): String` — коллекция `type="3"` (видео); свои поля (объявляются в `<fields>`, иначе Tellico молча выбросит значения): `сезонов`, `эпизодов`, `просмотрено-эпизодов`, `прогресс` (текст `S2E5`), таблица `эпизоды` с колонками «сезон», «эпизод», «название», «оригинальное название», «длительность», «дата выхода», «просмотрено»; ветка `MediaType.SERIALS` в `ExportTellicoTcUseCase`.

- [ ] **Step 1: Написать падающие тесты**: `seriesCollectionIsVideoType`; `declaresSeriesFields`; `writesEpisodesTableWithDurationAndWatchedFlag`; `movieExportUnchanged` (Review Focus №6); `exportedSeriesReadableByTellicoImporter` (Review Focus №7 — карточка сериала читается нашим импортёром как фильм, поля не теряются).

- [ ] **Step 2: Запустить — падает**

Run: `./gradlew testDebugUnitTest --tests "*ExportTellicoSeriesTest"`
Expected: FAIL.

- [ ] **Step 3: Реализовать** ветку сериалов в экспортере и `writeSeries` с объявлением полей; строки в обоих `strings.xml`.

- [ ] **Step 4: Запустить весь набор тестов**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (включая round-trip `.tc` для книг и фильмов).

- [ ] **Step 5: Коммит** (`versionCode 154`, `versionName "0.10.12"`)

```bash
git add app/src/main app/src/test app/build.gradle.kts
git commit -m "feat: экспорт сериалов в Tellico .tc"
```

---

## Self-Review

- **Покрытие требований:** вкладка — Task 7; карточка как у фильма + число сезонов/эпизодов — Task 6; раскрывающийся список эпизодов с пометкой текущего — Task 6; прогресс «сезон/эпизод» — Task 2 + 6; ручное добавление — Task 5; календарь — Task 8; статистика — Task 9; «Информация о библиотеке» — Task 9; zip-бэкап — Task 10–11; Tellico-экспорт — Task 12.
- **Граница с частью 2:** в этом плане нет ни одного обращения к внешним API — `data/catalog` не появляется. Поиск и импорт карточки из PoiskKino/КП — в `2026-12-08-series-catalog-lookup.md`.
- **Независимость:** Task 1–4 — данные; 5–9 — UI; 10–12 — экспорт/импорт. Первые четыре задачи дают работающее ядро без UI.
- **Известное ограничение:** импорт сериалов **из** `.tc` не поддержан — сериал, выгруженный в `.tc`, читается нашим Tellico-импортёром как фильм (без сезонов). Полный round-trip сезонов и прогресса — только в zip-бэкапе.
