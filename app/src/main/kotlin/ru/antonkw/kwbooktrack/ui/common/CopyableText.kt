package ru.antonkw.kwbooktrack.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import ru.antonkw.kwbooktrack.R

/**
 * Текст, который копируется тапом — в не-редактируемом режиме карточки.
 * Ссылки на карточках остаются [UrlText] и открывают браузер.
 */
@Composable
fun CopyableText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
) {
    val context = LocalContext.current
    Text(
        text = text,
        style = style,
        color = color,
        modifier = modifier.clickable {
            copyToClipboard(context, text, R.string.action_copy, R.string.note_copied)
        },
    )
}
