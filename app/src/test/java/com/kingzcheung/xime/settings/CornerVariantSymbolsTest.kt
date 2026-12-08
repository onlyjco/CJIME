package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 上下角标只保留「不开数字行 / 开启数字行」两套（隐藏一侧只决定显不显示，不再另切单侧符号表），
 * 每格可设跟随全角半角，设置页能整排输入。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CornerVariantSymbolsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)
    private val letters = QwertySwipeSymbols.keys.map(Char::toString)
    private val firstRow = QwertySwipeSymbols.rows[0].map(Char::toString)

    @Before fun clean() { prefs.edit().clear().commit() }

    @Test fun `corner switches keep two layouts by number row and describe visibility accurately`() {
        assertEquals(CornerVariant.BOTH, CornerVariant.of(numberRow = false, up = true, down = true))
        assertEquals(CornerVariant.BOTH, CornerVariant.of(false, true, false))
        assertEquals(CornerVariant.BOTH, CornerVariant.of(false, false, true))
        assertEquals(CornerVariant.BOTH, CornerVariant.of(false, false, false))
        assertEquals(CornerVariant.NR_BOTH, CornerVariant.of(true, true, true))
        assertEquals(CornerVariant.NR_BOTH, CornerVariant.of(true, true, false))
        assertEquals(CornerVariant.NR_BOTH, CornerVariant.of(true, false, true))
        assertEquals(CornerVariant.NR_BOTH, CornerVariant.of(true, false, false))
        assertEquals(2, CornerVariant.entries.map { it.id }.toSet().size)

        assertEquals("不开数字行，上下角标都显示", CornerVariant.displayLabel(false, showUp = true, showDown = true))
        assertEquals("不开数字行，仅显示上角标", CornerVariant.displayLabel(false, showUp = true, showDown = false))
        assertEquals("不开数字行，仅显示下角标", CornerVariant.displayLabel(false, showUp = false, showDown = true))
        assertEquals("不开数字行，上下角标均隐藏", CornerVariant.displayLabel(false, showUp = false, showDown = false))
        assertEquals("开数字行，上下角标均隐藏", CornerVariant.displayLabel(true, showUp = false, showDown = false))
    }

    @Test fun `no shown slot is empty in any layout`() {
        for (english in listOf(false, true)) for (variant in CornerVariant.entries) for (key in letters) {
            if (variant.showsUp) assertTrue("$variant english=$english $key 上方有符号",
                QwertySwipeSymbols.up(english, variant).getValue(key).isNotEmpty())
            if (variant.showsDown) assertTrue("$variant english=$english $key 下方有符号",
                QwertySwipeSymbols.down(english, variant).getValue(key).isNotEmpty())
        }
    }

    @Test fun `number row layout replaces first row digits with symbols`() {
        for (english in listOf(false, true)) {
            assertEquals("1234567890", firstRow.joinToString("") { QwertySwipeSymbols.up(english, CornerVariant.BOTH).getValue(it) })
            for (key in firstRow) {
                assertTrue(QwertySwipeSymbols.up(english, CornerVariant.NR_BOTH).getValue(key).none(Char::isDigit))
                assertTrue(QwertySwipeSymbols.down(english, CornerVariant.NR_BOTH).getValue(key).none(Char::isDigit))
            }
        }
    }

    @Test fun `follow width swaps a paired symbol and leaves the rest alone`() {
        assertEquals("(", QwertySwipeSymbols.width("（", false))
        assertEquals("（", QwertySwipeSymbols.width("（", true))
        assertEquals("（", QwertySwipeSymbols.width("(", true))
        assertEquals("_", QwertySwipeSymbols.width("—", false))
        assertEquals("/", QwertySwipeSymbols.width("、", false))
        for (fixed in listOf("@", "…", "#", "1", "", "你好")) {
            assertFalse(QwertySwipeSymbols.hasWidthPair(fixed))
            assertEquals(fixed, QwertySwipeSymbols.width(fixed, true))
            assertEquals(fixed, QwertySwipeSymbols.width(fixed, false))
        }
        val follows = setOf("down.o")
        fun down(full: Boolean?, set: Set<String> = follows) = QwertySwipeSymbols.apply("o", null, emptyMap(), null,
            variant = CornerVariant.BOTH, follows = set, fullWidth = full)!!.swipeDown!!
        assertEquals("（", down(true).value)
        assertEquals("(", down(false).value)
        // 键上印的和上屏的是同一个。
        assertEquals("(", down(false).label)
        // 设置页（fullWidth = null）看到存着的原样；没打开跟随的格子不变。
        assertEquals("（", down(null).value)
        assertEquals("（", down(false, emptySet()).value)
    }

    @Test fun `follow width has no implicit presets and honors explicit overrides`() {
        for (variant in CornerVariant.entries) {
            assertEquals(emptySet<String>(), QwertySwipeSymbols.followPreset(true, variant))
            assertEquals(emptySet<String>(), QwertySwipeSymbols.followPreset(false, variant))
        }
        val effective = QwertySwipeSymbols.follows(false, CornerVariant.BOTH, mapOf("up.g" to false, "down.f" to true))
        assertFalse("up.g" in effective)
        assertTrue("down.f" in effective)
        assertEquals(emptySet<String>(), QwertySwipeSymbols.follows(true, CornerVariant.BOTH, mapOf("down.f" to true)))
    }

    @Test fun `each layout is stored on its own`() {
        prefs.edit().putString("qwerty_symbols_zh_up.a", "★").putString("qwerty_symbols_zh_nr:up.a", "☆")
            .putStringSet("qwerty_symbol_follow_zh_nr", setOf("up.g=0", "down.f=1")).commit()
        assertEquals(mapOf("up.a" to "★"), QwertySwipeSymbols.load(app, false))
        assertEquals(mapOf("up.a" to "☆"), QwertySwipeSymbols.load(app, false, CornerVariant.NR_BOTH))
        assertEquals(emptyMap<String, String>(), QwertySwipeSymbols.load(app, true, CornerVariant.NR_BOTH))
        assertEquals(mapOf("up.g" to false, "down.f" to true), QwertySwipeSymbols.loadFollows(app, false, CornerVariant.NR_BOTH))
        assertEquals(emptyMap<String, Boolean>(), QwertySwipeSymbols.loadFollows(app, false, CornerVariant.BOTH))
    }

    @Test fun `the old shared edits are carried into the number row layout once`() {
        // 以前只有一份修改：A 上方改成 ★，S 下方改成 ☆；第一排存着旧预设（Q 上 1、Q 下 +）和自己改的（W 上 ♥）。
        prefs.edit().putString("qwerty_symbols_zh_up.a", "★").putString("qwerty_symbols_zh_down.s", "☆")
            .putString("qwerty_symbols_zh_up.q", "1").putString("qwerty_symbols_zh_down.q", "+")
            .putString("qwerty_symbols_zh_up.w", "♥").commit()
        QwertySwipeSymbols.adoptVariants(app)
        // 开数字行：全带上，第一排的旧预设不带。
        assertEquals(mapOf("up.a" to "★", "down.s" to "☆", "up.w" to "♥"), QwertySwipeSymbols.load(app, false, CornerVariant.NR_BOTH))
        // 原来那一套不动；只做一次，之后在原来那套里的修改不再带过去。
        assertEquals("★", QwertySwipeSymbols.load(app, false).getValue("up.a"))
        prefs.edit().putString("qwerty_symbols_zh_up.d", "◆").commit()
        QwertySwipeSymbols.adoptVariants(app)
        assertFalse("up.d" in QwertySwipeSymbols.load(app, false, CornerVariant.NR_BOTH))
    }

    @Test fun `a whole row is written as one line`() {
        assertEquals("1234567890", SymbolRowText.format("1234567890".map(Char::toString)))
        // 空着的格子就是一个空格（用户 11-19：不用打 □）。
        assertEquals("（） 、", SymbolRowText.format(listOf("（", "）", "", "、")))
        assertEquals(listOf("（", "）", "", "、"), SymbolRowText.parse("（） 、", 4))
        // 前后的空格不去掉，它们也是空位；全角空格一样。
        assertEquals(listOf("", "a", "", ""), SymbolRowText.parse(" a  ", 4))
        assertEquals(listOf("a", "", "b"), SymbolRowText.parse("a\u3000b", 3))
        assertEquals(listOf("", "", ""), SymbolRowText.parse("   ", 3))
        // 写少了后面空着，写多了丢掉。
        assertEquals(listOf("a", "b", ""), SymbolRowText.parse("ab", 3))
        assertEquals(listOf("a", "b"), SymbolRowText.parse("abc", 2))
        assertEquals(4, SymbolRowText.cellCount("a b "))
        // 短语用「」括起来算一格；「」里只有一个字或没有字时，「」是普通符号。
        assertEquals("「你好」! ", SymbolRowText.format(listOf("你好", "!", "")))
        assertEquals(listOf("你好", "!", ""), SymbolRowText.parse("「你好」! ", 3))
        assertEquals(listOf("「", "」", "a"), SymbolRowText.parse("「」a", 3))
        assertEquals(listOf("「", "，", "」"), SymbolRowText.parse("「，」", 3))
        assertEquals(listOf("「", "a", "", "b"), SymbolRowText.parse("「a b」", 4))
        // 表情这类占两个 char 的字符算一格。
        assertEquals(listOf("😀", "a"), SymbolRowText.parse("😀a", 2))
        assertEquals(listOf("", "", ""), SymbolRowText.parse("", 3))
        // 写出来再读回去不变。
        val row = listOf("“", "", "你好", "\\", "", "「", "")
        assertEquals(row, SymbolRowText.parse(SymbolRowText.format(row), row.size))
    }
}
