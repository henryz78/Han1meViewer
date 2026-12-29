package com.yenaly.han1meviewer.ui.player.kernel

import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.Surface
import androidx.core.net.toUri
import androidx.media3.common.PlaybackException
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.player.PlayerErrorReason
import com.yenaly.han1meviewer.util.ui.AnimeShaders
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import web.Hweb
import web.JsPlayer

/**
 * 网页端播放内核：`<video>` + hls.js。
 *
 * app 的两个内核类型都落到这里，差异与原实现保持一致：
 * - [KernelType.ExoPlayer]：没有 surface 时推迟 prepare；相同位置重复 seek 忽略；错误带 [PlaybackException] 错误码；
 * - [KernelType.MpvPlayer]：准备超时、Anime4K 超分（着色器由 player.js 里的 mpv 着色器运行器执行）。
 *
 * 编解码、硬解、去色带等由浏览器决定，对应的 mpv 选项在网页端不起作用。
 */
abstract class WebKernel(private val context: Context, final override val type: KernelType) : PlayerKernel {
    override var listener: KernelListener? = null
    protected var js: JsPlayer? = null
    private var surface: Surface? = null
    private var pending: MediaRequest? = null
    private var loading: Job? = null
    private var local = false
    private var blobUrl: String? = null
    private var prevSeek = 0L
    private var superResolution = 0
    private val scope = CoroutineScope(Dispatchers.Main)

    override var videoWidth = 0; protected set
    override var videoHeight = 0; protected set
    override val isPlaying: Boolean get() = js?.wants() == true
    override val currentPositionMs: Long get() = js?.position()?.toLong() ?: 0L
    override val durationMs: Long get() = js?.duration()?.toLong() ?: 0L

    override fun prepare(request: MediaRequest) {
        if (surface == null) { pending = request; return }
        pending = null
        stop()
        if (request.url.isEmpty()) { listener?.onError(null, PlayerErrorReason.SOURCE_UNAVAILABLE); return }
        val uri = request.url.toUri()
        local = uri.scheme == "file" || uri.scheme == "content"
        prevSeek = 0L
        val p = Hweb.player.create(::onEvent)
        js = p
        p.mount(surface!!.texture.host.js)
        web.Pip.enterVideo = { p.pip() }
        if (superResolution != 0) applyShaders()
        fun load(url: String) = p.load(url, ".m3u8" in url, request.startPositionMs / 1000.0, request.speed.toDouble(), request.looping, request.startPaused)
        if (!local) {
            p.referer = request.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            p.route = web.routeParam(request.url)
            return load(request.url)
        }
        listener?.onPreparing()
        loading = scope.launch {
            val url = runCatching { localUrl(uri) }.getOrElse { Log.e(TAG, "打开本地文件失败：$uri", it); null }
            if (js !== p) return@launch
            if (url == null) listener?.onError(FileNotFoundException(uri.toString()), PlayerErrorReason.FILE_NOT_FOUND) else load(url)
        }
    }

    private suspend fun localUrl(uri: Uri): String? {
        val path = android.content.ContentResolver.pathOf(uri) ?: uri.path ?: return null
        val blob = web.Vfs.blob(path, web.mimeOf(path)) ?: return null
        return Hweb.files.url(blob).also { blobUrl = it }
    }

    private fun onEvent(kind: String, a: Double, b: Double, message: String) {
        val l = listener ?: return
        when (kind) {
            "preparing" -> l.onPreparing()
            "ready-playing" -> { onReady(); l.onPrepared(); l.onPlaying() }
            "ready-paused" -> { onReady(); l.onPrepared(); l.onPaused() }
            "size" -> { videoWidth = a.toInt(); videoHeight = b.toInt(); l.onVideoSizeChanged(videoWidth, videoHeight) }
            "frame" -> l.onVideoFrameReady()
            "buffering" -> l.onBuffering()
            "playing" -> l.onPlaying()
            "paused" -> l.onPaused()
            "seeked" -> l.onSeekComplete()
            "ended" -> l.onCompleted()
            "buffered" -> l.onBufferedUpdate(a.toInt())
            "pip" -> web.Pip.onChanged(a != 0.0)
            "blocked" -> GlobalToasts.show("浏览器阻止了自动播放，请点击播放按钮", level = GlobalToasts.ToastLevel.WARNING)
            "error" -> if (a < 0) { superResolution = 0; GlobalToasts.show(message, level = GlobalToasts.ToastLevel.ERROR) } else error(l, a.toInt(), message)
        }
    }
    protected open fun onReady() {}

    /** player.js 的错误分类 → ExoPlayer 错误码，提示文案继续走 app 的 classifyPlayerError。 */
    private fun error(l: KernelListener, kind: Int, message: String) {
        onReady()
        Log.e(TAG, "播放出错 kind=$kind $message")
        val code = when (kind) {
            1 -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            2 -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            3 -> PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            4 -> PlaybackException.ERROR_CODE_DECODING_FAILED
            5 -> PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
            7 -> PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
            else -> PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        }
        l.onError(PlaybackException(message, null, code), null)
    }

    override fun start() { js?.play() }
    override fun pause() { js?.pause() }
    override fun seekTo(positionMs: Long) {
        if (type == KernelType.ExoPlayer && positionMs == prevSeek) return
        prevSeek = positionMs
        js?.seek(positionMs / 1000.0)
    }
    override fun setSpeed(speed: Float) { js?.speed(speed.toDouble()) }
    override fun setLooping(looping: Boolean) { js?.loop(looping) }

    override fun setSurface(surface: Surface?) {
        this.surface = surface
        val deferred = pending
        if (surface != null && deferred != null) return prepare(deferred)
        js?.mount(surface?.texture?.host?.js)
    }

    override fun setSuperResolution(index: Int) {
        if (type != KernelType.MpvPlayer) return
        superResolution = index
        if (index == 0) js?.shaders(null) else applyShaders()
    }
    private fun applyShaders() {
        val files = AnimeShaders.getShader(context, superResolution).split(':')
        js?.shaders(files.map { File(it).readText().toJsString() }.toTypedArray().toJsArray())
    }

    private fun stop() {
        loading?.cancel(); loading = null
        js?.release(); js = null
        blobUrl?.let(Hweb.files::revoke); blobUrl = null
        videoWidth = 0; videoHeight = 0
    }

    override fun release() {
        onReady()
        if (js != null) { web.Pip.enterVideo = null; web.Pip.onChanged(false) }
        listener = null
        pending = null
        surface = null
        stop()
    }

    private companion object { const val TAG = "WebKernel" }
}
