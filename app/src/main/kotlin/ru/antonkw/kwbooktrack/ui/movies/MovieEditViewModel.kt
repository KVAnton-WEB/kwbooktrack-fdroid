package ru.antonkw.kwbooktrack.ui.movies

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaSource
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.SaveMovieUseCase
import ru.antonkw.kwbooktrack.data.repository.SaveSeriesUseCase
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.SeasonWithEpisodes
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.storage.CoverStorage
import ru.antonkw.kwbooktrack.data.time.toDayDate
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Ошибка сохранения фильма — текст подставляет экран, как у книги. */
enum class MovieEditError {
    /** Дата введена, но не разобралась — молча терять её нельзя. */
    INVALID_DATE,

    /** Сезон или эпизод без номера, либо номер повторился. */
    INVALID_SEASON,
}

/** Строка формы эпизода сериала. */
data class EpisodeForm(
    val number: String = "",
    val title: String = "",
    val originalTitle: String = "",
    val duration: String = "",
    val airDate: String = "",
)

/** Строка формы сезона сериала вместе со своими эпизодами. */
data class SeasonForm(
    val number: String = "",
    val title: String = "",
    val episodes: List<EpisodeForm> = emptyList(),
)

/** Состояние формы редактирования фильма. */
data class MovieEditState(
    val title: String = "",
    val originalTitle: String = "",
    val year: String = "",
    val genre: String = "",
    val nationality: String = "",
    val director: String = "",
    val cast: String = "",
    val duration: String = "",
    val rating: Int? = null,
    /** Даты просмотра — по одной на поле. Основная (самая ранняя) — первая. */
    val watchedDates: List<String> = listOf(""),
    val url: String = "",
    val isDownloaded: Boolean = false,
    val plot: String = "",
    val coverPath: String? = null,
    /** Сезоны и эпизоды сериала — у фильма их нет. */
    val seasons: List<SeasonForm> = emptyList(),
    /** Фильм это или сериал: от вида записи зависит форма и сохранение. */
    val kind: MediaKind = MediaKind.MOVIE,
    val saved: Boolean = false,
    val loading: Boolean = false,
    val error: MovieEditError? = null,
    /**
     * Растёт с каждой ошибкой сохранения: StateFlow склеивает равные
     * значения, и без него повторный Save не показал бы snackbar снова.
     */
    val errorNonce: Int = 0,
)

/**
 * Создание и редактирование фильма — по образцу [ru.antonkw.kwbooktrack.ui.add.AddBookViewModel].
 *
 * Поля фильма: название, оригинальное название, год, жанры, страна, режиссёр,
 * актёры, продолжительность, рейтинг, дата просмотра, ссылка, сюжет и обложка.
 */
@HiltViewModel
class MovieEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val movieRepository: MovieRepository,
    private val mediaDateRepository: MediaDateRepository,
    private val saveMovieUseCase: SaveMovieUseCase,
    private val saveSeriesUseCase: SaveSeriesUseCase,
    private val seriesRepository: SeriesRepository,
    @ApplicationContext private val context: Context,
    private val coverStorage: CoverStorage,
) : ViewModel() {

    /** Фильм это или сериал — по маршруту. */
    private val kind: MediaKind = savedStateHandle.get<String>(KEY_MEDIA_KIND)
        ?.let { raw -> runCatching { MediaKind.valueOf(raw) }.getOrNull() }
        ?: MediaKind.MOVIE

    /** id правимой записи: фильма или сериала — маршруты разные. */
    private val editingMediaId: Long =
        savedStateHandle.get<Long>(KEY_MOVIE_ID) ?: savedStateHandle.get<Long>(KEY_SERIES_ID) ?: 0L
    val isEditing: Boolean = editingMediaId > 0L

    private val _state = MutableStateFlow(MovieEditState(loading = isEditing, kind = kind))
    val state: StateFlow<MovieEditState> = _state.asStateFlow()

    /** Обложка, сохранённая в БД до правки: её надо убрать, если её заменили. */
    private var originalCoverPath: String? = null

    /**
     * Снимок формы до правки — для вопроса «отменить изменения?».
     *
     * В режиме правки перезаписывается после загрузки фильма: пустая форма
     * делала бы её «грязной» сразу.
     */
    private var initialSnapshot: MovieEditState = MovieEditState(loading = isEditing, kind = kind)

    /** Идёт запись фильма: повторное «Сохранить» до её конца — no-op. */
    private var saving = false

    val isDirty: Boolean
        get() = _state.value.copy(saved = false, loading = false, error = null, errorNonce = 0) !=
            initialSnapshot.copy(saved = false, loading = false, error = null, errorNonce = 0)

    val hasInput: Boolean
        get() = _state.value.title.isNotBlank() || _state.value.originalTitle.isNotBlank() ||
            _state.value.year.isNotBlank() || _state.value.genre.isNotBlank() ||
            _state.value.nationality.isNotBlank() || _state.value.director.isNotBlank() ||
            _state.value.cast.isNotBlank() || _state.value.duration.isNotBlank() ||
            _state.value.url.isNotBlank() || _state.value.plot.isNotBlank() ||
            _state.value.rating != null || _state.value.isDownloaded ||
            _state.value.coverPath != null || _state.value.watchedDates.any { it.isNotBlank() }

    init {
        if (isEditing) {
            viewModelScope.launch {
                val movie = movieRepository.findById(editingMediaId) ?: return@launch
                originalCoverPath = movie.coverPath
                // У сериала даты — его собственные: они лежат с типом SERIALS.
                val mediaType = if (kind == MediaKind.SERIES) MediaType.SERIALS else MediaType.MOVIES
                _state.value = MovieEditState(
                    title = movie.title,
                    originalTitle = movie.originalTitle.orEmpty(),
                    year = movie.year?.toString().orEmpty(),
                    genre = movie.genre.orEmpty(),
                    nationality = movie.nationality.orEmpty(),
                    director = movie.director.orEmpty(),
                    cast = movie.cast.orEmpty(),
                    duration = movie.durationMin?.toString().orEmpty(),
                    rating = movie.rating,
                    watchedDates = loadWatchDates(movie.watchedAt, mediaDateRepository.getFor(movie.id, mediaType)),
                    url = movie.url.orEmpty(),
                    isDownloaded = movie.isDownloaded,
                    plot = movie.plot.orEmpty(),
                    coverPath = movie.coverPath,
                    seasons = if (kind == MediaKind.SERIES) loadSeasons(movie.id) else emptyList(),
                    kind = kind,
                    loading = false,
                )
                initialSnapshot = _state.value
            }
        }
    }

    /** Сезоны и эпизоды сериала — в форму. */
    private suspend fun loadSeasons(seriesId: Long): List<SeasonForm> {
        val seasons = seriesRepository.observeSeasons(seriesId).first()
        val episodes = seriesRepository.observeEpisodes(seriesId).first()
        val bySeason = episodes.groupBy { it.seasonId }
        return seasons.map { season ->
            SeasonForm(
                number = season.number.toString(),
                title = season.title.orEmpty(),
                episodes = bySeason[season.id].orEmpty().map { episode ->
                    EpisodeForm(
                        number = episode.number.toString(),
                        title = episode.title.orEmpty(),
                        originalTitle = episode.originalTitle.orEmpty(),
                        duration = episode.durationMin?.toString().orEmpty(),
                        airDate = episode.airDate?.let { DATE_FMT.format(it.toDayDate()) }.orEmpty(),
                    )
                },
            )
        }
    }

    fun setTitle(value: String) = update { copy(title = value) }
    fun setOriginalTitle(value: String) = update { copy(originalTitle = value) }
    fun setYear(value: String) = update { copy(year = value.filter { it.isDigit() }.take(4)) }
    fun setGenre(value: String) = update { copy(genre = value) }
    fun setNationality(value: String) = update { copy(nationality = value) }
    fun setDirector(value: String) = update { copy(director = value) }
    fun setCast(value: String) = update { copy(cast = value) }
    fun setDuration(value: String) = update { copy(duration = value.filter { it.isDigit() }) }
    fun setWatchedDate(index: Int, value: String) = update {
        copy(watchedDates = watchedDates.toMutableList().also { list ->
            if (index in list.indices) list[index] = value
        })
    }

    /** Ещё одно поле даты просмотра — пересмотр. */
    fun addWatchedDate() = update { copy(watchedDates = watchedDates + "") }

    /** Убрать поле даты. Последнее не убираем — вместо него пустое поле. */
    fun removeWatchedDate(index: Int) = update {
        copy(
            watchedDates = watchedDates.filterIndexed { i, _ -> i != index }
                .ifEmpty { listOf("") },
        )
    }
    /** Добавить сезон в форму. */
    fun addSeason() = update { copy(seasons = seasons + SeasonForm()) }

    fun removeSeason(index: Int) = update {
        copy(seasons = seasons.filterIndexed { i, _ -> i != index })
    }

    fun setSeasonNumber(index: Int, value: String) = update {
        copy(seasons = seasons.mapIndexed { i, s -> if (i == index) s.copy(number = value) else s })
    }

    fun setSeasonTitle(index: Int, value: String) = update {
        copy(seasons = seasons.mapIndexed { i, s -> if (i == index) s.copy(title = value) else s })
    }

    fun addEpisode(seasonIndex: Int) = update {
        copy(
            seasons = seasons.mapIndexed { i, s ->
                if (i == seasonIndex) s.copy(episodes = s.episodes + EpisodeForm()) else s
            },
        )
    }

    fun removeEpisode(seasonIndex: Int, episodeIndex: Int) = update {
        copy(
            seasons = seasons.mapIndexed { i, s ->
                if (i != seasonIndex) s
                else s.copy(episodes = s.episodes.filterIndexed { j, _ -> j != episodeIndex })
            },
        )
    }

    fun setEpisodeNumber(seasonIndex: Int, episodeIndex: Int, value: String) =
        updateEpisode(seasonIndex, episodeIndex) { copy(number = value) }

    fun setEpisodeTitle(seasonIndex: Int, episodeIndex: Int, value: String) =
        updateEpisode(seasonIndex, episodeIndex) { copy(title = value) }

    fun setEpisodeOriginalTitle(seasonIndex: Int, episodeIndex: Int, value: String) =
        updateEpisode(seasonIndex, episodeIndex) { copy(originalTitle = value) }

    fun setEpisodeDuration(seasonIndex: Int, episodeIndex: Int, value: String) =
        updateEpisode(seasonIndex, episodeIndex) { copy(duration = value.filter { it.isDigit() }) }

    fun setEpisodeAirDate(seasonIndex: Int, episodeIndex: Int, value: String) =
        updateEpisode(seasonIndex, episodeIndex) { copy(airDate = value) }

    private fun updateEpisode(
        seasonIndex: Int,
        episodeIndex: Int,
        block: EpisodeForm.() -> EpisodeForm,
    ) = update {
        copy(
            seasons = seasons.mapIndexed { i, season ->
                if (i != seasonIndex) season
                else season.copy(
                    episodes = season.episodes.mapIndexed { j, episode ->
                        if (j == episodeIndex) episode.block() else episode
                    },
                )
            },
        )
    }

    fun setUrl(value: String) = update { copy(url = value) }

    fun setPlot(value: String) = update { copy(plot = value) }
    fun setDownloaded(value: Boolean) = update { copy(isDownloaded = value) }
    fun setRating(value: Int?) = update { copy(rating = value) }

    /**
     * Временную обложку убираем, сохранённую — нет.
     *
     * Пользователь выбрал обложку и нажал «Назад»: файл `cover_{uuid}.webp`
     * остался бы в `filesDir/covers/` навсегда. Обложка, уже сохранённая в БД,
     * — источник истины, её удалять нельзя.
     */
    public override fun onCleared() {
        super.onCleared()
        val path = _state.value.coverPath
        if (path != null && path != originalCoverPath) {
            runCatching { File(path).delete() }
        }
    }

    /** Обложка из галереи: файл сохраняется, путь — в состояние. */
    fun attachCover(uri: Uri) {
        viewModelScope.launch {
            val previous = _state.value.coverPath
            val path = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    coverStorage.saveTemp(input, "jpg")
                }
            }.getOrNull() ?: return@launch
            // Прошлую временную обложку убираем: иначе выбор A, потом B
            // оставит A в covers/ навсегда. Сохранённую в БД — не трогаем.
            if (previous != null && previous != path && previous != originalCoverPath) {
                runCatching { File(previous).delete() }
            }
            update { copy(coverPath = path) }
        }
    }

    fun clearCover() {
        // Временный файл удаляем сразу, сохранённый — только после успешного
        // save(): «Отменить» не должно стирать обложку фильма.
        _state.value.coverPath
            ?.takeIf { it != originalCoverPath }
            ?.let { runCatching { File(it).delete() } }
        update { copy(coverPath = null) }
    }

    fun save() {
        val s = _state.value
        if (s.title.isBlank()) return
        // Повторное нажатие «Сохранить» не должно вставлять второй фильм:
        // у нового фильма isEditing = false, и save() идёт в insert.
        if (s.saved) return
        // Пока идёт запись, повторное нажатие — no-op. Флаг `saved` ставится
        // после транзакции, и в окне между ними второй вызов вставлял вторую
        // строку: у фильма нет уникального индекса, как у ISBN у книги.
        if (saving) return
        // Неразобранная дата — не «нет даты»: молча потерять введённое
        // значение нельзя, показываем ошибку (как в книжной форме).
        if (s.watchedDates.any { it.isNotBlank() && parseDate(it) == null }) {
            _state.value = s.copy(error = MovieEditError.INVALID_DATE, errorNonce = s.errorNonce + 1)
            return
        }
        // Сезон без номера, эпизод без номера или повторяющийся номер — ошибка
        // формы, а не «сезон без эпизодов»: молча пропустить его нельзя,
        // прогресс по нему считался бы неправильно.
        val seasons = if (kind == MediaKind.SERIES) buildSeasons(s.seasons) else null
        if (kind == MediaKind.SERIES && seasons == null) {
            _state.value = s.copy(error = MovieEditError.INVALID_SEASON, errorNonce = s.errorNonce + 1)
            return
        }
        saving = true
        viewModelScope.launch {
            try {
                val coverPath = s.coverPath
                // Основная дата — самая ранняя: из неё Tellico берёт первую дату.
                // Остальные — дополнительные.
                val dates = s.watchedDates.mapNotNull { parseDate(it) }.sorted()
                val form = MovieEntity(
                    id = if (isEditing) editingMediaId else 0L,
                    title = s.title.trim(),
                    originalTitle = s.originalTitle.trim().takeIf { it.isNotEmpty() },
                    year = s.year.toIntOrNull(),
                    genre = s.genre.trim().takeIf { it.isNotEmpty() },
                    nationality = s.nationality.trim().takeIf { it.isNotEmpty() },
                    director = s.director.trim().takeIf { it.isNotEmpty() },
                    cast = s.cast.trim().takeIf { it.isNotEmpty() },
                    durationMin = s.duration.toIntOrNull(),
                    rating = s.rating,
                    watchedAt = dates.firstOrNull(),
                    coverPath = coverPath,
                    plot = s.plot.trim().takeIf { it.isNotEmpty() },
                    comments = null,
                    url = s.url.trim().takeIf { it.isNotEmpty() },
                    isDownloaded = s.isDownloaded,
                    createdAt = 0L,
                    updatedAt = System.currentTimeMillis(),
                    source = MediaSource.MANUAL,
                    kind = kind,
                )
                val mediaId = if (isEditing) {
                    val existing = movieRepository.findById(editingMediaId) ?: return@launch
                    // Поля, которых в форме нет (комментарии Tellico, чужие
                    // поля, источник), сохраняем: правка названия не должна
                    // стирать то, что приехало из импорта.
                    saveRecord(
                        form.copy(
                            comments = existing.comments,
                            extraFields = existing.extraFields,
                            source = existing.source,
                            createdAt = existing.createdAt,
                        ),
                        dates.drop(1),
                        seasons,
                    )
                } else {
                    saveRecord(form, dates.drop(1), seasons)
                }
                if (mediaId <= 0L) return@launch
                // Прежняя обложка больше не нужна: путь новой — с UUID-именем.
                originalCoverPath
                    ?.takeIf { it != coverPath }
                    ?.let { coverStorage.delete(it) }
                originalCoverPath = coverPath
                _state.value = _state.value.copy(saved = true)
            } finally {
                saving = false
            }
        }
    }

    /** Запись фильма или сериала — по виду записи. */
    private suspend fun saveRecord(
        form: MovieEntity,
        dates: List<Long>,
        seasons: List<SeasonWithEpisodes>?,
    ): Long = if (kind == MediaKind.SERIES) {
        saveSeriesUseCase(form, seasons.orEmpty(), dates)
    } else {
        saveMovieUseCase(form, dates)
    }

    /**
     * Сезоны и эпизоды формы — в строки базы.
     *
     * null, если форма неверна: сезон без номера, эпизод без номера или
     * повторяющийся номер.
     */
    private fun buildSeasons(forms: List<SeasonForm>): List<SeasonWithEpisodes>? {
        val seasonNumbers = mutableSetOf<Int>()
        val result = mutableListOf<SeasonWithEpisodes>()
        for (form in forms) {
            // Номер сезона — положительный: нулевой и отрицательный — это
            // не «номер», а season без номера.
            val number = form.number.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
            if (!seasonNumbers.add(number)) return null
            val episodeNumbers = mutableSetOf<Int>()
            val episodes = form.episodes.map { episode ->
                val episodeNumber = episode.number.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
                if (!episodeNumbers.add(episodeNumber)) return null
                val airDateRaw = episode.airDate.trim()
                val airDate = if (airDateRaw.isEmpty()) null else parseDate(airDateRaw) ?: return null
                SeriesEpisodeEntity(
                    seasonId = 0L,
                    seriesId = 0L,
                    number = episodeNumber,
                    title = episode.title.trim().takeIf { it.isNotEmpty() },
                    originalTitle = episode.originalTitle.trim().takeIf { it.isNotEmpty() },
                    durationMin = episode.duration.trim().toIntOrNull(),
                    airDate = airDate,
                )
            }
            result += SeasonWithEpisodes(
                season = SeriesSeasonEntity(
                    seriesId = 0L,
                    number = number,
                    title = form.title.trim().takeIf { it.isNotEmpty() },
                    episodesCount = episodes.size,
                ),
                episodes = episodes,
            )
        }
        return result
    }

    /** Даты просмотра фильма — по возрастанию, в виде строк формы. */
    private fun loadWatchDates(primary: Long?, extra: List<Long>): List<String> {
        val dates = (listOfNotNull(primary) + extra).sorted()
        if (dates.isEmpty()) return listOf("")
        return dates.map { DATE_FMT.format(it.toDayDate()) }
    }

    private fun update(block: MovieEditState.() -> MovieEditState) {
        // Правка любого поля снимает прошлую ошибку «неверная дата».
        _state.value = _state.value.block().copy(error = null)
    }

    private fun parseDate(raw: String): Long? {
        if (raw.isBlank()) return null
        return runCatching { LocalDate.parse(raw, DATE_FMT).toDayMs() }.getOrNull()
    }

    companion object {
        const val KEY_MOVIE_ID = "movieId"

        /** id сериала — маршрут сериалов другой. */
        const val KEY_SERIES_ID = "seriesId"

        /** Вид записи: фильм или сериал. */
        const val KEY_MEDIA_KIND = "kind"

        private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
