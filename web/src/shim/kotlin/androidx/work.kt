package androidx.work

import android.app.Notification
import android.content.Context
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Retention(AnnotationRetention.SOURCE) annotation class ExperimentalWorkRequestBuilderApi
enum class NetworkType { NOT_REQUIRED, CONNECTED, UNMETERED }
enum class ExistingWorkPolicy { REPLACE, KEEP, APPEND }
enum class BackoffPolicy { LINEAR, EXPONENTIAL }

class Data internal constructor(internal val m: Map<String, Any?>) {
    fun getString(k: String) = m[k] as? String
    fun getInt(k: String, d: Int) = m[k] as? Int ?: d
    fun getLong(k: String, d: Long) = m[k] as? Long ?: d
    fun getFloat(k: String, d: Float) = m[k] as? Float ?: d
    fun getBoolean(k: String, d: Boolean) = m[k] as? Boolean ?: d
    companion object { val EMPTY = Data(emptyMap()) }
}
fun workDataOf(vararg p: Pair<String, Any?>) = Data(p.toMap())

class Constraints(internal val network: Boolean) {
    class Builder { private var n = false
        fun setRequiredNetworkType(t: NetworkType) = apply { n = t != NetworkType.NOT_REQUIRED }
        fun setRequiresStorageNotLow(b: Boolean) = this
        fun build() = Constraints(n) }
}
class OneTimeWorkRequest internal constructor(internal val b: Builder) {
    val id = UUID.randomUUID()
    class Builder(internal val cls: KClass<out ListenableWorker>) {
        internal val tags = mutableSetOf<String>(); internal var c = Constraints(false); internal var backoff = 30_000L; internal var linear = false; internal var input = Data.EMPTY
        fun addTag(t: String) = apply { tags += t }
        fun setConstraints(x: Constraints) = apply { c = x }
        fun setBackoffCriteria(p: BackoffPolicy, n: Long, u: TimeUnit) = apply { linear = p == BackoffPolicy.LINEAR; backoff = u.toMillis(n) }
        fun setBackoffForSystemInterruptions() = this
        fun setInputData(d: Data) = apply { input = d }
        fun build() = OneTimeWorkRequest(this)
    }
}
inline fun <reified W : ListenableWorker> OneTimeWorkRequestBuilder() = OneTimeWorkRequest.Builder(W::class)

class WorkInfo internal constructor(val id: UUID, val state: State, val outputData: Data, val progress: Data, val stopReason: Int, val runAttemptCount: Int, val tags: Set<String>) {
    enum class State { ENQUEUED, RUNNING, SUCCEEDED, FAILED, BLOCKED, CANCELLED; val isFinished get() = this == SUCCEEDED || this == FAILED || this == CANCELLED }
    companion object { const val STOP_REASON_NOT_STOPPED = -256; const val STOP_REASON_CANCELLED_BY_APP = 1; const val STOP_REASON_CONSTRAINT_CONNECTIVITY = 7; const val STOP_REASON_FOREGROUND_SERVICE_TIMEOUT = -128 }
}
class ForegroundInfo(val notificationId: Int, val notification: Notification, val type: Int = 0)
class WorkerParameters internal constructor(internal val input: Data, internal val attempt: Int, internal val work: Work?)

abstract class ListenableWorker(internal val ctx: Context, internal val params: WorkerParameters) {
    val inputData get() = params.input
    val runAttemptCount get() = params.attempt
    var isStopped = false; internal set
    sealed class Result { abstract val outputData: Data
        class Success(override val outputData: Data) : Result(); class Failure(override val outputData: Data) : Result(); class Retry : Result() { override val outputData = Data.EMPTY }
        companion object { fun success(d: Data = Data.EMPTY): Result = Success(d); fun failure(d: Data = Data.EMPTY): Result = Failure(d); fun retry(): Result = Retry() } }
}
abstract class CoroutineWorker(c: Context, p: WorkerParameters) : ListenableWorker(c, p) {
    abstract suspend fun doWork(): Result
    suspend fun setProgress(d: Data) { params.work?.let { it.progress = d; WorkManager.changed() } }
    suspend fun setForeground(i: ForegroundInfo) { web.Notifications.show(i.notificationId, i.notification); params.work?.foreground = i.notificationId }
}

class Work internal constructor(internal val name: String, internal val req: OneTimeWorkRequest) {
    internal var state = WorkInfo.State.ENQUEUED; internal var out = Data.EMPTY; internal var progress = Data.EMPTY; internal var stop = WorkInfo.STOP_REASON_NOT_STOPPED; internal var attempt = 0; internal var job: Job? = null
    internal var foreground: Int? = null
    internal fun info() = WorkInfo(req.id, state, out, progress, stop, attempt, req.b.tags)
}
class Operation internal constructor(internal val result: ListenableFuture<Unit>)
suspend fun Operation.await() { yield() }
class WorkContinuation internal constructor(private val go: () -> Unit) { fun enqueue(): Operation { go(); return WorkManager.done() } }

/**
 * 页面内的 WorkManager：任务随标签页存活（关掉页面即「进程被杀」，由下载管理器按数据库记录恢复）。
 * 保留唯一任务、网络约束、退避重试、取消、进度等语义。
 */
class WorkManager private constructor() {
    fun beginUniqueWork(name: String, p: ExistingWorkPolicy, r: OneTimeWorkRequest) = WorkContinuation {
        val active = works.filter { it.name == name && !it.state.isFinished }
        if (p == ExistingWorkPolicy.KEEP && active.isNotEmpty()) return@WorkContinuation
        active.forEach(::cancel)
        works.removeAll { it.name == name }
        val w = Work(name, r); works += w; changed(); start(w)
    }
    fun enqueueUniqueWork(name: String, p: ExistingWorkPolicy, r: OneTimeWorkRequest) = beginUniqueWork(name, p, r).enqueue()
    fun cancelUniqueWork(name: String): Operation { works.filter { it.name == name && !it.state.isFinished }.forEach(::cancel); return done() }
    fun pruneWork(): Operation { works.removeAll { it.state.isFinished }; changed(); return done() }
    fun getWorkInfosForUniqueWork(name: String): ListenableFuture<List<WorkInfo>> = SettableFuture<List<WorkInfo>>().also { f -> f.set(works.filter { it.name == name }.map { it.info() }) }
    fun getWorkInfosByTagFlow(tag: String): Flow<List<WorkInfo>> = version.map { works.filter { tag in it.req.b.tags }.map { it.info() } }

    private fun cancel(w: Work) {
        w.state = WorkInfo.State.CANCELLED; w.stop = WorkInfo.STOP_REASON_CANCELLED_BY_APP
        w.job?.cancel(CancellationException("Work cancelled")); changed()
    }
    private fun start(w: Work) {
        w.job = scope.launch {
            while (!w.state.isFinished) {
                if (w.req.b.c.network) web.Online.first { it }
                w.state = WorkInfo.State.RUNNING; w.stop = WorkInfo.STOP_REASON_NOT_STOPPED; w.progress = Data.EMPTY; changed()
                val worker = factories.getValue(w.req.b.cls)(web.appContext(), WorkerParameters(w.req.b.input, w.attempt, w)) as CoroutineWorker
                val run = async(SupervisorJob(coroutineContext[Job])) { worker.doWork() }
                val watch = if (w.req.b.c.network) launch { web.Online.first { !it }; w.stop = WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY; worker.isStopped = true; run.cancel(CancellationException("Constraint lost")) } else null
                val r = try { run.await() } catch (e: CancellationException) {
                    worker.isStopped = true
                    if (!isActive) { run.cancel(); withContext(NonCancellable) { run.join() }; clean(w); throw e }
                    null
                } catch (e: Throwable) { android.util.Log.e("WM", "Work failed", e); ListenableWorker.Result.failure() }
                watch?.cancel(); clean(w)
                if (w.state.isFinished) break
                when {
                    r == null || w.stop != WorkInfo.STOP_REASON_NOT_STOPPED || r is ListenableWorker.Result.Retry -> {
                        w.attempt++; w.state = WorkInfo.State.ENQUEUED; changed()
                        delay(if (w.req.b.linear) w.req.b.backoff * w.attempt else w.req.b.backoff shl (w.attempt - 1).coerceAtMost(8))
                    }
                    else -> { w.out = r.outputData; w.state = if (r is ListenableWorker.Result.Success) WorkInfo.State.SUCCEEDED else WorkInfo.State.FAILED; changed() }
                }
            }
        }
    }
    /** 前台服务通知随任务结束移除；同 id 的完成 / 失败通知（非常驻）保留。 */
    private fun clean(w: Work) { w.foreground?.let { web.Notifications.cancelOngoing(it) }; w.foreground = null }

    companion object {
        private val instance = WorkManager()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val works = mutableListOf<Work>()
        private val version = MutableStateFlow(0)
        private val factories = HashMap<KClass<*>, (Context, WorkerParameters) -> ListenableWorker>()
        internal fun changed() { version.value++ }
        internal fun done() = Operation(SettableFuture<Unit>().also { it.set(Unit) })
        fun <T : ListenableWorker> register(c: KClass<T>, f: (Context, WorkerParameters) -> T) { factories[c] = f }
        fun getInstance(c: Context) = instance
    }
}
