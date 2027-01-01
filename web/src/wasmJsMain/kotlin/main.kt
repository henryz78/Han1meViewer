import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.window.ComposeViewport
import com.yenaly.han1meviewer.app.HInitializer
import com.yenaly.han1meviewer.app.HanimeApplication
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.activity.CloudflareActivity
import com.yenaly.han1meviewer.ui.activity.LoginActivity
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.activity.ManualInputCookiesActivity
import com.yenaly.han1meviewer.worker.HUpdateWorker
import com.yenaly.han1meviewer.worker.HanimeDownloadWorker
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import web.*
import webport.generated.WebGraph
import webport.generated.installRetrofitServices

@OptIn(DelicateCoroutinesApi::class)
fun main() {
    GlobalScope.launch { try { boot() } catch (e: Throwable) { bootFailed(e.stackTraceToString()) } }
}

private suspend fun boot() {
    coroutineScope {
        val res = async { AndroidRes.load() }
        val fonts = async { Fonts.load() }
        val chinese = async { ChineseTable.load() }
        Vfs.load(); Saf.restore(); Battery.init()
        res.await(); fonts.await(); chinese.await()
    }
    installRetrofitServices()
    WebGraph.install()
    androidx.work.WorkManager.register(HanimeDownloadWorker::class) { c, p -> HanimeDownloadWorker(c, p) }
    androidx.work.WorkManager.register(HUpdateWorker::class) { c, p -> HUpdateWorker(c, p) }
    Activities.register(MainActivity::class) { MainActivity().also { it.appSession = WebGraph.AppSession; it.notificationCenter = WebGraph.NotificationCenter } }
    Activities.register(LoginActivity::class, ::LoginActivity)
    Activities.register(CloudflareActivity::class, ::CloudflareActivity)
    Activities.register(ManualInputCookiesActivity::class, ::ManualInputCookiesActivity)

    val app = HanimeApplication()
    application = app
    app.attach(RootContext())
    HInitializer().create(app)
    AppDataStore.awaitReady()
    app.onCreate()
    runCatching { Journal.replay() }

    Activities.install({ Activities.create(MainActivity::class) }, launchIntent())
    // 字体已随包带上；Compose 自带的补字下载会直连 Google，遇到补不上的字还会无限重下
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        val resolver = LocalFontFamilyResolver.current
        LaunchedEffect(Unit) { Fonts.install(resolver); Splash.start(); AndroidRes.prefetchBitmaps(); Fonts.loadRest(resolver) }
        if (Fonts.ready) Activities.Host()
    }
}

/** `?v=影片代码` 或 `?u=站点链接` 等价于从外部应用打开链接。 */
private fun launchIntent(): Intent {
    val q = window.location.search.removePrefix("?").split('&').filter { '=' in it }.associate { it.substringBefore('=') to Uri.decode(it.substringAfter('=')) }
    val link = q["u"] ?: q["v"]?.let { com.yenaly.han1meviewer.constant.HANIME_BASE_URL + "watch?v=" + it }
    window.history.replaceState(null, "", window.location.pathname)
    return Intent(Intent.ACTION_MAIN).apply { if (link != null) { action = Intent.ACTION_VIEW; data = Uri.parse(link) } }
}

private fun bootFailed(s: String): Unit = js("hweb.bootFailed(s)")
