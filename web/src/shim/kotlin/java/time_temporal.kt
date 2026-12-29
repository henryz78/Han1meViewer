package java.time.temporal

import java.time.*

enum class ChronoUnit {
    DAYS, WEEKS, MONTHS, YEARS;
    fun between(a: LocalDate, b: LocalDate): Long = when (this) {
        DAYS -> b.toEpochDay() - a.toEpochDay()
        WEEKS -> (b.toEpochDay() - a.toEpochDay()) / 7
        MONTHS -> months(a, b)
        YEARS -> months(a, b) / 12
    }
    fun between(a: YearMonth, b: YearMonth): Long = between(a.atDay(1), b.atDay(1))
    private fun months(a: LocalDate, b: LocalDate): Long {
        val m = (b.year - a.year) * 12L + (b.monthValue - a.monthValue)
        return if (m > 0 && b.dayOfMonth < a.dayOfMonth) m - 1 else if (m < 0 && b.dayOfMonth > a.dayOfMonth) m + 1 else m
    }
}
