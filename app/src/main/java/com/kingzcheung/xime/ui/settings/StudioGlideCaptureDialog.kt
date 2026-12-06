package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.glide.GlideSampleRecorder
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.ExportSaveException
import com.kingzcheung.xime.settings.RimeExportManager
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPOutputStream

private enum class CaptureSchemaOption(
    val label: String,
    val schemaId: String,
    val scheme: DoublePinyinScheme?,
) {
    SHOUDAO("首道双拼", "double_pinyin_shoudao", DoublePinyinScheme.SHOUDAO),
    PINYIN("26键全拼", "pinyin", null),
    FLYPY("小鹤双拼", "double_pinyin_flypy", DoublePinyinScheme.FLYPY),
}

private data class FastCapturePrompt(
    val text: String,
    val syllables: List<String>,
    val category: String,
) {
    fun targetCode(option: CaptureSchemaOption): String {
        val sc = option.scheme ?: return syllables.joinToString("")
        return syllables.joinToString("") { sc.code(it) ?: it }
    }
}

private data class CapturedLine(
    val promptIndex: Int,
    val promptText: String,
    val targetCode: String,
    val pointCount: Int,
    val durationMs: Long,
    val startHit: Boolean,
    val endHit: Boolean,
    val jsonLine: String,
)

/**
 * 20 句自然快滑测试集（10 长句 + 6 中短语 + 4 短词）：
 * 覆盖高速跨排切角、同排连穿、高频日常口语与同键重复场景。
 */
private val FAST_CAPTURE_PROMPTS: List<FastCapturePrompt> = listOf(
    FastCapturePrompt("我们今天晚上一起吃饭", listOf("wo", "men", "jin", "tian", "wan", "shang", "yi", "qi", "chi", "fan"), "长句"),
    FastCapturePrompt("你明天有时间出来看电影吗", listOf("ni", "ming", "tian", "you", "shi", "jian", "chu", "lai", "kan", "dian", "ying", "ma"), "长句"),
    FastCapturePrompt("这个问题我们需要认真讨论一下", listOf("zhe", "ge", "wen", "ti", "wo", "men", "xu", "yao", "ren", "zhen", "tao", "lun", "yi", "xia"), "长句"),
    FastCapturePrompt("刚才在公司忙完了现在准备回家", listOf("gang", "cai", "zai", "gong", "si", "mang", "wan", "le", "xian", "zai", "zhun", "bei", "hui", "jia"), "长句"),
    FastCapturePrompt("如果你有空的话可以给我打个电话", listOf("ru", "guo", "ni", "you", "kong", "de", "hua", "ke", "yi", "gei", "wo", "da", "ge", "dian", "hua"), "长句"),
    FastCapturePrompt("我觉得这次的效果比之前好很多", listOf("wo", "jue", "de", "zhe", "ci", "de", "xiao", "guo", "bi", "zhi", "qian", "hao", "hen", "duo"), "长句"),
    FastCapturePrompt("今天天气真不错我们去公园散步吧", listOf("jin", "tian", "tian", "qi", "zhen", "bu", "cuo", "wo", "men", "qu", "gong", "yuan", "san", "bu", "ba"), "长句"),
    FastCapturePrompt("请问这个地方怎么走可以告诉我吗", listOf("qing", "wen", "zhe", "ge", "di", "fang", "zen", "me", "zou", "ke", "yi", "gao", "su", "wo", "ma"), "长句"),
    FastCapturePrompt("我刚刚收到你的消息马上给你回复", listOf("wo", "gang", "gang", "shou", "dao", "ni", "de", "xiao", "xi", "ma", "shang", "gei", "ni", "hui", "fu"), "长句"),
    FastCapturePrompt("大家周末有什么安排一起出去玩吧", listOf("da", "jia", "zhou", "mo", "you", "shen", "me", "an", "pai", "yi", "qi", "chu", "qu", "wan", "ba"), "长句"),
    FastCapturePrompt("真不好意思", listOf("zhen", "bu", "hao", "yi", "si"), "中短语"),
    FastCapturePrompt("没有关系", listOf("mei", "you", "guan", "xi"), "中短语"),
    FastCapturePrompt("等一下再说", listOf("deng", "yi", "xia", "zai", "shuo"), "中短语"),
    FastCapturePrompt("你先忙吧", listOf("ni", "xian", "mang", "ba"), "中短语"),
    FastCapturePrompt("发给我看看", listOf("fa", "gei", "wo", "kan", "kan"), "中短语"),
    FastCapturePrompt("已经到了", listOf("yi", "jing", "dao", "le"), "中短语"),
    FastCapturePrompt("今天", listOf("jin", "tian"), "短词"),
    FastCapturePrompt("朋友", listOf("peng", "you"), "短词"),
    FastCapturePrompt("工作", listOf("gong", "zuo"), "短词"),
    FastCapturePrompt("谢谢", listOf("xie", "xie"), "短词"),
)

/**
 * 轻量级「自然快滑 20 句采集」弹窗：
 * - 仅在弹窗打开时挂载 [GlideSampleRecorder.listener]，关闭即卸载，平时零内存与零 CPU 开销；
 * - 完整保存原始未抽稀 XYT 触控点与真实 26 键矩形，不拦截起终点漂移或识别失败的轨迹；
 * - 导出 `.jsonl.gz` 至系统「下载」目录（同时在应用私有目录保留副本便于 ADB 拉取分析）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioGlideCaptureDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var schemaOption by remember { mutableStateOf(CaptureSchemaOption.SHOUDAO) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var inputBuffer by remember { mutableStateOf("") }
    var lastStatus by remember { mutableStateOf("请按平时用 Gboard 的自然快滑速度一口气滑完，滑错字不要慢下来、也不用改字") }
    var exportedInfo by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val captured = remember { mutableStateListOf<CapturedLine>() }

    val latestSchema by rememberUpdatedState(schemaOption)
    val latestIndex by rememberUpdatedState(currentIndex)

    DisposableEffect(Unit) {
        val previousListener = GlideSampleRecorder.listener
        GlideSampleRecorder.listener = { stroke ->
            if (stroke.layout == "qwerty" && stroke.xs.size >= 4) {
                val idx = latestIndex
                if (idx in FAST_CAPTURE_PROMPTS.indices) {
                    val prompt = FAST_CAPTURE_PROMPTS[idx]
                    val targetCode = prompt.targetCode(latestSchema)
                    val json = GlideSampleRecorder.rawCaptureJson(
                        stroke = stroke,
                        schema = latestSchema.schemaId,
                        promptIndex = idx,
                        promptText = prompt.text,
                        targetCode = targetCode,
                    )
                    if (json != null) {
                        val n = stroke.xs.size
                        val durMs = (stroke.ts[n - 1] - stroke.ts[0]).coerceAtLeast(0L)
                        val startKey = GlideSampleRecorder.keyAt(stroke.keys, stroke.xs[0], stroke.ys[0])
                        val endKey = GlideSampleRecorder.keyAt(stroke.keys, stroke.xs[n - 1], stroke.ys[n - 1])
                        val startHit = targetCode.isNotEmpty() && startKey == targetCode.first()
                        val endHit = targetCode.isNotEmpty() && endKey == targetCode.last()
                        scope.launch(Dispatchers.Main) {
                            captured.removeAll { it.promptIndex == idx }
                            captured.add(
                                CapturedLine(
                                    promptIndex = idx,
                                    promptText = prompt.text,
                                    targetCode = targetCode,
                                    pointCount = n,
                                    durationMs = durMs,
                                    startHit = startHit,
                                    endHit = endHit,
                                    jsonLine = json,
                                ),
                            )
                            inputBuffer = ""
                            val hitNote = when {
                                startHit && endHit -> "首尾均在键内"
                                !startHit && !endHit -> "首尾均漂移（已保留原轨迹）"
                                !startHit -> "起点漂移（已保留原轨迹）"
                                else -> "终点漂移（已保留原轨迹）"
                            }
                            lastStatus = "已录第 ${idx + 1} 句：${n} 点 / ${durMs} ms / $hitNote"
                            if (currentIndex < FAST_CAPTURE_PROMPTS.lastIndex) {
                                currentIndex += 1
                            } else {
                                currentIndex = FAST_CAPTURE_PROMPTS.size
                            }
                        }
                    }
                }
            }
        }
        onDispose {
            GlideSampleRecorder.listener = previousListener
        }
    }

    val isDone = currentIndex >= FAST_CAPTURE_PROMPTS.size
    val currentPrompt = FAST_CAPTURE_PROMPTS.getOrNull(currentIndex)
    val progress = captured.size.toFloat() / FAST_CAPTURE_PROMPTS.size.toFloat()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .imePadding(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "自然快滑 20 句采集（${captured.size} / ${FAST_CAPTURE_PROMPTS.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "只记录真实原始轨迹用于算法诊断，关闭即释放",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("关闭")
                    }
                }

                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CaptureSchemaOption.entries.forEach { opt ->
                        FilterChip(
                            selected = schemaOption == opt,
                            onClick = {
                                if (schemaOption != opt) {
                                    schemaOption = opt
                                    captured.clear()
                                    currentIndex = 0
                                    inputBuffer = ""
                                    exportedInfo = null
                                    lastStatus = "已切换为 ${opt.label}，请从第 1 句开始自然快滑"
                                }
                            },
                            label = { Text(opt.label, fontSize = 12.sp) },
                        )
                    }
                }

                if (!isDone && currentPrompt != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "第 ${currentIndex + 1} / ${FAST_CAPTURE_PROMPTS.size} 句（${currentPrompt.category}，${currentPrompt.text.length} 字）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = currentPrompt.text,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "目标编码（${schemaOption.label}）：${currentPrompt.targetCode(schemaOption)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = inputBuffer,
                        onValueChange = { inputBuffer = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("点此调出 26 键键盘，直接快滑上面这句") },
                        placeholder = { Text("滑错字不用管，抬手即自动跳下一句") },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "20 句已采集完成（有效记录 ${captured.size} 条）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "点击下方「导出样本」生成 .jsonl.gz 文件，直接发给助手即可做真实快滑复算。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Text(
                    text = lastStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                exportedInfo?.let { info ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = info,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = currentIndex > 0,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        onClick = {
                            val prev = (currentIndex - 1).coerceAtLeast(0)
                            captured.removeAll { it.promptIndex == prev }
                            currentIndex = prev
                            inputBuffer = ""
                            lastStatus = "已回退到第 ${prev + 1} 句，请重滑"
                        },
                    ) {
                        Text("重滑上一句", fontSize = 12.sp)
                    }
                    if (!isDone) {
                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            onClick = {
                                inputBuffer = ""
                                currentIndex = (currentIndex + 1).coerceAtMost(FAST_CAPTURE_PROMPTS.size)
                                lastStatus = "已跳过上一句"
                            },
                        ) {
                            Text("跳过", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = captured.isNotEmpty() && !exporting,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        onClick = {
                            exporting = true
                            val snapshot = captured.sortedBy { it.promptIndex }.map { it.jsonLine }
                            scope.launch(Dispatchers.IO) {
                                val result = exportFastCaptureLines(context, snapshot)
                                withContext(Dispatchers.Main) {
                                    exporting = false
                                    result.onSuccess { msg ->
                                        exportedInfo = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        if (err is ExportSaveException) {
                                            RimeExportManager.shareSingleFile(context, err.kept)
                                        } else {
                                            val msg = "导出失败：${err.message ?: "未知错误"}"
                                            exportedInfo = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        },
                    ) {
                        Text(if (exporting) "导出中..." else "导出样本 (${captured.size})", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun exportFastCaptureLines(context: Context, lines: List<String>): Result<String> {
    if (lines.isEmpty()) return Result.failure(IllegalStateException("暂无可导出的快滑记录"))
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val fileName = "cjime-glide-fast-capture-$stamp.jsonl.gz"
    val tmp = File(context.cacheDir, fileName)
    val backupDir = File(context.filesDir, "glide_fast_capture").apply { mkdirs() }
    val backupFile = File(backupDir, fileName)
    return try {
        GZIPOutputStream(FileOutputStream(tmp)).bufferedWriter(Charsets.UTF_8).use { writer ->
            for (line in lines) {
                writer.write(line)
                writer.newLine()
            }
        }
        tmp.copyTo(backupFile, overwrite = true)
        val res = RimeExportManager.exportPreparedFile(context, tmp, "application/gzip")
        val err = res.exceptionOrNull()
        if (res.isSuccess) {
            Result.success("已导出 ${lines.size} 条自然快滑样本至「下载/${res.getOrNull()?.fileName ?: fileName}」")
        } else if (err != null) {
            Result.failure(err)
        } else {
            Result.success("已保存 ${lines.size} 条样本至 ${backupFile.name}")
        }
    } catch (t: Throwable) {
        runCatching { tmp.delete() }
        Result.failure(t)
    }
}
