package ru.antonkw.kwbooktrack.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY created_at DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    /** Все заметки разом — для снимка библиотеки (внутри транзакции). */
    @Query("SELECT * FROM notes ORDER BY created_at DESC")
    suspend fun getAll(): List<NoteEntity>

    /** Заметки владельца — книга или фильм. */
    @Query("SELECT * FROM notes WHERE media_id = :mediaId AND media_type = :mediaType ORDER BY created_at DESC")
    fun observeByMedia(mediaId: Long, mediaType: MediaType): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): NoteEntity?

    /**
     * Поиск по `body_search` — там тело уже в нижнем регистре (см.
     * [NoteEntity.bodySearch]), а токены приходят оттуда же.
     */
    @RawQuery(observedEntities = [NoteEntity::class])
    fun rawSearch(query: SupportSQLiteQuery): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity): Int

    @Query("SELECT * FROM photos WHERE note_id = :noteId ORDER BY created_at DESC")
    suspend fun photosForNote(noteId: Long): List<PhotoEntity>

    @Query("DELETE FROM photos WHERE note_id = :noteId")
    suspend fun deletePhotosForNote(noteId: Long): Int

    @Transaction
    suspend fun deleteWithPhotos(note: NoteEntity): Int {
        deletePhotosForNote(note.id)
        return delete(note)
    }

    @Delete
    suspend fun delete(note: NoteEntity): Int
}
