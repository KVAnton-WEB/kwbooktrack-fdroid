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
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.time.LocalDate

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
    fun tagsOfBookAreShownInState() = runTest(dispatcher) {
        // Теги общие у книг и фильмов — карточка книги показывает их так же,
        // как карточка фильма.
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val tagId = tagRepository.findOrCreate("фэнтези")
        tagRepository.attachToMedia(bookId, MediaType.BOOKS, tagId)

        val state = viewModelForBook(bookId).uiState.first { it.tags.isNotEmpty() }

        assertThat(state.tags).containsExactly("фэнтези")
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
