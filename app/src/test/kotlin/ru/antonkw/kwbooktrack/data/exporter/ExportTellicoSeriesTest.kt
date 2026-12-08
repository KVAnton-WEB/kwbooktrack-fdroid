package ru.antonkw.kwbooktrack.data.exporter

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.NoOpCoverStorage
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.importer.ImportTellicoUseCase
import ru.antonkw.kwbooktrack.data.importer.TellicoMovieMapper
import ru.antonkw.kwbooktrack.data.importer.TellicoBookMapper
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.snapshot.EpisodeSnapshot
import ru.antonkw.kwbooktrack.data.snapshot.SeasonSnapshot
import ru.antonkw.kwbooktrack.data.snapshot.SeriesSnapshot
import ru.antonkw.kwbooktrack.data.snapshot.SnapshotApplier
import ru.antonkw.kwbooktrack.data.snapshot.SnapshotBuilder
import ru.antonkw.kwbooktrack.data.snapshot.WatchSnapshot
import ru.antonkw.kwbooktrack.data.storage.CoverTranscoder
import ru.antonkw.kwbooktrack.data.storage.FilePhotoStorage
import ru.antonkw.kwbooktrack.data.tellico.TcSeriesEntry
import ru.antonkw.kwbooktrack.data.tellico.TellicoXmlReader
import ru.antonkw.kwbooktrack.data.tellico.TellicoXmlWriter
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Сериалы в родном формате Tellico: коллекция видео с полями сезонов и
 * эпизодов.
 */
@RunWith(RobolectricTestRunner::class)
class ExportTellicoSeriesTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var tempDir: File
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = TestDb.createInMemory(context)
        tempDir = Files.createTempDirectory("kwbooktrack-tc-series-").toFile()
        outputDir = Files.createTempDirectory("kwbooktrack-tc-series-out-").toFile()
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
        outputDir.deleteRecursively()
    }

    @Test
    fun seriesCollectionIsVideoType() {
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("type=\"3\"")
    }

    @Test
    fun declaresSeriesFields() {
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("name=\"сезонов\"")
        assertThat(xml).contains("name=\"эпизодов\"")
        assertThat(xml).contains("name=\"просмотрено-эпизодов\"")
        assertThat(xml).contains("name=\"прогресс\"")
        assertThat(xml).contains("name=\"эпизоды\"")
    }

    @Test
    fun writesEpisodesTableWithDurationAndWatchedFlag() {
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("<эпизоды>")
        assertThat(xml).contains("1::1::Начало::Оригинал::45::2024-03-10::да")
    }

    @Test
    fun writesProgressAndCounts() {
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("<сезонов>1</сезонов>")
        assertThat(xml).contains("<эпизодов>2</эпизодов>")
        assertThat(xml).contains("<просмотрено-эпизодов>1</просмотрено-эпизодов>")
        assertThat(xml).contains("<прогресс>S1E1</прогресс>")
    }

    @Test
    fun writesCastAndWatchDate() {
        // Актёры и дата просмотра — как у фильма: без них экспорт сериала
        // молча терял пользовательские данные.
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("<casts>")
        assertThat(xml).contains("<column>Лев</column>")
        assertThat(xml).contains("<column>Дроздов</column>")
        assertThat(xml).contains("<дата-просмотра calendar=\"gregorian\">")
        assertThat(xml).contains("<year>2024</year>")
        assertThat(xml).contains("<month>03</month>")
        assertThat(xml).contains("<day>10</day>")
    }

    @Test
    fun writesExtraWatchDates() {
        // Пересмотры (дополнительные даты) — в коллекции видео Tellico своего
        // поля нет, поэтому они пишутся отдельным нашим полем.
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))

        assertThat(xml).contains("<даты-просмотра>")
        assertThat(xml).contains("2024-05-01")
        assertThat(xml).contains("name=\"даты-просмотра\"")
    }

    @Test
    fun movieExportUnchanged() {
        // Экспорт фильмов не должен поехать из-за сериалов.
        val xml = TellicoXmlWriter.writeMovies(
            listOf(
                ru.antonkw.kwbooktrack.data.tellico.TcMovieEntry(
                    snapshot = ru.antonkw.kwbooktrack.data.snapshot.MovieSnapshot(
                        movie = MovieEntity(title = "Малхолланд Драйв", createdAt = 1L, updatedAt = 1L),
                    ),
                ),
            ),
        )

        assertThat(xml).contains("type=\"3\"")
        assertThat(xml).contains("<title>Малхолланд Драйв</title>")
        assertThat(xml).doesNotContain("name=\"эпизоды\"")
    }

    @Test
    fun exportedSeriesReadableByTellicoImporter() {
        // Сериал, выгруженный в `.tc`, читается нашим же импортёром как
        // фильм: название и поля на месте.
        val xml = TellicoXmlWriter.writeSeries(listOf(TcSeriesEntry(seriesSnapshot())))
        val file = File(tempDir, "series.tc")
        writeArchive(file, xml)

        val records = TellicoXmlReader().read(xml.toByteArray())
        val record = records.single()
        val movie = TellicoMovieMapper().map(record)

        assertThat(movie).isNotNull()
        assertThat(movie!!.movie.title).isEqualTo("Тьма")
        assertThat(movie.movie.kind).isEqualTo(MediaKind.MOVIE)
        assertThat(movie.extraFields["сезонов"]?.value).isEqualTo("1")
        assertThat(movie.extraFields["прогресс"]?.value).isEqualTo("S1E1")
    }

    /** Снимок сериала: один сезон, два эпизода, один просмотрен. */
    private fun seriesSnapshot(): SeriesSnapshot = SeriesSnapshot(
        series = MovieEntity(
            title = "Тьма",
            cast = "Лев::Дроздов",
            watchedAt = java.time.LocalDate.of(2024, 3, 10).toDayMs(),
            kind = MediaKind.SERIES,
            createdAt = 1L,
            updatedAt = 1L,
        ),
        dates = listOf(java.time.LocalDate.of(2024, 5, 1).toDayMs()),
        seasons = listOf(
            SeasonSnapshot(
                number = 1,
                title = "Первый сезон",
                episodesCount = 2,
                episodes = listOf(
                    EpisodeSnapshot(
                        number = 1,
                        title = "Начало",
                        originalTitle = "Оригинал",
                        durationMin = 45,
                        airDate = java.time.LocalDate.of(2024, 3, 10).toDayMs(),
                    ),
                    EpisodeSnapshot(number = 2, title = "Продолжение", durationMin = 40),
                ),
            ),
        ),
        watches = listOf(WatchSnapshot(seasonNumber = 1, episodeNumber = 1, watchedAt = 1000L)),
    )

    private fun writeArchive(file: File, xml: String) {
        java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("tellico.xml"))
            zip.write(xml.toByteArray())
            zip.closeEntry()
        }
    }
}
