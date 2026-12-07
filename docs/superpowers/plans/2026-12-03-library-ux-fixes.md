# UX-правки библиотеки, календаря и импорта — план реализации

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Закрыть восемь бытовых UX-проблем: фильтр «Одолжено», прокрутка списка вверх при смене типа носителя, календарь на одном экране, поворот без потери навигации, копирование полей карточек, отсутствие страниц у заметок фильмов, компактные сюжет/рецензия/комментарии фильма с поп-апом, прогресс импорта.

**Architecture:** Точечные правки существующих ViewModel/Compose-экранов и двух use case'ов импорта. Новый общий компонент — только `CopyableText`; диалог секций фильма и `markdownPreview` живут в `MovieDetailScreen`/`MarkdownText`. Схема БД и экспорт не меняются.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Room, Hilt, JUnit4 + Robolectric + Truth, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-03-library-ux-fixes-design.md`

## Global Constraints

- Работаем в текущей ветке `main` (каталоговый поиск фильмов — отдельные ветки, их код не трогаем).
- `app/build.gradle.kts`: `versionCode` — сквозная нумерация по всем веткам. Максимум в репозитории = **124**, поэтому первый коммит ставит **125**, каждый следующий — +1 (Task N → 124+N). `versionName` = `"0.9.8-ux.N"` (Task N).
- Pre-commit hook (`core.hooksPath=hooks`) требует смены `versionName` И `versionCode` в каждом коммите.
- Без новых зависимостей. Без миграций Room и изменений `books.csv`/`movies.csv`.
- Любая новая строка UI — сразу в `values/strings.xml` и `values-en/strings.xml`.
- Сборка только debug: `./gradlew :app:assembleDebug`. Никаких `assembleRelease`/`--production`.
- Тесты: `./gradlew :app:testDebugUnitTest --tests "<шаблон>"`; полный прогон — `./gradlew :app:testDebugUnitTest`.
- В репозитории нет Compose UI-тестов и нет подключённого устройства: layout-правки проверяются сборкой + ручным чек-листом Task 9.
- Код каталогов (`data/catalog/*`, lookup-части `MovieEdit*`, `AddBook*`) не трогать.

## Review Focus

1. Старая заметка фильма с `page` из прошлых версий: страница не показывается, не попадает в «Поделиться» и стирается при сохранении — тест Task 6.
2. «Одолжено» + активный период: книга без дат в период не попадает, в «всё время» — попадает; не-одолженные книги не попадают никогда — тесты Task 1.
3. Импорт пустого архива (`total == 0`): индикатор не делит на ноль и не показывает «0 из 0», а уходит в ошибку «нет записей» — guard в Task 8 + существующий тест пустого CSV.
4. Календарь с 6 неделями (месяц, начинающийся в субботу) и в ландшафте: ячейка клампится к 72 dp, сетка скроллится, ничего не наезжает — ручная проверка Task 9.
5. Поворот экрана с несохранённой формой фильма: введённое не теряется, диалог «Несохранённые изменения» продолжает работать — ручная проверка Task 9.
6. Превью рецензии с markdown-ссылками/картинками: в трёхстрочном превью нет `[]()` и URL — тест Task 7.

---

### Task 1: Фильтр «Одолжено»

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryViewModel.kt:44-51` (enum), `:190-217` (applyBookFilters)
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryViewModelTest.kt` (в конец класса, перед private-хелперами)
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `BookFilterType.LENT` — новый last-элемент enum с `labelRes = R.string.field_is_lent`; семантика фильтра = «как ALL, плюс `book.isLent`».
- Consumes: `PeriodOption.matchesAny(vararg Long?)`, `readDates(book, extraDates)` — существующие.

- [ ] **Step 1: Написать падающие тесты**

```kotlin
@Test
fun lentFilterKeepsOnlyLentBooks() = runTest(dispatcher) {
    repository.insert(purchased("Одолжена в марте", LocalDate.of(2026, 3, 1)).copy(isLent = true))
    repository.insert(purchased("Дома", LocalDate.of(2026, 3, 2)))
    repository.insert(
        BookEntity(title = "Одолжена без дат", author = "A", isLent = true, createdAt = 0L, updatedAt = 0L),
    )
    val viewModel = viewModel()
    viewModel.setBookFilter(BookFilterType.LENT)
    val loaded = viewModel.uiState.first {
        it is LibraryUiState.Loaded && it.filter.bookType == BookFilterType.LENT
    } as LibraryUiState.Loaded
    // «Всё время»: книга без дат тоже видна — как под фильтром «Все».
    assertThat(loaded.titles()).containsExactly("Одолжена в марте", "Одолжена без дат")
}

@Test
fun lentFilterRespectsPeriod() = runTest(dispatcher) {
    repository.insert(purchased("Одолжена в марте", LocalDate.of(2026, 3, 1)).copy(isLent = true))
    repository.insert(purchased("Одолжена в 2025", LocalDate.of(2025, 3, 1)).copy(isLent = true))
    repository.insert(
        BookEntity(title = "Одолжена без дат", author = "A", isLent = true, createdAt = 0L, updatedAt = 0L),
    )
    val viewModel = viewModel()
    viewModel.setBookFilter(BookFilterType.LENT)
    viewModel.setPeriod(PeriodOption.year(2026))
    val loaded = viewModel.uiState.first {
        it is LibraryUiState.Loaded && it.filter.period.wholeYear
    } as LibraryUiState.Loaded
    // Период сужает как «Все»: без дат в год не попасть.
    assertThat(loaded.titles()).containsExactly("Одолжена в марте")
}
```

- [ ] **Step 2: Прогнать тесты — должны упасть**

Run: `./gradlew :app:testDebugUnitTest --tests "*LibraryViewModelTest"`
Expected: FAIL — `Unresolved reference: LENT`.

- [ ] **Step 3: Добавить значение enum и ветку фильтра**

В `BookFilterType` после `PURCHASED`:

```kotlin
    /** Одолжены другим — период сужает по любой дате книги, как «Все». */
    LENT(R.string.field_is_lent),
```

В `applyBookFilters`, после ветки `PURCHASED`:

```kotlin
                BookFilterType.LENT ->
                    book.isLent && filters.period.matchesAny(
                        *readDates(book, extraDates).plus(book.startedAt).plus(book.purchaseDate).toTypedArray(),
                    )
```

Строка `field_is_lent` уже есть в обоих `strings.xml` — новых строк нет.

- [ ] **Step 4: Прогнать тесты — должны пройти**

Run: `./gradlew :app:testDebugUnitTest --tests "*LibraryViewModelTest"`
Expected: PASS.

- [ ] **Step 5: Поднять версию и закоммитить**

`app/build.gradle.kts`: `versionCode = 125`, `versionName = "0.9.8-ux.1"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryViewModel.kt \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryViewModelTest.kt \
        app/build.gradle.kts
git commit -m "0.9.8-ux.1 — фильтр «Одолжено»"
```

---

### Task 2: Смена типа носителя — список наверх

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryScreen.kt:106-114` (состояние экрана), `:312` (внутреннее `rememberLazyListState`)
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Consumes: `mediaType: MediaType` из `viewModel.currentMediaType`.
- Produces: один `LazyListState` на экран; скролл в начало выполняется только при фактической смене типа (возврат с карточки позицию сохраняет — `remember` сбрасывается, эффект не скроллит).

- [ ] **Step 1: Поднять state списка на уровень экрана**

После `val context = LocalContext.current` (строка ~114) добавить:

```kotlin
    // Один state на оба режима. Скроллим вверх только при фактической смене
    // типа: при возврате с карточки LibraryScreen компонуется заново, и
    // безусловный эффект сбрасывал бы восстановленную позицию.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var lastMediaType by remember { mutableStateOf<MediaType?>(null) }
    LaunchedEffect(mediaType) {
        if (lastMediaType != null && lastMediaType != mediaType) listState.scrollToItem(0)
        lastMediaType = mediaType
    }
```

Добавить импорты `androidx.compose.runtime.LaunchedEffect` и `androidx.compose.runtime.getValue`/`setValue` (последние уже есть).

- [ ] **Step 2: Убрать внутренний state**

В ветке `is LibraryUiState.Loaded` удалить строку

```kotlin
                        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
```

(обе `LazyColumn` уже используют внешний `listState`).

- [ ] **Step 3: Собрать debug**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL. Ручная проверка в Task 9 (переключение книг/фильмов → список сверху; возврат с карточки → позиция та же).

- [ ] **Step 4: Поднять версию и закоммитить**

`versionCode = 126`, `versionName = "0.9.8-ux.2"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/library/LibraryScreen.kt app/build.gradle.kts
git commit -m "0.9.8-ux.2 — список библиотеки прокручивается наверх при смене типа"
```

---

### Task 3: Календарь помещается на экран

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/calendar/CalendarScreen.kt:171-188` (сетка), `:244-259` (DayCell), `:310-322` (плитки нескольких обложек)
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `DayCell(day, mode, isMovies, cellHeight: Dp, onOpenMedia)`; высота ячейки = `maxHeight / недель`, клампится в `72.dp..140.dp`.

- [ ] **Step 1: Обернуть сетку в BoxWithConstraints и посчитать высоту**

Заменить `LazyVerticalGrid(...)` (строки 171-188) на:

```kotlin
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(top = 4.dp)) {
                // Сетка целиком на экране: ячейка делит свободную высоту на
                // число недель. В ландшафте не мельче 72dp — тогда сетка скроллится.
                val weeks = (uiState.days.size / 7).coerceAtLeast(1)
                val cellHeight = (maxHeight / weeks.toFloat()).coerceIn(72.dp, 140.dp)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(7),
                    contentPadding = PaddingValues(0.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Key on the date string so scroll state and any per-cell state survive month
                    // changes — without it, swapping the underlying days list leaves
                    // the grid thinking item N at index N when in fact the date moved.
                    items(
                        count = uiState.days.size,
                        key = { idx -> uiState.days[idx]?.date?.toString() ?: "pad_$idx" },
                    ) { idx ->
                        val day = uiState.days[idx]
                        DayCell(
                            day = day,
                            mode = mode,
                            isMovies = mediaType == MediaType.MOVIES,
                            cellHeight = cellHeight,
                            onOpenMedia = onOpenMedia,
                        )
                    }
                }
            }
```

Импорт: `androidx.compose.foundation.layout.BoxWithConstraints`.

- [ ] **Step 2: Прокинуть высоту в DayCell и убрать фиксированные 140/110**

Сигнатура:

```kotlin
private fun DayCell(
    day: CalendarDay?,
    mode: CalendarMode,
    isMovies: Boolean,
    cellHeight: Dp,
    onOpenMedia: (MediaType, Long) -> Unit,
)
```

`Modifier.height(140.dp)` → `Modifier.height(cellHeight)`.

Ветку `else ->` (несколько книг) заменить фиксированные `perTileHeight` на равные части свободной высоты:

```kotlin
                    else -> {
                        day.books.take(3).forEach { book ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = true)
                                    .padding(vertical = 1.dp),
                            ) {
                                CoverTile(book, fillHeight = true, mediaType = mediaType, onOpenMedia = onOpenMedia)
                            }
                        }
                    }
```

Импорт `androidx.compose.ui.unit.Dp` уже неявно используется через `dp` — добавить `import androidx.compose.ui.unit.Dp`.

- [ ] **Step 3: Собрать debug**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL. Ручная проверка: портрет — календарь целиком, кнопки «Сегодня» и недели видны; февраль (4-5 недель) — ячейки выше, август (6 недель) — ниже, ландшафт — сетка скроллится (Task 9).

- [ ] **Step 4: Поднять версию и закоммитить**

`versionCode = 127`, `versionName = "0.9.8-ux.3"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/calendar/CalendarScreen.kt app/build.gradle.kts
git commit -m "0.9.8-ux.3 — календарь помещается на экран"
```

---

### Task 4: Поворот экрана не пересоздаёт Activity

**Files:**
- Modify: `app/src/main/AndroidManifest.xml:23-31`
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `MainActivity` с `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden"` — навигационный стек и ViewModel переживают поворот.

- [ ] **Step 1: Добавить configChanges**

```xml
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:theme="@style/Theme.KwBooktrack"
            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden">
```

Комментарий в манифесте (одна строка): `<!-- Поворот не пересоздаёт Activity: NavHost и ViewModel остаются живыми. Ландшафтных ресурсов в проекте нет. -->`

- [ ] **Step 2: Собрать debug**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

Ручная проверка (Task 9): открыть календарь → повернуть → остаёмся в календаре, окно добавления фильма не всплывает; форма фильма с введённым названием → повернуть → текст на месте; «Назад» по-прежнему показывает диалог «Несохранённые изменения».

- [ ] **Step 3: Поднять версию и закоммитить**

`versionCode = 128`, `versionName = "0.9.8-ux.4"`.

```bash
git add app/src/main/AndroidManifest.xml app/build.gradle.kts
git commit -m "0.9.8-ux.4 — поворот экрана не пересоздаёт Activity"
```

---

### Task 5: Копирование полей на карточках книги и фильма

**Files:**
- Create: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/CopyableText.kt`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/BookInfoDialog.kt:164-175` (перегрузка `copyToClipboard`)
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/movies/MovieDetailScreen.kt:190-215` (заголовок/оригинальное), `:388-406` (MovieFieldRow), `:372-386` (MovieFieldRows)
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailScreen.kt:219-249` (заголовок карточки)
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `@Composable fun CopyableText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium, color: Color = Color.Unspecified)` — тап копирует `text`, тост `R.string.note_copied` («Скопировано»), клип-лейбл `R.string.action_copy`.
- Produces: `internal fun copyToClipboard(context: Context, value: String, @StringRes labelRes: Int, @StringRes toastRes: Int = R.string.book_info_copied)` — прежний вызов из `BookInfoDialog` не меняется.

- [ ] **Step 1: Создать CopyableText**

```kotlin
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
```

- [ ] **Step 2: Расширить copyToClipboard**

В `BookInfoDialog.kt`:

```kotlin
internal fun copyToClipboard(
    context: Context,
    value: String,
    @androidx.annotation.StringRes labelRes: Int,
    @androidx.annotation.StringRes toastRes: Int = R.string.book_info_copied,
) {
    val label = context.getString(labelRes)
    val clip = ClipData.newPlainText(label, value)
    context.getSystemService(Context.CLIPBOARD_SERVICE)?.let { service ->
        (service as ClipboardManager).setPrimaryClip(clip)
    }
    Toast.makeText(context, context.getString(toastRes, value), Toast.LENGTH_SHORT).show()
}
```

`note_copied` без `%1$s` — лишний аргумент `getString` игнорирует.

- [ ] **Step 3: Карточка фильма**

- Заголовок: `Text(text = movie.title, style = ...titleLarge)` → `CopyableText(movie.title, style = MaterialTheme.typography.titleLarge)`.
- Оригинальное название: `Text(...)` → `CopyableText(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)`.
- `MovieFieldRow`: непустой не-URL `Text(text = value, style = MaterialTheme.typography.bodyMedium)` → `CopyableText(value)`. Ветку `asUrl`/`UrlText` не трогать.
- `MovieFieldRows`: `Text(text = it, style = MaterialTheme.typography.bodyMedium)` → `CopyableText(it)`.

- [ ] **Step 4: Карточка книги**

В шапке (`BookDetailScreen`, строки 219-249):
- `Text(book.title, style = headlineSmall)` → `CopyableText(book.title, style = MaterialTheme.typography.headlineSmall)`.
- `Text(book.author, style = bodyMedium)` → `CopyableText(book.author)`.
- `Text(meta, style = bodySmall)` → `CopyableText(meta, style = MaterialTheme.typography.bodySmall)`.
- `Text(purchaseInfo.joinToString(" · "), style = bodySmall, color = onSurfaceVariant)` → `CopyableText(..., style = bodySmall, color = onSurfaceVariant)`.
- Даты прочтения: `Text(text = stringResource(R.string.label_finished_on, formatDate(ts)), style = bodySmall, color = primary)` → `CopyableText(text = stringResource(...), style = bodySmall, color = primary)`.

- [ ] **Step 5: Собрать debug**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL. Ручная проверка (Task 9): тап по названию/автору/жанру/режиссёру копирует и показывает тост; URL в поле «Ссылка» по-прежнему открывает браузер.

- [ ] **Step 6: Поднять версию и закоммитить**

`versionCode = 129`, `versionName = "0.9.8-ux.5"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/CopyableText.kt \
        app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/BookInfoDialog.kt \
        app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/movies/MovieDetailScreen.kt \
        app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailScreen.kt \
        app/build.gradle.kts
git commit -m "0.9.8-ux.5 — копирование полей карточек"
```

---

### Task 6: У заметок фильмов нет страниц

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/notes/NoteEditorViewModel.kt:25-40` (state), `:70-93` (init/load), `:127-145` (save)
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/notes/NoteEditorScreen.kt:121-128` (поле страницы)
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/notes/NoteDetailScreen.kt:246` (pageLine), `:253-262` (share), `:367-369` (показ)
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/notes/NotesListScreen.kt:185-194`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/notes/NoteEditorViewModelTest.kt`
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `NoteEditorState.showPage: Boolean` (по умолчанию `true`); `false` для `NoteEntity.mediaType == MediaType.MOVIES`, тогда `save()` пишет `page = null`.
- Consumes: существующее поле `NoteEditorViewModel.mediaType`.

- [ ] **Step 1: Написать падающие тесты**

В `NoteEditorViewModelTest` расширить `newVm` параметром `mediaType: MediaType = MediaType.BOOKS` и добавить его в `SavedStateHandle`:

```kotlin
    private fun newVm(
        bookId: Long = 1L,
        noteId: Long = 0L,
        mediaType: MediaType = MediaType.BOOKS,
        photoRepository: PhotoRepository = this.photoRepository,
    ) = NoteEditorViewModel(
        androidx.lifecycle.SavedStateHandle(
            mapOf("mediaId" to bookId, "noteId" to noteId, "mediaType" to mediaType.name),
        ),
        noteRepository,
        photoRepository,
        ApplicationProvider.getApplicationContext(),
    )
```

(существующий `.filterValues { ... }` убрать — он был нужен только чтобы не класть `noteId = 0`; `noteId = 0L` безопасен: `noteId > 0` ложно.)

Тесты:

```kotlin
@Test
fun movieNoteHasNoPageAndSavesWithoutPage() = runTest(dispatcher) {
    val vm = newVm(bookId = 7L, mediaType = MediaType.MOVIES)
    assertThat(vm.state.value.showPage).isFalse()
    vm.setPage("42")
    vm.setBody("отзыв")
    vm.save()
    advanceUntilIdle()

    val note = db.noteDao().observeAll().first().single()
    assertThat(note.page).isNull()
    assertThat(note.mediaType).isEqualTo(MediaType.MOVIES)
}

@Test
fun bookNoteStillSavesPage() = runTest(dispatcher) {
    val bookId = insertBook()
    val vm = newVm(bookId)
    assertThat(vm.state.value.showPage).isTrue()
    vm.setPage("42")
    vm.setBody("текст")
    vm.save()
    advanceUntilIdle()

    assertThat(db.noteDao().observeAll().first().single().page).isEqualTo(42)
}

@Test
fun editingOldMovieNoteClearsPageOnSave() = runTest(dispatcher) {
    // Заметка фильма, сохранённая старой версией со страницей: страница
    // больше не показывается и стирается при сохранении.
    val noteId = noteRepository.insert(
        NoteEntity(
            mediaId = 7L, mediaType = MediaType.MOVIES, page = 10,
            bodyMd = "старое", kind = NoteKind.NOTE, createdAt = 0L, updatedAt = 0L,
        ),
    )
    val vm = NoteEditorViewModel(
        androidx.lifecycle.SavedStateHandle(mapOf("noteId" to noteId)),
        noteRepository,
        photoRepository,
        ApplicationProvider.getApplicationContext(),
    )
    vm.state.first { it.loaded }
    assertThat(vm.state.value.showPage).isFalse()
    vm.save()
    advanceUntilIdle()

    assertThat(noteRepository.findById(noteId)!!.page).isNull()
}
```

- [ ] **Step 2: Прогнать — упадут**

Run: `./gradlew :app:testDebugUnitTest --tests "*NoteEditorViewModelTest"`
Expected: FAIL — `Unresolved reference: showPage`.

- [ ] **Step 3: Реализовать showPage**

`NoteEditorState`:

```kotlin
    /** Поле «Страница» — только для книг: у фильма страниц нет. */
    val showPage: Boolean = true,
```

Инициализация: `private val _state = MutableStateFlow(NoteEditorState(showPage = mediaType != MediaType.MOVIES))`.

Загрузка существующей заметки: в `copy(...)` добавить `showPage = (note?.mediaType ?: mediaType) != MediaType.MOVIES`.

`save()`: `page = if (s.showPage) s.pageText.toIntOrNull() else null`.

- [ ] **Step 4: Спрятать поле и показ**

`NoteEditorScreen`: `OutlinedTextField` страницы обернуть в `if (state.showPage) { ... }`.

`NoteDetailScreen`:
```kotlin
val pageLine = loaded.note.page
    ?.takeIf { loaded.note.mediaType == MediaType.BOOKS }
    ?.let { stringResource(R.string.note_page_label, it) }
```
и в контенте:
```kotlin
if (state.note.mediaType == MediaType.BOOKS) {
    state.note.page?.let {
        Text(stringResource(R.string.note_page_label, it), style = MaterialTheme.typography.labelLarge)
    }
}
```

`NotesListScreen`: блок `item.note.page?.let { ... }` обернуть в `if (item.note.mediaType == MediaType.BOOKS) { ... }`.

- [ ] **Step 5: Прогнать тесты — должны пройти**

Run: `./gradlew :app:testDebugUnitTest --tests "*NoteEditorViewModelTest"`
Expected: PASS (новые 3 + существующие).

- [ ] **Step 6: Поднять версию и закоммитить**

`versionCode = 130`, `versionName = "0.9.8-ux.6"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/notes/ \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/notes/NoteEditorViewModelTest.kt \
        app/build.gradle.kts
git commit -m "0.9.8-ux.6 — у заметок и рецензий фильмов нет страниц"
```

---

### Task 7: Компактные сюжет/рецензия/комментарии фильма с поп-апом

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/MarkdownText.kt` (в конец файла)
- Create: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/common/MarkdownPreviewTest.kt`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/movies/MovieDetailScreen.kt:251-277` (секции), `:74-105` (состояние), конец `Scaffold`-контента (диалог)
- Modify: `app/src/main/res/values/strings.xml`, `app/src/main/res/values-en/strings.xml` (`action_close`)
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `internal fun markdownPreview(markdown: String, maxChars: Int = 220): String` — markdown → плоский текст, пробелы схлопнуты, длинный обрезан с `…`.
- Produces: `@Composable private fun MovieTextSection(@StringRes titleRes: Int, markdown: String, onOpen: () -> Unit)` и `private enum class MovieSection { PLOT, REVIEW, COMMENTS }`.
- Consumes: `onOpenNote(Long)`, `onEditMovie(Long)`, `MarkdownText`, `MovieEntity`, `NoteEntity`.

- [ ] **Step 1: Написать падающие тесты превью**

```kotlin
package ru.antonkw.kwbooktrack.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownPreviewTest {

    @Test
    fun stripsMarkdownAndCollapsesWhitespace() {
        assertThat(
            markdownPreview("## Заголовок\n\n**жирный** и [ссылка](https://example.com)"),
        ).isEqualTo("Заголовок жирный и ссылка")
    }

    @Test
    fun truncatesLongTextWithEllipsis() {
        val preview = markdownPreview("а".repeat(500), maxChars = 100)
        assertThat(preview).hasLength(101)
        assertThat(preview).endsWith("…")
    }
}
```

- [ ] **Step 2: Прогнать — упадут**

Run: `./gradlew :app:testDebugUnitTest --tests "*MarkdownPreviewTest"`
Expected: FAIL — `Unresolved reference: markdownPreview`.

- [ ] **Step 3: Реализовать markdownPreview**

В конец `MarkdownText.kt`:

```kotlin
/**
 * Плоский текст для превью: карточка фильма показывает три строки, а не
 * полстраницы markdown. Картинки выкидываем, ссылки — текстом.
 */
internal fun markdownPreview(markdown: String, maxChars: Int = 220): String {
    val plain = markdown
        .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), " ")
        .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "${'$'}1")
        .replace(Regex("[#>*_`~]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (plain.length <= maxChars) plain else plain.take(maxChars).trimEnd() + "…"
}
```

- [ ] **Step 4: Прогнать — должны пройти**

Run: `./gradlew :app:testDebugUnitTest --tests "*MarkdownPreviewTest"`
Expected: PASS.

- [ ] **Step 5: Строка «Закрыть»**

`values/strings.xml` (рядом с `action_edit`): `<string name="action_close">Закрыть</string>`
`values-en/strings.xml`: `<string name="action_close">Close</string>`

- [ ] **Step 6: Карточки секций в MovieDetailScreen**

Состояние в начале композабла:

```kotlin
    var openSection by remember { mutableStateOf<MovieSection?>(null) }
    val context = LocalContext.current
```

Заменить три инлайн-секции (plot, review, comments):

```kotlin
            val plot = movie.plot
            if (!plot.isNullOrBlank()) {
                MovieTextSection(R.string.movie_field_plot, plot) { openSection = MovieSection.PLOT }
            }

            if (review != null) {
                MovieTextSection(R.string.movie_field_review, review.bodyMd) {
                    openSection = MovieSection.REVIEW
                }
            } else {
                // Рецензии ещё нет — показываем входную точку, чтобы не искать
                // её в кнопке добавления заметки.
                OutlinedButton(
                    onClick = { onAddReview(movie.id) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.RateReview, contentDescription = null)
                    Text(
                        text = "  " + stringResource(R.string.action_write_review),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            val comments = movie.comments
            if (!comments.isNullOrBlank()) {
                MovieTextSection(R.string.movie_field_comments, comments) {
                    openSection = MovieSection.COMMENTS
                }
            }
```

- [ ] **Step 7: Добавить компонент и диалог**

В конец `MovieDetailScreen.kt`:

```kotlin
private enum class MovieSection { PLOT, REVIEW, COMMENTS }

/** Секция длинного текста: три строки превью, тап — полный текст в диалоге. */
@Composable
private fun MovieTextSection(@StringRes titleRes: Int, markdown: String, onOpen: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            Text(
                text = markdownPreview(markdown),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
```

Диалог — внутри `Scaffold`-контента после `Column`, рядом с `val plot/comments` (там, где видны `movie` и `review`):

```kotlin
        val section = openSection
        if (section != null) {
            val body = when (section) {
                MovieSection.PLOT -> movie.plot.orEmpty()
                MovieSection.REVIEW -> review?.bodyMd.orEmpty()
                MovieSection.COMMENTS -> movie.comments.orEmpty()
            }
            val titleRes = when (section) {
                MovieSection.PLOT -> R.string.movie_field_plot
                MovieSection.REVIEW -> R.string.movie_field_review
                MovieSection.COMMENTS -> R.string.movie_field_comments
            }
            AlertDialog(
                onDismissRequest = { openSection = null },
                title = { Text(stringResource(titleRes)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        MarkdownText(markdown = body)
                    }
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, movie.title)
                                putExtra(Intent.EXTRA_TEXT, "${movie.title}\n\n$body")
                            }
                            context.startActivity(
                                Intent.createChooser(send, context.getString(R.string.action_share)),
                            )
                        }) { Text(stringResource(R.string.action_share)) }
                        TextButton(onClick = {
                            openSection = null
                            when (section) {
                                // Рецензия правится в редакторе заметки, остальное — в редакторе фильма.
                                MovieSection.REVIEW -> review?.let { onOpenNote(it.id) }
                                else -> onEditMovie(movie.id)
                            }
                        }) { Text(stringResource(R.string.action_edit)) }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { openSection = null }) {
                        Text(stringResource(R.string.action_close))
                    }
                },
            )
        }
```

Импорты: `android.content.Intent`, `androidx.annotation.StringRes`, `androidx.compose.ui.platform.LocalContext`.

- [ ] **Step 8: Собрать debug и прогнать тесты**

Run: `./gradlew :app:testDebugUnitTest --tests "*MarkdownPreviewTest" :app:assembleDebug`
Expected: PASS + BUILD SUCCESSFUL. Ручная проверка (Task 9): карточка фильма компактна; тап по «Сюжету»/«Рецензии»/«Комментариям» открывает диалог с полным текстом; «Поделиться» открывает системный шит; «Редактировать» у рецензии ведёт в заметку, у остальных — в редактор фильма.

- [ ] **Step 9: Поднять версию и закоммитить**

`versionCode = 131`, `versionName = "0.9.8-ux.7"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/MarkdownText.kt \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/common/MarkdownPreviewTest.kt \
        app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/movies/MovieDetailScreen.kt \
        app/src/main/res/values/strings.xml app/src/main/res/values-en/strings.xml \
        app/build.gradle.kts
git commit -m "0.9.8-ux.7 — компактные сюжет, рецензия и комментарии фильма"
```

---

### Task 8: Прогресс импорта

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportTellicoUseCase.kt:70-131`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportTellicoZipUseCase.kt:32-69`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportKwBooktrackZipUseCase.kt:55-146`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/importer/TellicoImportViewModel.kt:36-40`, `:52-134`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/importer/TellicoImportScreen.kt:88-90`
- Test: `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportTellicoUseCaseTest.kt`, `app/src/test/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportKwBooktrackZipUseCaseTest.kt`, `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/importer/TellicoImportViewModelTest.kt`
- Modify: `app/src/main/res/values/strings.xml`, `app/src/main/res/values-en/strings.xml`
- Modify: `app/build.gradle.kts:19-20`

**Interfaces:**
- Produces: `ImportTellicoUseCase.invoke(records, options = ImportTellicoOptions(), onProgress: (done: Int, total: Int) -> Unit = { _, _ -> })`; то же у `ImportTellicoZipUseCase.invoke(file, format, outputDir, onProgress = ...)` и `ImportKwBooktrackZipUseCase.invoke(zipFile, outputDir, onProgress = ...)`.
- Produces: `data class ImportProgress(val done: Int, val total: Int)`; `ImportUiState.progress: ImportProgress? = null`.
- Consumes: `R.string.tellico_import_running` (уже есть), новая `R.string.tellico_import_progress` (`%1$d из %2$d`).

- [ ] **Step 1: Написать падающие тесты**

`ImportTellicoUseCaseTest` (рядом с `countsBooksAndMoviesSeparately`):

```kotlin
@Test
fun progressIsReportedForEveryRecord() = runTest {
    val seen = mutableListOf<Pair<Int, Int>>()
    useCase(
        listOf(recordWithCover("a.webp", "Дюна"), recordWithCover("b.webp", "Солярис")),
        ImportTellicoOptions(assetRoot = staging, coverOutputDir = outputDir),
        onProgress = { done, total -> seen += done to total },
    )
    assertThat(seen).containsExactly(1 to 2, 2 to 2).inOrder()
}
```

`ImportKwBooktrackZipUseCaseTest`:

```kotlin
@Test
fun importReportsProgressForEveryRow() = runBlocking {
    val seen = mutableListOf<Pair<Int, Int>>()
    importer(backupZip(), outputDir) { done, total -> seen += done to total }
    assertThat(seen).containsExactly(1 to 1)
}
```

`TellicoImportViewModelTest`:

```kotlin
@Test
fun progressIsClearedWhenImportFinishes() = runTest(dispatcher) {
    val file = zip("books.tc", "tellico.xml" to TELLICO_XML)
    vm.importFromUri(Uri.fromFile(file))
    val state = vm.state.first { !it.inProgress }
    assertThat(state.result).isNotNull()
    assertThat(state.progress).isNull()
}
```

- [ ] **Step 2: Прогнать — упадут**

Run: `./gradlew :app:testDebugUnitTest --tests "*ImportTellicoUseCaseTest" --tests "*ImportKwBooktrackZipUseCaseTest" --tests "*TellicoImportViewModelTest"`
Expected: FAIL — нет параметра `onProgress` / `progress`.

- [ ] **Step 3: Пробросить колбэк в use case'ах**

`ImportTellicoUseCase.invoke` — третий параметр `onProgress`. В цикле `for (record in records)` обернуть тело итерации в `try { ... } finally { onProgress(++done, records.size) }`; `done` объявить рядом со счётчиками. `continue` внутри `try` допустим — `finally` выполнится.

`ImportTellicoZipUseCase.invoke` — параметр `onProgress` и проброс в `importUseCase(prepared.records, options, onProgress)`.

`ImportKwBooktrackZipUseCase.invoke` — параметр `onProgress`; `val total = prepared.rows.size + prepared.movieRows.size`; `var done = 0`; тот же `try/finally { onProgress(++done, total) }` в обоих циклах (книги и фильмы).

- [ ] **Step 4: Состояние и экран**

`TellicoImportViewModel`:

```kotlin
/** Сколько записей уже обработано — для определённого индикатора. */
data class ImportProgress(val done: Int, val total: Int)

data class ImportUiState(
    val inProgress: Boolean = false,
    val progress: ImportProgress? = null,
    val result: ImportTellicoResult? = null,
    val error: UiText? = null,
)
```

В `importFromUri`: при старте `copy(inProgress = true, progress = null, error = null)`; колбэк

```kotlin
val onProgress: (Int, Int) -> Unit = { done, total ->
    if (total > 0) _state.value = _state.value.copy(progress = ImportProgress(done, total))
}
```

пробросить в `importFile(tempFile, onProgress)`, а оттуда — в оба use case. Финальные состояния (`ImportUiState(...)` в `importState`/catch) прогресс не содержат — он сам сбрасывается в `null`.

`TellicoImportScreen`: заменить блок `if (state.inProgress) { Card { ... CircularProgressIndicator() } }` на

```kotlin
            if (state.inProgress) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val progress = state.progress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress.done.toFloat() / progress.total },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                stringResource(R.string.tellico_import_progress, progress.done, progress.total),
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        } else {
                            // Файл ещё копируется/распаковывается — счётчика нет.
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                stringResource(R.string.tellico_import_running),
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
```

Импорт `LinearProgressIndicator` вместо `CircularProgressIndicator`.

Строки: `tellico_import_progress` = `"%1$d из %2$d"` / `"%1$d of %2$d"`.

- [ ] **Step 5: Прогнать тесты — должны пройти**

Run: `./gradlew :app:testDebugUnitTest --tests "*ImportTellicoUseCaseTest" --tests "*ImportKwBooktrackZipUseCaseTest" --tests "*TellicoImportViewModelTest"`
Expected: PASS.

- [ ] **Step 6: Поднять версию и закоммитить**

`versionCode = 132`, `versionName = "0.9.8-ux.8"`.

```bash
git add app/src/main/kotlin/ru/antonkw/kwbooktrack/data/importer/ \
        app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/importer/ \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportTellicoUseCaseTest.kt \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/data/importer/ImportKwBooktrackZipUseCaseTest.kt \
        app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/importer/TellicoImportViewModelTest.kt \
        app/src/main/res/values/strings.xml app/src/main/res/values-en/strings.xml \
        app/build.gradle.kts
git commit -m "0.9.8-ux.8 — прогресс импорта"
```

---

### Task 9: Финальная проверка

**Files:** нет (только проверки).

- [ ] **Step 1: Полный прогон тестов**

Run: `./gradlew :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, 0 failures.

- [ ] **Step 2: Debug-сборка**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL, APK `app/build/outputs/apk/debug/app-debug.apk`.

- [ ] **Step 3: Ручной чек-лист на устройстве**

1. Библиотека → фильтр «Одолжено»: только одолженные книги; с периодом — только попавшие в период.
2. Переключить «Книги → Фильмы → Книги»: список каждый раз сверху; вернуться с карточки — позиция сохранена.
3. Календарь: целиком на экране в портрете, февраль и август, «Сегодня» видна; повернуть — сетка читаема/скроллится.
4. Календарь → повернуть: экран не меняется на добавление фильма. Форма фильма с введённым текстом → повернуть → текст на месте, «Назад» спрашивает о сохранении.
5. Карточка книги/фильма: тап по названию, автору/режиссёру, жанру — тост «Скопировано», вставка работает; URL открывается в браузере.
6. Заметка фильма: поля «Страница» нет; старая заметка фильма со страницей — страница не видна; после правки не появляется.
7. Карточка фильма: сюжет/рецензия/комментарии — компактные карточки; поп-ап с полным текстом, «Поделиться» и «Редактировать» работают.
8. Импорт: выбрать большой архив — определённый прогресс «N из M», по завершении карточка результата.

- [ ] **Step 4: Отчёт**

Коротко перечислить изменённые файлы, результаты тестов и что осталось проверить вручную. Отдельно напомнить: приоритет названия из каталога — отдельная правка в ветках `feature/*lookup` (`MovieEditViewModel.applyDraft`: `title = draft.title`).