package ru.antonkw.kwbooktrack.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import kotlinx.coroutines.flow.Flow
import ru.antonkw.kwbooktrack.data.db.dao.NoteDao
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.storage.PhotoStorage
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NoteRepository @Inject constructor(
    private val noteDao: NoteDao,
    private val photoStorage: PhotoStorage,
) {
    fun observeAll(): Flow<List<NoteEntity>> = noteDao.observeAll()

    /** Заметки владельца — книга или фильм. */
    fun observeByMedia(mediaId: Long, mediaType: MediaType): Flow<List<NoteEntity>> =
        noteDao.observeByMedia(mediaId, mediaType)

    fun search(query: String): Flow<List<NoteEntity>> {
        val tokens = query.lowercase()
            .split(Regex("\\s+"))
            .map { it.filter { ch -> ch.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return observeAll()
        // Обе стороны сравнения уже в нижнем регистре: body_search заполняется
        // через lowercase() при записи, токен — здесь. LOWER() в SQL не
        // используется: SQLite без ICU сворачивает регистр только для
        // латиницы и молча не нашёл бы кириллицу.
        val where = tokens.joinToString(" AND ") { "body_search LIKE ?" }
        val args = tokens.map { "%$it%" }.toTypedArray()
        return noteDao.rawSearch(
            SimpleSQLiteQuery("SELECT * FROM notes WHERE $where ORDER BY created_at DESC", args),
        )
    }

    suspend fun findById(id: Long): NoteEntity? = noteDao.findById(id)

    suspend fun insert(note: NoteEntity): Long {
        val now = System.currentTimeMillis()
        val withTimestamps = note.copy(
            createdAt = if (note.createdAt == 0L) now else note.createdAt,
            updatedAt = now,
        )
        return noteDao.insert(withSearchKey(withTimestamps))
    }

    suspend fun update(note: NoteEntity): Int =
        noteDao.update(withSearchKey(note.copy(updatedAt = System.currentTimeMillis())))

    suspend fun delete(note: NoteEntity): Int {
        // Сначала запоминаем пути до удаления строк: после DELETE note_id
        // станет NULL, и фото уже не найти по заметке.
        val paths = noteDao.photosForNote(note.id).map { it.path }
        val deleted = noteDao.deleteWithPhotos(note)
        photoStorage.deletePaths(paths)
        return deleted
    }

    private fun withSearchKey(note: NoteEntity): NoteEntity =
        note.copy(bodySearch = note.bodyMd.lowercase())
}
