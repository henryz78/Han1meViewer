package java.math

/** 仅服务于「1.2 万 → 12K」这类小数换算。 */
class BigDecimal private constructor(private val unscaled: Long, private val scale: Int) {
    constructor(s: String) : this(s.replace(".", "").toLong(), s.substringAfter('.', "").length)
    fun multiply(o: BigDecimal) = BigDecimal(unscaled * o.unscaled, scale + o.scale)
    fun stripTrailingZeros(): BigDecimal {
        var u = unscaled; var s = scale
        while (s > 0 && u % 10 == 0L) { u /= 10; s-- }
        return BigDecimal(u, s)
    }
    fun toPlainString(): String {
        if (scale == 0) return unscaled.toString()
        val neg = unscaled < 0
        val d = kotlin.math.abs(unscaled).toString().padStart(scale + 1, '0')
        return (if (neg) "-" else "") + d.dropLast(scale) + "." + d.takeLast(scale)
    }
    companion object { val TEN = BigDecimal(10, 0) }
}
