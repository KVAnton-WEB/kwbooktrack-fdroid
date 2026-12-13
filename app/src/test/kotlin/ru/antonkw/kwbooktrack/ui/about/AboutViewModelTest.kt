package ru.antonkw.kwbooktrack.ui.about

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
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.TestViewModels
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.BookStatus
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.exporter.AppVersionProvider
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.media.MediaTypeStore
import ru.antonkw.kwbooktrack.data.settings.SettingsStore

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AboutViewModelTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var movieRepository: MovieRepository
    private val dispatcher = StandardTestDispatcher()
    private val settingsStore = SettingsStore(ApplicationProvider.getApplicationContext())
    private val versionProvider = object : AppVersionProvider {
        override val appVersion: String = "9.9.9-test"
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        movieRepository = MovieRepository(
            db.movieDao(),
            ru.antonkw.kwbooktrack.data.NoOpCoverStorage,
            PhotoRepository(db.photoDao(), ru.antonkw.kwbooktrack.data.NoOpPhotoStorage),
        )
        bookRepository = BookRepository(
            db.bookDao(),
            db.tagDao(),
            ru.antonkw.kwbooktrack.data.NoOpCoverStorage,
            PhotoRepository(db.photoDao(), ru.antonkw.kwbooktrack.data.NoOpPhotoStorage),
        )
    }

    @After
    fun tearDown() {
        TestViewModels.cancelAll(dispatcher.scheduler)
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun initialInfoUsesProviderVersionAndZeroCounters() = runTest(dispatcher) {
        val vm = AboutViewModel(bookRepository, movieRepository, SeriesRepository(db.seriesDao(), db), MediaTypeStore(), versionProvider, settingsStore)
            .also { TestViewModels.track(it) }
        advanceUntilIdle()
        val info = vm.info.first { it.totalBooks == 0 }
        assertThat(info.version).isEqualTo("9.9.9-test")
        assertThat(info.totalBooks).isEqualTo(0)
        assertThat(info.finishedBooks).isEqualTo(0)
    }

    @Test
    fun countsAggregatesAcrossStatuses() = runTest(dispatcher) {
        val vm = AboutViewModel(bookRepository, movieRepository, SeriesRepository(db.seriesDao(), db), MediaTypeStore(), versionProvider, settingsStore)
            .also { TestViewModels.track(it) }
        advanceUntilIdle()

        repeat(3) {
            bookRepository.insert(sampleBook(status = BookStatus.WISHLIST))
        }
        repeat(2) {
            bookRepository.insert(sampleBook(status = BookStatus.READING))
        }
        repeat(1) {
            bookRepository.insert(sampleBook(status = BookStatus.FINISHED))
        }

        // Wait for the actual emission we care about — no busy-loop, no fixed sleeps.
        val info = vm.info.first { it.totalBooks == 6 }
        assertThat(info.totalBooks).isEqualTo(6)
        assertThat(info.finishedBooks).isEqualTo(1)
    }

    @Test
    fun reactiveUpdateOnBookInsertion() = runTest(dispatcher) {
        val vm = AboutViewModel(bookRepository, movieRepository, SeriesRepository(db.seriesDao(), db), MediaTypeStore(), versionProvider, settingsStore)
            .also { TestViewModels.track(it) }
        advanceUntilIdle()

        bookRepository.insert(sampleBook(status = BookStatus.FINISHED))
        val info = vm.info.first { it.totalBooks == 1 }

        assertThat(info.totalBooks).isEqualTo(1)
        assertThat(info.finishedBooks).isEqualTo(1)
    }

    @Test
    fun episodesUseEffectiveProgressRule() = runTest(dispatcher) {
        // Сериал с датой просмотра и без отметок — просмотрен целиком;
        // сериал с отметкой — считается по отметкам.
        val dated = movieRepository.insert(
            MovieEntity(
                title = "Смотрен",
                kind = MediaKind.SERIES,
                watchedAt = 1000L,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )
        insertEpisodes(dated, count = 2)
        val started = movieRepository.insert(
            MovieEntity(title = "Начат", kind = MediaKind.SERIES, createdAt = 0L, updatedAt = 0L),
        )
        insertEpisodes(started, count = 2)
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(
                    seriesId = started,
                    seasonNumber = 1,
                    episodeNumber = 1,
                    watchedAt = 1000L,
                ),
            ),
        )
        val vm = AboutViewModel(
            bookRepository,
            movieRepository,
            SeriesRepository(db.seriesDao(), db),
            MediaTypeStore(),
            versionProvider,
            settingsStore,
        ).also { TestViewModels.track(it) }

        val info = vm.info.first { it.totalEpisodes == 4 }

        assertThat(info.watchedEpisodes).isEqualTo(3)
        assertThat(info.totalEpisodes).isEqualTo(4)
    }

    @Test
    fun episodesWithoutEpisodeRowAreNotCounted() = runTest(dispatcher) {
        // Отметка эпизода, которого в наборе нет, прогрессом не считается:
        // «просмотрено» не может быть больше, чем эпизодов.
        val id = movieRepository.insert(
            MovieEntity(title = "Смотрен", kind = MediaKind.SERIES, createdAt = 0L, updatedAt = 0L),
        )
        insertEpisodes(id, count = 2)
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(seriesId = id, seasonNumber = 1, episodeNumber = 1, watchedAt = 1000L),
                EpisodeWatchEntity(seriesId = id, seasonNumber = 1, episodeNumber = 2, watchedAt = 1000L),
                EpisodeWatchEntity(seriesId = id, seasonNumber = 1, episodeNumber = 7, watchedAt = 1000L),
            ),
        )
        val vm = AboutViewModel(
            bookRepository,
            movieRepository,
            SeriesRepository(db.seriesDao(), db),
            MediaTypeStore(),
            versionProvider,
            settingsStore,
        ).also { TestViewModels.track(it) }

        val info = vm.info.first { it.totalEpisodes == 2 }

        assertThat(info.watchedEpisodes).isEqualTo(2)
        assertThat(info.totalEpisodes).isEqualTo(2)
    }

    private suspend fun insertEpisodes(seriesId: Long, count: Int) {
        val seasonId = db.seriesDao()
            .insertSeasons(listOf(SeriesSeasonEntity(seriesId = seriesId, number = 1)))
            .single()
        db.seriesDao().insertEpisodes(
            (1..count).map { SeriesEpisodeEntity(seasonId = seasonId, seriesId = seriesId, number = it) },
        )
    }

    private fun sampleBook(status: BookStatus) = BookEntity(
        title = "Sample",
        author = "Anon",
        status = status,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
