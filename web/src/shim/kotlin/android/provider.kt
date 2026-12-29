package android.provider

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri

object Settings {
    class SettingNotFoundException(m: String?) : Exception(m)
    const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"
    const val ACTION_MANAGE_UNKNOWN_APP_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES"
    const val ACTION_APP_OPEN_BY_DEFAULT_SETTINGS = "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS"
    object System {
        const val SCREEN_BRIGHTNESS = "screen_brightness"; const val ACCELEROMETER_ROTATION = "accelerometer_rotation"
        fun getInt(r: ContentResolver?, k: String, d: Int = -1) = when (k) { SCREEN_BRIGHTNESS -> 255; ACCELEROMETER_ROTATION -> 1; else -> d }
    }
    object Global {
        const val ANIMATOR_DURATION_SCALE = "animator_duration_scale"
        /** 系统「减少动态效果」等价于动画时长缩放为 0。 */
        fun getFloat(r: ContentResolver, k: String, d: Float): Float =
            if (k == ANIMATOR_DURATION_SCALE && kotlinx.browser.window.matchMedia("(prefers-reduced-motion: reduce)").matches) 0f else d
    }
}
object MediaStore {
    object MediaColumns { const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val RELATIVE_PATH = "relative_path"; const val IS_PENDING = "is_pending"; const val DATA = "_data" }
    object Images { object Media {
        val EXTERNAL_CONTENT_URI = Uri.parse("content://media/external/images/media")
        const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val RELATIVE_PATH = "relative_path"; const val IS_PENDING = "is_pending"; const val DATA = "_data"
        fun getBitmap(r: ContentResolver, u: Uri): Bitmap = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(r, u))
    } }
}
object CalendarContract {
    const val EXTRA_EVENT_BEGIN_TIME = "beginTime"; const val EXTRA_EVENT_END_TIME = "endTime"
    object Events {
        val CONTENT_URI = Uri.parse("content://com.android.calendar/events")
        const val TITLE = "title"; const val DESCRIPTION = "description"; const val EVENT_LOCATION = "eventLocation"; const val ALL_DAY = "allDay"
        const val AVAILABILITY = "availability"; const val AVAILABILITY_FREE = 1
    }
}
object DocumentsContract { object Document { const val COLUMN_SIZE = "_size"; const val COLUMN_DISPLAY_NAME = "_display_name" }
    fun deleteDocument(r: ContentResolver, u: Uri): Boolean = ContentResolver.pathOf(u)?.let { java.io.File(it).deleteRecursively() } ?: false }
