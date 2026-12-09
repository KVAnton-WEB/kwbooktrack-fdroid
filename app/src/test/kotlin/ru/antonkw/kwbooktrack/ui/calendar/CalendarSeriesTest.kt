package ru.antonkw.kwbooktrack.ui.calendar

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import ru.antonkw.kwbooktrack.data.media.MediaTypeStore
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.time.LocalDate
import java.time.YearMonth

/**
 * Календарь сериалов: обложки и число просмотренных эпизодов за день.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CalendarSeriesTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var movieRepository: MovieRepository
    private lateinit var mediaTypeStore: MediaTypeStore
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        movieRepository = MovieRepository(
            db.movieDao(),
            NoOpCoverStorage,
            PhotoRepository(db.photoDao(), NoOpPhotoStorage),
        )
        mediaTypeStore = MediaTypeStore()
    }

    @After
    fun tearDown() {
        TestViewModels.cancelAll(dispatcher.scheduler)
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun dayCountsWatchedEpisodes() = runTest(dispatcher) {
        val seriesId = movieRepository.insert(series("Тьма"))
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(seriesId, 1, 1, LocalDate.of(2026, 3, 10).toDayMs()),
                EpisodeWatchEntity(seriesId, 1, 2, LocalDate.of(2026, 3, 10).toDayMs()),
            ),
        )
        mediaTypeStore.set(MediaType.SERIALS)
        val vm = viewModel()
        vm.goToMonth(YearMonth.of(2026, 3))

        val state = vm.uiState.first { it.month == YearMonth.of(2026, 3) }
        val day = state.days.filterNotNull().first { it.episodes > 0 }

        assertThat(day.date).isEqualTo(LocalDate.of(2026, 3, 10))
        assertThat(day.episodes).isEqualTo(2)
        assertThat(day.books.map { it.title }).containsExactly("Тьма")
    }

    @Test
    fun dayWithoutWatchesIsEmpty() = runTest(dispatcher) {
        movieRepository.insert(series("Тьма"))
        mediaTypeStore.set(MediaType.SERIALS)
        val vm = viewModel()

        val state = vm.uiState.first { it.days.any { day -> day != null } }

        assertThat(state.days.filterNotNull().sumOf { it.episodes }).isEqualTo(0)
        assertThat(state.days.filterNotNull().flatMap { it.books }).isEmpty()
    }

    @Test
    fun episodesSummedPerDay() = runTest(dispatcher) {
        val first = movieRepository.insert(series("Первый"))
        val second = movieRepository.insert(series("Второй"))
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(first, 1, 1, LocalDate.of(2026, 3, 10).toDayMs()),
                EpisodeWatchEntity(second, 1, 1, LocalDate.of(2026, 3, 10).toDayMs()),
                EpisodeWatchEntity(second, 2, 1, LocalDate.of(2026, 3, 11).toDayMs()),
            ),
        )
        mediaTypeStore.set(MediaType.SERIALS)
        val vm = viewModel()
        vm.goToMonth(YearMonth.of(2026, 3))

        val state = vm.uiState.first { it.month == YearMonth.of(2026, 3) }
        val days = state.days.filterNotNull().associateBy { it.date }

        assertThat(days.getValue(LocalDate.of(2026, 3, 10)).episodes).isEqualTo(2)
        assertThat(days.getValue(LocalDate.of(2026, 3, 11)).episodes).isEqualTo(1)
    }

    private fun viewModel() = CalendarViewModel(
        BookRepository(
            db.bookDao(),
            db.tagDao(),
            NoOpCoverStorage,
            PhotoRepository(db.photoDao(), NoOpPhotoStorage),
        ),
        movieRepository,
        SessionRepository(db.readingSessionDao()),
        MediaDateRepository(db.mediaDateDao()),
        mediaTypeStore,
        SeriesRepository(db.seriesDao(), db),
    ).also { TestViewModels.track(it) }

    private fun series(title: String) = MovieEntity(
        title = title,
        kind = MediaKind.SERIES,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
