package ru.antonkw.kwbooktrack.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.media.LibrarySort

/**
 * Диалог «Вид и сортировка».
 *
 * Вид (плитка или список) и порядок — рядом: то и другое про то, как выглядит
 * список. Выбор применяется сразу, кнопка «Готово» просто закрывает диалог.
 */
@Composable
fun LibraryOrderDialog(
    mediaType: MediaType,
    isGrid: Boolean,
    order: LibraryOrder,
    onLayoutChange: (Boolean) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onDirectionChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_order_title)) },
        text = {
            // Список вариантов длинный — без прокрутки он не влезает.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_order_view),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = isGrid,
                        onClick = { onLayoutChange(true) },
                    )
                    Text(
                        stringResource(R.string.action_grid),
                        modifier = Modifier.clickable { onLayoutChange(true) },
                    )
                    RadioButton(
                        selected = !isGrid,
                        onClick = { onLayoutChange(false) },
                        modifier = Modifier.padding(start = 12.dp),
                    )
                    Text(
                        stringResource(R.string.action_list),
                        modifier = Modifier.clickable { onLayoutChange(false) },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = stringResource(R.string.library_order_sort),
                    style = MaterialTheme.typography.labelLarge,
                )
                LibrarySort.entries.forEach { sort ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSortChange(sort) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = sort == order.sort,
                            onClick = { onSortChange(sort) },
                        )
                        Text(stringResource(sort.labelRes(mediaType)))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(checked = order.descending, onCheckedChange = onDirectionChange)
                    Text(
                        text = stringResource(R.string.library_order_descending),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}
