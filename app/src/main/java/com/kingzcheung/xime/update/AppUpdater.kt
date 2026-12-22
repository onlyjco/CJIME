package com.kingzcheung.xime.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    /** [latest] 是更新源上最新的正式版；没有任何正式版时为 null。 */
    data class UpToDate(val latest: String?) : AppUpdateState
    data class Available(val release: AppRelease) : AppUpdateState
    data class Downloading(val release: AppRelease, val downloaded: Long, val total: Long) : AppUpdateState
    data class ReadyToInstall(val release: AppRelease, val file: File) : AppUpdateState
    data class Failed(val message: String, val release: AppRelease?) : AppUpdateState
}

/**
 * 应用内检查更新：优先查国内可达的 Gitee Releases，失败或暂未同步时降级到 GitHub Releases（REST API → 网页版），
 * 下载同架构、同模型配置（是否内置模型）的安装包，核对 SHA-256 与签名后交给系统安装程序。
 * Android 不允许普通应用静默安装，每次都由用户在系统界面里点「安装」。自动检查默认打开（只查不下载），手动关过的保持关。
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val PREFS = "app_update"
    private const val KEY_AUTO = "auto_check"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_LATEST_VERSION = "latest_available_version"
    private const val KEY_LATEST_RELEASE_JSON = "latest_available_release_json"
    private const val KEY_SEEN_BADGE_VERSION = "seen_update_badge_version"
    private const val KEY_SHOWN_POPUP_VERSION = "shown_update_popup_version"
    private const val AUTO_INTERVAL_MS = 24L * 60 * 60 * 1000
    /** 下载前至少留出的余量，免得把存储塞满。 */
    private const val SPACE_MARGIN = 64L * 1024 * 1024

    /**
     * 老人版是单独打的包，换成公开包会丢掉老人版的界面，不给更新入口。
     * 从 F-Droid 装的也不给：更新走商店（[storeManaged]）。
     */
    val supported: Boolean get() = !BuildConfig.ELDER && !storeManaged

    /** 由 F-Droid 一类商店安装，见 [AppUpdateCatalog.isStoreInstaller]；进程启动时由 [init] 读一次。 */
    @Volatile
    var storeManaged: Boolean = false
        private set

    fun init(context: Context) {
        storeManaged = AppUpdateCatalog.isStoreInstaller(installerOf(context))
        restoreCachedRelease(context.applicationContext)
    }

    private fun saveCachedRelease(editor: android.content.SharedPreferences.Editor, release: AppRelease?) {
        if (release == null) {
            editor.remove(KEY_LATEST_VERSION).remove(KEY_LATEST_RELEASE_JSON)
            return
        }
        val json = org.json.JSONObject().apply {
            put("version", release.version)
            put("tag", release.tag)
            put("pageUrl", release.pageUrl)
            put("releaseNotes", release.releaseNotes)
            release.asset?.let { a ->
                put("asset", org.json.JSONObject().apply {
                    put("name", a.name)
                    put("url", a.url)
                    put("sizeBytes", a.sizeBytes)
                    if (a.sha256 != null) put("sha256", a.sha256)
                    put("mirrors", org.json.JSONArray(a.mirrors))
                })
            }
        }
        editor.putString(KEY_LATEST_VERSION, release.version)
            .putString(KEY_LATEST_RELEASE_JSON, json.toString())
    }

    private fun readCachedRelease(context: Context): AppRelease? {
        val raw = prefs(context).getString(KEY_LATEST_RELEASE_JSON, null) ?: return null
        return runCatching {
            val obj = org.json.JSONObject(raw)
            val version = obj.optString("version").takeIf { it.isNotBlank() } ?: return null
            val tag = obj.optString("tag").ifBlank { version }
            val pageUrl = obj.optString("pageUrl").ifBlank { AppUpdateCatalog.releaseTagPage(tag) }
            val notes = obj.optString("releaseNotes")
            val assetObj = obj.optJSONObject("asset")
            val asset = if (assetObj != null && !privateBuild) {
                val mirrorsArr = assetObj.optJSONArray("mirrors")
                val mirrors = buildList {
                    if (mirrorsArr != null) {
                        for (i in 0 until mirrorsArr.length()) {
                            mirrorsArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }
                val name = assetObj.optString("name")
                val url = assetObj.optString("url")
                val sha256 = assetObj.optString("sha256").takeIf { it.isNotBlank() }
                val giteeWithoutSha = AppUpdateCatalog.isValidGiteeAssetUrl(url, tag, name) && sha256 == null
                if (name.isNotBlank() && AppUpdateCatalog.isValidAssetDownloadUrl(url, tag, name) && !giteeWithoutSha) {
                    AppReleaseAsset(
                        name = name,
                        url = url,
                        sizeBytes = assetObj.optLong("sizeBytes", 0L),
                        sha256 = sha256,
                        // 旧缓存不再信任第三方镜像地址，仅保留本仓库官方 GitHub / Gitee 下载链接。
                        mirrors = mirrors.filter { AppUpdateCatalog.isValidAssetDownloadUrl(it, tag, name) },
                    )
                } else null
            } else null
            AppRelease(version = version, tag = tag, pageUrl = pageUrl, asset = asset, releaseNotes = notes)
        }.getOrNull()
    }

    private fun restoreCachedRelease(context: Context) {
        if (!supported) return
        val cached = readCachedRelease(context)
        if (cached != null && AppUpdateCatalog.isNewer(cached.version, BuildConfig.VERSION_NAME)) {
            if (_state.value == AppUpdateState.Idle) {
                _state.value = AppUpdateState.Available(cached)
            }
        } else {
            val p = prefs(context)
            val storedVer = p.getString(KEY_LATEST_VERSION, null)
            if (storedVer != null && !AppUpdateCatalog.isNewer(storedVer, BuildConfig.VERSION_NAME)) {
                p.edit().remove(KEY_LATEST_VERSION).remove(KEY_LATEST_RELEASE_JSON).apply()
            }
        }
    }

    private fun installerOf(context: Context): String? = try {
        val pm = context.packageManager
        if (com.kingzcheung.xime.platform.AndroidPlatform.installSource) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(context.packageName)
    } catch (_: Exception) {
        null
    }

    /** 自用版：只查不装，见 [fetchLatest]。 */
    val privateBuild: Boolean get() = BuildConfig.DEV_TOOLS

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state

    private val _badgeRevision = MutableStateFlow(0)
    val badgeRevision: StateFlow<Int> = _badgeRevision

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // 检查更新元数据用更短超时，主源不通时快速切换备用源。
    private val metadataClient = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // APK 与校验文件下载单独关闭自动跳转，逐跳校验 HTTPS 与同源官方域名。
    private val assetClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun executeAssetRequest(
        initialUrl: String,
        tag: String,
        name: String,
        httpClient: OkHttpClient = assetClient,
        buildRequest: (okhttp3.HttpUrl) -> Request,
    ): Response {
        val allowedHosts = AppUpdateCatalog.allowedAssetRedirectHosts(initialUrl, tag, name)
        if (allowedHosts.isEmpty()) {
            throw IOException("拒绝从非官方地址下载安装包")
        }
        var currentUrl = initialUrl.toHttpUrlOrNull() ?: throw IOException("下载地址无效")
        repeat(6) { hop ->
            val response = httpClient.newCall(buildRequest(currentUrl)).execute()
            if (response.code !in setOf(301, 302, 303, 307, 308)) return response
            val location = response.header("Location")
            response.close()
            if (location.isNullOrBlank() || hop == 5) throw IOException("下载重定向异常")
            val nextUrl = currentUrl.resolve(location) ?: throw IOException("下载重定向地址无效")
            val validRedirect = nextUrl.isHttps &&
                nextUrl.port == 443 &&
                nextUrl.username.isEmpty() &&
                nextUrl.password.isEmpty() &&
                nextUrl.host.lowercase() in allowedHosts
            if (!validRedirect) throw IOException("拒绝跳转到非官方下载域名")
            currentUrl = nextUrl
        }
        throw IOException("下载重定向次数过多")
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isAutoCheckEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO, enabled).apply()
        _badgeRevision.value++
        if (enabled) checkIfDue(context)
    }

    /** 键盘工具栏 CJ 徽章 / 设置红点：有未看过的更新版本且开启自动检查时返回 true。 */
    fun hasUnreadUpdateBadge(context: Context): Boolean {
        if (!supported || !isAutoCheckEnabled(context)) return false
        val p = prefs(context)
        val inMemory = when (val s = _state.value) {
            is AppUpdateState.Available -> s.release.version
            is AppUpdateState.Downloading -> s.release.version
            is AppUpdateState.ReadyToInstall -> s.release.version
            else -> null
        }
        val available = inMemory ?: p.getString(KEY_LATEST_VERSION, null) ?: return false
        if (!AppUpdateCatalog.isNewer(available, BuildConfig.VERSION_NAME)) return false
        val seen = p.getString(KEY_SEEN_BADGE_VERSION, null)
        return seen == null || AppUpdateCatalog.compareVersions(available, seen) > 0
    }

    /** 用户在设置里看到该版本更新提醒后立即消红，不强制升级才能消掉。 */
    fun markUpdateBadgeSeen(context: Context, version: String) {
        if (version.isBlank()) return
        val p = prefs(context)
        val prev = p.getString(KEY_SEEN_BADGE_VERSION, null)
        if (prev == null || AppUpdateCatalog.compareVersions(version, prev) > 0) {
            p.edit().putString(KEY_SEEN_BADGE_VERSION, version).apply()
            _badgeRevision.value++
        }
    }

    /** 该新版本在进入设置首页时是否还没弹过更新内容弹窗（每个版本号最多主动弹一次）。 */
    fun shouldShowUpdatePopup(context: Context, version: String): Boolean {
        if (!supported || !AppUpdateCatalog.isNewer(version, BuildConfig.VERSION_NAME)) return false
        val shown = prefs(context).getString(KEY_SHOWN_POPUP_VERSION, null)
        return shown == null || AppUpdateCatalog.compareVersions(version, shown) > 0
    }

    /** 记录该版本号弹窗已展示，并同步消掉键盘红标。 */
    fun markUpdatePopupShown(context: Context, version: String) {
        if (version.isBlank()) return
        val p = prefs(context)
        val editor = p.edit()
        val prevShown = p.getString(KEY_SHOWN_POPUP_VERSION, null)
        if (prevShown == null || AppUpdateCatalog.compareVersions(version, prevShown) > 0) {
            editor.putString(KEY_SHOWN_POPUP_VERSION, version)
        }
        val prevBadge = p.getString(KEY_SEEN_BADGE_VERSION, null)
        if (prevBadge == null || AppUpdateCatalog.compareVersions(version, prevBadge) > 0) {
            editor.putString(KEY_SEEN_BADGE_VERSION, version)
        }
        editor.apply()
        _badgeRevision.value++
    }

    /** 打开设置时调用：清掉已经装上的旧安装包；开了自动检查且离上次超过一天才去查。 */
    fun checkIfDue(context: Context) {
        val app = context.applicationContext
        scope.launch { cleanupInstalled(app) }
        if (!supported || !isAutoCheckEnabled(app)) return
        restoreCachedRelease(app)
        val last = prefs(app).getLong(KEY_LAST_CHECK, 0L)
        val elapsed = System.currentTimeMillis() - last
        val needsHydrate = _state.value == AppUpdateState.Idle && hasUnreadUpdateBadge(app)
        if (!needsHydrate && elapsed in 0 until AUTO_INTERVAL_MS) return
        check(app, manual = false)
    }

    /** 自动检查失败时不打扰，保持原状态；手动检查把失败原因显示出来。 */
    fun check(context: Context, manual: Boolean = true) {
        if (!supported || job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            if (manual) _state.value = AppUpdateState.Checking
            try {
                val latest = fetchLatest()
                val editor = prefs(app).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis())
                val isNewer = latest != null && AppUpdateCatalog.isNewer(latest.version, BuildConfig.VERSION_NAME)
                if (isNewer) {
                    saveCachedRelease(editor, latest)
                } else {
                    saveCachedRelease(editor, null)
                }
                editor.apply()
                _state.value = if (isNewer) {
                    AppUpdateState.Available(latest)
                } else {
                    AppUpdateState.UpToDate(latest?.version)
                }
                _badgeRevision.value++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLogger.w(TAG, "检查更新失败：${e.message}")
                if (manual) _state.value = AppUpdateState.Failed(failureText(e), null)
                else prefs(app).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            }
        }
    }

    /**
     * 检查最新正式版：国内环境优先 Gitee Releases API（含强制 SHA256SUMS.txt 校验），
     * Gitee 异常、为空或缺少校验文件时自动降级到 GitHub Releases（REST API → 网页版）。
     */
    private fun fetchLatest(): AppRelease? {
        var giteeError: Exception? = null
        var giteeFallback: AppRelease? = null
        try {
            val gitee = fetchFromGiteeApi()
            if (gitee != null) {
                val release = gitee.release
                if (privateBuild) return release.copy(asset = null)
                val asset = release.asset
                if (asset == null || !AppUpdateCatalog.isNewer(release.version, BuildConfig.VERSION_NAME)) {
                    // Gitee 同步滞后或缺附件时继续查 GitHub，避免被旧版本或空资产挡住新版发现。
                    giteeFallback = release
                } else {
                    val sha = gitee.sha256SumsUrl?.let { fetchSha256FromGitee(release.tag, it, asset.name) }
                    if (sha != null) {
                        val exactSize = fetchAssetContentLength(release.tag, asset.name, asset.url)
                        return release.copy(
                            asset = asset.copy(
                                sizeBytes = exactSize.takeIf { it > 0L } ?: asset.sizeBytes,
                                sha256 = sha,
                                mirrors = listOf(AppUpdateCatalog.githubAssetUrl(release.tag, asset.name)),
                            ),
                        )
                    }
                    FileLogger.w(TAG, "Gitee ${release.tag} 缺少 ${AppUpdateCatalog.SHA256SUMS_NAME} 校验信息，尝试 GitHub 兜底")
                    giteeFallback = release.copy(asset = null)
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            giteeError = e
            FileLogger.w(TAG, "Gitee API 查询失败（${e.message}），尝试 GitHub 兜底")
        }

        val github = try {
            fetchFromGitHub()
        } catch (ghError: Exception) {
            if (ghError is CancellationException) throw ghError
            if (giteeFallback != null) return giteeFallback
            throw giteeError ?: ghError
        }
        val chosen = when {
            github == null -> giteeFallback ?: return null
            giteeFallback == null -> github
            AppUpdateCatalog.compareVersions(github.version, giteeFallback.version) >= 0 -> github
            else -> giteeFallback
        }
        return if (privateBuild) chosen.copy(asset = null) else chosen
    }

    private fun fetchFromGiteeApi(): GiteeReleaseCandidate? {
        val builder = Request.Builder()
            .url(AppUpdateCatalog.GITEE_RELEASES_API)
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "application/json")
        metadataClient.newCall(builder.build()).execute().use { response ->
            if (response.code == 403 || response.code == 429) throw IOException("rate-limited")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return AppUpdateCatalog.latestGitee(response.body.string(), BuildConfig.BUNDLED_MODELS, Build.SUPPORTED_ABIS.toList())
        }
    }

    private fun fetchSha256FromGitee(tag: String, url: String, apkName: String): String? = runCatching {
        val shortClient = assetClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        executeAssetRequest(url, tag, AppUpdateCatalog.SHA256SUMS_NAME, httpClient = shortClient) { target ->
            Request.Builder()
                .url(target)
                .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
                .build()
        }.use { response ->
            if (!response.isSuccessful) return@runCatching null
            val bytes = response.body.source().let { src ->
                src.request(65_536L)
                src.buffer.readByteArray(src.buffer.size.coerceAtMost(65_536L))
            }
            AppUpdateCatalog.parseSha256Sums(bytes.toString(Charsets.UTF_8))[apkName]
        }
    }.getOrNull()

    private fun fetchFromGitHub(): AppRelease? = try {
        fetchFromGitHubApi()
    } catch (apiError: Exception) {
        if (apiError is CancellationException) throw apiError
        FileLogger.w(TAG, "GitHub API 查询失败（${apiError.message}），尝试网页版兜底")
        try {
            fetchFromGitHubWeb()
        } catch (webError: Exception) {
            if (webError is CancellationException) throw webError
            FileLogger.w(TAG, "GitHub 网页版兜底查询也失败：${webError.message}")
            throw webError
        }
    }

    private fun fetchFromGitHubApi(): AppRelease? {
        val builder = Request.Builder()
            .url(AppUpdateCatalog.RELEASES_API)
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        metadataClient.newCall(builder.build()).execute().use { response ->
            if (response.code == 403 || response.code == 429) throw IOException("rate-limited")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return AppUpdateCatalog.latest(response.body.string(), BuildConfig.BUNDLED_MODELS, Build.SUPPORTED_ABIS.toList())
        }
    }

    /** 不占 60 次/小时 REST API 配额的网页版兜底：先跟 `/releases/latest` 重定向拿 tag，再读 `expanded_assets`。 */
    private fun fetchFromGitHubWeb(): AppRelease? {
        val latestTag = fetchLatestAndroidTagFromWeb() ?: return null
        val assetsReq = Request.Builder()
            .url(AppUpdateCatalog.expandedAssetsUrl(latestTag))
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "text/html")
            .build()
        val html = metadataClient.newCall(assetsReq).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
        val release = AppUpdateCatalog.parseExpandedAssets(
            latestTag,
            html,
            BuildConfig.BUNDLED_MODELS,
            Build.SUPPORTED_ABIS.toList(),
        ) ?: return null
        val notes = fetchReleaseNotesFromWebPage(release.pageUrl)
        val withNotes = if (notes.isNotBlank()) release.copy(releaseNotes = notes) else release
        val asset = withNotes.asset ?: return withNotes
        val exactSize = fetchAssetContentLength(withNotes.tag, asset.name, asset.url)
        return if (exactSize > 0L) withNotes.copy(asset = asset.copy(sizeBytes = exactSize)) else withNotes
    }

    private fun fetchReleaseNotesFromWebPage(pageUrl: String): String = runCatching {
        val req = Request.Builder()
            .url(pageUrl)
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "text/html")
            .build()
        metadataClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) ""
            else AppUpdateCatalog.extractReleaseNotesFromHtml(response.body.string())
        }
    }.getOrDefault("")

    private fun fetchLatestAndroidTagFromWeb(): String? {
        val latestReq = Request.Builder()
            .url(AppUpdateCatalog.RELEASES_LATEST_PAGE)
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "text/html")
            .build()
        val redirectedTag = metadataClient.newCall(latestReq).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val finalUrl = response.request.url.toString()
            AppUpdateCatalog.tagFromReleaseUrl(finalUrl)?.takeIf { AppUpdateCatalog.versionOfTag(it) != null }
        }
        if (redirectedTag != null) return redirectedTag
        // 最新 Release 不是 Android 版本（例如刚发了 Windows 或模型）时，退回列表页找最新的 Android tag。
        val listReq = Request.Builder()
            .url(AppUpdateCatalog.RELEASES_PAGE)
            .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            .header("Accept", "text/html")
            .build()
        val listHtml = metadataClient.newCall(listReq).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
        return AppUpdateCatalog.latestAndroidTagFromReleasesHtml(listHtml)
    }

    private fun fetchAssetContentLength(tag: String, name: String, url: String): Long = runCatching {
        val shortClient = assetClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        executeAssetRequest(url, tag, name, httpClient = shortClient) { target ->
            Request.Builder()
                .url(target)
                .head()
                .header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
                .build()
        }.use { response ->
            if (!response.isSuccessful) 0L
            else response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
        }
    }.getOrDefault(0L)

    fun isMeteredNetwork(context: Context): Boolean = try {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        capabilities != null && !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } catch (_: Exception) { false }

    // 缓存目录：不进备份，空间紧张时系统可以清掉，大不了重新下载。
    private fun updatesDir(context: Context) = File(context.cacheDir, "updates")

    /** 下载安装包；断了再点会接着上次的进度下。 */
    fun download(context: Context, release: AppRelease) {
        val asset = release.asset ?: return
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            val dir = updatesDir(app).apply { mkdirs() }
            // 只留这一个版本的文件。
            dir.listFiles()?.filter { it.name != asset.name && it.name != asset.name + ".part" }?.forEach { it.delete() }
            val target = File(dir, asset.name)
            val partial = File(dir, asset.name + ".part")
            try {
                if (!(target.isFile && target.length() == asset.sizeBytes && digestMatches(target, asset.sha256))) {
                    target.delete()
                    val needed = asset.sizeBytes - partial.length().coerceAtMost(asset.sizeBytes) + SPACE_MARGIN
                    if (dir.usableSpace in 0 until needed) throw IOException("ENOSPC")
                    if (asset.sizeBytes > 0 && partial.length() > asset.sizeBytes) partial.delete()
                    fetchVerified(release, asset, partial)
                    if (!partial.renameTo(target)) throw IOException("无法保存安装包")
                }
                verifyApk(app, target)?.let { problem ->
                    target.delete()
                    _state.value = AppUpdateState.Failed(problem, release)
                    return@launch
                }
                _state.value = AppUpdateState.ReadyToInstall(release, target)
            } catch (e: CancellationException) {
                _state.value = AppUpdateState.Available(release)
                throw e
            } catch (e: Exception) {
                FileLogger.w(TAG, "下载更新失败：${e.message}")
                _state.value = AppUpdateState.Failed(failureText(e), release)
            }
        }
    }

    fun cancelDownload() {
        val current = _state.value
        job?.cancel()
        if (current is AppUpdateState.Downloading) _state.value = AppUpdateState.Available(current.release)
    }

    /**
     * 先用 [AppReleaseAsset.url]，下不动或校验不过再换备用线路。两边是同一个文件，换线路时接着已下的部分续传；
     * 没有 sha256 时不换线路，免得拼进别处的内容。
     */
    private suspend fun fetchVerified(release: AppRelease, asset: AppReleaseAsset, partial: File) {
        val urls = listOf(asset.url) + if (asset.sha256.isNullOrBlank()) emptyList() else asset.mirrors
        var firstError: Exception? = null
        for (url in urls) {
            try {
                // 上次已下完但没校验完时不再请求（越界续传会得到 416）。
                if (asset.sizeBytes <= 0 || partial.length() < asset.sizeBytes) fetchApk(release, asset, url, partial)
                if (asset.sizeBytes > 0 && partial.length() != asset.sizeBytes) throw IOException("不完整")
                if (!digestMatches(partial, asset.sha256)) {
                    partial.delete()
                    throw IOException("校验失败")
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                FileLogger.w(TAG, "从 $url 下载失败：${e.message}")
                if (firstError == null) firstError = e
                if (partial.length() > asset.sizeBytes && asset.sizeBytes > 0) partial.delete()
            }
        }
        throw firstError ?: IOException("没有下载地址")
    }

    private suspend fun fetchApk(release: AppRelease, asset: AppReleaseAsset, url: String, partial: File) {
        val offset = if (partial.isFile) partial.length() else 0L
        executeAssetRequest(url, release.tag, asset.name) { target ->
            val builder = Request.Builder().url(target).header("User-Agent", "CJIME/${BuildConfig.VERSION_NAME}")
            if (offset > 0) builder.header("Range", "bytes=$offset-")
            builder.build()
        }.use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            // 服务器不认续传时从头下。
            val append = offset > 0 && response.code == 206
            var downloaded = if (append) offset else 0L
            val total = asset.sizeBytes.takeIf { it > 0 } ?: (response.body.contentLength().takeIf { it > 0 }?.plus(downloaded) ?: -1L)
            _state.value = AppUpdateState.Downloading(release, downloaded, total)
            var lastReport = 0L
            response.body.byteStream().use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 200) {
                            lastReport = now
                            _state.value = AppUpdateState.Downloading(release, downloaded, total)
                        }
                    }
                }
            }
        }
    }

    private fun digestMatches(file: File, sha256: String?): Boolean {
        if (sha256.isNullOrBlank()) return true
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha256.lowercase()
    }

    /** 装之前先自己看一遍：是 CJ输入法、比现在的新、签名一致；否则系统安装程序只会报一句看不懂的冲突。 */
    private fun verifyApk(context: Context, apk: File): String? {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "下载的安装包打不开，请重新下载"
        if (archive.packageName != context.packageName) return "下载的文件不是 CJ输入法 安装包"
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (archive.longVersionCode <= installed.longVersionCode) return "下载的安装包不比现在装的新，不用更新"
        val newSigners = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val oldSigners = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        // 个别系统读不出安装包的签名时交给系统安装程序把关。
        if (!newSigners.isNullOrEmpty() && !oldSigners.isNullOrEmpty() && newSigners != oldSigners) {
            return "安装包的签名和现在装的不一样，不能覆盖安装"
        }
        return null
    }

    /**
     * 交给系统安装程序。还没允许「安装未知应用」时先打开那一页，返回 false；用户允许后回来再点一次。
     */
    fun install(context: Context, file: File): Boolean {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            _state.value = AppUpdateState.Failed("找不到系统安装程序", (_state.value as? AppUpdateState.ReadyToInstall)?.release)
            false
        }
    }

    /** 装上新版后，下载目录里不比现在新的安装包都删掉。 */
    private fun cleanupInstalled(context: Context) {
        updatesDir(context).listFiles()?.forEach { file ->
            val version = AppUpdateCatalog.versionOfApk(file.name)
            if (version == null || AppUpdateCatalog.compareVersions(version, BuildConfig.VERSION_NAME) <= 0) file.delete()
        }
    }

    private fun failureText(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val text = chain.mapNotNull { it.message }.joinToString(" ")
        return when {
            chain.any { it is java.net.UnknownHostException || it is java.net.ConnectException ||
                it is java.net.SocketTimeoutException || it is javax.net.ssl.SSLException } ->
                "连不上 Gitee 或 GitHub，请检查网络后重试，或在发布页下载"
            "rate-limited" in text -> "更新服务器暂时限制了查询次数，过一会儿再试"
            "ENOSPC" in text || "No space left" in text -> "存储空间不够，清理一些空间后重试"
            "校验失败" in text || "不完整" in text -> "下载的安装包不完整，请重试"
            else -> "失败：${chain.firstNotNullOfOrNull { it.message } ?: "未知原因"}"
        }
    }
}
