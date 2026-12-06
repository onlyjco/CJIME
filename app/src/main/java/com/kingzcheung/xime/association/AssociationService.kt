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
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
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
        spellCorrectionEnabled: Boolean = true,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
    ): EnglishSuggestionResult = withContext(Dispatchers.Default) {
        if (prefix.isEmpty() || topK <= 0) return@withContext EnglishSuggestionResult(emptyList())
        // 打了撇号（what'、don'）：词表里没有撇号，补全从缩写表里找对得上的（what's、don't）。
        if (ApostropheCompletion.APOSTROPHE in prefix) {
            if (!initialize(context)) return@withContext EnglishSuggestionResult(emptyList())
            val table = contractions ?: return@withContext EnglishSuggestionResult(emptyList())
            return@withContext EnglishSuggestionResult(
                words = EnglishContractionCompletion.withApostrophe(prefix, table.forms(), topK),
            )
        }
        val queryCount = topK + 1
        val initialized = initialize(context)
        val bundled = if (initialized) trieEngine?.predict(prefix, queryCount).orEmpty().map { it.text }
            else emptyList()
        val (personal, imported) = withContext(Dispatchers.IO) {
            val personalWords = runCatching {
                val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context)
                com.kingzcheung.xime.settings.EnglishWordMemory.completions(rimeDir, prefix, queryCount)
            }.getOrDefault(emptyList())
            val importedWords = try {
                com.kingzcheung.xime.settings.CellDictionaryManager.store(context).englishCompletions(prefix, queryCount)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Cannot read imported English words", e)
                emptyList()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid imported dictionary state", e)
                emptyList()
            }
            personalWords to importedWords
        }
        val mergedPrefixRaw = if (personal.isEmpty() && imported.isEmpty()) bundled else
            (bundled.take(1) + personal + imported + bundled.drop(1)).distinctBy { it.lowercase() }.take(queryCount)
        val table = contractions
        val prefixWords = if (table == null) {
            mergedPrefixRaw.filter { it != prefix }.take(topK)
        } else {
            EnglishContractionCompletion.apply(prefix, mergedPrefixRaw, queryCount) { word ->
                table.display(word).takeIf { it != word } ?: table.offer(word)
            }.filter { it != prefix }.take(topK)
        }

        if (!spellCorrectionEnabled || !initialized || prefix.length < 2 || !prefix.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return@withContext EnglishSuggestionResult(prefixWords)
        }

        val engine = trieEngine ?: return@withContext EnglishSuggestionResult(prefixWords)
        val knownInBuiltin = engine.containsWord(prefix)
        val knownInPersonalOrImported = personal.any { it.equals(prefix, ignoreCase = true) } ||
            imported.any { it.equals(prefix, ignoreCase = true) }
        val isKnownExactWord = knownInBuiltin || knownInPersonalOrImported

        // 当输入已是合法词且已有充足前缀补全时，不干扰正常补全，也绝不触发自动纠正
        if (isKnownExactWord && prefixWords.size >= topK) {
            return@withContext EnglishSuggestionResult(prefixWords)
        }

        // 双词表仅在已载入时立即使用，未载入时后台预热一次，确保不阻塞当前按键
        val bigrams = com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams()
        if (bigrams == null && previousWord != null && bigramWarmupStarted.compareAndSet(false, true)) {
            val appCtx = context.applicationContext
            warmupScope.launch {
                runCatching { com.kingzcheung.xime.glide.GlideLexicon.bigrams(appCtx) }
            }
        }

        val corrections = engine.spellCorrect(
            typed = prefix,
            topK = topK,
            neighborMapEncoded = neighborMapEncoded,
            previousWord = previousWord,
            bigrams = bigrams,
            displayFormatter = table?.let { c -> { w -> c.display(w) } },
        ).filter { !it.word.equals(prefix, ignoreCase = false) }

        if (corrections.isEmpty()) {
            return@withContext EnglishSuggestionResult(prefixWords)
        }

        val topAuto = if (!isKnownExactWord) {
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
        EnglishSuggestionResult(words = finalWords, autoCorrection = topAuto)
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
