# План: быстрые действия на карточке книги

Спека: `docs/superpowers/specs/2026-12-03-book-quick-actions-design.md`
(она — источник истины; план её аргументирует).

Задачи независимы по файлам, кроме `BookDetailViewModel` и его тестов —
их оба трогает только Task 1.

---

### Task 1: ViewModel — оценка, «Одолжено», дата прочтения

**Files:**
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailViewModel.kt`
- Modify: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailViewModelTest.kt`
- Modify: `app/src/test/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailMultiDateTest.kt`
- Modify: `app/build.gradle.kts` (версия)

**Interfaces:**
- Produces: `suspend fun setRating(rating: Int?)` — `null` снимает оценку;
  статус не меняется.
- Produces: `suspend fun setLent(lent: Boolean)` — статус не меняется.
- Produces: `suspend fun addFinishDate(date: Long)` — добавляет дату прочтения,
  статус становится FINISHED, основная дата — самая ранняя.
- Produces: удаляется `markFinished(rating: Int?)` — его работу делают
  `setRating` и `addFinishDate`.

**Step 1: RED — три падающих теста**

В `BookDetailViewModelTest`:

```kotlin
    @Test
    fun setRatingSetsAndClearsRating() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val vm = viewModelForBook(bookId)

        vm.setRating(4)
        assertThat(bookRepository.findById(bookId)!!.rating).isEqualTo(4)

        vm.setRating(null)
        assertThat(bookRepository.findById(bookId)!!.rating).isNull()
        // Статус не меняется: оценить можно и читаемую книгу.
        assertThat(bookRepository.findById(bookId)!!.status).isEqualTo(BookStatus.WISHLIST)
    }

    @Test
    fun setLentTogglesFlagWithoutStatusChange() = runBlocking {
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        val vm = viewModelForBook(bookId)

        vm.setLent(true)
        assertThat(bookRepository.findById(bookId)!!.isLent).isTrue()

        vm.setLent(false)
        assertThat(bookRepository.findById(bookId)!!.isLent).isFalse()
        assertThat(bookRepository.findById(bookId)!!.status).isEqualTo(BookStatus.WISHLIST)
    }

    @Test
    fun addFinishDateMarksBookFinishedAndKeepsEarliestDate() = runBlocking {
        val january = LocalDate.of(2023, 2, 1).toDayMs()
        val bookId = bookRepository.insert(sampleBook("Dune", pageCount = 500))
        mediaDates.replaceFor(bookId, MediaType.BOOKS, listOf(january))
        val vm = viewModelForBook(bookId)

        vm.addFinishDate(LocalDate.of(2023, 3, 5).toDayMs())

        val book = bookRepository.findById(bookId)!!
        assertThat(book.status).isEqualTo(BookStatus.FINISHED)
        // Основная дата — самая ранняя, январская не пропала.
        assertThat(book.finishedAt).isEqualTo(january)
        assertThat(mediaDates.getFor(bookId, MediaType.BOOKS)).contains(LocalDate.of(2023, 3, 5).toDayMs())
    }
```

`Expected:` компиляция падает с `Unresolved reference: setRating` / `setLent` /
`addFinishDate`.

**Step 2: GREEN — реализация**

В `BookDetailViewModel`:

```kotlin
    /** Оценка: null — снять. Статус не трогаем: оценить можно и читаемую книгу. */
    suspend fun setRating(rating: Int?) {
        val book = bookRepository.findById(bookId) ?: return
        bookRepository.update(book.copy(rating = rating?.coerceIn(1, 5)))
    }

    /** «Одолжено» — галочка на карточке. Статус не трогаем. */
    suspend fun setLent(lent: Boolean) {
        val book = bookRepository.findById(bookId) ?: return
        bookRepository.update(book.copy(isLent = lent))
    }

    /**
     * Добавить дату прочтения — как «отметить просмотр» у фильма.
     *
     * Основная дата — самая ранняя (инвариант [mediaDates]): если добавляемая
     * раньше всех, она уходит в `finished_at`, прежняя основная — в
     * дополнительные. Транзакцией: иначе падение между записями оставило бы
     * дату без основной.
     */
    suspend fun addFinishDate(date: Long) {
        database.withTransaction {
            val book = bookRepository.findById(bookId) ?: return@withTransaction
            val extra = mediaDateRepository.getFor(bookId, MediaType.BOOKS)
            // distinct: повторное «отметить прочитанным» тем же днём не должно
            // добавлять вторую одинаковую дату.
            val dates = mediaDates(book.finishedAt, extra + date).distinct().sorted()
            bookRepository.update(
                book.copy(
                    status = ru.antonkw.kwbooktrack.data.db.entity.BookStatus.FINISHED,
                    finishedAt = dates.first(),
                ),
            )
            mediaDateRepository.replaceFor(bookId, MediaType.BOOKS, dates.drop(1))
        }
    }
```

`markFinished` удаляется целиком.

**Step 3: Перевести существующие тесты на новый API**

- `BookDetailViewModelTest.markFinishedSetsFinishedAt` → `addFinishDate(LocalDate.now().toDayMs())`
  + `setRating(5)`; проверки прежние (статус FINISHED, `finishedAt` не null,
  оценка 5).
- `BookDetailMultiDateTest.markingAsReadAddsADateAndKeepsTheEarlierOne` и
  `markingAsReadKeepsEarlierRereadDates` → `vm.addFinishDate(LocalDate.now().toDayMs())`.

**Step 4: Прогон**

`./gradlew :app:testDebugUnitTest --tests "*BookDetail*"`
`Expected:` BUILD SUCCESSFUL, все тесты зелёные.

**Step 5: Коммит**

`git commit -m "0.9.10 — оценка, «Одолжено» и дата прочтения прямо на карточке"`

---

### Task 2: Экран карточки книги

**Files:**
- Create: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/common/RatingStars.kt`
- Modify: `app/src/main/kotlin/ru/antonkw/kwbooktrack/ui/books/BookDetailScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`, `app/src/main/res/values-en/strings.xml`
- Modify: `app/build.gradle.kts` (версия)

**Interfaces:**
- Produces: `@Composable fun RatingStars(rating: Int?, onRate: (Int) -> Unit)` —
  пять тапаемых звёзд; повторный тап по той же звезде снимает оценку.
- Consumes: `viewModel.setRating`, `viewModel.setLent`, `viewModel.addFinishDate`.

**Step 1: Строки** (ru + en)

```xml
    <string name="action_mark_finished">Отметить прочитанным</string>
    <string name="action_add_finish_date">Добавить дату прочтения</string>
    <string name="cd_set_rating">Поставить оценку %1$d из 5</string>
```

английские: `Mark as read`, `Add reading date`, `Set rating %1$d of 5`.

**Step 2: `RatingStars`** — `ui/common/RatingStars.kt`: пять `IconButton` с
`Icons.Filled.Star` / `Icons.Outlined.Star`, `contentDescription` =
`cd_set_rating`.

**Step 3: Шапка карточки** (`BookDetailScreen`)

- убрать `book.rating?.let { "★".repeat(it) }` из строки `meta` — оценка теперь
  звёздами;
- под строкой `meta` — `Row { Checkbox(checked = book.isLent, onCheckedChange = { scope.launch { viewModel.setLent(it) } }); Text(stringResource(R.string.field_is_lent)) }`;
- под строкой обложки и названия — `RatingStars(book.rating) { scope.launch { viewModel.setRating(it) } }`.

**Step 4: Кнопка даты** — в карточке прогресса вместо кнопки «Я прочитал» с
диалогом оценки:

```kotlin
                OutlinedButton(
                    onClick = { showFinishDatePicker = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(
                            if (state.dates.isEmpty()) R.string.action_mark_finished
                            else R.string.action_add_finish_date,
                        ),
                    )
                }
```

и `DatePickerDialog` (как в `MovieDetailScreen`): начальная дата — сегодня,
`confirmButton` → `scope.launch { viewModel.addFinishDate(date) }`.

Диалог «Я прочитал» (`showFinishDialog`, `tempRating`) и кнопка удаляются.

**Step 5: Прогон и сборка**

`./gradlew :app:testDebugUnitTest :app:assembleDebug`
`Expected:` BUILD SUCCESSFUL.

**Step 6: Коммит**

`git commit -m "0.9.11 — быстрые действия в шапке карточки книги"`
