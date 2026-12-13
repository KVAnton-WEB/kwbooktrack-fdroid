package ru.antonkw.kwbooktrack.ui.movies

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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity
import ru.antonkw.kwbooktrack.data.media.mediaDates
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.time.toDayMs
import java.time.LocalDate
import javax.inject.Inject

data class MovieDetailUiState(
    val movie: MovieEntity?,
    val notes: List<NoteEntity> = emptyList(),
    val photos: List<PhotoEntity> = emptyList(),
    val tags: List<String> = emptyList(),
    /** Все известные теги — подсказки при добавлении. */
    val allTags: List<String> = emptyList(),
    /** Даты просмотра — по возрастанию. */
    val dates: List<Long> = emptyList(),
    /** Прогресс сериала — у фильма пусто. */
    val seriesProgress: SeriesProgressUi? = null,
    /** Сезоны сериала с эпизодами — у фильма пусто. */
    val seasons: List<SeriesSeasonUi> = emptyList(),
)

/** Эпизод сериала в состоянии карточки. */
data class SeriesEpisodeUi(
    val number: Int,
    val title: String?,
    val originalTitle: String?,
    val durationMin: Int?,
    val watched: Boolean,
    val isCurrent: Boolean,
    /** Дата просмотра эпизода — у непросмотренного пусто. */
    val watchedAt: Long? = null,
)

/** Сезон сериала в состоянии карточки. */
data class SeriesSeasonUi(
    val number: Int,
    val title: String?,
    val episodes: List<SeriesEpisodeUi>,
    val watchedCount: Int,
)

/** Прогресс сериала: сколько сезонов, эпизодов и где остановились. */
data class SeriesProgressUi(
    val seasonsCount: Int,
    val episodesCount: Int,
    /** Просмотрено эпизодов — по правилу [SeriesProgress]. */
    val watchedCount: Int,
    /** Сколько эпизодов отмечено просмотренными вручную. */
    val markedCount: Int,
    val currentSeason: Int?,
    val currentEpisode: Int?,
)

/**
 * Карточка фильма.
 *
 * Заметки, цитаты, рецензия, теги и фото — те же самые, что у книги: у них
 * общая таблица, и «владелец» различается парой (id, тип).
 *
 * Сессий чтения нет: трекера страниц у фильма не бывает.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MovieDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val movieRepository: MovieRepository,
    private val noteRepository: NoteRepository,
    private val photoRepository: PhotoRepository,
    private val tagRepository: TagRepository,
    private val mediaDateRepository: MediaDateRepository,
    private val seriesRepository: SeriesRepository,
    private val database: ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase,
) : ViewModel() {

    /** Фильм это или сериал — по маршруту. */
    private val kind: MediaKind = savedStateHandle.get<String>(KEY_MEDIA_KIND)
        ?.let { raw -> runCatching { MediaKind.valueOf(raw) }.getOrNull() }
        ?: MediaKind.MOVIE

    /** У сериала заметки, фото, теги и даты — с типом SERIALS. */
    private val mediaType: MediaType =
        if (kind == MediaKind.SERIES) MediaType.SERIALS else MediaType.MOVIES

    private val movieId: Long =
        savedStateHandle.get<Long>(KEY_MOVIE_ID) ?: savedStateHandle.get<Long>(KEY_SERIES_ID) ?: -1L

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    val state: StateFlow<MovieDetailUiState> = combine(
        movieRepository.observeById(movieId),
        noteRepository.observeByMedia(movieId, mediaType),
        photoRepository.observeByMedia(movieId, mediaType),
        // Теги, их подсказки и даты — одним потоком: у combine пять аргументов.
        combine(
            tagRepository.observeTagsOfMedia(movieId, mediaType),
            tagRepository.observeAllNames(),
            mediaDateRepository.observeFor(movieId, mediaType),
        ) { tags, allTags, extraDates -> Triple(tags, allTags, extraDates) },
        // Сезоны, эпизоды и отметки просмотра — тоже одним потоком.
        combine(
            seriesRepository.observeSeasons(movieId),
            seriesRepository.observeEpisodes(movieId),
            seriesRepository.observeWatches(movieId),
        ) { seasons, episodes, watches -> Triple(seasons, episodes, watches) },
    ) { movie, notes, photos, tagsAndDates, seriesData ->
        val (tags, allTags, extraDates) = tagsAndDates
        val (seasons, episodes, watches) = seriesData
        val isSeries = movie?.kind == MediaKind.SERIES
        // Отметки просмотра — по паре (сезон, эпизод).
        val watched = watches.map { it.seasonNumber to it.episodeNumber }.toSet()
        // Отметка без строки эпизода прогрессом не считается.
        val liveWatches = SeriesProgress.liveWatches(seasons, episodes, watches)
        val marked = liveWatches.size
        // Дата просмотра — по той же паре: её правят в контекстном меню.
        val watchedAt = watches.associate { (it.seasonNumber to it.episodeNumber) to it.watchedAt }
        // Дата просмотра сериала: своей плюс дополнительные.
        val hasWatchDate = mediaDates(movie?.watchedAt, extraDates.map { it.date }).isNotEmpty()
        // «Текущий» — максимум по этой паре: отметка более раннего эпизода
        // не должна отматывать прогресс назад.
        val current = liveWatches.maxWithOrNull(compareBy({ it.seasonNumber }, { it.episodeNumber }))
        val seasonsUi = if (!isSeries) {
            emptyList()
        } else {
            seasons.map { season ->
                val seasonEpisodes = episodes.filter { it.seasonId == season.id }.sortedBy { it.number }
                SeriesSeasonUi(
                    number = season.number,
                    title = season.title,
                    episodes = seasonEpisodes.map { episode ->
                        SeriesEpisodeUi(
                            number = episode.number,
                            title = episode.title,
                            originalTitle = episode.originalTitle,
                            durationMin = episode.durationMin,
                            watched = (season.number to episode.number) in watched,
                            isCurrent = current != null &&
                                current.seasonNumber == season.number &&
                                current.episodeNumber == episode.number,
                            watchedAt = watchedAt[season.number to episode.number],
                        )
                    },
                    watchedCount = seasonEpisodes.count { (season.number to it.number) in watched },
                )
            }
        }
        MovieDetailUiState(
            movie = movie,
            notes = notes,
            photos = photos,
            tags = tags,
            allTags = allTags,
            // Даты просмотра: основная плюс дополнительные.
            dates = mediaDates(movie?.watchedAt, extraDates.map { it.date }),
            seriesProgress = if (isSeries) {
                SeriesProgressUi(
                    seasonsCount = seasons.size,
                    episodesCount = episodes.size,
                    watchedCount = SeriesProgress.watchedEpisodes(
                        episodes.size,
                        marked,
                        hasWatchDate,
                    ),
                    markedCount = marked,
                    currentSeason = current?.seasonNumber,
                    currentEpisode = current?.episodeNumber,
                )
            } else {
                null
            },
            seasons = seasonsUi,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MovieDetailUiState(null))

    /** Привязать тег по имени — он появится на карточке сразу. */
    fun addTag(name: String) {
        viewModelScope.launch {
            tagRepository.attach(movieId, mediaType, name)
        }
    }

    fun removeTag(name: String) {
        viewModelScope.launch {
            tagRepository.detach(movieId, mediaType, name)
        }
    }

    /**
     * Отметить просмотренным эпизод — и всё, что до него.
     *
     * Только у сериала: у фильма прогресса по эпизодам нет.
     */
    fun setProgress(seasonNumber: Int, episodeNumber: Int) {
        if (kind != MediaKind.SERIES) return
        viewModelScope.launch {
            seriesRepository.setProgress(
                movieId,
                seasonNumber,
                episodeNumber,
                LocalDate.now().toDayMs(),
            )
        }
    }

    /** Сбросить прогресс сериала: все отметки просмотра уходят. */
    fun clearProgress() {
        if (kind != MediaKind.SERIES) return
        viewModelScope.launch {
            seriesRepository.clearProgress(movieId)
        }
    }

    /**
     * Снять отметку просмотра одного эпизода.
     *
     * Только этот эпизод: остальные просмотренные остаются просмотренными.
     */
    fun unwatchEpisode(seasonNumber: Int, episodeNumber: Int) {
        if (kind != MediaKind.SERIES) return
        viewModelScope.launch {
            seriesRepository.clearWatch(movieId, seasonNumber, episodeNumber)
        }
    }

    /** Дата просмотра эпизода — правка существующей отметки. */
    fun setEpisodeWatchDate(seasonNumber: Int, episodeNumber: Int, date: Long) {
        if (kind != MediaKind.SERIES) return
        viewModelScope.launch {
            seriesRepository.setWatchDate(movieId, seasonNumber, episodeNumber, date)
        }
    }

    /**
     * Отметить просмотр датой.
     *
     * Основная дата — самая ранняя (инвариант [mediaDates]): если добавляемая
     * раньше всех, она уходит в `watched_at`, прежняя основная — в
     * дополнительные. Транзакцией: иначе падение между записями оставило бы
     * дату без основной.
     */
    fun addWatchDate(date: Long) {
        viewModelScope.launch {
            database.withTransaction {
                val movie = movieRepository.findById(movieId) ?: return@withTransaction
                val extra = mediaDateRepository.getFor(movieId, mediaType)
                // distinct: повторное «отметить просмотр» тем же днём не должно
                // добавлять вторую одинаковую дату.
                val dates = mediaDates(movie.watchedAt, extra + date).distinct()
                movieRepository.update(
                    movie.copy(
                        watchedAt = dates.first(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                mediaDateRepository.replaceFor(movieId, mediaType, dates.drop(1))
            }
        }
    }

    fun deleteMovie() {
        viewModelScope.launch {
            // Файлы фото удаляет репозиторий: он читает пути до удаления
            // строк и снимает их с диска. Здесь второй раз удалять нечего —
            // два места с одной логикой расходятся при правке.
            //
            // Одной транзакцией: строки сериала и его сезоны — одно целое, и
            // падение между их удалениями оставило бы сирот.
            database.withTransaction {
                movieRepository.deleteById(movieId, mediaType)
                // Сезоны, эпизоды и отметки просмотра сериала — тоже его.
                if (kind == MediaKind.SERIES) seriesRepository.deleteForSeries(movieId)
            }
            _deleted.value = true
        }
    }

    companion object {
        const val KEY_MOVIE_ID = "movieId"

        /** id сериала — маршрут сериалов другой. */
        const val KEY_SERIES_ID = "seriesId"

        /** Вид записи: фильм или сериал. */
        const val KEY_MEDIA_KIND = "kind"
    }
}
