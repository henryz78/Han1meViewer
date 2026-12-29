package web

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** 全屏但不接收触摸的浮层（FLAG_NOT_TOUCHABLE）：图层自身尺寸为 0，内容按整窗绘制。 */
@Composable
fun ToastWindow(content: @Composable () -> Unit) = Popup(properties = PopupProperties(focusable = false, clippingEnabled = false)) {
    androidx.compose.foundation.layout.Box(Modifier.layout { m, c -> val p = m.measure(c); layout(0, 0) { p.place(0, 0) } }) { content() }
}
