package ru.antonkw.kwbooktrack.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.dao.SeriesDao
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesProgressRow
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Сезон вместе со своими эпизодами — форма записи в репозиторий.
 */
data class SeasonWithEpisodes(
    val season: SeriesSeasonEntity,
    val episodes: List<SeriesEpisodeEntity>,
)

/**
 * Сезоны, эпизоды и прогресс сериала.
 *
 * Прогресс — отметки просмотра по паре `(сезон, эпизод)`: перезапись сезонов
 * его не стирает, а отметка более раннего эпизода не снимает уже
 * просмотренные.
 */
@Singleton
class SeriesRepository @Inject constructor(
    private val seriesDao: SeriesDao,
    private val database: KwBooktrackDatabase,
) {
    fun observeSeasons(seriesId: Long): Flow<List<SeriesSeasonEntity>> =
        seriesDao.observeSeasons(seriesId)

    /** Все сезоны всех сериалов — статистика. */
    fun observeAllSeasons(): Flow<List<SeriesSeasonEntity>> = seriesDao.observeAllSeasons()

    fun observeEpisodes(seriesId: Long): Flow<List<SeriesEpisodeEntity>> =
        seriesDao.observeEpisodes(seriesId)

    /** Все эпизоды всех сериалов — счётчики «12 из 62» в списке. */
    fun observeAllEpisodes(): Flow<List<SeriesEpisodeEntity>> = seriesDao.observeAllEpisodes()

    fun observeWatches(seriesId: Long): Flow<List<EpisodeWatchEntity>> =
        seriesDao.observeWatches(seriesId)

    fun observeAllWatches(): Flow<List<EpisodeWatchEntity>> = seriesDao.observeAllWatches()

    fun observeWatchedEpisodesCount(): Flow<Int> = seriesDao.observeWatchedEpisodesCount()

    /** Прогресс каждого сериала — сводка «О приложении». */
    fun observeProgressRows(): Flow<List<SeriesProgressRow>> =
        seriesDao.observeProgressRows(MediaKind.SERIES, MediaType.SERIALS)

    /**
     * Перезаписывает сезоны и эпизоды сериала; прогресс не трогает.
     *
     * Id пришедших строк игнорируются: сезоны и эпизоды вставляются заново,
     * а `seasonId` эпизодам проставляется от вставленного сезона.
     */
    suspend fun replaceSeasons(seriesId: Long, seasons: List<SeasonWithEpisodes>) =
        database.withTransaction {
            seriesDao.deleteSeasons(seriesId)
            for (season in seasons) {
                val seasonId = seriesDao
                    .insertSeasons(listOf(season.season.copy(id = 0L, seriesId = seriesId)))
                    .single()
                seriesDao.insertEpisodes(
                    season.episodes.map { it.copy(id = 0L, seasonId = seasonId, seriesId = seriesId) },
                )
            }
        }

    /**
     * Убирает просмотры пар, которых больше нет в наборе сезонов.
     *
     * Ручное редактирование формы — единственный источник удалённых пар.
     */
    suspend fun pruneWatches(seriesId: Long, seasons: List<SeasonWithEpisodes>) =
        database.withTransaction {
            val kept = seasons.flatMap { season ->
                season.episodes.map { episode -> season.season.number to episode.number }
            }
            seriesDao.deleteWatchesNotIn(seriesId, kept)
        }

    /**
     * Реальные пары (сезон, эпизод) сериала — по строкам базы.
     *
     * Отметка просмотра опознаётся только номером сезона и эпизода, поэтому
     * «существует» — значит есть строка эпизода в базе.
     */
    suspend fun episodePairs(seriesId: Long): Set<Pair<Int, Int>> {
        val seasonNumbers = seriesDao.getSeasonsOf(seriesId).associate { it.id to it.number }
        return seriesDao.getEpisodesOf(seriesId)
            .mapNotNull { episode -> seasonNumbers[episode.seasonId]?.let { it to episode.number } }
            .toSet()
    }

    /**
     * Убирает отметки просмотра пар, которых нет в [pairs].
     *
     * Отдельный метод, а не [pruneWatches]: там набор сезонов приходит из
     * формы, здесь — из базы (после импорта сезоны могли смениться).
     */
    suspend fun pruneWatchesExcept(seriesId: Long, pairs: Set<Pair<Int, Int>>) =
        database.withTransaction {
            seriesDao.deleteWatchesNotIn(seriesId, pairs.toList())
        }

    /**
     * Отмечает просмотренными все эпизоды с `(сезон, эпизод)` не больше
     * заданного. Возвращает число новых отметок.
     */
    suspend fun setProgress(
        seriesId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        watchedAt: Long,
    ): Int = database.withTransaction {
        val seasonNumbers = seriesDao.getSeasonsOf(seriesId)
            .associate { it.id to it.number }
        val target = seasonNumber to episodeNumber
        val toMark = seriesDao.getEpisodesOf(seriesId)
            .mapNotNull { episode -> seasonNumbers[episode.seasonId]?.let { it to episode } }
            .filter { (season, episode) ->
                season < target.first || (season == target.first && episode.number <= target.second)
            }
        val inserted = seriesDao.insertWatchesIgnoring(
            toMark.map { (season, episode) ->
                EpisodeWatchEntity(
                    seriesId = seriesId,
                    seasonNumber = season,
                    episodeNumber = episode.number,
                    watchedAt = watchedAt,
                )
            },
        )
        // Room отдаёт -1 для пар, которые уже были отмечены: считаем новые.
        inserted.count { it >= 0L }
    }

    /** Сбрасывает прогресс сериала: все отметки просмотра уходят. */
    suspend fun clearProgress(seriesId: Long) = database.withTransaction {
        seriesDao.deleteWatches(seriesId)
    }

    /** Снимает отметку просмотра одного эпизода — остальные остаются. */
    suspend fun clearWatch(seriesId: Long, seasonNumber: Int, episodeNumber: Int) {
        seriesDao.deleteWatch(seriesId, seasonNumber, episodeNumber)
    }

    /**
     * Дата просмотра эпизода: правка прежней отметки или новая отметка.
     */
    suspend fun setWatchDate(
        seriesId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        watchedAt: Long,
    ) = database.withTransaction {
        val updated = seriesDao.updateWatchDate(seriesId, seasonNumber, episodeNumber, watchedAt)
        if (updated == 0) {
            seriesDao.insertWatchesIgnoring(
                listOf(EpisodeWatchEntity(seriesId, seasonNumber, episodeNumber, watchedAt)),
            )
        }
    }

    /** Удаляет сериал из базы: сезоны, эпизоды и отметки просмотра. */
    suspend fun deleteForSeries(seriesId: Long) = database.withTransaction {
        seriesDao.deleteWatches(seriesId)
        seriesDao.deleteSeasons(seriesId)
    }

    /**
     * Отметки просмотра — вставляются без дублей: уже отмеченная пара
     * сохраняет прежнее время просмотра.
     */
    suspend fun insertWatches(watches: List<EpisodeWatchEntity>): List<Long> =
        seriesDao.insertWatchesIgnoring(watches)
}
