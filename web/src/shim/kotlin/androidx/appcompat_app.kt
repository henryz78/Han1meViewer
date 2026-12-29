package androidx.appcompat.app

import android.content.res.Configuration
import androidx.core.os.LocaleListCompat

open class AppCompatActivity : androidx.fragment.app.FragmentActivity()

object AppCompatDelegate {
    const val MODE_NIGHT_FOLLOW_SYSTEM = -1; const val MODE_NIGHT_NO = 1; const val MODE_NIGHT_YES = 2; const val MODE_NIGHT_UNSPECIFIED = -100
    private var mode = MODE_NIGHT_FOLLOW_SYSTEM
    private var locales = LocaleListCompat.getEmptyLocaleList()
    fun setDefaultNightMode(m: Int) { if (mode != m) { mode = m; web.Activities.dispatchConfiguration() } }
    fun getDefaultNightMode() = mode
    fun setApplicationLocales(l: LocaleListCompat) { locales = l }
    fun getApplicationLocales() = locales
    internal fun apply(c: Configuration) { when (mode) { MODE_NIGHT_YES -> c.uiMode = Configuration.UI_MODE_NIGHT_YES; MODE_NIGHT_NO -> c.uiMode = Configuration.UI_MODE_NIGHT_NO } }
}
