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
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity

/**
 * Сезоны, эпизоды и прогресс сериала.
 *
 * Прогресс — пара `(сезон, эпизод)`: перезапись сезонов его не стирает, а
 * отметка более раннего эпизода не снимает уже просмотренные.
 */
@RunWith(RobolectricTestRunner::class)
class SeriesRepositoryTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var repository: SeriesRepository

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        repository = SeriesRepository(db.seriesDao(), db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun setProgressMarksAllEpisodesUpToGiven() = runTest {
        seed()

        val marked = repository.setProgress(SERIES, 1, 2, 1000L)

        assertThat(marked).isEqualTo(2)
        val watches = repository.observeWatches(SERIES).first()
        assertThat(watches.map { it.seasonNumber to it.episodeNumber }).containsExactly(1 to 1, 1 to 2)
    }

    @Test
    fun setProgressDoesNotResetEarlierWatches() = runTest {
        seed()
        repository.setProgress(SERIES, 1, 2, 1000L)

        repository.setProgress(SERIES, 1, 1, 500L)

        val watches = repository.observeWatches(SERIES).first()
        assertThat(watches).hasSize(2)
        assertThat(watches.first { it.episodeNumber == 1 }.watchedAt).isEqualTo(1000L)
        assertThat(watches.first { it.episodeNumber == 2 }.watchedAt).isEqualTo(1000L)
    }

    @Test
    fun setProgressBeyondLastEpisodeMarksAll() = runTest {
        seed()

        val marked = repository.setProgress(SERIES, 99, 99, 1000L)

        assertThat(marked).isEqualTo(5)
        assertThat(repository.observeWatches(SERIES).first()).hasSize(5)
    }

    @Test
    fun replaceSeasonsKeepsProgress() = runTest {
        seed()
        repository.setProgress(SERIES, 1, 2, 1000L)

        repository.replaceSeasons(
            SERIES,
            listOf(
                SeasonWithEpisodes(
                    season = SeriesSeasonEntity(seriesId = SERIES, number = 1),
                    episodes = listOf(
                        SeriesEpisodeEntity(seasonId = 0L, seriesId = SERIES, number = 1),
                        SeriesEpisodeEntity(seasonId = 0L, seriesId = SERIES, number = 2),
                    ),
                ),
            ),
        )

        assertThat(repository.observeWatches(SERIES).first()).hasSize(2)
        val seasons = repository.observeSeasons(SERIES).first()
        assertThat(seasons).hasSize(1)
        assertThat(repository.observeEpisodes(SERIES).first()).hasSize(2)
    }

    @Test
    fun pruneWatchesRemovesOnlyDeletedPairs() = runTest {
        val seasons = seed()
        repository.setProgress(SERIES, 2, 2, 1000L)

        repository.pruneWatches(SERIES, listOf(seasons.first()))

        val watches = repository.observeWatches(SERIES).first()
        assertThat(watches.map { it.seasonNumber to it.episodeNumber })
            .containsExactly(1 to 1, 1 to 2, 1 to 3)
    }

    @Test
    fun clearProgressRemovesAllWatches() = runTest {
        seed()
        repository.setProgress(SERIES, 2, 2, 1000L)

        repository.clearProgress(SERIES)

        assertThat(repository.observeWatches(SERIES).first()).isEmpty()
    }

    @Test
    fun deleteForSeriesRemovesSeasonsEpisodesAndWatches() = runTest {
        seed()
        repository.setProgress(SERIES, 1, 1, 1000L)

        repository.deleteForSeries(SERIES)

        assertThat(repository.observeSeasons(SERIES).first()).isEmpty()
        assertThat(repository.observeEpisodes(SERIES).first()).isEmpty()
        assertThat(repository.observeWatches(SERIES).first()).isEmpty()
    }

    /** Два сезона: три эпизода в первом и два во втором. */
    private suspend fun seed(): List<SeasonWithEpisodes> {
        val seasonIds = db.seriesDao().insertSeasons(
            listOf(
                SeriesSeasonEntity(seriesId = SERIES, number = 1, title = "Первый сезон"),
                SeriesSeasonEntity(seriesId = SERIES, number = 2, title = "Второй сезон"),
            ),
        )
        val episodes = listOf(
            SeriesEpisodeEntity(seasonId = seasonIds[0], seriesId = SERIES, number = 1),
            SeriesEpisodeEntity(seasonId = seasonIds[0], seriesId = SERIES, number = 2),
            SeriesEpisodeEntity(seasonId = seasonIds[0], seriesId = SERIES, number = 3),
            SeriesEpisodeEntity(seasonId = seasonIds[1], seriesId = SERIES, number = 1),
            SeriesEpisodeEntity(seasonId = seasonIds[1], seriesId = SERIES, number = 2),
        )
        val episodeIds = db.seriesDao().insertEpisodes(episodes)
        return listOf(
            SeasonWithEpisodes(
                season = SeriesSeasonEntity(id = seasonIds[0], seriesId = SERIES, number = 1, title = "Первый сезон"),
                episodes = episodes.take(3).mapIndexed { i, e -> e.copy(id = episodeIds[i]) },
            ),
            SeasonWithEpisodes(
                season = SeriesSeasonEntity(id = seasonIds[1], seriesId = SERIES, number = 2, title = "Второй сезон"),
                episodes = episodes.drop(3).mapIndexed { i, e -> e.copy(id = episodeIds[3 + i]) },
            ),
        )
    }

    private companion object {
        const val SERIES = 1L
    }
}
