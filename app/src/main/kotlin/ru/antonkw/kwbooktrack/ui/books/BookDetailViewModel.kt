package ru.antonkw.kwbooktrack.ui.books

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.media.mediaDates
import ru.antonkw.kwbooktrack.data.progress.ReadingProgress
import ru.antonkw.kwbooktrack.data.time.toDayDate
import ru.antonkw.kwbooktrack.data.time.toDayMs
import ru.antonkw.kwbooktrack.data.time.toLocalDateTime
import ru.antonkw.kwbooktrack.data.time.toLocalDay
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.stats.StatsCalculator
import javax.inject.Inject

data class BookProgress(
    val pagesRead: Int,
    val totalPages: Int?,
    val percent: Int,
    val pagesRemaining: Int?,
)

data class BookDetailUiState(
    val book: BookEntity?,
    val sessions: List<ReadingSessionEntity>,
    val notes: List<NoteEntity>,
    val photos: List<PhotoEntity>,
    val progress: BookProgress,
    /** Даты прочтения — по возрастанию. */
    val dates: List<Long> = emptyList(),
    // Сколько страниц прочитано в каждой сессии журнала (id сессии -> страницы).
    val sessionDeltas: Map<Long, Int> = emptyMap(),
    /** Теги книги — как у фильма, теги общие. */
    val tags: List<String> = emptyList(),
    /** Все известные теги — подсказки при добавлении. */
    val allTags: List<String> = emptyList(),
    /** Уникальные календарные дни, когда книга читалась (по журналу). */
    val activeReadingDays: Int = 0,
    /** Дней от начала чтения до завершения, включая обе даты. */
    val totalReadingDays: Int? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val bookRepository: BookRepository,
    private val sessionRepository: SessionRepository,
    private val noteRepository: NoteRepository,
    private val photoRepository: PhotoRepository,
    private val tagRepository: TagRepository,
    private val mediaDateRepository: MediaDateRepository,
    private val database: KwBooktrackDatabase,
) : ViewModel() {

    private val bookId: Long = savedStateHandle.get<Long>(KEY_BOOK_ID) ?: -1L
    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    val uiState: StateFlow<BookDetailUiState> =
        if (bookId <= 0L) {
            flowOf(BookDetailUiState(null, emptyList(), emptyList(), emptyList(), BookProgress(0, null, 0, null)))
                .stateIn(viewModelScope, SharingStarted.Eagerly, emptyState())
        } else {
            combine(
                bookRepository.observeById(bookId),
                sessionRepository.observeByBook(bookId),
                noteRepository.observeByMedia(bookId, MediaType.BOOKS),
                photoRepository.observeByMedia(bookId, MediaType.BOOKS),
                // Теги, их подсказки и даты — одним потоком: у combine пять
                // аргументов.
                combine(
                    tagRepository.observeTagsOfMedia(bookId, MediaType.BOOKS),
                    tagRepository.observeAllNames(),
                    mediaDateRepository.observeFor(bookId, MediaType.BOOKS),
                ) { tags, allTags, extraDates -> Triple(tags, allTags, extraDates) },
            ) { book, sessions, notes, photos, tagsAndDates ->
                val progress = computeProgress(book, sessions)
                // Даты прочтения: основная плюс дополнительные.
                val dates = mediaDates(book?.finishedAt, tagsAndDates.third.map { it.date })
                BookDetailUiState(
                    book,
                    sessions,
                    notes,
                    photos,
                    progress,
                    dates,
                    StatsCalculator.sessionDeltas(sessions),
                    tagsAndDates.first,
                    tagsAndDates.second,
                    countReadingDays(sessions),
                    totalReadingDays(book, sessions),
                )
            }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyState())
        }

    suspend fun setCurrentPage(page: Int) {
        val now = System.currentTimeMillis()
        val book = bookRepository.findById(bookId) ?: return
        // Повторное нажатие «Сохранить страницу» с тем же номером не создаёт
        // запись: журнал чтения забивался бы пустыми сессиями с нулевой
        // дельтой, а «страниц прочитано» от них не меняется.
        // Статус обновляем и когда страница не изменилась: книга с
        // импортированными сессиями может быть ещё не «читаю», и сохранение
        // той же страницы раньше переводило её в READING.
        if (book.status != ru.antonkw.kwbooktrack.data.db.entity.BookStatus.FINISHED && page > 0) {
            bookRepository.update(
                book.copy(
                    status = ru.antonkw.kwbooktrack.data.db.entity.BookStatus.READING,
                    // Дата начала чтения — дата, а не момент времени.
                    startedAt = book.startedAt ?: LocalDate.now().toDayMs(),
                    updatedAt = now,
                ),
            )
        }
        val lastPage = sessionRepository.observeByBook(bookId).first()
            .firstOrNull { it.endPage != null }
            ?.endPage
        if (page == lastPage) return
        sessionRepository.insert(
            ReadingSessionEntity(
                bookId = bookId,
                startedAt = now,
                endPage = page,
                durationSec = null,
            ),
        )
    }

    /** Оценка: null — снять. Статус не трогаем: оценить можно и читаемую книгу. */
    suspend fun setRating(rating: Int?) {
        val book = bookRepository.findById(bookId) ?: return
        bookRepository.update(book.copy(rating = rating?.coerceIn(1, 5)))
    }

    /** «Одолжено» — галочка на карточке. Статус не трогаем. */
    suspend fun setLent(lent: Boolean) {
        val book = bookRepository.findById(bookId) ?: return
        bookRepository.update(book.copy(isLent = lent))
    }

    /**
     * Добавить дату прочтения — как «отметить просмотр» у фильма.
     *
     * Основная дата — самая ранняя (инвариант [mediaDates]): если добавляемая
     * раньше всех, она уходит в `finished_at`, прежняя основная — в
     * дополнительные. Транзакцией: иначе падение между записями оставило бы
     * дату без основной.
     */
    suspend fun addFinishDate(date: Long) {
        database.withTransaction {
            val book = bookRepository.findById(bookId) ?: return@withTransaction
            val extra = mediaDateRepository.getFor(bookId, MediaType.BOOKS)
            // distinct: повторное «отметить прочитанным» тем же днём не должно
            // добавлять вторую одинаковую дату.
            val dates = mediaDates(book.finishedAt, extra + date).distinct().sorted()
            bookRepository.update(
                book.copy(
                    status = ru.antonkw.kwbooktrack.data.db.entity.BookStatus.FINISHED,
                    finishedAt = dates.first(),
                ),
            )
            mediaDateRepository.replaceFor(bookId, MediaType.BOOKS, dates.drop(1))
        }
    }

    /** Правка страницы в записи журнала. */
    fun setSessionEndPage(sessionId: Long, page: Int) {
        viewModelScope.launch {
            val session = sessionRepository.findById(bookId, sessionId) ?: return@launch
            sessionRepository.update(session.copy(endPage = page))
        }
    }

    /** Правка даты записи журнала: время суток сохраняется. */
    fun setSessionDate(sessionId: Long, dayMs: Long) {
        viewModelScope.launch {
            database.withTransaction {
                val session = sessionRepository.findById(bookId, sessionId) ?: return@withTransaction
                val zone = ZoneId.systemDefault()
                val targetDay = dayMs.toDayDate()
                val oldStartLocal = session.startedAt.toLocalDateTime()
                val startedAt = targetDay
                    .atTime(oldStartLocal.toLocalTime())
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                // Конец пересобираем из локального времени суток, а не
                // сдвигом на shift: в зоне с переходом на летнее время
                // elapsed-сдвиг увёл бы время окончания на час.
                val endedAt = session.endedAt?.toLocalDateTime()?.let { oldEnd ->
                    val dayOffset = ChronoUnit.DAYS.between(
                        oldStartLocal.toLocalDate(),
                        oldEnd.toLocalDate(),
                    )
                    targetDay.plusDays(dayOffset)
                        .atTime(oldEnd.toLocalTime())
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli()
                }
                sessionRepository.update(
                    session.copy(
                        startedAt = startedAt,
                        endedAt = endedAt,
                    ),
                )
                syncStartedAt()
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            database.withTransaction {
                if (sessionRepository.deleteById(bookId, sessionId) > 0) syncStartedAt()
            }
        }
    }

    /** Держит дату начала в согласии с журналом после правки/удаления записи. */
    private suspend fun syncStartedAt() {
        val book = bookRepository.findById(bookId) ?: return
        val earliest = sessionRepository.getByBook(bookId)
            .asSequence()
            .map { it.startedAt }
            .filter { it > 0L }
            .minOrNull()
            ?.toLocalDay()
            ?.toDayMs()
        if (book.startedAt != earliest) {
            bookRepository.update(book.copy(startedAt = earliest))
        }
    }

    /** Привязать тег по имени — он появится на карточке сразу. */
    fun addTag(name: String) {
        viewModelScope.launch {
            tagRepository.attach(bookId, MediaType.BOOKS, name)
        }
    }

    fun removeTag(name: String) {
        viewModelScope.launch {
            tagRepository.detach(bookId, MediaType.BOOKS, name)
        }
    }

    fun deleteBook() {
        viewModelScope.launch {
            // Файлы фото удаляет репозиторий: он читает пути до удаления
            // строк и снимает их с диска. Здесь второй раз удалять нечего —
            // два места с одной логикой расходятся при правке.
            bookRepository.deleteById(bookId)
            _deleted.value = true
        }
    }

    private fun computeProgress(book: BookEntity?, sessions: List<ReadingSessionEntity>): BookProgress {
        if (book == null) return BookProgress(0, null, 0, null)
        val pagesRead = ReadingProgress.pagesRead(book, sessions)
        val total = book.pageCount
        val percent = if (total != null && total > 0) (pagesRead.coerceAtMost(total) * 100 / total) else 0
        val remaining = total?.let { (it - pagesRead).coerceAtLeast(0) }
        return BookProgress(pagesRead, total, percent, remaining)
    }

    /** Дни, когда книга читалась: уникальные календарные дни сессий журнала. */
    private fun countReadingDays(sessions: List<ReadingSessionEntity>): Int =
        sessions.asSequence()
            .map { it.startedAt }
            .filter { it > 0L }
            .map { it.toLocalDay() }
            .distinct()
            .count()

    /**
     * Сколько календарных дней прошло от начала чтения до завершения (включая
     * обе даты). Если дата начала не заполнена — от самого раннего дня журнала.
     */
    private fun totalReadingDays(
        book: BookEntity?,
        sessions: List<ReadingSessionEntity>,
    ): Int? {
        val end = book?.finishedAt?.toDayDate() ?: return null
        val start = listOfNotNull(
            book.startedAt?.toDayDate(),
            sessions.asSequence()
                .map { it.startedAt }
                .filter { it > 0L }
                .map { it.toLocalDay() }
                .minOrNull(),
        ).minOrNull() ?: return null
        if (end.isBefore(start)) return null
        return ChronoUnit.DAYS.between(start, end).toInt() + 1
    }

    private fun emptyState() = BookDetailUiState(null, emptyList(), emptyList(), emptyList(), BookProgress(0, null, 0, null))

    companion object {
        const val KEY_BOOK_ID = "bookId"
    }
}
