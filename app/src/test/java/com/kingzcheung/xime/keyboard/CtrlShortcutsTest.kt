package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CtrlShortcutsTest {
    @Test
    fun selectAllCopyCutPasteUseEditPanelActions() {
        assertEquals("select_all", CtrlShortcuts.editingAction('a'))
        assertEquals("select_all", CtrlShortcuts.editingAction('A'))
        assertEquals("copy", CtrlShortcuts.editingAction('c'))
        assertEquals("cut", CtrlShortcuts.editingAction('x'))
        assertEquals("paste", CtrlShortcuts.editingAction('v'))
        assertEquals("redo", CtrlShortcuts.editingAction('y'))
    }

    @Test
    fun otherLettersStayCtrlKeyEvents() {
        // 撤销直接发 Ctrl+Z，重做在非终端走编辑面板 redo（Ctrl+Shift+Z）；其余字母交给应用自己处理。
        for (letter in listOf('z', 's', 'f', 'w', 't', 'b', 'q')) assertNull(CtrlShortcuts.editingAction(letter))
    }

    @Test
    fun enterHasItsOwnCommand() {
        assertEquals(CtrlShortcuts.ENTER_COMMAND, CtrlShortcuts.command(CtrlShortcuts.ENTER))
        // ctrl:enter 不是字母命令，不会被当成 Ctrl+E 之类发出去。
        assertNull(CtrlShortcuts.letterOf(CtrlShortcuts.ENTER_COMMAND))
        assertEquals("ctrl:c", CtrlShortcuts.command('C'))
    }

    // 用户 11-13：按住 !@# 点删除是 Ctrl+删除，有自己的命令，不会被当成字母。
    @Test
    fun backspaceHasItsOwnCommandAndCtrlKeyEvents() {
        assertEquals(CtrlShortcuts.BACKSPACE_COMMAND, CtrlShortcuts.command(CtrlShortcuts.BACKSPACE))
        assertNull(CtrlShortcuts.letterOf(CtrlShortcuts.BACKSPACE_COMMAND))
    }

    /** 用户 11-03、11-14：九键 1 关闭 2 刷新 3 重做 4 全选 5 剪切 6 查找 7 撤销 8 复制 9 粘贴。 */
    @Test
    fun t9DigitsMapToTheRequestedShortcuts() {
        val expected = mapOf('1' to "关闭", '2' to "刷新", '3' to "重做", '4' to "全选", '5' to "剪切",
            '6' to "查找", '7' to "撤销", '8' to "复制", '9' to "粘贴")
        for ((digit, label) in expected) {
            val letter = CtrlShortcuts.t9Letter(digit)!!
            assertEquals("$digit", label, CtrlShortcuts.label(letter))
        }
        // 4/5/8/9 和 26 键一样走编辑面板的全选、剪切、复制、粘贴。
        assertEquals("select_all", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('4')!!))
        assertEquals("cut", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('5')!!))
        assertEquals("copy", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('8')!!))
        assertEquals("paste", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('9')!!))
        assertNull(CtrlShortcuts.t9Letter('0'))
        assertNull(CtrlShortcuts.t9Letter('a'))
    }

    @Test
    fun t9OverridesParseEncodeAndResolveCleanly() {
        val raw = "1=a, 4=w, 2=r, 0=c, x=z, 9=S"
        val parsed = CtrlShortcuts.parseT9Overrides(raw)
        // 2=r equals default so omitted; 0 and x are invalid digits; 9=S normalized to lowercase 's'
        assertEquals(mapOf('1' to 'a', '4' to 'w', '9' to 's'), parsed)
        assertEquals('a', CtrlShortcuts.resolveT9Letter('1', parsed))
        assertEquals('r', CtrlShortcuts.resolveT9Letter('2', parsed))
        assertEquals('w', CtrlShortcuts.resolveT9Letter('4', parsed))
        assertEquals('s', CtrlShortcuts.resolveT9Letter('9', parsed))
        assertNull(CtrlShortcuts.resolveT9Letter('0', parsed))
        assertEquals("1=a,4=w,9=s", CtrlShortcuts.encodeT9Overrides(parsed))
        assertEquals("", CtrlShortcuts.encodeT9Overrides(mapOf('1' to 'w', '8' to 'c')))
    }

    @Test
    fun unifiedBindingsSupportSpaceToggleCustomActionsAndLegacyT9Fallback() {
        assertEquals(CtrlShortcuts.ACTION_TOGGLE_ASCII, CtrlShortcuts.defaultBindingFor("space"))
        assertEquals("ctrl:a", CtrlShortcuts.defaultBindingFor("a"))
        assertEquals("ctrl:y", CtrlShortcuts.defaultBindingFor("y"))
        assertEquals("redo", CtrlShortcuts.editingAction('y'))
        assertEquals("ctrl:y", CtrlShortcuts.canonicalBinding("redo"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("s"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("n"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("o"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("p"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("q"))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.defaultBindingFor("d"))
        assertEquals("ctrl:a", CtrlShortcuts.canonicalBinding("select_all"))
        assertEquals("中/英", CtrlShortcuts.faceLabel(CtrlShortcuts.ACTION_TOGGLE_ASCII))
        assertEquals(CtrlShortcuts.SPACE_COMMAND, CtrlShortcuts.command(CtrlShortcuts.SPACE))

        val encoded = CtrlShortcuts.encodeBindings(
            mapOf(
                "space" to "clipboard",
                "a" to CtrlShortcuts.ACTION_NONE,
                "t9_1" to CtrlShortcuts.ACTION_TOGGLE_ASCII,
                "enter" to "ctrl:s",
            )
        )
        val bindings = CtrlShortcuts.parseBindings(encoded)
        assertEquals("clipboard", CtrlShortcuts.resolveBinding("space", bindings))
        assertEquals(CtrlShortcuts.ACTION_NONE, CtrlShortcuts.resolveBinding("a", bindings))
        assertEquals(CtrlShortcuts.ACTION_TOGGLE_ASCII, CtrlShortcuts.resolveBinding("t9_1", bindings))
        assertEquals("ctrl:s", CtrlShortcuts.resolveBinding("enter", bindings))
        // Fallback to legacy t9 override map when t9_2 has no unified binding
        assertEquals("ctrl:f", CtrlShortcuts.resolveBinding("t9_2", bindings, mapOf('2' to 'f')))
    }
}
