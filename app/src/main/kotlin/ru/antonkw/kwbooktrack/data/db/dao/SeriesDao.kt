package ru.antonkw.kwbooktrack.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesProgressRow
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity

/**
 * Сезоны, эпизоды и отметки просмотра сериала.
 *
 * Отметка просмотра — пара `(сезон, эпизод)`: перезапись сезонов не стирает
 * прогресс, а повторная отметка той же пары не заводит дубль.
 */
@Dao
interface SeriesDao {

    @Query("SELECT * FROM series_seasons WHERE series_id = :seriesId ORDER BY number")
    fun observeSeasons(seriesId: Long): Flow<List<SeriesSeasonEntity>>

    /** Все сезоны всех сериалов — статистика. */
    @Query("SELECT * FROM series_seasons")
    fun observeAllSeasons(): Flow<List<SeriesSeasonEntity>>

    @Query("SELECT * FROM series_episodes WHERE series_id = :seriesId ORDER BY season_id, number")
    fun observeEpisodes(seriesId: Long): Flow<List<SeriesEpisodeEntity>>

    /** Все эпизоды всех сериалов — счётчики в списке библиотеки. */
    @Query("SELECT * FROM series_episodes")
    fun observeAllEpisodes(): Flow<List<SeriesEpisodeEntity>>

    @Query(
        "SELECT * FROM series_episode_watches WHERE series_id = :seriesId " +
            "ORDER BY season_number, episode_number",
    )
    fun observeWatches(seriesId: Long): Flow<List<EpisodeWatchEntity>>

    @Query("SELECT * FROM series_episode_watches ORDER BY watched_at")
    fun observeAllWatches(): Flow<List<EpisodeWatchEntity>>

    /**
     * Прогресс каждого сериала: сколько эпизодов, сколько отмечено и есть
     * ли дата просмотра.
     *
     * Отметка без строки эпизода прогрессом не считается: эпизод мог быть
     * убран из набора, а отметка осталась — и «просмотрено» не может быть
     * больше, чем эпизодов всего.
     *
     * Дата просмотра — и в `movies.watched_at`, и в `media_dates`: у сериала
     * она может быть перенесена в дополнительные даты при повторном
     * просмотре.
     */
    @Query(
        """
        SELECT
            m.id AS seriesId,
            (SELECT COUNT(*) FROM series_episodes e WHERE e.series_id = m.id) AS total,
            (SELECT COUNT(*) FROM series_episode_watches w
               JOIN series_seasons s ON s.series_id = w.series_id AND s.number = w.season_number
               JOIN series_episodes e ON e.season_id = s.id AND e.number = w.episode_number
              WHERE w.series_id = m.id) AS marked,
            CASE WHEN m.watched_at IS NOT NULL
                  OR EXISTS (
                      SELECT 1 FROM media_dates d
                      WHERE d.media_id = m.id AND d.media_type = :mediaType
                  )
                 THEN 1 ELSE 0 END AS hasDate
        FROM movies m WHERE m.kind = :kind
        """,
    )
    fun observeProgressRows(kind: MediaKind, mediaType: MediaType): Flow<List<SeriesProgressRow>>

    @Query("SELECT * FROM series_seasons")
    suspend fun getSeasons(): List<SeriesSeasonEntity>

    /** Сезоны одного сериала — отметка прогресса не читает чужие строки. */
    @Query("SELECT * FROM series_seasons WHERE series_id = :seriesId")
    suspend fun getSeasonsOf(seriesId: Long): List<SeriesSeasonEntity>

    @Query("SELECT * FROM series_episodes")
    suspend fun getEpisodes(): List<SeriesEpisodeEntity>

    /** Эпизоды одного сериала. */
    @Query("SELECT * FROM series_episodes WHERE series_id = :seriesId")
    suspend fun getEpisodesOf(seriesId: Long): List<SeriesEpisodeEntity>

    @Query("SELECT * FROM series_episode_watches")
    suspend fun getWatches(): List<EpisodeWatchEntity>

    /** Отметки просмотра одного сериала. */
    @Query("SELECT * FROM series_episode_watches WHERE series_id = :seriesId")
    suspend fun getWatchesOf(seriesId: Long): List<EpisodeWatchEntity>

    @Insert
    suspend fun insertSeasons(seasons: List<SeriesSeasonEntity>): List<Long>

    @Insert
    suspend fun insertEpisodes(episodes: List<SeriesEpisodeEntity>): List<Long>

    /** Удаляет сезоны сериала вместе с его эпизодами. */
    @Transaction
    suspend fun deleteSeasons(seriesId: Long): Int {
        deleteEpisodes(seriesId)
        return deleteSeasonRows(seriesId)
    }

    @Query("DELETE FROM series_episodes WHERE series_id = :seriesId")
    suspend fun deleteEpisodes(seriesId: Long): Int

    @Query("DELETE FROM series_seasons WHERE series_id = :seriesId")
    suspend fun deleteSeasonRows(seriesId: Long): Int

    @Query("DELETE FROM series_episode_watches WHERE series_id = :seriesId")
    suspend fun deleteWatches(seriesId: Long): Int

    /**
     * Убирает отметки просмотра пар, которых больше нет.
     *
     * Список пар — аргументом: SQL не умеет «не равно списку», а отметок у
     * одного сериала десятки, не тысячи.
     */
    @Transaction
    suspend fun deleteWatchesNotIn(seriesId: Long, kept: List<Pair<Int, Int>>): Int {
        val keptSet = kept.toSet()
        var deleted = 0
        for (watch in getWatchesOf(seriesId)) {
            if ((watch.seasonNumber to watch.episodeNumber) !in keptSet) {
                deleted += deleteWatch(watch.seriesId, watch.seasonNumber, watch.episodeNumber)
            }
        }
        return deleted
    }

    @Query(
        "DELETE FROM series_episode_watches WHERE series_id = :seriesId " +
            "AND season_number = :seasonNumber AND episode_number = :episodeNumber",
    )
    suspend fun deleteWatch(seriesId: Long, seasonNumber: Int, episodeNumber: Int): Int

    /** Новая дата просмотра эпизода — прежняя отметка остаётся. */
    @Query(
        "UPDATE series_episode_watches SET watched_at = :watchedAt WHERE series_id = :seriesId " +
            "AND season_number = :seasonNumber AND episode_number = :episodeNumber",
    )
    suspend fun updateWatchDate(
        seriesId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        watchedAt: Long,
    ): Int

    /**
     * Отметки просмотра: повторная отметка той же пары не создаёт дубль и не
     * переписывает время просмотра.
     *
     * Возвращает id вставленных строк; для пропущенных (уже отмеченных)
     * Room отдаёт -1.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWatchesIgnoring(watches: List<EpisodeWatchEntity>): List<Long>

    @Query("SELECT COUNT(*) FROM series_episode_watches")
    suspend fun countWatchedEpisodes(): Int

    @Query("SELECT COUNT(*) FROM series_episode_watches")
    fun observeWatchedEpisodesCount(): Flow<Int>
}
