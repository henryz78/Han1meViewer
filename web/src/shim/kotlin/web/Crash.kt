package web

/** 页面级未捕获异常；toString 就是浏览器给出的完整堆栈。 */
class PageError(private val trace: String) : RuntimeException(trace.lineSequence().first()) { override fun toString() = trace }

fun watchCrash(fn: (String) -> Unit): Unit = js("hweb.watchCrash(fn)")
fun showCrashPage(title: String, message: String, restart: String, close: String, details: String, report: String, copy: String, text: String, image: String): Unit =
    js("hweb.crashPage(title, message, restart, close, details, report, copy, text, image)")
