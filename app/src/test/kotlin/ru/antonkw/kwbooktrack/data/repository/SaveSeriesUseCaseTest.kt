package ru.antonkw.kwbooktrack.data.repository

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import ru.antonkw.kwbooktrack.data.db.entity.MediaTagCrossRef
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteKind
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.db.entity.TagEntity

/**
 * Сохранение и удаление сериала.
 *
 * Сериал, сезоны, эпизоды и даты — одна транзакция; прогресс живёт отдельно
 * и стирается только теми парами, которых больше нет.
 */
@RunWith(RobolectricTestRunner::class)
class SaveSeriesUseCaseTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var movieRepository: MovieRepository
    private lateinit var seriesRepository: SeriesRepository
    private lateinit var saveSeries: SaveSeriesUseCase

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        movieRepository = MovieRepository(
            movieDao = db.movieDao(),
            coverStorage = NoOpCoverStorage,
            photoRepository = PhotoRepository(db.photoDao(), NoOpPhotoStorage),
        )
        seriesRepository = SeriesRepository(db.seriesDao(), db)
        saveSeries = SaveSeriesUseCase(
            database = db,
            movieRepository = movieRepository,
            seriesRepository = seriesRepository,
            mediaDateRepository = MediaDateRepository(db.mediaDateDao()),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun savesSeriesWithSeasonsAndEpisodes() = runTest {
        val id = saveSeries(series(), seasons(), dates = listOf(100L))

        assertThat(id).isGreaterThan(0L)
        assertThat(db.movieDao().findById(id)!!.kind).isEqualTo(MediaKind.SERIES)
        assertThat(seriesRepository.observeSeasons(id).first()).hasSize(2)
        assertThat(seriesRepository.observeEpisodes(id).first()).hasSize(3)
        assertThat(db.mediaDateDao().getFor(id, MediaType.SERIALS)).hasSize(1)
    }

    @Test
    fun savesSeriesWithoutSeasons() = runTest {
        val id = saveSeries(series(), seasons = emptyList(), dates = emptyList())

        assertThat(id).isGreaterThan(0L)
        assertThat(db.movieDao().findById(id)).isNotNull()
        assertThat(seriesRepository.observeSeasons(id).first()).isEmpty()
        assertThat(seriesRepository.observeEpisodes(id).first()).isEmpty()
    }

    @Test
    fun pruneRemovesWatchesOfDeletedEpisodes() = runTest {
        val id = saveSeries(series(), seasons(), dates = emptyList())
        seriesRepository.setProgress(id, 2, 1, 1000L)

        saveSeries(series(id), listOf(seasons().first()), dates = emptyList())

        val watches = seriesRepository.observeWatches(id).first()
        assertThat(watches.map { it.seasonNumber to it.episodeNumber }).containsExactly(1 to 1, 1 to 2)
    }

    @Test
    fun pruneDisabledKeepsProgress() = runTest {
        val id = saveSeries(series(), seasons(), dates = emptyList())
        seriesRepository.setProgress(id, 2, 1, 1000L)

        saveSeries(series(id), listOf(seasons().first()), dates = emptyList(), pruneWatches = false)

        assertThat(seriesRepository.observeWatches(id).first()).hasSize(3)
    }

    @Test
    fun deleteRemovesEverything() = runTest {
        val id = saveSeries(series(), seasons(), dates = listOf(100L))
        seedContent(id)

        movieRepository.deleteById(id, MediaType.SERIALS)
        seriesRepository.deleteForSeries(id)

        assertThat(db.movieDao().findById(id)).isNull()
        assertThat(seriesRepository.observeSeasons(id).first()).isEmpty()
        assertThat(seriesRepository.observeEpisodes(id).first()).isEmpty()
        assertThat(seriesRepository.observeWatches(id).first()).isEmpty()
        assertThat(db.noteDao().getAll().filter { it.mediaType == MediaType.SERIALS }).isEmpty()
        assertThat(db.photoDao().getAll().filter { it.mediaType == MediaType.SERIALS }).isEmpty()
        assertThat(db.tagDao().tagsForAllMedia().filter { it.mediaType == MediaType.SERIALS }).isEmpty()
        assertThat(db.mediaDateDao().getAll().filter { it.mediaType == MediaType.SERIALS }).isEmpty()
    }

    @Test
    fun searchFiltersByKind() = runTest {
        db.movieDao().insert(movie(title = "Дюна"))
        db.movieDao().insert(movie(title = "Тьма", kind = MediaKind.SERIES))

        assertThat(movieRepository.search("", kind = MediaKind.SERIES).first().map { it.title })
            .containsExactly("Тьма")
        assertThat(movieRepository.search("", kind = MediaKind.MOVIE).first().map { it.title })
            .containsExactly("Дюна")
        assertThat(movieRepository.search("Дюна", kind = MediaKind.SERIES).first()).isEmpty()
    }

    private fun series(id: Long = 0L) = MovieEntity(
        id = id,
        title = "Тьма",
        kind = MediaKind.SERIES,
        createdAt = 0L,
        updatedAt = 0L,
    )

    private fun movie(title: String, kind: MediaKind = MediaKind.MOVIE) = MovieEntity(
        title = title,
        kind = kind,
        createdAt = 1L,
        updatedAt = 1L,
    )

    /** Два сезона: два эпизода в первом и один во втором. */
    private fun seasons() = listOf(
        SeasonWithEpisodes(
            season = SeriesSeasonEntity(seriesId = 0L, number = 1, title = "Первый сезон"),
            episodes = listOf(
                SeriesEpisodeEntity(seasonId = 0L, seriesId = 0L, number = 1),
                SeriesEpisodeEntity(seasonId = 0L, seriesId = 0L, number = 2),
            ),
        ),
        SeasonWithEpisodes(
            season = SeriesSeasonEntity(seriesId = 0L, number = 2, title = "Второй сезон"),
            episodes = listOf(
                SeriesEpisodeEntity(seasonId = 0L, seriesId = 0L, number = 1),
            ),
        ),
    )

    /** Заметка, фото и тег сериалу. */
    private suspend fun seedContent(mediaId: Long) {
        val noteId = db.noteDao().insert(
            NoteEntity(
                mediaId = mediaId,
                mediaType = MediaType.SERIALS,
                bodyMd = "заметка",
                kind = NoteKind.NOTE,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        db.photoDao().insert(
            PhotoEntity(
                mediaId = mediaId,
                mediaType = MediaType.SERIALS,
                noteId = noteId,
                path = "/files/photos/series.jpg",
                createdAt = 1L,
            ),
        )
        val tagId = db.tagDao().insert(TagEntity(name = "тег"))
        db.tagDao().insertCrossRef(
            MediaTagCrossRef(mediaId = mediaId, mediaType = MediaType.SERIALS, tagId = tagId),
        )
    }
}
