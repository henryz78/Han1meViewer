package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import web.AndroidRes

@Composable fun stringResource(id: Int): String = LocalResources.current.getString(id)
@Composable fun stringResource(id: Int, vararg formatArgs: Any): String = LocalResources.current.getString(id, *formatArgs)
@Composable fun pluralStringResource(id: Int, count: Int): String = LocalResources.current.getQuantityString(id, count)
@Composable fun pluralStringResource(id: Int, count: Int, vararg formatArgs: Any): String = LocalResources.current.getQuantityString(id, count, *formatArgs)
@Composable fun stringArrayResource(id: Int): Array<String> = LocalResources.current.getStringArray(id)
@Composable fun dimensionResource(id: Int): Dp = AndroidRes.dimen(id).dp

@Composable
fun painterResource(id: Int): Painter {
    AndroidRes.imageVector(id)?.let { return rememberVectorPainter(it) }
    val bitmap by AndroidRes.bitmap(id)
    val b = bitmap
    return remember(b) { if (b != null) BitmapPainter(b) else EmptyPainter }
}

private object EmptyPainter : Painter() { override val intrinsicSize = Size.Unspecified; override fun DrawScope.onDraw() {} }
