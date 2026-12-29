package com.google.common.util.concurrent

import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi

interface ListenableFuture<V> {
    val isDone: Boolean
    fun get(): V
    fun addListener(r: jvmshim.Runnable, e: Executor)
    fun cancel(b: Boolean): Boolean
}
@OptIn(ExperimentalCoroutinesApi::class)
class SettableFuture<V> : ListenableFuture<V> {
    private val d = CompletableDeferred<V>()
    fun set(v: V) = d.complete(v)
    override val isDone get() = d.isCompleted
    override fun get(): V = d.getCompleted()
    override fun addListener(r: jvmshim.Runnable, e: Executor) { d.invokeOnCompletion { e.execute(r) } }
    override fun cancel(b: Boolean) = !isDone.also { d.cancel() }
}
interface FutureCallback<V> { fun onSuccess(result: V); fun onFailure(t: Throwable) }
object Futures {
    fun <V> addCallback(f: ListenableFuture<V>, cb: FutureCallback<V>, e: Executor) = f.addListener({
        val v = try { f.get() } catch (t: Throwable) { return@addListener cb.onFailure(t) }
        cb.onSuccess(v)
    }, e)
}
