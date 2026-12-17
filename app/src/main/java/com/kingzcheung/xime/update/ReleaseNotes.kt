package com.kingzcheung.xime.update

import android.content.Context
import com.kingzcheung.xime.BuildConfig

data class ReleaseNote(val version: String, val markdown: String)

/**
 * 关于 > 版本更新 > 更新内容。
 *
 * 说明来自打包时由 prepareReleaseNotes 复制进 assets/release-notes/ 的各版本文档，不联网。
 */
object ReleaseNotes {
    const val ASSET_DIR = "release-notes"
    private const val PREFS = "release_notes"
    /** 最近一次打开更新内容页看过的版本名（用于自动展开新版本日志）。 */
    private const val KEY_SEEN = "seen_version"

    private val fileName = Regex("""^(V\d+\.\d+(?:\.\d+)?)\.md$""")

    fun versionOf(name: String): String? = fileName.matchEntire(name)?.groupValues?.get(1)

    /** 新的在前。 */
    fun sortNewestFirst(notes: List<ReleaseNote>): List<ReleaseNote> =
        notes.sortedWith { a, b -> AppUpdateCatalog.compareVersions(b.version, a.version) }

    /** 打开页面时要展开的版本：上次看过之后、到现在这一版为止的；没有记录时只展开现在这一版。 */
    fun expandedVersions(versions: List<String>, current: String, seen: String?): Set<String> {
        val upToCurrent = versions.filter { AppUpdateCatalog.compareVersions(it, current) <= 0 }
        val newer = if (seen == null) emptyList() else upToCurrent.filter { AppUpdateCatalog.isNewer(it, seen) }
        return (newer.ifEmpty { upToCurrent.filter { AppUpdateCatalog.compareVersions(it, current) == 0 } }).toSet()
    }

    fun load(context: Context): List<ReleaseNote> = runCatching {
        val assets = context.assets
        assets.list(ASSET_DIR).orEmpty().mapNotNull { name ->
            val version = versionOf(name) ?: return@mapNotNull null
            val text = runCatching { assets.open("$ASSET_DIR/$name").bufferedReader().use { it.readText() } }.getOrNull()
            text?.takeIf { it.isNotBlank() }?.let { ReleaseNote(version, it) }
        }.let(::sortNewestFirst)
    }.getOrDefault(emptyList())

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun seenVersion(context: Context): String? = prefs(context).getString(KEY_SEEN, null)

    fun markSeen(context: Context, version: String = BuildConfig.VERSION_NAME) {
        prefs(context).edit().putString(KEY_SEEN, version).apply()
    }
}
