package ru.antonkw.kwbooktrack.data.db.dao

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity

@RunWith(RobolectricTestRunner::class)
class ReadingSessionDaoTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var sessionDao: ReadingSessionDao
    private lateinit var bookDao: BookDao
    private var bookId: Long = 0L

    @Before
    fun setUp() {
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        sessionDao = db.readingSessionDao()
        bookDao = db.bookDao()
        bookId = runBlocking {
            bookDao.insert(
                BookEntity(
                    title = "Sample",
                    author = "Anon",
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndObserveRoundTrip() = runTest {
        val id = sessionDao.insert(session(startedAt = 100, endPage = 50, durationSec = 1800))
        assertThat(id).isGreaterThan(0L)
        val sessions = sessionDao.observeByBook(bookId).first()
        assertThat(sessions.single().endPage).isEqualTo(50)
        assertThat(sessions.single().durationSec).isEqualTo(1800)
    }

    @Test
    fun updateAndDeleteTouchOnlyTargetSession() = runTest {
        val id = sessionDao.insert(session(startedAt = 100, endPage = 50))
        val other = sessionDao.insert(session(startedAt = 200, endPage = 80))

        sessionDao.update(sessionDao.findById(bookId, id)!!.copy(endPage = 60))
        assertThat(sessionDao.findById(bookId, id)!!.endPage).isEqualTo(60)
        assertThat(sessionDao.findById(bookId, other)!!.endPage).isEqualTo(80)

        sessionDao.deleteById(bookId, id)
        assertThat(sessionDao.findById(bookId, id)).isNull()
        assertThat(sessionDao.observeByBook(bookId).first().map { it.id }).containsExactly(other)
    }

    @Test
    fun findAndDeleteIgnoreAnotherBooksSession() = runTest {
        val otherBookId = bookDao.insert(
            BookEntity(title = "Other", author = "Anon", createdAt = 0L, updatedAt = 0L),
        )
        val id = sessionDao.insert(session(startedAt = 100, endPage = 50))

        assertThat(sessionDao.findById(otherBookId, id)).isNull()
        assertThat(sessionDao.deleteById(otherBookId, id)).isEqualTo(0)
        assertThat(sessionDao.findById(bookId, id)).isNotNull()
    }

    private fun session(
        startedAt: Long,
        endPage: Int? = null,
        durationSec: Long? = null,
    ) = ReadingSessionEntity(
        bookId = bookId,
        startedAt = startedAt,
        endPage = endPage,
        durationSec = durationSec,
    )
}