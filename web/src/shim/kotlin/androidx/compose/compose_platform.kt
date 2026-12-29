package androidx.compose.ui.platform

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<Context> { error("CompositionLocal LocalContext not present") }
val LocalConfiguration = compositionLocalOf<Configuration> { error("CompositionLocal LocalConfiguration not present") }
val LocalResources = compositionLocalWithComputedDefaultOf<Resources> { LocalConfiguration.currentValue; LocalContext.currentValue.resources }
val LocalView = staticCompositionLocalOf<View> { error("CompositionLocal LocalView not present") }
