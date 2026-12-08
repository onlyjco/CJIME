package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportedSchemaLayoutSupportTest {

    @Test
    fun unmergedCustomLayoutAppliesToUnspecifiedExternalSchemas() {
        assertTrue(LetterLayouts.appliesTo(InputLanguage.UNSPECIFIED, InputScheme.EXTERNAL))
        assertTrue(LetterLayouts.appliesTo(InputLanguage.CHINESE, InputScheme.EXTERNAL))
    }

    @Test
    fun auditBlocksAuxiliaryCodesUppercaseAlphabetAndMissingAlgebra() {
        val wanxiangPro = """
            schema:
              schema_id: wanxiang_pro
              name: 万象拼音PRO
            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcbaZYXWVUTSRQPONMLKJIHGFEDCBA`;/
              algebra:
                - derive/^([a-z]+);.*$/$1/
        """.trimIndent()
        val proAudit = ImportedSchemaLayoutSupport.audit("wanxiang_pro", wanxiangPro)
        assertFalse(proAudit.safeForMerged)
        assertTrue(proAudit.blockReason.orEmpty().contains("辅助码"))

        val uppercaseCustom = """
            schema:
              schema_id: my_mixed
              name: 大写混输
            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcbaABCDEFGHIJKLMNOPQRSTUVWXYZ
              algebra:
                - abbrev/^([a-z]).+$/$1/
        """.trimIndent()
        val upperAudit = ImportedSchemaLayoutSupport.audit("my_mixed", uppercaseCustom)
        assertFalse(upperAudit.safeForMerged)
        assertTrue(upperAudit.blockReason.orEmpty().contains("大写"))

        val shapeCode = """
            schema:
              schema_id: my_xingma
              name: 自制形码
            speller:
              alphabet: abcdefghijklmnopqrstuvwxyz
        """.trimIndent()
        val shapeAudit = ImportedSchemaLayoutSupport.audit("my_xingma", shapeCode)
        assertFalse(shapeAudit.safeForMerged)
        assertTrue(shapeAudit.blockReason.orEmpty().contains("拼写运算"))
    }

    @Test
    fun auditAllowsCleanDoublePinyinAndFullPinyinImportedSchemas() {
        val cleanDouble = """
            schema:
              schema_id: custom_sp
              name: 自定双拼
              input_scheme: double_pinyin
            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcba;
              algebra:
                __include: sp_algebra:/ms
        """.trimIndent()
        val spAudit = ImportedSchemaLayoutSupport.audit("custom_sp", cleanDouble)
        assertTrue(spAudit.safeForMerged)
        assertTrue(spAudit.declaredDoublePinyin)
        assertTrue(spAudit.usesSemicolon)

        val cleanFull = """
            schema:
              schema_id: custom_py
              name: 自定全拼
            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcba
              algebra:
                - abbrev/^([a-z]).+$/$1/
        """.trimIndent()
        val pyAudit = ImportedSchemaLayoutSupport.audit("custom_py", cleanFull)
        assertTrue(pyAudit.safeForMerged)
        assertFalse(pyAudit.declaredDoublePinyin)
        assertFalse(pyAudit.usesSemicolon)

        val generatedFull = DoublePinyinScheme.importedLayoutSchema(
            baseId = "custom_py",
            baseName = "自定全拼",
            variantId = DoublePinyinScheme.layoutVariantId("custom_py", "custom_pinyin_" + "a".repeat(32)),
            layoutName = "我的合并布局",
            groups = listOf("qw", "er"),
            semicolon = false,
            fullPinyin = true,
        )
        assertTrue(generatedFull.contains("input_scheme: pinyin"))
        assertTrue(generatedFull.contains("derive/^(.{5})[qw](.*)$/\$1Q\$2/"))

        val encoded = ImportedSchemaLayoutSupport.encodeModes(mapOf("custom_py" to ImportedSchemaLayoutSupport.MODE_PINYIN))
        assertEquals(mapOf("custom_py" to ImportedSchemaLayoutSupport.MODE_PINYIN), ImportedSchemaLayoutSupport.parseModes(encoded))
    }
}
