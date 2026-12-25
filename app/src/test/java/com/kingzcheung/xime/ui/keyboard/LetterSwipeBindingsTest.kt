package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class LetterSwipeBindingsTest {
    @Test fun aPhysicalDirectionOverridesOnlyItsOwnKeyAndDirection() {
        val sent = mutableListOf<String>()
        val base = KeyGestureActions("a", { sent += "a" }, {}, {}, {},
            downText = "1", onDown = { sent += it })
        val overrides = mapOf("a.left" to "home", "a.up" to "text:@", "s.right" to "clipboard")
        val bound = base.withLetterSwipes("a", overrides, sent::add)
        bound.onTap()
        bound.onLeft!!()
        bound.onUp!!(bound.upText!!)
        bound.onDown!!("1")
        assertEquals(listOf("a", "home", "text:@", "1"), sent)
        assertNull(bound.onRight)
        assertSame(base, base.withLetterSwipes("b", overrides, sent::add))
    }

    @Test fun mergedKeyBindingsAcceptUpDownAndRejectLeftRight() {
        val parsed = com.kingzcheung.xime.settings.LetterSwipeBindings.parse(
            setOf(
                "qw.up\tcopy",
                "qw.down\ttext:测试",
                "qw.left\tpaste",
                "qw.right\tcut",
                "a.left\thome",
                "abc.up\tcopy",
            )
        )
        assertEquals("copy", parsed["qw.up"])
        assertEquals("text:测试", parsed["qw.down"])
        assertNull(parsed["qw.left"])
        assertNull(parsed["qw.right"])
        assertEquals("home", parsed["a.left"])
        assertNull(parsed["abc.up"])
        assertEquals(
            "测试" to "复制",
            com.kingzcheung.xime.settings.LetterSwipeBindings.cornerLabels(parsed, "qw", reverse = false),
        )
        assertEquals(
            "复制" to "测试",
            com.kingzcheung.xime.settings.LetterSwipeBindings.cornerLabels(parsed, "qw", reverse = true),
        )
    }

    @Test fun scopedChineseBindingsIsolateLayoutsFromQwerty() {
        val scoped = com.kingzcheung.xime.settings.LetterSwipeBindings.parseScoped(
            setOf(
                "section:qwerty_lxsq17\ta.up\tcopy",
                "custom\tqw.down\tpaste",
                "k14\ter.up\tundo",
            )
        )
        val prefs = KeyboardInputPreferences(
            chineseLetterSwipes = mapOf("a.up" to "select_all"),
            scopedChineseLetterSwipes = scoped,
        )
        assertEquals("select_all", prefs.chineseSwipesFor(null)["a.up"])
        assertEquals("copy", prefs.chineseSwipesFor("section:qwerty_lxsq17")["a.up"])
        assertNull(prefs.chineseSwipesFor("custom")["a.up"])
        assertEquals("paste", prefs.chineseSwipesFor("custom")["qw.down"])
        assertEquals("undo", prefs.chineseSwipesFor("k14")["er.up"])
    }

    @Test fun deleteAndForwardDeleteActionsAreBoundAndMapped() {
        val actions = com.kingzcheung.xime.settings.LetterSwipeBindings.actions
        assertEquals("删除（退格）", actions["delete"])
        assertEquals("向后删除", actions["forward_delete"])
        val parsed = com.kingzcheung.xime.settings.LetterSwipeBindings.parse(
            setOf("a.left\tdelete", "s.right\tforward_delete")
        )
        assertEquals("delete", parsed["a.left"])
        assertEquals("forward_delete", parsed["s.right"])
        assertNotNull(ShortcutActionIcons.keyActionIcon("delete"))
        assertNotNull(ShortcutActionIcons.keyActionIcon("forward_delete"))
        assertEquals(
            com.kingzcheung.xime.service.KeyFeedbackType.DELETE,
            com.kingzcheung.xime.service.KeyFeedbackType.fromKey("forward_delete"),
        )
        assertEquals(
            android.view.KeyEvent.KEYCODE_FORWARD_DEL,
            com.kingzcheung.xime.service.TerminalEditor.keyForEditingAction("forward_delete"),
        )
    }
}
