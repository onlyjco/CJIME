package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.merged14PreeditFrom
import com.kingzcheung.xime.service.isRimeIceCapitalSchema
import com.kingzcheung.xime.service.pauseInputLetters
import com.kingzcheung.xime.service.supportsEnglishMemorySchema
import com.kingzcheung.xime.ui.keyboard.sentenceEditKey
import com.kingzcheung.xime.ui.keyboard.usesSentenceDragEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * 合并键统一协议契约回归测试（对应架构审查第 0/1/2 批）：
 * 覆盖内置 14 键、自建 14 键（把 v 移到最右改变分组）、同组调换位置、17/18 键、自建单字母、缺失布局。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class MergedKeySpecContractTest {

    private fun registerCustomLayout(app: Application, id: String, name: String, rows: List<List<String>>): CustomKeyboardLayout {
        val rawRows = rows.joinToString("/") { it.joinToString(",") }
        File(app.filesDir, "custom-keyboard-layouts.json")
            .writeText("""[{"id":"$id","name":"$name","rows":"$rawRows"}]""")
        return CustomKeyboardLayouts.load(app).single { it.id == id }
    }

    @Test
    fun vMovedRightCustom14KeyHasDistinctFingerprintAndWorksEndToEnd() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // 真实用户场景：基于 14 键把 v 单独拆出来移到最右边（c 变单字母，v 变单字母，不再有 cv 合并组）
        val custom = registerCustomLayout(
            app = app,
            id = "custom_pinyin_" + "a".repeat(32),
            name = "自定义十四键V右移",
            rows = listOf(
                listOf("qw", "er", "ty", "ui", "op"),
                listOf("as", "df", "gh", "jk", "l"),
                listOf("zx", "c", "bn", "m", "v"),
            ),
        )
        val layout = InputProfiles.customLayout(custom)
        val profile = InputProfile(
            language = InputLanguage.CHINESE,
            scheme = InputScheme.PINYIN,
            layout = layout,
            engineProfile = EngineProfile.Rime(custom.id),
        )
        val cap = InputEncodingResolver.resolve(profile, custom.id)

        assertEquals(InputEncodingProtocol.UPPER_AMBIGUOUS, cap.protocol)
        assertTrue(cap.hasMultiLetterKeys)
        assertNotEquals(MergedKeySpec.BUILTIN_14.fingerprint, cap.mergedSpec.fingerprint)
        assertTrue('v' in cap.mergedSpec.singleLetters)
        assertTrue('c' in cap.mergedSpec.singleLetters)
        assertFalse("cv" in cap.mergedSpec.groupSet)

        // 1. 局部改词放行与按键转换同源：点合并键 "gh" 返回 "G"，单字母 "v" 返回 "v"，绝不吞键。
        assertTrue(usesSentenceDragEdit(profile))
        assertEquals("G", sentenceEditKey("gh", cap))
        assertEquals("h", sentenceEditKey("h", cap))
        assertEquals("v", sentenceEditKey("v", cap))
        assertEquals("c", sentenceEditKey("c", cap))

        // 2. Shift / 英文记忆排除自建合并键（含双拼变体）
        assertFalse(isRimeIceCapitalSchema(custom.id))
        assertFalse(supportsEnglishMemorySchema(custom.id))
        val dpVariantId = DoublePinyinScheme.layoutVariantId("double_pinyin_flypy", custom.id)
        assertFalse(isRimeIceCapitalSchema(dpVariantId))
        assertFalse(supportsEnglishMemorySchema(dpVariantId))

        // 3. 分类词库英文必须按当前分组指纹生成独立词典，绝不能误用固定 14 键 KEYS14
        val engTarget = CellDictionaryEnglish.target(profile, custom.id)
        assertNotNull(engTarget)
        assertNotEquals("user_cyime_cells_en14", engTarget!!.dictionary)
        assertTrue(engTarget.dictionary.startsWith("user_cyime_cells_en_m_"))
        // "cv" 已拆开，单词 "cv" 应映射为 "cv" 而非固定 14 键的 "CC"
        assertEquals("cv", CellDictionaryEnglish.code(engTarget, "cv"))
        assertEquals("Qv", CellDictionaryEnglish.code(engTarget, "wv"))

        // 4. 个人短语为自建合并键及其双拼变体生成独立合并码副本
        val phrase = PersonalDictManager.keyedPhrases(custom.id, null)
        assertNotNull(phrase)
        assertTrue(phrase!!.dictName.startsWith("custom_phrase_m_"))
        assertTrue("Qv1" in phrase.codes("wv1"))
        assertTrue("wv1" in phrase.codes("wv1"))

        // 5. 停顿字符集按真实编码能力校验：'v' 对当前布局合法，但对内置 14 键非法
        assertTrue(pauseInputLetters("QOAv", cap))
        assertFalse(pauseInputLetters("QOAv", InputEncodingResolver.resolve(InputLayout.MERGED14, "pinyin_14jian")))
    }

    @Test
    fun sameGroupingReorderedCustomLayoutSharesFingerprintAndEnglishTable() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // 仅调换两键物理位置，但 12 个双字母分组与 l/m 完全不变
        val custom = registerCustomLayout(
            app = app,
            id = "custom_pinyin_" + "b".repeat(32),
            name = "同组换位14键",
            rows = listOf(
                listOf("er", "qw", "ty", "ui", "op"),
                listOf("as", "df", "gh", "jk", "l"),
                listOf("zx", "cv", "bn", "m"),
            ),
        )
        val profile = InputProfile(
            language = InputLanguage.CHINESE,
            scheme = InputScheme.PINYIN,
            layout = InputProfiles.customLayout(custom),
            engineProfile = EngineProfile.Rime(custom.id),
        )
        val cap = InputEncodingResolver.resolve(profile, custom.id)
        assertEquals(MergedKeySpec.BUILTIN_14.fingerprint, cap.mergedSpec.fingerprint)
        val engTarget = CellDictionaryEnglish.target(profile, custom.id)
        assertEquals("user_cyime_cells_en14", engTarget?.dictionary)
    }

    @Test
    fun missingCustomLayoutStaysOpaqueAndNeverMisclassifiedAsAlphabetic() {
        val missingId = "custom_pinyin_" + "f".repeat(32)
        val profile = InputProfile(
            language = InputLanguage.CHINESE,
            scheme = InputScheme.PINYIN,
            layout = InputLayout(missingId, "未加载布局", LayoutKind.MERGED),
            engineProfile = EngineProfile.Rime(missingId),
        )
        val cap = InputEncodingResolver.resolve(profile, missingId)
        assertEquals(InputEncodingProtocol.OPAQUE, cap.protocol)
        assertFalse(usesSentenceDragEdit(profile))
        assertNull(sentenceEditKey("qw", cap))
        assertNull(CellDictionaryEnglish.target(profile, missingId))
        assertFalse(isRimeIceCapitalSchema(missingId))
        assertFalse(supportsEnglishMemorySchema(missingId))
    }

    @Test
    fun builtin17And18KeyUseLegacyLowerProtocolAndOwnEnglishTables() {
        val p17 = InputProfile(
            language = InputLanguage.CHINESE,
            scheme = InputScheme.PINYIN,
            layout = InputLayout("qwerty_17", "17键", LayoutKind.MERGED),
            engineProfile = EngineProfile.Rime("pinyin_17jian"),
        )
        val cap17 = InputEncodingResolver.resolve(p17, "pinyin_17jian")
        assertEquals(InputEncodingProtocol.LEGACY_LOWER, cap17.protocol)
        assertEquals("w", sentenceEditKey("we", cap17))
        assertEquals("e", sentenceEditKey("e", cap17))
        val eng17 = CellDictionaryEnglish.target(p17, "pinyin_17jian")
        assertNotNull(eng17)
        assertNotEquals("user_cyime_cells_en14", eng17!!.dictionary)
        // 17 键里 w/e 同组映射为小写 w，q 单独映射为 q
        assertEquals("qw", CellDictionaryEnglish.code(eng17, "qe"))
    }

    @Test
    fun strictLowercaseReadingMatchRejectsWrongGroupPartnerForExplicitSwipe() {
        val groups = MergedKeySpec.BUILTIN_14.groups
        // 用户精确滑选小写 'w' + 点按合并键 'O'（op 组） -> 只能匹配 "wo"，绝不能被 "qo" 顶替
        val matched = merged14PreeditFrom(
            raw = "wO",
            preedit = "wo",
            readings = listOf("qo", "wo"),
            groups = groups,
            strictLowercase = true,
        )
        assertEquals("wo", matched)

        // 若候选里只有 "qo"（与精确小写 'w' 冲突），严模式下保留原 preedit，不被 "qo" 覆盖
        val rejected = merged14PreeditFrom(
            raw = "wO",
            preedit = "wo",
            readings = listOf("qo"),
            groups = groups,
            strictLowercase = true,
        )
        assertEquals("wo", rejected)

        // 大写合并键 'Q' 仍可匹配同组的 'w'
        val ambiguous = merged14PreeditFrom(
            raw = "QO",
            preedit = "qo",
            readings = listOf("wo"),
            groups = groups,
            strictLowercase = true,
        )
        assertEquals("wo", ambiguous)
    }
}
