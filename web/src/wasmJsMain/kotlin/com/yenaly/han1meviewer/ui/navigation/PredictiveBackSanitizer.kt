package com.yenaly.han1meviewer.ui.navigation

import androidx.compose.runtime.Composable

/** 浏览器的返回事件没有手势进度，不存在需要清洗的 NaN。 */
@Composable
fun SanitizedPredictiveBackOwner(content: @Composable () -> Unit) = content()
