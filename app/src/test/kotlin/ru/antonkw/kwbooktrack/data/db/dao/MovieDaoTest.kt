package ru.antonkw.kwbooktrack.data.db.dao

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaSource
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.snapshot.ExtraField

@RunWith(RobolectricTestRunner::class)
class MovieDaoTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var dao: MovieDao

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        dao = db.movieDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndFindById() = runTest {
        val id = dao.insert(sampleMovie(title = "Малхолланд Драйв"))
        assertThat(id).isGreaterThan(0L)

        val found = dao.findById(id)
        assertThat(found).isNotNull()
        assertThat(found!!.title).isEqualTo("Малхолланд Драйв")
        assertThat(found.durationMin).isEqualTo(147)
        assertThat(found.source).isEqualTo(MediaSource.MANUAL)
    }

    @Test
    fun findByTitleAndYearMatchesEvenWhenYearIsNull() = runTest {
        dao.insert(sampleMovie(title = "Без года", year = null))
        val found = dao.findByTitleAndYear("Без года", null, MediaKind.MOVIE)
        assertThat(found).isNotNull()
    }

    @Test
    fun upsertFromImportDoesNotDuplicate() = runTest {
        val movie = sampleMovie(title = "Малхолланд Драйв", year = 1999)
        val first = dao.upsertFromImport(movie)
        val second = dao.upsertFromImport(movie)

        assertThat(second).isEqualTo(first)
        assertThat(dao.count()).isEqualTo(1)
    }

    @Test
    fun upsertFromImportKeepsExistingNullableFields() = runTest {
        // Рейтинг, проставленный вручную, импорт не должен затирать пустым.
        val id = dao.insert(sampleMovie(title = "Начало", year = 2010, rating = 5))
        dao.upsertFromImport(sampleMovie(title = "Начало", year = 2010, rating = null))

        val found = dao.findById(id)
        assertThat(found!!.rating).isEqualTo(5)
    }

    @Test
    fun upsertFromImportKeepsDownloadedFlag() = runTest {
        // Пользователь отметил фильм скачанным. Повторный импорт бэкапа, где
        // флага нет, не должен молча снимать отметку — как флаги книги.
        val id = dao.insert(sampleMovie(title = "Малхолланд Драйв", year = 1999, isDownloaded = true))
        dao.upsertFromImport(sampleMovie(title = "Малхолланд Драйв", year = 1999, isDownloaded = false))

        assertThat(dao.findById(id)!!.isDownloaded).isTrue()
    }

    @Test
    fun upsertFromImportKeepsModifiedDateFromSource() = runTest {
        // Метка «изменено» — из источника, а не «сейчас»: архив хранит её
        // именно для того, чтобы история фильма пережила импорт.
        val id = dao.insert(sampleMovie(title = "Начало", year = 2010, updatedAt = 1_700_000_000_000L))
        dao.upsertFromImport(sampleMovie(title = "Начало", year = 2010, updatedAt = 1_600_000_000_000L))

        assertThat(dao.findById(id)!!.updatedAt).isEqualTo(1_600_000_000_000L)
    }

    @Test
    fun snapshotIdUpdatesRenamedMovie() = runTest {
        // Фильм переименовали в приложении, в архиве у строки тот же id:
        // обновляем её, а не заводим дубль по новому названию.
        val id = dao.insert(sampleMovie(title = "Начало", year = 2010))

        val mergedId = dao.upsertFromImport(
            sampleMovie(title = "Начало (режиссёрская версия)", year = 2010),
            snapshotId = id,
        )

        assertThat(mergedId).isEqualTo(id)
        val rows = dao.observeAll().first()
        assertThat(rows).hasSize(1)
        assertThat(rows.single().title).isEqualTo("Начало (режиссёрская версия)")
    }

    @Test
    fun snapshotIdDoesNotMergeSeriesIntoMovie() = runTest {
        // id в архиве совпал, но вид строки другой: сериал нельзя превратить
        // в фильм — его сезоны и прогресс повисли бы на фильме.
        val movieId = dao.insert(sampleMovie(title = "Тьма", year = 2020))
        val series = sampleMovie(title = "Тьма", year = 2020, kind = MediaKind.SERIES)

        val importedId = dao.upsertFromImport(series, snapshotId = movieId)

        assertThat(importedId).isNotEqualTo(movieId)
        val rows = dao.observeAll().first()
        assertThat(rows).hasSize(2)
        assertThat(dao.findById(movieId)!!.kind).isEqualTo(MediaKind.MOVIE)
        assertThat(dao.findById(importedId)!!.kind).isEqualTo(MediaKind.SERIES)
    }

    @Test
    fun weakKeyKeepsExistingExtraFields() = runTest {
        // Название и год — слабый ключ (два разных фильма могут совпасть):
        // заполненные чужие поля существующей строки не перезаписываем.
        val id = dao.insert(
            sampleMovie(
                title = "Начало",
                year = 2010,
                extraFields = mapOf("студия" to ExtraField("Студия", "Warner")),
            ),
        )
        dao.upsertFromImport(
            sampleMovie(
                title = "Начало",
                year = 2010,
                extraFields = mapOf("студия" to ExtraField("Студия", "Pioneer")),
            ),
        )

        assertThat(dao.findById(id)!!.extraFields["студия"]?.value).isEqualTo("Warner")
    }

    @Test
    fun snapshotIdLetsIncomingExtraFieldsWin() = runTest {
        // id архива — сильный ключ: это тот же фильм, новые значения чужих
        // полей авторитетны.
        val id = dao.insert(
            sampleMovie(
                title = "Начало",
                year = 2010,
                extraFields = mapOf("студия" to ExtraField("Студия", "Warner")),
            ),
        )
        dao.upsertFromImport(
            sampleMovie(
                title = "Начало",
                year = 2010,
                extraFields = mapOf("студия" to ExtraField("Студия", "Pioneer")),
            ),
            snapshotId = id,
        )

        assertThat(dao.findById(id)!!.extraFields["студия"]?.value).isEqualTo("Pioneer")
    }

    @Test
    fun searchFindsByDirector() = runTest {
        dao.insert(sampleMovie(title = "Малхолланд Драйв", director = "Линч, Дэвид"))
        dao.insert(sampleMovie(title = "Синий бархат", director = "Линч, Дэвид"))

        val query = SimpleSQLiteQuery(
            "SELECT * FROM movies WHERE people_search LIKE ?",
            arrayOf("%линч%"),
        )
        val found = dao.rawSearch(query).first()
        assertThat(found).hasSize(2)
    }

    private fun sampleMovie(
        title: String = "Фильм",
        year: Int? = 2024,
        director: String? = "Режиссёр",
        durationMin: Int? = 147,
        rating: Int? = null,
        isDownloaded: Boolean = false,
        updatedAt: Long = 0L,
        kind: MediaKind = MediaKind.MOVIE,
        extraFields: Map<String, ExtraField> = emptyMap(),
    ) = MovieEntity(
        title = title,
        originalTitle = null,
        year = year,
        genre = "Драма",
        nationality = "США",
        director = director,
        cast = "Уоттс, Наоми::Роль",
        durationMin = durationMin,
        rating = rating,
        watchedAt = 1_700_000_000_000L,
        coverPath = null,
        plot = null,
        comments = null,
        url = null,
        isDownloaded = isDownloaded,
        createdAt = 0L,
        updatedAt = updatedAt,
        source = MediaSource.MANUAL,
        titleSearch = title.lowercase(),
        peopleSearch = (director ?: "").lowercase(),
        kind = kind,
        extraFields = extraFields,
    )
}
