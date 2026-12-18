import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

// libcytranslate.so (offline translation engine: slimt + tools/offline_translate/cytranslate.cc), built by
// tools/offline_translate/build-android.sh and bundled prebuilt like libCyAzooKey.so. Only arm64-v8a and x86_64:
// on other CPUs the library is absent and the translate plugin reports offline translation as unsupported.
// The models themselves are not bundled; they are downloaded from the market (translate-zh-en, translate-en-zh).
//
// A local copy is used first when its SHA-256 matches: <dir>/<abi>/libcytranslate.so or
// <dir>/libcytranslate-<hash8>-<abi>.so, with <dir> from -Pcyime.translateLibDir, CYIME_TRANSLATE_LIB_DIR or
// .codex-artifacts/offline-translate/libs. Otherwise it is downloaded from Release `models` / ModelScope.
// Empty map = no library yet: the APK builds without it (offline translation unsupported everywhere).
// 仅打包正式发布架构 arm64-v8a；库已托管在 app/prebuilt/offline-translate/arm64-v8a/libcytranslate.so，不依赖外部网络下载。
val offlineTranslateLibraryHashes = mapOf<String, String>(
    "arm64-v8a" to "a95f931495a5e87e5af29b04b7fbee09ce7fce2231c5c1e86c2363b3a99eb252",
)
val offlineTranslateLibraryRoot = layout.buildDirectory.dir("generated/translate-jniLibs")
fun offlineTranslateSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
fun offlineTranslateDownload(url: String, target: File, what: String) {
    check(!gradle.startParameter.isOffline) { "Missing $what; run the build once online." }
    logger.lifecycle("Downloading $what: $url")
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = 30_000
    connection.readTimeout = 600_000
    try {
        check(connection.responseCode == 200) { "$what HTTP ${connection.responseCode}: $url" }
        connection.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
    } finally {
        connection.disconnect()
    }
}
val prepareOfflineTranslateLibraries by tasks.registering {
    group = "build setup"
    description = "Fetch and verify the prebuilt offline translation libraries"
    inputs.property("checksums", offlineTranslateLibraryHashes)
    val targetRoot = offlineTranslateLibraryRoot.get().asFile
    val libraries = offlineTranslateLibraryHashes.mapValues { (abi, _) -> File(targetRoot, "$abi/libcytranslate.so") }
    val localDirs = listOf(rootProject.file("app/prebuilt/offline-translate")) +
        listOfNotNull(providers.gradleProperty("cyime.translateLibDir").orNull,
            providers.environmentVariable("CYIME_TRANSLATE_LIB_DIR").orNull).map { File(it) } +
        rootProject.file(".codex-artifacts/offline-translate/libs")
    val manualLibraries = offlineTranslateLibraryHashes.mapValues { (abi, _) -> file("src/main/jniLibs/$abi/libcytranslate.so") }
    outputs.dir(targetRoot)
    outputs.upToDateWhen {
        offlineTranslateLibraryHashes.all { (abi, hash) ->
            val manual = manualLibraries.getValue(abi)
            val generated = libraries.getValue(abi)
            if (manual.isFile && offlineTranslateSha256(manual) == hash) !generated.exists()
            else generated.isFile && offlineTranslateSha256(generated) == hash
        }
    }
    doLast {
        // A library no longer listed (ABI dropped, map emptied) must not stay in the APK.
        targetRoot.listFiles()?.filter { it.isDirectory && it.name !in offlineTranslateLibraryHashes }?.forEach { it.deleteRecursively() }
        offlineTranslateLibraryHashes.forEach { (abi, hash) ->
            val target = libraries.getValue(abi)
            val manual = manualLibraries.getValue(abi)
            if (manual.isFile && offlineTranslateSha256(manual) == hash) {
                if (target.exists()) target.delete()
                logger.lifecycle("Using verified src/main/jniLibs/$abi/libcytranslate.so (skipping duplicate generated copy)")
                return@forEach
            }
            if (target.isFile && offlineTranslateSha256(target) == hash) return@forEach
            target.parentFile.mkdirs()
            val name = "libcytranslate-${hash.take(8)}-$abi.so"
            val local = localDirs.flatMap { listOf(File(it, "$abi/libcytranslate.so"), File(it, name)) }
                .firstOrNull { it.isFile && offlineTranslateSha256(it) == hash }
            if (local != null) {
                logger.lifecycle("Using local offline translation library $abi: $local")
                local.copyTo(target, overwrite = true)
                return@forEach
            }
            val pending = File(target.parentFile, "$name.download")
            try {
                val urls = listOf("https://github.com/Cyletix/CyIME/releases/download/models/$name",
                    "https://www.modelscope.cn/models/Cyletix/cyime-model/resolve/master/$name")
                val fetched = urls.any { url ->
                    runCatching { offlineTranslateDownload(url, pending, "offline translation library $abi") }.isSuccess &&
                        offlineTranslateSha256(pending) == hash
                }
                if (!fetched) {
                    if (abi == "arm64-v8a") {
                        throw GradleException(
                            "Required offline translation library missing or checksum mismatch: $abi ($name). " +
                                "Expected app/prebuilt/offline-translate/$abi/libcytranslate.so with sha256=$hash."
                        )
                    }
                    // x86_64 仅用于本机模拟器调试，缺失时不阻断 arm64-v8a 正式包构建。
                    logger.warn("offline translation library $abi unavailable ($name); building without downloading for $abi")
                    return@forEach
                }
                java.nio.file.Files.move(pending.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally {
                pending.delete()
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareOfflineTranslateLibraries) }
