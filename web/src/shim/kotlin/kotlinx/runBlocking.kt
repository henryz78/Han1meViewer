package kotlinx.coroutines

import kotlin.coroutines.*

/** 浏览器不能阻塞：只允许「其实不会真正挂起」的调用（启动时已保证设置加载完毕）。 */
fun <T> runBlocking(context: CoroutineContext = EmptyCoroutineContext, block: suspend CoroutineScope.() -> T): T {
    var r: Result<T>? = null
    val scope = CoroutineScope(context + Dispatchers.Unconfined)
    block.startCoroutine(scope, Continuation(scope.coroutineContext) { r = it })
    return (r ?: error("runBlocking 在 web 上不能真正阻塞")).getOrThrow()
}
