package java.util.concurrent

typealias CancellationException = kotlin.coroutines.cancellation.CancellationException
typealias ConcurrentHashMap<K, V> = HashMap<K, V>
typealias CopyOnWriteArrayList<T> = ArrayList<T>

open class ExecutionException(message: String?, cause: Throwable? = null) : Exception(message, cause)

enum class TimeUnit(private val ms: Double) {
    NANOSECONDS(1e-6), MICROSECONDS(1e-3), MILLISECONDS(1.0), SECONDS(1e3), MINUTES(6e4), HOURS(3.6e6), DAYS(8.64e7);
    fun toMillis(v: Long) = (v * ms).toLong()
    fun toSeconds(v: Long) = toMillis(v) / 1000
    fun toMinutes(v: Long) = toMillis(v) / 60_000
}

fun interface Executor { fun execute(r: jvmshim.Runnable) }

/** 浏览器不能阻塞，await 改为挂起。 */
class CountDownLatch(count: Int) {
    private var n = count
    private val d = kotlinx.coroutines.CompletableDeferred<Unit>()
    fun countDown() { if (--n <= 0) d.complete(Unit) }
    suspend fun await() = d.await()
}
