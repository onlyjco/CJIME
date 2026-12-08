package com.kingzcheung.xime.service

internal data class CandidateForgetTarget(val index: Int, val text: String)

/** 展开页和候选栏有变换时都沿用来源映射，不把注入项或滑行备选当成引擎序号。 */
internal fun CandidateState.forgetTarget(index: Int, global: Boolean): CandidateForgetTarget? {
    if (engineRevision == 0L || isShowingRecentClipboard || showsCalculator) return null
    if (global) {
        val text = expandedCandidates.getOrNull(index)?.text?.takeIf { it.isNotEmpty() } ?: return null
        val action = expandedCandidateActions.getOrNull(index)
        if (action != null && (action.isPluginCandidate || action.glideInput != null)) return null
        val engineIndex = action?.engineIndex?.takeIf { it >= 0 } ?: index
        return CandidateForgetTarget(engineIndex, text)
    }
    val text = candidates.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: return null
    val engineIndex = if (candidateActions.isEmpty()) index
        else candidateActions.getOrNull(index)?.engineIndex?.takeIf { it >= 0 } ?: return null
    return CandidateForgetTarget(engineIndex, text)
}
