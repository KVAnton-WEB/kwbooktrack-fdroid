package ru.antonkw.kwbooktrack.ui.movies

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.NoOpCoverStorage
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SaveMovieUseCase
import ru.antonkw.kwbooktrack.data.repository.SaveSeriesUseCase
import ru.antonkw.kwbooktrack.data.repository.SeasonWithEpisodes
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository

/**
 * Ручное добавление и редактирование сериала.
 *
 * Сезон без номера и эпизод без номера не сохраняются молча: форма показывает
 * ошибку, как у неверной даты.
 */
@RunWith(RobolectricTestRunner::class)
class SeriesEditViewModelTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var movies: MovieRepository
    private lateinit var mediaDates: MediaDateRepository
    private lateinit var seriesRepository: SeriesRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        movies = MovieRepository(
            db.movieDao(),
            NoOpCoverStorage,
            PhotoRepository(db.photoDao(), NoOpPhotoStorage),
        )
        mediaDates = MediaDateRepository(db.mediaDateDao())
        seriesRepository = SeriesRepository(db.seriesDao(), db)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun addSeasonAndEpisodeFillsState() = runTest(dispatcher) {
        val vm = newVm()

        vm.addSeason()
        vm.setSeasonNumber(0, "1")
        vm.setSeasonTitle(0, "Первый сезон")
        vm.addEpisode(0)
        vm.setEpisodeNumber(0, 0, "1")
        vm.setEpisodeTitle(0, 0, "Начало")

        val season = vm.state.value.seasons.single()
        assertThat(season.number).isEqualTo("1")
        assertThat(season.title).isEqualTo("Первый сезон")
        assertThat(season.episodes.single().number).isEqualTo("1")
        assertThat(season.episodes.single().title).isEqualTo("Начало")
    }

    @Test
    fun saveWritesSeriesWithSeasons() = runTest(dispatcher) {
        val vm = newVm()
        vm.setTitle("Тьма")
        vm.addSeason()
        vm.setSeasonNumber(0, "1")
        vm.addEpisode(0)
        vm.setEpisodeNumber(0, 0, "1")
        vm.save()
        vm.state.first { it.saved }

        val saved = movies.getAll().single()
        assertThat(saved.kind).isEqualTo(MediaKind.SERIES)
        assertThat(seriesRepository.observeSeasons(saved.id).first()).hasSize(1)
        val episode = seriesRepository.observeEpisodes(saved.id).first().single()
        assertThat(episode.number).isEqualTo(1)
        assertThat(episode.seriesId).isEqualTo(saved.id)
    }

    @Test
    fun newSeriesIsNotDirtyBeforeAnyChange() = runTest(dispatcher) {
        // Форма нового сериала уже помечена как сериал: без этого «Назад»
        // спрашивал бы про потерю изменений, хотя пользователь ничего не менял.
        val vm = newVm()

        assertThat(vm.isDirty).isFalse()
    }

    @Test
    fun saveWithoutSeasonsStillWorks() = runTest(dispatcher) {
        val vm = newVm()
        vm.setTitle("Тьма")
        vm.save()
        vm.state.first { it.saved }

        val saved = movies.getAll().single()
        assertThat(saved.kind).isEqualTo(MediaKind.SERIES)
        assertThat(seriesRepository.observeSeasons(saved.id).first()).isEmpty()
    }

    @Test
    fun saveRejectsEpisodeWithoutNumber() = runTest(dispatcher) {
        val vm = newVm()
        vm.setTitle("Тьма")
        vm.addSeason()
        vm.setSeasonNumber(0, "1")
        vm.addEpisode(0)
        vm.save()
        advanceUntilIdle()

        assertThat(vm.state.value.error).isEqualTo(MovieEditError.INVALID_SEASON)
        assertThat(movies.getAll()).isEmpty()
    }

    @Test
    fun saveRejectsDuplicateEpisodeNumbers() = runTest(dispatcher) {
        val vm = newVm()
        vm.setTitle("Тьма")
        vm.addSeason()
        vm.setSeasonNumber(0, "1")
        vm.addEpisode(0)
        vm.setEpisodeNumber(0, 0, "1")
        vm.addEpisode(0)
        vm.setEpisodeNumber(0, 1, "1")
        vm.save()
        advanceUntilIdle()

        assertThat(vm.state.value.error).isEqualTo(MovieEditError.INVALID_SEASON)
        assertThat(movies.getAll()).isEmpty()
    }

    @Test
    fun saveRejectsZeroSeasonNumber() = runTest(dispatcher) {
        // Номер нулевой — это не «номер», а значит сезон без номера.
        val vm = newVm()
        vm.setTitle("Тьма")
        vm.addSeason()
        vm.setSeasonNumber(0, "0")
        vm.save()
        advanceUntilIdle()

        assertThat(vm.state.value.error).isEqualTo(MovieEditError.INVALID_SEASON)
        assertThat(movies.getAll()).isEmpty()
    }

    @Test
    fun editingSeriesLoadsSeasons() = runTest(dispatcher) {
        val id = savedSeries()

        val vm = editVm(id)
        vm.state.first { !it.loading }

        val season = vm.state.value.seasons.single()
        assertThat(season.number).isEqualTo("1")
        assertThat(season.title).isEqualTo("Первый сезон")
        assertThat(season.episodes.single().number).isEqualTo("1")
        assertThat(season.episodes.single().title).isEqualTo("Начало")
    }

    @Test
    fun savePrunesWatchesOfRemovedEpisodes() = runTest(dispatcher) {
        val id = savedSeries()
        seriesRepository.setProgress(id, 1, 1, 1000L)
        val vm = editVm(id)
        vm.state.first { !it.loading }

        vm.removeEpisode(0, 0)
        vm.save()
        vm.state.first { it.saved }

        assertThat(seriesRepository.observeWatches(id).first()).isEmpty()
    }

    /** Сериал с одним сезоном и одним эпизодом. */
    private suspend fun savedSeries(): Long {
        val id = movies.insert(
            MovieEntity(
                title = "Тьма",
                kind = MediaKind.SERIES,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        SaveSeriesUseCase(db, movies, seriesRepository, mediaDates)(
            series = movies.findById(id)!!,
            seasons = listOf(
                SeasonWithEpisodes(
                    season = ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity(
                        seriesId = id,
                        number = 1,
                        title = "Первый сезон",
                    ),
                    episodes = listOf(
                        ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity(
                            seasonId = 0L,
                            seriesId = id,
                            number = 1,
                            title = "Начало",
                        ),
                    ),
                ),
            ),
            dates = emptyList(),
        )
        return id
    }

    private fun newVm() = MovieEditViewModel(
        SavedStateHandle(mapOf("kind" to "SERIES")),
        movies,
        mediaDates,
        SaveMovieUseCase(db, movies, mediaDates),
        SaveSeriesUseCase(db, movies, seriesRepository, mediaDates),
        seriesRepository,
        ApplicationProvider.getApplicationContext(),
        NoOpCoverStorage,
    )

    private fun editVm(seriesId: Long) = MovieEditViewModel(
        SavedStateHandle(mapOf("seriesId" to seriesId, "kind" to "SERIES")),
        movies,
        mediaDates,
        SaveMovieUseCase(db, movies, mediaDates),
        SaveSeriesUseCase(db, movies, seriesRepository, mediaDates),
        seriesRepository,
        ApplicationProvider.getApplicationContext(),
        NoOpCoverStorage,
    )
}
