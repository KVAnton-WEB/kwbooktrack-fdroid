package ru.antonkw.kwbooktrack.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Сезон сериала.
 *
 * Сезон — отдельная строка, а не поле сериала: у сериала их несколько, и у
 * каждого своё число эпизодов и своя дата выхода.
 *
 * Номер сезона уникален в пределах сериала: отметка просмотра опознаётся
 * только номером сезона и эпизода, и два сезона с одним номером сделали бы
 * прогресс неоднозначным.
 */
@Entity(
    tableName = "series_seasons",
    indices = [Index(value = ["series_id", "number"], unique = true)],
)
data class SeriesSeasonEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** Владелец сезона — сериал, строка в `movies` с `kind = SERIES`. */
    @ColumnInfo(name = "series_id")
    val seriesId: Long,
    /** Номер сезона: 1, 2, … */
    @ColumnInfo(name = "number")
    val number: Int,
    @ColumnInfo(name = "title")
    val title: String? = null,
    /** Число эпизодов в сезоне. */
    @ColumnInfo(name = "episodes_count")
    val episodesCount: Int = 0,
    @ColumnInfo(name = "air_date")
    val airDate: Long? = null,
)
