package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalDoublePinyinInferTest {
    @Test fun infersShoudaoFromExternalAuxSchemaYaml() {
        val yaml = """
            schema:
              schema_id: wanxiang_pro_aux
              name: 万象首道辅助码
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/E/
                - xform/ing$/G/
                - xform/ang$/Y/
                - xform/eng$/F/
                - xform/ong$/H/
        """.trimIndent()
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "wanxiang_pro_aux",
            schemaName = "自定义方案",
            yamlText = yaml,
        )
        assertEquals(DoublePinyinScheme.SHOUDAO_ID, inferred?.id)
    }

    @Test fun infersFlypyAndZiranmaByDistinctFinals() {
        val flypyYaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
                - xform/ing$/K/
                - xform/ang$/H/
                - xform/eng$/G/
                - xform/ong$/S/
        """.trimIndent()
        assertEquals(
            "double_pinyin_flypy",
            DoublePinyinSchemes.inferExternalDoublePinyin("ext_aux", "外部方案", flypyYaml)?.id,
        )

        val zrmYaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
                - xform/ing$/Y/
                - xform/ang$/H/
                - xform/eng$/G/
                - xform/ong$/S/
        """.trimIndent()
        assertEquals(
            DoublePinyinScheme.ZIRANMA_ID,
            DoublePinyinSchemes.inferExternalDoublePinyin("ext_aux2", "外部方案", zrmYaml)?.id,
        )
    }

    @Test fun infersShoudaoFromSchemaNameWhenAlgebraIncludedExternally() {
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "custom_ext_1",
            schemaName = "首道双拼辅助码",
            yamlText = "schema:\n  schema_id: custom_ext_1\n",
        )
        assertEquals(DoublePinyinScheme.SHOUDAO_ID, inferred?.id)
    }

    @Test fun returnsNullForFullPinyinSchema() {
        val fullYaml = """
            schema:
              schema_id: wanxiang_pinyin
              name: 万象全拼
            speller:
              algebra:
                - abbrev/^([a-z]).+$/$1/
        """.trimIndent()
        assertNull(DoublePinyinSchemes.inferExternalDoublePinyin("wanxiang_pinyin", "万象全拼", fullYaml))
    }
}
