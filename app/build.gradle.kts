import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

apply(from = "build-logic/tasks-native.gradle.kts")
apply(from = "build-logic/tasks-source-patches.gradle.kts")
apply(from = "build-logic/tasks-speech.gradle.kts")
apply(from = "build-logic/tasks-bundled-models.gradle.kts")
apply(from = "build-logic/tasks-builtin-sync.gradle.kts")
apply(from = "build-logic/tasks-plugin-dev.gradle.kts")
apply(from = "build-logic/tasks-offline-translate.gradle.kts")
apply(from = "build-logic/tasks-chinese.gradle.kts")
apply(from = "build-logic/tasks-word-association.gradle.kts")
apply(from = "build-logic/tasks-stroke.gradle.kts")
apply(from = "build-logic/tasks-cangjie.gradle.kts")
apply(from = "build-logic/tasks-t9-grammar.gradle.kts")
apply(from = "build-logic/tasks-rime-manifest.gradle.kts")

val preparePluginMarket by tasks.registering(Sync::class) {
    from(rootProject.file("store/plugins")) { into("plugin-market") }
    into(layout.buildDirectory.dir("generated/plugin-market-assets"))
}
tasks.named("preBuild").configure { dependsOn(preparePluginMarket) }

// 关于 › 更新内容：发 Release 用的 docs/releases/V<x.y[.z]>.md 一起打进安装包，看说明不联网。
val prepareReleaseNotes by tasks.registering(Sync::class) {
    from(rootProject.file("docs/releases")) {
        include("*.md")
        eachFile { if (!name.matches(Regex("""V\d+\.\d+(?:\.\d+)?\.md"""))) exclude() }
        into("release-notes")
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("generated/release-notes-assets"))
}
tasks.named("preBuild").configure { dependsOn(prepareReleaseNotes) }

// 获取 Git 提交哈希
fun getGitHash(): String {
    return try {
        val process = ProcessBuilder("git", "rev-parse", "--short", "HEAD")
            .directory(rootDir)
            .start()
        process.inputStream.bufferedReader().readText().trim()
    } catch (e: Exception) {
        "unknown"
    }
}

// 获取构建时间已移除：构建时刻会写入 BuildConfig 进而进入 classes.dex，
// 破坏 F-Droid 可复现构建（不同环境构建时间不同导致产物不一致）。

// 加载签名配置
val keystorePropertiesFile = rootProject.file("app/keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

android {
    namespace = "com.kingzcheung.xime"
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/plugin-market-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/release-notes-assets").get().asFile)
    if (providers.gradleProperty("bundleModels").orNull == "true") {
        sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/bundled-model-assets").get().asFile)
    }
    // libcytranslate.so (arm64-v8a, x86_64; tasks-offline-translate.gradle.kts): offline translation engine.
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/translate-jniLibs").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/chinese-assets").get().asFile)
    // association/dict-words-v1.gz (tasks-word-association.gradle.kts): what follows a whole word, for the association bar.
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/word-association-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/stroke-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/cangjie-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/rime-manifest").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/speech-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/builtin-sync-assets").get().asFile)
    compileSdk = libs.versions.androidCompileSdk.get().toInt()

    // JVM 单测中未 mock 的 Android 框架方法（如 android.util.Log）返回默认值而非抛异常，
    // 使服务层状态机（如语音收尾流程）可直接实例化测试
    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric 渲染测试（如候选栏两端按钮对比图）需要真实资源与 assets。
        unitTests.isIncludeAndroidResources = true
    }

    defaultConfig {
        // 安装身份（对外）与源码 namespace（内部）分离：
        // applicationId 使用 CyIME 自己的包名，namespace 保留 com.kingzcheung.xime，
        // 以便继续跟踪上游、避免大规模移动源码目录。
        applicationId = "com.onlyjco.cjime"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        // 按发布批次定号：兼容修复升 PATCH，兼容功能升 MINOR 并归零 PATCH。
        // 不兼容变更升 MAJOR；日常编辑不逐次升号。完整规则见 docs/packaging.md。
        // versionCode 是独立递增的交付序号；同批普通版与内置版共用。
        versionCode = 69
        versionName = "V2.8.15"


        // Isolated Compose rendering on a local x86 emulator; ordinary device tests keep the full app.
        testInstrumentationRunner = if (providers.gradleProperty("uiRenderingOnly").orNull == "true")
            "com.kingzcheung.xime.ui.UiRenderingTestRunner" else "androidx.test.runner.AndroidJUnitRunner"

        // NDK 架构由下方 splits.abi 统一限制为 arm64-v8a；
        // 关闭 universalApk 时不能同时声明 defaultConfig.ndk.abiFilters，否则 AGP 会直接报冲突错误。

        // 构建信息
        buildConfigField("String", "GIT_HASH", "\"${getGitHash()}\"")
        buildConfigField("boolean", "BUNDLED_MODELS", (providers.gradleProperty("bundleModels").orNull == "true").toString())
        // The elder package (elder-pack-spec.md); other bundled-model builds such as the friend package keep normal behaviour.
        buildConfigField("boolean", "ELDER", (providers.gradleProperty("elderEdition").orNull == "true").toString())
        // Developer-only features (handwriting training / capture): only the packager's 装到我的设备 preset (-PdevTools=true)
        // and debug builds show them; public, elder and friend packages never do.
        buildConfigField("boolean", "DEV_TOOLS", (providers.gradleProperty("devTools").orNull == "true").toString())
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                // 优先使用 storeFile（已存在的 keystore 文件）；否则解码 keyBase64。
                // keyBase64 方式用于 CI/F-Droid 从 secrets 注入签名。
                val storeFileProp = keystoreProperties.getProperty("storeFile")?.let { file(it) }
                storeFile = if (storeFileProp != null && storeFileProp.exists()) {
                    storeFileProp
                } else {
                    keystoreProperties.getProperty("keyBase64")?.let { keyBase64 ->
                        val ks = File(layout.buildDirectory.get().asFile, "release-keystore.jks")
                        ks.writeBytes(Base64.getDecoder().decode(keyBase64.replace("\n", "").trim()))
                        ks
                    }
                }
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
            // minSdk 28 时 AGP 默认只签 v2；vivo OriginOS 安装器只认 META-INF 里的 v1（JAR）证书，
            // 缺了就报「安装包缺乏开发者证书」并拒绝安装。同一把密钥补签 v1，不影响已装用户覆盖升级。
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        debug {
            // 本地有正式密钥时沿用它，debug/release 都能覆盖原应用，避免卸载丢数据。
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 只在本地有 keystore.properties 时才使用签名配置
            // GitHub Actions 使用自己的签名方式
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // 离线构建类型：initWith(release)，由 src/offline 的 manifest 叠加层移除 INTERNET 权限。
        // 产物（assembleOffline）供高敏感环境使用：系统层面禁止一切联网，模型/词库下载、
        // 扩展商店、检查更新、在线语音、样本贡献、剪贴板同步在该构建中均不可用，
        // 需配合完整版离线模型内置包。现有 assembleDebug/assembleRelease 任务不受影响。
        create("offline") {
            initWith(getByName("release"))
            // :plugin-core 等 library 模块只有 debug/release，offline 变体回落到 release。
            matchingFallbacks += listOf("release")
        }
        // 可与正式版/个人版并存安装的测试变体：独立包名后缀 .test，独立展示名称「CJIME 测试」。
        create("coexist") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            matchingFallbacks += listOf("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xunused")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // NDK 构建配置
    externalNativeBuild {
        cmake {
            path = file("src/main/jni/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // 打包配置
    packaging {
        dex {
            // minSdk 28 默认将 classes*.dex 不压缩存入 APK，开启压缩后安装包立减约 10 MB。
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = true
            // tasks-native.gradle.kts extracts this same 1.28.0 runtime for C++ consumers.
            pickFirsts.add("**/libonnxruntime.so")
            pickFirsts.add("**/libc++_shared.so")
            pickFirsts.add("**/libcytranslate.so")
        }
        resources {
            // 剔除未使用的 Apache Commons Beider-Morse 语音规则表与协程调试元数据。
            excludes += setOf(
                "org/apache/commons/codec/language/bm/**",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
            )
        }
    }
    // 九键长句重排已停用（t9_pinyin.schema.yaml），两种包都不再带这个模型；源文件只留给电脑回放对照。
    // Keep vocabulary and licenses; both editions offer the large grammar separately.
    androidResources.ignoreAssetsPatterns.add("t9_sentence.onnx")
    // 英文直输 Trie 运行时直接复用 rime_ice/cyime_english.dict.yaml 并缓存到 cacheDir，不再打包冗余的 english_trie.bin。
    androidResources.ignoreAssetsPatterns.add("english_trie.bin")
    // 基础联想表构建期已预打包为定长二进制 association/lccc-base-v1.packed（tasks-word-association.gradle.kts），
    // 运行时直读 packed 文件；跳过原始文本源表与补全标记文件，避免 APK 携带双份冗余（约省 2.4 MB），源文件保留供构建与单测使用。
    androidResources.ignoreAssetsPatterns.add("lccc-base-v1.bin")
    androidResources.ignoreAssetsPatterns.add("lccc-base-v1.completions.gz")
    // 语音引擎 libsherpa-onnx-jni.so（arm64 约 8.6 MB）：轻量版和语音模型一起下载（模型目录 speech-engine，
    // speech/SherpaLibrary.kt；sherpa 类里的加载调用在 tasks-speech.gradle.kts 改写），带模型的安装包照旧内置。
    if (providers.gradleProperty("bundleModels").orNull != "true")
        packaging.jniLibs.excludes.add("**/libsherpa-onnx-jni.so")
    // 手写大模板（1.16）：生僻字模板（约 4.4 MB）跟汉字手写模型一起下载（模型目录 handwriting-rare）
    if (providers.gradleProperty("bundleModels").orNull != "true")
        listOf(
            "hanzi_rare_och.bin", "hanzi_rare_och.json",
        ).forEach { androidResources.ignoreAssetsPatterns.add(it) }
    // 拍照识字模型（约 21 MB）与 OpenCV 原生库（arm64 约 8.5 MB）：默认首次拍照识字时按需下载
    // （模型目录 ocr-ppocr-v5、ocr-engine），仅在 bundleModels=true 打包时内置。
    if (providers.gradleProperty("bundleModels").orNull != "true") {
        androidResources.ignoreAssetsPatterns.add("<dir>ppocr-v5")
        packaging.jniLibs.excludes.add("**/libopencv_java4.so")
    }
    androidResources.noCompress.addAll(listOf("ch_PP-OCRv5_det_mobile.onnx", "ch_PP-OCRv5_rec_mobile.onnx"))
    ndkVersion = "29.0.14206865"

    // F-Droid 一致性验证：不在 APK 中写入依赖元数据（Dependency metadata 签名块）。
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // 测试 classpath 包含 main assets，使 T9Decoder() 无参构造可加载 pinyin_lm.bin
    sourceSets {
        getByName("test") {
            resources.srcDirs("src/main/assets")
        }
    }
    lint {
        checkReleaseBuilds = false
        checkGeneratedSources = false
        abortOnError = false
        checkDependencies = true
    }

    // 分架构打包（仅产出 arm64-v8a 单包，关闭多架构与 universal 重复产物）
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }
}

android.applicationVariants.all {
    val appName = "CJIME"
    outputs.all {
        val abi = filters.find { it.filterType.toString() == "ABI" }?.identifier ?: "universal"
        val buildLabel = if (buildType.name == "debug") "-debug" else ""
        val edition = if (providers.gradleProperty("bundleModels").orNull == "true") "-full" else ""
        (this as BaseVariantOutputImpl).outputFileName = "$appName-$versionName$edition$buildLabel-$abi.apk"
    }
}

// Nightly 构建通过 androidComponents API 覆盖 versionCode/versionName
androidComponents {
    onVariants { variant ->
        val vc = project.findProperty("versionCode")?.toString()?.toIntOrNull()
        val vn = project.findProperty("versionName")?.toString()
        if (vc != null && vn != null) {
            variant.outputs.forEach { output ->
                output.versionCode.set(vc)
                output.versionName.set(vn)
            }
        }
    }
}
dependencies {
    implementation(project(":plugin-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Kotlin stdlib - CRITICAL for plugin compatibility
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.4.20")
    implementation(libs.kotlinx.coroutines.core)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.activity.compose)

    // Material Icons
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // SavedState
    implementation(libs.androidx.savedstate)

    // Coil (Image Loading)
    implementation(libs.coil)

    // OkHttp for WebSocket and model download
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    // okhttp-sse for SSE stream parsing (plugin streaming API)
    implementation("com.squareup.okhttp3:okhttp-sse:5.4.0")
    // Apache Commons Compress for tar.bz2 extraction
    implementation("org.apache.commons:commons-compress:1.28.0")

    // Kaml for YAML parsing
    implementation(libs.kaml)

    // Autofill inline suggestions (API 30+)
    implementation(libs.androidx.autofill)

    // exp4j for calculator expression evaluation
    implementation(libs.exp4j)

    // ZXing for QR code generation
    implementation("com.google.zxing:core:3.5.4")
    // ONNX runtime for Speech and Handwriting models
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    // Document OCR (OpenCV libopencv_java4.so excluded unless bundleModels=true; downloaded on demand).
    implementation("org.opencv:opencv:4.12.0")
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")

    implementation(libs.kotlinx.serialization.json)

    // Room 3.0 (SQLite)
    implementation(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    debugImplementation(libs.androidx.compose.ui.tooling)
    // Compose 仪器测试需要一个独立宿主 Activity，仅加入 debug 变体。
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.3.0")
    // JVM 单测使用真实 org.json 实现（android.jar 内为抛异常的 stub）
    testImplementation("org.json:json:20240303")
    // 在电脑上用真实 Compose 代码渲染界面截图（Robolectric 原生绘制），不用模拟器。
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.concurrent:concurrent-futures:1.2.0")
}

// Align concurrent-futures version: espresso 3.7.0 requires 1.2.0
dependencies {
    constraints {
        implementation("androidx.concurrent:concurrent-futures:1.2.0") {
            because("test dependencies (espresso 3.7.0) require 1.2.0")
        }
    }
}

// Release 正式包 DEX 寄存器门禁：DEX 单方法常规寄存器上限 256，巨型 Composable 经 R8 内联超标会生成错乱指令导致正式包闪退。
// 仅扫描本包下携带 Composer 参数的 Composable 方法与 lambda，超 250 直接阻断 release/offline 打包。
fun registerComposableRegisterCheck(taskName: String, minifyTaskName: String, dexSubdir: String) =
    tasks.register(taskName) {
        group = "verification"
        description = "Verify no Composable method in $minifyTaskName exceeds the safe DEX register limit (250)."
        dependsOn(minifyTaskName)
        val maxAllowedRegisters = 250
        val dexDirProvider = layout.buildDirectory.dir(dexSubdir)
        val sdkDirectory = android.sdkDirectory
        val buildToolsVer = android.buildToolsVersion
        inputs.dir(dexDirProvider)
        doLast {
            val dexFiles = dexDirProvider.get().asFile
                .listFiles { f -> f.isFile && f.extension == "dex" }
                ?.sortedBy { it.name }
                .orEmpty()
            check(dexFiles.isNotEmpty()) { "No DEX files found under ${dexDirProvider.get().asFile}" }

            val btDir = File(sdkDirectory, "build-tools/$buildToolsVer")
            val dexdump = listOf("dexdump.exe", "dexdump").map { File(btDir, it) }.firstOrNull { it.isFile }
                ?: error("dexdump not found in ${btDir.absolutePath}")

            val classRe = Regex("""Class descriptor\s*:\s*'([^']+)'""")
            val nameRe = Regex("""^\s+name\s*:\s*'([^']+)'""")
            val typeRe = Regex("""^\s+type\s*:\s*'([^']+)'""")
            val regsRe = Regex("""^\s+registers\s*:\s*(\d+)""")

            val composables = mutableListOf<Triple<Int, String, String>>()
            for (dex in dexFiles) {
                val proc = ProcessBuilder(dexdump.absolutePath, "-h", dex.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                var curClass = ""
                var curName = ""
                var curType = ""
                proc.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        classRe.find(line)?.let { curClass = it.groupValues[1]; curName = ""; curType = ""; continue }
                        if (!curClass.startsWith("Lcom/kingzcheung/xime/")) continue
                        nameRe.find(line)?.let { curName = it.groupValues[1]; curType = ""; continue }
                        typeRe.find(line)?.let { curType = it.groupValues[1]; continue }
                        regsRe.find(line)?.let { m ->
                            if ("Landroidx/compose/runtime/Composer;" in curType) {
                                composables += Triple(m.groupValues[1].toInt(), curClass, curName)
                            }
                        }
                    }
                }
                val exit = proc.waitFor()
                check(exit == 0) { "dexdump failed (exit=$exit) on ${dex.name}" }
            }

            val violations = composables.filter { it.first > maxAllowedRegisters }.sortedByDescending { it.first }
            val top = composables.sortedByDescending { it.first }.take(5)
            val topSummary = top.joinToString(", ") { (r, c, n) -> "${c.substringAfterLast('/').removeSuffix(";")}.$n=$r" }
            if (violations.isNotEmpty()) {
                val details = violations.joinToString("\n") { (r, c, n) -> "  - regs=$r (> $maxAllowedRegisters): $c::$n" }
                throw GradleException(
                    "DEX Composable register limit exceeded in $taskName (limit=$maxAllowedRegisters, DEX hard cliff=256):\n$details\n" +
                        "请拆分过大的 Composable 分支或在 app/proguard-rules.pro 钉住对应类防止 R8 过度内联。"
                )
            }
            logger.lifecycle("$taskName: OK (limit=$maxAllowedRegisters, top: $topSummary)")
        }
    }

val verifyReleaseComposableRegisters = registerComposableRegisterCheck(
    taskName = "verifyReleaseComposableRegisters",
    minifyTaskName = "minifyReleaseWithR8",
    dexSubdir = "intermediates/dex/release/minifyReleaseWithR8",
)
val verifyOfflineComposableRegisters = registerComposableRegisterCheck(
    taskName = "verifyOfflineComposableRegisters",
    minifyTaskName = "minifyOfflineWithR8",
    dexSubdir = "intermediates/dex/offline/minifyOfflineWithR8",
)

tasks.matching { it.name == "assembleRelease" }.configureEach {
    dependsOn(verifyReleaseComposableRegisters)
}
tasks.matching { it.name == "assembleOffline" }.configureEach {
    dependsOn(verifyOfflineComposableRegisters)
}
