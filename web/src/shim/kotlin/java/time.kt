package java.time

import java.time.format.DateTimeFormatter
import kotlinx.datetime.*
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlinx.datetime.LocalDate as KDate
import kotlinx.datetime.LocalDateTime as KDateTime
import kotlin.time.Instant as KInstant

enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY; val value get() = ordinal + 1 }

enum class Month { JANUARY, FEBRUARY, MARCH, APRIL, MAY, JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER, NOVEMBER, DECEMBER; val value get() = ordinal + 1 }

class ZoneId internal constructor(internal val k: TimeZone) {
    val id get() = k.id
    override fun toString() = id
    companion object {
        fun systemDefault() = ZoneId(TimeZone.currentSystemDefault())
        fun of(id: String) = ZoneId(TimeZone.of(id))
    }
}

/** 供格式化器读取的时间字段；缺失的字段为 null。 */
interface TemporalAccessor { val date: LocalDate?; val time: LocalTime?; val yearMonth: YearMonth? get() = date?.let(YearMonth::from) }

class LocalDate internal constructor(internal val k: KDate) : Comparable<LocalDate>, TemporalAccessor {
    override val date get() = this
    override val time: LocalTime? get() = null
    val year get() = k.year
    val monthValue get() = k.month.ordinal + 1
    val month get() = Month.entries[k.month.ordinal]
    val dayOfMonth get() = k.day
    val dayOfYear get() = k.dayOfYear
    val dayOfWeek get() = DayOfWeek.entries[k.dayOfWeek.ordinal]
    fun plusDays(n: Long) = LocalDate(k.plus(n, DateTimeUnit.DAY))
    fun minusDays(n: Long) = plusDays(-n)
    fun plusMonths(n: Long) = LocalDate(k.plus(n, DateTimeUnit.MONTH))
    fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = plusMonths(n * 12)
    fun minusYears(n: Long) = plusYears(-n)
    fun plusWeeks(n: Long) = plusDays(n * 7)
    fun minusWeeks(n: Long) = plusDays(-n * 7)
    fun withDayOfMonth(d: Int) = of(year, monthValue, d)
    fun lengthOfMonth() = YearMonth.of(year, monthValue).lengthOfMonth()
    fun isBefore(o: LocalDate) = this < o
    fun isAfter(o: LocalDate) = this > o
    fun isEqual(o: LocalDate) = this == o
    fun toEpochDay(): Long = k.toEpochDays()
    fun atStartOfDay() = LocalDateTime(this, LocalTime.MIDNIGHT)
    fun atStartOfDay(zone: ZoneId) = ZonedDateTime(k.atStartOfDayIn(zone.k), zone)
    fun atTime(h: Int, m: Int) = LocalDateTime(this, LocalTime.of(h, m))
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDate) = k.compareTo(other.k)
    override fun equals(other: Any?) = other is LocalDate && other.k == k
    override fun hashCode() = k.hashCode()
    override fun toString() = k.toString()
    companion object {
        fun now() = LocalDate(Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date)
        fun of(y: Int, m: Int, d: Int) = LocalDate(KDate(y, m, d))
        fun ofEpochDay(d: Long) = LocalDate(KDate.fromEpochDays(d))
        fun parse(s: CharSequence) = runCatching { LocalDate(KDate.parse(s.toString())) }
            .getOrElse { throw DateTimeException("Text '$s' could not be parsed", it) }
        fun parse(s: CharSequence, f: DateTimeFormatter) = f.parseDate(s.toString())
    }
}

class YearMonth private constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth>, TemporalAccessor {
    override val date: LocalDate? get() = null
    override val time: LocalTime? get() = null
    override val yearMonth get() = this
    val month get() = Month.entries[monthValue - 1]
    fun lengthOfMonth(): Int = atDay(1).let { (it.plusMonths(1).toEpochDay() - it.toEpochDay()).toInt() }
    fun atDay(d: Int) = LocalDate.of(year, monthValue, d)
    fun atEndOfMonth() = atDay(lengthOfMonth())
    fun plusMonths(n: Long) = from(atDay(1).plusMonths(n))
    fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = of(year + n.toInt(), monthValue)
    fun minusYears(n: Long) = plusYears(-n)
    fun isBefore(o: YearMonth) = this < o
    fun isAfter(o: YearMonth) = this > o
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.monthValue })
    override fun equals(other: Any?) = other is YearMonth && other.year == year && other.monthValue == monthValue
    override fun hashCode() = year * 12 + monthValue
    override fun toString() = "${year.toString().padStart(4, '0')}-${monthValue.toString().padStart(2, '0')}"
    companion object {
        fun now() = from(LocalDate.now())
        fun of(y: Int, m: Int) = YearMonth(y, m)
        fun from(d: LocalDate) = YearMonth(d.year, d.monthValue)
        fun parse(s: CharSequence) = s.split('-').let { of(it[0].toInt(), it[1].toInt()) }
        fun parse(s: CharSequence, f: DateTimeFormatter) = parse(s)
    }
}

class LocalTime private constructor(val hour: Int, val minute: Int, val second: Int) : Comparable<LocalTime>, TemporalAccessor {
    override val date: LocalDate? get() = null
    override val time get() = this
    fun toSecondOfDay() = hour * 3600 + minute * 60 + second
    fun isBefore(o: LocalTime) = this < o
    fun isAfter(o: LocalTime) = this > o
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalTime) = toSecondOfDay() - other.toSecondOfDay()
    override fun equals(other: Any?) = other is LocalTime && other.toSecondOfDay() == toSecondOfDay()
    override fun hashCode() = toSecondOfDay()
    override fun toString() = listOfNotNull(hour, minute, second.takeIf { it != 0 }).joinToString(":") { it.toString().padStart(2, '0') }
    companion object {
        val MIDNIGHT = LocalTime(0, 0, 0)
        fun now() = LocalDateTime.now().time
        fun of(h: Int, m: Int, s: Int = 0) = LocalTime(h, m, s)
        fun parse(s: CharSequence) = s.split(':').map { it.substringBefore('.').toInt() }.let { of(it[0], it[1], it.getOrElse(2) { 0 }) }
        fun parse(s: CharSequence, f: DateTimeFormatter) = parse(s)
    }
}

class LocalDateTime(override val date: LocalDate, override val time: LocalTime) : Comparable<LocalDateTime>, TemporalAccessor {
    val year get() = date.year
    val monthValue get() = date.monthValue
    val dayOfMonth get() = date.dayOfMonth
    val dayOfWeek get() = date.dayOfWeek
    val hour get() = time.hour
    val minute get() = time.minute
    val second get() = time.second
    fun toLocalDate() = date
    fun toLocalTime() = time
    fun atZone(zone: ZoneId) = ZonedDateTime(KDateTime(date.k, kotlinx.datetime.LocalTime(hour, minute, second)).toInstant(zone.k), zone)
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDateTime) = compareValuesBy(this, other, { it.date }, { it.time })
    override fun equals(other: Any?) = other is LocalDateTime && other.date == date && other.time == time
    override fun hashCode() = date.hashCode() * 31 + time.hashCode()
    override fun toString() = "${date}T$time"
    companion object {
        fun now() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).toJava()
        fun ofInstant(i: Instant, z: ZoneId) = i.atZone(z).toLocalDateTime()
    }
}

private fun KDateTime.toJava() = LocalDateTime(java.time.LocalDate(date), java.time.LocalTime.of(hour, minute, second))

class ZonedDateTime internal constructor(private val instant: KInstant, val zone: ZoneId) : TemporalAccessor {
    private val local = instant.toLocalDateTime(zone.k).toJava()
    override val date get() = local.date
    override val time get() = local.time
    fun toLocalDate() = local.date
    fun toLocalTime() = local.time
    fun toLocalDateTime() = local
    fun toInstant() = Instant(instant)
    fun format(f: DateTimeFormatter) = f.format(this)
}

class Instant internal constructor(internal val k: KInstant) : Comparable<Instant> {
    val epochSecond get() = k.epochSeconds
    fun toEpochMilli() = k.toEpochMilliseconds()
    fun atZone(z: ZoneId) = ZonedDateTime(k, z)
    override fun compareTo(other: Instant) = k.compareTo(other.k)
    override fun toString() = k.toString()
    companion object {
        fun now() = Instant(Clock.System.now())
        fun ofEpochMilli(ms: Long) = Instant(KInstant.fromEpochMilliseconds(ms))
        fun ofEpochSecond(s: Long) = Instant(KInstant.fromEpochSeconds(s))
        fun parse(s: CharSequence) = Instant(KInstant.parse(s))
    }
}

open class DateTimeException(message: String?, cause: Throwable? = null) : RuntimeException(message, cause)
