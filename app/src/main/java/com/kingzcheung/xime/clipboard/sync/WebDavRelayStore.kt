package com.kingzcheung.xime.clipboard.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 用户自己网盘（WebDAV，比如坚果云）上的中转文件夹 <地址>/CyIME-Sync/<组>/clip/。
 * 公网只允许 https，局域网/本机允许 http（内容已使用端到端 AES-256-GCM 加密）；账号密码只放在请求头里，不写日志。
 */
class WebDavRelayStore(
    root: String,
    groupId: String,
    user: String,
    password: String,
    private val client: OkHttpClient = defaultClient,
    subfolder: String = "clip",
    private val maxFileBytes: Int = RelayEnvelope.MAX_FILE_BYTES,
) : RelayStore {
    private val folder: HttpUrl
    private val authorization = Credentials.basic(user, password, Charsets.UTF_8)

    init {
        val base = root.trim().let { if (it.endsWith('/')) it else "$it/" }.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("请填网盘的 WebDAV 地址，公网地址须以 https:// 开头。")
        if (!isAllowedRelayUrl(base))
            throw IllegalArgumentException("公网网盘地址须以 https:// 开头（局域网地址允许 http://）。")
        val normalizedFolder = subfolder.trim().ifEmpty { "clip" }
        require('/' !in normalizedFolder && '\\' !in normalizedFolder && normalizedFolder != "." && normalizedFolder != "..") {
            "无效的同步子目录"
        }
        val group = UUID.fromString(groupId).toString()
        folder = base.newBuilder().addPathSegment("CyIME-Sync").addPathSegment(group).addPathSegment(normalizedFolder).addPathSegment("").build()
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("Authorization", authorization)

    private fun file(deviceId: String): HttpUrl =
        folder.newBuilder().setPathSegment(folder.pathSize - 1, UUID.fromString(deviceId).toString() + ".cyr").build()

    private suspend fun <T> call(request: Request, block: (Response) -> T): T = withContext(Dispatchers.IO) {
        val okCall = client.newCall(request)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { okCall.cancel() }
            okCall.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    cont.resumeWithException(RelayFailure("连不上网盘，请检查网络。", 0, e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val value = response.use(block)
                        if (cont.isActive) cont.resume(value)
                    } catch (e: RelayFailure) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: IOException) {
                        if (cont.isActive) cont.resumeWithException(RelayFailure("连不上网盘，请检查网络。", 0, e))
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }
            })
        }
    }

    private fun readBounded(response: Response, maxBytes: Int): ByteArray? {
        val body = response.body
        if (body.contentLength() > maxBytes) return null
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                if (out.size() + read > maxBytes) return null
                out.write(chunk, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun ensure(response: Response, what: String) {
        if (response.isSuccessful) return
        throw RelayFailure(if (response.code == 401) "网盘账号或密码不对。" else "网盘${what}失败（${response.code}）。", response.code)
    }

    override suspend fun ensureFolder() {
        // CyIME-Sync/、CyIME-Sync/<组>/、CyIME-Sync/<组>/clip/ 逐级建；已存在时 405。
        val levels = listOf(folder.pathSize - 3, folder.pathSize - 2, folder.pathSize - 1).map { keep ->
            val builder = folder.newBuilder()
            for (i in folder.pathSize - 1 downTo keep) builder.removePathSegment(i)
            builder.addPathSegment("").build()
        }
        for (level in levels) call(request(level).method("MKCOL", null).build()) {
            // 201 新建；405 已存在；部分 WebDAV 服务器对已存在目录返回 301..308 重定向。
            if (it.code != 405 && it.code !in 301..308) ensure(it, "建文件夹")
        }
    }

    override suspend fun put(deviceId: String, file: ByteArray) {
        call(request(file(deviceId)).put(file.toRequestBody(OCTET)).build()) { ensure(it, "上传") }
    }

    override suspend fun list(): List<RelayEntry> {
        val body = PROPFIND_BODY.toRequestBody(XML)
        return call(request(folder).method("PROPFIND", body).header("Depth", "1").build()) { response ->
            if (response.code == 404) return@call emptyList()
            ensure(response, "读取")
            val bytes = readBounded(response, MAX_LIST_BYTES) ?: return@call emptyList()
            parseRelayList(bytes.toString(Charsets.UTF_8))
        }
    }

    override suspend fun get(deviceId: String): ByteArray? = call(request(file(deviceId)).get().build()) { response ->
        if (response.code == 404) return@call null
        ensure(response, "下载")
        readBounded(response, maxFileBytes)
    }

    internal val folderUrl: String get() = folder.toString()

    internal companion object {
        const val MAX_LIST_BYTES = 512 * 1024
        val OCTET = "application/octet-stream".toMediaType()
        val XML = "application/xml; charset=utf-8".toMediaType()
        const val PROPFIND_BODY = "<?xml version=\"1.0\"?><d:propfind xmlns:d=\"DAV:\"><d:prop><d:getetag/><d:getlastmodified/><d:getcontentlength/></d:prop></d:propfind>"
        val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS).followRedirects(true).build()
        }

        fun isAllowedRelayAddress(raw: String): Boolean {
            val url = raw.trim().let { if (it.endsWith('/')) it else "$it/" }.toHttpUrlOrNull() ?: return false
            return isAllowedRelayUrl(url)
        }

        fun isAllowedRelayUrl(url: HttpUrl): Boolean {
            if (url.isHttps) return true
            if (!url.scheme.equals("http", ignoreCase = true)) return false
            return isLocalOrPrivateHost(url.host)
        }

        internal fun isLocalOrPrivateHost(host: String): Boolean {
            val h = host.trim().trimStart('[').trimEnd(']').lowercase()
            if (h.isEmpty()) return false
            if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local")) return true
            val parts = h.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val a = octets[0]
            val b = octets[1]
            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254) ||
                (a == 100 && b in 64..127)
        }
    }
}
