package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomAuxCodeManagerTest {

    @Test
    fun parsesTabEqualsSpaceAndDictYamlAndFiltersMalformedLines() {
        val raw = """
            # comment
            ---
            name: demo_aux
            version: "1.0"
            columns:
              - text
              - code
            ...
            的	pb
            好=nz
            我 pd
            尯	v*
            䓛	s${'\uE643'}
            	ab
            的	pb
            多	pd;pm
            上	sh	100
        """.trimIndent()

        val parsed = CustomAuxCodeManager.parseAuxCodeText(raw).getOrThrow()
        assertEquals(
            listOf(
                "的" to "pb",
                "好" to "nz",
                "我" to "pd",
                "多" to "pd",
                "多" to "pm",
                "上" to "sh",
            ),
            parsed.entries,
        )
        assertEquals(3, parsed.skippedCount)
        assertTrue(parsed.example.contains("“好”=nz"))
        assertTrue(parsed.example.contains("“我”=pd"))
    }

    @Test
    fun rejectsEmptyOrInvalidFile() {
        assertTrue(CustomAuxCodeManager.parseAuxCodeText("# only comments\n\n").isFailure)
        assertTrue(CustomAuxCodeManager.parseAuxCodeText("尯\tv*\n").isFailure)
    }

    @Test
    fun customAuxSelectionPatchesDoublePinyinSchemaAndReplacesPreviousAuxDependency() {
        val schema = """
            schema:
              schema_id: double_pinyin_flypy
              dependencies:
                - melt_eng
                - radical_pinyin
                - cyime_aux_zrm
            engine:
              filters:
                - simplifier@traditionalize_user
                - lua_filter@*search@radical_pinyin
                - uniquifier
        """.trimIndent()

        val custom = SpellingPatches.AuxCodeSelection(
            id = "custom_a1b2c3d4",
            title = "首右plus辅助码",
            schemaId = "cyime_aux_custom_a1b2c3d4",
            subtitle = "共 8070 条",
            isCustom = true,
        )
        val parts = SpellingPatches.auxCodeSelectionParts(schema, custom)
        val filtersPart = parts.first { it.key == "engine/filters" }.lines.joinToString("\n")
        val depsPart = parts.first { it.key == "schema/dependencies" }.lines.joinToString("\n")
        val markPart = parts.first { it.key == SpellingPatches.AUX_CODE_MARK }.lines.joinToString("\n")

        assertTrue(filtersPart.contains("lua_filter@*search@cyime_aux_custom_a1b2c3d4"))
        assertTrue(depsPart.contains("cyime_aux_custom_a1b2c3d4"))
        assertFalse(depsPart.contains("cyime_aux_zrm"))
        assertTrue(markPart.contains("custom_a1b2c3d4"))
        assertTrue(CyimeInputDefaults.isDependency("cyime_aux_custom_a1b2c3d4"))
    }

    @Test
    fun merged14KeyAndLegacyCustomLayoutReceiveFilterMergedGroupsAndBacktickPatch() {
        val k14Schema = """
            schema:
              schema_id: pinyin_14jian
              dependencies:
                - cyime_k14_english
            engine:
              filters:
                - cyime_candidate_policy
                - simplifier@traditionalize_user
                - uniquifier
            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcbaQETUOADGJZCB
        """.trimIndent()
        val custom = SpellingPatches.AuxCodeSelection(
            id = "custom_shouyou",
            title = "首右plus",
            schemaId = "cyime_aux_custom_shouyou",
            subtitle = "共 8070 条",
            isCustom = true,
        )
        val merged = SpellingPatches.mergedGroupsForSchema("pinyin_14jian", emptyList())
        assertEquals(12, merged.size)
        assertTrue("Q:qw" in merged && "Z:zx" in merged && "B:bn" in merged)

        val parts = SpellingPatches.auxCodeSelectionParts(
            schema = k14Schema,
            code = custom,
            mergedGroups = merged,
            allowInsertFilter = true,
        )
        val patched = SpellingPatches.patch("", parts.flatMap { it.lines })!!
        assertTrue(patched.contains("lua_filter@*search@cyime_aux_custom_shouyou"))
        assertTrue(patched.indexOf("lua_filter@*search@cyime_aux_custom_shouyou") < patched.indexOf("uniquifier"))
        assertTrue(patched.contains("\"cyime_aux_code/merged_groups\":"))
        assertTrue(patched.contains("\"Q:qw\""))
        assertTrue(patched.contains("\"key_binder/search\": \"`\""))
        assertTrue(patched.contains("\"speller/alphabet\": \"zyxwvutsrqponmlkjihgfedcbaQETUOADGJZCB`\""))
        assertTrue(patched.contains("\"speller/initials\": \"zyxwvutsrqponmlkjihgfedcbaQETUOADGJZCB\""))

        // 关闭辅助码后应将上述所有辅助码补丁键清空还原
        val cleared = SpellingPatches.patch(
            patched,
            SpellingPatches.auxCodeSelectionParts(null, null).flatMap { it.lines },
        )
        assertEquals("patch:\n", cleared)
    }

    @Test
    fun rendersValidRimeDictAndSchemaYamlAndRoundTripsMetadata() {
        val dict = CustomAuxCodeManager.renderDictYaml(
            schemaId = "cyime_aux_custom_12345678",
            title = "首右辅助码2.0",
            entries = listOf("好" to "nz", "我" to "pd"),
        )
        assertTrue(dict.contains("name: cyime_aux_custom_12345678"))
        assertTrue(dict.contains("好\tnz\n"))

        val schema = CustomAuxCodeManager.renderSchemaYaml(
            schemaId = "cyime_aux_custom_12345678",
            title = "首右辅助码2.0",
        )
        assertTrue(schema.contains("schema_id: cyime_aux_custom_12345678"))
        assertTrue(schema.contains("dictionary: cyime_aux_custom_12345678"))

        val list = listOf(
            CustomAuxCodeEntry("custom_12345678", "首右辅助码2.0", "cyime_aux_custom_12345678", 20895, 2, "共 20895 条"),
        )
        assertEquals(list, CustomAuxCodeManager.decodeList(CustomAuxCodeManager.encodeList(list)))
        assertEquals("首右plus辅助码", CustomAuxCodeManager.sanitizeTitle("首右plus辅助码.txt"))
        assertEquals("my_aux", CustomAuxCodeManager.sanitizeTitle("/path/to/my_aux.dict.yaml"))
    }
}
