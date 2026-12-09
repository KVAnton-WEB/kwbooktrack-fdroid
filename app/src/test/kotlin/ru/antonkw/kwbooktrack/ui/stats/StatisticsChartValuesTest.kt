package ru.antonkw.kwbooktrack.ui.stats

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.antonkw.kwbooktrack.data.stats.DailyPages
import ru.antonkw.kwbooktrack.data.stats.MonthlyPages
import ru.antonkw.kwbooktrack.data.stats.YearlyPages
import java.time.LocalDate

/**
 * Значения графика «страниц»: месяц не может показывать отрицательное число
 * прочитанных страниц.
 */
class StatisticsChartValuesTest {

    @Test
    fun negativeMonthIsShownAsZero() {
        // Дельта закрепляется за днём поздней сессии: при переходе границы
        // месяца месяц мог получить отрицательное значение.
        val monthly = listOf(MonthlyPages(2026, 10, -20), MonthlyPages(2026, 9, 100))
        val values = chartPagesByMonth(monthly, 2026)
        assertThat(values[10]).isEqualTo(0)
        assertThat(values[9]).isEqualTo(100)
    }

    @Test
    fun negativeYearIsShownAsZero() {
        assertThat(chartPagesByYear(listOf(YearlyPages(2026, -5)))[2026]).isEqualTo(0)
    }

    @Test
    fun monthsWithoutDataAreZero() {
        val values = chartPagesByMonth(listOf(MonthlyPages(2026, 3, 50)), 2026)
        assertThat(values).hasSize(12)
        assertThat(values[1]).isEqualTo(0)
        assertThat(values[3]).isEqualTo(50)
    }

    @Test
    fun yearsWithoutDataAreSkipped() {
        // 2011 и 2026 в коллекции, между ними ничего: пятнадцати столбиков
        // пустоты быть не должно.
        val years = yearsWithData(listOf(2011, 2026), listOf(2026), emptyList())
        assertThat(years).containsExactly(2011, 2026).inOrder()
    }

    @Test
    fun yearsOfAllChartsAreMerged() {
        // У книг годы прочтения и покупок разные — графики должны говорить
        // про один и тот же набор годов.
        val years = yearsWithData(listOf(2020), listOf(2024), listOf(2022), listOf(2024))
        assertThat(years).containsExactly(2020, 2022, 2024).inOrder()
    }

    @Test
    fun noYearsAtAllGivesEmptyList() {
        assertThat(yearsWithData(emptyList(), emptyList())).isEmpty()
    }

    @Test
    fun otherYearsAreNotMixedIn() {
        val values = chartPagesByMonth(listOf(MonthlyPages(2025, 3, 50)), 2026)
        assertThat(values[3]).isEqualTo(0)
    }

    @Test
    fun averageCountsOnlyDaysWithJournal() {
        // Март: три дня чтения на 90 страниц; дней без журнала в dailyPages
        // нет вовсе, поэтому среднее 90 / 3, а не 90 / 31.
        val daily = listOf(
            DailyPages(LocalDate.of(2026, 3, 1), 30),
            DailyPages(LocalDate.of(2026, 3, 2), 40),
            DailyPages(LocalDate.of(2026, 3, 20), 20),
            DailyPages(LocalDate.of(2026, 4, 1), 50),
        )
        val values = chartAvgPagesByMonth(daily, 2026)
        assertThat(values[3]).isEqualTo(30)
        assertThat(values[4]).isEqualTo(50)
        assertThat(values[5]).isEqualTo(0)
    }

    @Test
    fun averageByYearDoesNotMixYears() {
        val daily = listOf(
            DailyPages(LocalDate.of(2025, 12, 31), 10),
            DailyPages(LocalDate.of(2026, 1, 1), 20),
            DailyPages(LocalDate.of(2026, 1, 2), 40),
        )
        val values = chartAvgPagesByYear(daily)
        assertThat(values[2025]).isEqualTo(10)
        assertThat(values[2026]).isEqualTo(30)
    }

    @Test
    fun negativeAverageIsShownAsZero() {
        val daily = listOf(DailyPages(LocalDate.of(2026, 3, 1), -5))
        assertThat(chartAvgPagesByMonth(daily, 2026)[3]).isEqualTo(0)
        assertThat(chartAvgPagesByYear(daily)[2026]).isEqualTo(0)
    }
}
