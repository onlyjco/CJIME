package com.kingzcheung.xime.settings

import com.kingzcheung.xime.ui.keyboard.numberRowShiftSymbol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 开了「数字行」时的角标（用户 11-01 定）：数字行和电脑键帽一样带 ! @ # …，第二、三排不变；关着时和原来一模一样。
 * 用户 11-11「开启数字行多了一堆乱七八糟的符号」：日语不再重复画数字。
 * 用户 11-15：第一排不能空着，下方照旧 ! @ # …，上方放别处没有的符号（各套布局见 CornerVariantSymbolsTest）。
 */
class NumberRowCornerSymbolsTest {
    private val letters = QwertySwipeSymbols.keys.map(Char::toString)
    private val firstRow = QwertySwipeSymbols.rows[0].map(Char::toString)

    @Test fun `number keys carry the pc shift symbols and follow the digit`() {
        assertEquals("!@#$%^&*()", "1234567890".map { numberRowShiftSymbol(it.toString()) }.joinToString(""))
        // 自己加进数字行的符号、短语没有角标。
        assertNull(numberRowShiftSymbol("@"))
        assertNull(numberRowShiftSymbol("，"))
    }

    @Test fun `number row keeps all 26 corner symbols identical to base layout`() {
        for (english in listOf(false, true)) {
            for (key in letters) {
                assertEquals(QwertySwipeSymbols.up(english, numberRow = false).getValue(key),
                    QwertySwipeSymbols.up(english, numberRow = true).getValue(key))
                assertEquals(QwertySwipeSymbols.down(english, numberRow = false).getValue(key),
                    QwertySwipeSymbols.down(english, numberRow = true).getValue(key))
            }
        }
    }

    @Test fun `japanese first row stops repeating the digits only while the number row is on`() {
        val q = KeyGestureConfig(tap = GestureDef(label = "q", value = "q"), swipeUp = GestureDef(label = "1", value = "1"))
        val a = KeyGestureConfig(swipeUp = GestureDef(label = "@", value = "@"))
        try {
            KeysConfigHelper.numberRowCorners = false
            assertEquals(q, KeysConfigHelper.withoutNumberRowDigits("q", q))
            KeysConfigHelper.numberRowCorners = true
            val stripped = KeysConfigHelper.withoutNumberRowDigits("q", q)
            assertEquals("", stripped.swipeUp!!.label)
            assertEquals(com.kingzcheung.xime.keyboard.GestureAction.NONE, stripped.swipeUp!!.action)
            assertEquals(q.tap, stripped.tap)
            // 不是数字的角标、不在第一排的键照旧。
            assertEquals(a, KeysConfigHelper.withoutNumberRowDigits("a", a))
            val p = KeyGestureConfig(swipeUp = GestureDef(label = "※", value = "※"))
            assertEquals(p, KeysConfigHelper.withoutNumberRowDigits("p", p))
        } finally {
            KeysConfigHelper.numberRowCorners = false
        }
    }
}
