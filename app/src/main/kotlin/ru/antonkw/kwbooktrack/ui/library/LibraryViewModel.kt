package ru.antonkw.kwbooktrack.ui.library

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.BookStatus
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.media.MediaTypeStore
import ru.antonkw.kwbooktrack.data.media.LibrarySort
import ru.antonkw.kwbooktrack.data.media.extrasOfType
import ru.antonkw.kwbooktrack.data.media.mediaDates
import ru.antonkw.kwbooktrack.data.media.tagMatchedOwners
import ru.antonkw.kwbooktrack.data.progress.ReadingProgress
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.settings.SettingsStore
import ru.antonkw.kwbooktrack.data.time.toDayDate
import ru.antonkw.kwbooktrack.ui.common.PeriodOption
import ru.antonkw.kwbooktrack.ui.common.PeriodOptions
import javax.inject.Inject

/** Фильтр «Тип» для книг — по статусу прочтения. */
enum class BookFilterType(@StringRes val labelRes: Int) {
    ALL(R.string.filter_all),
    UNREAD(R.string.filter_unread),
    READING(R.string.filter_reading),
    FINISHED(R.string.filter_finished),
    PURCHASED(R.string.filter_purchased),
    /** Одолжены другим — период сужает по любой дате книги, как «Все». */
    LENT(R.string.field_is_lent),
}

/**
 * Фильтр «Тип» для фильмов.
 *
 * Отдельный набор: у фильма нет статуса прочтения, есть дата просмотра.
 */
enum class MovieFilterType(@StringRes val labelRes: Int) {
    ALL(R.string.filter_all),
    WATCHED(R.string.filter_watched),
    UNWATCHED(R.string.filter_unwatched),
}

/**
 * Фильтр «Тип» для сериалов — по прогрессу просмотра.
 *
 * Отдельный набор: у сериала нет даты просмотра, есть отметки просмотренных
 * эпизодов.
 */
enum class SeriesFilterType(@StringRes val labelRes: Int) {
    ALL(R.string.filter_all),
    WATCHING(R.string.filter_watching),
    WATCHED(R.string.filter_watched),
    UNWATCHED(R.string.filter_unwatched),
}

/** Запись списка: книга, фильм или сериал. */
sealed interface LibraryItem {
    val id: Long

    data class Book(
        val book: BookEntity,
        val pagesRead: Int,
        val progressPercent: Int,
    ) : LibraryItem {
        override val id: Long get() = book.id
    }

    data class Movie(val movie: MovieEntity) : LibraryItem {
        override val id: Long get() = movie.id
    }

    /** Сериал: сколько эпизодов просмотрено и где остановились. */
    data class Series(
        val movie: MovieEntity,
        /** Сколько сезонов у сериала. */
        val seasonsCount: Int,
        val watchedEpisodes: Int,
        val totalEpisodes: Int,
        /** Состояние по просмотру — по правилу [SeriesProgress]. */
        val state: SeriesProgress.State,
        val currentSeason: Int?,
        val currentEpisode: Int?,
    ) : LibraryItem {
        override val id: Long get() = movie.id
    }
}

/**
 * Состояние фильтров списка.
 *
 * Фильтры книг и фильмов живут рядом, но не мешают друг другу: переключил
 * тип носителя — вернулся к книгам, и их фильтр остался прежним.
 */
data class LibraryFilterState(
    val period: PeriodOption = PeriodOption.allTime(),
    val bookType: BookFilterType = BookFilterType.ALL,
    val movieType: MovieFilterType = MovieFilterType.ALL,
    val seriesType: SeriesFilterType = SeriesFilterType.ALL,
    /** Тип носителя, к которому относится содержимое списка. */
    val mediaType: MediaType = MediaType.BOOKS,
) {
    /**
     * Активен ли фильтр **для текущего типа носителя**.
     *
     * Фильтры книг и фильмов живут рядом, но не мешают друг другу: книжный
     * фильтр не должен показывать «Сбросить» в режиме фильмов — там сбрасывать
     * нечего, и кнопка только вводила бы в заблуждение.
     */
    val isActive: Boolean
        get() = !period.isAllTime || when (mediaType) {
            MediaType.BOOKS -> bookType != BookFilterType.ALL
            MediaType.MOVIES -> movieType != MovieFilterType.ALL
            MediaType.SERIALS -> seriesType != SeriesFilterType.ALL
        }
}

sealed interface LibraryUiState {
    data object Loading : LibraryUiState

    data class Loaded(
        val items: List<LibraryItem>,
        /** Тип носителя, к которому относится содержимое. */
        val mediaType: MediaType,
        val query: String,
        val filter: LibraryFilterState,
    ) : LibraryUiState
}

/**
 * Список библиотеки — книги или фильмы, в зависимости от текущего типа
 * носителя ([MediaTypeStore]).
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val bookRepository: BookRepository,
    private val movieRepository: MovieRepository,
    private val sessionRepository: SessionRepository,
    private val mediaDateRepository: MediaDateRepository,
    private val mediaTypeStore: MediaTypeStore,
    private val savedStateHandle: SavedStateHandle,
    private val tagRepository: TagRepository,
    private val seriesRepository: SeriesRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    private val query = MutableStateFlow(savedStateHandle.get<String>(KEY_QUERY) ?: "")

    /** Текущий тип носителя — общий для списка, календаря и статистики. */
    val currentMediaType: StateFlow<MediaType> = mediaTypeStore.type

    /** Раскладка списка; у книг, фильмов и сериалов она своя и переживает перезапуск. */
    private val isGrid = MutableStateFlow(settings.gridLayout(currentMediaType.value))

    /** Порядок списка — тоже свой у каждого типа носителя. */
    private val order = MutableStateFlow(readOrder(currentMediaType.value))

    private val bookFilter = MutableStateFlow(readBookFilter())
    private val movieFilter = MutableStateFlow(readMovieFilter())
    private val seriesFilter = MutableStateFlow(readSeriesFilter())
    private val period = MutableStateFlow(readPeriod())

    /** Фильтры по типу носителя — одним потоком: у combine пять аргументов. */
    private val typeFilters = combine(bookFilter, movieFilter, seriesFilter) { bf, mf, sf ->
        Triple(bf, mf, sf)
    }

    init {
        // Переключил тип носителя — вернулась его раскладка и его порядок.
        viewModelScope.launch {
            currentMediaType.collect { type ->
                isGrid.value = settings.gridLayout(type)
                order.value = readOrder(type)
            }
        }
    }

    /** Порядок списка для типа носителя — из настроек. */
    private fun readOrder(type: MediaType): LibraryOrder {
        val sort = settings.sort(type)
        return LibraryOrder(sort, settings.sortDescending(type, sort))
    }

    /**
     * Период хранится датой начала и флагом «весь год»: из них он
     * восстанавливается однозначно. Ноль — «всё время».
     */
    private fun readPeriod(): PeriodOption {
        val start = savedStateHandle.get<Long>(KEY_PERIOD_START) ?: 0L
        if (start <= 0L) return PeriodOption.allTime()
        val date = start.toDayDate()
        return if (savedStateHandle.get<Boolean>(KEY_PERIOD_WHOLE_YEAR) == true) {
            PeriodOption.year(date.year)
        } else {
            PeriodOption.month(date.year, date.monthValue, PeriodOptions.monthRes(date.monthValue))
        }
    }

    private fun writePeriod(option: PeriodOption) {
        savedStateHandle[KEY_PERIOD_START] = option.startMillis ?: 0L
        savedStateHandle[KEY_PERIOD_WHOLE_YEAR] = option.wholeYear
    }

    private fun readBookFilter(): BookFilterType =
        runCatching {
            BookFilterType.valueOf(savedStateHandle.get<String>(KEY_BOOK_FILTER) ?: BookFilterType.ALL.name)
        }.getOrDefault(BookFilterType.ALL)

    private fun readMovieFilter(): MovieFilterType =
        runCatching {
            MovieFilterType.valueOf(savedStateHandle.get<String>(KEY_MOVIE_FILTER) ?: MovieFilterType.ALL.name)
        }.getOrDefault(MovieFilterType.ALL)

    private fun readSeriesFilter(): SeriesFilterType =
        runCatching {
            SeriesFilterType.valueOf(savedStateHandle.get<String>(KEY_SERIES_FILTER) ?: SeriesFilterType.ALL.name)
        }.getOrDefault(SeriesFilterType.ALL)

    private fun attachProgress(
        books: List<BookEntity>,
        sessions: List<ReadingSessionEntity>,
    ): List<LibraryItem.Book> {
        val sessionsByBook = sessions.groupBy { it.bookId }
        return books.map { book ->
            val pages = ReadingProgress.pagesRead(book, sessionsByBook[book.id].orEmpty())
            val pct = if (book.pageCount != null && book.pageCount > 0) {
                (pages.coerceAtMost(book.pageCount) * 100 / book.pageCount)
            } else 0
            LibraryItem.Book(book, pages, pct)
        }
    }

    private fun applyBookFilters(
        books: List<BookEntity>,
        filters: Filters,
        extraDates: Map<Long, List<Long>> = emptyMap(),
    ): List<BookEntity> =
        books.filter { book ->
            when (filters.bookFilter) {
                // Период сужает любой тип фильтра: «Все» — по любой дате книги,
                // «В процессе» — по дате начала чтения или покупки. Книга без
                // дат не попадает ни в какой ограниченный период.
                BookFilterType.ALL -> filters.period.matchesAny(
                    *readDates(book, extraDates).plus(book.startedAt).plus(book.purchaseDate).toTypedArray(),
                )
                // «Не прочитано» — обратная сторона «Прочитано»: всё, что ещё
                // не дочитано (к прочтению, в процессе, брошено). Период для
                // такой книги — по дате начала чтения или покупки.
                BookFilterType.UNREAD ->
                    book.status != BookStatus.FINISHED &&
                        filters.period.matchesAny(book.startedAt, book.purchaseDate)
                BookFilterType.FINISHED ->
                    book.status == BookStatus.FINISHED &&
                        readDates(book, extraDates).any { filters.period.matches(it) }
                BookFilterType.READING ->
                    book.status == BookStatus.READING &&
                        filters.period.matchesAny(book.startedAt, book.purchaseDate)
                BookFilterType.PURCHASED -> filters.period.matches(book.purchaseDate)
                BookFilterType.LENT ->
                    book.isLent && filters.period.matchesAny(
                        *readDates(book, extraDates).plus(book.startedAt).plus(book.purchaseDate).toTypedArray(),
                    )
            }
        }

    private fun applyMovieFilters(
        movies: List<MovieEntity>,
        filters: Filters,
        extraDates: Map<Long, List<Long>> = emptyMap(),
    ): List<MovieEntity> =
        movies.filter { movie ->
            // Даты просмотра: основная плюс дополнительные. Пересмотренный
            // фильм попадает в период любой своей даты.
            val dates = mediaDates(movie.watchedAt, extraDates[movie.id].orEmpty())
            when (filters.movieFilter) {
                // Фильм без даты просмотра — это фильм, который добавили
                // вручную и ещё не смотрели: под фильтром «Все» он виден, а в
                // ограниченный период не попадает (даты нет — не сказать, что
                // он туда относится).
                MovieFilterType.ALL -> filters.period.matchesAny(*dates.toTypedArray())
                MovieFilterType.WATCHED ->
                    dates.isNotEmpty() && dates.any { filters.period.matches(it) }
                MovieFilterType.UNWATCHED ->
                    dates.isEmpty() && filters.period.isAllTime
            }
        }

    val uiState: StateFlow<LibraryUiState> = combine(
        query.debounce(150),
        typeFilters,
        period,
        order,
    ) { q, tf, p, o -> Filters(q, tf.first, tf.second, tf.third, p, o) }
        .flatMapLatest { filters -> load(filters) }
        .onStart { emit(LibraryUiState.Loading) }
        .catch { e ->
            // Ошибка базы не должна выглядеть как «библиотека пуста»: молчаливый
            // catch прятал сломанную миграцию, и человек видел пустую
            // библиотеку вместо ошибки. Пишем в лог, что именно сломалось.
            Log.e(TAG, "не удалось прочитать библиотеку", e)
            emit(
                LibraryUiState.Loaded(
                    items = emptyList(),
                    mediaType = currentMediaType.value,
                    query = query.value,
                    filter = filterState(),
                ),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)

    /** Содержимое списка — по текущему типу носителя. */
    private fun load(filters: Filters): Flow<LibraryUiState> =
        currentMediaType.flatMapLatest { type ->
            // Поиск по тегам: совпадения ищутся в Kotlin, а сюда приходят
            // готовые id — SQLite не складывает регистр кириллицы. Пустой
            // запрос тегов не касается: библиотека и так видна целиком.
            val tagIds = if (filters.query.isBlank()) {
                flowOf(emptySet<Long>())
            } else {
                tagRepository.observeAll().map { tags ->
                    tagMatchedOwners(tags, filters.query, type)
                }
            }
            when (type) {
                MediaType.MOVIES -> combine(
                    tagIds.flatMapLatest { ids ->
                        movieRepository.search(filters.query.trim(), ids)
                    },
                    mediaDateRepository.observeAll(),
                ) { movies, dates -> movieItems(filters, movies, dates) }
                MediaType.SERIALS -> combine(
                    tagIds.flatMapLatest { ids ->
                        movieRepository.search(filters.query.trim(), ids, MediaKind.SERIES)
                    },
                    seriesRepository.observeAllEpisodes(),
                    seriesRepository.observeAllWatches(),
                    seriesRepository.observeAllSeasons(),
                    mediaDateRepository.observeAll(),
                ) { series, episodes, watches, seasons, dates ->
                    seriesItems(filters, series, episodes, watches, seasons, dates)
                }
                MediaType.BOOKS -> combine(
                    tagIds.flatMapLatest { ids ->
                        bookRepository.search(filters.query.trim(), ids)
                    },
                    sessionRepository.observeAll(),
                    mediaDateRepository.observeAll(),
                ) { books, sessions, dates -> bookItems(filters, books, sessions, dates) }
            }
        }

    private fun bookItems(
        filters: Filters,
        books: List<BookEntity>,
        sessions: List<ReadingSessionEntity>,
        dates: List<ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity>,
    ): LibraryUiState {
        val extraDates = extraDatesOf(dates, MediaType.BOOKS)
        return LibraryUiState.Loaded(
            items = attachProgress(
                applyBookFilters(books, filters, extraDates),
                sessions,
            ).sortedWith(bookComparator(filters.order, extraDates)),
            mediaType = MediaType.BOOKS,
            query = filters.query,
            filter = filterState(filters),
        )
    }

    private fun movieItems(
        filters: Filters,
        movies: List<MovieEntity>,
        dates: List<ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity>,
    ): LibraryUiState {
        val extraDates = extraDatesOf(dates, MediaType.MOVIES)
        return LibraryUiState.Loaded(
            items = applyMovieFilters(movies, filters, extraDates)
                .map { LibraryItem.Movie(it) }
                .sortedWith(movieComparator(filters.order, extraDates)),
            mediaType = MediaType.MOVIES,
            query = filters.query,
            filter = filterState(filters),
        )
    }

    /**
     * Сериалы списка — с прогрессом.
     *
     * «Текущий» эпизод — максимум по паре `(сезон, эпизод)`: так же, как на
     * карточке сериала.
     *
     * Дата просмотра сериала — и в самой записи, и в дополнительных датах:
     * сериал с датой просмотра, но без отметок эпизодов, считается
     * просмотренным целиком (см. [SeriesProgress]).
     */
    private fun seriesItems(
        filters: Filters,
        series: List<MovieEntity>,
        episodes: List<SeriesEpisodeEntity>,
        watches: List<EpisodeWatchEntity>,
        seasons: List<SeriesSeasonEntity>,
        dates: List<MediaDateEntity>,
    ): LibraryUiState {
        val episodesBySeries = episodes.groupBy { it.seriesId }
        val watchesBySeries = watches.groupBy { it.seriesId }
        val seasonsBySeries = seasons.groupBy { it.seriesId }
        val extraDates = extrasOfType(dates, MediaType.SERIALS)
        // Даты просмотра сериала: свои плюс даты отмеченных эпизодов.
        val datesBySeries = watches.groupBy { it.seriesId }
            .mapValues { (_, list) -> list.map { it.watchedAt } }
            .toMutableMap()
        series.forEach { movie ->
            val own = listOfNotNull(movie.watchedAt) + extraDates[movie.id].orEmpty()
            datesBySeries[movie.id] = (datesBySeries[movie.id].orEmpty() + own).sorted()
        }
        val items = series.map { movie ->
            val seriesWatches = watchesBySeries[movie.id].orEmpty()
            // Отметка без строки эпизода прогрессом не считается: эпизод мог
            // быть убран из набора, а отметка осталась.
            val liveWatches = SeriesProgress.liveWatches(
                seasonsBySeries[movie.id].orEmpty(),
                episodesBySeries[movie.id].orEmpty(),
                seriesWatches,
            )
            val current = liveWatches.maxWithOrNull(
                compareBy({ it.seasonNumber }, { it.episodeNumber }),
            )
            val total = episodesBySeries[movie.id].orEmpty().size
            val marked = liveWatches.size
            val hasDate = movie.watchedAt != null || extraDates[movie.id].orEmpty().isNotEmpty()
            LibraryItem.Series(
                movie = movie,
                seasonsCount = seasonsBySeries[movie.id].orEmpty().size,
                watchedEpisodes = SeriesProgress.watchedEpisodes(total, marked, hasDate),
                totalEpisodes = total,
                state = SeriesProgress.state(total, marked, hasDate),
                currentSeason = current?.seasonNumber,
                currentEpisode = current?.episodeNumber,
            )
        }
        // Порядок списка — по выбранной сортировке; у сериалов по умолчанию
        // по дате просмотра, так что те, что смотрят сейчас, стоят сверху.
        return LibraryUiState.Loaded(
            items = applySeriesFilters(items, filters, datesBySeries)
                .sortedWith(seriesComparator(filters.order, datesBySeries)),
            mediaType = MediaType.SERIALS,
            query = filters.query,
            filter = filterState(filters),
        )
    }

    /**
     * Фильтры сериалов: по прогрессу и по периоду.
     *
     * Период — по датам просмотра: и по датам отмеченных эпизодов, и по
     * дате просмотра самого сериала.
     */
    private fun applySeriesFilters(
        items: List<LibraryItem.Series>,
        filters: Filters,
        datesBySeries: Map<Long, List<Long>>,
    ): List<LibraryItem.Series> =
        items.filter { item ->
            val typeOk = when (filters.seriesFilter) {
                SeriesFilterType.ALL -> true
                SeriesFilterType.WATCHING -> item.state == SeriesProgress.State.WATCHING
                SeriesFilterType.WATCHED -> item.state == SeriesProgress.State.WATCHED
                SeriesFilterType.UNWATCHED -> item.state == SeriesProgress.State.UNWATCHED
            }
            val dates = datesBySeries[item.id].orEmpty()
            typeOk && filters.period.matchesAny(*dates.toTypedArray())
        }

    /** Дополнительные даты владельцев — по id, для нужного типа носителя. */
    private fun extraDatesOf(
        dates: List<ru.antonkw.kwbooktrack.data.db.entity.MediaDateEntity>,
        mediaType: MediaType,
    ): Map<Long, List<Long>> = extrasOfType(dates, mediaType)

    /** Даты прочтения книги: основная плюс дополнительные. */
    private fun readDates(book: BookEntity, extraDates: Map<Long, List<Long>>): List<Long> =
        mediaDates(book.finishedAt, extraDates[book.id].orEmpty())

    val currentQuery: StateFlow<String> = query
    val currentLayout: StateFlow<Boolean> = isGrid
    /** Выбранный порядок списка: вид сортировки и направление. */
    val currentOrder: StateFlow<LibraryOrder> = order
    val currentBookFilter: StateFlow<BookFilterType> = bookFilter
    val currentMovieFilter: StateFlow<MovieFilterType> = movieFilter
    val currentSeriesFilter: StateFlow<SeriesFilterType> = seriesFilter
    val currentPeriod: StateFlow<PeriodOption> = period

    /** Фильтры для показа: тип-специфичный фильтр берётся по текущему носителю. */
    val currentFilter: StateFlow<LibraryFilterState> =
        combine(period, typeFilters, currentMediaType) { p, tf, mt ->
            LibraryFilterState(p, tf.first, tf.second, tf.third, mt)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryFilterState())

    fun setQuery(value: String) {
        query.value = value
        savedStateHandle[KEY_QUERY] = value
    }

    /** Раскладка: плитка или список. Своя у каждого типа носителя. */
    fun setLayout(grid: Boolean) {
        val type = currentMediaType.value
        settings.setGridLayout(type, grid)
        isGrid.value = grid
    }

    /** Порядок списка — вид сортировки. */
    fun setSort(sort: LibrarySort) {
        val type = currentMediaType.value
        settings.setSort(type, sort)
        // Направление — своё у каждой сортировки: выбранное для «по
        // алфавиту» не значит выбранное для «по дате».
        order.value = LibraryOrder(sort, settings.sortDescending(type, sort))
    }

    /** Направление сортировки: по возрастанию или по убыванию. */
    fun setDescending(descending: Boolean) {
        val type = currentMediaType.value
        settings.setSortDescending(type, order.value.sort, descending)
        order.value = order.value.copy(descending = descending)
    }

    fun setMediaType(type: MediaType) {
        mediaTypeStore.set(type)
    }

    fun setBookFilter(value: BookFilterType) {
        bookFilter.value = value
        savedStateHandle[KEY_BOOK_FILTER] = value.name
    }

    fun setMovieFilter(value: MovieFilterType) {
        movieFilter.value = value
        savedStateHandle[KEY_MOVIE_FILTER] = value.name
    }

    fun setSeriesFilter(value: SeriesFilterType) {
        seriesFilter.value = value
        savedStateHandle[KEY_SERIES_FILTER] = value.name
    }

    fun setPeriod(option: PeriodOption) {
        period.value = option
        writePeriod(option)
    }

    /** Сброс фильтров — только для текущего типа носителя. */
    fun clearFilters() {
        when (currentMediaType.value) {
            MediaType.MOVIES -> movieFilter.value = MovieFilterType.ALL
            MediaType.SERIALS -> seriesFilter.value = SeriesFilterType.ALL
            else -> bookFilter.value = BookFilterType.ALL
        }
        setPeriod(PeriodOption.allTime())
    }

    private fun filterState(filters: Filters = currentFilters()): LibraryFilterState =
        LibraryFilterState(
            filters.period,
            filters.bookFilter,
            filters.movieFilter,
            filters.seriesFilter,
            currentMediaType.value,
        )

    private fun currentFilters() = Filters(
        query.value,
        bookFilter.value,
        movieFilter.value,
        seriesFilter.value,
        period.value,
        order.value,
    )

    /** Снимок фильтров — для combine: семи потоков в один combine не положить. */
    private data class Filters(
        val query: String,
        val bookFilter: BookFilterType,
        val movieFilter: MovieFilterType,
        val seriesFilter: SeriesFilterType,
        val period: PeriodOption,
        val order: LibraryOrder,
    )

    companion object {
        private const val TAG = "LibraryViewModel"
        private const val KEY_QUERY = "query"
        private const val KEY_BOOK_FILTER = "bookFilter"
        private const val KEY_MOVIE_FILTER = "movieFilter"
        private const val KEY_SERIES_FILTER = "seriesFilter"
        private const val KEY_PERIOD_START = "periodStart"
        private const val KEY_PERIOD_WHOLE_YEAR = "periodWholeYear"
    }
}
