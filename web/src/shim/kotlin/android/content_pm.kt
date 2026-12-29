package android.content.pm

import android.content.ComponentName
import android.content.Intent

object ActivityInfo {
    const val SCREEN_ORIENTATION_UNSPECIFIED = -1; const val SCREEN_ORIENTATION_LANDSCAPE = 0; const val SCREEN_ORIENTATION_PORTRAIT = 1
    const val SCREEN_ORIENTATION_SENSOR_LANDSCAPE = 6; const val SCREEN_ORIENTATION_SENSOR_PORTRAIT = 7
    const val SCREEN_ORIENTATION_REVERSE_LANDSCAPE = 8; const val SCREEN_ORIENTATION_REVERSE_PORTRAIT = 9
}
object ServiceInfo { const val FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1 }
class Signature { fun toByteArray() = ByteArray(0) }
class SigningInfo { val apkContentsSigners: Array<Signature> = emptyArray() }
class PackageInfo { val signingInfo: SigningInfo? = SigningInfo(); val signatures: Array<Signature>? = null; val firstInstallTime = 0L; val versionName: String? = null }
class ResolveInfo

object PackageManager {
    const val PERMISSION_GRANTED = 0; const val PERMISSION_DENIED = -1
    const val GET_SIGNING_CERTIFICATES = 0x08000000; const val GET_SIGNATURES = 64; const val DONT_KILL_APP = 1; const val MATCH_DEFAULT_ONLY = 0x10000
    const val COMPONENT_ENABLED_STATE_ENABLED = 1; const val COMPONENT_ENABLED_STATE_DISABLED = 2; const val COMPONENT_ENABLED_STATE_DEFAULT = 0
    const val FEATURE_PICTURE_IN_PICTURE = "android.software.picture_in_picture"
    fun canRequestPackageInstalls() = true
    fun getPackageInfo(n: String, f: Int) = PackageInfo()
    fun hasSystemFeature(f: String) = f == FEATURE_PICTURE_IN_PICTURE && web.pipSupported()
    fun getLaunchIntentForPackage(p: String): Intent? = Intent(Intent.ACTION_MAIN)
    /** 桌面图标伪装：对应换标签页图标与标题。 */
    fun setComponentEnabledSetting(c: ComponentName, state: Int, flags: Int) = web.LauncherAlias.set(c.className, state == COMPONENT_ENABLED_STATE_ENABLED)
    fun getComponentEnabledSetting(c: ComponentName) = if (web.LauncherAlias.isEnabled(c.className)) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DISABLED
}
