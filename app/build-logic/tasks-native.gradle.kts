import java.text.SimpleDateFormat
import java.util.Date
import org.gradle.api.tasks.PathSensitivity

// 使用官方 Maven 预编译 onnxruntime-android AAR（内置 CPU + NNAPI EP），
// 不再从源码自行编译（自行编译需 30-60 分钟且依赖网络/NDK 稳定性）。
val onnxVersion = "1.28.0"
val onnxAarUrl = "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/${onnxVersion}/onnxruntime-android-${onnxVersion}.aar"
val onnxAarExpectedBytes = 45634470L
val onnxAarExpectedSha256 = "f351a0638696f54b35184290dbc001d66daae17281ad0b548d2c70347d53b8a9"
val onnxExpectedSoPins = mapOf(
    "armeabi-v7a" to (20388560L to "19e4ab7b9c374d9a3900a6382b2e4978267b8d4b874596c64c8bf49bb7560b47"),
    "arm64-v8a" to (28637280L to "f826d8efb03adf0a84f10e7ba408f9d4cd11b0a2ccd8d08aeb0f7451fb50cacc"),
    "x86" to (34557568L to "f089a53f1a02f26cb85fc52626c6a652b04d4a9abe319af64ad8623f2c00739e"),
    "x86_64" to (34640104L to "8a31feb45126d981ffac430bd10bc66cfa1036e0864a9fbd80a94121f3085800"),
)

fun verifyFilePin(file: File, expectedBytes: Long, expectedSha256: String): Boolean {
    if (!file.isFile || file.length() != expectedBytes) return false
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            digest.update(buf, 0, read)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    return actual.equals(expectedSha256, ignoreCase = true)
}

// GitHub 加速镜像（按顺序尝试；不可用时请替换/删除）
val ghMirrors = listOf(
    "https://ghfast.top",
    "https://gh-proxy.com",
    "https://ghproxy.net",
)

// 纯 Java（HttpURLConnection）实现下载，跨平台且不依赖外部 curl/powershell：
//  - 不依赖构建环境 PATH 中是否有 curl（F-Droid 构建服务器曾因找不到 curl 而构建失败）
//  - 天然规避 Windows 下 curl/schannel TLS 握手失败（SSL error 35）问题
// 单个 URL 下载，支持断点续传与自动重试
fun downloadFile(url: String, target: File, workDir: File, desc: String): Boolean {
    println("Downloading $desc: $url")
    repeat(5) { attempt ->
        try {
            if (downloadOnce(url, target, desc)) {
                if (target.exists() && target.length() == 0L) {
                    target.delete()
                    return false
                }
                println("Downloaded ${target.name} (${target.length()} bytes)")
                return true
            }
        } catch (e: Exception) {
            System.err.println("Download error for $desc: ${e.message}")
        }
        // 失败后清空残留半成品，避免续传污染下一源
        target.delete()
        if (attempt < 4) Thread.sleep(3000)
    }
    return false
}

// 单次下载；返回 true 表示 HTTP 成功且内容已写入，false 表示 HTTP 层失败（如 404/403）
fun downloadOnce(url: String, target: File, desc: String): Boolean {
    val resumeFrom = if (target.exists()) target.length() else 0L
    val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
    try {
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 30_000
        conn.readTimeout = 600_000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64)")
        if (resumeFrom > 0) {
            conn.setRequestProperty("Range", "bytes=$resumeFrom-")
        }
        val code = conn.responseCode
        if (code !in 200..299 && code != 206) {
            System.err.println("Download failed for $desc (HTTP $code)")
            return false
        }
        // 服务端支持 Range（206）才追加续传；否则（200）从头覆盖
        val append = code == 206 && resumeFrom > 0
        target.parentFile.mkdirs()
        conn.inputStream.use { input ->
            java.io.FileOutputStream(target, append).use { out ->
                val buf = ByteArray(64 * 1024)
                var n: Int
                while (input.read(buf).also { n = it } != -1) {
                    out.write(buf, 0, n)
                }
            }
        }
        return true
    } finally {
        conn.disconnect()
    }
}

// 按顺序尝试多个 URL（镜像优先，最后官方源），成功即停止，失败自动切换到下一个
fun downloadWithMirrors(urls: List<String>, target: File, workDir: File, desc: String): Boolean {
    for (url in urls) {
        // 已完整下载则跳过
        if (target.exists() && target.length() > 0) return true
        if (downloadFile(url, target, workDir, desc)) return true
        // 失败后清空残留半成品，避免续传污染下一源
        target.delete()
    }
    return false
}

fun githubUrls(url: String): List<String> = buildList {
    ghMirrors.forEach { add("${it.trimEnd('/')}/$url") }
    add(url) // 官方源兜底
}

val downloadOnnx by tasks.registering {
    val cppDir = file("src/main/jni/onnxruntime")
    val jniLibsDir = file("src/main/jniLibs")
    val nnapiMarker = file("$buildDir/onnxruntime-nnapi-marker")
    val versionMarker = file("$cppDir/.onnxruntime-version")

    inputs.property("onnxVersion", onnxVersion)
    outputs.dir(cppDir)
    outputs.dir(jniLibsDir)
    outputs.file(nnapiMarker)

    doLast {
        val abis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

        // 已全部就绪且版本、体积与 SHA-256 均一致才跳过，防止旧版本或被篡改的 CI 缓存混入正式包（S-04）。
        val allSoValid = abis.all { abi ->
            val (expectedBytes, expectedSha) = onnxExpectedSoPins.getValue(abi)
            verifyFilePin(file("${jniLibsDir.absolutePath}/$abi/libonnxruntime.so"), expectedBytes, expectedSha) &&
                verifyFilePin(file("${cppDir.absolutePath}/lib/$abi/libonnxruntime.so"), expectedBytes, expectedSha)
        }
        val headersPresent = file("$cppDir/include/onnxruntime_c_api.h").exists()
        val versionMatches = versionMarker.isFile && versionMarker.readText().trim() == onnxVersion
        if (allSoValid && headersPresent && versionMatches) {
            println("ONNX Runtime v${onnxVersion} (official AAR) already deployed & SHA-256 verified for all ABIs, skipping")
            return@doLast
        }
        if (versionMatches && headersPresent && !allSoValid) {
            println("ONNX Runtime cache failed SHA-256/size verification; re-downloading official AAR")
        }

        // 1. 下载官方 AAR（含 4 ABI 的 libonnxruntime.so，内置 CPU + NNAPI EP），校验体积与 SHA-256。
        val aar = File(buildDir, "onnxruntime-android-${onnxVersion}.aar")
        if (aar.exists() && !verifyFilePin(aar, onnxAarExpectedBytes, onnxAarExpectedSha256)) {
            aar.delete()
        }
        if (!downloadWithMirrors(listOf(onnxAarUrl), aar, buildDir, "onnxruntime-android AAR")) {
            throw GradleException("Failed to download ONNX Runtime Android AAR: $onnxAarUrl")
        }
        if (!verifyFilePin(aar, onnxAarExpectedBytes, onnxAarExpectedSha256)) {
            val badLen = aar.length()
            aar.delete()
            throw GradleException("ONNX Runtime AAR failed integrity check (size=$badLen, expected=$onnxAarExpectedBytes, sha256=$onnxAarExpectedSha256)")
        }
        println("AAR downloaded & SHA-256 verified: ${aar.length()} bytes")

        // 2. 解压 AAR（zip），提取 jni/<abi>/libonnxruntime.so
        val aarDir = File(buildDir, "onnxruntime-aar")
        try {
            copy {
                from(zipTree(aar))
                into(aarDir)
            }
        } catch (e: Exception) {
            throw GradleException("Failed to extract AAR: ${e.message}")
        }

        for (abi in abis) {
            val src = File(aarDir, "jni/$abi/libonnxruntime.so")
            if (!src.exists()) throw GradleException("AAR missing jni/$abi/libonnxruntime.so")
            val (expectedBytes, expectedSha) = onnxExpectedSoPins.getValue(abi)
            if (!verifyFilePin(src, expectedBytes, expectedSha)) {
                throw GradleException("Extracted libonnxruntime.so [$abi] failed SHA-256/size check")
            }
            val abiLib = File(cppDir, "lib/$abi")
            val abiJni = File(jniLibsDir, abi)
            abiLib.mkdirs(); abiJni.mkdirs()
            src.copyTo(File(abiLib, "libonnxruntime.so"), overwrite = true)
            src.copyTo(File(abiJni, "libonnxruntime.so"), overwrite = true)
            println("Deployed & verified libonnxruntime.so [$abi] (${src.length()} bytes)")
        }

        // 3. 头文件直接取 AAR 自带的 headers/（与 .so 同一版本）。
        // 不再从 GitHub raw 下载：microsoft/onnxruntime 仓库地址已 404，从头 clone 的构建会卡住；
        // AAR 已带齐 C/C++ API 头文件，统一放到 include 顶层供 #include 直接命中。
        val dstHeaders = File(cppDir, "include")
        dstHeaders.mkdirs()
        // 清理旧头文件，确保与 AAR 版本一致（ORT_API_VERSION 不同会导致 GetApi 失败）。
        dstHeaders.listFiles()?.forEach { old ->
            if (old.isFile) old.delete()
        }
        val headerFiles = File(aarDir, "headers").listFiles()?.filter { it.isFile }.orEmpty()
        if (headerFiles.none { it.name == "onnxruntime_c_api.h" }) {
            throw GradleException("AAR missing headers/onnxruntime_c_api.h")
        }
        headerFiles.forEach { src ->
            src.copyTo(File(dstHeaders, src.name), overwrite = true)
        }
        println("Deployed ${headerFiles.size} onnxruntime headers from AAR")

        // 4. Marker
        versionMarker.parentFile.mkdirs()
        versionMarker.writeText("$onnxVersion\n")
        nnapiMarker.parentFile.mkdirs()
        nnapiMarker.writeText("ONNX Runtime v${onnxVersion} (official AAR, CPU+NNAPI) deployed on ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Date())}")
        println("ONNX Runtime deployed to: ${abis.joinToString()}")
    }
}

val buildTrie by tasks.registering {
    val inputFile = file("src/main/assets/english.txt")
    val outputFile = file("src/main/assets/english_trie.bin")

    inputs.file(inputFile)
    outputs.file(outputFile)

    doLast {
        val words = inputFile.readLines()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        println("Loaded ${words.size} words from ${inputFile.name}")

        val nodes = mutableListOf<MutableMap<Char, Int>>()
        val nodeWords = mutableListOf<String?>()
        val nodeFreqs = mutableListOf<Int>()
        nodes.add(mutableMapOf())
        nodeWords.add(null)
        nodeFreqs.add(0)

        fun getOrCreateChild(parentIndex: Int, char: Char): Int {
            val existing = nodes[parentIndex][char]
            if (existing != null) return existing

            val newIndex = nodes.size
            nodes.add(mutableMapOf())
            nodeWords.add(null)
            nodeFreqs.add(0)
            nodes[parentIndex][char] = newIndex
            return newIndex
        }

        words.forEachIndexed { lineNum, word ->
            var current = 0
            for (char in word) {
                current = getOrCreateChild(current, char)
            }
            if (nodeWords[current] == null) {
                nodeWords[current] = word
                nodeFreqs[current] = lineNum + 1
            }
        }

        println("Built trie with ${nodes.size} nodes")

        val buffer = java.nio.ByteBuffer.allocate(512 * 1024)
        buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)

        buffer.put("TRIE".toByteArray())
        buffer.put(1)
        buffer.putInt(nodes.size)

        for (i in nodes.indices) {
            val children = nodes[i]
            buffer.put(children.size.toByte())
            for ((char, childIndex) in children) {
                buffer.put(char.code.toByte())
                buffer.putInt(childIndex)
            }

            val word = nodeWords[i]
            buffer.put(if (word != null) 1 else 0)
            if (word != null) {
                val bytes = word.toByteArray(Charsets.UTF_8)
                buffer.put(bytes.size.toByte())
                buffer.put(bytes)
                buffer.putInt(nodeFreqs[i])
            }
        }

        val data = ByteArray(buffer.position())
        buffer.flip()
        buffer.get(data)
        outputFile.writeBytes(data)

        println("Wrote ${data.size} bytes (${data.size / 1024}KB) to ${outputFile.name}")
    }
}

// ── librime native 构建输入保障（修"改了 C++ 代码 Run 不重编"）──
// 1) librime-t9 权威源码在顶层 jni/librime-t9，编译副本 plugins/librime-t9 由
//    Rime.cmake 在 configure 时 file(COPY) 同步。Gradle 感知不到权威源码变化、
//    不重新 configure 时副本就是旧的。改为构建期同步（Copy 增量：源变才拷，
//    拷后副本 mtime 更新，ninja 据此重编对应文件）。
val syncT9Plugin by tasks.registering {
    val authoritative = file("src/main/jni/librime-t9")
    val mirror = file("src/main/jni/librime/plugins/librime-t9")
    inputs.dir(authoritative)
    outputs.dir(mirror)
    doLast {
        copy {
            from(authoritative)
            into(mirror)
            exclude("build_test/**")  // 本地单测构建产物，不入镜像
        }
    }
}

// 2) 把 librime 核心/插件源码目录声明为 native 构建任务的显式输入：
//    AGP 对 CMake 任务的 up-to-date 判断不覆盖 submodule 源文件，
//    缺失该输入时 Android Studio 的 Run 会直接跳过 ninja，
//    改动（尤其 librime/src 核心改动）不会进 APK。
//    声明后：源码一变任务必然执行，ninja 按依赖增量重编，仍然很快。
tasks.configureEach {
    if (name.startsWith("buildCMake")) {
        dependsOn(syncT9Plugin)
        inputs.dir("src/main/jni/librime/src")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .optional(true)
        inputs.dir("src/main/jni/librime-t9")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .optional(true)
    }
}

tasks.named("preBuild").configure {
    dependsOn(downloadOnnx)
    dependsOn(buildTrie)
}