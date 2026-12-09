package ru.antonkw.kwbooktrack.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import javax.inject.Inject

/**
 * Сохраняет сериал, его сезоны с эпизодами и дополнительные даты **одной
 * транзакцией**.
 *
 * Как у фильма: без транзакции между записью сериала и записью сезонов могла
 * бы прерваться программа, и сериал остался бы без сезонов.
 *
 * @param pruneWatches убрать прогресс пар, которых больше нет в [seasons].
 * @return id записанной строки или -1, если запись не прошла.
 */
class SaveSeriesUseCase @Inject constructor(
    private val database: KwBooktrackDatabase,
    private val movieRepository: MovieRepository,
    private val seriesRepository: SeriesRepository,
    private val mediaDateRepository: MediaDateRepository,
) {
    suspend operator fun invoke(
        series: MovieEntity,
        seasons: List<SeasonWithEpisodes>,
        dates: List<Long>,
        pruneWatches: Boolean = true,
    ): Long = database.withTransaction {
        // Вид строки задаёт сам use case: сериал не может сохраниться фильмом.
        val row = series.copy(kind = MediaKind.SERIES)
        val id = try {
            if (row.id > 0L) {
                if (movieRepository.update(row) == 0) -1L else row.id
            } else {
                movieRepository.insert(row)
            }
        } catch (e: SQLiteConstraintException) {
            -1L
        }
        if (id <= 0L) return@withTransaction -1L
        seriesRepository.replaceSeasons(id, seasons)
        if (pruneWatches) seriesRepository.pruneWatches(id, seasons)
        mediaDateRepository.replaceFor(id, MediaType.SERIALS, dates)
        id
    }
}
