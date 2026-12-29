package androidx.core.app

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object ActivityCompat { fun requestPermissions(a: Activity, p: Array<String>, code: Int) { a.onRequestPermissionsResult(code, p, IntArray(p.size)) } }

class NotificationChannelCompat private constructor(val id: String, val name: String) {
    class Builder(private val id: String, imp: Int) { private var n = ""; fun setName(x: CharSequence?) = apply { n = x.toString() }; fun setDescription(x: String?) = this; fun build() = NotificationChannelCompat(id, n) }
}
class NotificationManagerCompat private constructor() {
    fun createNotificationChannel(c: NotificationChannelCompat) {}
    fun areNotificationsEnabled() = web.Notifications.enabled
    fun notify(id: Int, n: Notification) = web.Notifications.show(id, n)
    fun cancel(id: Int) = web.Notifications.cancel(id)
    companion object { const val IMPORTANCE_HIGH = 4; const val IMPORTANCE_LOW = 2; const val IMPORTANCE_DEFAULT = 3; private val i = NotificationManagerCompat(); fun from(c: Context) = i }
}
object NotificationCompat {
    const val PRIORITY_HIGH = 1; const val PRIORITY_LOW = -1; const val PRIORITY_DEFAULT = 0; const val FOREGROUND_SERVICE_IMMEDIATE = 1
    class Action(internal val a: Notification.Action) { class Builder(private val i: Int, private val t: CharSequence?, private val p: PendingIntent?) { fun build() = Action(Notification.Action(i, t.toString(), p)) } }
    class Builder(c: Context, private val channel: String) {
        private var title = ""; private var text = ""; private var icon = 0; private var ongoing = false; private var auto = false; private var p = 0; private var max = 0; private var ind = false; private var once = false
        private var ci: PendingIntent? = null; private val actions = mutableListOf<Notification.Action>()
        fun setSmallIcon(i: Int) = apply { icon = i }
        fun setContentTitle(t: CharSequence?) = apply { title = t?.toString().orEmpty() }
        fun setContentText(t: CharSequence?) = apply { text = t?.toString().orEmpty() }
        fun setOngoing(b: Boolean) = apply { ongoing = b }
        fun setAutoCancel(b: Boolean) = apply { auto = b }
        fun setPriority(i: Int) = this
        fun setSilent(b: Boolean) = this
        fun setForegroundServiceBehavior(i: Int) = this
        fun setOnlyAlertOnce(b: Boolean) = apply { once = b }
        fun setProgress(m: Int, x: Int, i: Boolean) = apply { max = m; p = x; ind = i }
        fun setContentIntent(i: PendingIntent?) = apply { ci = i }
        fun addAction(a: Action) = apply { actions += a.a }
        fun addAction(i: Int, t: CharSequence?, pi: PendingIntent?) = apply { actions += Notification.Action(i, t.toString(), pi) }
        fun build() = Notification(channel, title, text, icon, ongoing, auto, p, max, ind, once, ci, actions)
    }
}
object ShareCompat { class IntentBuilder(private val c: Context) {
    private val i = Intent(Intent.ACTION_SEND); private var title: CharSequence? = null
    fun setType(t: String?) = apply { i.type = t }
    fun setText(t: CharSequence?) = apply { i.putExtra(Intent.EXTRA_TEXT, t?.toString()) }
    fun setSubject(t: String?) = apply { i.putExtra(Intent.EXTRA_SUBJECT, t) }
    fun setStream(u: android.net.Uri?) = apply { i.putExtra(Intent.EXTRA_STREAM, u) }
    fun setChooserTitle(t: CharSequence?) = apply { title = t }
    fun startChooser() = c.startActivity(Intent.createChooser(i, title))
} }
