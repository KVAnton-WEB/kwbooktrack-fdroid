package ru.antonkw.kwbooktrack.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Эпизод сериала.
 *
 * Сезон и сериал хранятся и здесь: по сезону эпизод попадает в список своего
 * сезона, по сериалу — в карточку сериала.
 */
/**
 * Эпизод сериала.
 *
 * Сезон и сериал хранятся и здесь: по сезону эпизод попадает в список своего
 * сезона, по сериалу — в карточку сериала.
 *
 * Номер эпизода уникален в пределах сезона: отметка просмотра опознаётся
 * только номером сезона и эпизода, и два эпизода с одним номером сделали бы
 * прогресс неоднозначным.
 */
@Entity(
    tableName = "series_episodes",
    indices = [Index(value = ["season_id", "number"], unique = true), Index(value = ["series_id"])],
)
data class SeriesEpisodeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "season_id")
    val seasonId: Long,
    @ColumnInfo(name = "series_id")
    val seriesId: Long,
    /** Номер эпизода внутри сезона: 1, 2, … */
    @ColumnInfo(name = "number")
    val number: Int,
    @ColumnInfo(name = "title")
    val title: String? = null,
    @ColumnInfo(name = "original_title")
    val originalTitle: String? = null,
    /** Длительность в минутах — как ввёл пользователь, без нормализации. */
    @ColumnInfo(name = "duration_min")
    val durationMin: Int? = null,
    @ColumnInfo(name = "air_date")
    val airDate: Long? = null,
    @ColumnInfo(name = "description")
    val description: String? = null,
)
