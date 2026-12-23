package com.kingzcheung.xime.clipboard

import android.content.Context

/**
 * 「退格不删建议条」：默认关（退格先收起候选栏建议条）；
 * 打开后框里有字时退格或清空会保留建议条，框空后再按退格才收起。
 */
internal const val CLIPBOARD_BAR_KEEP_ON_DELETE_KEY = "keep_bar_on_delete"

internal fun clipboardBarKeepsOnDelete(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE)
        .getBoolean(CLIPBOARD_BAR_KEEP_ON_DELETE_KEY, false)

/**
 * 「候选栏显示刚复制的内容」(用户 11-20 转来的反馈：最新复制的内容要能选不显示)。存在 clipboard_board 里，
 * 默认开 = 以前的样子。关掉后打开键盘不再在候选栏冒出刚复制的文字和图片；新短信验证码有自己的开关，照旧显示。
 */
internal const val CLIPBOARD_SHOW_IN_BAR_KEY = "show_in_candidate_bar"

internal fun clipboardShowsInCandidateBar(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE).getBoolean(CLIPBOARD_SHOW_IN_BAR_KEY, true)

/** 候选栏粘贴胶囊是否自动拆出网址、BV 号与长数字串并排显示（默认关闭）。 */
internal const val CLIPBOARD_SPLIT_IN_BAR_KEY = "split_links_in_candidate_bar"

internal fun clipboardSplitsInCandidateBar(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE).getBoolean(CLIPBOARD_SPLIT_IN_BAR_KEY, false)

/** 上屏常用语标题或触发编码后，是否在候选栏左侧显示替换胶囊（默认开）。 */
internal const val FAVORITE_TRIGGER_CAPSULE_KEY = "favorite_trigger_capsule"

internal fun favoriteTriggerCapsuleEnabled(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE).getBoolean(FAVORITE_TRIGGER_CAPSULE_KEY, true)

/** 候选栏连续复制并排双胶囊的时间门槛（毫秒）：两条未消费记录间隔在此范围内时左右并排显示（左新右旧）。 */
internal const val CONSECUTIVE_COPY_WINDOW_MS = 12_000L

internal data class ClipboardBarChoice(
    val shownText: String,
    val commitText: String,
    val sourceText: String,
    val extracted: Boolean = false,
)

internal data class ClipboardBarPresentation(
    val choices: List<ClipboardBarChoice> = emptyList(),
    /** 左胶囊包含的项数（链接拆分=提取项数；12 秒连续双胶囊=1；单胶囊=0）。 */
    val extractedCount: Int = 0,
    /** 是否为 12 秒内连续两条独立复制（左新右旧），而非单条内容的链接/号码拆分。 */
    val isDualItems: Boolean = false,
) {
    val shownTexts: List<String> get() = choices.map { it.shownText }
}

/**
 * 构建候选栏剪贴板胶囊的展示方案（始终最多 2 个胶囊）：
 * - 短信验证码与普通复制统一按时间倒序排列（左新右旧），相同文本去重保留最新一条；
 * - 若开启「拆分」且最新一条可拆出链接/BV/长数字，优先拆分最新一条（左提取项、右原文）；
 * - 否则若第 2 条未消费记录与最新一条间隔在 [consecutiveWindowMs]（默认 12 秒）内，
 *   左右并排显示两枚独立胶囊（左新右旧）；
 * - 其余情况仅展示最新一条，保持单胶囊。
 */
internal fun buildClipboardBarPresentation(
    items: List<ClipboardItem>,
    splitEnabled: Boolean,
    consecutiveWindowMs: Long = CONSECUTIVE_COPY_WINDOW_MS,
): ClipboardBarPresentation {
    if (items.isEmpty()) return ClipboardBarPresentation()
    val ordered = items
        .sortedByDescending { it.timestamp }
        .distinctBy { it.text }
    val newest = ordered.first()
    fun shownOf(item: ClipboardItem): String =
        if (item.sensitive) ClipboardLinkChoices.SENSITIVE_MASK else item.text

    if (splitEnabled && !newest.sensitive) {
        val extracted = ClipboardLinkChoices.extractedChoices(newest.text)
        if (extracted.isNotEmpty()) {
            val choices = extracted.map {
                ClipboardBarChoice(
                    shownText = it,
                    commitText = it,
                    sourceText = newest.text,
                    extracted = true,
                )
            } + ClipboardBarChoice(
                shownText = newest.text,
                commitText = newest.text,
                sourceText = newest.text,
                extracted = false,
            )
            return ClipboardBarPresentation(
                choices = choices,
                extractedCount = extracted.size,
                isDualItems = false,
            )
        }
    }

    val second = ordered.getOrNull(1)
    if (second != null && (newest.timestamp - second.timestamp) in 0L..consecutiveWindowMs) {
        return ClipboardBarPresentation(
            choices = listOf(
                ClipboardBarChoice(
                    shownText = shownOf(newest),
                    commitText = newest.text,
                    sourceText = newest.text,
                ),
                ClipboardBarChoice(
                    shownText = shownOf(second),
                    commitText = second.text,
                    sourceText = second.text,
                ),
            ),
            extractedCount = 1,
            isDualItems = true,
        )
    }

    return ClipboardBarPresentation(
        choices = listOf(
            ClipboardBarChoice(
                shownText = shownOf(newest),
                commitText = newest.text,
                sourceText = newest.text,
            ),
        ),
        extractedCount = 0,
        isDualItems = false,
    )
}

/** 候选栏要显示的剪贴板条目：验证码在前；[includeCopied] 关掉时只剩验证码。 */
internal fun recentBarItems(sms: ClipboardItem?, copied: List<ClipboardItem>, cutoff: Long,
    includeCopied: Boolean): List<ClipboardItem> =
    listOfNotNull(sms) + if (!includeCopied) emptyList()
    else copied.filter { it.timestamp >= cutoff && !it.consumed && it.text != sms?.text }
