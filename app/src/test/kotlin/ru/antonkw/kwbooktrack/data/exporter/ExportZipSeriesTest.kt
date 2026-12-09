package ru.antonkw.kwbooktrack.data.exporter

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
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
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.snapshot.ExtraArchive
import ru.antonkw.kwbooktrack.data.snapshot.SnapshotBuilder
import java.io.File
import java.io.StringReader
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Сериалы в zip-бэкапе: строка в `movies.csv`, секция `series` в `extra.json`
 * и счётчики в манифесте.
 */
@RunWith(RobolectricTestRunner::class)
class ExportZipSeriesTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var movieRepo: MovieRepository
    private lateinit var useCase: ExportZipUseCase
    private lateinit var tempDir: File

    private val versionProvider = object : AppVersionProvider {
        override val appVersion: String = "0.1.0"
    }

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        val photoRepository = PhotoRepository(db.photoDao(), NoOpPhotoStorage)
        movieRepo = MovieRepository(db.movieDao(), NoOpCoverStorage, photoRepository)
        useCase = ExportZipUseCase(
            snapshotBuilder = SnapshotBuilder(
                bookRepository = BookRepository(
                    db.bookDao(),
                    db.tagDao(),
                    NoOpCoverStorage,
                    photoRepository,
                ),
                movieRepository = movieRepo,
                noteDao = db.noteDao(),
                sessionDao = db.readingSessionDao(),
                photoDao = db.photoDao(),
                tagDao = db.tagDao(),
                mediaDateDao = db.mediaDateDao(),
                seriesDao = db.seriesDao(),
            ),
            versionProvider = versionProvider,
            database = db,
        )
        tempDir = Files.createTempDirectory("kwbooktrack-export-series-").toFile()
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun archiveContainsSeriesRowWithKind() = runBlocking {
        movieRepo.insert(series("Тьма"))

        val entries = export()

        val record = moviesCsv(entries).single { it.get("title") == "Тьма" }
        assertThat(record.get("kind")).isEqualTo("SERIES")
    }

    @Test
    fun extraJsonHasSeriesSectionWithSeasonsAndWatches() = runBlocking {
        val id = movieRepo.insert(series("Тьма"))
        seedSeasons(id)
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(id, 1, 1, 1000L),
                EpisodeWatchEntity(id, 1, 2, 2000L),
            ),
        )

        val entries = export()
        val extra = Json.decodeFromString(ExtraArchive.serializer(), entries["extra.json"]!!)
        val section = extra.series.getValue(id.toString())

        assertThat(section.seasons).hasSize(1)
        assertThat(section.seasons.single().number).isEqualTo(1)
        assertThat(section.seasons.single().episodes).hasSize(2)
        assertThat(section.watches).hasSize(2)
        assertThat(section.watches.first().seasonNumber).isEqualTo(1)
        assertThat(section.watches.first().watchedAt).isEqualTo(1000L)
    }

    @Test
    fun manifestCountsSeriesAndWatches() = runBlocking {
        val id = movieRepo.insert(series("Тьма"))
        seedSeasons(id)
        db.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(id, 1, 1, 1000L),
                EpisodeWatchEntity(id, 1, 2, 2000L),
            ),
        )

        val manifest = exportManifest()

        assertThat(manifest.counts.series).isEqualTo(1)
        assertThat(manifest.counts.episodeWatches).isEqualTo(2)
    }

    @Test
    fun moviesCsvStillContainsFilms() = runBlocking {
        movieRepo.insert(movie("Малхолланд Драйв"))
        movieRepo.insert(series("Тьма"))

        val records = moviesCsv(export())

        assertThat(records.map { it.get("title") }).containsExactly("Малхолланд Драйв", "Тьма")
        assertThat(records.first { it.get("title") == "Малхолланд Драйв" }.get("kind"))
            .isEqualTo("MOVIE")
    }

    @Test
    fun episodeDurationSurvivesRoundTrip() = runBlocking {
        val id = movieRepo.insert(series("Тьма"))
        seedSeasons(id)

        val entries = export()
        val extra = Json.decodeFromString(ExtraArchive.serializer(), entries["extra.json"]!!)
        val episode = extra.series.getValue(id.toString()).seasons.single().episodes.first()

        assertThat(episode.number).isEqualTo(1)
        assertThat(episode.durationMin).isEqualTo(45)
        assertThat(episode.title).isEqualTo("Начало")
    }

    @Test
    fun seriesKeepsNotesAndDates() = runBlocking {
        val id = movieRepo.insert(series("Тьма"))
        db.noteDao().insert(
            NoteEntity(
                mediaId = id,
                mediaType = MediaType.SERIALS,
                bodyMd = "заметка о сериале",
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        db.mediaDateDao().insert(
            ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity(
                mediaId = id,
                mediaType = MediaType.SERIALS,
                date = 5000L,
            ),
        )

        val extra = Json.decodeFromString(
            ExtraArchive.serializer(),
            export()["extra.json"]!!,
        )
        val section = extra.series.getValue(id.toString())

        assertThat(section.notes).hasSize(1)
        assertThat(section.notes.single().body).isEqualTo("заметка о сериале")
        assertThat(section.dates).containsExactly(5000L)
        Unit
    }

    private suspend fun seedSeasons(seriesId: Long) {
        val seasonId = db.seriesDao().insertSeasons(
            listOf(SeriesSeasonEntity(seriesId = seriesId, number = 1, title = "Первый сезон")),
        ).single()
        db.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(
                    seasonId = seasonId,
                    seriesId = seriesId,
                    number = 1,
                    title = "Начало",
                    durationMin = 45,
                ),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = seriesId, number = 2),
            ),
        )
    }

    private suspend fun export(): Map<String, String> {
        val outFile = File(tempDir, "export.zip")
        useCase(outFile)
        return readZipEntries(outFile)
    }

    private suspend fun exportManifest(): ExportManifest {
        val outFile = File(tempDir, "export.zip")
        return useCase(outFile)
    }

    private fun moviesCsv(entries: Map<String, String>) =
        CSVParser(
            StringReader(entries["movies.csv"]!!),
            CSVFormat.Builder.create(CSVFormat.EXCEL)
                .setDelimiter(';')
                .setHeader()
                .setSkipHeaderRecord(true)
                .build(),
        ).use { it.records.toList() }

    private fun readZipEntries(file: File): Map<String, String> {
        val out = linkedMapOf<String, String>()
        ZipInputStream(file.inputStream()).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    private fun series(title: String) = MovieEntity(
        title = title,
        kind = MediaKind.SERIES,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun movie(title: String) = MovieEntity(
        title = title,
        kind = MediaKind.MOVIE,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
