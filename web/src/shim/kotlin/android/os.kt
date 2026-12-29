package android.os

object Build {
    object VERSION { const val SDK_INT = 37; const val RELEASE = "Web"; const val CODENAME = "REL" }
    object VERSION_CODES { const val M = 23; const val N = 24; const val O = 26; const val O_MR1 = 27; const val P = 28; const val Q = 29; const val R = 30; const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35; const val BAKLAVA = 36 }
    val MANUFACTURER = "Web"
    val BRAND = "Web"
    val MODEL: String by lazy { web.browserName() }
    val DEVICE get() = MODEL
    val SUPPORTED_ABIS = arrayOf("wasm32")
}

interface Parcelable

class HandlerThread(n: String) { fun start() {}; fun quitSafely() = true; val looper get() = Looper.getMainLooper() }

class Bundle(val map: MutableMap<String, Any?> = mutableMapOf()) {
    fun putString(k: String, v: String?) { map[k] = v }
    fun putInt(k: String, v: Int) { map[k] = v }
    fun putLong(k: String, v: Long) { map[k] = v }
    fun putDouble(k: String, v: Double) { map[k] = v }
    fun putFloat(k: String, v: Float) { map[k] = v }
    fun putBoolean(k: String, v: Boolean) { map[k] = v }
    fun getString(k: String) = map[k] as? String
    fun getInt(k: String, d: Int = 0) = map[k] as? Int ?: d
    fun getBoolean(k: String, d: Boolean = false) = map[k] as? Boolean ?: d
}

class Looper private constructor() {
    val thread get() = jvmshim.Thread.currentThread()
    companion object { private val main = Looper(); fun getMainLooper() = main; fun myLooper(): Looper? = main }
}

class Handler(l: Looper = Looper.getMainLooper()) {
    private val pending = HashMap<jvmshim.Runnable, MutableList<Int>>()
    fun post(r: jvmshim.Runnable) = postDelayed(r, 0)
    fun post(r: () -> Unit) = postDelayed(jvmshim.Runnable(r), 0)
    fun postDelayed(r: () -> Unit, ms: Long) = postDelayed(jvmshim.Runnable(r), ms)
    fun postDelayed(r: jvmshim.Runnable, ms: Long): Boolean {
        var id = 0
        id = kotlinx.browser.window.setTimeout({ pending[r]?.remove(id); r.run(); null }, ms.toInt())
        pending.getOrPut(r) { mutableListOf() } += id
        return true
    }
    fun removeCallbacks(r: jvmshim.Runnable) { pending.remove(r)?.forEach { kotlinx.browser.window.clearTimeout(it) } }
    fun removeCallbacksAndMessages(t: Any?) { pending.keys.toList().forEach(::removeCallbacks) }
}

object SystemClock { fun elapsedRealtime(): Long = jvmshim.System.nanoTime() / 1_000_000; fun uptimeMillis() = elapsedRealtime() }

object Process { fun myPid() = 1; fun myUid() = 10000; fun killProcess(pid: Int) {}; fun setThreadPriority(p: Int) {}; const val THREAD_PRIORITY_BACKGROUND = 10 }

object Environment {
    const val DIRECTORY_DOWNLOADS = "Download"; const val DIRECTORY_PICTURES = "Pictures"
    fun getExternalStoragePublicDirectory(t: String) = java.io.File("/storage/$t").also { it.mkdirs() }
    fun getExternalStorageDirectory() = java.io.File("/storage")
}

class LocaleList(private vararg val l: java.util.Locale) {
    operator fun get(i: Int) = l[i]
    companion object { fun getDefault() = LocaleList(java.util.Locale.getDefault(), java.util.Locale.system) }
}

class ParcelFileDescriptor(val file: java.io.File) : java.io.Closeable { val statSize: Long get() = file.length(); val fileDescriptor get() = java.io.FileDescriptor(file); override fun close() {} }

class BatteryManager { companion object { const val EXTRA_LEVEL = "level"; const val EXTRA_SCALE = "scale"; const val EXTRA_STATUS = "status"; const val EXTRA_PLUGGED = "plugged"; const val BATTERY_STATUS_CHARGING = 2; const val BATTERY_STATUS_FULL = 5; const val BATTERY_PROPERTY_CAPACITY = 4 }
    fun getIntProperty(p: Int) = 100 }
