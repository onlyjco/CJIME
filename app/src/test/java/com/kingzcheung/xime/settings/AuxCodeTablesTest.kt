package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 11-15 双拼辅助码随包的两张码表：方案名和文件、词典对得上，每行「字 + 两个字母」，示例里写的码真在表里。 */
class AuxCodeTablesTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            File(dir, rel).takeIf { it.exists() }?.let { return it }
            File(dir, "app/$rel").takeIf { it.exists() }?.let { return it }
            dir = dir.parentFile
        }
        error("missing $rel")
    }

    private fun entries(id: String): List<Pair<String, String>> =
        repoFile("src/main/assets/rime_chinese/$id.dict.yaml").readLines()
            .dropWhile { it != "..." }.drop(1).filter { it.isNotBlank() }
            .map { line -> line.split('\t').let { it[0] to it[1] } }

    @Test fun `every aux table is a bundled schema with its own dictionary`() {
        for (code in SpellingPatches.AuxCode.entries) {
            val schema = repoFile("src/main/assets/rime_chinese/${code.schemaId}.schema.yaml").readText()
            assertTrue(schema.contains("schema_id: ${code.schemaId}"))
            assertTrue(schema.contains("dictionary: ${code.schemaId}"))
            assertTrue(schema.contains("enable_user_dict: false"))
            val dict = repoFile("src/main/assets/rime_chinese/${code.schemaId}.dict.yaml").readText()
            assertTrue(dict.contains("name: ${code.schemaId}"))
        }
    }

    @Test fun `codes are two letters and the examples on the settings page are real`() {
        for (code in SpellingPatches.AuxCode.entries) {
            val rows = entries(code.schemaId)
            assertTrue(code.id, rows.size > 8000)
            assertTrue(code.id, rows.all { (text, aux) -> text.isNotEmpty() && aux.matches(Regex("[a-z]{2}")) })
            assertTrue(code.id, "好" to "nz" in rows)
        }
        assertTrue("我" to "pd" in entries("cyime_aux_flypy"))
    }

    @Test fun `direct aux tables support 26-key, 14-key merged, full-pinyin, and imported custom dicts`() {
        val open: (String) -> java.io.InputStream = { rel -> repoFile("src/main/assets/$rel").inputStream() }
        val flypy26 = com.kingzcheung.xime.rime.AuxCodeTables.directTable(open, "cyime_aux_flypy").toString(Charsets.UTF_8)
        assertTrue(flypy26.lineSequence().first { it.startsWith("pd\t") }.contains("我"))
        assertTrue(flypy26.lineSequence().first { it.startsWith("p\t") }.contains("我"))

        val flypy14 = com.kingzcheung.xime.rime.AuxCodeTables.directTable(
            open, "cyime_aux_flypy", groups = com.kingzcheung.xime.rime.AuxCodeTables.K14_GROUPS,
        ).toString(Charsets.UTF_8)
        assertTrue(flypy14.startsWith("#14\n"))
        // p in op -> O, d in df -> D
        assertTrue(flypy14.lineSequence().first { it.startsWith("OD\t") }.contains("我"))
        assertTrue(flypy14.lineSequence().first { it.startsWith("pd\t") }.contains("我"))

        val zrmQp = com.kingzcheung.xime.rime.AuxCodeTables.directTable(
            open, "cyime_aux_zrm", fullPinyin = true,
        ).toString(Charsets.UTF_8)
        assertTrue(zrmQp.startsWith("#qp\n"))
        assertTrue(zrmQp.lineSequence().first { it.startsWith("nz\t") }.contains("好"))

        // Simulated imported external .txt -> .dict.yaml (e.g. 首右辅助码 format)
        val customDict = "---\nname: cyime_aux_custom_shouyou\nversion: \"1\"\n...\n你\trp\n好\tnv\n"
        val customTable = com.kingzcheung.xime.rime.AuxCodeTables.directTable(
            open = { customDict.byteInputStream() },
            shapeSchema = "cyime_aux_custom_shouyou",
            groups = com.kingzcheung.xime.rime.AuxCodeTables.K14_GROUPS,
            fullPinyin = false,
        ).toString(Charsets.UTF_8)
        assertTrue(customTable.startsWith("#14\n"))
        // r in er -> E, p in op -> O
        assertTrue(customTable.lineSequence().first { it.startsWith("EO\t") }.contains("你"))
        assertTrue(customTable.lineSequence().first { it.startsWith("rp\t") }.contains("你"))
    }

    @Test fun `aux code comments support 1 to 3 han chars, multiple codes, and preserve timestamps`() {
        val shapes = mapOf(
            "你" to listOf("rp", "rn"),
            "好" to listOf("nv"),
            "吗" to listOf("km"),
        )
        assertEquals("rp/rn", com.kingzcheung.xime.rime.AuxCodeComments.hintFor(shapes, "你"))
        assertEquals("rp nv", com.kingzcheung.xime.rime.AuxCodeComments.hintFor(shapes, "你好"))
        assertEquals("rp nv km", com.kingzcheung.xime.rime.AuxCodeComments.hintFor(shapes, "你好吗"))
        assertEquals(null, com.kingzcheung.xime.rime.AuxCodeComments.hintFor(shapes, "你好吗好"))
        assertEquals(null, com.kingzcheung.xime.rime.AuxCodeComments.hintFor(shapes, "你好A"))
        assertEquals(
            listOf("rp/rn", "时间戳", ""),
            com.kingzcheung.xime.rime.AuxCodeComments.annotate(
                shapes,
                listOf("你", "12:00", "未知"),
                listOf("ni", "时间戳", "wei zhi"),
            ),
        )
    }
}
