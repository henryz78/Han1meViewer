package com.yenaly.han1meviewer.logic.network.interceptor

import kotlinx.coroutines.delay
import okhttp3.ResponseBody

/** 下载限速：按累计字节数与应耗时间的差值挂起。[maxSpeed] 为 0 表示不限。 */
class SpeedLimitResponseBody(private val responseBody: ResponseBody, private val maxSpeed: Long) : ResponseBody() {
    private var start = 0.0
    private var total = 0L

    override fun contentLength(): Long = responseBody.contentLength()
    override fun contentType() = responseBody.contentType()
    override suspend fun nextChunk(): ByteArray? {
        val chunk = responseBody.nextChunk() ?: return null
        if (maxSpeed > 0) {
            val now = web.nowMs()
            if (start == 0.0) start = now
            total += chunk.size
            val due = total * 1000.0 / maxSpeed - (now - start)
            if (due > 0) delay(due.toLong())
            // 每 ~2 秒重置基准，暂停 / 卡顿后不会「补偿式」超速
            if (now - start > 2000) { start = 0.0; total = 0 }
        }
        return chunk
    }
    override fun close() = responseBody.close()
}
