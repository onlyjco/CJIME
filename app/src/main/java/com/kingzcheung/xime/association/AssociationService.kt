package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 英文补全与拼写纠错的联合结果。 */
data class EnglishSuggestionResult(
    val words: List<String>,
    val autoCorrection: SpellCorrectionCandidate? = null,
    /** 来自拼写纠错的候选词集合（不含纯前缀补全），供候选栏红字标出改动字母。 */
    val correctionWords: Set<String> = emptySet(),
    /** 当前前缀下用户手动固定的英文候选位置。 */
    val pins: List<com.kingzcheung.xime.settings.EnglishCandidatePins.PinEntry> = emptyList(),
)

object AssociationService {
    private const val TAG = "AssociationService"
    private const val CONTRACTIONS_FILE = "english_contractions.txt"

    @Volatile private var trieEngine: TrieAssociationEngine? = null
    /** 英文补全用的缩写表（im → I'm）；读不到就不给缩写，补全照常。 */
    @Volatile private var contractions: com.kingzcheung.xime.glide.EnglishContractions? = null
    @Volatile private var isInitialized = false
    private val initializationMutex = Mutex()
    private val bigramWarmupStarted = AtomicBoolean(false)
    private val trieWarmupStarted = AtomicBoolean(false)
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 进入英文输入时提前后台预热 Trie，避免首个字母冷加载被连打吞掉。 */
    fun warmupAsync(context: Context) {
        if (isInitialized || !trieWarmupStarted.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        warmupScope.launch {
            runCatching { initialize(appCtx) }
        }
    }
    
    suspend fun initialize(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (isInitialized) {
            return@withContext true
        }
        
        initializationMutex.withLock {
            if (isInitialized) return@withLock true

            try {
                val engine = TrieAssociationEngine.getInstance()
                val trieInit = engine.initialize(context)
                if (trieInit) trieEngine = engine
                if (trieInit) contractions = runCatching {
                    context.assets.open(CONTRACTIONS_FILE).bufferedReader()
                        .useLines { com.kingzcheung.xime.glide.EnglishContractions(it.toList().asSequence()) }
                }.getOrNull()
                isInitialized = trieInit
                Log.i(TAG, "Association service initialized: trie=$trieInit")
                trieInit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize association service", e)
                false
            }
        }
    }
    
    suspend fun getAssociations(
        context: Context,
        inputText: String,
        isAsciiMode: Boolean,
        topK: Int = 5
    ): List<String> = withContext(Dispatchers.Default) {
        if (inputText.isEmpty()) {
            return@withContext emptyList()
        }
        
        try {
            if (isAsciiMode) {
                getEnglishAssociations(context, inputText, topK)
            } else {
                getChineseAssociations(context, inputText, topK).map { it.text }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get associations", e)
            emptyList()
        }
    }
    
    private suspend fun getEnglishAssociations(
        context: Context,
        prefix: String,
        topK: Int
    ): List<String> = getEnglishSuggestions(
        context = context,
        prefix = prefix,
        topK = topK,
        spellCorrectionEnabled = com.kingzcheung.xime.service.EnglishAutoCorrect.isSpellCorrectionEnabled(context),
        neighborMapEncoded = null,
        previousWord = null,
    ).words

    /**
     * 英文直输候选统一入口：合并精确前缀补全、个人记忆词、细胞词库英文词以及可选的拼写纠错建议，
     * 并返回达到高置信度门槛的 [EnglishSuggestionResult.autoCorrection] 供可选空格自动纠正使用。
     */
    suspend fun getEnglishSuggestions(
        context: Context,
        prefix: String,
        topK: Int = 5,
        prefixCompletionEnabled: Boolean = true,
        spellCorrectionEnabled: Boolean = true,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        standaloneIAllowed: Boolean = true,
        sentenceStartAutoCapped: Boolean = false,
    ): EnglishSuggestionResult = withContext(Dispatchers.Default) {
        if (prefix.isEmpty() || topK <= 0 || (!prefixCompletionEnabled && !spellCorrectionEnabled)) {
            return@withContext EnglishSuggestionResult(emptyList())
        }
        val initialized = initialize(context)
        computeEnglishSuggestions(
            context = context,
            prefix = prefix,
            topK = topK,
            prefixCompletionEnabled = prefixCompletionEnabled,
            spellCorrectionEnabled = spellCorrectionEnabled,
            neighborMapEncoded = neighborMapEncoded,
            previousWord = previousWord,
            initialized = initialized,
            standaloneIAllowed = standaloneIAllowed,
            sentenceStartAutoCapped = sentenceStartAutoCapped,
        )
    }

    /**
     * 当 Trie 已在内存中就绪时，在当前后台线程（如 keyProcessingDispatcher）直接同步计算英文补全与纠错，
     * 省去多跳线程池切换与 1~2 帧延迟，让上屏字母与标红纠错候选在同一帧原子渲染。
     */
    internal fun getEnglishSuggestionsFast(
        context: Context,
        prefix: String,
        topK: Int = 5,
        prefixCompletionEnabled: Boolean = true,
        spellCorrectionEnabled: Boolean = true,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        standaloneIAllowed: Boolean = true,
        sentenceStartAutoCapped: Boolean = false,
    ): EnglishSuggestionResult? {
        if (!isInitialized) return null
        if (prefix.isEmpty() || topK <= 0 || (!prefixCompletionEnabled && !spellCorrectionEnabled)) {
            return EnglishSuggestionResult(emptyList())
        }
        return computeEnglishSuggestions(
            context = context,
            prefix = prefix,
            topK = topK,
            prefixCompletionEnabled = prefixCompletionEnabled,
            spellCorrectionEnabled = spellCorrectionEnabled,
            neighborMapEncoded = neighborMapEncoded,
            previousWord = previousWord,
            initialized = true,
            standaloneIAllowed = standaloneIAllowed,
            sentenceStartAutoCapped = sentenceStartAutoCapped,
        )
    }

    private fun computeEnglishSuggestions(
        context: Context,
        prefix: String,
        topK: Int,
        prefixCompletionEnabled: Boolean,
        spellCorrectionEnabled: Boolean,
        neighborMapEncoded: String?,
        previousWord: String?,
        initialized: Boolean,
        standaloneIAllowed: Boolean = true,
        sentenceStartAutoCapped: Boolean = false,
    ): EnglishSuggestionResult {
        // 打了撇号（what'、don'）：词表里没有撇号，补全从缩写表里找对得上的（what's、don't）。
        if (ApostropheCompletion.APOSTROPHE in prefix) {
            if (!prefixCompletionEnabled || !initialized) return EnglishSuggestionResult(emptyList())
            val table = contractions ?: return EnglishSuggestionResult(emptyList())
            return EnglishSuggestionResult(
                words = EnglishContractionCompletion.withApostrophe(prefix, table.forms(), topK),
            )
        }
        val queryCount = topK + 1
        val rimeDir = runCatching { com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context) }.getOrNull()
        val personal = if (rimeDir != null) {
            runCatching {
                com.kingzcheung.xime.settings.EnglishWordMemory.completions(rimeDir, prefix, queryCount)
            }.getOrDefault(emptyList())
        } else emptyList()
        val frequent = if (rimeDir != null) {
            val engineRef = trieEngine
            runCatching {
                com.kingzcheung.xime.settings.EnglishWordMemory.frequentCompletions(
                    rimeDir = rimeDir,
                    prefix = prefix,
                    limit = queryCount,
                    isBuiltinWord = engineRef?.let { e -> { w -> e.containsWord(w) } },
                )
            }.getOrDefault(emptyList())
        } else emptyList()
        val demoted = if (rimeDir != null) {
            runCatching {
                com.kingzcheung.xime.settings.EnglishWordMemory.demotedSet(rimeDir)
            }.getOrDefault(emptySet())
        } else emptySet()
        val pins = if (rimeDir != null) {
            runCatching {
                com.kingzcheung.xime.settings.EnglishCandidatePins.pinsFor(rimeDir, prefix)
            }.getOrDefault(emptyList())
        } else emptyList()
        val imported = try {
            com.kingzcheung.xime.settings.CellDictionaryManager.store(context).englishCompletions(prefix, queryCount)
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Cannot read imported English words", e)
            emptyList()
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid imported dictionary state", e)
            emptyList()
        }
        val hasTopPin = pins.any { it.place == 1 }
        val table = contractions
        val prefixWords = if (prefixCompletionEnabled) {
            val bundledRaw = if (initialized) trieEngine?.predictSync(prefix, queryCount + demoted.size.coerceAtMost(8)).orEmpty().map { it.text }
                else emptyList()
            val bundled = if (demoted.isEmpty()) bundledRaw.take(queryCount)
                else bundledRaw.filter { it.lowercase() !in demoted }.take(queryCount)
            val filteredImported = if (demoted.isEmpty()) imported else imported.filter { it.lowercase() !in demoted }
            val mergedPrefixRaw = mergePrefixWordSources(prefix, bundled, personal, frequent, filteredImported, queryCount)
            if (table == null) {
                mergedPrefixRaw.filter { it != prefix }.take(topK)
            } else {
                EnglishContractionCompletion.apply(prefix, mergedPrefixRaw, queryCount) { word ->
                    table.display(word).takeIf { it != word } ?: table.offer(word)
                }.filter { it != prefix }.take(topK)
            }
        } else {
            emptyList()
        }

        // 独立单字母小写 i -> I（受光标前后边界保护，排除 'i'、foo.i、a@i.com、光标右贴字母等）
        if (spellCorrectionEnabled && prefix == "i") {
            if (!standaloneIAllowed) {
                return EnglishSuggestionResult(prefixWords, pins = pins)
            }
            val singleI = SpellCorrectionCandidate(
                word = "I",
                canonical = "i",
                editCost = 0.25f,
                totalScore = 0.25f,
                rank = 14,
            )
            val merged = (listOf("I") + prefixWords.filterNot { it == "I" || it == "i" }).take(topK)
            return EnglishSuggestionResult(
                words = merged,
                autoCorrection = if (hasTopPin) null else singleI,
                correctionWords = setOf("I"),
                pins = pins,
            )
        }

        if (!spellCorrectionEnabled || !initialized || prefix.length < 2 || !prefix.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return EnglishSuggestionResult(prefixWords, pins = pins)
        }

        val engine = trieEngine ?: return EnglishSuggestionResult(prefixWords, pins = pins)
        val knownInBuiltin = engine.containsWord(prefix)
        val knownInPersonalOrImported = personal.any { it.equals(prefix, ignoreCase = true) } ||
            imported.any { it.equals(prefix, ignoreCase = true) }
        val isObservedInMemory = rimeDir != null && runCatching {
            com.kingzcheung.xime.settings.EnglishWordMemory.isObserved(rimeDir, prefix)
        }.getOrDefault(false)
        val isKnownExactWord = knownInBuiltin || knownInPersonalOrImported

        // 无歧义去撇号缩写规范化（im -> I'm、ive -> I've、dont -> don't、thats -> that's 等）：
        // 即使关闭智能联想或原词在内置词表里也给出建议；仅非歧义词（不在 PLAIN_WORDS）、非个人/观察词、
        // 非全大写 IM、非句中手动大写的姓名 Ive 时，允许随空格/标点自动补撇号。
        val lowerPrefix = prefix.lowercase()
        val contractionRaw = table?.let { t ->
            t.display(lowerPrefix).takeIf { it != lowerPrefix } ?: t.offer(lowerPrefix)
        }
        val contractionCased = contractionRaw?.let { EnglishContractionCompletion.casedContraction(it, prefix) }
            ?.takeIf { it != prefix && it.lowercase() !in demoted }
        if (contractionCased != null) {
            val isPlainWord = EnglishContractionCompletion.isPlainWord(lowerPrefix)
            val isManualIveName = lowerPrefix == "ive" && prefix[0].isUpperCase() && !sentenceStartAutoCapped
            val allowAutoContraction = !isPlainWord &&
                !knownInPersonalOrImported &&
                !isObservedInMemory &&
                !hasTopPin &&
                !isManualIveName &&
                com.kingzcheung.xime.service.EnglishAutoCorrect.isEligibleWord(prefix)
            val autoCand = if (allowAutoContraction) {
                SpellCorrectionCandidate(
                    word = contractionCased,
                    canonical = contractionCased.lowercase(),
                    editCost = 0.25f,
                    totalScore = 0.25f,
                    rank = 50,
                )
            } else null
            val merged = (listOf(contractionCased) + prefixWords.filterNot { it.equals(contractionCased, ignoreCase = true) || it == prefix })
                .take(topK)
            return EnglishSuggestionResult(
                words = merged,
                autoCorrection = autoCand,
                correctionWords = setOf(contractionCased),
                pins = pins,
            )
        }

        // 当输入已是合法词且（关闭前缀补全或已有充足前缀补全）时，不干扰正常补全，也绝不触发自动纠正
        if (isKnownExactWord && (!prefixCompletionEnabled || prefixWords.size >= topK)) {
            return EnglishSuggestionResult(prefixWords, pins = pins)
        }

        // 双词表仅在已载入时立即使用，未载入时后台预热一次，确保不阻塞当前按键
        val bigrams = com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams()
        if (bigrams == null && previousWord != null && bigramWarmupStarted.compareAndSet(false, true)) {
            val appCtx = context.applicationContext
            warmupScope.launch {
                runCatching { com.kingzcheung.xime.glide.GlideLexicon.bigrams(appCtx) }
            }
        }

        val corrections = engine.spellCorrectSync(
            typed = prefix,
            topK = topK + demoted.size.coerceAtMost(4),
            neighborMapEncoded = neighborMapEncoded,
            previousWord = previousWord,
            bigrams = bigrams,
            displayFormatter = table?.let { c -> { w -> c.display(w) } },
        ).filter { candidate ->
            !candidate.word.equals(prefix, ignoreCase = false) &&
                (demoted.isEmpty() || candidate.word.lowercase() !in demoted)
        }.take(topK)

        if (corrections.isEmpty()) {
            return EnglishSuggestionResult(prefixWords, pins = pins)
        }

        val topAuto = if (!isKnownExactWord && !isObservedInMemory && !hasTopPin) {
            EnglishSpellCorrector.isConfidentAutoCorrection(prefix, corrections)
        } else {
            null
        }

        val correctionWords = corrections.map { it.word }
        val finalWords = mergePrefixAndCorrections(
            prefix = prefix,
            isKnownExactWord = isKnownExactWord,
            prefixWords = prefixWords,
            corrections = corrections,
            correctionWords = correctionWords,
            topK = topK,
        )
        val prefixLower = prefixWords.mapTo(HashSet()) { it.lowercase() }
        val markedCorrections = correctionWords.filterTo(HashSet()) { w ->
            w in finalWords && w.lowercase() !in prefixLower
        }
        if (topAuto != null && topAuto.word in finalWords) {
            markedCorrections.add(topAuto.word)
        }
        return EnglishSuggestionResult(
            words = finalWords,
            autoCorrection = topAuto,
            correctionWords = markedCorrections,
            pins = pins,
        )
    }

    internal fun mergePrefixWordSources(
        prefix: String,
        bundled: List<String>,
        personal: List<String>,
        frequent: List<String>,
        imported: List<String>,
        queryCount: Int,
    ): List<String> {
        if (personal.isEmpty() && frequent.isEmpty() && imported.isEmpty()) return bundled
        val topBundled = bundled.firstOrNull()?.takeIf { top ->
            top != prefix &&
                personal.none { it.equals(top, ignoreCase = true) } &&
                frequent.none { it.equals(top, ignoreCase = true) }
        }
        val exactSelf = bundled.firstOrNull { it == prefix }
        return (listOfNotNull(exactSelf, topBundled) + personal + frequent + imported + bundled)
            .distinctBy { word ->
                if (word.equals(prefix, ignoreCase = true) && word != prefix) "case:$word" else word.lowercase()
            }
            .take(queryCount + 1)
    }

    internal fun mergePrefixAndCorrections(
        prefix: String,
        isKnownExactWord: Boolean,
        prefixWords: List<String>,
        corrections: List<SpellCorrectionCandidate>,
        correctionWords: List<String>,
        topK: Int,
    ): List<String> {
        if (prefixWords.isEmpty()) return correctionWords.take(topK)
        if (isKnownExactWord) {
            return (prefixWords + correctionWords).distinctBy { it.lowercase() }.filter { it != prefix }.take(topK)
        }
        val top = corrections.firstOrNull()
        // 原词不是合法词且存在极高把握单步纠错（如 teh -> the，即使词典里有冷门前缀词 tehran），纠错首选置顶
        val promoteCorrection = top != null && (
            (top.editCost <= 0.85f && top.rank <= 2_000) ||
                (prefixWords.size <= 1 && top.editCost <= 1.05f && top.rank <= 8_000)
            )
        val combined = if (promoteCorrection) {
            listOf(top.word) + prefixWords.take(2) + correctionWords.drop(1) + prefixWords.drop(2)
        } else {
            prefixWords + correctionWords
        }
        return combined.distinctBy { it.lowercase() }.filter { it != prefix }.take(topK)
    }
    
    private suspend fun getChineseAssociations(
        context: Context,
        inputText: String,
        topK: Int
    ): List<AssociationCandidate> = withContext(Dispatchers.Default) {
        try {
            if (!AssociationManager.isInitialized()) {
                val initSuccess = withContext(Dispatchers.IO) {
                    AssociationManager.initialize(context)
                }
                if (!initSuccess) {
                    Log.e(TAG, "AssociationManager initialization failed")
                    return@withContext emptyList()
                }
            }
            
            val candidates = AssociationManager.predict(inputText, topK)
            
            candidates
        } catch (e: Exception) {
            Log.e(TAG, "Chinese associations failed", e)
            emptyList()
        }
    }
    
    fun isReady(): Boolean = isInitialized

    fun isInitialized(): Boolean = isInitialized

    fun isBuiltinEnglishWord(word: String): Boolean = trieEngine?.containsWord(word) == true
    
    fun isTrieInitialized(): Boolean = trieEngine?.isInitialized() ?: false
    
    fun release() {
        trieEngine?.release()
        trieEngine = null
        contractions = null
        isInitialized = false
    }
}
