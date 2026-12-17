package ru.antonkw.kwbooktrack.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteKind
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity
import ru.antonkw.kwbooktrack.data.storage.FilePhotoStorage
import java.io.File

/**
 * Поиск по заметкам и удаление заметки вместе с фото.
 *
 * Поиск идёт по `body_search`, где тело уже в нижнем регистре: SQLite на
 * Android сворачивает регистр только для латинских букв (сборка без ICU),
 * поэтому регистр сворачивает Kotlin при записи.
 */
@RunWith(RobolectricTestRunner::class)
class NoteRepositoryTest {

    private lateinit var db: KwBooktrackDatabase
    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        repo = NoteRepository(db.noteDao(), NoOpPhotoStorage)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun searchFindsCyrillicRegardlessOfCase() = runTest {
        repo.insert(note("Мысль о Дюне"))
        repo.insert(note("Просто заметка"))

        val found = repo.search("дюне").first()

        assertThat(found).hasSize(1)
        assertThat(found.single().bodyMd).isEqualTo("Мысль о Дюне")
    }

    @Test
    fun searchFindsCyrillicInTheOtherDirection() = runTest {
        repo.insert(note("мысль о дюне"))

        val found = repo.search("ДЮНЕ").first()

        assertThat(found).hasSize(1)
    }

    @Test
    fun searchStillWorksForLatin() = runTest {
        repo.insert(note("Dune Messiah"))

        val found = repo.search("messiah").first()

        assertThat(found).hasSize(1)
    }

    @Test
    fun searchRequiresAllTokens() = runTest {
        repo.insert(note("Мысль о Дюне"))

        val found = repo.search("дюне герберт").first()

        assertThat(found).isEmpty()
    }

    @Test
    fun updateReindexesSearchBody() = runTest {
        val id = repo.insert(note("старое слово"))
        val saved = repo.findById(id)!!
        repo.update(saved.copy(bodyMd = "Новое Слово"))

        assertThat(repo.search("новое").first().single().bodyMd).isEqualTo("Новое Слово")
        assertThat(repo.search("старое").first()).isEmpty()
    }

    @Test
    fun deleteRemovesPhotosAndTheirFiles() = runTest {
        // У заметки было фото. При удалении должны уйти и строка фото, и файл:
        // иначе после заметки остаётся осиротевший файл.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val storage = FilePhotoStorage(ctx)
        val repoWithFiles = NoteRepository(db.noteDao(), storage)
        val id = repoWithFiles.insert(note("с фото"))
        val path = storage.saveNamed(
            "test_note_${id}_${System.nanoTime()}",
            "bytes".byteInputStream(),
            "jpg",
        )
        db.photoDao().insert(
            PhotoEntity(
                mediaId = 1L,
                mediaType = MediaType.BOOKS,
                noteId = id,
                path = path,
                createdAt = 0L,
            ),
        )

        repoWithFiles.delete(repoWithFiles.findById(id)!!)

        assertThat(db.photoDao().getAll()).isEmpty()
        assertThat(File(path).exists()).isFalse()
    }

    private suspend fun note(body: String) = NoteEntity(
        mediaId = 1L,
        mediaType = MediaType.BOOKS,
        bodyMd = body,
        kind = NoteKind.NOTE,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
