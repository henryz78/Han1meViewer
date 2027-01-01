/** 与 Android 原码的全部差异都登记在这里。 */
object WebPort {
    /** 不搬运、由 src/wasmJsMain 提供 web 实现的文件（以 / 结尾表示目录）。 */
    val replaced = listOf(
        "app/HanimeApplication.kt",
        "app/HInitializer.kt",
        "logic/dao/CheckInRecordDatabase.kt",
        "logic/dao/DownloadDatabase.kt",
        "logic/dao/HistoryDatabase.kt",
        "logic/dao/MiscellanyDatabase.kt",
        "logic/network/interceptor/SpeedLimitResponseBody.kt",
        "logic/crash/ExitInfoReader.kt",
        "ui/player/kernel/ExoPlayerKernel.kt",
        "ui/player/kernel/MpvKernel.kt",
        "ui/player/surface/PlayerSurface.kt",
        "ui/navigation/PredictiveBackSanitizer.kt",
        "ui/widget/CheckInWidgetProvider.kt",
    )

    private const val INTERCEPT = "override fun intercept(chain: Interceptor.Chain)"
    private const val SUSPEND_INTERCEPT = "override suspend fun intercept(chain: Interceptor.Chain)"
    private fun interceptor(path: String) = "logic/network/$path" to listOf(INTERCEPT to SUSPEND_INTERCEPT)

    /** 机械补丁：浏览器单线程不能阻塞，凡是「同步等网络 / 等磁盘」的地方改成挂起。 */
    val patches: Map<String, List<Pair<String, String>>> = mapOf(
        interceptor("SiteRotationMonitor.kt"),
        // 一个页面会同时发几个请求：只弹一个验证页，其余请求等它结束再重试；没验证就退出时也要放行，否则一直转圈
        "logic/network/interceptor/CloudflareInterceptor.kt" to listOf(
            INTERCEPT to SUSPEND_INTERCEPT,
            "response.close()\n" to "response.close()\n            if (web.CloudflareGate.join()) return chain.proceed(request)\n",
            "latch.countDown()\n" to "latch.countDown()\n                web.CloudflareGate.done()\n",
        ),
        interceptor("interceptor/GetchuInterceptor.kt"),
        interceptor("interceptor/MediaRefererInterceptor.kt"),
        interceptor("interceptor/SpeedLimitInterceptor.kt"),
        interceptor("interceptor/UrlLoggingInterceptor.kt"),
        interceptor("interceptor/UserAgentInterceptor.kt"),
        "logic/network/HDns.kt" to listOf(
            "override fun lookup(" to "override suspend fun lookup(",
            "private fun lookupByDoH(" to "private suspend fun lookupByDoH(",
            "fun lookupByDoHOnly(" to "suspend fun lookupByDoHOnly(",
            "fun getCDNList(" to "suspend fun getCDNList(",
        ),
        "logic/network/GitHubDns.kt" to listOf("override fun lookup(" to "override suspend fun lookup("),
        "ui/settings/viewmodel/NetworkSettingsViewModel.kt" to listOf(
            "private fun measureDelay(" to "private suspend fun measureDelay(",
            "private fun probeCustomMirrorSite(" to "private suspend fun probeCustomMirrorSite(",
            "private fun testCustomMirrorWatchUrl(" to "private suspend fun testCustomMirrorWatchUrl(",
        ),
        // 网页端靠粘贴 Cookie 登录：先丢掉内存里的访客会话，否则它的优先级更高，新会话永远不生效
        "logic/session/SessionActions.kt" to listOf(
            "fun login(cookies: String) {\n" to "fun login(cookies: String) {\n    HCookieJar.cookieMap.clear()\n",
        ),
        // 关闭标签页时来不及写库：先同步备份进度
        "ui/video/screen/VideoRouteHostScreen.kt" to listOf(
            "val progress = controller.currentPositionMs\n                    scope.launch {\n                        DatabaseRepo.WatchHistory.updateProgress(route.videoCode, progress)\n" to
                "val progress = controller.currentPositionMs\n                    web.Journal.put(route.videoCode, progress)\n                    scope.launch {\n                        DatabaseRepo.WatchHistory.updateProgress(route.videoCode, progress)\n                        web.Journal.done(route.videoCode, progress)\n",
        ),
        // 视频是大文件：异步整块复制；任一文件复制失败时保留原文件夹，避免丢失下载
        "util/file/SafFileManager.kt" to listOf(
            """file.inputStream().use { input ->
                                context.contentResolver.openOutputStream(newFile.uri)
                                    ?.use { output ->
                                        input.copyTo(output)
                                    }
                            }""" to "web.Vfs.copyTo(file, newFile.uri)",
            "Log.e(\"Migrate\", \"复制文件出错: \${file.name}\", e)" to "Log.e(\"Migrate\", \"复制文件出错: \${file.name}\", e); newFile.delete(); keep = true",
            "folder.deleteRecursively()\n" to "if (!keep) folder.deleteRecursively()\n",
            "            // 检查目标文件夹是否已存在\n" to "            var keep = false\n            // 检查目标文件夹是否已存在\n",
        ),
        "worker/HanimeDownloadWorker.kt" to listOf(
            "bodyStream.read(buffer)" to "bodyStream.readSuspend(buffer)",
            "ByteArray(DEFAULT_BUFFER_SIZE)" to "ByteArray(256 * 1024)",
            // 标签页可能在数据落盘前被关掉：断点以真正写进磁盘的长度为准
            "if (needRange) raf.seek(downloadedLength)" to "if (needRange) { downloadedLength = raf.durable(downloadedLength); raf.seek(downloadedLength) }",
        ),
        // Room 3 的 @Relation 改为数组参数
        "logic/entity/download/VideoWithCategories.kt" to listOf(
            "parentColumn = \"id\"" to "parentColumns = [\"id\"]", "entityColumn = \"id\"" to "entityColumns = [\"id\"]",
            "parentColumn = \"videoId\"" to "parentColumns = [\"videoId\"]", "entityColumn = \"categoryId\"" to "entityColumns = [\"categoryId\"]",
        ),
        // 网页没有「进程死亡后恢复」，且依赖反射的 NavKeySerializer 只有 Android 有
        "ui/navigation/Nav3Navigator.kt" to listOf(
            "import androidx.navigation3.runtime.serialization.NavKeySerializer\n" to "",
            "rememberSerializable(" to "remember(",
            "        serializer = MutableStateSerializer(NavKeySerializer()),\n" to "",
        ),
        "ui/component/feedback/GlobalToast.kt" to listOf(
            """    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
        ),
    ) {""" to "    web.ToastWindow {",
        ),
        "ui/main/MainActivityContent.kt" to listOf("        GlobalDialogHost()\n" to "        GlobalDialogHost()\n        web.EmailCheckDialog()\n"),
        "logic/state/PageStateCache.kt" to listOf("LinkedHashMap<K, V>(16, 0.75f, true)" to "LruMap<K, V>()"),
        "util/file/Files.kt" to listOf("read(buffer)" to "readSuspend(buffer)"),
        // 原规则能匹配空串，会在每个字符之间插入空链接，把表情拆成两半显示成乱码
        "logic/model/Announcement.kt" to listOf("%&=#]*)?\".toRegex()" to "%&=#]*)\".toRegex()"),
        "logic/network/HUpdater.kt" to listOf("zip.nextEntry" to "zip.nextEntry()"),
        // 站点给出了拒绝原因（如邮箱未验证不能评论）时照实显示，不再一律提示影片不存在
        "logic/NetworkRepo.kt" to listOf(
            "throw HanimeNotFoundException(getString(R.string.video_might_not_exist)) // 主要出現在影片界面，當你v數不大時會報403" to
                "throw runCatching { JSONObject(body).optString(\"message\") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::IllegalStateException) ?: HanimeNotFoundException(getString(R.string.video_might_not_exist))",
            // 因邮箱未验证被拒时，先弹窗验证再重发
            "permittedSuccessCode: IntArray? = null,\n        action: (String) -> PageState<T>,\n    ) = flow {\n        val requestResult = request.invoke()" to
                "permittedSuccessCode: IntArray? = null,\n        action: (String) -> PageState<T>,\n    ) = flow {\n        val requestResult = web.EmailCheck.guard(request)",
        ),
        // 站点改完资料后跳回来源页；不带 Referer 会跳到别的页面，成功被误报成失败，错误也读不到
        "logic/network/service/HanimeMyListService.kt" to listOf(
            "@Field(\"name\") name: String,\n" to "@Field(\"name\") name: String,\n        @Header(\"Referer\") referer: String = \"\${com.yenaly.han1meviewer.logic.prefs.Preferences.baseUrl}user/\$userId/edit\",\n",
            "@Field(\"password_new_confirm\") newPasswordConfirm: String,\n" to "@Field(\"password_new_confirm\") newPasswordConfirm: String,\n        @Header(\"Referer\") referer: String = \"\${com.yenaly.han1meviewer.logic.prefs.Preferences.baseUrl}user/\$userId/edit\",\n",
            "@Part photo: MultipartBody.Part,\n" to "@Part photo: MultipartBody.Part,\n        @Header(\"Referer\") referer: String = \"\${com.yenaly.han1meviewer.logic.prefs.Preferences.baseUrl}user/\$userId/edit\",\n",
        ),
        // 站点现在把表单结果都放在 #error 里（成功的也是），认不出错误就会误报成功
        "logic/Parser.kt" to listOf("            \".alert-danger\",\n" to "            \"#error:not(:contains(成功))\",\n            \".alert-danger\",\n"),
        // cf_clearance 与 UA 绑定，请求必须使用当前浏览器自己的 UA
        "constant/Constants.kt" to listOf("const val USER_AGENT =" to "val USER_AGENT: String get() = web.userAgent()\nprivate const val ANDROID_USER_AGENT ="),
        "ui/activity/CloudflareActivity.kt" to listOf(
            "super.onDestroy()\n" to "super.onDestroy()\n        onFinished?.invoke()\n        onFinished = null\n",
            "view: WebView?,\n                    request: WebResourceRequest?," to "view: WebView,\n                    request: WebResourceRequest,",
        ),
    )
}
