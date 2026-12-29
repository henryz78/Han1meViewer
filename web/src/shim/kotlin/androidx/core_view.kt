package androidx.core.view

import android.view.View
import android.view.Window

typealias WindowInsetsControllerCompat = android.view.WindowInsetsController
object WindowInsetsCompat { object Type { fun systemBars() = 7; fun statusBars() = 1; fun navigationBars() = 2; fun ime() = 8; fun displayCutout() = 128 } }
object WindowCompat {
    fun getInsetsController(w: Window, v: View): WindowInsetsControllerCompat = w.insetsController!!
    fun setDecorFitsSystemWindows(w: Window, b: Boolean) {}
}
