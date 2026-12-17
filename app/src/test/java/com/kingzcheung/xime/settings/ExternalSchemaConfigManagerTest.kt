package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalSchemaConfigManagerTest {

    private val sampleWanxiangSchema = """
        schema:
          schema_id: wanxiang_pro
          name: 首道首右plus.万象

        switches:
          - name: ascii_mode
            states: [中文, 英文]
          - name: ascii_punct
            states: [中标, 英标]
          - name: full_shape
            states: [半角, 全角]
          - name: emoji
            states: [表情关, 表情开]
          - name: charset_filter
            states: [大字集, 小字集]
            reset: 1
          - options: [comment_off, fuzhu_hint, tone_hint]
            states: [注释关, 辅助开, 读音开]
          - name: cyime_mixed_input
            reset: 1

        speller:
          alphabet: zyxwvutsrqponmlkjihgfedcbaZYXWVUTSRQPONMLKJIHGFEDCBA1234567890`;/\
          algebra:
            __patch:
              - wanxiang_algebra:/pro/首道双拼
              - wanxiang_algebra:/pro/直接辅助
    """.trimIndent()

    private val sampleBundledCustom = """
        patch:
          speller/algebra:
            __patch:
              #- wanxiang_algebra:/模糊音_nl
              - wanxiang_algebra:/pro/首道双拼
              - wanxiang_algebra:/pro/直接辅助
              - wanxiang_algebra:/26jian

          menu/page_size: 6
    """.trimIndent()

    private val sampleAlgebra = """
        pro:
          全拼:
            __append:
              - xform/Ⅰ//
          小鹤双拼:
            __append:
              - xform/Ⅲ//
          首道双拼:
            __append:
              - xform/Ⅾ//
          直接辅助:
            __append:
              - derive/^([a-z]+);.*$/$1/
          间接辅助:
            __append:
              - xform/ⅲ//
        模糊音_nl:
          __append:
            - derive/^l/n
        模糊音_c_ch:
          __append:
            - derive/^c/ch
        26jian:
          __append:
            - xlit/abc/abc/
    """.trimIndent()

    @Test
    fun parsesWanxiangSwitchesAlgebraAndFiltersCjimeManagedSwitches() {
        val model = ExternalSchemaConfigManager.parseSchemaConfig(
            schemaId = "wanxiang_pro",
            schemaText = sampleWanxiangSchema,
            customText = null,
            bundledCustomText = sampleBundledCustom,
            algebraText = sampleAlgebra,
        )

        assertEquals("首道首右plus.万象", model.displayName)
        assertTrue(model.isConfigurable)

        // ascii_mode(0), ascii_punct(1), full_shape(2), cyime_mixed_input(6) 被过滤，保留真实索引 3, 4, 5
        assertEquals(listOf(3, 4, 5), model.switches.map { it.index })
        assertEquals("表情候选", model.switches[0].title)
        assertEquals(0, model.switches[0].defaultReset)
        assertEquals("字符集过滤", model.switches[1].title)
        assertEquals(1, model.switches[1].defaultReset)
        assertTrue(model.switches[2].isMultiOption)
        assertEquals(listOf("注释关", "辅助开", "读音开"), model.switches[2].states)

        val wx = model.wanxiang
        assertNotNull(wx)
        assertEquals("pro", wx!!.profile)
        assertEquals(listOf("全拼", "小鹤双拼", "首道双拼"), wx.availableSchemes)
        assertEquals("首道双拼", wx.selectedScheme)
        assertTrue(wx.supportsAuxMode)
        assertEquals("直接辅助", wx.auxMode)
        assertEquals("26jian", wx.layoutRule)
        assertEquals(listOf("模糊音_nl", "模糊音_c_ch"), wx.availableFuzzyOptions.map { it.ruleName })
    }

    @Test
    fun patchesWanxiangCustomYamlNonDestructivelyAndRoundTrips() {
        val initial = ExternalSchemaConfigManager.parseSchemaConfig(
            schemaId = "wanxiang_pro",
            schemaText = sampleWanxiangSchema,
            customText = null,
            bundledCustomText = sampleBundledCustom,
            algebraText = sampleAlgebra,
        )

        val updatedYaml = ExternalSchemaConfigManager.buildUpdatedCustomYaml(
            existingCustomText = null,
            bundledCustomText = sampleBundledCustom,
            model = initial,
            switchResets = mapOf(3 to 1, 4 to 0, 5 to 1),
            wanxiangSelection = ExternalSchemaConfigManager.WanxiangSelection(
                scheme = "小鹤双拼",
                auxMode = "间接辅助",
                enabledFuzzyRules = linkedSetOf("模糊音_nl", "模糊音_c_ch"),
            ),
        )

        assertTrue(updatedYaml.contains("menu/page_size: 6"))
        assertTrue(updatedYaml.contains("- wanxiang_algebra:/模糊音_nl"))
        assertTrue(updatedYaml.contains("- wanxiang_algebra:/模糊音_c_ch"))
        assertTrue(updatedYaml.contains("- wanxiang_algebra:/pro/小鹤双拼"))
        assertTrue(updatedYaml.contains("- wanxiang_algebra:/pro/间接辅助"))
        assertTrue(updatedYaml.contains("- wanxiang_algebra:/26jian"))
        assertTrue(updatedYaml.contains("\"switches/@3/reset\": 1"))
        assertTrue(updatedYaml.contains("\"switches/@4/reset\": 0"))
        assertTrue(updatedYaml.contains("\"switches/@5/reset\": 1"))

        val reparsed = ExternalSchemaConfigManager.parseSchemaConfig(
            schemaId = "wanxiang_pro",
            schemaText = sampleWanxiangSchema,
            customText = updatedYaml,
            bundledCustomText = sampleBundledCustom,
            algebraText = sampleAlgebra,
        )
        assertEquals(1, reparsed.switches[0].currentReset)
        assertEquals(0, reparsed.switches[1].currentReset)
        assertEquals(1, reparsed.switches[2].currentReset)
        assertEquals("小鹤双拼", reparsed.wanxiang!!.selectedScheme)
        assertEquals("间接辅助", reparsed.wanxiang!!.auxMode)
        assertEquals(setOf("模糊音_nl", "模糊音_c_ch"), reparsed.wanxiang!!.enabledFuzzyRules)

        // 把开关 3 恢复到默认值 0 后应自动清理对应 reset 行
        val restoredYaml = ExternalSchemaConfigManager.buildUpdatedCustomYaml(
            existingCustomText = updatedYaml,
            bundledCustomText = sampleBundledCustom,
            model = reparsed,
            switchResets = mapOf(3 to 0, 4 to 0, 5 to 1),
            wanxiangSelection = null,
        )
        assertFalse(restoredYaml.contains("switches/@3/reset"))
        assertTrue(restoredYaml.contains("switches/@4/reset"))
    }

    @Test
    fun parsesGenericNonWanxiangSchemaSwitchesOnly() {
        val genericSchema = """
            schema:
              schema_id: custom_wubi
              name: 自定义五笔
            switches:
              - name: ascii_mode
                states: [中文, 英文]
              - name: traditionalization
                states: [简, 繁]
              - name: emoji
                states: [关闭, 开启]
                reset: 1
        """.trimIndent()

        val model = ExternalSchemaConfigManager.parseSchemaConfig(
            schemaId = "custom_wubi",
            schemaText = genericSchema,
            customText = null,
        )
        assertNull(model.wanxiang)
        assertTrue(model.isConfigurable)
        assertEquals(listOf(1, 2), model.switches.map { it.index })
        assertEquals("简繁转换", model.switches[0].title)
        assertEquals("表情候选", model.switches[1].title)
        assertEquals(1, model.switches[1].currentReset)
    }

    @Test
    fun resolvesLayoutVariantIdToBaseSchema() {
        val variantId = DoublePinyinScheme.layoutVariantId(
            "wanxiang_pro",
            "custom_pinyin_0123456789abcdef0123456789abcdef",
        )
        assertEquals(
            "wanxiang_pro",
            ExternalSchemaConfigManager.resolveTargetSchemaId(variantId),
        )
        assertEquals(
            "wanxiang_pro",
            ExternalSchemaConfigManager.resolveTargetSchemaId("wanxiang_pro"),
        )
    }

    @Test
    fun parsesQuotedPatchKeyAndFourSpaceIndentedAlgebraAndReplacesCleanly() {
        val fourSpaceAlgebra = """
            pro:
                首道双拼:
                    __append:
                        - xform/Ⅾ//
                小鹤双拼:
                    __append:
                        - xform/Ⅲ//
                直接辅助:
                    __append:
                        - derive/^([a-z]+);.*$/$1/
                间接辅助:
                    __append:
                        - xform/ⅲ//
        """.trimIndent()

        val customWithQuotedPatchKey = """
            patch:
              "speller/algebra/__patch":
                - wanxiang_algebra:/pro/小鹤双拼
                - wanxiang_algebra:/pro/间接辅助
              menu/page_size: 8
        """.trimIndent()

        val model = ExternalSchemaConfigManager.parseSchemaConfig(
            schemaId = "wanxiang_pro",
            schemaText = sampleWanxiangSchema,
            customText = customWithQuotedPatchKey,
            bundledCustomText = sampleBundledCustom,
            algebraText = fourSpaceAlgebra,
        )

        val wx = model.wanxiang
        assertNotNull(wx)
        assertTrue(wx!!.supportsAuxMode)
        assertEquals("小鹤双拼", wx.selectedScheme)
        assertEquals("间接辅助", wx.auxMode)
        assertEquals(listOf("首道双拼", "小鹤双拼"), wx.availableSchemes)

        val updated = ExternalSchemaConfigManager.buildUpdatedCustomYaml(
            existingCustomText = customWithQuotedPatchKey,
            bundledCustomText = sampleBundledCustom,
            model = model,
            switchResets = emptyMap(),
            wanxiangSelection = ExternalSchemaConfigManager.WanxiangSelection(
                scheme = "首道双拼",
                auxMode = "直接辅助",
                enabledFuzzyRules = emptySet(),
            ),
        )
        assertFalse(updated.contains("speller/algebra/__patch"))
        assertTrue(updated.contains("- wanxiang_algebra:/pro/首道双拼"))
        assertTrue(updated.contains("- wanxiang_algebra:/pro/直接辅助"))
        assertTrue(updated.contains("menu/page_size: 8"))
    }
}
