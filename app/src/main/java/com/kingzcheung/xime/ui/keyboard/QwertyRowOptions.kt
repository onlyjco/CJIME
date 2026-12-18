package com.kingzcheung.xime.ui.keyboard

/**
 * 注音键盘的逗号键长按出的标点气泡（xime.yaml keyboard.zhuyin 的 "'" long_press，注音用户 11-26 要直角引号）。
 * 空格两侧的标点键不读按键配置，所以要单独接上；别的布局、英文状态照旧没有长按气泡。
 */
internal fun zhuyinCommaLongPressItems(zhuyin: Boolean, ascii: Boolean,
    gesture: com.kingzcheung.xime.settings.KeyGestureConfig?): List<String>? =
    if (!zhuyin || ascii) null
    else gesture?.longPress?.takeIf { it.display == "bubble" }?.values?.map { it.label }?.filter { it.isNotEmpty() }
        ?.ifEmpty { null }

/** 空格两侧的一个标点键：点按输入 [primary]，滑动输入 [alternate]。 */
internal data class SpacePunctuationKey(val primary: String, val alternate: String)

/**
 * 空格左侧逗号、右侧句号，各自独立开关；整个键盘只有这两个键跟随全角/半角。
 * - 两个都开：点按输入当前宽度，滑动输入另一种宽度（日文的全角逗号是 、）。
 * - 只开一个：角标（滑动/长按）换成缺的那个符号，同宽度，保证逗号句号都能打（默认只开逗号）。
 * 英文输入不分全角半角：两个都开时只有 , 和 .，没有副字符；只开一个时角标是另一个。
 */
internal fun spacePunctuationKeys(comma: Boolean, period: Boolean, fullWidth: Boolean, english: Boolean = false,
    japanese: Boolean = false): Pair<SpacePunctuationKey?, SpacePunctuationKey?> {
    val fullComma = if (japanese) "、" else "，"
    val wide = fullWidth && !english
    val commaText = if (wide) fullComma else ","
    val periodText = if (wide) "。" else "."
    if (comma != period) {
        return if (comma) Pair(SpacePunctuationKey(commaText, periodText), null)
        else Pair(null, SpacePunctuationKey(periodText, commaText))
    }
    if (!comma) return Pair(null, null)
    val commaKey = when {
        english -> SpacePunctuationKey(",", "")
        fullWidth -> SpacePunctuationKey(fullComma, ",")
        else -> SpacePunctuationKey(",", fullComma)
    }
    val periodKey = when {
        english -> SpacePunctuationKey(".", "")
        fullWidth -> SpacePunctuationKey("。", ".")
        else -> SpacePunctuationKey(".", "。")
    }
    return Pair(commaKey, periodKey)
}

/** 拼音的音节分隔符，Rime 方案的 delimiter 里就是它（xi'an）。 */
internal const val SYLLABLE_SEPARATOR = "'"

/**
 * 组码分词（含「Shift 键分词」与中文组码中输入半角 '）：
 * 支持中文全拼、双拼（editablePinyin）以及以 ' 为分词符的仓颉/速成与五笔方案；
 * 英文、日文、注音等不适用。
 */
internal fun syllableSplitActive(setting: Boolean, ascii: Boolean, profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    setting && !ascii && profile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
        (profile.capabilities.editablePinyin ||
            profile.scheme in setOf(
                com.kingzcheung.xime.settings.InputScheme.CANGJIE,
                com.kingzcheung.xime.settings.InputScheme.WUBI,
                com.kingzcheung.xime.settings.InputScheme.WUBI_PINYIN,
            ))

/**
 * 英文（含中文键盘的英文状态）和西、德、法、意语也用「Shift 键分词」开关：
 * 打单词时点按 Shift 输入撇号 '，接进这个词（what's、l'eau，见 apostropheJoinsWord）。英文单词方案（字母先进组字区）、俄语、韩语、越南语不算。
 */
internal fun apostropheSplitActive(setting: Boolean, ascii: Boolean, profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    setting && (ascii || (profile.typesLettersDirectly &&
        com.kingzcheung.xime.service.apostropheJoinsWord(profile.language, "a")))

/** 正在打一个英文（西、德、法、意…）词：光标前是这个词的字母，Shift 键这时是撇号。 */
internal fun typingWord(pending: String): Boolean = pending.lastOrNull()?.isLetter() == true

/**
 * 字母键帽这次显示大写吗（只管显示，送出的字母不变）：「字母键显示大写」一律大写；
 * 「中文键盘字母显示大写」只在中文（非英文模式）时大写，英文照 Shift，一看键帽就知道是中文还是英文。
 */
internal fun letterLabelsUppercase(prefs: KeyboardInputPreferences, ascii: Boolean, profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    prefs.uppercaseKeyLabels || prefs.chineseUppercaseKeyLabels && !ascii &&
        profile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE

/**
 * 「Shift 键分词」（默认关）：只在打拼音时把点按 Shift 换成分词；没在打拼音时、
 * 按住 Shift 打大写、拖到字母上都照旧。生效范围见 [syllableSplitActive]。
 */
internal fun shiftTapTypesSeparator(active: Boolean, composing: Boolean): Boolean = active && composing
