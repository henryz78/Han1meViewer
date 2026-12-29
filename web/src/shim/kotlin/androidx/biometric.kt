package androidx.biometric

import androidx.fragment.app.FragmentActivity
import java.util.concurrent.Executor

object BiometricManager { object Authenticators { const val BIOMETRIC_WEAK = 255; const val DEVICE_CREDENTIAL = 0x8000; const val BIOMETRIC_STRONG = 15 } }

/** 锁屏验证 → WebAuthn 平台验证器（指纹 / 面容 / 设备密码）。 */
class BiometricPrompt(private val a: FragmentActivity, private val e: Executor, private val cb: AuthenticationCallback) {
    class AuthenticationResult
    abstract class AuthenticationCallback {
        open fun onAuthenticationSucceeded(result: AuthenticationResult) {}
        open fun onAuthenticationFailed() {}
        open fun onAuthenticationError(errorCode: Int, errString: CharSequence) {}
    }
    class PromptInfo(val title: String, val subtitle: String, val description: String) {
        class Builder {
            private var t = ""; private var s = ""; private var d = ""
            fun setTitle(x: CharSequence) = apply { t = x.toString() }
            fun setSubtitle(x: CharSequence) = apply { s = x.toString() }
            fun setDescription(x: CharSequence) = apply { d = x.toString() }
            fun setNegativeButtonText(x: CharSequence) = this
            fun setAllowedAuthenticators(x: Int) = this
            fun build() = PromptInfo(t, s, d)
        }
    }
    fun authenticate(info: PromptInfo) = web.AppLock.authenticate(info.title) { ok, err ->
        if (ok) cb.onAuthenticationSucceeded(AuthenticationResult()) else cb.onAuthenticationError(10, err)
    }
}
