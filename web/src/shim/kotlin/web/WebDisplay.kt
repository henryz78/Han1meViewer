package web

import android.content.res.Configuration
import kotlinx.browser.window

/** 浏览器窗口尺寸 / 明暗 → Android Configuration。 */
object WebDisplay {
    val density: Float get() = window.devicePixelRatio.toFloat()
    val widthDp: Int get() = window.innerWidth
    val heightDp: Int get() = window.innerHeight
    val night: Boolean get() = window.matchMedia("(prefers-color-scheme: dark)").matches
    fun fill(c: Configuration) {
        c.uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        c.fontScale = 1f
        c.densityDpi = (density * 160).toInt()
        c.screenWidthDp = widthDp; c.screenHeightDp = heightDp
        c.smallestScreenWidthDp = minOf(widthDp, heightDp)
        c.orientation = if (widthDp > heightDp) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        c.locale = java.util.Locale.system
    }
    fun current() = Configuration().also(::fill)
}

fun browserName(): String = jsBrowser()
private fun jsBrowser(): String = js(
    """{
    const u = navigator.userAgent;
    const m = /(Edg|OPR|Firefox|Chrome|Version)\/([\d.]+)/.exec(u.includes('Edg') ? u.slice(u.indexOf('Edg')) : u.includes('OPR') ? u.slice(u.indexOf('OPR')) : u);
    if (!m) return 'Browser';
    return ({ Edg: 'Edge', OPR: 'Opera', Version: 'Safari' }[m[1]] || m[1]) + ' ' + m[2];
    }"""
)
