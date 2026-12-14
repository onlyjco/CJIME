package com.kingzcheung.xime.rime

import com.kingzcheung.xime.service.shownCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 14 键挪光标后删除、新增（11-13 反馈：1.15.68 修过的乱码又回来了）。编辑缓冲显示的是读音，
 * 引擎里是按过的合并键；删改后送进引擎的必须还是按过的键，不能是显示的字母。
 */
class Merged14CaretEditTest {
    @Test
    fun keysFollowTheDisplayedReadingLetterForLetter() {
        // 截图：噢好大家好完完全全，后四个没认出读音，显示的是键上第一个字母 q。
        assertEquals("O'GAO'DA'JUA'GAO'Q'Q'Q'Q",
            merged14KeysOf("o'hao'da'jia'hao'q'q'q'q", "OGAODAJUAGAOQQQQ"))
        // 引擎里的分隔符不算键；先前编辑过的精确字母（小写）原样留着。
        assertEquals("ni'hAO", merged14KeysOf("ni'hao", "ni'hAO"))
        assertNull(merged14KeysOf("ni'hao", "BUGAOX"))
    }

    @Test
    fun deletingInsideKeepsTheOtherKeysMerged() {
        // 光标挪到 hao 后面删一个：剩下的 wwqq 仍是合并键 Q，不变成精确的 qqqq（会出「去去去去」）。
        val text = "o'hao'da'jia'hao'q'q'q'q"
        val keys = merged14KeysOf(text, "OGAODAJUAGAOQQQQ")!!
        val caret = "o'hao'da'jia'hao".length
        val (edited, editedCaret) = PinyinEditBuffer.mergeSeparators(text.removeRange(caret - 1, caret), caret - 1)
        val engine = PinyinEditBuffer.mergeSeparators(keys.removeRange(caret - 1, caret), caret - 1).first
        assertEquals("o'hao'da'jia'ha'q'q'q'q", edited)
        assertEquals("O'GAO'DA'JUA'GA'Q'Q'Q'Q", engine)
        assertEquals(edited.length, engine.length)
        assertEquals(caret - 1, editedCaret)
    }

    @Test
    fun aMergedKeyTappedInsideIsInsertedAsTheMergedKey() {
        assertEquals("q", merged14TapDisplay("qw"))
        assertEquals("Q", merged14TapKey("qw"))
        assertEquals("G", merged14TapKey("gh"))
        assertEquals("l", merged14TapKey("l"))
        assertTrue(MergedLetterInput.isGroup("qw", true))
        val text = "ni'hao"
        val keys = merged14KeysOf(text, "BUGAO")!!
        val caret = 2
        assertEquals("BU" + "Q" + "'GAO", keys.take(caret) + merged14TapKey("qw") + keys.drop(caret))
        // 光标顶在编码最前面（11-13 补充：只有这时才乱）：插在最前面，不跑到末尾。
        assertEquals("QBU'GAO", "" + merged14TapKey("qw") + keys)
        // 显示的读音和插进去的合并键逐位同组，显示照旧对得上。
        assertEquals("ni'q'hao", PinyinEditDisplay("BUQ'GAO", "ni'q'hao", groups = merged14Groups).text)
    }

    @Test
    fun editorSendsPressedKeysAndKeepsMergedTapsInside() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/java").isDirectory }
        val editor = File(root, "app/src/main/java/com/kingzcheung/xime/service/ImePreeditEditor.kt").readText()
        assertTrue(editor.contains("val rawEngineBody = keys?.takeIf { it.length == text.length } ?: text"))
        assertTrue(!editor.contains("CustomKeyboardLayouts.find(session.schemaId)?.encode("))
        assertTrue(editor.contains("keys = keys?.removeRange(caret - 1, caret)"))
        val view = File(root, "app/src/main/java/com/kingzcheung/xime/ui/keyboard/KeyboardView.kt").readText().replace("\r\n", "\n")
        assertTrue(view.contains("com.kingzcheung.xime.rime.MergedLetterInput.isGroup("))
        assertTrue(view.contains("com.kingzcheung.xime.rime.MergedLetterInput.activeGroupsFor(state.inputProfile.layout, state.currentSchemaId)"))
    }

    @Test
    fun automaticDisplaySeparatorsAreNotHardenedIntoEngineCodeOnDeleteAndReinsert() {
        // 14 键：wo'gan'jue（引擎原码 QOGABJUE 无显式 '）删 g 后，送入 Rime 应为 QOABJUE 而非 QO'AB'JUE，
        // 且光标保留在分词符右侧（wo'|an'jie）；无论光标在 ' 左侧还是右侧补打 G，送入 Rime 均为 QOGABJUE 组回 gan。
        val text = "wo'gan'jue"
        val keys = merged14KeysOf(text, "QOGABJUE")!!
        val mask = explicitSeparatorMask(text, "QOGABJUE")
        assertTrue(mask.none { it })

        // 删掉索引 3 的 g（caret = 4 -> 3）
        val deletedText = text.removeRange(3, 4)
        val deletedKeys = keys.removeRange(3, 4)
        val deletedMask = BooleanArray(mask.size - 1) { i -> mask[if (i < 3) i else i + 1] }
        assertEquals("wo'an'jue", deletedText)
        assertEquals("QOABJUE", stripAutomaticSeparators(deletedKeys, deletedMask))

        // Rime 重切为 wo'an'jie，mapCodeOffset 保持光标在 ' 右侧（3）而非跳回左侧（2）
        val caretAfterRefresh = mapCodeOffset(deletedText, "wo'an'jie", 3)
        assertEquals(3, caretAfterRefresh)

        // 无论在 ' 右侧（3）还是左侧（2）补打 G，剔除自动分词符后送入 Rime 都是 QOGABJUE
        val keysAfterRightInsert = merged14KeysOf("wo'an'jie", "QOABJUE")!!.let { it.take(3) + "G" + it.drop(3) }
        val maskAfterRightInsert = BooleanArray(keysAfterRightInsert.length) { false }
        assertEquals("QOGABJUE", stripAutomaticSeparators(keysAfterRightInsert, maskAfterRightInsert))

        val keysAfterLeftInsert = merged14KeysOf("wo'an'jie", "QOABJUE")!!.let { it.take(2) + "G" + it.drop(2) }
        val maskAfterLeftInsert = BooleanArray(keysAfterLeftInsert.length) { false }
        assertEquals("QOGABJUE", stripAutomaticSeparators(keysAfterLeftInsert, maskAfterLeftInsert))
    }

    @Test
    fun explicitSeparatorsFromEngineCodeArePreservedAcrossEdits() {
        // 用户手打 xi'an（原码本身带 '）以及 26 键全拼自动分词：显式 ' 必须保留，自动 ' 必须剔除。
        val explicitText = "xi'an'shi"
        val explicitEngine = "xi'anshi"
        val mask = explicitSeparatorMask(explicitText, explicitEngine)
        assertEquals("xi'anshi", stripAutomaticSeparators(explicitText, mask))

        val (merged, mergedMask, mergedCaret) = PinyinEditBuffer.mergeSeparatorsWithMask(
            "xi''an",
            booleanArrayOf(false, false, false, true, false, false),
            4,
        )
        assertEquals("xi'an", merged)
        assertEquals(3, mergedCaret)
        assertEquals("xi'an", stripAutomaticSeparators(merged, mergedMask))
    }

    @Test
    fun preeditEditorPanelAndEditorDoNotDropMerged14GroupsOrMultiTapSingleLetters() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/java").isDirectory }
        val panel = File(root, "app/src/main/java/com/kingzcheung/xime/ui/keyboard/PreeditEditorPanel.kt").readText()
        assertTrue(panel.contains("isMerged14 = isMerged14, groups = groups"))
        val editor = File(root, "app/src/main/java/com/kingzcheung/xime/service/ImePreeditEditor.kt").readText()
        assertTrue(!editor.contains("multiTap.press"))
        val session = com.kingzcheung.xime.service.SentenceEditSession(
            inputSessionId = 1L,
            schema = "pinyin_14jian",
            snapshot = RimeEngine.SentenceEditSnapshot(
                input = "QOGAODAJUAGAO",
                sentence = "我好大家好",
                boundaries = listOf(0, 2, 5, 7, 10, 13),
                revision = 1L,
                readings = listOf("wo", "hao", "da", "jia", "hao"),
            ),
            start = 1,
            end = 2,
        )
        // 未改原码时显示原读音，新打 14 键合并码时转成可读小写而非裸露大写内部码。
        assertEquals("hao", session.shownCode("GAO", "", mergedKeys = true))
        assertEquals("gao", session.shownCode("GAO", "A", mergedKeys = true))
        assertEquals("da'jua", session.shownCode("DA'JUA", "", mergedKeys = true))
    }
}
