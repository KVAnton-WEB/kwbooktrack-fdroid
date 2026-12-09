package ru.antonkw.kwbooktrack.data.stats

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.time.LocalDate

/**
 * Статистика сериалов: просмотренные эпизоды и минуты по месяцам.
 */
class SeriesStatsCalculatorTest {

    @Test
    fun countsEpisodesAndMinutesByMonth() {
        val season = SeriesSeasonEntity(id = 1L, seriesId = 1L, number = 1)
        val episodes = listOf(
            SeriesEpisodeEntity(id = 1L, seasonId = 1L, seriesId = 1L, number = 1, durationMin = 45),
            SeriesEpisodeEntity(id = 2L, seasonId = 1L, seriesId = 1L, number = 2, durationMin = 50),
        )
        val watches = listOf(
            EpisodeWatchEntity(1L, 1, 1, LocalDate.of(2026, 3, 10).toDayMs()),
            EpisodeWatchEntity(1L, 1, 2, LocalDate.of(2026, 4, 10).toDayMs()),
        )

        val stats = SeriesStatsCalculator.compute(watches, episodes, listOf(season))

        assertThat(stats.totalEpisodes).isEqualTo(2)
        assertThat(stats.totalMinutes).isEqualTo(95)
        assertThat(stats.monthlyWatched).containsExactly(
            MonthlyBooks(2026, 3, 1),
            MonthlyBooks(2026, 4, 1),
        )
        assertThat(stats.monthlyMinutes).containsExactly(
            MonthlyPages(2026, 3, 45),
            MonthlyPages(2026, 4, 50),
        )
        assertThat(stats.yearlyWatched).containsExactly(YearlyBooks(2026, 2))
        assertThat(stats.yearlyMinutes).containsExactly(YearlyPages(2026, 95))
        assertThat(stats.minYear).isEqualTo(2026)
        assertThat(stats.maxYear).isEqualTo(2026)
    }

    @Test
    fun episodeWithoutDurationCountsWithoutMinutes() {
        val season = SeriesSeasonEntity(id = 1L, seriesId = 1L, number = 1)
        val episodes = listOf(
            SeriesEpisodeEntity(id = 1L, seasonId = 1L, seriesId = 1L, number = 1, durationMin = null),
        )
        val watches = listOf(
            EpisodeWatchEntity(1L, 1, 1, LocalDate.of(2026, 3, 10).toDayMs()),
        )

        val stats = SeriesStatsCalculator.compute(watches, episodes, listOf(season))

        assertThat(stats.totalEpisodes).isEqualTo(1)
        assertThat(stats.totalMinutes).isEqualTo(0)
        assertThat(stats.monthlyMinutes).containsExactly(MonthlyPages(2026, 3, 0))
    }

    @Test
    fun emptyWatchesGivesZeroStats() {
        val stats = SeriesStatsCalculator.compute(emptyList(), emptyList(), emptyList())

        assertThat(stats.totalEpisodes).isEqualTo(0)
        assertThat(stats.totalMinutes).isEqualTo(0)
        assertThat(stats.monthlyWatched).isEmpty()
        assertThat(stats.minYear).isEqualTo(0)
        assertThat(stats.maxYear).isEqualTo(0)
    }
}
