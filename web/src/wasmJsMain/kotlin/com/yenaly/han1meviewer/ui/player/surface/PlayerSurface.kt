package com.yenaly.han1meviewer.ui.player.surface

import android.graphics.SurfaceTexture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import com.yenaly.han1meviewer.ui.player.HanimePlayerController
import com.yenaly.han1meviewer.ui.player.kernel.KernelType
import kotlinx.browser.window

/**
 * 可移动的视频画面，对应 app 里的 TextureView。
 *
 * `<video>` 放在 Compose 画布下层，这里只负责同步位置并在画布上挖洞，
 * 所以手势、控件、弹层都照常画在视频上面，跨容器移动时视频元素不重建。
 */
@Composable
fun rememberMovablePlayerSurface(controller: HanimePlayerController): @Composable (Modifier, IntSize?) -> Unit = remember(controller) {
    // Exo：TextureView 铺满由外层按比例算好的容器；mpv：画面在画布内保持比例居中
    val host = web.VideoHost(if (controller.kernelType == KernelType.MpvPlayer) "contain" else "fill")
    var attached = false
    movableContentOf { modifier: Modifier, _: IntSize? ->
        Box(modifier, propagateMinConstraints = true) {
            Box(
                Modifier.fillMaxSize().onGloballyPositioned { c ->
                    if (!attached) { attached = true; controller.attachSurfaceTexture(SurfaceTexture(host)) }
                    val d = window.devicePixelRatio
                    val p = c.positionInWindow()
                    host.js.place(p.x / d, p.y / d, c.size.width / d, c.size.height / d, !c.boundsInWindow().isEmpty)
                    controller.onSurfaceSizeChanged(c.size.width, c.size.height)
                }.drawBehind { drawRect(Color.Black, blendMode = BlendMode.Clear) }
            )
        }
        DisposableEffect(Unit) { onDispose { host.js.place(0.0, 0.0, 0.0, 0.0, false) } }
    }
}
