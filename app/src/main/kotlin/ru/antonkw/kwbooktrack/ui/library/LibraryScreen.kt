package ru.antonkw.kwbooktrack.ui.library

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.progress.SeriesProgress
import ru.antonkw.kwbooktrack.data.text.Isbn
import ru.antonkw.kwbooktrack.data.time.toDayDate
import ru.antonkw.kwbooktrack.ui.common.CoverImage
import ru.antonkw.kwbooktrack.ui.common.formatDuration
import ru.antonkw.kwbooktrack.ui.common.FilterDropdown
import ru.antonkw.kwbooktrack.ui.common.MonthYearPickerDialog
import ru.antonkw.kwbooktrack.ui.common.PeriodOption
import ru.antonkw.kwbooktrack.ui.common.PeriodOptions
import ru.antonkw.kwbooktrack.ui.common.periodText
import ru.antonkw.kwbooktrack.ui.common.mediaLabelRes
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.db.entity.MovieEntity
import ru.antonkw.kwbooktrack.ui.common.rememberScrollbarController
import ru.antonkw.kwbooktrack.ui.common.scrollbarGestures
import ru.antonkw.kwbooktrack.ui.common.labelRes
import ru.antonkw.kwbooktrack.ui.common.seriesLabel
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onMediaClick: (MediaType, Long) -> Unit = { _, _ -> },
    onOpenStats: () -> Unit = {},
    onAddMedia: (MediaType) -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    onOpenNotes: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.currentQuery.collectAsStateWithLifecycle()
    val isGrid by viewModel.currentLayout.collectAsStateWithLifecycle()
    val order by viewModel.currentOrder.collectAsStateWithLifecycle()
    val mediaType by viewModel.currentMediaType.collectAsStateWithLifecycle()
    val bookFilter by viewModel.currentBookFilter.collectAsStateWithLifecycle()
    val movieFilter by viewModel.currentMovieFilter.collectAsStateWithLifecycle()
    val seriesFilter by viewModel.currentSeriesFilter.collectAsStateWithLifecycle()
    val period by viewModel.currentPeriod.collectAsStateWithLifecycle()
    val filter by viewModel.currentFilter.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Один state на оба режима. Скроллим вверх только при фактической смене
    // типа: при возврате с карточки LibraryScreen компонуется заново, и
    // безусловный эффект сбрасывал бы восстановленную позицию.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var lastMediaType by remember { mutableStateOf<MediaType?>(null) }
    LaunchedEffect(mediaType) {
        if (lastMediaType != null && lastMediaType != mediaType) listState.scrollToItem(0)
        lastMediaType = mediaType
    }

    var showDatePicker by remember { mutableStateOf(false) }
    // Диалог «Вид и сортировка»: плитка или список и порядок записей.
    var showOrderDialog by remember { mutableStateOf(false) }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        // ISBN приводится к 13 цифрам: по сохранённому номеру в базе найдётся
        // и книга, введённая десятизначным номером.
        val isbn = Isbn.normalize(result?.contents)
        if (isbn != null) {
            viewModel.setQuery(isbn)
        }
    }

    val scanPrompt = stringResource(R.string.scan_prompt)
    // Набор вариантов фильтра «Тип» — свой для каждого типа носителя.
    val isMovies = mediaType == MediaType.MOVIES
    val isSeries = mediaType == MediaType.SERIALS
    val filterOptions = when {
        isSeries -> SeriesFilterType.entries.map { stringResource(it.labelRes) }
        isMovies -> MovieFilterType.entries.map { stringResource(it.labelRes) }
        else -> BookFilterType.entries.map { stringResource(it.labelRes) }
    }
    val selectedFilterLabel = when {
        isSeries -> stringResource(seriesFilter.labelRes)
        isMovies -> stringResource(movieFilter.labelRes)
        else -> stringResource(bookFilter.labelRes)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    MediaTypeDropdown(
                        selected = mediaType,
                        onSelected = viewModel::setMediaType,
                    )
                },
                actions = {
                    IconButton(onClick = onOpenCalendar) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = stringResource(R.string.cd_calendar))
                    }
                    IconButton(onClick = onOpenStats) {
                        Icon(Icons.Filled.BarChart, contentDescription = stringResource(R.string.action_stats))
                    }
                    IconButton(onClick = onOpenNotes) {
                        Icon(Icons.Filled.Notes, contentDescription = stringResource(R.string.cd_open_notes))
                    }
                    IconButton(onClick = onOpenAbout) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.cd_about))
                    }
                    IconButton(onClick = { showOrderDialog = true }) {
                        Icon(
                            Icons.Filled.Sort,
                            contentDescription = stringResource(R.string.cd_view_and_sort),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onAddMedia(mediaType) }) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(
                        when {
                            isSeries -> R.string.cd_add_series
                            isMovies -> R.string.cd_add_movie
                            else -> R.string.cd_add_book
                        },
                    ),
                )
            }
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
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_query))
                            }
                        }
                        // Сканер ISBN — только для книг: у фильма и сериала ISBN нет.
                        if (!isMovies && !isSeries) {
                            IconButton(onClick = {
                                val act = context as? Activity ?: return@IconButton
                                val options = ScanOptions().apply {
                                    setDesiredBarcodeFormats(ScanOptions.PRODUCT_CODE_TYPES)
                                    setPrompt(scanPrompt)
                                    setBeepEnabled(false)
                                }
                                scanLauncher.launch(options)
                            }) {
                                Icon(
                                    Icons.Filled.QrCodeScanner,
                                    contentDescription = stringResource(R.string.cd_scan_isbn),
                                )
                            }
                        }
                    }
                },
                placeholder = {
                    Text(
                        stringResource(
                            when {
                                isSeries -> R.string.search_hint_series
                                isMovies -> R.string.search_hint_movies
                                else -> R.string.search_hint
                            },
                        ),
                    )
                },
                singleLine = true,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = periodText(period),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.label_period)) },
                    trailingIcon = {
                        Icon(Icons.Filled.CalendarToday, contentDescription = stringResource(R.string.cd_choose_period))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showDatePicker = true },
                    singleLine = true,
                    enabled = false,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
                FilterDropdown(
                    label = stringResource(R.string.label_type),
                    selectedLabel = selectedFilterLabel,
                    options = filterOptions,
                    onSelected = { idx ->
                        when {
                            isSeries -> viewModel.setSeriesFilter(SeriesFilterType.entries[idx])
                            isMovies -> viewModel.setMovieFilter(MovieFilterType.entries[idx])
                            else -> viewModel.setBookFilter(BookFilterType.entries[idx])
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                if (filter.isActive) {
                    // Зачёркнутая воронка — сброс фильтров: кнопка занимает
                    // меньше места, чем слово, и говорит о действии картинкой.
                    IconButton(onClick = viewModel::clearFilters) {
                        Icon(
                            imageVector = Icons.Filled.FilterAltOff,
                            contentDescription = stringResource(R.string.cd_reset_filters),
                        )
                    }
                }
            }

            val loadedState = state as? LibraryUiState.Loaded
            if (filter.isActive && loadedState != null) {
                Text(
                    text = stringResource(R.string.matches_count, loadedState.items.size),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (val s = state) {
                LibraryUiState.Loading -> CenterBox { CircularProgressIndicator() }
                is LibraryUiState.Loaded -> {
                    if (s.items.isEmpty()) {
                        CenterBox {
                            Text(
                                text = when {
                                    !query.isBlank() -> stringResource(R.string.empty_search, query)
                                    filter.isActive -> when {
                                        isSeries -> stringResource(R.string.empty_no_matches_series)
                                        isMovies -> stringResource(R.string.empty_no_matches_movies)
                                        else -> stringResource(R.string.empty_no_matches)
                                    }
                                    isSeries -> stringResource(R.string.empty_library_series)
                                    isMovies -> stringResource(R.string.empty_library_movies)
                                    else -> stringResource(R.string.empty_library)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        val controller = rememberScrollbarController(listState)
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Видимая полоса — 8dp в правом поле экрана, поля
                            // списка симметричны. Зона захвата (40dp) живёт
                            // в списке: полоса не залезает на карточки, но
                            // поймать её пальцем можно широко.
                            val scrollbarWidth = 8.dp
                            // Нижний отступ — под FAB, иначе последняя карточка
                            // прячется под кнопкой «Добавить».
                            val contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 16.dp,
                                bottom = 16.dp + 72.dp,
                            )
                            if (isGrid) {
                                val rows = remember(s.items) { s.items.chunked(3) }
                                LazyColumn(
                                    state = listState,
                                    contentPadding = contentPadding,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .scrollbarGestures(controller),
                                ) {
                                    itemsIndexed(rows, key = { i, row -> "${row.firstOrNull()?.id ?: 0L}_$i" }) { i, row ->
                                        // Высота плитки считается явно: обложка
                                        // 2:3 + фиксированный блок под текстом.
                                        // Иначе у плиток разная высота и
                                        // полоса прогресса уезжает за край.
                                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                            val gap = 12.dp
                                            val tileWidth = (maxWidth - gap * 2) / 3
                                            val coverHeight = tileWidth * 3f / 2f
                                            val tileHeight = coverHeight + 116.dp
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(tileHeight),
                                                horizontalArrangement = Arrangement.spacedBy(gap),
                                            ) {
                                                row.forEach { item ->
                                                    when (item) {
                                                        is LibraryItem.Book -> BookCoverCard(
                                                            item = item,
                                                            coverHeight = coverHeight,
                                                            onClick = { onMediaClick(MediaType.BOOKS, item.id) },
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight(),
                                                        )
                                                        is LibraryItem.Movie -> MovieCoverCard(
                                                            item = item,
                                                            coverHeight = coverHeight,
                                                            onClick = { onMediaClick(MediaType.MOVIES, item.id) },
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight(),
                                                        )
                                                        is LibraryItem.Series -> SeriesCoverCard(
                                                            item = item,
                                                            coverHeight = coverHeight,
                                                            onClick = { onMediaClick(MediaType.SERIALS, item.id) },
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight(),
                                                        )
                                                    }
                                                }
                                                repeat(3 - row.size) {
                                                    Box(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    contentPadding = contentPadding,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .scrollbarGestures(controller),
                                ) {
                                    items(s.items, key = { it.id }) { item ->
                                        when (item) {
                                            is LibraryItem.Book -> BookListCard(item) {
                                                onMediaClick(MediaType.BOOKS, item.id)
                                            }
                                            is LibraryItem.Movie -> MovieListCard(item) {
                                                onMediaClick(MediaType.MOVIES, item.id)
                                            }
                                            is LibraryItem.Series -> SeriesListCard(item) {
                                                onMediaClick(MediaType.SERIALS, item.id)
                                            }
                                        }
                                    }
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

    if (showOrderDialog) {
        LibraryOrderDialog(
            mediaType = mediaType,
            isGrid = isGrid,
            order = order,
            onLayoutChange = viewModel::setLayout,
            onSortChange = viewModel::setSort,
            onDirectionChange = viewModel::setDescending,
            onDismiss = { showOrderDialog = false },
        )
    }

    if (showDatePicker) {
        val today = LocalDate.now()
        val max = YearMonth.of(today.year, today.month)
        val min = YearMonth.of(today.year - 5, 1)
        val initial = period.startMillis?.let { it.toDayDate() }
            ?.let { YearMonth.of(it.year, it.monthValue) } ?: max
        MonthYearPickerDialog(
            initial = initial,
            min = min,
            max = max,
            initialWholeYear = period.wholeYear,
            onDismiss = { showDatePicker = false },
            onConfirm = { ym ->
                viewModel.setPeriod(
                    PeriodOption.month(ym.year, ym.monthValue, PeriodOptions.monthRes(ym.monthValue)),
                )
                showDatePicker = false
            },
            onConfirmYear = { year ->
                viewModel.setPeriod(PeriodOption.year(year))
                showDatePicker = false
            },
        )
    }
}

@Composable
private fun BookListCard(item: LibraryItem.Book, onClick: () -> Unit) {
    val book = item.book
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                path = book.coverPath,
                heightDp = 64,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    book.seriesLabel(),
                    stringResource(book.status.labelRes),
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (book.rating != null && book.rating > 0) {
                    Row(modifier = Modifier.padding(top = 2.dp)) {
                        repeat(book.rating) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
                if (item.progressPercent > 0) {
                    LinearProgressIndicator(
                        progress = { item.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCoverCard(
    item: LibraryItem.Book,
    coverHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val book = item.book
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            CoverImage(
                path = book.coverPath,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight),
            )
            // Текст занимает свободное место, рейтинг и полоса — нижний край.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (book.rating != null && book.rating > 0) {
                    repeat(book.rating) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(12.dp))
                }
            }
            if (item.progressPercent > 0) {
                LinearProgressIndicator(
                    progress = { item.progressPercent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            } else {
                // Пустое место под полосу, чтобы звёзды в соседних плитках
                // стояли на одной высоте.
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

/**
 * Переключатель типа носителя в заголовке — «Книги ⇄ Фильмы».
 *
 * Тот же выпадающий список, что у фильтра «Тип»: список вариантов и список
 * значений — одно и то же, и порядок enum'а задаёт порядок в меню.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaTypeDropdown(
    selected: MediaType,
    onSelected: (MediaType) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
    ) {
        // Стрелка — как у фильтра «Тип»: без неё заголовок выглядит
        // обычным текстом, и про переключение не догадаться.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.menuAnchor(),
        ) {
            Text(
                text = stringResource(selected.mediaLabelRes),
                style = MaterialTheme.typography.titleLarge,
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            MediaType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(stringResource(type.mediaLabelRes)) },
                    onClick = { onSelected(type); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun MovieListCard(item: LibraryItem.Movie, onClick: () -> Unit) {
    val movie = item.movie
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                path = movie.coverPath,
                heightDp = 64,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = movie.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = movie.director.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    movie.genre,
                    movie.durationMin?.let { formatDuration(it) },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (movie.rating != null && movie.rating > 0) {
                    Row(modifier = Modifier.padding(top = 2.dp)) {
                        repeat(movie.rating) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieCoverCard(
    item: LibraryItem.Movie,
    coverHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val movie = item.movie
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            CoverImage(
                path = movie.coverPath,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight),
            )
            // Как у книг: текст занимает свободное место, рейтинг — низ.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
            ) {
                Text(
                    text = movie.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = movie.director.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (movie.rating != null && movie.rating > 0) {
                    repeat(movie.rating) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(12.dp))
                }
            }
            // Пустое место под полосу прогресса — как у книг.
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

/** Сериал в списке: обложка, название и прогресс «S2E5 · 12/62». */
@Composable
private fun SeriesListCard(item: LibraryItem.Series, onClick: () -> Unit) {
    val series = item.movie
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                path = series.coverPath,
                heightDp = 64,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                SeriesMeta(item)
                SeriesProgressBar(item)
            }
        }
    }
}

/** Сериал в плитке: обложка, название и полоса прогресса. */
@Composable
private fun SeriesCoverCard(
    item: LibraryItem.Series,
    coverHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val series = item.movie
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            CoverImage(
                path = series.coverPath,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
            ) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                SeriesMeta(item)
            }
            SeriesProgressBar(item)
        }
    }
}

/** «N сезонов · M эпизодов» — всегда; ниже прогресс, если он есть. */
@Composable
private fun SeriesMeta(item: LibraryItem.Series) {
    Text(
        text = pluralStringResource(
            R.plurals.series_seasons_count,
            item.seasonsCount,
            item.seasonsCount,
        ) + " · " + pluralStringResource(
            R.plurals.series_episodes_count,
            item.totalEpisodes,
            item.totalEpisodes,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    val progress = seriesProgressText(item)
    if (progress != null) {
        Text(
            text = progress,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Прогресс сериала строкой: «S2E5 · 12/62». */
@Composable
private fun seriesProgressText(item: LibraryItem.Series): String? {
    val season = item.currentSeason
    val episode = item.currentEpisode
    if (season == null || episode == null) return null
    return stringResource(
        R.string.series_list_progress,
        season,
        episode,
        item.watchedEpisodes,
        item.totalEpisodes,
    )
}

/** Полоса прогресса сериала — по просмотренным эпизодам. */
@Composable
private fun SeriesProgressBar(item: LibraryItem.Series) {
    if (item.totalEpisodes <= 0) {
        // Пустое место под полосу, чтобы плитки стояли на одной высоте.
        Spacer(modifier = Modifier.height(6.dp))
        return
    }
    val percent = SeriesProgress.percent(item.watchedEpisodes, item.totalEpisodes)
    if (percent > 0) {
        LinearProgressIndicator(
            progress = { percent / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = MaterialTheme.colorScheme.tertiary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    } else {
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
