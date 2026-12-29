package androidx.compose.ui.window

interface DialogWindowProvider { val window: android.view.Window }

@Suppress("FunctionName")
fun DialogProperties(dismissOnBackPress: Boolean = true, dismissOnClickOutside: Boolean = true, usePlatformDefaultWidth: Boolean = true, decorFitsSystemWindows: Boolean): DialogProperties =
    DialogProperties(dismissOnBackPress = dismissOnBackPress, dismissOnClickOutside = dismissOnClickOutside, usePlatformDefaultWidth = usePlatformDefaultWidth, usePlatformInsets = decorFitsSystemWindows)
