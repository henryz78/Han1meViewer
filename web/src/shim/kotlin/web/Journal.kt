package web

import com.yenaly.han1meviewer.logic.DatabaseRepo
import kotlinx.browser.localStorage
import kotlinx.coroutines.delay

/**
 * 播放进度的同步备份。直接关闭或刷新标签页时，写数据库是异步的，可能来不及落盘；
 * 先同步记进 localStorage，下次启动时补写。
 */
object Journal {
    private const val KEY = "watch-progress"

    fun put(videoCode: String, progress: Long) { runCatching { localStorage.setItem(KEY, "$videoCode/$progress") } }

    /** 数据库写完并留出落盘时间后清掉备份。 */
    suspend fun done(videoCode: String, progress: Long) {
        delay(1000)
        if (localStorage.getItem(KEY) == "$videoCode/$progress") localStorage.removeItem(KEY)
    }

    suspend fun replay() {
        val entry = localStorage.getItem(KEY) ?: return
        val code = entry.substringBeforeLast('/')
        val progress = entry.substringAfterLast('/').toLongOrNull()
        if (progress != null) { DatabaseRepo.WatchHistory.updateProgress(code, progress); done(code, progress) } else localStorage.removeItem(KEY)
    }
}
