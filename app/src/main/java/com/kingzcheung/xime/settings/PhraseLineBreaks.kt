package com.kingzcheung.xime.settings

/**
 * 「我的短语」落盘编码。
 * - 换行（发票抬头、地址这类多行短语）：Rime 短语表一行一条，落盘存成 U+2028（行分隔符），
 *   候选上显示成 ↵，上屏时换回换行。
 * - 首字符 `#`（如 `#R`、`#TODO`）：Rime tabledb 与本地解析器都会把 `#` 开头的行当注释跳过，
 *   落盘时在首位补不可见的词连接符 U+2060（非空白字符，不会被 trim 去掉，librime 按正常词条读取），
 *   显示、编辑和上屏时剥离该前缀还原为原始 `#...`。
 */
object PhraseLineBreaks {
    /** 短语表里代替换行的字符。 */
    const val STORED = ' '

    /** 候选栏、短语列表里显示的换行。 */
    const val SHOWN = '↵'

    /** 防止 `#` 开头短语被 tabledb/解析器当作注释行的前导转义符（WORD JOINER，非空白）。 */
    const val LEADING_HASH_ESCAPE = '\u2060'
    private const val ESCAPED_HASH = "${LEADING_HASH_ESCAPE}#"

    /** 写进短语表：统一换行与制表符，并对行首 `#` 做幂等转义。 */
    fun stored(text: String): String {
        val singleLine = text.replace("\r\n", "\n").replace('\r', '\n').replace('\n', STORED).replace('\t', ' ')
        return if (singleLine.startsWith('#')) "$LEADING_HASH_ESCAPE$singleLine" else singleLine
    }

    /** 上屏、编辑框里用：还原整串内所有转义 `#`（含九键分段拼接出的中间片段）与真实换行。 */
    fun typed(text: String): String {
        val unescaped = unwrapLeadingHash(text)
        return if (STORED in unescaped) unescaped.replace(STORED, '\n') else unescaped
    }

    /** 候选、列表里显示：还原整串内所有转义 `#`，[STORED] 显示成 [SHOWN]，候选栏还是一行。 */
    fun shown(text: String): String {
        val unescaped = unwrapLeadingHash(text)
        return if (STORED in unescaped) unescaped.replace(STORED, SHOWN) else unescaped
    }

    /** 导出到 TSV 文件：剥离内部 `#` 转义符（不向用户暴露 U+2060），保留单行换行标记 [STORED]。 */
    fun exported(text: String): String = unwrapLeadingHash(text)

    private fun unwrapLeadingHash(text: String): String =
        if (ESCAPED_HASH in text) text.replace(ESCAPED_HASH, "#") else text
}
