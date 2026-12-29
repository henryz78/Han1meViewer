package androidx.compose.ui.viewinterop

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun <T : View> AndroidView(factory: (android.content.Context) -> T, modifier: Modifier = Modifier, onRelease: (T) -> Unit = {}, update: (T) -> Unit = {}) {
    val context = LocalContext.current
    val view = remember { factory(context) }
    SideEffect { update(view) }
    DisposableEffect(view) { onDispose { onRelease(view) } }
    view.Content(modifier)
}
