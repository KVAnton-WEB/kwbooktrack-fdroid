package ru.antonkw.kwbooktrack.data.snapshot

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase
import ru.antonkw.kwbooktrack.data.db.entity.BookEntity
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteKind
import ru.antonkw.kwbooktrack.data.db.entity.PhotoEntity
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity
import ru.antonkw.kwbooktrack.data.repository.BookRepository
import ru.antonkw.kwbooktrack.data.repository.MovieRepository
import ru.antonkw.kwbooktrack.data.repository.NoteRepository
import ru.antonkw.kwbooktrack.data.repository.MediaDateRepository
import ru.antonkw.kwbooktrack.data.repository.PhotoRepository
import ru.antonkw.kwbooktrack.data.repository.SessionRepository
import ru.antonkw.kwbooktrack.data.repository.SeriesRepository
import ru.antonkw.kwbooktrack.data.repository.SeasonWithEpisodes
import ru.antonkw.kwbooktrack.data.repository.TagRepository
import ru.antonkw.kwbooktrack.data.storage.CoverStorage
import ru.antonkw.kwbooktrack.data.storage.CoverTranscoder
import ru.antonkw.kwbooktrack.data.storage.PhotoStorage
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * Что добавил [SnapshotApplier.apply].
 *
 * [tags] — привязок тегов к книге (не новых тегов): повторный импорт
 * привязывает тег снова, но кросс-ссылка в БД одна и та же.
 */
data class ApplyStats(
    val books: Int = 0,
    val movies: Int = 0,
    val notes: Int = 0,
    val sessions: Int = 0,
    val tags: Int = 0,
    val photos: Int = 0,
    val covers: Int = 0,
    /** Сколько сериалов влито. */
    val series: Int = 0,
)

/**
 * Вливает снимок книги в БД по правилам «слияние без дублей»: новое
 * добавляется, существующее не трогается, повторный импорт не плодит дубли.
 *
 * Совпадение: заметка — по (`kind`, `body`, `page`), сессия — по `startedAt`,
 * фото — по содержимому файла (md5) и локальному пути, тег — по имени.
 */
class SnapshotApplier @Inject constructor(
    private val database: KwBooktrackDatabase,
    private val bookRepository: BookRepository,
    private val movieRepository: MovieRepository,
    private val noteRepository: NoteRepository,
    private val sessionRepository: SessionRepository,
    private val tagRepository: TagRepository,
    private val photoRepository: PhotoRepository,
    private val mediaDateRepository: MediaDateRepository,
    private val seriesRepository: SeriesRepository,
    private val photoStorage: PhotoStorage,
    private val coverStorage: CoverStorage,
    private val transcoder: CoverTranscoder,
) {

    /**
     * Книга вливается в БД **одной транзакцией**.
     *
     * Без неё запись обрывалась на полпути: книга, заметки и теги уже
     * записаны, а фото — нет (кончилось место). Пользователю говорили
     * «импортировано 500, пропущено 1», и он не знал, что у книги часть
     * данных потеряна.
     *
     * Файлы (обложка и чтение фото для хешей) готовятся **до** транзакции:
     * иначе блокировка записи SQLite держалась бы всё время чтения и
     * перекодирования картинок, и параллельная запись в базу ждала бы.
     */
    suspend fun apply(snapshot: BookSnapshot, assets: ImportAssets): ApplyStats {
        // Имя обложки из архива — не локальный путь, в БД ему не место.
        // id обнуляем: строку ищет upsertFromImport по id снимка, ISBN или
        // связке title+author, а явный id попал бы в INSERT новой строки.
        val book = snapshot.book.copy(
            id = 0L,
            coverPath = null,
            extraFields = snapshot.book.extraFields + snapshot.extraFields,
        )
        val staged = stage(
            coverName = snapshot.book.coverPath,
            photos = snapshot.photos,
            mediaType = MediaType.BOOKS,
            existingId = bookRepository.findImportTargetId(book, snapshot.book.id),
            assets = assets,
        )
        return database.withTransaction { applyBook(snapshot, book, staged) }
    }

    /**
     * Фильм применяется теми же правилами, что и книга: заметки, теги и фото
     * общие, различается только владелец — пара (id, тип).
     *
     * Сессий чтения у фильма нет: трекера страниц у него не бывает.
     */
    suspend fun apply(snapshot: MovieSnapshot, assets: ImportAssets): ApplyStats {
        val movie = snapshot.movie.copy(
            id = 0L,
            coverPath = null,
            extraFields = snapshot.movie.extraFields + snapshot.extraFields,
        )
        val staged = stage(
            coverName = snapshot.movie.coverPath,
            photos = snapshot.photos,
            mediaType = MediaType.MOVIES,
            existingId = movieRepository.findImportTargetId(movie, snapshot.movie.id),
            assets = assets,
        )
        return database.withTransaction { applyMovie(snapshot, movie, staged) }
    }

    /**
     * Сериал применяется теми же правилами, что и фильм, плюс сезоны,
     * эпизоды и отметки просмотра.
     */
    suspend fun apply(snapshot: SeriesSnapshot, assets: ImportAssets): ApplyStats {
        // Дубликаты номеров проверяем до любых записей и файлов: импорт падает
        // на такой строке целиком, а сохранять противоречивые данные нельзя.
        if (snapshot.seasons.isNotEmpty()) checkNoDuplicateNumbers(snapshot)
        val row = snapshot.series.copy(
            id = 0L,
            coverPath = null,
            // Вид строки задаёт импорт: сериал не должен прийти фильмом.
            kind = MediaKind.SERIES,
            extraFields = snapshot.series.extraFields + snapshot.extraFields,
        )
        val staged = stage(
            coverName = snapshot.series.coverPath,
            photos = snapshot.photos,
            mediaType = MediaType.SERIALS,
            existingId = movieRepository.findImportTargetId(row, snapshot.series.id),
            assets = assets,
        )
        return database.withTransaction { applySeries(snapshot, row, staged) }
    }

    private suspend fun applySeries(
        snapshot: SeriesSnapshot,
        row: MovieEntity,
        staged: StagedAssets,
    ): ApplyStats {
        val now = System.currentTimeMillis()
        val seriesId = movieRepository.upsertFromImport(row, snapshot.series.id)
        // id = -1 значит «строка не записалась» — идти дальше нельзя.
        if (seriesId <= 0L) throw IllegalStateException("сериал не записался: id=$seriesId")
        val merged = movieRepository.findById(seriesId)
        val primary = applyDates(merged?.watchedAt, snapshot.dates, seriesId, MediaType.SERIALS)
        if (primary != merged?.watchedAt) {
            merged?.let { movieRepository.updateFromImport(it.copy(watchedAt = primary)) }
        }

        val covers = applySeriesCover(staged.cover, seriesId)
        val notes = applyNotes(snapshot.notes, seriesId, MediaType.SERIALS, now)
        val tags = applyTags(snapshot.tags, seriesId, MediaType.SERIALS)
        val photos = applyPhotos(staged, seriesId, MediaType.SERIALS, notes.ids, now)

        // Сезоны и эпизоды — только если архив их принёс: пустой набор (старый
        // бэкап без секции `series`) не должен стирать то, что уже есть.
        if (snapshot.seasons.isNotEmpty()) {
            seriesRepository.replaceSeasons(
                seriesId,
                snapshot.seasons.map { season ->
                    SeasonWithEpisodes(
                        season = SeriesSeasonEntity(
                            seriesId = seriesId,
                            number = season.number,
                            title = season.title,
                            episodesCount = season.episodesCount,
                            airDate = season.airDate,
                        ),
                        episodes = season.episodes.map { episode ->
                            SeriesEpisodeEntity(
                                seriesId = seriesId,
                                seasonId = 0L,
                                number = episode.number,
                                title = episode.title,
                                originalTitle = episode.originalTitle,
                                durationMin = episode.durationMin,
                                airDate = episode.airDate,
                                description = episode.description,
                            )
                        },
                    )
                },
            )
        }
        // Реальные пары (сезон, эпизод) — из базы: отметка просмотра опознаётся
        // только номерами, и отметка без строки эпизода делает «просмотрено»
        // больше, чем эпизодов всего.
        val pairs = seriesRepository.episodePairs(seriesId)
        if (snapshot.seasons.isNotEmpty()) {
            // Сезоны перезаписаны — отметки исчезнувших пар надо убрать, иначе
            // у сериала останется прогресс по несуществующим эпизодам.
            seriesRepository.pruneWatchesExcept(seriesId, pairs)
        }
        // Отметки просмотра — без дублей: уже отмеченная пара сохраняет
        // прежнее время просмотра. Пара без эпизода не вставляется.
        seriesRepository.insertWatches(
            snapshot.watches
                .filter { (it.seasonNumber to it.episodeNumber) in pairs }
                .map { watch ->
                    EpisodeWatchEntity(
                        seriesId = seriesId,
                        seasonNumber = watch.seasonNumber,
                        episodeNumber = watch.episodeNumber,
                        watchedAt = watch.watchedAt,
                    )
                },
        )

        return ApplyStats(
            series = 1,
            notes = notes.added,
            tags = tags,
            photos = photos,
            covers = covers,
        )
    }

    private suspend fun applyBook(
        snapshot: BookSnapshot,
        book: BookEntity,
        staged: StagedAssets,
    ): ApplyStats {
        val now = System.currentTimeMillis()
        val bookId = bookRepository.upsertFromImport(book, snapshot.book.id)
        // id = -1 значит «строка не записалась» (занятый ISBN). Идти дальше
        // нельзя: заметки и фото ушли бы в несуществующую книгу.
        if (bookId <= 0L) throw IllegalStateException("книга не записалась: id=$bookId")
        // Даты прочтения: архив приносит основную (в CSV) и дополнительные.
        // Берём основную из СЛИТОЙ строки, а не из архива: в архиве её может
        // не быть, а в базе — быть, и тогда дата потерялась бы.
        val row = bookRepository.findById(bookId)
        val primary = applyDates(row?.finishedAt, snapshot.dates, bookId, MediaType.BOOKS)
        if (primary != row?.finishedAt) {
            row?.let { bookRepository.updateFromImport(it.copy(finishedAt = primary)) }
        }

        val covers = applyBookCover(staged.cover, bookId)
        val notes = applyNotes(snapshot.notes, bookId, MediaType.BOOKS, now)
        val sessions = applySessions(snapshot.sessions, bookId)
        val tags = applyTags(snapshot.tags, bookId, MediaType.BOOKS)
        val photos = applyPhotos(staged, bookId, MediaType.BOOKS, notes.ids, now)

        return ApplyStats(
            books = 1,
            notes = notes.added,
            sessions = sessions,
            tags = tags,
            photos = photos,
            covers = covers,
        )
    }

    private suspend fun applyMovie(
        snapshot: MovieSnapshot,
        movie: MovieEntity,
        staged: StagedAssets,
    ): ApplyStats {
        val now = System.currentTimeMillis()
        val movieId = movieRepository.upsertFromImport(movie, snapshot.movie.id)
        // id = -1 значит «строка не записалась» — идти дальше нельзя.
        if (movieId <= 0L) throw IllegalStateException("фильм не записался: id=$movieId")
        // Даты просмотра: архив приносит основную (в CSV) и дополнительные.
        // Основная — из слитой строки: в архиве её может не быть, а в базе
        // быть, и тогда дата потерялась бы.
        val row = movieRepository.findById(movieId)
        val primary = applyDates(row?.watchedAt, snapshot.dates, movieId, MediaType.MOVIES)
        if (primary != row?.watchedAt) {
            row?.let { movieRepository.updateFromImport(it.copy(watchedAt = primary)) }
        }

        val covers = applyMovieCover(staged.cover, movieId)
        val notes = applyNotes(snapshot.notes, movieId, MediaType.MOVIES, now)
        val tags = applyTags(snapshot.tags, movieId, MediaType.MOVIES)
        val photos = applyPhotos(staged, movieId, MediaType.MOVIES, notes.ids, now)

        return ApplyStats(
            movies = 1,
            notes = notes.added,
            tags = tags,
            photos = photos,
            covers = covers,
        )
    }

    /**
     * Даты владельца: основная (из колонки записи) и дополнительные (из
     * архива) объединяются с тем, что уже есть в базе.
     *
     * Основной остаётся самая ранняя — из неё Tellico берёт первую дату.
     * Возвращает новую основную дату.
     */
    private suspend fun applyDates(
        primary: Long?,
        extra: List<Long>,
        mediaId: Long,
        mediaType: MediaType,
    ): Long? {
        val existing = mediaDateRepository.getFor(mediaId, mediaType)
        val dates = (listOfNotNull(primary) + extra + existing).distinct().sorted()
        mediaDateRepository.replaceFor(mediaId, mediaType, dates.drop(1))
        return dates.firstOrNull()
    }

    /**
     * Обложка: файл из архива → WebP → `<coverOutputDir>/covers/cover_{uuid}.{ext}`.
     * В БД кладётся локальный путь, а не имя файла из архива.
     *
     * Имя — UUID, а не id: файл не привязан к строке БД, и обложка фильма не
     * перезапишет обложку книги с тем же id.
     */
    private suspend fun applyBookCover(dest: File?, bookId: Long): Int {
        if (dest == null) return 0
        val existing = bookRepository.findById(bookId) ?: return 0
        // Прежний файл удаляем только после того, как строка обновилась: иначе
        // при неудачной записи обложка пропала бы совсем.
        if (bookRepository.updateFromImport(existing.copy(coverPath = dest.absolutePath)) <= 0) return 0
        dropPreviousCover(existing.coverPath, dest.absolutePath)
        return 1
    }

    private suspend fun applyMovieCover(dest: File?, movieId: Long): Int {
        if (dest == null) return 0
        val existing = movieRepository.findById(movieId) ?: return 0
        if (movieRepository.updateFromImport(existing.copy(coverPath = dest.absolutePath)) <= 0) return 0
        dropPreviousCover(existing.coverPath, dest.absolutePath)
        return 1
    }

    private suspend fun applySeriesCover(dest: File?, seriesId: Long): Int {
        if (dest == null) return 0
        val existing = movieRepository.findById(seriesId) ?: return 0
        if (movieRepository.updateFromImport(existing.copy(coverPath = dest.absolutePath)) <= 0) return 0
        dropPreviousCover(existing.coverPath, dest.absolutePath)
        return 1
    }

    /**
     * Файл обложки из архива → локальный файл.
     *
     * Та же воронка, что у обложки из галереи: 600px lossy WebP. Не
     * декодируется — оставляем исходник, обложку терять нельзя.
     */
    private suspend fun copyCover(archiveName: String?, assets: ImportAssets): File? {
        if (archiveName.isNullOrBlank()) return null
        val src = assets.find(archiveName) ?: return null
        val destDir = assets.coverOutputDir?.let { File(it, "covers").apply { mkdirs() } } ?: return null
        return try {
            val raw = src.readBytes()
            val webp = transcoder.toWebp(raw)
            val ext = if (webp != null) "webp" else src.extension.ifEmpty { "jpg" }
            val dest = File(destDir, "cover_${UUID.randomUUID()}.$ext")
            dest.writeBytes(webp ?: raw)
            dest
        } catch (e: CancellationException) {
            // Отмена импорта — не «плохая обложка»: пробрасываем дальше.
            throw e
        } catch (e: Exception) {
            // Плохая обложка не должна ронять импорт — как в остальных импортёрах.
            Log.w(TAG, "cover copy failed for src=$src", e)
            null
        }
    }

    /**
     * Прежняя обложка больше не нужна: имя новое, и без удаления старый файл
     * остался бы на диске навсегда.
     *
     * Удаляем через [CoverStorage]: он проверяет, что файл лежит в каталоге
     * обложек, — путь из БД удалять нельзя.
     */
    private fun dropPreviousCover(previous: String?, current: String) {
        if (previous.isNullOrBlank() || previous == current) return
        coverStorage.delete(previous)
    }

    /**
     * Заметки: вставляются в порядке снимка (их id в БД растут по порядку),
     * уже существующие не трогаются. Возвращает id заметок снимка по порядку —
     * на них ссылаются фото ([PhotoSnapshot.noteIndex]).
     */
    private suspend fun applyNotes(
        notes: List<NoteSnapshot>,
        mediaId: Long,
        mediaType: MediaType,
        now: Long,
    ): NotesApplied {
        val existing = noteRepository.observeByMedia(mediaId, mediaType).first()
        // Индекс по ключу совпадения: линейный поиск на каждую заметку — это
        // O(n²) на книге с тысячами цитат.
        val byKey = existing.associateByTo(mutableMapOf()) { it.matchKey() }
        val ids = ArrayList<Long>(notes.size)
        var added = 0
        for (note in notes) {
            val key = NoteKey(note.kind, note.body, note.page)
            val match = byKey[key]
            if (match != null) {
                ids += match.id
                continue
            }
            val entity = NoteEntity(
                mediaId = mediaId,
                mediaType = mediaType,
                page = note.page,
                bodyMd = note.body,
                kind = note.kind,
                createdAt = note.createdAt ?: now,
                updatedAt = now,
            )
            val id = noteRepository.insert(entity)
            byKey[key] = entity.copy(id = id)
            ids += id
            added++
        }
        return NotesApplied(ids, added)
    }

    /** Сессии: совпадение по времени начала. Только у книг. */
    private suspend fun applySessions(sessions: List<SessionSnapshot>, bookId: Long): Int {
        val starts = sessionRepository.observeByBook(bookId).first()
            .map { it.startedAt }
            .toMutableSet()
        var added = 0
        for (session in sessions) {
            if (!starts.add(session.startedAt)) continue
            sessionRepository.insert(
                ReadingSessionEntity(
                    bookId = bookId,
                    startedAt = session.startedAt,
                    endedAt = session.endedAt,
                    startPage = session.startPage,
                    endPage = session.endPage,
                    durationSec = session.durationSec,
                    note = session.note,
                ),
            )
            added++
        }
        return added
    }

    /** Теги: findOrCreate + привязка — кросс-ссылка уникальна, дублей нет. */
    private suspend fun applyTags(tags: List<String>, mediaId: Long, mediaType: MediaType): Int {
        var added = 0
        for (name in tags) {
            val tagId = tagRepository.findOrCreate(name)
            // findOrCreate отдаёт -1 на пустом имени — такого тега нет.
            if (tagId <= 0L) continue
            // Считаем только те привязки, которых раньше не было: повторный
            // импорт не «добавляет» то, что уже было.
            if (tagRepository.attachToMedia(mediaId, mediaType, tagId)) added++
        }
        return added
    }

    /**
     * Готовит файлы записи до транзакции: обложку, хеши уже сохранённых фото и
     * хеши фото архива.
     *
     * @param existingId строка, в которую вольётся импорт; null — новая, и
     *   тогда уже сохранённых фото у неё нет.
     */
    private suspend fun stage(
        coverName: String?,
        photos: List<PhotoSnapshot>,
        mediaType: MediaType,
        existingId: Long?,
        assets: ImportAssets,
    ): StagedAssets {
        val cover = copyCover(coverName, assets)
        // Ключ дедупликации — содержимое и заметка: одно и то же фото может
        // висеть на двух заметках, и второе не должно выпадать только потому,
        // что первое уже сохранено.
        val existingKeys = existingId?.let { id ->
            photoRepository.observeByMedia(id, mediaType).first()
                .mapNotNull { photo ->
                    fileMd5(File(photo.path))?.let { PhotoKey(it, photo.noteId) }
                }
                .toSet()
        }.orEmpty()
        val stagedPhotos = photos.withIndex().mapNotNull { (index, photo) ->
            val src = assets.find(photo.archivePath) ?: return@mapNotNull null
            val md5 = fileMd5(src)
            if (md5 == null) {
                Log.w(TAG, "photo read failed for src=$src")
                return@mapNotNull null
            }
            // Индекс — позиция в снимке, а не в отфильтрованном списке: иначе
            // пропавший файл сдвинул бы имена всех следующих фото и повторный
            // импорт получил бы другие пути.
            StagedPhoto(index, photo, src, md5)
        }
        return StagedAssets(cover, stagedPhotos, existingKeys)
    }

    /**
     * Фото: файл из архива → локальный файл `{md5}_{тип}_{id}.{ext}` → строка в БД.
     * Уже сохранённое узнаётся по md5 содержимого и привязке к заметке (имена
     * локальных и импортных файлов разные), поэтому повторный импорт не плодит
     * дубли.
     */
    private suspend fun applyPhotos(
        staged: StagedAssets,
        mediaId: Long,
        mediaType: MediaType,
        noteIds: List<Long>,
        now: Long,
    ): Int {
        val paths = photoRepository.observeByMedia(mediaId, mediaType).first()
            .map { it.path }
            .toMutableSet()
        var added = 0
        for (stagedPhoto in staged.photos) {
            val photo = stagedPhoto.photo
            // noteIndex — 1-based индекс заметки в снимке.
            val noteId = photo.noteIndex?.let { noteIds.getOrNull(it - 1) }
            // Набор ключей НЕ пополняется импортированными: два файла архива с
            // одинаковым содержимым и разными именами — это фото к двум
            // заметкам (или две картинки в одной), и второе не должно выпадать.
            if (PhotoKey(stagedPhoto.md5, noteId) in staged.existingPhotoKeys) continue
            val archive = File(photo.archivePath)
            val ext = archive.extension.ifEmpty { "jpg" }
            // Тип носителя в имени: id книг и id фильмов считаются независимо
            // и могут совпасть, а одинаковое содержимое даёт одинаковый md5 —
            // без типа два разных файла получили бы одно имя.
            // Имя локального файла — с индексом фото в снимке: у своего бэкапа
            // файлы названы по md5 содержимого, и одна картинка к двум заметкам
            // лежит в архиве под одним именем. Без индекса второе фото получило
            // бы тот же путь и было бы отброшено — заметка осталась бы без фото.
            val path = photoStorage.saveNamed(
                "${archive.nameWithoutExtension}_${mediaType.name.lowercase()}_${mediaId}_${stagedPhoto.index}",
                stagedPhoto.source.inputStream(),
                ext,
            )
            if (!paths.add(path)) continue
            photoRepository.insert(
                PhotoEntity(
                    mediaId = mediaId,
                    mediaType = mediaType,
                    noteId = noteId,
                    path = path,
                    createdAt = photo.createdAt ?: now,
                ),
            )
            added++
        }
        return added
    }

    /**
     * Дубликаты номеров в снимке сериала — ошибка записи, а не «поправим».
     *
     * Отметка просмотра опознаётся только парой `(сезон, эпизод)`: два
     * сезона с одним номером сделали бы прогресс неоднозначным, и «текущий
     * эпизод» указывал бы не туда. Импорт падает на такой записи, и
     * импортёр показывает её как пропущенную с ошибкой.
     */
    private fun checkNoDuplicateNumbers(snapshot: SeriesSnapshot) {
        val seasonNumbers = snapshot.seasons.map { it.number }
        val duplicateSeason = seasonNumbers.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicateSeason.isNotEmpty()) {
            throw IllegalArgumentException("в архиве два сезона с номером ${duplicateSeason.first()}")
        }
        for (season in snapshot.seasons) {
            val episodeNumbers = season.episodes.map { it.number }
            val duplicateEpisode = episodeNumbers.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (duplicateEpisode.isNotEmpty()) {
                throw IllegalArgumentException(
                    "в сезоне ${season.number} два эпизода с номером ${duplicateEpisode.first()}",
                )
            }
        }
    }

    /** Id заметок снимка в БД (по порядку) и сколько из них вставлено. */
    private class NotesApplied(val ids: List<Long>, val added: Int)

    /** Ключ совпадения заметки при слиянии: вид, текст и страница. */
    private data class NoteKey(val kind: NoteKind, val body: String, val page: Int?)

    private fun NoteEntity.matchKey() = NoteKey(kind, bodyMd, page)

    /** Файлы записи, подготовленные до транзакции. */
    private class StagedAssets(
        val cover: File?,
        val photos: List<StagedPhoto>,
        val existingPhotoKeys: Set<PhotoKey>,
    )

    private class StagedPhoto(
        /** Позиция в снимке: входит в имя файла. */
        val index: Int,
        val photo: PhotoSnapshot,
        val source: File,
        val md5: String,
    )

    /** Уже сохранённое фото: содержимое и заметка, к которой оно привязано. */
    private data class PhotoKey(val md5: String, val noteId: Long?)

    private companion object {
        const val TAG = "SnapshotApplier"
    }
}
