package com.kingzcheung.xime.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 一个已公开的 Android 正式版（来自 GitHub Releases）。 */
data class AppRelease(
    val version: String,
    val tag: String,
    val pageUrl: String,
    /** 这台设备该装的安装包（同版本类型、同架构）；发布里没有时为 null，只能去发布页。 */
    val asset: AppReleaseAsset?,
    /** GitHub Releases 发布说明正文（Markdown 原文，空字符串表示无说明）。 */
    val releaseNotes: String = "",
)

data class AppReleaseAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String?,
    /** [url] 下不动时依次换的线路；只在有 sha256 时使用，下载后照样校验。 */
    val mirrors: List<String> = emptyList(),
)

/** Gitee 列表里筛出的最新 Android 正式版，以及同发行版下 `SHA256SUMS.txt` 的官方校验地址（若有）。 */
data class GiteeReleaseCandidate(
    val release: AppRelease,
    val sha256SumsUrl: String?,
)

/**
 * 不需要自己的服务器：优先查国内可达的 Gitee Releases，失败或未同步时降级到 GitHub Releases（REST API → 网页版）。
 * 同一个仓库里还有 Windows 版（windows-日期）和模型（models）的发布，只认 x.y / x.y.z 标签；草稿和预发布不算。
 */
object AppUpdateCatalog {
    const val RELEASES_API = "https://api.github.com/repos/onlyjco/CJIME/releases?per_page=30"
    const val RELEASES_PAGE = "https://github.com/onlyjco/CJIME/releases"
    const val RELEASES_LATEST_PAGE = "$RELEASES_PAGE/latest"
    const val GITEE_RELEASES_API = "https://gitee.com/api/v5/repos/onlyjco/cjime/releases?per_page=30&direction=desc"
    const val GITEE_RELEASES_PAGE = "https://gitee.com/onlyjco/cjime/releases"
    const val SHA256SUMS_NAME = "SHA256SUMS.txt"

    private val GITHUB_REDIRECT_HOSTS = setOf("github.com", "release-assets.githubusercontent.com")
    private val GITEE_REDIRECT_HOSTS = setOf("gitee.com", "foruda.gitee.com")

    fun releasesPage(domestic: Boolean = false): String = if (domestic) GITEE_RELEASES_PAGE else RELEASES_PAGE

    fun releaseTagPage(tag: String): String = "$RELEASES_PAGE/tag/$tag"

    fun giteeReleaseTagPage(tag: String): String = "$GITEE_RELEASES_PAGE/tag/$tag"

    fun expandedAssetsUrl(tag: String): String = "$RELEASES_PAGE/expanded_assets/$tag"

    fun githubAssetUrl(tag: String, name: String) = "https://github.com/onlyjco/CJIME/releases/download/$tag/$name"

    fun giteeAssetUrl(tag: String, name: String) = "$GITEE_RELEASES_PAGE/download/$tag/$name"

    fun isValidGitHubAssetUrl(url: String, tag: String, name: String): Boolean =
        versionOfTag(tag) != null && apkName.matches(name) && url == githubAssetUrl(tag, name)

    fun isValidGiteeAssetUrl(url: String, tag: String, name: String): Boolean =
        versionOfTag(tag) != null && apkName.matches(name) && url == giteeAssetUrl(tag, name)

    fun isValidGiteeAuxAssetUrl(url: String, tag: String, name: String): Boolean =
        versionOfTag(tag) != null && name == SHA256SUMS_NAME && url == giteeAssetUrl(tag, name)

    /** APK 初始下载地址白名单：仅允许本仓库 GitHub / Gitee Release 的 HTTPS 精确路径。 */
    fun isValidAssetDownloadUrl(url: String, tag: String, name: String): Boolean =
        isValidGitHubAssetUrl(url, tag, name) || isValidGiteeAssetUrl(url, tag, name)

    /** 按初始下载地址隔离允许跳转的域名，防止跨源重定向。 */
    fun allowedAssetRedirectHosts(initialUrl: String, tag: String, name: String): Set<String> = when {
        isValidGitHubAssetUrl(initialUrl, tag, name) -> GITHUB_REDIRECT_HOSTS
        isValidGiteeAssetUrl(initialUrl, tag, name) || isValidGiteeAuxAssetUrl(initialUrl, tag, name) -> GITEE_REDIRECT_HOSTS
        else -> emptySet()
    }

    /**
     * F-Droid 和用它仓库的客户端。从这些商店装的包由商店推送更新：F-Droid 收录规则不许应用绕过商店自己下载安装新版，
     * 应用里就不查也不下。
     */
    private val STORE_INSTALLERS = setOf(
        "org.fdroid.fdroid",
        "org.fdroid.basic",
        "org.fdroid.fdroid.privileged",
        "com.looker.droidify",
        "com.machiav3lli.fdroid",
    )

    fun isStoreInstaller(installer: String?): Boolean = installer in STORE_INSTALLERS

    private val androidTag = Regex("""^[Vv]?(\d+\.\d+(?:\.\d+)?)$""")
    private val apkName = Regex("""^CJIME-[Vv]?\d+(?:\.\d+)*(-full)?-(.+)\.apk$""")
    private val releaseTagInPath = Regex("""/releases/tag/([^/?#"'<>]+)""")
    private val assetHrefPattern = Regex("""href=["'](/onlyjco/CJIME/releases/download/[^"']+/([^/"']+))["']""")
    private val sha256Pattern = Regex("""sha256:([0-9a-fA-F]{64})""")
    private val json = Json { ignoreUnknownKeys = true }

    fun versionOfTag(tag: String): String? = androidTag.find(tag.trim())?.groupValues?.get(1)

    /** 从 `/releases/latest` 重定向后的最终地址里提取 tag（如 `.../releases/tag/V1.4` → `V1.4`）。 */
    fun tagFromReleaseUrl(url: String): String? = releaseTagInPath.find(url)?.groupValues?.get(1)

    /** 从 GitHub Releases 列表页 HTML 里找出版本号最大的 Android 正式版 tag。 */
    fun latestAndroidTagFromReleasesHtml(html: String): String? =
        releaseTagInPath.findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .mapNotNull { tag -> versionOfTag(tag)?.let { version -> tag to version } }
            .maxWithOrNull { a, b -> compareVersions(a.second, b.second) }
            ?.first

    /** 解析 GitHub 网页版 `/releases/expanded_assets/<tag>` 返回的资产片段，不消耗 REST API 配额。 */
    fun parseExpandedAssets(tag: String, html: String, full: Boolean, abis: List<String>): AppRelease? {
        val version = versionOfTag(tag) ?: return null
        val assets = html.split(Regex("""<li\b"""))
            .drop(1)
            .mapNotNull { chunk ->
                val hrefMatch = assetHrefPattern.find(chunk) ?: return@mapNotNull null
                val name = hrefMatch.groupValues[2]
                val match = apkName.find(name) ?: return@mapNotNull null
                if ((match.groupValues[1] == "-full") != full) return@mapNotNull null
                val url = "https://github.com${hrefMatch.groupValues[1]}"
                val sha = sha256Pattern.find(chunk)?.groupValues?.get(1)?.lowercase()
                val mirrors = if (sha != null) listOf(giteeAssetUrl(tag, name)) else emptyList()
                match.groupValues[2] to AppReleaseAsset(name, url, 0L, sha, mirrors)
            }
        val chosen = (abis + "universal").firstNotNullOfOrNull { abi -> assets.firstOrNull { it.first == abi }?.second }
        return AppRelease(version, tag, releaseTagPage(tag), chosen)
    }

    fun parseVersion(text: String): List<Int> =
        Regex("""^[Vv]?(\d+(?:\.\d+)*)""").find(text.trim())?.groupValues?.get(1)
            ?.split('.')?.map { it.toIntOrNull() ?: 0 } ?: emptyList()

    fun compareVersions(a: String, b: String): Int {
        val x = parseVersion(a)
        val y = parseVersion(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val diff = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean =
        parseVersion(candidate).isNotEmpty() && compareVersions(candidate, current) > 0

    /**
     * 发布列表里版本号最大的 Android 正式版。[full] 是否完整版（内置模型），[abis] 设备支持的架构，按偏好排序；
     * 安装包按这两项挑，找不到时退到 universal，再没有就只给发布页。
     */
    fun latest(releasesJson: String, full: Boolean, abis: List<String>): AppRelease? {
        val releases = json.parseToJsonElement(releasesJson) as? JsonArray ?: return null
        return releases.mapNotNull { (it as? JsonObject)?.let { release -> parseRelease(release, full, abis) } }
            .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }

    /** Gitee 发布列表里版本号最大的 Android 正式版（不含源码 zip/tar）；sha256 另从同版本 `SHA256SUMS.txt` 拉取核对。 */
    fun latestGitee(releasesJson: String, full: Boolean, abis: List<String>): GiteeReleaseCandidate? {
        val releases = runCatching { json.parseToJsonElement(releasesJson) as? JsonArray }.getOrNull() ?: return null
        return releases.mapNotNull { (it as? JsonObject)?.let { release -> parseGiteeRelease(release, full, abis) } }
            .maxWithOrNull { a, b -> compareVersions(a.release.version, b.release.version) }
    }

    private fun parseGiteeRelease(release: JsonObject, full: Boolean, abis: List<String>): GiteeReleaseCandidate? {
        if (release.flag("draft") || release.flag("prerelease")) return null
        val tag = release.text("tag_name") ?: return null
        val version = androidTag.find(tag)?.groupValues?.get(1) ?: return null
        val rawAssets = runCatching { release["assets"]?.jsonArray }.getOrNull().orEmpty()
            .mapNotNull { it as? JsonObject }
        var sha256SumsUrl: String? = null
        val apkAssets = rawAssets.mapNotNull { asset ->
            val name = asset.text("name") ?: return@mapNotNull null
            val url = asset.text("browser_download_url") ?: return@mapNotNull null
            if (name == SHA256SUMS_NAME && isValidGiteeAuxAssetUrl(url, tag, name)) {
                sha256SumsUrl = url
                return@mapNotNull null
            }
            val match = apkName.find(name) ?: return@mapNotNull null
            if ((match.groupValues[1] == "-full") != full) return@mapNotNull null
            if (!isValidGiteeAssetUrl(url, tag, name)) return@mapNotNull null
            match.groupValues[2] to AppReleaseAsset(name, url, 0L, sha256 = null)
        }
        val chosen = (abis + "universal").firstNotNullOfOrNull { abi -> apkAssets.firstOrNull { it.first == abi }?.second }
        val notes = release.text("body").orEmpty().trim()
        return GiteeReleaseCandidate(
            release = AppRelease(version, tag, giteeReleaseTagPage(tag), chosen, notes),
            sha256SumsUrl = sha256SumsUrl,
        )
    }

    /** 解析标准 `sha256sum` 输出（`<64hex>  <文件名>` 或 `<64hex> *<文件名>`）。 */
    fun parseSha256Sums(content: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val linePattern = Regex("""^([0-9a-fA-F]{64})\s+\*?(\S+)\s*$""")
        content.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val match = linePattern.matchEntire(line) ?: return@forEach
            val fileName = match.groupValues[2].substringAfterLast('/').substringAfterLast('\\')
            out[fileName] = match.groupValues[1].lowercase()
        }
        return out
    }

    private fun parseRelease(release: JsonObject, full: Boolean, abis: List<String>): AppRelease? {
        if (release.flag("draft") || release.flag("prerelease")) return null
        val tag = release.text("tag_name") ?: return null
        val version = androidTag.find(tag)?.groupValues?.get(1) ?: return null
        val page = release.text("html_url") ?: "$RELEASES_PAGE/tag/$tag"
        val assets = runCatching { release["assets"]?.jsonArray }.getOrNull().orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { asset ->
                val name = asset.text("name") ?: return@mapNotNull null
                val match = apkName.find(name) ?: return@mapNotNull null
                if ((match.groupValues[1] == "-full") != full) return@mapNotNull null
                val url = asset.text("browser_download_url")
                    ?.takeIf { isValidGitHubAssetUrl(it, tag, name) }
                    ?: return@mapNotNull null
                val sha = asset.text("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
                val mirrors = if (sha != null) listOf(giteeAssetUrl(tag, name)) else emptyList()
                match.groupValues[2] to AppReleaseAsset(name, url, asset.number("size") ?: 0L, sha, mirrors)
            }
        val chosen = (abis + "universal").firstNotNullOfOrNull { abi -> assets.firstOrNull { it.first == abi }?.second }
        val notes = release.text("body").orEmpty().trim()
        return AppRelease(version, tag, page, chosen, notes)
    }

    /** 从 GitHub 网页版发布页 HTML 提取 markdown-body 更新说明纯文本（供 API 限流兜底路径使用）。 */
    fun extractReleaseNotesFromHtml(html: String): String {
        val match = Regex("""<div[^>]*class=["'][^"']*markdown-body[^"']*["'][^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
            .find(html) ?: return ""
        val raw = match.groupValues[1]
            .replace(Regex("""<\s*br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</\s*(p|li|h[1-6]|div)\s*>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<\s*li[^>]*>""", RegexOption.IGNORE_CASE), "- ")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        return formatReleaseNotesForDisplay(raw)
    }

    /** 将 GitHub Release Markdown 说明整理为适合弹窗直接阅读的清晰段落。 */
    fun formatReleaseNotesForDisplay(markdown: String): String {
        if (markdown.isBlank()) return ""
        val cleanedLines = markdown.replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { line ->
                var s = line.trim()
                // 去掉常见 Markdown 标题井号、加粗和行内代码符号，保留可读层次
                s = s.replace(Regex("""^#{1,6}\s*"""), "")
                s = s.replace(Regex("""^[*+]\s+"""), "- ")
                s = s.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                s = s.replace(Regex("""__(.+?)__"""), "$1")
                s = s.replace("`", "")
                // Markdown 链接 [文本](url) 只保留可读文本
                s = s.replace(Regex("""\[([^]]+)]\([^)]+\)"""), "$1")
                s
            }
            .filterNot { it.startsWith("<!--") && it.endsWith("-->") }
            .toList()
        val out = mutableListOf<String>()
        var lastBlank = true
        for (line in cleanedLines) {
            if (line.isBlank()) {
                if (!lastBlank) out.add("")
                lastBlank = true
            } else {
                out.add(line)
                lastBlank = false
            }
        }
        return out.joinToString("\n").trim()
    }

    private fun JsonObject.text(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun JsonObject.flag(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: false

    private fun JsonObject.number(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

    /** 下载目录里留下的安装包名对应的版本；用来清掉已经装上的旧包。 */
    fun versionOfApk(fileName: String): String? =
        Regex("""^CJIME-[Vv]?(\d+(?:\.\d+)*)""").find(fileName)?.groupValues?.get(1)
}
