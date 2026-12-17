package ru.antonkw.kwbooktrack.ui.books

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.db.entity.NoteEntity
import ru.antonkw.kwbooktrack.data.db.entity.NoteKind
import ru.antonkw.kwbooktrack.data.db.entity.ReadingSessionEntity
import ru.antonkw.kwbooktrack.ui.common.ExtraFieldsSection
import ru.antonkw.kwbooktrack.ui.common.CopyableText
import ru.antonkw.kwbooktrack.ui.common.RatingStars
import ru.antonkw.kwbooktrack.ui.common.PhotoGalleryDialog
import ru.antonkw.kwbooktrack.ui.common.PhotoSource
import ru.antonkw.kwbooktrack.ui.common.labelRes
import ru.antonkw.kwbooktrack.ui.common.rememberScrollbarController
import ru.antonkw.kwbooktrack.ui.common.scrollbarGestures
import ru.antonkw.kwbooktrack.ui.common.seriesLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import ru.antonkw.kwbooktrack.data.time.toDayDate
import ru.antonkw.kwbooktrack.data.time.toDayMs
import ru.antonkw.kwbooktrack.data.time.toLocalDateTime
import ru.antonkw.kwbooktrack.data.time.toLocalDay
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.antonkw.kwbooktrack.ui.common.CoverImage
import ru.antonkw.kwbooktrack.ui.common.MediaTagsSection
import ru.antonkw.kwbooktrack.ui.common.NotePhotoTile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    onBack: () -> Unit,
    onAddNote: (Long) -> Unit = {},
    onAddReview: (Long) -> Unit = {},
    onEditBook: (Long) -> Unit = {},
    onOpenNote: (Long) -> Unit = {},
    onDeleted: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: BookDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var pageInput by remember { mutableStateOf("") }
    var notesQuery by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showFinishDatePicker by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showCoverViewer by remember { mutableStateOf(false) }
    var editSessionTarget by remember { mutableStateOf<ReadingSessionEntity?>(null) }
    var dateSessionTarget by remember { mutableStateOf<ReadingSessionEntity?>(null) }
    var deleteSessionTarget by remember { mutableStateOf<ReadingSessionEntity?>(null) }
    val book = state.book

    androidx.compose.runtime.LaunchedEffect(deleted) {
        if (deleted) onDeleted()
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.dialog_delete_book_title)) },
            text = { Text(stringResource(R.string.dialog_delete_book_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteBook()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showInfoDialog && book != null) {
        ru.antonkw.kwbooktrack.ui.common.BookInfoDialog(
            book = book,
            dates = state.dates,
            onDismiss = { showInfoDialog = false },
        )
    }

    if (showFinishDatePicker) {
        val pickerState = rememberDatePickerState(
            // Сегодняшняя дата по умолчанию — чаще всего «прочитал сегодня».
            initialSelectedDateMillis = LocalDate.now()
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showFinishDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        scope.launch {
                            viewModel.addFinishDate(
                                Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toDayMs(),
                            )
                        }
                    }
                    showFinishDatePicker = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    editSessionTarget?.let { session ->
        val totalPages = state.book?.pageCount
        var pageText by remember(session.id) { mutableStateOf(session.endPage?.toString().orEmpty()) }
        val page = pageText.toIntOrNull()
        val pageError = totalPages != null && page != null && page > totalPages
        AlertDialog(
            onDismissRequest = { editSessionTarget = null },
            title = { Text(stringResource(R.string.session_edit_title)) },
            text = {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.session_edit_page)) },
                    singleLine = true,
                    isError = pageError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = if (pageError) {
                        { Text(stringResource(R.string.error_page_exceeds_total, totalPages ?: 0)) }
                    } else null,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        page?.takeIf { it > 0 && !pageError }
                            ?.let { viewModel.setSessionEndPage(session.id, it) }
                        editSessionTarget = null
                    },
                    enabled = page != null && page > 0 && !pageError,
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editSessionTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    dateSessionTarget?.let { session ->
        val initialDate = session.startedAt.toLocalDay()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDate
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { dateSessionTarget = null },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        viewModel.setSessionDate(
                            session.id,
                            Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .toDayMs(),
                        )
                    }
                    dateSessionTarget = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { dateSessionTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    deleteSessionTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { deleteSessionTarget = null },
            title = { Text(stringResource(R.string.session_delete_title)) },
            text = { Text(stringResource(R.string.session_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSession(session.id)
                    deleteSessionTarget = null
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteSessionTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(book?.title ?: stringResource(R.string.book_detail_fallback_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    book?.let { b ->
                        IconButton(onClick = { onEditBook(b.id) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            book?.let { b ->
                FloatingActionButton(onClick = { onAddNote(b.id) }) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = stringResource(R.string.action_add_note))
                }
            }
        },
    ) { padding ->
        if (book == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) { CircularProgressIndicator() }
            return@Scaffold
        }

        // Полноэкранный просмотр обложки — как фото в заметках.
        val coverPath = book.coverPath
        if (showCoverViewer && !coverPath.isNullOrBlank()) {
            PhotoGalleryDialog(
                // id здесь — id фото; у обложки книги своего id нет, поэтому -1.
                photos = listOf(PhotoSource(-1L, coverPath)),
                initialIndex = 0,
                onDismiss = { showCoverViewer = false },
            )
        }

        val detailListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val scrollbarController = rememberScrollbarController(detailListState)
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                state = detailListState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollbarGestures(scrollbarController),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            item {
                Card {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CoverImage(
                                path = coverPath,
                                heightDp = 96,
                                modifier = Modifier.padding(end = 4.dp),
                                contentDescription = stringResource(R.string.label_cover),
                                onClick = if (!coverPath.isNullOrBlank()) {
                                    { showCoverViewer = true }
                                } else null,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                CopyableText(book.title, style = MaterialTheme.typography.headlineSmall)
                                CopyableText(book.author, style = MaterialTheme.typography.bodyMedium)
                                val meta = listOfNotNull(
                                    book.year?.toString(),
                                    book.publisher,
                                    book.genre,
                                    stringResource(book.status.labelRes),
                                ).joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    CopyableText(meta, style = MaterialTheme.typography.bodySmall)
                                }
                                val purchaseInfo = listOfNotNull(
                                    book.purchaseDate?.let { formatDate(it) }?.let { stringResource(R.string.label_purchased_on, it) },
                                    book.purchasePrice?.let { stringResource(R.string.price_value, it) },
                                )
                                if (purchaseInfo.isNotEmpty()) {
                                    CopyableText(
                                        text = purchaseInfo.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // Все даты прочтения — по возрастанию.
                                val readingDays = readingDaysLabel(
                                    activeDays = state.activeReadingDays,
                                    totalDays = state.totalReadingDays,
                                )
                                if (state.dates.isEmpty()) {
                                    // У читаемой книги даты окончания ещё нет,
                                    // но дни чтения по журналу уже есть.
                                    if (readingDays != null) {
                                        CopyableText(
                                            text = readingDays,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                } else {
                                    state.dates.forEachIndexed { index, ts ->
                                        CopyableText(
                                            text = if (index == 0 && readingDays != null) {
                                                stringResource(R.string.label_finished_on_with_days, formatDate(ts), readingDays)
                                            } else {
                                                stringResource(R.string.label_finished_on, formatDate(ts))
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                        // Дата прочтения — в этом же первом блоке: как у фильма,
                        // где дата просмотра тоже живёт рядом с оценкой.
                        // Без дат подпись «отметить прочитанным», с датами —
                        // «добавить дату» (перечитывание).
                        OutlinedButton(
                            onClick = { showFinishDatePicker = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (state.dates.isEmpty()) R.string.action_mark_read
                                    else R.string.action_add_finish_date,
                                ),
                            )
                        }
                        // Оценка и «Одолжено» — в одну строку: звёзды слева,
                        // галочка справа. Галочка переключает вся строка
                        // (toggleable), а не только квадрат: иначе подпись
                        // «Одолжено» выглядит некликабельной, а скринридер не
                        // знает, что это флажок.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RatingStars(
                                rating = book.rating,
                                onRate = { value ->
                                    scope.launch { viewModel.setRating(value.takeIf { it > 0 }) }
                                },
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Row(
                                modifier = Modifier.toggleable(
                                    value = book.isLent,
                                    role = Role.Checkbox,
                                    onValueChange = { lent ->
                                        scope.launch { viewModel.setLent(lent) }
                                    },
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // onCheckedChange = null: переключает строка
                                // целиком, иначе тап по квадрату сработал бы
                                // дважды.
                                Checkbox(checked = book.isLent, onCheckedChange = null)
                                Text(
                                    text = stringResource(R.string.field_is_lent),
                                    style = MaterialTheme.typography.bodyMedium,
                                    // Отступ от квадрата: без него подпись липнет
                                    // к галочке.
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            // v5: surface the new Tellico fields the user already cares about
            // (binding, subtitle, series). All other new fields live behind
            // the "Show all details" dialog — they clutter the main view.
            val v5Line = listOfNotNull(
                book.subtitle,
                book.seriesLabel(),
                book.binding,
            )
            if (v5Line.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = v5Line.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = { showInfoDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.book_info_show_all))
                            }
                        }
                    }
                }
            } else {
                item {
                    OutlinedButton(
                        onClick = { showInfoDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.book_info_show_all))
                    }
                }
            }

            // Чужие поля Tellico («livelib/fantlab» и прочие) — их больше
            // некуда спрятать: в диалоге «все поля» их не было.
            if (book.extraFields.isNotEmpty()) {
                item {
                    ExtraFieldsSection(book.extraFields)
                }
            }

            item {
                Card {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(stringResource(R.string.label_progress), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = state.progress.totalPages?.let {
                                stringResource(R.string.progress_format, state.progress.pagesRead, it, state.progress.percent)
                            } ?: stringResource(R.string.progress_no_page_count),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (state.progress.totalPages != null) {
                            LinearProgressIndicator(
                                progress = { (state.progress.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        if (state.progress.pagesRemaining != null && state.progress.pagesRemaining!! > 0) {
                            Text(
                                text = stringResource(R.string.pages_remaining, state.progress.pagesRemaining ?: 0),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        val total = book.pageCount
                        val p = pageInput.toIntOrNull()
                        val pageInRange = p != null && p in 1..(total ?: Int.MAX_VALUE)
                        val pageError = total != null && p != null && p > total
                        OutlinedTextField(
                            value = pageInput,
                            onValueChange = { pageInput = it.filter { c -> c.isDigit() } },
                            label = { Text(stringResource(R.string.label_current_page)) },
                            singleLine = true,
                            isError = pageError,
                            // Сразу цифровая клавиатура, без переключения
                            // с буквенной по кнопке «123».
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            supportingText = if (pageError) {
                                { Text(stringResource(R.string.error_page_exceeds_total, total!!)) }
                            } else null,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val v = p ?: return@IconButton
                                        if (!pageInRange) return@IconButton
                                        scope.launch {
                                            viewModel.setCurrentPage(v)
                                            pageInput = ""
                                        }
                                    },
                                    enabled = pageInRange,
                                ) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.cd_save_current_page),
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        )
                    }
                }
            }

            // Рецензия (отдельная карточка)
            val review = state.notes.firstOrNull { it.kind == NoteKind.REVIEW }
            if (review != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenNote(review.id) },
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.label_section_review),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            // Markdown body — opens the full note on tap.
                            ru.antonkw.kwbooktrack.ui.common.MarkdownText(
                                markdown = review.bodyMd,
                                textStyle = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            } else {
                // No review yet — surface the entry point so users don't have
                // to dig into the add-note FAB just to write one.
                item {
                    OutlinedButton(
                        onClick = { onAddReview(book.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.RateReview, contentDescription = null)
                        Text(
                            text = "  " + stringResource(R.string.action_write_review),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Теги — как у фильма: теги общие, различается только владелец.
            // Секция видна всегда: без неё некуда добавить первый тег.
            item {
                Column {
                    MediaTagsSection(
                        tags = state.tags,
                        suggestions = state.allTags,
                        onAddTag = viewModel::addTag,
                        onRemoveTag = viewModel::removeTag,
                    )
                }
            }

            // Заметки и цитаты
            val notesQ = notesQuery.trim().lowercase()
            val photoByNoteId = state.photos.groupBy({ it.noteId }, { it.path }).mapValues { it.value.firstOrNull() }
            val quoteNotes = state.notes.filter {
                it.kind == NoteKind.QUOTE && (notesQ.isEmpty() || it.bodyMd.lowercase().contains(notesQ))
            }
            val regularNotes = state.notes.filter {
                it.kind == NoteKind.NOTE && (notesQ.isEmpty() || it.bodyMd.lowercase().contains(notesQ))
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            stringResource(R.string.notes_list_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            value = notesQuery,
                            onValueChange = { notesQuery = it },
                            placeholder = { Text(stringResource(R.string.notes_search_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                        if (quoteNotes.isNotEmpty() || regularNotes.isNotEmpty()) {
                            if (regularNotes.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.notes_filter_notes) + " (${regularNotes.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            }
                            regularNotes.forEach { note ->
                                NoteRow(note, photoByNoteId[note.id], onOpenNote)
                            }
                            if (quoteNotes.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.notes_filter_quotes) + " (${quoteNotes.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            }
                            quoteNotes.forEach { quote ->
                                QuoteRow(quote, photoByNoteId[quote.id], onOpenNote)
                            }
                        } else if (notesQ.isNotEmpty()) {
                            Text(
                                stringResource(R.string.notes_no_results, notesQuery),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.label_sessions_count, state.sessions.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (state.sessions.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.empty_sessions),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                items(state.sessions, key = { it.id }) { session ->
                    SessionRow(
                        session = session,
                        delta = state.sessionDeltas[session.id],
                        onEdit = { editSessionTarget = session },
                        onDate = { dateSessionTarget = session },
                        onDelete = { deleteSessionTarget = session },
                    )
                }
            }

            // Padding снизу чтобы FAB не перекрывал последний элемент
            item { Spacer(modifier = Modifier.height(72.dp)) }
            }
            ru.antonkw.kwbooktrack.ui.common.VerticalListScrollbar(
                controller = scrollbarController,
                modifier = Modifier.align(Alignment.CenterEnd),
                width = 8.dp,
            )
        }
    }
}

@Composable
private fun NoteRow(note: NoteEntity, photoPath: String?, onOpen: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(note.id) }
            .padding(vertical = 8.dp),
    ) {
        if (photoPath != null) {
            NotePhotoTile(photoPath, modifier = Modifier.padding(vertical = 4.dp))
        }
        note.page?.let {
            Text(stringResource(R.string.session_end_page, it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = note.bodyMd,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = formatNoteDate(note.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun QuoteRow(quote: NoteEntity, photoPath: String?, onOpen: (Long) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(quote.id) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.FormatQuote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.padding(start = 8.dp)) {
            if (photoPath != null) {
                NotePhotoTile(photoPath, modifier = Modifier.padding(vertical = 4.dp))
            }
            Text(
                text = quote.bodyMd,
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            quote.page?.let {
                Text(stringResource(R.string.session_end_page, it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Сколько дней книга читалась (по журналу) и сколько прошло с начала до конца. */
@Composable
private fun readingDaysLabel(activeDays: Int, totalDays: Int?): String? {
    val active = if (activeDays > 0) {
        pluralStringResource(R.plurals.reading_days_active, activeDays, activeDays)
    } else {
        null
    }
    val total = if (totalDays != null) {
        pluralStringResource(R.plurals.reading_days_total, totalDays, totalDays)
    } else {
        null
    }
    return listOfNotNull(active, total).takeIf { it.isNotEmpty() }?.joinToString(", ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: ReadingSessionEntity,
    delta: Int?,
    onEdit: () -> Unit,
    onDate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val actionsLabel = stringResource(R.string.session_menu_actions)
    Box {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .combinedClickable(
                    onClick = onEdit,
                    onClickLabel = stringResource(R.string.action_edit),
                    onLongClickLabel = actionsLabel,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = SESSION_FMT.format(session.startedAt.toLocalDateTime()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Сколько страниц прочитано с прошлой записи журнала.
                    // Ноль не показываем: это либо та же страница, что и раньше,
                    // либо ничего не прочитано — в журнале это шум.
                    if (delta != null && delta != 0) {
                        Text(
                            text = stringResource(R.string.session_page_delta, delta),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    Text(
                        text = session.endPage?.let { stringResource(R.string.session_end_page, it) } ?: stringResource(R.string.session_no_page),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    // Видимая точка входа в контекстное меню: долгое нажатие
                    // без подсказки никто не находит.
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = actionsLabel,
                        )
                    }
                }
            }
        }
        // Контекстное меню: долгое нажатие по записи журнала.
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_edit)) },
                onClick = {
                    menuOpen = false
                    onEdit()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.session_menu_date)) },
                onClick = {
                    menuOpen = false
                    onDate()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

// File-level DateTimeFormatters: thread-safe and created exactly once per
// process instead of per recomposition (DateTimeFormatter.ofPattern is not
// cheap). DateTimeFormatter itself is immutable and documented as thread-safe.
private val SESSION_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale("ru"))
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale("ru"))

/** Дата (прочитал, купил) — хранится в полнонь UTC. */
private fun formatDate(epochMs: Long): String =
    DATE_FMT.format(epochMs.toDayDate())

/** Момент времени (когда создана заметка) — в зоне устройства. */
private fun formatNoteDate(epochMs: Long): String =
    DATE_FMT.format(epochMs.toLocalDay())
