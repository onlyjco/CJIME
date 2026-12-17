package com.kingzcheung.xime.ui.settings

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.stats.MilestoneSponsorSnapshot
import com.kingzcheung.xime.stats.TypingMonthlyReportCalculator
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/** 全项目统一的赞助实心红心颜色。 */
internal val SponsorHeartRed = Color(0xFFE53935)

internal enum class SponsorChannel(
    val label: String,
    val accentHex: Long,
    @DrawableRes val qrDrawableRes: Int,
    val fileName: String,
) {
    WECHAT(
        label = "微信赞赏",
        accentHex = 0xFF07C160,
        qrDrawableRes = R.drawable.donate_qr_wechat,
        fileName = "CJ输入法_微信赞赏码.png",
    ),
    ALIPAY(
        label = "支付宝赞赏",
        accentHex = 0xFF1677FF,
        qrDrawableRes = R.drawable.donate_qr_alipay,
        fileName = "CJ输入法_支付宝赞赏码.png",
    ),
}

/**
 * 赞助状态、终生一次里程碑弹窗记录与月报自动弹出记录（完全互相独立解耦）：
 * - [KEY_SUPPORTER_MARKED]：用户主动标记「我已赞助」，用于跳过后续主动里程碑弹窗，不影响月报照常弹出，也不隐藏月报底部外显码。
 * - [KEY_MILESTONE_SPONSOR_SHOWN]：深度使用 1–2 周里程碑弹窗已弹过标记（终生最多主动弹一次）。
 * - [KEY_MONTHLY_REPORT_DISMISSED_YM]：某个月的自动弹出月报已展示过的 YYYYMM，与捐赠状态完全无关。
 */
internal object SponsorSupportPreferences {
    /** 渠道构建开关：自发版/酷安/GitHub 默认开启；如需上架限制第三方打赏的商店可在此一键关闭。 */
    const val ENABLED = true

    const val KEY_SUPPORTER_MARKED = "sponsor_supporter_marked"
    const val KEY_MILESTONE_SPONSOR_SHOWN = "sponsor_milestone_popup_shown"
    const val KEY_MONTHLY_REPORT_DISMISSED_YM = "typing_monthly_report_dismissed_ym"
    const val KEY_DEBUG_FORCE_TOOLBAR_ALERT = "debug_force_toolbar_alert"

    const val ALIPAY_QR_URL = "https://qr.alipay.com/tsx14878flu0nimiuct2p69"
    private const val ALIPAY_PACKAGE = "com.eg.android.AlipayGphone"
    private const val WECHAT_PACKAGE = "com.tencent.mm"

    fun isSupporter(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_SUPPORTER_MARKED, false)

    fun setSupporter(context: Context, supporter: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_SUPPORTER_MARKED, supporter)
            .apply()
    }

    fun isMilestonePopupShown(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_MILESTONE_SPONSOR_SHOWN, false)

    fun markMilestonePopupShown(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_MILESTONE_SPONSOR_SHOWN, true)
            .apply()
    }

    fun lastAutoShownMonthlyReportYm(context: Context): Int =
        SettingsPreferences.getPrefsPublic(context).getInt(KEY_MONTHLY_REPORT_DISMISSED_YM, 0)

    fun markMonthlyReportAutoShown(context: Context, yearMonthCode: Int) {
        val prev = lastAutoShownMonthlyReportYm(context)
        if (yearMonthCode > prev) {
            SettingsPreferences.getPrefsPublic(context).edit()
                .putInt(KEY_MONTHLY_REPORT_DISMISSED_YM, yearMonthCode)
                .apply()
        }
    }

    /** 仅在测试预览开关开启时生效：手动点亮键盘工具栏 CJ 红标与设置小红点，方便验证提醒视觉。 */
    fun isDebugForceToolbarAlert(context: Context): Boolean =
        OnboardingShowcaseConfig.ALWAYS_SHOW_FOR_TESTING &&
            SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_DEBUG_FORCE_TOOLBAR_ALERT, false)

    fun setDebugForceToolbarAlert(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_DEBUG_FORCE_TOOLBAR_ALERT, enabled)
            .apply()
    }

    internal fun buildAlipayDirectUri(qrUrl: String = ALIPAY_QR_URL): String {
        val encoded = URLEncoder.encode(qrUrl, "UTF-8")
        return "alipays://platformapi/startapp?saId=10000007&qrcode=$encoded"
    }

    suspend fun saveQrToGallery(context: Context, channel: SponsorChannel): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = BitmapFactory.decodeResource(context.resources, channel.qrDrawableRes)
                ?: return@runCatching false
            try {
                val resolver = context.contentResolver
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, channel.fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CJIME")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching false
                    resolver.openOutputStream(uri)?.use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            resolver.delete(uri, null, null)
                            return@runCatching false
                        }
                    } ?: run {
                        resolver.delete(uri, null, null)
                        return@runCatching false
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } else {
                    @Suppress("DEPRECATION")
                    val inserted = MediaStore.Images.Media.insertImage(
                        resolver,
                        bitmap,
                        channel.fileName,
                        "CJ输入法 ${channel.label}",
                    )
                    !inserted.isNullOrBlank()
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(false)
    }

    suspend fun launchAlipayDirectOrSave(context: Context) {
        val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse(buildAlipayDirectUri())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage(ALIPAY_PACKAGE)
        }
        val launched = runCatching {
            context.startActivity(directIntent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(buildAlipayDirectUri())).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
                true
            }.getOrDefault(false)
        }
        if (!launched) {
            val saved = saveQrToGallery(context, SponsorChannel.ALIPAY)
            val msg = if (saved) "未检测到支付宝，已将支付宝收款码保存到相册" else "未检测到支付宝，请使用支付宝扫描屏幕上的二维码"
            withContext(Dispatchers.Main) {
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    suspend fun saveAndOpenWeChatScan(context: Context) {
        val saved = saveQrToGallery(context, SponsorChannel.WECHAT)
        val opened = withContext(Dispatchers.Main) {
            val toastText = if (saved) {
                "微信收款码已保存到相册，请在微信扫一扫中选相册识别"
            } else {
                "正在打开微信，可截图后在扫一扫相册中识别"
            }
            Toast.makeText(context, toastText, Toast.LENGTH_LONG).show()
            try {
                val scanIntent = Intent().apply {
                    component = ComponentName(WECHAT_PACKAGE, "com.tencent.mm.ui.LauncherUI")
                    putExtra("LauncherUI.From.Scaner.Shortcut", true)
                    action = Intent.ACTION_VIEW
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                context.startActivity(scanIntent)
                true
            } catch (_: ActivityNotFoundException) {
                openWeChatFallback(context)
            } catch (_: SecurityException) {
                openWeChatFallback(context)
            } catch (_: Exception) {
                openWeChatFallback(context)
            }
        }
        if (!opened) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    if (saved) "未检测到微信，已将微信收款码保存到相册" else "未检测到微信，请手动扫码支持",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun openWeChatFallback(context: Context): Boolean = runCatching {
        val launch = context.packageManager.getLaunchIntentForPackage(WECHAT_PACKAGE) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        true
    }.getOrDefault(false)
}

/**
 * 可复用的双码赞赏面板核心（用于弹窗、里程碑纪念弹窗和月报底部直接外显）：
 * 微信与支付宝双码并排紧凑显示（纯白底保证扫码率）+ 各自一键存码扫一扫 / 直达支付宝 + 点击二维码单独存图 + 本地「我已赞助」标记。
 */
@Composable
internal fun SponsorQrPanelContent(
    qrSize: Dp = 124.dp,
    supporter: Boolean,
    onSupporterChange: (Boolean) -> Unit,
    footerNote: String = "CJ输入法 开源免费无广告，全部功能无限制，打赏纯属自愿，感谢支持后续维护与词库迭代。",
    showSupporterAction: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SponsorChannel.entries.forEach { channel ->
                val accent = Color(channel.accentHex)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = channel.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1,
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(0.6.dp, Color(0xFFE5E7EB)),
                            modifier = Modifier
                                .size(qrSize)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val ok = SponsorSupportPreferences.saveQrToGallery(context, channel)
                                            Toast.makeText(
                                                context,
                                                if (ok) "已保存${channel.label}码到相册 Pictures/CJIME" else "保存失败，可直接截屏扫码",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                        ) {
                            Image(
                                painter = painterResource(id = channel.qrDrawableRes),
                                contentDescription = channel.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .padding(6.dp)
                                    .background(Color.White),
                            )
                        }
                        Button(
                            onClick = {
                                if (busy) return@Button
                                busy = true
                                scope.launch {
                                    try {
                                        if (channel == SponsorChannel.ALIPAY) {
                                            SponsorSupportPreferences.launchAlipayDirectOrSave(context)
                                        } else {
                                            SponsorSupportPreferences.saveAndOpenWeChatScan(context)
                                        }
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.TwoTone.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (channel == SponsorChannel.ALIPAY) "一键支付宝" else "存码去扫",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "点击二维码可单独存图到相册，或直接扫码支持",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Text(
            text = footerNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (showSupporterAction) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (supporter) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "已标记赞助支持（不再主动弹窗提醒）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TextButton(
                        onClick = {
                            SponsorSupportPreferences.setSupporter(context, false)
                            onSupporterChange(false)
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text("取消标记", style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                TextButton(
                    onClick = {
                        SponsorSupportPreferences.setSupporter(context, true)
                        onSupporterChange(true)
                        Toast.makeText(context, "非常感谢你的赞助支持，之后不再主动弹窗打扰", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("sponsor-mark-supporter"),
                ) {
                    Text("我已赞助（后续不再主动弹窗）", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * 赞助支持弹窗：
 * - [milestone] 为 null：普通入口（设置首页顶栏「赞助」/ 关于页「赞助支持」）；
 * - [milestone] 非空：深度使用 1–2 周里程碑纪念弹窗（终生仅主动弹一次，顶部展示陪伴数据）。
 */
@Composable
internal fun SponsorSupportDialog(
    onDismiss: () -> Unit,
    milestone: MilestoneSponsorSnapshot? = null,
    onSupporterChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var supporter by remember { mutableStateOf(SponsorSupportPreferences.isSupporter(context)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .testTag(if (milestone != null) "milestone-sponsor-dialog" else "sponsor-support-dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (milestone != null) Icons.TwoTone.AutoAwesome else Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = if (milestone != null) MaterialTheme.colorScheme.primary else SponsorHeartRed,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = if (milestone != null) "感谢一路相伴" else "赞助支持 CJ输入法",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }

                if (milestone != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val summary = buildString {
                            append("CJ输入法 已陪伴你活跃 ${milestone.activeDays} 天，累计打出 ${TypingMonthlyReportCalculator.formatCount(milestone.totalChars)} 字")
                            if (milestone.totalCorrections > 0L) {
                                append("，悄悄救回了 ${TypingMonthlyReportCalculator.formatCount(milestone.totalCorrections)} 次手滑错按")
                            }
                            append("。如果它已经成了你的顺手主力，欢迎请作者喝杯咖啡（本提醒终生仅弹出这一次）。")
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                }

                SponsorQrPanelContent(
                    qrSize = 124.dp,
                    supporter = supporter,
                    onSupporterChange = { next ->
                        supporter = next
                        onSupporterChanged(next)
                    },
                )
            }
        }
    }
}
