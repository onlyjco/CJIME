package com.kingzcheung.xime.glide

import android.content.ComponentCallbacks2
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.speech.WordLanguageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GlideMemoryOptimizationTest {

    private fun testKeyboard(offsetX: Float = 0f): GlideKeyboard {
        val keys = LinkedHashMap<Char, LetterKeyRect>()
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (row, inset) ->
            row.forEachIndexed { cIdx, ch ->
                keys[ch] = LetterKeyRect(offsetX + (inset + cIdx) * 60f, r * 80f, 60f, 80f)
            }
        }
        return GlideLexicon.keyboard(keys)
    }

    private fun smallDecoder(kb: GlideKeyboard, words: List<String> = listOf("nihao", "woye")): GlideDecoder =
        GlideDecoder(kb, words, GlideDecoder.MAX_ENDPOINT, listOf("ni", "hc", "wo", "ye"), SyllableGlideParams())

    private class MapCountingLm(private val vocab: Map<String, Int>) : WordLanguageModel {
        val idCalls = AtomicInteger(0)
        override fun id(text: String): Int {
            idCalls.incrementAndGet()
            return vocab[text] ?: -1
        }
        override fun unigram(id: Int): Double = if (id >= 0) -3.5 else -12.0
        override fun bigram(history: Int, word: Int): Double = if (word >= 0) -3.0 else -12.0
        override fun trigram(history2: Int, history: Int, word: Int): Double = if (word >= 0) -2.5 else -12.0
        override fun explicitBigramOrNull(history: Int, word: Int): Double? = null
        override fun explicitTrigramOrNull(history2: Int, history: Int, word: Int): Double? = null
    }

    @Test
    fun cacheBoundsChineseSchemesAndCoexistsWithEnglish() {
        val cache = GlideLexiconCache()
        val kb = testKeyboard()

        val shoudao1 = cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "s1", kb.revision) { smallDecoder(kb) }
        // Preview/release reuse the exact same decoder
        val shoudao2 = cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "s1", kb.revision) { error("should hit") }
        assertSame(shoudao1, shoudao2)
        assertEquals(1, cache.decoderCount())

        // English coexists up to MAX_TOTAL_DECODERS = 2
        val en = cache.getOrBuildDecoder("en", 0L to 0L, kb.revision) { smallDecoder(kb, listOf("hello", "world")) }
        assertEquals(2, cache.decoderCount())
        assertSame(en, cache.getOrBuildDecoder("en", 0L to 0L, kb.revision) { error("should hit en") })

        // Switching across multiple Chinese schemes keeps Chinese count capped at 1
        val schemes = listOf(
            "sp:cal:double_pinyin_flypy",
            "sp:cal:double_pinyin_shoudao",
            "sp:cal:double_pinyin_ziranma",
            "sp:cal:double_pinyin_shoudao",
        )
        for (kind in schemes) {
            cache.getOrBuildDecoder(kind, kind, kb.revision) { smallDecoder(kb) }
            val chineseCount = cache.decoderKinds().count { GlideLexiconCache.categoryOf(it) == GlideLexiconCache.DecoderCategory.CHINESE }
            assertEquals("Chinese decoders must remain capped at 1", 1, chineseCount)
            assertTrue("Total decoders must not exceed 2", cache.decoderCount() <= GlideLexiconCache.MAX_TOTAL_DECODERS)
        }
        assertEquals(listOf("en", "sp:cal:double_pinyin_shoudao"), cache.decoderKinds())

        // Layout revision / source change invalidates cleanly
        val kbShifted = testKeyboard(offsetX = 12f)
        val rebuilt = cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "sp:cal:double_pinyin_shoudao", kbShifted.revision) {
            smallDecoder(kbShifted)
        }
        assertNotSame(shoudao1, rebuilt)
        assertEquals(1, cache.decoderKinds().count { GlideLexiconCache.categoryOf(it) == GlideLexiconCache.DecoderCategory.CHINESE })
    }

    @Test
    fun trimMemoryPreservesActiveHotCacheAndEvictsInactive() {
        val cache = GlideLexiconCache()
        val kb = testKeyboard()
        val entries = listOf(listOf("ni", "hao"), listOf("wo", "ye"))
        val words = listOf("你好", "我也")
        val syls = listOf("ni", "hc", "wo", "ye")
        val sylMap = syls.withIndex().associate { it.value to it.index }

        val en = cache.getOrBuildDecoder("en", 1, kb.revision) { smallDecoder(kb, listOf("hello")) }
        val sp = cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", 1, kb.revision) { smallDecoder(kb) }
        val trie = cache.getOrBuildWordTrie(DoublePinyinScheme.SHOUDAO, syls.size) {
            ChineseWordTrie.build(entries, words, DoublePinyinScheme.SHOUDAO, syls, sylMap)
        }
        assertEquals(2, cache.decoderCount())
        assertEquals(1, cache.wordTrieCount())

        // Keyboard hide (UI_HIDDEN = 20) preserves all hot caches
        cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(2, cache.decoderCount())
        assertEquals(1, cache.wordTrieCount())

        // Memory pressure (RUNNING_LOW = 10) evicts inactive English, retains active Shoudao decoder & trie
        val activeCat = cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(GlideLexiconCache.DecoderCategory.CHINESE, activeCat)
        assertEquals(listOf("sp:cal:double_pinyin_shoudao"), cache.decoderKinds())
        assertEquals(1, cache.wordTrieCount())
        assertSame(sp, cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", 1, kb.revision) { error("hot sp evicted") })
        assertSame(trie, cache.getOrBuildWordTrie(DoublePinyinScheme.SHOUDAO, syls.size) { error("hot trie evicted") })
        assertNotSame(en, cache.getOrBuildDecoder("en", 1, kb.revision) { smallDecoder(kb, listOf("hello")) })
    }

    @Test
    fun concurrentSameRequestBuildsOnceAndStaleBuildDoesNotOverwriteNewer() {
        val cache = GlideLexiconCache()
        val kb = testKeyboard()
        val builds = AtomicInteger(0)
        val entered = CountDownLatch(1)
        val releaseBuild = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(3)
        try {
            // 1. Concurrent preview + release for identical key -> single build
            val f1 = pool.submit<GlideDecoder> {
                cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "v1", kb.revision) {
                    builds.incrementAndGet()
                    entered.countDown()
                    releaseBuild.await(5, TimeUnit.SECONDS)
                    smallDecoder(kb)
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val f2 = pool.submit<GlideDecoder> {
                cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "v1", kb.revision) {
                    builds.incrementAndGet()
                    smallDecoder(kb)
                }
            }
            Thread.sleep(30)
            releaseBuild.countDown()
            val d1 = f1.get(5, TimeUnit.SECONDS)
            val d2 = f2.get(5, TimeUnit.SECONDS)
            assertSame(d1, d2)
            assertEquals("Duplicate concurrent builds must be prevented", 1, builds.get())

            // 2. Slow old scheme build must NOT overwrite newer active scheme
            val slowEntered = CountDownLatch(1)
            val slowProceed = CountDownLatch(1)
            val slowFuture = pool.submit<GlideDecoder> {
                cache.getOrBuildDecoder("sp:cal:double_pinyin_flypy", "v1", kb.revision) {
                    slowEntered.countDown()
                    slowProceed.await(5, TimeUnit.SECONDS)
                    smallDecoder(kb, listOf("flypy"))
                }
            }
            assertTrue(slowEntered.await(5, TimeUnit.SECONDS))
            val newer = cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "v2", kb.revision) {
                smallDecoder(kb, listOf("shoudao"))
            }
            slowProceed.countDown()
            slowFuture.get(5, TimeUnit.SECONDS)

            assertEquals(listOf("sp:cal:double_pinyin_shoudao"), cache.decoderKinds())
            assertSame(
                newer,
                cache.getOrBuildDecoder("sp:cal:double_pinyin_shoudao", "v2", kb.revision) { error("overwritten by stale build") }
            )
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun lazyWordTrieResolvesOnDemandCachesOovAndHandlesModelReloadAndConcurrency() {
        val entries = listOf(
            listOf("ni", "hao"),
            listOf("wo", "ye"),
            listOf("bu", "zhi"),
        )
        val words = listOf("你好", "我也", "不知")
        val syls = entries.flatten().mapNotNull { DoublePinyinScheme.SHOUDAO.code(it) }.distinct()
        val sylMap = syls.withIndex().associate { it.value to it.index }

        val lm1 = MapCountingLm(mapOf("你好" to 101, "我也" to 202))
        val lm2 = MapCountingLm(mapOf("你好" to 901, "不知" to 903))

        // Build does ZERO lm.id() lookups
        val trie = ChineseWordTrie.build(entries, words, DoublePinyinScheme.SHOUDAO, syls, sylMap, lm1)
        assertEquals(0, lm1.idCalls.get())

        val nodeNihao = trie.child(
            trie.child(0, sylMap[DoublePinyinScheme.SHOUDAO.code("ni")!!]!!),
            sylMap[DoublePinyinScheme.SHOUDAO.code("hao")!!]!!,
        )
        val nodeBuzhi = trie.child(
            trie.child(0, sylMap[DoublePinyinScheme.SHOUDAO.code("bu")!!]!!),
            sylMap[DoublePinyinScheme.SHOUDAO.code("zhi")!!]!!,
        )
        assertTrue(nodeNihao > 0 && nodeBuzhi > 0)

        // No-LM fallback returns -1 without touching lm1
        assertEquals(ChineseWordTrie.LM_ID_OOV, trie.lmId(nodeNihao, null))
        assertEquals(0, lm1.idCalls.get())

        // First lookup resolves and caches valid ID; second lookup hits cache (no extra lm.id call)
        assertEquals(101, trie.lmId(nodeNihao, lm1))
        assertEquals(1, lm1.idCalls.get())
        assertEquals(101, trie.lmId(nodeNihao, lm1))
        assertEquals(1, lm1.idCalls.get())

        // OOV word ("不知" not in lm1) is queried once and cached as -1
        assertEquals(ChineseWordTrie.LM_ID_OOV, trie.lmId(nodeBuzhi, lm1))
        assertEquals(2, lm1.idCalls.get())
        assertEquals(ChineseWordTrie.LM_ID_OOV, trie.lmId(nodeBuzhi, lm1))
        assertEquals(2, lm1.idCalls.get())

        // Switching to lm2 rebuilds only the lightweight ID cache and reflects lm2's IDs
        assertEquals(901, trie.lmId(nodeNihao, lm2))
        assertEquals(903, trie.lmId(nodeBuzhi, lm2))
        assertEquals(2, lm2.idCalls.get())
        assertEquals(901, trie.lmId(nodeNihao, lm2))
        assertEquals(2, lm2.idCalls.get())

        // Concurrent preview/release reads return consistent IDs
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = (0 until 16).map {
                pool.submit<Pair<Int, Int>> {
                    trie.lmId(nodeNihao, lm2) to trie.lmId(nodeBuzhi, lm2)
                }
            }
            for (t in tasks) {
                assertEquals(901 to 903, t.get(5, TimeUnit.SECONDS))
            }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun streamingSampleWritesPreserveFormatIntegrityAndAtomicityOnFailure() {
        val dir = Files.createTempDirectory("cjime_stream_write_test").toFile()
        try {
            val kb = testKeyboard()
            PersonalGlideCalibration.clear(dir)
            val xs = FloatArray(32) { 30f + it * 10f }
            val ys = FloatArray(32) { 40f + (it % 3) * 60f }
            val ts = LongArray(32) { it * 12L }

            // Write 605 sequential samples -> must cap cleanly at 600 and retain the newest entries
            for (i in 1..605) {
                val sid = 10_000L + i
                PersonalGlideCalibration.noteDispatched(sid, DoublePinyinScheme.SHOUDAO_ID, "p", kb, xs, ys, ts, "woye")
                PersonalGlideCalibration.onCommitted(dir, sid, DoublePinyinScheme.SHOUDAO_ID, "woye", "词$i")
            }
            val samplesFile = File(dir, "personal_glide_samples.tsv")
            assertTrue(samplesFile.isFile)
            val lines = samplesFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            assertEquals(600, lines.size)
            assertTrue("Oldest 5 samples should roll off", lines.first().split('\t')[3] == "词6")
            assertTrue("Newest sample must be preserved", lines.last().split('\t')[3] == "词605")
            assertEquals(11, lines.last().split('\t').size)

            // Reload into a separate directory copy to verify read-back compatibility
            val verifyDir = File(dir, "verify")
            verifyDir.mkdirs()
            samplesFile.copyTo(File(verifyDir, "personal_glide_samples.tsv"), overwrite = true)
            PersonalGlideCalibration.ensureLoaded(verifyDir)
            assertEquals(600, PersonalGlideCalibration.stats(verifyDir).sampleCount)

            // Simulated failure mid-write preserves the previous intact file and removes .tmp
            val target = File(dir, "atomic_test.tsv")
            assertTrue(PersonalGlideCalibration.writeAtomicBuffered(target) { it.write("original-intact-content\n") })
            assertEquals("original-intact-content\n", target.readText(Charsets.UTF_8))

            val failed = PersonalGlideCalibration.writeAtomicBuffered(target) { writer ->
                writer.write("partial-corrupt-data")
                throw IllegalStateException("simulated disk full")
            }
            assertFalse(failed)
            assertEquals("original-intact-content\n", target.readText(Charsets.UTF_8))
            assertFalse("Temp file must be deleted on write failure", File(dir, "atomic_test.tsv.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun glideUnderlineTrackerPreservesLeadingLetterAfterCommitResetAndMixedTyping() {
        val tracker = com.kingzcheung.xime.service.GlideUnderlineTracker()
        // 1. Previous tapped word starting with 'v' ("vi") is committed -> reset() clears old prefix
        tracker.recordTypedLetters(2, fromGlide = false)
        assertEquals(emptyList<IntRange>(), tracker.sync("vi", "vi", isComposing = true))
        tracker.reset()

        // 2. Next stroke glides "vevh" ("ve'vh"): ALL letters including leading 'v' must be underlined
        tracker.recordTypedLetters(4, fromGlide = true)
        assertEquals(listOf(0 until 5), tracker.sync("vevh", "ve'vh", isComposing = true))

        // 3. Reset, tap "ni", then glide "vevh" -> only "ve'vh" underlined, "ni" untouched
        tracker.reset()
        tracker.recordTypedLetters(2, fromGlide = false)
        assertEquals(emptyList<IntRange>(), tracker.sync("ni", "ni", isComposing = true))
        tracker.recordTypedLetters(4, fromGlide = true)
        assertEquals(listOf(3 until 8), tracker.sync("ni'vevh", "ni've'vh", isComposing = true))

        // 4. Reset, tap "v", then glide "vevh" -> first tapped "v" un-underlined, glided "ve'vh" fully underlined
        tracker.reset()
        tracker.recordTypedLetters(1, fromGlide = false)
        assertEquals(emptyList<IntRange>(), tracker.sync("v", "v", isComposing = true))
        tracker.recordTypedLetters(4, fromGlide = true)
        assertEquals(listOf(2 until 7), tracker.sync("v'vevh", "v've'vh", isComposing = true))
    }

    @Test
    fun glideUnderlineTrackerPreservesMiddleUnderlinesWhenPreeditEditInsertsApostrophes() {
        val tracker = com.kingzcheung.xime.service.GlideUnderlineTracker()
        // 1. Glide 4-syllable code without apostrophes in rawInput
        tracker.recordTypedLetters(8, fromGlide = true)
        assertEquals(listOf(0 until 11), tracker.sync("womkxyyq", "wo'mk'xy'yq", isComposing = true))

        // 2. Delete middle letter via preedit editor, which writes back apostrophe separators
        assertEquals(listOf(0 until 10), tracker.sync("wo'mk'x'yq", "wo'mk'x'yq", isComposing = true))

        // 3. Type a manual letter 'a' in the middle -> only 'a' loses underline, surrounding glided syllables stay underlined
        tracker.recordTypedLetters(1, fromGlide = false)
        assertEquals(
            listOf(0 until 7, 9 until 11),
            tracker.sync("wo'mk'xa'yq", "wo'mk'xa'yq", isComposing = true),
        )

        // 4. Mixed tapped prefix + glided phrase -> deleting middle letter with apostrophes keeps tapped prefix un-underlined and glided part underlined
        tracker.reset()
        tracker.recordTypedLetters(2, fromGlide = false)
        assertEquals(emptyList<IntRange>(), tracker.sync("ni", "ni", isComposing = true))
        tracker.recordTypedLetters(8, fromGlide = true)
        assertEquals(listOf(3 until 14), tracker.sync("ni'womkxyyq", "ni'wo'mk'xy'yq", isComposing = true))
        assertEquals(listOf(3 until 13), tracker.sync("ni'wo'mk'x'yq", "ni'wo'mk'x'yq", isComposing = true))

        // 5. applyRawGlideEdit still maps offsets accurately across apostrophe differences
        tracker.applyRawGlideEdit(
            oldRaw = "niwomkxyq",
            editStart = 2,
            editEnd = 6,
            replacement = "ha'ma",
            replacementFlags = listOf(true, true, false, true, true),
        )
        assertEquals(listOf(3 until 13), tracker.sync("ni'ha'ma'x'yq", "ni'ha'ma'x'yq", isComposing = true))
    }
}
