package ru.antonkw.kwbooktrack.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.ui.common.rememberScrollbarController
import ru.antonkw.kwbooktrack.ui.common.scrollbarGestures

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesListScreen(
    onBack: () -> Unit,
    onOpenNote: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotesListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.currentQuery.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notes_list_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.notes_search_hint)) },
                singleLine = true,
            )

            when (val s = state) {
                NotesListUiState.Loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                is NotesListUiState.Loaded -> {
                    if (s.items.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (query.isBlank())
                                    stringResource(R.string.empty_notes_detailed)
                                else stringResource(R.string.empty_search, query),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(32.dp),
                            )
                        }
                    } else {
                        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                        val controller = rememberScrollbarController(listState)
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Видимая полоса — 8dp в правом поле экрана, поля
                            // списка симметричны. Зона захвата (40dp) живёт
                            // в списке: полоса не залезает на строки, но
                            // поймать её пальцем можно широко.
                            val scrollbarWidth = 8.dp
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .scrollbarGestures(controller),
                            ) {
                                items(s.items, key = { it.note.id }) { item ->
                                    NoteListRow(
                                        item = item,
                                        onClick = { onOpenNote(item.note.id) },
                                    )
                                }
                            }
                            ru.antonkw.kwbooktrack.ui.common.VerticalListScrollbar(
                                controller = controller,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                width = scrollbarWidth,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteListRow(item: NoteListItem, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = if (item.note.kind == ru.antonkw.kwbooktrack.data.db.entity.NoteKind.QUOTE)
                    Icons.Filled.FormatQuote else Icons.Filled.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp).padding(top = 2.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = item.mediaTitle ?: stringResource(
                        when (item.note.mediaType) {
                            ru.antonkw.kwbooktrack.data.db.entity.MediaType.MOVIES ->
                                R.string.about_movie_deleted_fallback
                            ru.antonkw.kwbooktrack.data.db.entity.MediaType.SERIALS ->
                                R.string.about_series_deleted_fallback
                            ru.antonkw.kwbooktrack.data.db.entity.MediaType.BOOKS ->
                                R.string.about_book_deleted_fallback
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.mediaSubtitle.isNotBlank()) {
                    Text(
                        text = item.mediaSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = item.note.bodyMd,
                    style = if (item.note.kind == ru.antonkw.kwbooktrack.data.db.entity.NoteKind.QUOTE)
                        MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic)
                    else MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (item.note.mediaType == ru.antonkw.kwbooktrack.data.db.entity.MediaType.BOOKS) {
                    item.note.page?.let {
                        Text(
                            text = stringResource(R.string.session_end_page, it),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
