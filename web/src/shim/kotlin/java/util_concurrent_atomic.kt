package java.util.concurrent.atomic

class AtomicInteger(private var v: Int = 0) {
    fun get() = v
    fun set(n: Int) { v = n }
    fun incrementAndGet() = ++v
    fun decrementAndGet() = --v
    fun getAndIncrement() = v++
    fun addAndGet(n: Int): Int { v += n; return v }
    fun compareAndSet(e: Int, n: Int) = (v == e).also { if (it) v = n }
}
class AtomicLong(private var v: Long = 0) {
    fun get() = v
    fun set(n: Long) { v = n }
    fun incrementAndGet() = ++v
    fun getAndIncrement() = v++
    fun addAndGet(n: Long): Long { v += n; return v }
    fun compareAndSet(e: Long, n: Long) = (v == e).also { if (it) v = n }
}
class AtomicBoolean(private var v: Boolean = false) {
    fun get() = v
    fun set(n: Boolean) { v = n }
    fun getAndSet(n: Boolean) = v.also { v = n }
    fun compareAndSet(e: Boolean, n: Boolean) = (v == e).also { if (it) v = n }
}
class AtomicReference<T>(private var v: T) {
    fun get() = v
    fun set(n: T) { v = n }
    fun getAndSet(n: T) = v.also { v = n }
    fun compareAndSet(e: T, n: T) = (v === e).also { if (it) v = n }
}
