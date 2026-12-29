package com.yenaly.han1meviewer.logic.crash

import android.content.Context

internal val APP_LIB_REGEX = Regex("""/(libmpv)\.so""")

/** 浏览器不提供进程退出记录；网页崩溃由 [CrashRecorder] 当场记录。 */
internal object ExitInfoReader {
    fun read(context: Context, limit: Int): List<CrashRecord> = emptyList()
}
