package android.appwidget

import android.content.ComponentName
import android.content.Context

open class AppWidgetProvider : android.content.BroadcastReceiver() { override fun onReceive(context: Context?, intent: android.content.Intent?) {} }
/** 浏览器没有桌面小部件，按「桌面不支持固定小部件」处理。 */
class AppWidgetManager private constructor() {
    val isRequestPinAppWidgetSupported = false
    fun requestPinAppWidget(c: ComponentName, extras: android.os.Bundle?, cb: android.app.PendingIntent?) = false
    companion object { fun getInstance(c: Context?) = AppWidgetManager() }
}
