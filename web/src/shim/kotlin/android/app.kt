package android.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.Window

open class Application : ContextWrapper(null) {
    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?)
        fun onActivityStarted(activity: Activity)
        fun onActivityResumed(activity: Activity)
        fun onActivityPaused(activity: Activity)
        fun onActivityStopped(activity: Activity)
        fun onActivitySaveInstanceState(activity: Activity, outState: Bundle)
        fun onActivityDestroyed(activity: Activity)
    }
    internal val callbacks = mutableListOf<ActivityLifecycleCallbacks>()
    override fun getApplicationContext(): Context = this
    override fun startActivity(i: Intent) = web.Activities.start(null, i, -1)
    open fun onCreate() {}
    open fun onTrimMemory(level: Int) {}
    open fun onConfigurationChanged(c: Configuration) {}
    fun registerActivityLifecycleCallbacks(c: ActivityLifecycleCallbacks) { callbacks += c }
    fun attach(base: Context) = attachBaseContext(base)
    companion object { const val TRIM_MEMORY_UI_HIDDEN = 20 }
}

open class Activity : ContextWrapper(null) {
    var intent: Intent = Intent()
    val window: Window by lazy { Window(this) }
    var requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        set(v) { field = v; web.ScreenOrientation.request(v) }
    var isFinishing = false; internal set
    var isDestroyed = false; internal set
    val isInPictureInPictureMode get() = web.Pip.active
    internal var resultCode = RESULT_CANCELED
    internal var resultData: Intent? = null

    open fun onCreate(savedInstanceState: Bundle?) {}
    open fun onStart() {}
    open fun onResume() {}
    open fun onPause() {}
    open fun onStop() {}
    open fun onDestroy() {}
    open fun onNewIntent(intent: Intent) {}
    open fun onWindowFocusChanged(hasFocus: Boolean) {}
    open fun onUserLeaveHint() {}
    open fun onConfigurationChanged(newConfig: Configuration) {}
    open fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {}
    open fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = false
    open fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {}

    fun setResult(code: Int, data: Intent? = null) { resultCode = code; resultData = data }
    fun finish() = web.Activities.finish(this)
    fun finishAffinity() = web.Activities.finish(this)
    fun recreate() = web.Activities.recreate(this)
    fun runOnUiThread(r: () -> Unit) = r()
    fun moveTaskToBack(nonRoot: Boolean) = true
    fun setIntent(i: Intent) { intent = i }
    fun isInMultiWindowMode() = false
    fun shouldShowRequestPermissionRationale(p: String) = false
    fun setPictureInPictureParams(p: PictureInPictureParams) { web.Pip.params = p }
    fun enterPictureInPictureMode(p: PictureInPictureParams): Boolean { web.Pip.params = p; return web.Pip.enter() }
    override fun startActivity(i: Intent) = web.Activities.start(this, i, -1)

    // 供宿主调用
    fun attach(base: Context) = attachBaseContext(base)

    companion object {
        const val RESULT_OK = -1; const val RESULT_CANCELED = 0; const val RECEIVER_NOT_EXPORTED = 4; const val KEYGUARD_SERVICE = "keyguard"
    }
}

class KeyguardManager internal constructor() { val isDeviceSecure: Boolean get() = web.AppLock.supported }
class AppOpsManager internal constructor() {
    fun unsafeCheckOpNoThrow(op: String, uid: Int, pkg: String) = if (web.pipSupported()) MODE_ALLOWED else MODE_IGNORED
    companion object { const val OPSTR_PICTURE_IN_PICTURE = "android:picture_in_picture"; const val MODE_ALLOWED = 0; const val MODE_IGNORED = 1 }
}
class ActivityManager internal constructor() {
    class RunningAppProcessInfo(val pid: Int, val processName: String)
    class MemoryInfo { var totalMem = 4L shl 30; var availMem = 2L shl 30; var lowMemory = false }
    val runningAppProcesses: List<RunningAppProcessInfo>? = listOf(RunningAppProcessInfo(1, "com.yenaly.han1meviewer"))
    val memoryClass = 512
    fun getMemoryInfo(i: MemoryInfo) {}
}

class Notification internal constructor(
    val channel: String, val title: String, val text: String, val smallIcon: Int, val ongoing: Boolean, val autoCancel: Boolean,
    val progress: Int, val progressMax: Int, val indeterminate: Boolean, val onlyAlertOnce: Boolean,
    val contentIntent: PendingIntent?, val actions: List<Action>,
) {
    class Action(val icon: Int, val title: String, val intent: PendingIntent?)
}

class PendingIntent private constructor(private val context: Context, private val intent: Intent, private val kind: Int) {
    fun send() { if (kind == 0) context.startActivity(intent) else context.sendBroadcast(intent) }
    companion object {
        const val FLAG_UPDATE_CURRENT = 0x8000000; const val FLAG_IMMUTABLE = 0x4000000; const val FLAG_CANCEL_CURRENT = 0x10000000
        fun getActivity(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(c, i, 0)
        fun getBroadcast(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(c, i, 1)
    }
}
class RemoteAction(val icon: android.graphics.drawable.Icon, val title: CharSequence, val desc: CharSequence, val intent: PendingIntent)
class PictureInPictureParams private constructor(val aspect: android.util.Rational?, val actions: List<RemoteAction>?, val autoEnter: Boolean?) {
    class Builder {
        private var a: android.util.Rational? = null; private var l: List<RemoteAction>? = null; private var e: Boolean? = null
        fun setAspectRatio(r: android.util.Rational) = apply { a = r }
        fun setActions(x: List<RemoteAction>) = apply { l = x }
        fun setSourceRectHint(r: android.graphics.Rect) = this
        fun setAutoEnterEnabled(b: Boolean) = apply { e = b }
        fun setSeamlessResizeEnabled(b: Boolean) = this
        fun build() = PictureInPictureParams(a, l, e)
    }
}
