package ru.antonkw.kwbooktrack.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ru.antonkw.kwbooktrack.R

/**
 * Оценка звёздами: тап по звезде ставит оценку, повторный тап по той же —
 * снимает её.
 */
@Composable
fun RatingStars(rating: Int?, onRate: (Int) -> Unit) {
    val current = rating ?: 0
    // Текущая оценка — отдельным описанием на ряду: иначе скринридер
    // объявляет пять одинаковых «звёздочек» и не говорит, сколько стоит книга.
    val currentLabel = stringResource(R.string.cd_rating_current, current)
    Row(modifier = Modifier.semantics { contentDescription = currentLabel }) {
        (1..5).forEach { star ->
            IconButton(onClick = { onRate(if (current == star) 0 else star) }) {
                Icon(
                    imageVector = if (current >= star) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = if (current == star) {
                        stringResource(R.string.cd_rating_clear)
                    } else {
                        stringResource(R.string.cd_set_rating, star)
                    },
                    tint = if (current >= star) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
            }
        }
    }
}
