package androidx.navigation3.runtime

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** 网页没有「进程死亡后恢复」，返回栈只需活在组合里。 */
@Composable fun rememberNavBackStack(vararg elements: NavKey): NavBackStack<NavKey> = remember { NavBackStack(*elements) }
