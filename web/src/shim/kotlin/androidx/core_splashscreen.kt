package androidx.core.splashscreen

import android.app.Activity

/** 开屏由 index.html 里的静态 DOM 承担，首帧画出后移除。 */
class SplashScreen private constructor() {
    fun setKeepOnScreenCondition(c: () -> Boolean) { web.Splash.keep = c }
    companion object { fun Activity.installSplashScreen() = SplashScreen() }
}
