package ru.antonkw.kwbooktrack.data.progress

import ru.antonkw.kwbooktrack.data.db.entity.EpisodeWatchEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesEpisodeEntity
import ru.antonkw.kwbooktrack.data.db.entity.SeriesSeasonEntity

/**
 * Прогресс сериала: сколько эпизодов просмотрено.
 *
 * Отметок просмотра у сериала может не быть: сериал, отмеченный датой
 * просмотра, считается просмотренным целиком — как у фильма с датой
 * просмотра. Иначе такой сериал попадал бы в «не просмотрено», хотя
 * пользователь его посмотрел.
 */
object SeriesProgress {

    /** Состояние сериала по просмотру. */
    enum class State {
        /** Ни отметок просмотра, ни даты просмотра. */
        UNWATCHED,

        /** Просмотр начат, но не закончен. */
        WATCHING,

        /** Просмотрен целиком. */
        WATCHED,
    }

    /**
     * Просмотрено эпизодов.
     *
     * @param totalEpisodes сколько эпизодов у сериала.
     * @param markedEpisodes сколько эпизодов отмечено просмотренными.
     * @param hasWatchDate есть ли у сериала дата просмотра.
     */
    fun watchedEpisodes(totalEpisodes: Int, markedEpisodes: Int, hasWatchDate: Boolean): Int = when {
        // Отметок не может быть больше, чем эпизодов: иначе «просмотрено»
        // больше, чем есть, и процент больше ста.
        markedEpisodes > 0 -> markedEpisodes.coerceAtMost(totalEpisodes)
        hasWatchDate -> totalEpisodes
        else -> 0
    }

    /**
     * Состояние сериала по просмотру.
     *
     * Отметки важнее даты: сериал с отметками просмотрен не целиком, даже
     * если отмечена и дата просмотра.
     */
    fun state(totalEpisodes: Int, markedEpisodes: Int, hasWatchDate: Boolean): State = when {
        // Смотреть нечего: эпизодов нет, и состояние решает дата.
        markedEpisodes > 0 && totalEpisodes > 0 ->
            if (markedEpisodes >= totalEpisodes) State.WATCHED else State.WATCHING
        hasWatchDate -> State.WATCHED
        else -> State.UNWATCHED
    }

    /** Процент просмотренных эпизодов. */
    fun percent(watchedEpisodes: Int, totalEpisodes: Int): Int =
        if (totalEpisodes > 0) (watchedEpisodes * 100 / totalEpisodes).coerceIn(0, 100) else 0

    /**
     * Отметки, у которых есть соответствующий эпизод.
     *
     * Отметка опознаётся парой (сезон, эпизод), а не id строки: если
     * эпизода больше нет, отметка ничего не значит — и «просмотрено» не
     * может оказаться больше, чем эпизодов всего.
     *
     * @param seasons сезоны сериала.
     * @param episodes эпизоды сериала.
     * @param watches отметки просмотра сериала.
     */
    fun liveWatches(
        seasons: List<SeriesSeasonEntity>,
        episodes: List<SeriesEpisodeEntity>,
        watches: List<EpisodeWatchEntity>,
    ): List<EpisodeWatchEntity> {
        val seasonNumbers = seasons.associate { it.id to it.number }
        val pairs = episodes.mapNotNull { episode ->
            seasonNumbers[episode.seasonId]?.let { it to episode.number }
        }.toSet()
        return watches.filter { (it.seasonNumber to it.episodeNumber) in pairs }
    }
}
