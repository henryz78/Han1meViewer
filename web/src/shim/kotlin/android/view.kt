package android.view

import android.content.Context
import android.graphics.SurfaceTexture
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** View 垫片：AndroidView 会直接渲染它的 [Content]。 */
open class View(val context: Context) {
    val isInEditMode = false
    var systemUiVisibility = 0
    companion object { const val SYSTEM_UI_FLAG_VISIBLE = 0; const val SYSTEM_UI_FLAG_IMMERSIVE_STICKY = 4096; const val SYSTEM_UI_FLAG_LAYOUT_STABLE = 256; const val SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION = 512; const val SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN = 1024; const val SYSTEM_UI_FLAG_HIDE_NAVIGATION = 2; const val SYSTEM_UI_FLAG_FULLSCREEN = 4 }
    var keepScreenOn: Boolean = false
        set(v) { if (field != v) { field = v; web.WakeLock.set(this, v) } }
    val parent: Any? get() = null
    val rootView get() = this
    val windowToken: Any? = null
    fun performHapticFeedback(c: Int): Boolean { web.vibrate(if (c == HapticFeedbackConstants.LONG_PRESS) 20 else 10); return true }
    fun postDelayed(r: () -> Unit, ms: Long) = android.os.Handler().postDelayed(r, ms)
    fun post(r: () -> Unit) = postDelayed(r, 0)
    @Composable open fun Content(modifier: Modifier) {}
}

object HapticFeedbackConstants { const val LONG_PRESS = 0; const val VIRTUAL_KEY = 1; const val CLOCK_TICK = 4 }
class KeyEvent(val keyCode: Int) { companion object { const val KEYCODE_BACK = 4 } }

class Surface(val texture: SurfaceTexture) { val isValid = true; fun release() {} }

object WindowInsets { object Type { fun systemBars() = 7; fun statusBars() = 1; fun navigationBars() = 2 } }
/** 系统栏显隐 → 浏览器全屏。 */
open class WindowInsetsController {
    var systemBarsBehavior = 0
    var isAppearanceLightStatusBars = false
    var isAppearanceLightNavigationBars = false
    fun hide(t: Int) = web.Fullscreen.enter()
    fun show(t: Int) = web.Fullscreen.exit()
    companion object { const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2; const val BEHAVIOR_DEFAULT = 1 }
}

object WindowManager {
    class LayoutParams { var screenBrightness = BRIGHTNESS_OVERRIDE_NONE; var flags = 0
        companion object {
            const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2; const val FLAG_NOT_FOCUSABLE = 8; const val FLAG_NOT_TOUCHABLE = 16; const val FLAG_DIM_BEHIND = 2
            const val FLAG_KEEP_SCREEN_ON = 128; const val FLAG_NOT_TOUCH_MODAL = 32; const val BRIGHTNESS_OVERRIDE_NONE = -1f
        }
    }
}
class Window(val context: Context) {
    val decorView = View(context)
    val insetsController: WindowInsetsController? = WindowInsetsController()
    var attributes = WindowManager.LayoutParams()
        /** 窗口亮度：用一层黑色遮罩模拟。 */
        set(v) { field = v; web.Brightness.value = if (v.screenBrightness < 0) 1f else v.screenBrightness }
    fun setBackgroundDrawable(d: Drawable?) { (d as? android.graphics.drawable.ColorDrawable)?.let { web.setPageBackground(it.color) } }
    fun setLayout(w: Int, h: Int) {}
    fun addFlags(f: Int) {}
    fun clearFlags(f: Int) {}
    fun setDimAmount(f: Float) {}
}

/** 桌面 / 移动浏览器没有「重力方向」事件的等价物时保持静默；screen.orientation 变化由配置变更处理。 */
abstract class OrientationEventListener(context: Context) {
    abstract fun onOrientationChanged(orientation: Int)
    private var sub: (() -> Unit)? = null
    open fun enable() { if (sub == null) sub = web.onScreenOrientation(::onOrientationChanged) }
    open fun disable() { sub?.invoke(); sub = null }
    fun canDetectOrientation() = true
    companion object { const val ORIENTATION_UNKNOWN = -1 }
}
