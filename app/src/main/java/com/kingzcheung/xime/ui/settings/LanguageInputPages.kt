package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.AlternateEmail
import androidx.compose.material.icons.twotone.EmojiEmotions
import androidx.compose.material.icons.twotone.FontDownload
import androidx.compose.material.icons.twotone.Functions
import androidx.compose.material.icons.twotone.KeyboardCapslock
import androidx.compose.material.icons.twotone.Link
import androidx.compose.material.icons.twotone.Schedule
import androidx.compose.material.icons.twotone.SpaceBar
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/*
 * 语言与方案 › 中文输入 / 英文输入（11-02 整理设置）：原来都排在「语言与方案」一页里，约 30 行，模糊音 13 行夹在中间；
 * 现在各占一页，语言与方案只留两行入口。各组、各开关原样搬来，名字、说明、存的值和行为都不变。
 */

/** 中文输入：中文输出、拼音纠错、模糊音。 */
@Composable
fun ChineseInputSettingsContent(
    onBack: () -> Unit,
    onOpenDoublePinyin: () -> Unit = {},
) {
    val context = LocalContext.current
    val list = rememberLazyListState()
    val keyboardPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    val searchTarget = SettingsSearchFocus.request
    val showZhuyinSection = remember(context, searchTarget) {
        "cyime_zhuyin" in com.kingzcheung.xime.settings.SchemaManager.getEnabledSchemas(context) ||
            searchTarget?.keys?.any { it == "交错排列注音键盘" || it == "注音" } == true
    }
    KeyboardSettingsScaffold("中文输入", onBack, preview = true, modifier = Modifier.testTag("chinese-input-settings")) { modifier ->
        SettingsSearchAutoScroll(list)
        LazyColumn(modifier = modifier.settingsGutterScroll(list).testTag("chinese-input-settings-list")
            .padding(horizontal = 16.dp, vertical = 8.dp),
            state = list, verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()) {
            item(key = "chinese-output") { ChineseOutputSection() }
            if (showZhuyinSection) item(key = "zhuyin-layout") { ZhuyinLayoutSection(keyboardPrefs) }
            item(key = "chinese-mixed") { ChineseMixedEnglishSection() }
            item(key = "aux-code") {
                SettingsSection(title = "辅助码") {
                    SettingsItem(
                        icon = Icons.TwoTone.Functions,
                        title = "双拼与全拼辅助码",
                        subtitle = "统一在「双拼方案」管理内置/自定义辅助码与外部方案辅助码",
                        onClick = onOpenDoublePinyin,
                        showArrow = true,
                        searchKey = "双拼与全拼辅助码入口",
                    )
                }
            }
            item(key = "neighbor-correction") { NeighborCorrectionSection() }
            item(key = "fuzzy-pinyin") { FuzzyPinyinSection() }
        }
    }
}

@Composable
private fun ZhuyinLayoutSection(input: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences) {
    val context = LocalContext.current
    SettingsSection(title = "注音") {
        SettingsToggleItem(
            Icons.TwoTone.Translate,
            "交错排列注音键盘",
            "切换直列和列交错配置。全尺寸键盘一律采用交错配置。",
            checked = input.zhuyinStaggeredLayout,
            onCheckedChange = {
                com.kingzcheung.xime.settings.SettingsPreferences.setZhuyinStaggeredLayoutEnabled(context, it)
            },
        )
    }
}

/** 英文输入：网址邮箱切英文、自动加空格、邮箱后缀。 */
@Composable
fun EnglishInputSettingsContent(onBack: () -> Unit) {
    val list = rememberLazyListState()
    KeyboardSettingsScaffold("英文输入", onBack, preview = true, modifier = Modifier.testTag("english-input-settings")) { modifier ->
        SettingsSearchAutoScroll(list)
        LazyColumn(modifier = modifier.settingsGutterScroll(list).testTag("english-input-settings-list")
            .padding(horizontal = 16.dp, vertical = 8.dp),
            state = list, verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()) {
            item(key = "english-input") { EnglishInputSection() }
        }
    }
}

@Composable
private fun ChineseOutputSection() {
    val context = LocalContext.current
    val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    val hasCylm = remember(context) {
        val dir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context)
        dir.resolve("cylm_model.lm").isFile && dir.resolve("cylm_lexicon.cylx").isFile
    }
    SettingsSection(title = "中文输出") {
        if (hasCylm) {
            SettingsToggleItem(Icons.TwoTone.Translate, "全拼长句备选",
                "打长句时多给一个整句候选",
                checked = input.cylmLongAlternative, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(cylmLongAlternative = it) } })
            HorizontalDivider()
        }
        SettingsToggleItem(Icons.TwoTone.Translate, "繁体输出",
            "候选和上屏都用繁体字",
            checked = input.traditionalOutput, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(traditionalOutput = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.TRADITIONAL)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, "生僻字",
            "在常用字后面给出中文生僻字",
            checked = input.rareCharacters, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(rareCharacters = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.RARE_CHARACTERS)
        CandidateExtraLegend("rare-characters-legend", "chan", listOf("缠", "馋", "产"), "瀺", input.rareCharacters,
            skipped = true)
        HorizontalDivider()
        // 11-20 从生僻字分出来（他：是日语的字就叫日语的字，是什么就叫什么），各自默认关，候选后面注「日」「韩」「粤」。
        SettingsToggleItem(Icons.TwoTone.FontDownload, "日文汉字",
            "在中文字后面给出日本的字和日本人名地名",
            checked = input.japaneseKanji, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(japaneseKanji = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.JAPANESE_KANJI)
        CandidateExtraLegend("japanese-kanji-legend", "ze", listOf("泽", "则", "责"), "沢", input.japaneseKanji,
            skipped = true)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, "韩文汉字",
            "在中文字后面给出韩国自造的汉字",
            checked = input.koreanHanja, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(koreanHanja = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.KOREAN_HANJA)
        CandidateExtraLegend("korean-hanja-legend", "jia", listOf("家", "加", "假"), "乫", input.koreanHanja,
            skipped = true)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, "粤语字",
            "在中文字后面给出粤语用字",
            checked = input.cantoneseCharacters, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(cantoneseCharacters = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.CANTONESE_CHARACTERS)
        CandidateExtraLegend("cantonese-characters-legend", "qu", listOf("去", "区", "取"), "佢", input.cantoneseCharacters,
            skipped = true)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Schedule, "时间日期候选",
            "打“时间”“日期”“星期”时给出当前时间",
            checked = input.datetimeCandidates, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(datetimeCandidates = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.DATETIME)
        val now = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date()) }
        CandidateExtraLegend("datetime-candidates-legend", "shijian", listOf("时间"), now, input.datetimeCandidates)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.EmojiEmotions, "候选里显示表情",
            "在词后面给出对应的表情",
            checked = input.candidateEmoji, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(candidateEmoji = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.EMOJI)
        CandidateExtraLegend("candidate-emoji-legend", "kaixin", listOf("开心"), "😄", input.candidateEmoji)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.EmojiEmotions, "候选显示全部表情",
            "包含非常用及更多表情（如 🦌、🕴）；关闭时只出常用表情",
            checked = input.candidateAllEmoji, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(candidateAllEmoji = it) } },
            lockMessage = if (input.candidateEmoji) null else "要先打开「候选里显示表情」")
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Functions, "打符号名出符号",
            "打符号的名字时多给一个符号，如 加号 +、摄氏度 ℃、平方 ²、约等于 ≈",
            checked = input.symbolNames, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(symbolNames = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.SYMBOL_NAMES)
        CandidateExtraLegend("symbol-names-legend", "sheshidu", listOf("摄氏度"), "℃", input.symbolNames)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Functions, "希腊字母",
            "打 xita、pi、alpha 时给出 θ、π、α",
            checked = input.greekLetters, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(greekLetters = it) } },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.GREEK_LETTERS)
        CandidateExtraLegend("greek-letters-legend", "pi", listOf("批", "皮"), "π", input.greekLetters)
        HorizontalDivider()
        var smartPunct by remember { mutableStateOf(com.kingzcheung.xime.service.SmartPunctuation.isEnabled(context)) }
        SettingsToggleItem(Icons.TwoTone.Translate, "智能标点",
            "在数字或英文字母后输入标点符号时自动转为半角",
            checked = smartPunct, onCheckedChange = {
                smartPunct = it
                com.kingzcheung.xime.service.SmartPunctuation.setEnabled(context, it)
            })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChineseMixedEnglishSection() {
    val context = LocalContext.current
    val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    SettingsSection(title = "中英混输") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("中文键盘英文候选")
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("中文键盘英文候选", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = when (input.chineseEnglishCandidates) {
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_OFF ->
                        "已关闭：中文模式下隐藏英文单词与内置中英词候选（仍保留自定义短语）"
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_ALL ->
                        "全部英文词：中文模式下可直打任意英文词，26 键生词回车即记，九键/14 键同步「英文词库」，不想要的词可长按压后"
                    else ->
                        "仅常用词：中文模式下保留 ok、wifi、B站 等常用词，26 键生词回车即记，九键/14 键同步「英文词库」，不想要的词可长按压后"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_OFF to "关闭",
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_COMMON to "仅常用词",
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_ALL to "全部英文词",
                ).forEach { (mode, label) ->
                    SettingsChoiceChip(
                        selected = input.chineseEnglishCandidates == mode,
                        onClick = {
                            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) {
                                copy(chineseEnglishCandidates = mode)
                            }
                        },
                        label = { Text(label) },
                    )
                }
            }
        }
        HorizontalDivider()
        SettingsToggleItem(
            Icons.TwoTone.Translate,
            "整句中英混输",
            "支持全拼、双拼与 14 键在中文句子中无缝连打英文单词（如 nihaohello）",
            checked = input.mixedInput,
            onCheckedChange = {
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) {
                    copy(mixedInput = it)
                }
            },
        )
    }
}

/** #101 英文下一词（默认关）；输入法每次按空格时读这个开关，改了马上生效。 */
@Composable
private fun EnglishNextWordToggle() {
    val context = LocalContext.current
    val prefs = remember { com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context) }
    var on by remember { mutableStateOf(prefs.getBoolean(com.kingzcheung.xime.service.EnglishNextWords.PREF_KEY, false)) }
    SettingsToggleItem(Icons.TwoTone.Translate, "英文下一词",
        "英文打完一个词按空格后，候选栏给出常跟在后面的词",
        checked = on, onCheckedChange = {
            on = it
            prefs.edit().putBoolean(com.kingzcheung.xime.service.EnglishNextWords.PREF_KEY, it).apply()
        })
}

/** #404 打开键盘时退出英文（默认关）；输入法每次进输入框时读这个开关。 */
@Composable
private fun LeaveEnglishOnOpenToggle() {
    val context = LocalContext.current
    val prefs = remember { com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context) }
    var on by remember { mutableStateOf(prefs.getBoolean(com.kingzcheung.xime.settings.LeaveEnglishOnOpen.PREF_KEY, false)) }
    SettingsToggleItem(Icons.TwoTone.Translate, "打开键盘时退出英文",
        "换输入框或回到应用时，从英文切回中文等原来的语言",
        checked = on, onCheckedChange = {
            on = it
            prefs.edit().putBoolean(com.kingzcheung.xime.settings.LeaveEnglishOnOpen.PREF_KEY, it).apply()
        })
}

/** 英文拼写纠错（默认开）与可选空格/标点自动纠正（默认关）。 */
@Composable
private fun EnglishSpellCorrectionToggles() {
    val context = LocalContext.current
    var spellOn by remember { mutableStateOf(com.kingzcheung.xime.service.EnglishAutoCorrect.isSpellCorrectionEnabled(context)) }
    var autoOn by remember { mutableStateOf(com.kingzcheung.xime.service.EnglishAutoCorrect.isAutoCorrectEnabled(context)) }
    SettingsToggleItem(
        Icons.TwoTone.Translate,
        "英文拼写纠错",
        "独立于智能联想；输入误触、打反、漏多字或漏空格时在候选栏给出纠正建议",
        checked = spellOn,
        onCheckedChange = {
            spellOn = it
            com.kingzcheung.xime.service.EnglishAutoCorrect.setSpellCorrectionEnabled(context, it)
        },
    )
    if (spellOn) {
        HorizontalDivider()
        SettingsToggleItem(
            Icons.TwoTone.SpaceBar,
            "英文空格自动纠正",
            "高把握错词排在首位、原输入排在次位；按空格或句末标点自动替换，退格一键撤销",
            checked = autoOn,
            onCheckedChange = {
                autoOn = it
                com.kingzcheung.xime.service.EnglishAutoCorrect.setAutoCorrectEnabled(context, it)
            },
        )
    }
}

@Composable
private fun EnglishInputSection() {
    val context = LocalContext.current
    val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    SettingsSection(title = "英文输入") {
        SettingsToggleItem(Icons.TwoTone.Link, "网址、邮箱框自动切英文",
            "在网址和邮箱输入框里自动用英文",
            checked = input.addressFieldsEnglish, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(addressFieldsEnglish = it) } })
        HorizontalDivider()
        LeaveEnglishOnOpenToggle()
        HorizontalDivider()
        EnglishSpellCorrectionToggles()
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.SpaceBar, "选词后自动加空格",
            "英文选词后自动加一个空格",
            checked = input.englishAutoSpace, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(englishAutoSpace = it) } })
        AutoSpaceLegend("english-auto-space-legend", "点 world", "hello world", "|", input.englishAutoSpace)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.KeyboardCapslock, "英文句首自动大写",
            "句号换行后自动切为首字母大写",
            checked = input.englishSentenceCaps, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(englishSentenceCaps = it) } },
            searchKey = "首字母大写")
        HorizontalDivider()
        EnglishNextWordToggle()
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.SpaceBar, "标点后自动加空格",
            "英文打 , . ? ! 后自动加一个空格",
            checked = input.englishPunctuationSpace, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(englishPunctuationSpace = it) } })
        AutoSpaceLegend("english-punctuation-space-legend", "打 ,", "Hello,", "|", input.englishPunctuationSpace)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.AlternateEmail, "打 @ 时给邮箱后缀",
            "打 @ 后给出 gmail.com 等常用后缀",
            checked = input.emailSuffixes, onCheckedChange = { com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.update(context) { copy(emailSuffixes = it) } })
        EmailSuffixLegend(input.emailSuffixes)
    }
}
