package androidx.compose.material3

/** 浏览器拿不到系统壁纸取色，动态取色回落到默认种子色（见 web.DynamicColors）。 */
fun dynamicLightColorScheme(c: android.content.Context): ColorScheme = web.DynamicColors.light()
fun dynamicDarkColorScheme(c: android.content.Context): ColorScheme = web.DynamicColors.dark()
