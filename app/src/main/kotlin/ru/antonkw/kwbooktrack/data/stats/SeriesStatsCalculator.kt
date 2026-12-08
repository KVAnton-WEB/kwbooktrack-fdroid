package ru.antonkw.kwbooktrack.data.stats

import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.time.toDayDate
import java.time.YearMonth

/**
 * Статистика сериалов — по просмотренным эпизодам.
 *
 * Величины те же, что у фильмов, но вместо фильмов — эпизоды: один
 * просмотренный эпизод — одна отметка и его длительность.
 */
data class SeriesStats(
    val totalEpisodes: Int = 0,
    val totalMinutes: Int = 0,
    val monthlyWatched: List<MonthlyBooks> = emptyList(),
    val monthlyMinutes: List<MonthlyPages> = emptyList(),
    val yearlyWatched: List<YearlyBooks> = emptyList(),
    val yearlyMinutes: List<YearlyPages> = emptyList(),
    val minYear: Int = 0,
    val maxYear: Int = 0,
)

/**
 * Считает агрегаты по сериалам — по образцу [MovieStatsCalculator].
 *
 * Длительность эпизода ищется по паре `(сериал, сезон, эпизод)`, поэтому
 * нужны и сезоны: у эпизода хранится id сезона, а у отметки — его номер.
 */
object SeriesStatsCalculator {

    fun compute(
        watches: List<EpisodeWatchEntity>,
        episodes: List<SeriesEpisodeEntity>,
        seasons: List<SeriesSeasonEntity> = emptyList(),
    ): SeriesStats {
        if (watches.isEmpty()) return SeriesStats()

        val seasonNumbers = seasons.associate { it.id to it.number }
        val durations = episodes.mapNotNull { episode ->
            val seasonNumber = seasonNumbers[episode.seasonId] ?: return@mapNotNull null
            Triple(episode.seriesId, seasonNumber, episode.number) to episode.durationMin
        }.toMap()
        val viewings = watches.map { watch ->
            watch to durations[Triple(watch.seriesId, watch.seasonNumber, watch.episodeNumber)]
        }

        val monthlyWatched = viewings
            .groupBy { YearMonth.from(it.first.watchedAt.toDayDate()) }
            .map { (month, items) -> MonthlyBooks(month.year, month.monthValue, items.size) }
            .sortedWith(compareBy({ it.year }, { it.month }))
        val monthlyMinutes = viewings
            .groupBy { YearMonth.from(it.first.watchedAt.toDayDate()) }
            .map { (month, items) ->
                MonthlyPages(month.year, month.monthValue, items.sumOf { it.second ?: 0 })
            }
            .sortedWith(compareBy({ it.year }, { it.month }))
        val yearlyWatched = monthlyWatched
            .groupBy { it.year }
            .map { (year, items) -> YearlyBooks(year, items.sumOf { it.count }) }
            .sortedBy { it.year }
        val yearlyMinutes = monthlyMinutes
            .groupBy { it.year }
            .map { (year, items) -> YearlyPages(year, items.sumOf { it.pages }) }
            .sortedBy { it.year }

        val years = viewings.map { it.first.watchedAt.toDayDate().year }
        return SeriesStats(
            totalEpisodes = viewings.size,
            totalMinutes = viewings.sumOf { it.second ?: 0 },
            monthlyWatched = monthlyWatched,
            monthlyMinutes = monthlyMinutes,
            yearlyWatched = yearlyWatched,
            yearlyMinutes = yearlyMinutes,
            minYear = years.min(),
            maxYear = years.max(),
        )
    }
}
