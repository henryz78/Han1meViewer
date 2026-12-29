package android.content

import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import jvmshim.Class
import web.Hweb
import web.toBlob
import web.Vfs

abstract class Context {
    abstract fun getResources(): Resources
    abstract fun getAssets(): AssetManager
    abstract fun getApplicationContext(): Context
    abstract fun startActivity(i: Intent)
    val resources get() = getResources()
    val assets get() = getAssets()
    val applicationContext get() = getApplicationContext()
    val packageName: String get() = "com.yenaly.han1meviewer"
    val packageManager get() = PackageManager
    val contentResolver get() = ContentResolver
    val filesDir get() = File("/data/files")
    val cacheDir get() = File("/data/cache")
    val dataDir get() = File("/data")
    val externalCacheDir: File? get() = cacheDir
    fun getExternalFilesDir(type: String?): File? = File(if (type == null) "/storage" else "/storage/$type").also { it.mkdirs() }
    fun getString(id: Int): String = resources.getString(id)
    fun getString(id: Int, vararg args: Any?): String = resources.getString(id, *args)
    fun getText(id: Int): CharSequence = resources.getText(id)
    fun getSystemService(name: String): Any? = web.Services.get(name)
    @Suppress("UNCHECKED_CAST") fun <T : Any> getSystemService(c: Class<T>): T? = web.Services.get(c.kotlin) as T?
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = SharedPreferences.of(name)
    fun deleteSharedPreferences(name: String) = SharedPreferences.delete(name)
    fun createConfigurationContext(c: Configuration): Context = web.ConfigContext(this, c)
    fun registerReceiver(r: BroadcastReceiver?, f: IntentFilter, flags: Int = 0): Intent? = web.Broadcasts.register(this, r, f)
    fun unregisterReceiver(r: BroadcastReceiver) = web.Broadcasts.unregister(r)
    fun sendBroadcast(i: Intent) = web.Broadcasts.send(i)
    companion object {
        const val MODE_PRIVATE = 0; const val AUDIO_SERVICE = "audio"; const val KEYGUARD_SERVICE = "keyguard"; const val APP_OPS_SERVICE = "appops"
        const val ACTIVITY_SERVICE = "activity"; const val CLIPBOARD_SERVICE = "clipboard"; const val CONNECTIVITY_SERVICE = "connectivity"
        const val NOTIFICATION_SERVICE = "notification"; const val POWER_SERVICE = "power"; const val BATTERY_SERVICE = "batterymanager"
    }
}

open class ContextWrapper(private var base: Context?) : Context() {
    val baseContext: Context get() = base ?: throw NullPointerException("attachBaseContext 尚未调用")
    protected open fun attachBaseContext(newBase: Context) { base = newBase }
    override fun getResources(): Resources = baseContext.resources
    override fun getAssets(): AssetManager = resources.assets
    override fun getApplicationContext(): Context = baseContext.applicationContext
    override fun startActivity(i: Intent) = baseContext.startActivity(i)
}

class ComponentName(val packageName: String, val className: String) {
    constructor(c: Context, cls: Class<*>) : this(c.packageName, cls.name)
    constructor(c: Context, cls: String) : this(c.packageName, cls)
}
class ActivityNotFoundException(m: String? = null) : RuntimeException(m)

class Intent(var action: String?, var data: Uri? = null) {
    constructor() : this(null, null)
    constructor(c: Context, cls: Class<*>) : this() { target = cls }
    constructor(action: String?, data: Uri?, c: Context, cls: Class<*>) : this(action, data) { target = cls }
    constructor(o: Intent) : this(o.action, o.data) { flags = o.flags; type = o.type; target = o.target; categories += o.categories; extras?.map?.putAll(o.extrasMap) }
    var target: Class<*>? = null
    var component: ComponentName? = null
    var flags = 0
    var type: String? = null
    var selector: Intent? = null
    val categories = mutableSetOf<String>()
    private val extrasMap = mutableMapOf<String, Any?>()
    val extras: Bundle? get() = Bundle(extrasMap)
    val dataString get() = data?.toString()
    fun addFlags(f: Int) = apply { flags = flags or f }
    fun setFlags(f: Int) = apply { flags = f }
    fun addCategory(c: String) = apply { categories += c }
    fun setAction(a: String?) = apply { action = a }
    fun setData(d: Uri?) = apply { data = d }
    fun setType(t: String?) = apply { type = t }
    fun setPackage(p: String?) = apply { }
    fun setComponent(c: ComponentName?) = apply { component = c }
    fun setClassName(p: String, c: String) = apply { component = ComponentName(p, c) }
    fun setDataAndType(d: Uri?, t: String?) = apply { data = d; type = t }
    fun putExtra(k: String, v: Any?) = apply { extrasMap[k] = v }
    fun putExtras(b: Bundle) = apply { extrasMap += b.map }
    fun hasExtra(k: String) = k in extrasMap
    fun removeExtra(k: String) { extrasMap.remove(k) }
    fun getStringExtra(k: String) = extrasMap[k] as? String
    fun getIntExtra(k: String, d: Int) = extrasMap[k] as? Int ?: d
    fun getLongExtra(k: String, d: Long) = extrasMap[k] as? Long ?: d
    fun getBooleanExtra(k: String, d: Boolean) = extrasMap[k] as? Boolean ?: d
    fun getSerializableExtra(k: String) = extrasMap[k]
    @Suppress("UNCHECKED_CAST") fun <T> getParcelableExtra(k: String) = extrasMap[k] as? T
    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"; const val ACTION_MAIN = "android.intent.action.MAIN"; const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_CHOOSER = "android.intent.action.CHOOSER"; const val ACTION_INSERT = "android.intent.action.INSERT"
        const val ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE"; const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"
        const val ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"; const val ACTION_BATTERY_CHANGED = "android.intent.action.BATTERY_CHANGED"
        const val CATEGORY_DEFAULT = "android.intent.category.DEFAULT"; const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"
        const val CATEGORY_APP_BROWSER = "android.intent.category.APP_BROWSER"; const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"; const val CATEGORY_OPENABLE = "android.intent.category.OPENABLE"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000; const val FLAG_ACTIVITY_CLEAR_TOP = 0x4000000; const val FLAG_ACTIVITY_CLEAR_TASK = 0x8000
        const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000; const val FLAG_ACTIVITY_NO_HISTORY = 0x40000000; const val FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS = 0x800000
        const val FLAG_GRANT_READ_URI_PERMISSION = 1; const val FLAG_GRANT_WRITE_URI_PERMISSION = 2; const val FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 64
        const val EXTRA_STREAM = "android.intent.extra.STREAM"; const val EXTRA_TEXT = "android.intent.extra.TEXT"; const val EXTRA_TITLE = "android.intent.extra.TITLE"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"; const val EXTRA_INTENT = "android.intent.extra.INTENT"
        fun createChooser(i: Intent, title: CharSequence?) = Intent(ACTION_CHOOSER).putExtra(EXTRA_INTENT, i).putExtra(EXTRA_TITLE, title?.toString())
    }
}

class IntentFilter(vararg a: String) { val actions = a.toMutableSet(); fun addAction(a: String) { actions += a } }
abstract class BroadcastReceiver { abstract fun onReceive(context: Context?, intent: Intent?) }

class ClipData private constructor(private val text: String) {
    class Item(val text: CharSequence) { fun coerceToText(c: Context) = text }
    val itemCount = 1
    fun getItemAt(i: Int) = Item(text)
    companion object { fun newPlainText(label: CharSequence?, t: CharSequence?) = ClipData(t.toString()) }
}
class ClipboardManager internal constructor() {
    /** 浏览器只能异步读剪贴板：由 web.Clipboard 在窗口获得焦点时预读，这里返回最近一次的结果。 */
    val primaryClip: ClipData? get() = web.Clipboard.text?.let { ClipData.newPlainText(null, it) }
    fun hasPrimaryClip() = primaryClip != null
    fun setPrimaryClip(c: ClipData) = web.Clipboard.write(c.getItemAt(0).text.toString())
}

class ContentValues { val map = mutableMapOf<String, Any?>(); fun put(k: String, v: Any?) { map[k] = v } }

/** 只支持查询单个文档的元数据列。 */
class Cursor internal constructor(private val cols: Array<String>, private val f: File) : AutoCloseable {
    fun moveToFirst() = true
    fun getColumnIndex(n: String) = cols.indexOf(n)
    fun isNull(i: Int) = cols[i] != "_size"
    fun getLong(i: Int) = f.length()
    fun getString(i: Int) = f.name
    override fun close() {}
}

/**
 * content:// 与 file:// 都落在虚拟文件系统上：
 * - content://vfs/<路径>：FileProvider、SAF 目录里的文档、用户选中的文件；
 * - content://save/<文件名>：另存为 / 存相册，写完关闭时触发浏览器下载。
 */
object ContentResolver {
    const val SCHEME_CONTENT = "content"; const val SCHEME_FILE = "file"
    const val SAVE = "content://save/"
    fun pathOf(uri: Uri): String? = when (uri.scheme) {
        "file" -> uri.path
        "content" -> if (uri.host == "vfs") uri.path else null
        else -> null
    }
    fun openInputStream(uri: Uri): InputStream? = pathOf(uri)?.let { File(it).inputStream() }
    fun openOutputStream(uri: Uri, mode: String = "w"): OutputStream? {
        if (uri.toString().startsWith(SAVE)) return object : java.io.ByteArrayOutputStream() {
            private var closed = false
            override fun close() {
                if (closed) return
                closed = true
                val name = uri.lastPathSegment ?: "file"
                Hweb.files.save(toByteArray().toBlob(web.mimeOf(name)), name)
            }
        }
        return pathOf(uri)?.let { File(it).outputStream() }
    }
    fun openFileDescriptor(uri: Uri, mode: String): android.os.ParcelFileDescriptor? =
        pathOf(uri)?.let { File(it) }?.let { f -> if (f.exists() || 'w' in mode) android.os.ParcelFileDescriptor(f) else null }
    fun getType(uri: Uri): String? = uri.lastPathSegment?.let { web.mimeOf(it) }
    fun insert(c: Uri, v: ContentValues): Uri? = Uri.parse(SAVE + Uri.encode(v.map["_display_name"].toString()))
    fun update(u: Uri, v: ContentValues, w: String?, a: Array<String>?) = 1
    fun delete(u: Uri, w: String?, a: Array<String>?): Int = if (pathOf(u)?.let { File(it).delete() } == true) 1 else 0
    fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = pathOf(u)?.let(::File)?.takeIf { it.exists() }?.let { Cursor(p ?: arrayOf("_display_name", "_size"), it) }
    fun takePersistableUriPermission(u: Uri, f: Int) {}
}

/** SharedPreferences：JSON 文件。 */
class SharedPreferences private constructor(private val file: File) {
    private val m: MutableMap<String, Any?> = mutableMapOf<String, Any?>().apply {
        if (file.exists()) runCatching {
            (kotlinx.serialization.json.Json.parseToJsonElement(file.readText()) as kotlinx.serialization.json.JsonObject).forEach { (k, v) ->
                val p = v as kotlinx.serialization.json.JsonPrimitive
                put(k, if (p.isString) p.content else p.content.toBooleanStrictOrNull() ?: p.content.toLongOrNull() ?: p.content.toDouble())
            }
        }
    }
    val all: Map<String, Any?> get() = m
    fun contains(k: String) = k in m
    fun getString(k: String, d: String?) = m[k] as? String ?: d
    fun getLong(k: String, d: Long) = (m[k] as? Number)?.toLong() ?: d
    fun getInt(k: String, d: Int) = (m[k] as? Number)?.toInt() ?: d
    fun getFloat(k: String, d: Float) = (m[k] as? Number)?.toFloat() ?: d
    fun getBoolean(k: String, d: Boolean) = m[k] as? Boolean ?: d
    fun edit() = Editor()
    inner class Editor {
        fun putString(k: String, v: String?) = apply { m[k] = v }
        fun putLong(k: String, v: Long) = apply { m[k] = v }
        fun putInt(k: String, v: Int) = apply { m[k] = v }
        fun putFloat(k: String, v: Float) = apply { m[k] = v }
        fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        fun remove(k: String) = apply { m.remove(k) }
        fun clear() = apply { m.clear() }
        fun apply() { commit() }
        fun commit(): Boolean {
            file.parentFile?.mkdirs()
            file.writeText(kotlinx.serialization.json.JsonObject(m.filterValues { it != null }.mapValues { (_, v) ->
                when (v) { is Number -> kotlinx.serialization.json.JsonPrimitive(v); is Boolean -> kotlinx.serialization.json.JsonPrimitive(v); else -> kotlinx.serialization.json.JsonPrimitive(v.toString()) }
            }).toString())
            return true
        }
    }
    companion object {
        private val open = HashMap<String, SharedPreferences>()
        private fun file(n: String) = File("/data/shared_prefs/$n.json")
        internal fun of(n: String) = open.getOrPut(n) { SharedPreferences(file(n)) }
        internal fun delete(n: String): Boolean { open.remove(n); return !file(n).exists() || file(n).delete() }
    }
}
