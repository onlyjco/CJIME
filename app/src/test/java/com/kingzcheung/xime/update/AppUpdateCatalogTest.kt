package com.kingzcheung.xime.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCatalogTest {

    private fun asset(name: String, size: Long = 100, digest: String? = "sha256:ABCDEF", tag: String = "V1.1") =
        """{"name":"$name","size":$size,"browser_download_url":"https://github.com/onlyjco/CJIME/releases/download/$tag/$name"${digest?.let { ",\"digest\":\"$it\"" } ?: ""}}"""

    private fun release(tag: String, vararg assets: String, draft: Boolean = false, prerelease: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"html_url":"https://github.com/onlyjco/CJIME/releases/tag/$tag","assets":[${assets.joinToString(",")}]}"""

    // Same mix as the real list: a draft, a Windows release, the models release and older Android releases.
    private val releases = "[" + listOf(
        release("V1.2", asset("CJIME-V1.2-arm64-v8a.apk", tag = "V1.2"), asset("CJIME-V1.2-full-arm64-v8a.apk", tag = "V1.2"), draft = true),
        release("windows-2026.10.30", asset("CJIME-Windows-Setup-2026.10.30-258D9681.exe", tag = "windows-2026.10.30")),
        release("V1.1", asset("CJIME-V1.1-arm64-v8a.apk", 121031364, tag = "V1.1"), asset("CJIME-V1.1-full-arm64-v8a.apk", 708584112, tag = "V1.1")),
        release("models", asset("cyime_gloss-v12.tsv", tag = "models")),
        release("V1.0", asset("CJIME-V1.0-arm64-v8a.apk", tag = "V1.0"), asset("CJIME-V1.0-full-arm64-v8a.apk", tag = "V1.0")),
        release("V2.0", asset("CJIME-V2.0-arm64-v8a.apk", tag = "V2.0"), prerelease = true),
    ).joinToString(",") + "]"

    @Test
    fun picksNewestPublishedAndroidRelease() {
        val latest = AppUpdateCatalog.latest(releases, full = false, abis = listOf("arm64-v8a", "armeabi-v7a"))!!
        assertEquals("1.1", latest.version)
        assertEquals("CJIME-V1.1-arm64-v8a.apk", latest.asset!!.name)
        assertEquals(121031364L, latest.asset!!.sizeBytes)
        assertEquals("abcdef", latest.asset!!.sha256)
        assertEquals(listOf("https://gitee.com/onlyjco/cjime/releases/download/V1.1/CJIME-V1.1-arm64-v8a.apk"), latest.asset!!.mirrors)
        assertEquals("https://github.com/onlyjco/CJIME/releases/tag/V1.1", latest.pageUrl)
    }

    @Test
    fun fullEditionGetsFullApk() {
        val latest = AppUpdateCatalog.latest(releases, full = true, abis = listOf("arm64-v8a"))!!
        assertEquals("CJIME-V1.1-full-arm64-v8a.apk", latest.asset!!.name)
    }

    @Test
    fun noMatchingAbiLeavesOnlyThePage() {
        val latest = AppUpdateCatalog.latest(releases, full = false, abis = listOf("x86_64"))!!
        assertEquals("1.1", latest.version)
        assertNull(latest.asset)
    }

    @Test
    fun universalIsTheFallback() {
        val list = "[" + release("1.3.12", asset("CJIME-1.3.12-arm64-v8a.apk", tag = "1.3.12"), asset("CJIME-1.3.12-universal.apk", tag = "1.3.12")) + "]"
        assertEquals("CJIME-1.3.12-universal.apk", AppUpdateCatalog.latest(list, false, listOf("x86_64"))!!.asset!!.name)
    }

    @Test
    fun debugApksAreNotOffered() {
        val list = "[" + release("1.16.1", asset("CJIME-1.16.1-debug-arm64-v8a.apk", tag = "1.16.1")) + "]"
        assertNull(AppUpdateCatalog.latest(list, false, listOf("arm64-v8a"))!!.asset)
    }

    @Test
    fun missingDigestStillOffersTheApk() {
        val list = "[" + release("1.16.1", asset("CJIME-1.16.1-arm64-v8a.apk", digest = null, tag = "1.16.1")) + "]"
        val asset = AppUpdateCatalog.latest(list, false, listOf("arm64-v8a"))!!.asset!!
        assertNull(asset.sha256)
        assertTrue(asset.mirrors.isEmpty())
    }

    @Test
    fun rejectsUntrustedOrMismatchedAssetDownloadUrl() {
        val badHost = """[{"tag_name":"V1.9","draft":false,"prerelease":false,"assets":[{"name":"CJIME-V1.9-arm64-v8a.apk","size":10,"browser_download_url":"https://evil.example/CJIME-V1.9-arm64-v8a.apk"}]}]"""
        assertNull(AppUpdateCatalog.latest(badHost, false, listOf("arm64-v8a"))!!.asset)

        val badTag = """[{"tag_name":"V1.9","draft":false,"prerelease":false,"assets":[{"name":"CJIME-V1.9-arm64-v8a.apk","size":10,"browser_download_url":"https://github.com/onlyjco/CJIME/releases/download/V1.8/CJIME-V1.9-arm64-v8a.apk"}]}]"""
        assertNull(AppUpdateCatalog.latest(badTag, false, listOf("arm64-v8a"))!!.asset)

        val withQuery = "https://github.com/onlyjco/CJIME/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk?foo=bar"
        assertFalse(AppUpdateCatalog.isValidAssetDownloadUrl(withQuery, "V1.9", "CJIME-V1.9-arm64-v8a.apk"))
        assertTrue(AppUpdateCatalog.isValidAssetDownloadUrl("https://github.com/onlyjco/CJIME/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk", "V1.9", "CJIME-V1.9-arm64-v8a.apk"))
        assertTrue(AppUpdateCatalog.isValidAssetDownloadUrl("https://gitee.com/onlyjco/cjime/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk", "V1.9", "CJIME-V1.9-arm64-v8a.apk"))
        assertFalse(AppUpdateCatalog.isValidAssetDownloadUrl("https://gitee.com/onlyjco/cjime/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk?foo=bar", "V1.9", "CJIME-V1.9-arm64-v8a.apk"))
        assertEquals(
            setOf("github.com", "release-assets.githubusercontent.com"),
            AppUpdateCatalog.allowedAssetRedirectHosts("https://github.com/onlyjco/CJIME/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk", "V1.9", "CJIME-V1.9-arm64-v8a.apk"),
        )
        assertEquals(
            setOf("gitee.com", "foruda.gitee.com"),
            AppUpdateCatalog.allowedAssetRedirectHosts("https://gitee.com/onlyjco/cjime/releases/download/V1.9/CJIME-V1.9-arm64-v8a.apk", "V1.9", "CJIME-V1.9-arm64-v8a.apk"),
        )
        assertEquals(
            setOf("gitee.com", "foruda.gitee.com"),
            AppUpdateCatalog.allowedAssetRedirectHosts("https://gitee.com/onlyjco/cjime/releases/download/V1.9/SHA256SUMS.txt", "V1.9", "SHA256SUMS.txt"),
        )
        assertTrue(AppUpdateCatalog.allowedAssetRedirectHosts("https://evil.example/a.apk", "V1.9", "CJIME-V1.9-arm64-v8a.apk").isEmpty())
    }

    @Test
    fun noReleasesAtAll() {
        assertNull(AppUpdateCatalog.latest("[]", false, listOf("arm64-v8a")))
        assertNull(AppUpdateCatalog.latest("""{"message":"Not Found"}""", false, listOf("arm64-v8a")))
    }

    @Test
    fun versionsCompareNumerically() {
        assertTrue(AppUpdateCatalog.isNewer("1.14.156", "1.14.95"))
        assertTrue(AppUpdateCatalog.isNewer("1.15.0", "1.14.156"))
        assertFalse(AppUpdateCatalog.isNewer("1.14.156", "1.15.10"))
        assertFalse(AppUpdateCatalog.isNewer("1.15.10", "1.15.10"))
        assertTrue(AppUpdateCatalog.isNewer("1.15.11", "1.15.10-nightly"))
        assertFalse(AppUpdateCatalog.isNewer("models", "1.0.0"))
    }

    @Test
    fun apkFileVersion() {
        assertEquals("1.0", AppUpdateCatalog.versionOfApk("CJIME-V1.0-full-arm64-v8a.apk"))
        assertEquals("1.1", AppUpdateCatalog.versionOfApk("CJIME-V1.1-arm64-v8a.apk.part"))
        assertNull(AppUpdateCatalog.versionOfApk("other.apk"))
    }

    @Test
    fun opensGiteeForDomesticAndGitHubOtherwise() {
        assertEquals(AppUpdateCatalog.GITEE_RELEASES_PAGE, AppUpdateCatalog.releasesPage(domestic = true))
        assertEquals(AppUpdateCatalog.RELEASES_PAGE, AppUpdateCatalog.releasesPage(domestic = false))
    }

    @Test
    fun parsesGiteeReleasesAndSha256Sums() {
        val giteeJson = """
            [
              {
                "tag_name": "CJIME",
                "prerelease": false,
                "body": "测试发行版",
                "assets": [
                  {"browser_download_url":"https://gitee.com/onlyjco/cjime/releases/download/CJIME/CJIME-V2.3.8-arm64-v8a.apk","name":"CJIME-V2.3.8-arm64-v8a.apk"}
                ]
              },
              {
                "tag_name": "V2.4.0",
                "prerelease": true,
                "body": "预发布",
                "assets": []
              },
              {
                "tag_name": "V2.3.9",
                "prerelease": false,
                "body": "正式版更新说明",
                "assets": [
                  {"browser_download_url":"https://gitee.com/onlyjco/cjime/releases/download/V2.3.9/CJIME-V2.3.9-arm64-v8a.apk","name":"CJIME-V2.3.9-arm64-v8a.apk"},
                  {"browser_download_url":"https://gitee.com/onlyjco/cjime/releases/download/V2.3.9/SHA256SUMS.txt","name":"SHA256SUMS.txt"},
                  {"browser_download_url":"https://gitee.com/onlyjco/cjime/archive/refs/tags/V2.3.9.zip","name":"V2.3.9.zip"}
                ]
              }
            ]
        """.trimIndent()
        val candidate = AppUpdateCatalog.latestGitee(giteeJson, full = false, abis = listOf("arm64-v8a"))!!
        assertEquals("2.3.9", candidate.release.version)
        assertEquals("V2.3.9", candidate.release.tag)
        assertEquals("https://gitee.com/onlyjco/cjime/releases/tag/V2.3.9", candidate.release.pageUrl)
        assertEquals("CJIME-V2.3.9-arm64-v8a.apk", candidate.release.asset!!.name)
        assertEquals("https://gitee.com/onlyjco/cjime/releases/download/V2.3.9/CJIME-V2.3.9-arm64-v8a.apk", candidate.release.asset!!.url)
        assertEquals("https://gitee.com/onlyjco/cjime/releases/download/V2.3.9/SHA256SUMS.txt", candidate.sha256SumsUrl)
        assertEquals("正式版更新说明", candidate.release.releaseNotes)

        val shaA = "1bd635620e90118fafdc87a87d53338de0cd576707327d29095bf45c2d7de41f"
        val shaB = "a6d75e11a57365b87741473319b6bf86bff57d8dd4412faadcb7c892e6f72010"
        val sums = AppUpdateCatalog.parseSha256Sums(
            """
            # comment
            $shaA  CJIME-V2.3.9-arm64-v8a.apk
            ${shaB.uppercase()} *./CJIME-V2.3.9-full-arm64-v8a.apk
            invalid line
            """.trimIndent()
        )
        assertEquals(shaA, sums["CJIME-V2.3.9-arm64-v8a.apk"])
        assertEquals(shaB, sums["CJIME-V2.3.9-full-arm64-v8a.apk"])
        assertEquals(2, sums.size)
    }

    @Test
    fun fdroidInstallsAreStoreManaged() {
        assertTrue(AppUpdateCatalog.isStoreInstaller("org.fdroid.fdroid"))
        assertTrue(AppUpdateCatalog.isStoreInstaller("org.fdroid.basic"))
        assertTrue(AppUpdateCatalog.isStoreInstaller("com.looker.droidify"))
        // GitHub 包手动装、adb 装（没有安装来源）、谷歌商店：照旧在应用里检查更新。
        assertFalse(AppUpdateCatalog.isStoreInstaller(null))
        assertFalse(AppUpdateCatalog.isStoreInstaller("com.google.android.packageinstaller"))
        assertFalse(AppUpdateCatalog.isStoreInstaller("com.android.shell"))
    }

    @Test
    fun parsesWebFallbackRedirectAndExpandedAssets() {
        assertEquals("V1.4", AppUpdateCatalog.tagFromReleaseUrl("https://github.com/onlyjco/CJIME/releases/tag/V1.4"))
        assertNull(AppUpdateCatalog.tagFromReleaseUrl("https://github.com/onlyjco/CJIME/releases"))
        val releasesHtml = """
            <a href="/onlyjco/CJIME/releases/tag/windows-2026.11.28">win</a>
            <a href="/onlyjco/CJIME/releases/tag/V1.3">V1.3</a>
            <a href="/onlyjco/CJIME/releases/tag/V1.4">V1.4</a>
            <a href="/onlyjco/CJIME/releases/tag/models">models</a>
        """.trimIndent()
        assertEquals("V1.4", AppUpdateCatalog.latestAndroidTagFromReleasesHtml(releasesHtml))

        val sha = "ff69a97600e6cdb4c7faaa12edc65d751c127c35b398df32080c8e0d0cb98359"
        val expandedHtml = """
            <ul>
              <li class="Box-row">
                <a href="/onlyjco/CJIME/releases/download/V1.4/ai-reply-0.9.0.xipk">ai-reply</a>
              </li>
              <li class="Box-row">
                <a href="/onlyjco/CJIME/releases/download/V1.4/CJIME-V1.4-arm64-v8a.apk">CJIME-V1.4-arm64-v8a.apk</a>
                <span>sha256:$sha</span>
              </li>
              <li class="Box-row">
                <a href="/onlyjco/CJIME/releases/download/V1.4/CJIME-V1.4-full-arm64-v8a.apk">CJIME-V1.4-full-arm64-v8a.apk</a>
              </li>
            </ul>
        """.trimIndent()
        val lite = AppUpdateCatalog.parseExpandedAssets("V1.4", expandedHtml, full = false, abis = listOf("arm64-v8a"))!!
        assertEquals("1.4", lite.version)
        assertEquals("V1.4", lite.tag)
        assertEquals("https://github.com/onlyjco/CJIME/releases/tag/V1.4", lite.pageUrl)
        assertEquals("CJIME-V1.4-arm64-v8a.apk", lite.asset!!.name)
        assertEquals("https://github.com/onlyjco/CJIME/releases/download/V1.4/CJIME-V1.4-arm64-v8a.apk", lite.asset!!.url)
        assertEquals(sha, lite.asset!!.sha256)
        assertEquals(listOf("https://gitee.com/onlyjco/cjime/releases/download/V1.4/CJIME-V1.4-arm64-v8a.apk"), lite.asset!!.mirrors)

        val full = AppUpdateCatalog.parseExpandedAssets("V1.4", expandedHtml, full = true, abis = listOf("arm64-v8a"))!!
        assertEquals("CJIME-V1.4-full-arm64-v8a.apk", full.asset!!.name)
        assertNull(full.asset!!.sha256)
    }

    @Test
    fun parsesReleaseNotesFromJsonAndFormatsMarkdownCleanly() {
        val json = """
            [
              {
                "tag_name": "V1.8",
                "html_url": "https://github.com/onlyjco/CJIME/releases/tag/V1.8",
                "draft": false,
                "prerelease": false,
                "body": "### 新功能\r\n- **CJ 品牌工具栏** 与 [月报](https://example.com) 提醒\r\n\r\n\r\n* 修复 `横屏` 悬浮键盘高度上限",
                "assets": []
              }
            ]
        """.trimIndent()
        val release = AppUpdateCatalog.latest(json, full = false, abis = listOf("arm64-v8a"))!!
        assertEquals("1.8", release.version)
        val formatted = AppUpdateCatalog.formatReleaseNotesForDisplay(release.releaseNotes)
        assertEquals(
            "新功能\n- CJ 品牌工具栏 与 月报 提醒\n\n- 修复 横屏 悬浮键盘高度上限",
            formatted,
        )

        val html = """<div class="markdown-body my-3"><h3>亮点</h3><ul><li>支持更新弹窗</li><li>修复手势</li></ul></div>"""
        assertEquals("亮点\n- 支持更新弹窗\n- 修复手势", AppUpdateCatalog.extractReleaseNotesFromHtml(html))
    }
}
