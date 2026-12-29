package com.yenaly.han1meviewer.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.BaseApplication
import jvmshim.*
import com.yenaly.han1meviewer.logic.crash.CrashRecorder
import com.yenaly.han1meviewer.logic.network.HDns
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.network.NoFailureCacheStrategy
import com.yenaly.han1meviewer.logic.network.interceptor.UserAgentInterceptor
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.util.ui.AnimeShaders
import com.yenaly.han1meviewer.util.ui.ThemeUtils
import java.net.ProxySelector
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import webport.generated.WebGraph

/** 网页版 Application：启动顺序与 app 相同，去掉 CrashX / Firebase / mpv 的原生初始化。 */
class HanimeApplication : BaseApplication(), SingletonImageLoader.Factory {
    companion object {
        const val TAG = "HanimeApplication"
        private const val IMAGE_MEMORY_CACHE_BYTES = 32L * 1024 * 1024
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizeBytes(IMAGE_MEMORY_CACHE_BYTES).build() }
        .components {
            add(OkHttpNetworkFetcherFactory(
                callFactory = { OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).dns(HDns()).addInterceptor(UserAgentInterceptor).build() },
                cacheStrategy = { NoFailureCacheStrategy },
            ))
            add(web.VfsFetcher.Factory)
        }
        .build()

    /** 对应 app 的 CrashX 崩溃页。 */
    private fun initCrashPage() {
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            web.showCrashPage(
                getString(R.string.crash_title), getString(R.string.crash_message), getString(R.string.crash_restart), getString(R.string.crash_close),
                getString(R.string.crash_details), getString(R.string.crash_report), getString(R.string.crash_copy), if (e is web.PageError) e.toString() else e.stackTraceToString(), web.AndroidRes.url(R.drawable.h_chan_cry),
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        initCrashPage()
        SingletonImageLoader.setSafe(this)
        ThemeUtils.applyDarkModeFromPreferences(this)
        ProxySelector.setDefault(HProxySelector(WebGraph.AppSettingsStore))
        HProxySelector.rebuildNetwork()
        WebGraph.AppSession.getLatestVersion(delayMillis = 200)
        if (AnimeShaders.copyShaderAssets(applicationContext) <= 0) Log.w(TAG, "Shader 复制失败")
        switchLauncher(Preferences.fakeLauncherIcon)
        CrashRecorder.init(this)
        web.watchCrash { Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Thread.currentThread(), web.PageError(it)) }
    }

    fun switchLauncher(alias: String) {
        listOf("LauncherAliasDefault", "LauncherFakeCalc", "LauncherFakeCornhub", "LauncherFakeXxt").map { "com.yenaly.han1meviewer.$it" }.forEach { a ->
            packageManager.setComponentEnabledSetting(
                ComponentName(this, a),
                if (a == alias) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
