package ru.antonkw.kwbooktrack.data.db.dao

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity

/**
 * Сезоны, эпизоды и отметки просмотра сериала.
 *
 * Отметка просмотра — пара `(сезон, эпизод)`: повторная отметка не заводит
 * дубль и не переписывает время просмотра.
 */
@RunWith(RobolectricTestRunner::class)
class SeriesDaoTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var dao: SeriesDao

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        dao = db.seriesDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeSeasonsAndEpisodesReturnInOrder() = runTest {
        val first = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 1))).single()
        val second = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 2))).single()
        dao.insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = second, seriesId = 1L, number = 1, title = "Второй сезон, первый эпизод"),
                SeriesEpisodeEntity(seasonId = first, seriesId = 1L, number = 2, title = "Первый сезон, второй эпизод"),
                SeriesEpisodeEntity(seasonId = first, seriesId = 1L, number = 1, title = "Первый сезон, первый эпизод"),
            ),
        )

        val seasons = dao.observeSeasons(1L).first()
        assertThat(seasons.map { it.number }).containsExactly(1, 2).inOrder()

        val episodes = dao.observeEpisodes(1L).first()
        assertThat(episodes.map { it.title }).containsExactly(
            "Первый сезон, первый эпизод",
            "Первый сезон, второй эпизод",
            "Второй сезон, первый эпизод",
        ).inOrder()
    }

    @Test
    fun insertWatchesIgnoringDoesNotDuplicateOrChangeWatchedAt() = runTest {
        val watch = EpisodeWatchEntity(seriesId = 1L, seasonNumber = 1, episodeNumber = 1, watchedAt = 100L)
        dao.insertWatchesIgnoring(listOf(watch))
        dao.insertWatchesIgnoring(listOf(watch.copy(watchedAt = 200L)))

        val watches = dao.observeWatches(1L).first()
        assertThat(watches).hasSize(1)
        assertThat(watches.single().watchedAt).isEqualTo(100L)
    }

    @Test
    fun deleteSeasonsRemovesEpisodesOfThatSeriesOnly() = runTest {
        val seasonId = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 1))).single()
        dao.insertEpisodes(listOf(SeriesEpisodeEntity(seasonId = seasonId, seriesId = 1L, number = 1)))
        val otherSeason = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 2L, number = 1))).single()
        dao.insertEpisodes(listOf(SeriesEpisodeEntity(seasonId = otherSeason, seriesId = 2L, number = 1)))

        dao.deleteSeasons(1L)

        assertThat(dao.observeSeasons(1L).first()).isEmpty()
        assertThat(dao.observeEpisodes(1L).first()).isEmpty()
        assertThat(dao.observeSeasons(2L).first()).hasSize(1)
        assertThat(dao.observeEpisodes(2L).first()).hasSize(1)
    }

    @Test
    fun deleteWatchesNotInKeepsOnlyGivenPairs() = runTest {
        dao.insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(seriesId = 1L, seasonNumber = 1, episodeNumber = 1, watchedAt = 10L),
                EpisodeWatchEntity(seriesId = 1L, seasonNumber = 1, episodeNumber = 2, watchedAt = 20L),
                EpisodeWatchEntity(seriesId = 1L, seasonNumber = 2, episodeNumber = 1, watchedAt = 30L),
            ),
        )

        dao.deleteWatchesNotIn(1L, listOf(1 to 1))

        val watches = dao.observeWatches(1L).first()
        assertThat(watches.map { it.seasonNumber to it.episodeNumber }).containsExactly(1 to 1)
    }

    @Test
    fun twoSeasonsWithTheSameNumberAreRejected() = runTest {
        // Отметка просмотра опознаётся парой (сезон, эпизод): два сезона с
        // одним номером сделали бы прогресс неоднозначным.
        dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 1)))

        val error = runCatching {
            dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 1)))
        }.exceptionOrNull()

        assertThat(error).isNotNull()
        assertThat(dao.observeSeasons(1L).first()).hasSize(1)
    }

    @Test
    fun twoEpisodesWithTheSameNumberInOneSeasonAreRejected() = runTest {
        val seasonId = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = 1L, number = 1))).single()
        dao.insertEpisodes(listOf(SeriesEpisodeEntity(seasonId = seasonId, seriesId = 1L, number = 1)))

        val error = runCatching {
            dao.insertEpisodes(listOf(SeriesEpisodeEntity(seasonId = seasonId, seriesId = 1L, number = 1)))
        }.exceptionOrNull()

        assertThat(error).isNotNull()
        assertThat(dao.observeEpisodes(1L).first()).hasSize(1)
    }

    @Test
    fun countWatchedEpisodesCountsRows() = runTest {
        assertThat(dao.countWatchedEpisodes()).isEqualTo(0)
        dao.insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(seriesId = 1L, seasonNumber = 1, episodeNumber = 1, watchedAt = 10L),
                EpisodeWatchEntity(seriesId = 2L, seasonNumber = 1, episodeNumber = 1, watchedAt = 20L),
            ),
        )
        assertThat(dao.countWatchedEpisodes()).isEqualTo(2)
        assertThat(dao.observeWatchedEpisodesCount().first()).isEqualTo(2)
    }

    @Test
    fun progressRowsCountEpisodesMarksAndWatchDate() = runTest {
        // Сериал с датой просмотра и без отметок: 2 эпизода, дата есть.
        val dated = db.movieDao().insert(
            MovieEntity(
                title = "Смотрен",
                kind = MediaKind.SERIES,
                watchedAt = 1000L,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )
        val datedSeason = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = dated, number = 1))).single()
        dao.insertEpisodes(
            listOf(
                SeriesEpisodeEntity(seasonId = datedSeason, seriesId = dated, number = 1),
                SeriesEpisodeEntity(seasonId = datedSeason, seriesId = dated, number = 2),
            ),
        )
        // Сериал с отметкой эпизода и без даты.
        val marked = db.movieDao().insert(
            MovieEntity(title = "Начат", kind = MediaKind.SERIES, createdAt = 0L, updatedAt = 0L),
        )
        val markedSeason = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = marked, number = 1))).single()
        dao.insertEpisodes(
            listOf(SeriesEpisodeEntity(seasonId = markedSeason, seriesId = marked, number = 1)),
        )
        dao.insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(marked, 1, 1, 1000L)),
        )

        val rows = dao.observeProgressRows(MediaKind.SERIES, MediaType.SERIALS).first().associateBy { it.seriesId }

        assertThat(rows[dated]!!.total).isEqualTo(2)
        assertThat(rows[dated]!!.marked).isEqualTo(0)
        assertThat(rows[dated]!!.hasDate).isEqualTo(1)
        assertThat(rows[marked]!!.total).isEqualTo(1)
        assertThat(rows[marked]!!.marked).isEqualTo(1)
        assertThat(rows[marked]!!.hasDate).isEqualTo(0)
    }

    @Test
    fun progressRowsTreatExtraWatchDateAsWatchDate() = runTest {
        // Дата просмотра бывает перенесена в дополнительные даты — это та же
        // дата, и сериал считается просмотренным.
        val id = db.movieDao().insert(
            MovieEntity(title = "Смотрен", kind = MediaKind.SERIES, createdAt = 0L, updatedAt = 0L),
        )
        db.mediaDateDao().insert(
            MediaDateEntity(mediaId = id, mediaType = MediaType.SERIALS, date = 1000L),
        )
        val season = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = id, number = 1))).single()
        dao.insertEpisodes(
            listOf(SeriesEpisodeEntity(seasonId = season, seriesId = id, number = 1)),
        )

        val row = dao.observeProgressRows(MediaKind.SERIES, MediaType.SERIALS).first().single { it.seriesId == id }

        assertThat(row.hasDate).isEqualTo(1)
        assertThat(row.total).isEqualTo(1)
        assertThat(row.marked).isEqualTo(0)
    }

    @Test
    fun progressRowsIgnoreMarkWithoutEpisode() = runTest {
        // Отметка эпизода, которого в наборе нет: прогрессом не считается.
        val id = db.movieDao().insert(
            MovieEntity(title = "Смотрен", kind = MediaKind.SERIES, createdAt = 0L, updatedAt = 0L),
        )
        val season = dao.insertSeasons(listOf(SeriesSeasonEntity(seriesId = id, number = 1))).single()
        dao.insertEpisodes(listOf(SeriesEpisodeEntity(seasonId = season, seriesId = id, number = 1)))
        dao.insertWatchesIgnoring(
            listOf(EpisodeWatchEntity(seriesId = id, seasonNumber = 1, episodeNumber = 7, watchedAt = 1000L)),
        )

        val row = dao.observeProgressRows(MediaKind.SERIES, MediaType.SERIALS).first()
            .single { it.seriesId == id }

        assertThat(row.total).isEqualTo(1)
        assertThat(row.marked).isEqualTo(0)
    }
}
