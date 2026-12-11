package ru.antonkw.kwbooktrack.ui.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress
import ru.antonkw.kwbooktrack.ui.common.formatDuration
import ru.antonkw.kwbooktrack.ui.movies.SeriesEpisodeUi
import ru.antonkw.kwbooktrack.ui.movies.SeriesProgressUi
import ru.antonkw.kwbooktrack.ui.movies.SeriesSeasonUi

/**
 * Сезоны сериала с эпизодами — раскрывающийся список.
 *
 * Тап по эпизоду отмечает его просмотренным (и всё, что до него), тап по
 * сезону раскрывает его. Текущий эпизод — тот, где пользователь остановился.
 */
@Composable
fun SeriesSeasonsSection(
    progress: SeriesProgressUi,
    seasons: List<SeriesSeasonUi>,
    onSetProgress: (season: Int, episode: Int) -> Unit,
    onClearProgress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Раскрытые сезоны — по номеру: id у сезонов меняются при перезаписи.
    var expanded by remember { mutableStateOf(emptySet<Int>()) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                // Формы множественного числа: «1 сезон · 2 эпизода», а не
                // «1 сезонов · 2 эпизодов».
                text = pluralStringResource(
                    R.plurals.series_seasons_count,
                    progress.seasonsCount,
                    progress.seasonsCount,
                ) + " · " + pluralStringResource(
                    R.plurals.series_episodes_count,
                    progress.episodesCount,
                    progress.episodesCount,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            if (progress.episodesCount > 0) {
                Text(
                    text = stringResource(
                        R.string.series_progress_format,
                        progress.watchedCount,
                        progress.episodesCount,
                        SeriesProgress.percent(progress.watchedCount, progress.episodesCount),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LinearProgressIndicator(
                    progress = { progress.watchedCount.toFloat() / progress.episodesCount },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val currentSeason = progress.currentSeason
            val currentEpisode = progress.currentEpisode
            if (currentSeason != null && currentEpisode != null) {
                Text(
                    text = stringResource(
                        R.string.series_progress_current,
                        currentSeason,
                        currentEpisode,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            seasons.forEach { season ->
                SeasonRow(
                    season = season,
                    expanded = season.number in expanded,
                    onToggle = {
                        expanded = if (season.number in expanded) {
                            expanded - season.number
                        } else {
                            expanded + season.number
                        }
                    },
                    onEpisodeClick = { episodeNumber ->
                        onSetProgress(season.number, episodeNumber)
                    },
                )
            }
            if (progress.markedCount > 0) {
                TextButton(onClick = onClearProgress) {
                    Text(stringResource(R.string.series_action_reset_progress))
                }
            }
        }
    }
}

/** Сезон: заголовок раскрывает список эпизодов. */
@Composable
private fun SeasonRow(
    season: SeriesSeasonUi,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEpisodeClick: (Int) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onToggle)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = season.title?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.series_season_fallback, season.number),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
            )
        }
        if (expanded) {
            season.episodes.forEach { episode ->
                EpisodeRow(episode = episode, onClick = { onEpisodeClick(episode.number) })
            }
        }
    }
}

/** Эпизод: номер, название, длительность и отметка просмотра. */
@Composable
private fun EpisodeRow(
    episode: SeriesEpisodeUi,
    onClick: () -> Unit,
) {
    Surface(
        color = if (episode.isCurrent) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = episode.number.toString(),
                style = MaterialTheme.typography.labelLarge,
            )
            Column(modifier = Modifier.weight(1f)) {
                val title = episode.title
                if (!title.isNullOrBlank()) {
                    Text(text = title, style = MaterialTheme.typography.bodyMedium)
                }
                val originalTitle = episode.originalTitle
                if (!originalTitle.isNullOrBlank()) {
                    Text(
                        text = originalTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val duration = episode.durationMin
                if (duration != null) {
                    Text(
                        text = formatDuration(duration),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (episode.isCurrent) {
                    Text(
                        text = stringResource(R.string.series_episode_stopped_here),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (episode.watched) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.series_episode_watched),
                )
            }
        }
    }
}
