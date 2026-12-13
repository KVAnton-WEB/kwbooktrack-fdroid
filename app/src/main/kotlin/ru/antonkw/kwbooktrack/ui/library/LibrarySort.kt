package ru.antonkw.kwbooktrack.ui.library

import androidx.annotation.StringRes
import ru.antonkw.kwbooktrack.R
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.media.LibrarySort
import ru.antonkw.kwbooktrack.data.media.mediaDates
import java.text.Collator

/**
 * Порядок списка: вид сортировки и направление.
 */
data class LibraryOrder(
    val sort: LibrarySort,
    /** По убыванию: свежие, крупные и высоко оценённые сверху. */
    val descending: Boolean,
)

/** Подпись вида сортировки — свои у книг и у фильмов с сериалами. */
@StringRes
fun LibrarySort.labelRes(type: MediaType): Int = when (this) {
    LibrarySort.RECENT -> R.string.sort_recent
    LibrarySort.TITLE -> R.string.sort_title
    LibrarySort.PERSON -> when (type) {
        MediaType.BOOKS -> R.string.sort_author
        else -> R.string.sort_director
    }
    LibrarySort.DATE -> when (type) {
        MediaType.BOOKS -> R.string.sort_read_date
        else -> R.string.sort_watch_date
    }
    LibrarySort.SIZE -> when (type) {
        MediaType.BOOKS -> R.string.sort_pages
        else -> R.string.sort_duration
    }
    LibrarySort.RATING -> R.string.sort_rating
    LibrarySort.ADDED -> R.string.sort_added
    LibrarySort.YEAR -> R.string.sort_year
}

// Алфавит по правилам языка, а не по кодам символов: иначе «Ё» уезжает в
// конец, а кириллица встаёт не по алфавиту.
private val collator: Collator = Collator.getInstance()

/**
 * Сравнение с пустыми значениями в конце.
 *
 * Незаполненное поле (нет даты, нет числа страниц) не должно вставать в
 * начало списка, куда его отправило бы обратное направление.
 */
private fun <T : Comparable<T>> compareValues(descending: Boolean): Comparator<T?> =
    Comparator { a, b ->
        when {
            a == null && b == null -> 0
            a == null -> 1
            b == null -> -1
            else -> if (descending) b.compareTo(a) else a.compareTo(b)
        }
    }

/** То же, но для строк — в порядке алфавита. */
private fun compareStrings(descending: Boolean): Comparator<String?> =
    Comparator { a, b ->
        when {
            a == null && b == null -> 0
            a == null -> 1
            b == null -> -1
            else -> if (descending) collator.compare(b, a) else collator.compare(a, b)
        }
    }

/**
 * Порядок книг.
 *
 * @param extraDates дополнительные даты прочтения — по id книги.
 */
fun bookComparator(
    order: LibraryOrder,
    extraDates: Map<Long, List<Long>>,
): Comparator<LibraryItem.Book> {
    val descending = order.descending
    return when (order.sort) {
        LibrarySort.RECENT -> compareBy(compareValues<Long>(descending)) { it.book.updatedAt }
        LibrarySort.TITLE -> compareBy(compareStrings(descending)) { it.book.title }
        LibrarySort.PERSON -> compareBy(compareStrings(descending)) { it.book.author }
        LibrarySort.DATE -> compareBy(compareValues<Long>(descending)) { item ->
            // Последняя дата прочтения: перечитанная книга — по последнему
            // прочтению.
            mediaDates(item.book.finishedAt, extraDates[item.book.id].orEmpty()).lastOrNull()
        }
        LibrarySort.SIZE -> compareBy(compareValues<Int>(descending)) { it.book.pageCount }
        LibrarySort.RATING -> compareBy(compareValues<Int>(descending)) { it.book.rating }
        LibrarySort.ADDED -> compareBy(compareValues<Long>(descending)) { it.book.createdAt }
        LibrarySort.YEAR -> compareBy(compareValues<Int>(descending)) { it.book.year }
    }
}

/**
 * Порядок фильмов.
 *
 * @param extraDates дополнительные даты просмотра — по id фильма.
 */
fun movieComparator(
    order: LibraryOrder,
    extraDates: Map<Long, List<Long>>,
): Comparator<LibraryItem.Movie> {
    val descending = order.descending
    return when (order.sort) {
        LibrarySort.RECENT -> compareBy(compareValues<Long>(descending)) { it.movie.updatedAt }
        LibrarySort.TITLE -> compareBy(compareStrings(descending)) { it.movie.title }
        LibrarySort.PERSON -> compareBy(compareStrings(descending)) { it.movie.director }
        LibrarySort.DATE -> compareBy(compareValues<Long>(descending)) { item ->
            mediaDates(item.movie.watchedAt, extraDates[item.movie.id].orEmpty()).lastOrNull()
        }
        LibrarySort.SIZE -> compareBy(compareValues<Int>(descending)) { it.movie.durationMin }
        LibrarySort.RATING -> compareBy(compareValues<Int>(descending)) { it.movie.rating }
        LibrarySort.ADDED -> compareBy(compareValues<Long>(descending)) { it.movie.createdAt }
        LibrarySort.YEAR -> compareBy(compareValues<Int>(descending)) { it.movie.year }
    }
}

/**
 * Порядок сериалов.
 *
 * @param datesBySeries даты просмотра — по id сериала: и даты отмеченных
 *   эпизодов, и даты просмотра самого сериала.
 */
fun seriesComparator(
    order: LibraryOrder,
    datesBySeries: Map<Long, List<Long>>,
): Comparator<LibraryItem.Series> {
    val descending = order.descending
    return when (order.sort) {
        LibrarySort.RECENT -> compareBy(compareValues<Long>(descending)) { it.movie.updatedAt }
        LibrarySort.TITLE -> compareBy(compareStrings(descending)) { it.movie.title }
        LibrarySort.PERSON -> compareBy(compareStrings(descending)) { it.movie.director }
        LibrarySort.DATE -> compareBy(compareValues<Long>(descending)) { item ->
            // Свежайшая дата просмотра. У сериала без просмотров её нет — и
            // он остаётся среди остальных по дате изменения записи, а не
            // уезжает в конец списка.
            datesBySeries[item.movie.id]?.lastOrNull() ?: item.movie.updatedAt
        }
        LibrarySort.SIZE -> compareBy(compareValues<Int>(descending)) { it.movie.durationMin }
        LibrarySort.RATING -> compareBy(compareValues<Int>(descending)) { it.movie.rating }
        LibrarySort.ADDED -> compareBy(compareValues<Long>(descending)) { it.movie.createdAt }
        LibrarySort.YEAR -> compareBy(compareValues<Int>(descending)) { it.movie.year }
    }
}
