package ru.antonkw.kwbooktrack.data.importer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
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
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.exporter.AppVersionProvider
import ru.antonkw.kwbooktrack.data.exporter.ExportZipUseCase
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.snapshot.SnapshotApplier
import ru.antonkw.kwbooktrack.data.snapshot.SnapshotBuilder
import ru.antonkw.kwbooktrack.data.storage.CoverTranscoder
import ru.antonkw.kwbooktrack.data.storage.FilePhotoStorage
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Импорт сериалов из zip-бэкапа: сезоны, эпизоды, прогресс и содержимое.
 */
@RunWith(RobolectricTestRunner::class)
class ImportKwBooktrackZipSeriesTest {

    private lateinit var sourceDb: KwBooktrackDatabase
    private lateinit var targetDb: KwBooktrackDatabase
    private lateinit var exportUseCase: ExportZipUseCase
    private lateinit var importUseCase: ImportKwBooktrackZipUseCase
    private lateinit var tempDir: File
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        tempDir = Files.createTempDirectory("kwbooktrack-import-series-").toFile()
        outputDir = Files.createTempDirectory("kwbooktrack-import-series-out-").toFile()
        sourceDb = TestDb.createInMemory(context)
        val sourcePhotos = PhotoRepository(sourceDb.photoDao(), NoOpPhotoStorage)
        exportUseCase = ExportZipUseCase(
            snapshotBuilder = SnapshotBuilder(
                bookRepository = BookRepository(
                    sourceDb.bookDao(),
                    sourceDb.tagDao(),
                    NoOpCoverStorage,
                    sourcePhotos,
                ),
                movieRepository = MovieRepository(sourceDb.movieDao(), NoOpCoverStorage, sourcePhotos),
                noteDao = sourceDb.noteDao(),
                sessionDao = sourceDb.readingSessionDao(),
                photoDao = sourceDb.photoDao(),
                tagDao = sourceDb.tagDao(),
                mediaDateDao = sourceDb.mediaDateDao(),
                seriesDao = sourceDb.seriesDao(),
            ),
            versionProvider = object : AppVersionProvider {
                override val appVersion: String = "0.1.0"
            },
            database = sourceDb,
        )
        targetDb = TestDb.createInMemory(context)
        val targetPhotos = PhotoRepository(targetDb.photoDao(), FilePhotoStorage(context))
        importUseCase = ImportKwBooktrackZipUseCase(
            SnapshotApplier(
                database = targetDb,
                coverStorage = NoOpCoverStorage,
                bookRepository = BookRepository(
                    targetDb.bookDao(),
                    targetDb.tagDao(),
                    NoOpCoverStorage,
                    targetPhotos,
                ),
                movieRepository = MovieRepository(targetDb.movieDao(), NoOpCoverStorage, targetPhotos),
                noteRepository = NoteRepository(targetDb.noteDao(), NoOpPhotoStorage),
                sessionRepository = SessionRepository(targetDb.readingSessionDao()),
                tagRepository = TagRepository(targetDb.tagDao()),
                photoRepository = targetPhotos,
                mediaDateRepository = MediaDateRepository(targetDb.mediaDateDao()),
                seriesRepository = SeriesRepository(targetDb.seriesDao(), targetDb),
                photoStorage = FilePhotoStorage(context),
                transcoder = CoverTranscoder(),
            ),
        )
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
        tempDir.deleteRecursively()
        outputDir.deleteRecursively()
    }

    @Test
    fun importsSeriesWithSeasonsAndWatches() = runBlocking {
        val id = seedSeries()
        val file = export()

        importUseCase(file, outputDir)

        val series = targetDb.movieDao().getAll().single()
        assertThat(series.kind).isEqualTo(MediaKind.SERIES)
        assertThat(targetDb.seriesDao().getSeasons().single().number).isEqualTo(1)
        val episode = targetDb.seriesDao().getEpisodes().first()
        assertThat(episode.number).isEqualTo(1)
        assertThat(episode.durationMin).isEqualTo(45)
        val watches = targetDb.seriesDao().getWatches()
        assertThat(watches).hasSize(2)
        assertThat(watches.map { it.seasonNumber to it.episodeNumber })
            .containsExactly(1 to 1, 1 to 2)
        assertThat(watches.first().seriesId).isEqualTo(series.id)
        assertThat(id).isGreaterThan(0L)
    }

    @Test
    fun repeatedImportDoesNotDuplicateSeries() = runBlocking {
        seedSeries()
        val file = export()

        importUseCase(file, outputDir)
        importUseCase(file, outputDir)

        assertThat(targetDb.movieDao().getAll()).hasSize(1)
        assertThat(targetDb.seriesDao().getSeasons()).hasSize(1)
        assertThat(targetDb.seriesDao().getEpisodes()).hasSize(2)
        assertThat(targetDb.seriesDao().getWatches()).hasSize(2)
    }

    @Test
    fun importKeepsNotesTagsPhotosOfSeries() = runBlocking {
        val id = seedSeries()
        targetDb.noteDao().let { /* заметка добавляется в источник */ }
        sourceDb.noteDao().insert(
            NoteEntity(
                mediaId = id,
                mediaType = MediaType.SERIALS,
                bodyMd = "заметка о сериале",
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val tagId = sourceDb.tagDao().insert(
            ru.antonkw.kwbooktrack.data.db.entity.TagEntity(name = "тег"),
        )
        sourceDb.tagDao().insertCrossRef(
            ru.antonkw.kwbooktrack.data.db.entity.MediaTagCrossRef(
                mediaId = id,
                mediaType = MediaType.SERIALS,
                tagId = tagId,
            ),
        )
        val file = export()

        importUseCase(file, outputDir)

        val series = targetDb.movieDao().getAll().single()
        val notes = targetDb.noteDao().getAll().filter { it.mediaType == MediaType.SERIALS }
        assertThat(notes).hasSize(1)
        assertThat(notes.single().bodyMd).isEqualTo("заметка о сериале")
        assertThat(
            targetDb.tagDao().tagsForAllMedia()
                .filter { it.mediaType == MediaType.SERIALS && it.mediaId == series.id },
        ).hasSize(1)
    }

    @Test
    fun importWithoutKindColumnTreatsRowsAsMovies() = runBlocking {
        // Старый бэкап: колонки `kind` в `movies.csv` нет — строка читается
        // как фильм.
        val file = File(tempDir, "old.zip")
        writeOldArchive(file)

        importUseCase(file, outputDir)

        val movie = targetDb.movieDao().getAll().single()
        assertThat(movie.kind).isEqualTo(MediaKind.MOVIE)
        assertThat(movie.title).isEqualTo("Старый фильм")
    }

    @Test
    fun importDoesNotMergeSeriesIntoFilmWithSameTitle() = runBlocking {
        // В базе уже есть фильм с тем же названием и годом. Сериал — другая
        // строка: слить их нельзя, иначе сериал стал бы фильмом, а его
        // сезоны и прогресс повисли бы на фильме.
        targetDb.movieDao().insert(
            MovieEntity(
                title = "Тьма",
                year = 2020,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        seedSeries()
        val file = export()

        importUseCase(file, outputDir)

        val movies = targetDb.movieDao().getAll()
        assertThat(movies).hasSize(2)
        assertThat(movies.count { it.kind == MediaKind.SERIES }).isEqualTo(1)
        assertThat(movies.count { it.kind == MediaKind.MOVIE }).isEqualTo(1)
        // Сезоны и прогресс — у сериала, не у фильма.
        val series = movies.first { it.kind == MediaKind.SERIES }
        assertThat(targetDb.seriesDao().getSeasons().map { it.seriesId })
            .containsExactly(series.id)
        Unit
    }

    @Test
    fun importWithoutSeriesSectionKeepsExistingSeasons() = runBlocking {
        // В архиве секция `series` пуста — сезоны и эпизоды уже имеющегося
        // сериала стирать нельзя: в архиве о них ничего нет.
        val seriesId = seedTargetSeries()
        val file = writeArchiveWithoutSeriesSection()

        importUseCase(file, outputDir)

        assertThat(targetDb.movieDao().findById(seriesId)).isNotNull()
        assertThat(targetDb.seriesDao().getSeasons()).isNotEmpty()
        assertThat(targetDb.seriesDao().getEpisodes()).isNotEmpty()
        Unit
    }

    /** Сериал с сезоном и эпизодом — в целевой базе. */
    private suspend fun seedTargetSeries(): Long {
        val id = MovieRepository(
            targetDb.movieDao(),
            NoOpCoverStorage,
            PhotoRepository(targetDb.photoDao(), NoOpPhotoStorage),
        ).insert(
            MovieEntity(
                title = "Тьма",
                kind = MediaKind.SERIES,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val seasonId = targetDb.seriesDao().insertSeasons(
            listOf(SeriesSeasonEntity(seriesId = id, number = 1, title = "Первый сезон")),
        ).single()
        targetDb.seriesDao().insertEpisodes(
            listOf(SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 1)),
        )
        return id
    }

    /** Архив со строкой сериала, но без секции `series` в `extra.json`. */
    private fun writeArchiveWithoutSeriesSection(): File {
        val file = File(tempDir, "no-series-section.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                ("{" +
                    "\"schemaVersion\":1,\"appVersion\":\"0.10.0\",\"exportedAt\":0," +
                    "\"source\":\"kwbooktrack\"," +
                    "\"counts\":{\"books\":0,\"sessions\":0,\"notes\":0,\"quotes\":0," +
                    "\"photos\":0,\"tags\":0,\"series\":1}}").toByteArray(),
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("books.csv"))
            zip.write("title;author;language;status;created_at;updated_at;source\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("movies.csv"))
            zip.write(
                ("title;year;source;id;created_at;updated_at;kind\n" +
                    "Тьма;2020;MANUAL;1;1;1;SERIES\n").toByteArray(),
            )
            zip.closeEntry()
        }
        return file
    }

    private suspend fun seedSeries(): Long {
        val id = MovieRepository(sourceDb.movieDao(), NoOpCoverStorage, PhotoRepository(sourceDb.photoDao(), NoOpPhotoStorage))
            .insert(
                MovieEntity(
                    title = "Тьма",
                    kind = MediaKind.SERIES,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
        val seasonId = sourceDb.seriesDao().insertSeasons(
            listOf(SeriesSeasonEntity(seriesId = id, number = 1, title = "Первый сезон")),
        ).single()
        sourceDb.seriesDao().insertEpisodes(
            listOf(
                SeriesEpisodeEntity(
                    seasonId = seasonId,
                    seriesId = id,
                    number = 1,
                    title = "Начало",
                    durationMin = 45,
                ),
                SeriesEpisodeEntity(seasonId = seasonId, seriesId = id, number = 2),
            ),
        )
        sourceDb.seriesDao().insertWatchesIgnoring(
            listOf(
                EpisodeWatchEntity(id, 1, 1, 1000L),
                EpisodeWatchEntity(id, 1, 2, 2000L),
            ),
        )
        return id
    }

    private suspend fun export(): File {
        val file = File(tempDir, "backup.zip")
        exportUseCase(file)
        return file
    }

    /** Архив старого формата: в `movies.csv` нет колонки `kind`. */
    private fun writeOldArchive(file: File) {
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                ("{" +
                    "\"schemaVersion\":1,\"appVersion\":\"0.9.0\",\"exportedAt\":0," +
                    "\"source\":\"kwbooktrack\"," +
                    "\"counts\":{\"books\":0,\"sessions\":0,\"notes\":0,\"quotes\":0," +
                    "\"photos\":0,\"tags\":0}}").toByteArray(),
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("books.csv"))
            zip.write("title;author;language;status;created_at;updated_at;source\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("movies.csv"))
            zip.write(
                ("title;year;source;id;created_at;updated_at\n" +
                    "Старый фильм;2020;MANUAL;1;1;1\n").toByteArray(),
            )
            zip.closeEntry()
        }
    }
}
