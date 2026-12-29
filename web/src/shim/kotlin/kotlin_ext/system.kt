package kotlin.system

/** 结束进程 → 重新加载页面（先等数据落盘）。 */
fun exitProcess(status: Int): Nothing { web.Hweb.ui.reload(); throw kotlinx.coroutines.CancellationException("exitProcess($status)") }
