package com.kingzcheung.xime.settings

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * 精简版日语（26 键罗马音 + 12 键假名九宫格 + azooKey）：
 * 不再随 APK 内置方案或词典，按导入包按需安装；卸载后自动隐藏日语语言项。
 */
object JapaneseSchemas {
    const val ROMAJI_ID = "japanese"
    const val KANA_ID = "japanese_kana"
    val ids = listOf(ROMAJI_ID, KANA_ID)

    fun isJapanese(id: String): Boolean = id in ids

    private const val AZOOKEY_DICTIONARY = "azookey/dictionary.zip"
    private const val AZOOKEY_DICTIONARY_VERSION = "azookey/dictionary.version"
    private const val INSTALLED_VERSION = ".cyime-version"

    /**
     * 解压 azooKey 词典到 rime/azookey/dictionary（日语翻译器从这里读），并按内容哈希校验。
     * 学习记录在 rime/azookey/memory，不覆盖。
     */
    @Synchronized
    fun installAzooKeyDictionary(rimeDir: File, open: (String) -> InputStream) {
        val version = runCatching { open(AZOOKEY_DICTIONARY_VERSION).use { it.readBytes().decodeToString().trim() } }
            .getOrNull() ?: return
        val root = File(rimeDir, "azookey")
        val dictionary = File(root, "dictionary")
        val marker = File(dictionary, INSTALLED_VERSION)
        if (marker.isFile && marker.readText() == version) return
        val staging = File(root, "dictionary.cyime-installing")
        val retired = File(root, "dictionary.cyime-old")
        staging.deleteRecursively()
        retired.deleteRecursively()
        try {
            staging.mkdirs()
            val lines = sortedMapOf<String, String>()
            ZipInputStream(open(AZOOKEY_DICTIONARY).buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val file = File(staging, entry.name).canonicalFile
                    require(file.path.startsWith(staging.canonicalPath + File.separator)) { "Bad dictionary entry: ${entry.name}" }
                    file.parentFile?.mkdirs()
                    val digest = MessageDigest.getInstance("SHA-256")
                    file.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            digest.update(buffer, 0, n)
                            output.write(buffer, 0, n)
                        }
                    }
                    lines[entry.name] = digest.digest().joinToString("") { "%02x".format(it) }
                }
            }
            val content = lines.entries.joinToString("") { (name, hash) -> "$name\u0000$hash\n" }
            val hash = MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
            check(hash == version) { "azooKey dictionary checksum mismatch: expected=$version actual=$hash" }
            File(staging, INSTALLED_VERSION).writeText(version)
            if (dictionary.exists()) check(dictionary.renameTo(retired)) { "Cannot replace azooKey dictionary" }
            check(staging.renameTo(dictionary)) { "Cannot install azooKey dictionary" }
        } finally {
            staging.deleteRecursively()
            retired.deleteRecursively()
        }
    }
}
