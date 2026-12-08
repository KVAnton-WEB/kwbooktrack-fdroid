package ru.antonkw.kwbooktrack.ui.about

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.exporter.ExportCounts

/**
 * Подпись об успехе экспорта `.tc` — по типу коллекции.
 *
 * Сериалы лежат в той же таблице, что и фильмы, но считаются отдельно: у
 * выгрузки сериалов счётчик фильмов пуст, и подпись «0 сериалов» была бы
 * враньём.
 */
class AboutExportCaptionTest {

    @Test
    fun seriesCollectionCountsSeriesNotMovies() {
        val counts = ExportCounts(
            books = 0,
            sessions = 0,
            notes = 0,
            quotes = 0,
            photos = 0,
            tags = 0,
            movies = 0,
            series = 3,
        )

        val count = exportSuccessCount(ExportKind.TELLICO, MediaType.SERIALS, counts)

        assertThat(count).isEqualTo(3)
    }

    @Test
    fun movieCollectionCountsMovies() {
        val counts = ExportCounts(
            books = 0,
            sessions = 0,
            notes = 0,
            quotes = 0,
            photos = 0,
            tags = 0,
            movies = 5,
        )

        val count = exportSuccessCount(ExportKind.TELLICO, MediaType.MOVIES, counts)

        assertThat(count).isEqualTo(5)
    }

    @Test
    fun bookCollectionCountsBooks() {
        val counts = ExportCounts(
            books = 7,
            sessions = 0,
            notes = 0,
            quotes = 0,
            photos = 0,
            tags = 0,
        )

        val count = exportSuccessCount(ExportKind.TELLICO, MediaType.BOOKS, counts)

        assertThat(count).isEqualTo(7)
    }
}
