package ru.antonkw.kwbooktrack.ui.books

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.TestViewModels
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.NoOpCoverStorage
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.BookStatus
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BookDetailViewModelTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var sessionRepository: SessionRepository
    private lateinit var noteRepository: NoteRepository
    private lateinit var photoRepository: PhotoRepository
    private lateinit var tagRepository: TagRepository
    private lateinit var mediaDates: MediaDateRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        photoRepository = PhotoRepository(db.photoDao(), NoOpPhotoStorage)
        bookRepository = BookRepository(db.bookDao(), db.tagDao(), ru.antonkw.kwbooktrack.data.NoOpCoverStorage, photoRepository)
        sessionRepository = SessionRepository(db.readingSessionDao())
        noteRepository = NoteRepository(db.noteDao(), ru.antonkw.kwbooktrack.data.NoOpPhotoStorage)
        tagRepository = TagRepository(db.tagDao())
        mediaDates = MediaDateRepository(db.mediaDateDao())
    }

    @After
    fun tearDown() {
        TestViewModels.cancelAll(dispatcher.scheduler)
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun initialStateHasNullBook() = runTest(dispatcher) {
        val viewModel = BookDetailViewModel(
            androidx.lifecycle.SavedStateHandle(),
            bookRepository,
            sessionRepository,
            noteRepository,
            photoRepository,
            tagRepository,
            mediaDates,
            db,
        )
        TestViewModels.track(viewModel)
        assertThat(viewModel.uiState.value.book).isNull()
    }

    @Test
    fun setCurrentPageInsertsSession() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))

        val viewModel = BookDetailViewModel(
            androidx.lifecycle.SavedStateHandle(mapOf("bookId" to bookId)),
            bookRepository,
            sessionRepository,
            noteRepository,
            photoRepository,
            tagRepository,
            mediaDates,
            db,
        )
        TestViewModels.track(viewModel)
        viewModel.setCurrentPage(150)

        val sessions = db.readingSessionDao().observeByBook(bookId).first()
        assertThat(sessions).hasSize(1)
        assertThat(sessions.first().endPage).isEqualTo(150)
    }

    @Test
    fun setCurrentPageTransitionsWishlistToReading() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500, status = BookStatus.WISHLIST))

        val viewModel = BookDetailViewModel(
            androidx.lifecycle.SavedStateHandle(mapOf("bookId" to bookId)),
            bookRepository,
            sessionRepository,
            noteRepository,
            photoRepository,
            tagRepository,
            mediaDates,
            db,
        )
        TestViewModels.track(viewModel)
        viewModel.setCurrentPage(50)

        val updated = bookRepository.findById(bookId)!!
        assertThat(updated.status).isEqualTo(BookStatus.READING)
        assertThat(updated.startedAt).isNotNull()
    }

    @Test
    fun setCurrentPageTransitionsToReadingEvenWhenThePageIsUnchanged() = runBlocking {
        // Книга с импортированными сессиями может быть ещё не «читаю»:
        // сохранение той же страницы не создаёт сессию, но статус обновляет.
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500, status = BookStatus.WISHLIST))
        sessionRepository.insert(
            ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity(
                bookId = bookId, startedAt = 1000L, endPage = 50,
            ),
        )

        viewModelForBook(bookId).setCurrentPage(50)

        assertThat(bookRepository.findById(bookId)!!.status).isEqualTo(BookStatus.READING)
        assertThat(db.readingSessionDao().observeByBook(bookId).first()).hasSize(1)
    }

    @Test
    fun addFinishDateSetsFinishedAt() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))

        val viewModel = viewModelForBook(bookId)
        // Оценка ставится ДО добавления даты: так проверка видит, что запись
        // даты не затирает оценку.
        viewModel.setRating(5)
        viewModel.addFinishDate(LocalDate.now().toDayMs())

        val updated = bookRepository.findById(bookId)!!
        assertThat(updated.status).isEqualTo(BookStatus.FINISHED)
        assertThat(updated.finishedAt).isNotNull()
        assertThat(updated.rating).isEqualTo(5)
    }

    @Test
    fun setRatingSetsAndClearsRatingWithoutStatusChange() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val vm = viewModelForBook(bookId)

        vm.setRating(4)
        assertThat(bookRepository.findById(bookId)!!.rating).isEqualTo(4)

        vm.setRating(null)
        assertThat(bookRepository.findById(bookId)!!.rating).isNull()
        // Статус не меняется: оценить можно и книгу, которую читаешь.
        assertThat(bookRepository.findById(bookId)!!.status).isEqualTo(BookStatus.WISHLIST)
    }

    @Test
    fun setLentTogglesFlagWithoutStatusChange() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val vm = viewModelForBook(bookId)

        vm.setLent(true)
        assertThat(bookRepository.findById(bookId)!!.isLent).isTrue()

        vm.setLent(false)
        assertThat(bookRepository.findById(bookId)!!.isLent).isFalse()
        assertThat(bookRepository.findById(bookId)!!.status).isEqualTo(BookStatus.WISHLIST)
    }

    @Test
    fun addFinishDateMarksBookFinishedAndKeepsEarliestDate() = runBlocking {
        val january = LocalDate.of(2023, 2, 1).toDayMs()
        val march = LocalDate.of(2023, 3, 5).toDayMs()
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        mediaDates.replaceFor(bookId, MediaType.BOOKS, listOf(january))
        val vm = viewModelForBook(bookId)

        vm.addFinishDate(march)

        val book = bookRepository.findById(bookId)!!
        assertThat(book.status).isEqualTo(BookStatus.FINISHED)
        // Основная дата — самая ранняя, январская не пропала.
        assertThat(book.finishedAt).isEqualTo(january)
        assertThat(mediaDates.getFor(bookId, MediaType.BOOKS)).contains(march)
    }

    @Test
    fun deleteBookCascadesSessionsAndNotes() = runTest(dispatcher) {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        viewModelForBook(bookId).setCurrentPage(120)
        advanceUntilIdle()
        noteRepository.insert(
            ru.antonkw.kwbooktrack.data.db.entity.NoteEntity(
                mediaId = bookId, mediaType = MediaType.BOOKS,
                bodyMd = "test",
                kind = ru.antonkw.kwbooktrack.data.db.entity.NoteKind.NOTE,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )

        val viewModel = viewModelForBook(bookId)
        viewModel.deleteBook()
        advanceUntilIdle()
        // viewModel.deleteBook uses viewModelScope.launch which runs on the Main
        // dispatcher — under runTest with StandardTestDispatcher, the launched
        // coroutine still gets scheduled on the test scheduler and finishes with
        // advanceUntilIdle, but Room's invalidate path can still need one extra
        // tick for observers to see the delete. Yield until the book is gone.
        while (bookRepository.findById(bookId) != null) {
            advanceUntilIdle()
        }

        assertThat(bookRepository.findById(bookId)).isNull()
        assertThat(db.readingSessionDao().observeByBook(bookId).first()).isEmpty()
        assertThat(db.noteDao().observeByMedia(bookId, MediaType.BOOKS).first()).isEmpty()
    }

    @Test
    fun journalShowsPagesReadSinceThePreviousEntry() = runTest(dispatcher) {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        sessionRepository.insert(
            ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity(
                bookId = bookId, startedAt = 1000L, endPage = 50,
            ),
        )
        sessionRepository.insert(
            ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity(
                bookId = bookId, startedAt = 2000L, endPage = 80,
            ),
        )

        val viewModel = viewModelForBook(bookId)
        // Ждём сессии: книга и сессии приходят из разных потоков.
        val state = viewModel.uiState.first { it.book != null && it.sessions.size == 2 }
        assertThat(state.sessionDeltas.values).containsExactly(50, 30)
    }

    @Test
    fun setSessionEndPageUpdatesSession() = runTest(dispatcher) {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val sessionId = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = 1000L, endPage = 50),
        )

        viewModelForBook(bookId).setSessionEndPage(sessionId, 120)

        val session = sessionRepository.observeByBook(bookId)
            .first { it.singleOrNull()?.endPage == 120 }
        assertThat(session.single().endPage).isEqualTo(120)
    }

    @Test
    fun setSessionDateKeepsTimeAndShiftsEnd() = runTest(dispatcher) {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val zone = ZoneId.systemDefault()
        val oldStart = LocalDate.of(2026, 3, 10).atTime(15, 30).atZone(zone).toInstant().toEpochMilli()
        val sessionId = sessionRepository.insert(
            ReadingSessionEntity(
                bookId = bookId,
                startedAt = oldStart,
                endedAt = oldStart + 60_000L,
                endPage = 50,
            ),
        )
        val targetDay = LocalDate.of(2026, 3, 1)
        val expectedStart = targetDay.atTime(15, 30).atZone(zone).toInstant().toEpochMilli()

        viewModelForBook(bookId).setSessionDate(sessionId, targetDay.toDayMs())

        val session = sessionRepository.observeByBook(bookId)
            .first { it.singleOrNull()?.startedAt == expectedStart }
            .single()
        assertThat(session.endedAt).isEqualTo(expectedStart + 60_000L)
    }

    @Test
    fun deleteSessionRemovesOnlyIt() = runTest(dispatcher) {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val first = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = 1000L, endPage = 50),
        )
        val second = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = 2000L, endPage = 80),
        )

        viewModelForBook(bookId).deleteSession(first)

        val rest = sessionRepository.observeByBook(bookId)
            .first { sessions -> sessions.none { it.id == first } && sessions.isNotEmpty() }
        assertThat(rest.map { it.id }).containsExactly(second)
    }

    @Test
    fun tagsOfBookAreShownInState() = runTest(dispatcher) {
        // Теги общие у книг и фильмов — карточка книги показывает их так же,
        // как карточка фильма.
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val tagId = tagRepository.findOrCreate("фэнтези")
        tagRepository.attachToMedia(bookId, MediaType.BOOKS, tagId)

        val state = viewModelForBook(bookId).uiState.first { it.tags.isNotEmpty() }

        assertThat(state.tags).containsExactly("фэнтези")
    }

    @Test
    fun finishedBookCountsActiveJournalDaysAndTotalSpan() = runTest(dispatcher) {
        val zone = ZoneId.systemDefault()
        val startDay = LocalDate.of(2026, 3, 1)
        val finishDay = LocalDate.of(2026, 3, 5)
        val bookId = bookRepository.insert(
            sampleBook("Dune", status = BookStatus.FINISHED).copy(
                startedAt = startDay.toDayMs(),
                finishedAt = finishDay.toDayMs(),
            ),
        )
        fun instant(day: LocalDate, hour: Int) =
            day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = instant(startDay, 9), endPage = 30),
        )
        sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = instant(startDay, 20), endPage = 50),
        )
        sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = instant(finishDay, 10), endPage = 100),
        )

        val state = viewModelForBook(bookId).uiState
            .first { it.sessions.size == 3 && it.book?.finishedAt == finishDay.toDayMs() }

        // Две сессии в один день — один день чтения; плюс день завершения.
        assertThat(state.activeReadingDays).isEqualTo(2)
        // С 1 по 5 марта включительно.
        assertThat(state.totalReadingDays).isEqualTo(5)
    }

    @Test
    fun totalReadingDaysFallsBackToFirstJournalDayWithoutStartedAt() = runTest(dispatcher) {
        val zone = ZoneId.systemDefault()
        val firstDay = LocalDate.of(2026, 3, 1)
        val finishDay = LocalDate.of(2026, 3, 4)
        val bookId = bookRepository.insert(
            sampleBook("Dune", status = BookStatus.FINISHED).copy(
                finishedAt = finishDay.toDayMs(),
            ),
        )
        sessionRepository.insert(
            ReadingSessionEntity(
                bookId = bookId,
                startedAt = firstDay.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
                endPage = 30,
            ),
        )

        val state = viewModelForBook(bookId).uiState
            .first { it.sessions.size == 1 && it.book?.finishedAt == finishDay.toDayMs() }

        assertThat(state.activeReadingDays).isEqualTo(1)
        assertThat(state.totalReadingDays).isEqualTo(4)
    }

    @Test
    fun movingEarliestSessionEarlierExtendsTotalReadingDays() = runTest(dispatcher) {
        val zone = ZoneId.systemDefault()
        val startDay = LocalDate.of(2026, 3, 10)
        val movedDay = LocalDate.of(2026, 3, 1)
        val finishDay = LocalDate.of(2026, 3, 20)
        val bookId = bookRepository.insert(
            sampleBook("Dune", status = BookStatus.FINISHED).copy(
                startedAt = startDay.toDayMs(),
                finishedAt = finishDay.toDayMs(),
            ),
        )
        val oldStart = startDay.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val sessionId = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = oldStart, endPage = 30),
        )
        val expectedStart = movedDay.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()

        val viewModel = viewModelForBook(bookId)
        viewModel.uiState.first { it.book != null && it.sessions.size == 1 }
        viewModel.setSessionDate(sessionId, movedDay.toDayMs())

        val state = viewModel.uiState.first {
            it.sessions.singleOrNull()?.startedAt == expectedStart &&
                it.book?.startedAt == movedDay.toDayMs()
        }
        assertThat(state.totalReadingDays).isEqualTo(20)
    }

    @Test
    fun deletingEarliestSessionShrinksTotalReadingDaysAndClearsStart() = runTest(dispatcher) {
        val zone = ZoneId.systemDefault()
        val day1 = LocalDate.of(2026, 3, 1)
        val day5 = LocalDate.of(2026, 3, 5)
        val finishDay = LocalDate.of(2026, 3, 20)
        val bookId = bookRepository.insert(
            sampleBook("Dune", status = BookStatus.FINISHED).copy(
                startedAt = day1.toDayMs(),
                finishedAt = finishDay.toDayMs(),
            ),
        )
        fun instant(day: LocalDate, hour: Int) =
            day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val first = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = instant(day1, 9), endPage = 30),
        )
        val second = sessionRepository.insert(
            ReadingSessionEntity(bookId = bookId, startedAt = instant(day5, 9), endPage = 60),
        )

        val viewModel = viewModelForBook(bookId)
        viewModel.uiState.first { it.book != null && it.sessions.size == 2 }
        viewModel.deleteSession(first)

        val afterFirst = viewModel.uiState.first {
            it.book?.startedAt == day5.toDayMs() && it.sessions.size == 1
        }
        assertThat(afterFirst.totalReadingDays).isEqualTo(16)

        viewModel.deleteSession(second)

        val afterSecond = viewModel.uiState.first {
            it.book?.startedAt == null && it.sessions.isEmpty()
        }
        assertThat(afterSecond.activeReadingDays).isEqualTo(0)
        assertThat(afterSecond.totalReadingDays).isNull()
    }

    @Test
    fun finishedBookWithoutJournalOrStartDateHasNoReadingDuration() = runTest(dispatcher) {
        val finishDay = LocalDate.of(2026, 3, 4)
        val bookId = bookRepository.insert(
            sampleBook("Dune", status = BookStatus.FINISHED).copy(
                finishedAt = finishDay.toDayMs(),
            ),
        )

        val state = viewModelForBook(bookId).uiState
            .first { it.book?.finishedAt == finishDay.toDayMs() }

        assertThat(state.activeReadingDays).isEqualTo(0)
        assertThat(state.totalReadingDays).isNull()
    }

    private fun viewModelForBook(bookId: Long): BookDetailViewModel {
        val vm = BookDetailViewModel(
            androidx.lifecycle.SavedStateHandle(mapOf("bookId" to bookId)),
            bookRepository,
            sessionRepository,
            noteRepository,
            photoRepository,
            tagRepository,
            mediaDates,
            db,
        )
        TestViewModels.track(vm)
        return vm
    }

    private fun sampleBook(
        title: String,
        pageCount: Int? = null,
        status: BookStatus = BookStatus.WISHLIST,
    ) = BookEntity(
        title = title,
        author = "Anon",
        pageCount = pageCount,
        status = status,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
