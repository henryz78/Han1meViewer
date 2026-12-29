package android.content.res

import android.util.DisplayMetrics
import java.util.Locale
import web.AndroidRes

class LocaleListView(private val l: List<Locale>) { val isEmpty get() = l.isEmpty(); operator fun get(i: Int) = l[i]; fun size() = l.size }

class Configuration() {
    constructor(o: Configuration) : this() { set(o) }
    internal fun set(o: Configuration) {
        uiMode = o.uiMode; fontScale = o.fontScale; densityDpi = o.densityDpi; screenWidthDp = o.screenWidthDp
        screenHeightDp = o.screenHeightDp; smallestScreenWidthDp = o.smallestScreenWidthDp; orientation = o.orientation; locale = o.locale
    }
    var uiMode = 0
    var fontScale = 1f
    var densityDpi = 160
    var screenWidthDp = 0
    var screenHeightDp = 0
    var smallestScreenWidthDp = 0
    var orientation = ORIENTATION_PORTRAIT
    var locale: Locale = Locale.system
    val locales get() = LocaleListView(listOf(locale))
    fun setLocale(l: Locale) { locale = l }
    private fun key() = listOf(uiMode, fontScale, densityDpi, screenWidthDp, screenHeightDp, locale)
    override fun equals(other: Any?) = other is Configuration && other.key() == key()
    override fun hashCode() = key().hashCode()
    companion object {
        const val UI_MODE_NIGHT_MASK = 0x30; const val UI_MODE_NIGHT_YES = 0x20; const val UI_MODE_NIGHT_NO = 0x10; const val UI_MODE_NIGHT_UNDEFINED = 0
        const val ORIENTATION_PORTRAIT = 1; const val ORIENTATION_LANDSCAPE = 2; const val ORIENTATION_UNDEFINED = 0
        const val SCREEN_WIDTH_DP_UNDEFINED = 0; const val SCREEN_HEIGHT_DP_UNDEFINED = 0; const val SMALLEST_SCREEN_WIDTH_DP_UNDEFINED = 0
    }
}

class AssetManager {
    fun open(path: String): java.io.InputStream =
        java.io.ByteArrayInputStream(AndroidRes.assets[path] ?: throw java.io.FileNotFoundException("assets/$path"))
    fun list(path: String): Array<String>? =
        AndroidRes.assets.keys.filter { it.startsWith("$path/") }.map { it.removePrefix("$path/").substringBefore('/') }.distinct().toTypedArray()
}

class Resources internal constructor(val configuration: Configuration) {
    class NotFoundException(m: String? = null) : RuntimeException(m)
    val displayMetrics: DisplayMetrics get() = DisplayMetrics.of(configuration)
    val assets = AssetManager()
    fun getText(id: Int): CharSequence = AndroidRes.string(id, configuration.locale)
    fun getString(id: Int): String = AndroidRes.plain(AndroidRes.string(id, configuration.locale))
    fun getString(id: Int, vararg args: Any?): String = jvmshim.formatImpl(getString(id), args)
    fun getQuantityString(id: Int, n: Int, vararg args: Any?): String = jvmshim.formatImpl(AndroidRes.plain(AndroidRes.plural(id, n, configuration.locale)), args)
    fun getStringArray(id: Int): Array<String> = AndroidRes.array(id, configuration.locale).toTypedArray()
    fun getIdentifier(name: String, type: String, pkg: String): Int = 0
    fun getDimensionPixelSize(id: Int): Int = (AndroidRes.dimen(id) * displayMetrics.density + 0.5f).toInt()
    fun openRawResource(id: Int): java.io.InputStream = java.io.ByteArrayInputStream(AndroidRes.raw(id))
    fun updateConfiguration(c: Configuration, m: DisplayMetrics?) { configuration.set(c) }
    companion object {
        private val sys = Resources(Configuration())
        fun getSystem(): Resources { web.WebDisplay.fill(sys.configuration); return sys }
    }
}
