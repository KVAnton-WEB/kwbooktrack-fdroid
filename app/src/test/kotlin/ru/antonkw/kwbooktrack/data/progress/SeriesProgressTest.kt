package ru.antonkw.kwbooktrack.data.progress

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress.State

/**
 * Правило подсчёта прогресса сериала.
 *
 * Отметки эпизодов важнее даты просмотра: дата без отметок значит
 * «просмотрен целиком», а дата вместе с частичными отметками — только
 * отметки.
 */
class SeriesProgressTest {

    @Test
    fun watchDateWithoutMarksMeansWholeSeries() {
        assertThat(
            SeriesProgress.watchedEpisodes(62, markedEpisodes = 0, hasWatchDate = true),
        ).isEqualTo(62)
        assertThat(SeriesProgress.state(62, markedEpisodes = 0, hasWatchDate = true))
            .isEqualTo(State.WATCHED)
    }

    @Test
    fun marksWinOverWatchDate() {
        assertThat(
            SeriesProgress.watchedEpisodes(62, markedEpisodes = 12, hasWatchDate = true),
        ).isEqualTo(12)
        assertThat(SeriesProgress.state(62, markedEpisodes = 12, hasWatchDate = true))
            .isEqualTo(State.WATCHING)
    }

    @Test
    fun noMarksAndNoWatchDateMeansUnwatched() {
        assertThat(
            SeriesProgress.watchedEpisodes(62, markedEpisodes = 0, hasWatchDate = false),
        ).isEqualTo(0)
        assertThat(SeriesProgress.state(62, markedEpisodes = 0, hasWatchDate = false))
            .isEqualTo(State.UNWATCHED)
    }

    @Test
    fun allEpisodesMarkedMeansWatched() {
        assertThat(SeriesProgress.state(62, markedEpisodes = 62, hasWatchDate = false))
            .isEqualTo(State.WATCHED)
    }

    @Test
    fun seriesWithoutEpisodesHasNoProgress() {
        assertThat(SeriesProgress.state(0, markedEpisodes = 0, hasWatchDate = false))
            .isEqualTo(State.UNWATCHED)
        assertThat(SeriesProgress.percent(0, 0)).isEqualTo(0)
    }

    @Test
    fun percentRoundsDown() {
        assertThat(SeriesProgress.percent(12, 62)).isEqualTo(19)
    }

    @Test
    fun marksMoreThanEpisodesDoNotGiveMoreThanHundredPercent() {
        // Отметка без строки эпизода осталась в базе: «просмотрено» не может
        // быть больше, чем эпизодов.
        assertThat(SeriesProgress.watchedEpisodes(2, markedEpisodes = 5, hasWatchDate = false))
            .isEqualTo(2)
        assertThat(SeriesProgress.percent(2, 2)).isEqualTo(100)
        assertThat(SeriesProgress.state(2, markedEpisodes = 5, hasWatchDate = false))
            .isEqualTo(State.WATCHED)
    }

    @Test
    fun seriesWithoutEpisodesIsNotBeingWatched() {
        assertThat(SeriesProgress.watchedEpisodes(0, markedEpisodes = 3, hasWatchDate = false))
            .isEqualTo(0)
        assertThat(SeriesProgress.state(0, markedEpisodes = 3, hasWatchDate = false))
            .isEqualTo(State.UNWATCHED)
    }
}
