package com.yenaly.han1meviewer.ui.player.kernel

import android.content.Context
import android.os.Handler
import android.os.Looper
import jvmshim.Runnable
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.ui.player.PlayerErrorReason

class MpvKernel(context: Context) : WebKernel(context, KernelType.MpvPlayer) {
    private val handler = Handler(Looper.getMainLooper())

    /** 与原内核一致：网络超时设置 + 15s 仍未就绪即报超时。 */
    private val prepareTimeout = Runnable { listener?.onError(IllegalStateException("prepare timeout"), PlayerErrorReason.TIMEOUT) }

    override fun prepare(request: MediaRequest) {
        super.prepare(request)
        handler.removeCallbacks(prepareTimeout)
        if (js != null) handler.postDelayed(prepareTimeout, Preferences.mpvNetworkTimeout.coerceAtLeast(10) * 1000L + 15_000L)
    }

    override fun onReady() = handler.removeCallbacks(prepareTimeout)
}
