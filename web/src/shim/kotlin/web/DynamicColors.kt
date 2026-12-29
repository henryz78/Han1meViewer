package web

import com.yenaly.han1meviewer.ui.theme.ThemeColorPreset
import com.yenaly.han1meviewer.ui.theme.colorScheme

/** 浏览器读不到系统壁纸取色，「跟随系统」回落到默认主题色。 */
object DynamicColors { fun light() = ThemeColorPreset.DEFAULT.colorScheme(false); fun dark() = ThemeColorPreset.DEFAULT.colorScheme(true) }
