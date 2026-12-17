package ru.antonkw.kwbooktrack.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    /** Все сессии разом — для снимка библиотеки (внутри транзакции). */
    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE book_id = :bookId ORDER BY started_at DESC")
    fun observeByBook(bookId: Long): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions WHERE id = :id AND book_id = :bookId LIMIT 1")
    suspend fun findById(bookId: Long, id: Long): ReadingSessionEntity?

    /** Все сессии книги — для синхронизации даты начала (внутри транзакции). */
    @Query("SELECT * FROM reading_sessions WHERE book_id = :bookId ORDER BY started_at DESC")
    suspend fun getByBook(bookId: Long): List<ReadingSessionEntity>

    @Insert
    suspend fun insert(session: ReadingSessionEntity): Long

    @Update
    suspend fun update(session: ReadingSessionEntity): Int

    @Query("DELETE FROM reading_sessions WHERE id = :id AND book_id = :bookId")
    suspend fun deleteById(bookId: Long, id: Long): Int
}
