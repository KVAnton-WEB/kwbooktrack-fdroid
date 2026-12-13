package ru.antonkw.kwbooktrack.ui.movies

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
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
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository

/**
 * Карточка сериала: сезоны, эпизоды и отметка прогресса.
 *
 * «Текущий» эпизод — максимум по паре `(сезон, эпизод)`: отметка более
 * раннего эпизода не снимает уже просмотренные.
 */
@RunWith(RobolectricTestRunner::class)
class SeriesDetailViewModelTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var movies: MovieRepository
    private lateinit var mediaDates: MediaDateRepository
    private lateinit var seriesRepository: SeriesRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        movies = MovieRepository(db.movieDao(), NoOpCoverStorage, PhotoRepository(db.photoDao(), NoOpPhotoStorage))
        mediaDates = MediaDateRepository(db.mediaDateDao())
        seriesRepository = SeriesRepository(db.seriesDao(), db)
    }

    @After
    fun tearDown() {
        TestViewModels.cancelAll(dispatcher.scheduler)
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun stateListsSeasonsWithWatchedFlags() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 2, 1000L)
        val vm = viewModel(id)

        val state = vm.state.first { it.seasons.isNotEmpty() }

        assertThat(state.seasons).hasSize(2)
        val first = state.seasons.first()
        assertThat(first.number).isEqualTo(1)
        assertThat(first.watchedCount).isEqualTo(2)
        assertThat(first.episodes.first().watched).isTrue()
        assertThat(first.episodes.first().isCurrent).isFalse()
        assertThat(first.episodes[1].watched).isTrue()
        assertThat(first.episodes[1].isCurrent).isTrue()
        assertThat(state.seriesProgress!!.seasonsCount).isEqualTo(2)
        assertThat(state.seriesProgress!!.episodesCount).isEqualTo(3)
        assertThat(state.seriesProgress!!.watchedCount).isEqualTo(2)
        assertThat(state.seriesProgress!!.currentSeason).isEqualTo(1)
        assertThat(state.seriesProgress!!.currentEpisode).isEqualTo(2)
    }

    @Test
    fun setProgressMarksAndUpdatesCurrent() = runTest(dispatcher) {
        val id = savedSeries()
        val vm = viewModel(id)
        vm.state.first { it.seasons.isNotEmpty() }

        vm.setProgress(2, 1)
        advanceUntilIdle()

        val state = vm.state.first { it.seriesProgress?.currentSeason == 2 }
        assertThat(state.seriesProgress!!.currentEpisode).isEqualTo(1)
        assertThat(state.seriesProgress!!.watchedCount).isEqualTo(3)
    }

    @Test
    fun setProgressBackwardsKeepsWatches() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 2, 1000L)
        val vm = viewModel(id)
        vm.state.first { it.seasons.isNotEmpty() }

        vm.setProgress(1, 1)
        advanceUntilIdle()

        val state = vm.state.first { it.seriesProgress != null }
        // Раньше отмеченные не снимаются, «текущий» — максимум.
        assertThat(state.seriesProgress!!.watchedCount).isEqualTo(2)
        assertThat(state.seriesProgress!!.currentSeason).isEqualTo(1)
        assertThat(state.seriesProgress!!.currentEpisode).isEqualTo(2)
    }

    @Test
    fun clearProgressResets() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 2, 1000L)
        val vm = viewModel(id)
        vm.state.first { it.seasons.isNotEmpty() }

        vm.clearProgress()
        advanceUntilIdle()

        val state = vm.state.first { it.seriesProgress?.watchedCount == 0 }
        assertThat(state.seriesProgress!!.currentSeason).isNull()
        assertThat(state.seriesProgress!!.currentEpisode).isNull()
    }

    @Test
    fun unwatchEpisodeRemovesOnlyThatEpisode() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 2, 1000L)
        val vm = viewModel(id)
        vm.state.first { it.seasons.isNotEmpty() }

        vm.unwatchEpisode(1, 1)
        advanceUntilIdle()

        val state = vm.state.first { it.seasons.first().episodes[0].watched.not() }
        val episodes = state.seasons.first().episodes
        assertThat(episodes[0].watched).isFalse()
        // Остальные просмотренные остаются просмотренными.
        assertThat(episodes[1].watched).isTrue()
        assertThat(state.seriesProgress!!.watchedCount).isEqualTo(1)
    }

    @Test
    fun episodeWatchDateIsEditable() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 2, 1000L)
        val vm = viewModel(id)
        vm.state.first { it.seasons.isNotEmpty() }

        vm.setEpisodeWatchDate(1, 2, 5000L)
        advanceUntilIdle()

        val episodes = vm.state.first { it.seasons.first().episodes[1].watchedAt == 5000L }
            .seasons.first().episodes
        assertThat(episodes[1].watchedAt).isEqualTo(5000L)
        assertThat(episodes[0].watchedAt).isEqualTo(1000L)
    }

    @Test
    fun seriesWithoutEpisodesShowsZero() = runTest(dispatcher) {
        val id = movies.insert(
            MovieEntity(title = "Тьма", kind = MediaKind.SERIES, createdAt = 1L, updatedAt = 1L),
        )
        val vm = viewModel(id)
        val state = vm.state.first { it.movie != null }

        assertThat(state.seriesProgress!!.seasonsCount).isEqualTo(0)
        assertThat(state.seriesProgress!!.episodesCount).isEqualTo(0)
        // Отметка прогресса без эпизодов не должна падать.
        vm.setProgress(1, 1)
        advanceUntilIdle()
        assertThat(vm.state.value.seriesProgress!!.watchedCount).isEqualTo(0)
    }

    @Test
    fun watchDateWithoutMarksCountsWholeSeries() = runTest(dispatcher) {
        // Сериал с датой просмотра, но без отметок эпизодов: просмотрен
        // целиком, а сброс прогресса трогать нечего — отметок нет.
        val id = movies.insert(
            MovieEntity(
                title = "Тьма",
                kind = MediaKind.SERIES,
                watchedAt = 1000L,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val seasonId = db.seriesDao()
            .insertSeasons(listOf(SeriesSeasonEntity(seriesId = id, number = 1)))
            .single()
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 1),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 2),
            ),
        )
        val vm = viewModel(id)

        val progress = vm.state.first { it.seriesProgress != null }.seriesProgress!!

        assertThat(progress.watchedCount).isEqualTo(2)
        assertThat(progress.markedCount).isEqualTo(0)
    }

    /** Сериал: первый сезон с двумя эпизодами, второй — с одним. */
    private suspend fun savedSeries(): Long {
        val id = movies.insert(
            MovieEntity(title = "Тьма", kind = MediaKind.SERIES, createdAt = 1L, updatedAt = 1L),
        )
        val seasonIds = db.seriesDao().insertSeasons(
            listOf(
                SeriesSeasonEntity(seriesId = id, number = 1, title = "Первый сезон"),
                SeriesSeasonEntity(seriesId = id, number = 2, title = "Второй сезон"),
            ),
        )
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = seasonIds[0], seriesId = id, number = 1, title = "Начало"),
                SeriesEpisodeEntity(seasonId = seasonIds[0], seriesId = id, number = 2, title = "Продолжение"),
                SeriesEpisodeEntity(seasonId = seasonIds[1], seriesId = id, number = 1, title = "Возвращение"),
            ),
        )
        return id
    }

    private fun viewModel(seriesId: Long) = MovieDetailViewModel(
        SavedStateHandle(mapOf("seriesId" to seriesId, "kind" to "SERIES")),
        movies,
        NoteRepository(db.noteDao(), NoOpPhotoStorage),
        PhotoRepository(db.photoDao(), NoOpPhotoStorage),
        TagRepository(db.tagDao()),
        mediaDates,
        seriesRepository,
        db,
    )
}
