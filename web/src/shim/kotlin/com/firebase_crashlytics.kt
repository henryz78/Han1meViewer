package com.google.firebase.crashlytics

import com.google.firebase.Firebase

class KeyValueBuilder { fun key(k: String, v: String) {}; fun key(k: String, v: Boolean) {}; fun key(k: String, v: Int) {}; fun key(k: String, v: Long) {} }
class FirebaseCrashlytics internal constructor() {
    fun log(m: String) {}
    fun recordException(t: Throwable) {}
    fun didCrashOnPreviousExecution() = false
}
private val instance = FirebaseCrashlytics()
val Firebase.crashlytics get() = instance
inline fun FirebaseCrashlytics.setCustomKeys(b: KeyValueBuilder.() -> Unit) { KeyValueBuilder().b() }
