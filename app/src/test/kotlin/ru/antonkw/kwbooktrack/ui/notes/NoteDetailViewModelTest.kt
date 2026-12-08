package ru.antonkw.kwbooktrack.ui.notes

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.NoOpCoverStorage
import ru.antonkw.kwbooktrack.data.NoOpPhotoStorage
import ru.antonkw.kwbooktrack.data.TestDb
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteKind
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository

/**
 * Карточка заметки: заголовок и подпись владельца.
 *
 * Сериал — не книга: его строка лежит в таблице `movies`, и искать его в
 * книгах значило показывать чужую книгу (или «книгу удалили»).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NoteDetailViewModelTest {
    private lateinit var db: KwBooktrackDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var movieRepository: MovieRepository
    private lateinit var noteRepository: NoteRepository
    private lateinit var photoRepository: PhotoRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestDb.createInMemory(ApplicationProvider.getApplicationContext())
        photoRepository = PhotoRepository(db.photoDao(), NoOpPhotoStorage)
        bookRepository = BookRepository(db.bookDao(), db.tagDao(), NoOpCoverStorage, photoRepository)
        movieRepository = MovieRepository(db.movieDao(), NoOpCoverStorage, photoRepository)
        noteRepository = NoteRepository(db.noteDao(), NoOpPhotoStorage)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun seriesNoteShowsTheSeriesNotTheBookWithTheSameId() = runTest(dispatcher) {
        val bookId = bookRepository.insert(
            BookEntity(title = "Dune", author = "Herbert", createdAt = 0L, updatedAt = 0L),
        )
        val seriesId = movieRepository.insert(
            MovieEntity(
                id = bookId,
                title = "Тьма",
                director = "Вендель",
                kind = MediaKind.SERIES,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )
        val noteId = noteRepository.insert(
            NoteEntity(
                mediaId = seriesId,
                mediaType = MediaType.SERIALS,
                bodyMd = "Note",
                kind = NoteKind.NOTE,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )

        val vm = viewModel()
        vm.load(noteId)
        val state = vm.state.first { it is NoteDetailUiState.Loaded } as NoteDetailUiState.Loaded

        assertThat(state.mediaTitle).isEqualTo("Тьма")
        assertThat(state.mediaSubtitle).isEqualTo("Вендель")
    }

    @Test
    fun deletedSeriesNoteHasNoTitle() = runTest(dispatcher) {
        // Владельца удалили — заголовок подставляет экран (строки ресурсов),
        // а ViewModel оставляет null.
        val noteId = noteRepository.insert(
            NoteEntity(
                mediaId = 404L,
                mediaType = MediaType.SERIALS,
                bodyMd = "Note",
                kind = NoteKind.NOTE,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )

        val vm = viewModel()
        vm.load(noteId)
        val state = vm.state.first { it is NoteDetailUiState.Loaded } as NoteDetailUiState.Loaded

        assertThat(state.mediaTitle).isNull()
    }

    private fun viewModel() = NoteDetailViewModel(
        noteRepository,
        bookRepository,
        movieRepository,
        photoRepository,
    )
}
