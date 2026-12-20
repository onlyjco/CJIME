package com.kingzcheung.xime.glide

/** 紧挨着的上一笔英文滑行：屏上的写法、它的候选和当时的大小写规则。 */
class PreviousGlide(val text: String, val candidates: List<GlideCandidate>, val case: (String) -> String)

/**
 * 一笔英文滑行怎么上屏。[replacePrevious] 不为空时先把上一笔滑行的词换成它（i 划到 m、n 之间是 in，
 * 接着划 done 就改成 I'm done）；[pair] 为真时 [alternatives] 是“上一个词 + 这个词”的整对，选中时连上一个词一起换。
 */
data class GlideCommitPlan(
    val replacePrevious: String?,
    val word: String,
    val alternatives: List<String>,
    val pair: Boolean,
) {
    /** 实时预览写的字：连上一个词一起改时两个词都写（I'm done），否则只写这个词。 */
    val preview: String get() = listOfNotNull(replacePrevious, word).joinToString(" ")
}

/**
 * 按上下文选词：有双词表时，紧挨着上一笔滑行就前后两个词一起选，否则按光标前的词 [before] 选这个词；
 * 双词表还没读入时按轨迹代价原样排序。缩写在这里换成上屏写法（dont → don't、im → I'm）。
 */
fun planGlideCommit(
    candidates: List<GlideCandidate>,
    case: (String) -> String,
    previous: PreviousGlide?,
    before: String?,
    lm: EnglishBigrams?,
    contractions: EnglishContractions?,
    extraCost: ((String) -> Float?)? = null,
    displayWord: ((String) -> String)? = null,
): GlideCommitPlan {
    fun shown(word: String, case: (String) -> String): String {
        val contracted = contractions?.display(word)?.takeIf { it != word }
        val base = contracted ?: displayWord?.invoke(word) ?: word
        return case(base)
    }
    fun offer(word: String, case: (String) -> String) = contractions?.offer(word)?.let(case)
    if (previous != null && lm != null && previous.candidates.isNotEmpty()) {
        val choices = rankGlideChoices(lm, before, previous.candidates, candidates, extraCost)
        val best = choices.first()
        val head = shown(best.previous!!, previous.case)
        val word = shown(best.word, case)
        val pairs = LinkedHashSet<String>()
        offer(best.word, case)?.let { pairs += "$head $it" }
        choices.drop(1)
            .filter { it.cost - best.cost <= MAX_ALTERNATIVE_COST_DELTA }
            .forEach { pairs += "${shown(it.previous!!, previous.case)} ${shown(it.word, case)}" }
        pairs -= "$head $word"
        return GlideCommitPlan(head.takeIf { it != previous.text }, word, pairs.take(MAX_ALTERNATIVES), pair = true)
    }
    // 备选词只保留与首选代价差在阈值内的近竞争词，不再把高代差冷门词硬凑满候选栏。
    val ranked: List<String> = if (lm == null) {
        val bestShape = candidates.first().shape
        candidates.filter { (it.shape - bestShape) * SHAPE_SCALE <= MAX_ALTERNATIVE_COST_DELTA }.map { it.word }
    } else {
        val choices = rankGlideChoices(lm, before, null, candidates, extraCost)
        val best = choices.first()
        choices.filter { it.cost - best.cost <= MAX_ALTERNATIVE_COST_DELTA }.map { it.word }
    }
    val word = shown(ranked.first(), case)
    val alternatives = LinkedHashSet<String>()
    offer(ranked.first(), case)?.let(alternatives::add)
    ranked.drop(1).forEach { alternatives += shown(it, case) }
    alternatives -= word
    return GlideCommitPlan(null, word, alternatives.take(MAX_ALTERNATIVES), pair = false)
}

/** 光标前紧挨着的英文词（去撇号、小写），用作上下文；隔着标点、换行或不是英文时为空。 */
fun glideContextWord(textBefore: String): String? =
    Regex("""(?:^|[\s"(“])([A-Za-z]+(?:['’][A-Za-z]+)?) ?$""").find(textBefore)?.groupValues?.get(1)
        ?.replace("'", "")?.replace("’", "")?.lowercase()

private const val MAX_ALTERNATIVES = 5
/** 备选词相对首选的最大允许代价差（nat）：10k 真实滑行实测 avgAlts 3.90→1.19、ctxT3 85.87%→85.65%。 */
private const val MAX_ALTERNATIVE_COST_DELTA = 7.0f
