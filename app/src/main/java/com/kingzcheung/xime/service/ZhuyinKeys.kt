package com.kingzcheung.xime.service

/**
 * 注音（大千）键：键帽是注音符号，cyime_zhuyin 方案的拼写是大千式键盘的 ASCII 键码（ㄅ=1 ㄆ=q ㄇ=a …）。
 * 声调 ˊˇˋ˙ 是 6 3 4 7，第一声是空格。
 */
internal object ZhuyinKeys {
    private const val SYMBOLS = "ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙"
    private const val CODES = "1qaz2wsxedcrfv5tgbyhnujm8ik,9ol.0p;/-6347"
    private const val PHONETIC_CODES = "1qaz2wsxedcrfv5tgbyhnujm8ik,9ol.0p;/-"
    private const val TONES = " 6347"

    /** 注音符号的大千键码；不是注音符号返回 null。 */
    fun code(key: String): Char? = key.singleOrNull()?.let { SYMBOLS.indexOf(it) }?.takeIf { it >= 0 }?.let(CODES::get)

    fun isTone(code: Char): Boolean = code in TONES

    /**
     * 实体键盘上不是字母的大千键：数字行和 , . / ; -（ㄅㄉˇˋㄓˊ˙ㄚㄞㄢ、ㄝㄡㄥㄤㄦ）。字母键本来就交给 Rime。
     * 实体键盘照大千键位打（jp4wu = ㄨㄣˋㄊㄧ 問題），这些键不能当选候选、翻页或标点。
     */
    fun isHardwareSymbolCode(key: String): Boolean = key.length == 1 && key[0] in "1234567890,./;-"

    /**
     * 屏幕键盘打字中按回车是不是上屏高亮的候选（同实体键盘回车、Rime 注音、Gboard 注音）：注音、在打字、有候选。
     * 没有候选（方案没转出来）时照旧上屏屏上的注音符号，见 rawCompositionCommitText。
     */
    fun enterSelectsCandidate(zhuyin: Boolean, composing: Boolean, candidateCount: Int): Boolean =
        zhuyin && composing && candidateCount > 0

    /** 声调只跟在音节后面：没打字、刚打过声调或分隔符时不收。 */
    fun takesTone(input: String): Boolean = input.isNotEmpty() && input.last() !in TONES && input.last() != '\''

    /** 停顿整句重排（t9_rerank）允许的注音原始大千输入串。 */
    fun isPauseRefinableInput(input: String): Boolean =
        input.isNotEmpty() && input.all { it in CODES || it == ' ' || it == '\'' }

    /**
     * 兜底把未经过 Rime translator/preedit_format 转换的大千 ASCII 键码（如打长句中途按歪、
     * 落入 fallback_segmentor 或仅覆盖前半段时裸露的尾段字母）统一转为注音符号显示：
     * - 仅跟在未转换大千声韵母键码后的空格是原始第一声，转成「ˉ」；
     * - 已转换注音/汉字后面的空格保持为音节分隔符；
     * - 原始分隔符「'」转成空格，其余汉字/已转换注音原样保留。
     */
    fun formatPreedit(preedit: String): String {
        if (preedit.isEmpty()) return preedit
        var needsConversion = false
        for (ch in preedit) {
            if (ch == '\'' || ch in CODES) {
                needsConversion = true
                break
            }
        }
        if (!needsConversion) return preedit
        val sb = StringBuilder(preedit.length)
        var prevRaw = '\u0000'
        for (ch in preedit) {
            when {
                ch == '\'' -> sb.append(' ')
                ch == ' ' -> sb.append(if (prevRaw in PHONETIC_CODES) 'ˉ' else ' ')
                else -> {
                    val idx = CODES.indexOf(ch)
                    sb.append(if (idx >= 0) SYMBOLS[idx] else ch)
                }
            }
            prevRaw = ch
        }
        return sb.toString()
    }
}
