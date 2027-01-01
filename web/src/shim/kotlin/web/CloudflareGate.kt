package web

import kotlinx.coroutines.CompletableDeferred

/** 保证同一时间只有一个 Cloudflare 验证页。 */
object CloudflareGate {
    private var current: CompletableDeferred<Unit>? = null

    /** 已有验证页时等它关闭并返回 true；否则由调用方负责打开验证页。 */
    suspend fun join(): Boolean {
        current?.let { it.await(); return true }
        current = CompletableDeferred()
        return false
    }

    fun done() { current?.complete(Unit); current = null }
}
