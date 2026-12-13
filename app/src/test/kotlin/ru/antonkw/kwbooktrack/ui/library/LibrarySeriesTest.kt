package ru.antonkw.kwbooktrack.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.NoOpCoverStorage
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.TestViewModels
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.media.MediaTypeStore
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.time.toDayMs
import ru.antonkw.kwbooktrack.ui.common.PeriodOption
import java.time.LocalDate

/**
 * Вкладка «Сериалы»: список сериалов с прогрессом и фильтры по нему.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LibrarySeriesTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var movies: MovieRepository
    private lateinit var mediaTypeStore: MediaTypeStore
    private lateinit var seriesRepository: SeriesRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        val photoRepository = PhotoRepository(db.photoDao(), NoOpPhotoStorage)
        movies = MovieRepository(db.movieDao(), NoOpCoverStorage, photoRepository)
        mediaTypeStore = MediaTypeStore()
        seriesRepository = SeriesRepository(db.seriesDao(), db)
    }

    @After
    fun tearDown() {
        TestViewModels.cancelAll(dispatcher.scheduler)
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun seriesTabListsOnlySeries() = runTest(dispatcher) {
        movies.insert(movie("Фильм"))
        movies.insert(series("Сериал"))
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.mediaType == MediaType.SERIALS
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Сериал")
    }

    @Test
    fun seriesItemCarriesProgress() = runTest(dispatcher) {
        val id = movies.insert(series("Тьма"))
        // Два сезона по 31 эпизоду: 62 эпизода всего.
        val seasonIds = db.seriesDao().insertSeasons(
            listOf(
                SeriesSeasonEntity(seriesId = id, number = 1),
                SeriesSeasonEntity(seriesId = id, number = 2),
            ),
        )
        db.seriesDao().insertEpisodes(
            buildList {
                seasonIds.forEach { seasonId ->
                    for (number in 1..31) {
                        add(SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = number))
                    }
                }
            },
        )
        // 12 просмотренных, последний — второй сезон, пятый эпизод.
        db.seriesDao().insertWatchesIgnoring(
            buildList {
                for (number in 1..5) {
                    add(EpisodeWatchEntity(id, 1, number, LocalDate.of(2026, 1, number).toDayMs()))
                }
                for (number in 1..7) {
                    add(EpisodeWatchEntity(id, 2, number, LocalDate.of(2026, 2, number).toDayMs()))
                }
            },
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.mediaType == MediaType.SERIALS
        } as LibraryUiState.Loaded

        val item = loaded.items.single() as LibraryItem.Series
        assertThat(item.watchedEpisodes).isEqualTo(12)
        assertThat(item.totalEpisodes).isEqualTo(62)
        assertThat(item.seasonsCount).isEqualTo(2)
        assertThat(item.state).isEqualTo(SeriesProgress.State.WATCHING)
        assertThat(item.currentSeason).isEqualTo(2)
        assertThat(item.currentEpisode).isEqualTo(7)
    }

    @Test
    fun watchDateWithoutMarksCountsAsWatched() = runTest(dispatcher) {
        movies.insert(series("Смотрен", watchedAt = LocalDate.of(2026, 3, 1).toDayMs()))
        movies.insert(series("Не смотрен"))
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setSeriesFilter(SeriesFilterType.WATCHED)
        val watched = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.seriesType == SeriesFilterType.WATCHED
        } as LibraryUiState.Loaded

        assertThat(watched.titles()).containsExactly("Смотрен")
        assertThat((watched.items.single() as LibraryItem.Series).state)
            .isEqualTo(SeriesProgress.State.WATCHED)

        viewModel.setSeriesFilter(SeriesFilterType.UNWATCHED)
        val unwatched = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.seriesType == SeriesFilterType.UNWATCHED
        } as LibraryUiState.Loaded

        assertThat(unwatched.titles()).containsExactly("Не смотрен")
    }

    @Test
    fun marksWinOverWatchDate() = runTest(dispatcher) {
        val id = movies.insert(series("Начат", watchedAt = LocalDate.of(2026, 3, 1).toDayMs()))
        val seasonId = db.seriesDao()
            .insertSeasons(listOf(SeriesSeasonEntity(seriesId = id, number = 1)))
            .single()
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 1),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 2),
            ),
        )
        db.seriesDao().insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(id, 1, 1, LocalDate.of(2026, 3, 1).toDayMs())),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setSeriesFilter(SeriesFilterType.WATCHING)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.seriesType == SeriesFilterType.WATCHING
        } as LibraryUiState.Loaded

        val item = loaded.items.single() as LibraryItem.Series
        assertThat(item.watchedEpisodes).isEqualTo(1)
        assertThat(item.state).isEqualTo(SeriesProgress.State.WATCHING)
    }

    @Test
    fun markWithoutEpisodeIsNotProgress() = runTest(dispatcher) {
        // Отметка эпизода, которого в наборе нет: прогрессом не считается.
        val id = movies.insert(series("Начатый"))
        db.seriesDao().insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(id, 1, 1, LocalDate.of(2026, 1, 1).toDayMs())),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.mediaType == MediaType.SERIALS
        } as LibraryUiState.Loaded

        val item = loaded.items.single() as LibraryItem.Series
        assertThat(item.watchedEpisodes).isEqualTo(0)
        assertThat(item.totalEpisodes).isEqualTo(0)
        assertThat(item.state).isEqualTo(SeriesProgress.State.UNWATCHED)
    }

    @Test
    fun periodKeepsSeriesByItsOwnWatchDate() = runTest(dispatcher) {
        movies.insert(series("Смотрен в 2026", watchedAt = LocalDate.of(2026, 5, 1).toDayMs()))
        movies.insert(series("Смотрен в 2025", watchedAt = LocalDate.of(2025, 5, 1).toDayMs()))
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setPeriod(PeriodOption.year(2026))
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.period.wholeYear
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Смотрен в 2026")
    }

    @Test
    fun watchingFilterKeepsStartedSeries() = runTest(dispatcher) {
        val started = movies.insert(series("Начатый"))
        movies.insert(series("Не начатый"))
        // Отметка — прогресс, только если эпизод есть: иначе «просмотрено»
        // больше, чем эпизодов.
        val seasonId = db.seriesDao()
            .insertSeasons(listOf(SeriesSeasonEntity(seriesId = started, number = 1)))
            .single()
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = started, number = 1),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = started, number = 2),
            ),
        )
        db.seriesDao().insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(started, 1, 1, LocalDate.of(2026, 1, 1).toDayMs())),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setSeriesFilter(SeriesFilterType.WATCHING)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.seriesType == SeriesFilterType.WATCHING
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Начатый")
    }

    @Test
    fun unwatchedFilterKeepsSeriesWithoutProgress() = runTest(dispatcher) {
        val started = movies.insert(series("Начатый"))
        movies.insert(series("Не начатый"))
        // Отметка — прогресс, только если эпизод есть: иначе «просмотрено»
        // больше, чем эпизодов.
        val seasonId = db.seriesDao()
            .insertSeasons(listOf(SeriesSeasonEntity(seriesId = started, number = 1)))
            .single()
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = started, number = 1),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = started, number = 2),
            ),
        )
        db.seriesDao().insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(started, 1, 1, LocalDate.of(2026, 1, 1).toDayMs())),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setSeriesFilter(SeriesFilterType.UNWATCHED)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.seriesType == SeriesFilterType.UNWATCHED
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Не начатый")
    }

    @Test
    fun periodFiltersByWatchDates() = runTest(dispatcher) {
        val in2026 = movies.insert(series("Смотрен в 2026"))
        movies.insert(series("Смотрен в 2025"))
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(in2026, 1, 1, LocalDate.of(2026, 3, 1).toDayMs()),
                EpisodeWatchEntity(in2026 + 1, 1, 1, LocalDate.of(2025, 3, 1).toDayMs()),
            ),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        viewModel.setPeriod(PeriodOption.year(2026))
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.filter.period.wholeYear
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Смотрен в 2026")
    }

    @Test
    fun seriesWatchedLastComeFirst() = runTest(dispatcher) {
        val early = movies.insert(series("Давно смотренный"))
        val late = movies.insert(series("Недавно смотренный"))
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(early, 1, 1, LocalDate.of(2026, 1, 1).toDayMs()),
                EpisodeWatchEntity(late, 1, 1, LocalDate.of(2026, 5, 1).toDayMs()),
            ),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.mediaType == MediaType.SERIALS
        } as LibraryUiState.Loaded

        assertThat(loaded.titles()).containsExactly("Недавно смотренный", "Давно смотренный").inOrder()
    }

    @Test
    fun seriesWithoutWatchesKeepOrderByChangeDate() = runTest(dispatcher) {
        // Даты изменения задаём явно: две вставки подряд дают одну и ту же
        // миллисекунду, и порядок был бы случайным.
        val watchedEntity = series("Смотренный")
        val watched = movies.insert(watchedEntity)
        val newEntity = series("Новый")
        val newId = movies.insert(newEntity)
        db.movieDao().update(watchedEntity.copy(id = watched, updatedAt = LocalDate.of(2026, 1, 1).toDayMs()))
        db.movieDao().update(newEntity.copy(id = newId, updatedAt = LocalDate.of(2026, 12, 1).toDayMs()))
        db.seriesDao().insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(watched, 1, 1, LocalDate.of(2026, 1, 1).toDayMs())),
        )
        val viewModel = viewModel()

        viewModel.setMediaType(MediaType.SERIALS)
        val loaded = viewModel.uiState.first {
            it is LibraryUiState.Loaded && it.mediaType == MediaType.SERIALS
        } as LibraryUiState.Loaded

        // Смотренный сериал смотрен раньше, но новый изменён позже — порядок
        // по дате изменения остаётся.
        assertThat(loaded.titles()).containsExactly("Новый", "Смотренный").inOrder()
    }

    private fun viewModel() = LibraryViewModel(
        BookRepository(db.bookDao(), db.tagDao(), NoOpCoverStorage, PhotoRepository(db.photoDao(), NoOpPhotoStorage)),
        movies,
        SessionRepository(db.readingSessionDao()),
        MediaDateRepository(db.mediaDateDao()),
        mediaTypeStore,
        SavedStateHandle(),
        TagRepository(db.tagDao()),
        seriesRepository,
        ru.antonkw.kwbooktrack.data.settings.SettingsStore(ApplicationProvider.getApplicationContext()),
    ).also { TestViewModels.track(it) }

    private fun series(title: String, watchedAt: Long? = null) = MovieEntity(
        title = title,
        kind = MediaKind.SERIES,
        watchedAt = watchedAt,
        createdAt = 0L,
        updatedAt = 0L,
    )

    private fun movie(title: String) = MovieEntity(
        title = title,
        createdAt = 0L,
        updatedAt = 0L,
    )

    /** Названия записей списка — сериалы. */
    private fun LibraryUiState.Loaded.titles(): List<String> = items.map {
        when (it) {
            is LibraryItem.Book -> it.book.title
            is LibraryItem.Movie -> it.movie.title
            is LibraryItem.Series -> it.movie.title
        }
    }
}
