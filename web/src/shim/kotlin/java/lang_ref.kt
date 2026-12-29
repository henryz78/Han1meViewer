package java.lang.ref

class WeakReference<T>(private val v: T?) { fun get(): T? = v }
