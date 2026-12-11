package ru.antonkw.kwbooktrack.data.progress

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
        markedEpisodes > 0 -> markedEpisodes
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
        markedEpisodes > 0 ->
            if (totalEpisodes > 0 && markedEpisodes >= totalEpisodes) State.WATCHED else State.WATCHING
        hasWatchDate -> State.WATCHED
        else -> State.UNWATCHED
    }

    /** Процент просмотренных эпизодов. */
    fun percent(watchedEpisodes: Int, totalEpisodes: Int): Int =
        if (totalEpisodes > 0) watchedEpisodes * 100 / totalEpisodes else 0
}
