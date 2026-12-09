package ru.antonkw.kwbooktrack.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * Отметка «эпизод просмотрен».
 *
 * Ключ — пара `(сезон, эпизод)`: перезапись сезонов не стирает прогресс,
 * а повторная отметка той же пары не создаёт дубль.
 */
@Entity(
    tableName = "series_episode_watches",
    primaryKeys = ["series_id", "season_number", "episode_number"],
    indices = [Index(value = ["watched_at"])],
)
data class EpisodeWatchEntity(
    @ColumnInfo(name = "series_id")
    val seriesId: Long,
    @ColumnInfo(name = "season_number")
    val seasonNumber: Int,
    @ColumnInfo(name = "episode_number")
    val episodeNumber: Int,
    /** Когда посмотрели — для календаря и статистики. */
    @ColumnInfo(name = "watched_at")
    val watchedAt: Long,
)
