package com.kingzcheung.xime.clipboard

import com.kingzcheung.xime.ui.keyboard.CandidateBarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteTriggerIndexTest {
    private fun textCard(id: Long, text: String, title: String = "", code: String = "", sensitive: Boolean = false) =
        ClipboardCard.Text(ClipboardItem(id = id, text = text, title = title, code = code, sensitive = sensitive))

    @Test fun matchesExactTitleAndCaseInsensitiveCodePinnedFirst() {
        val normal = textCard(-1L, "北京市朝阳区1号", title = "公司地址", code = "dz")
        val pinned = textCard(-2L, "上海市浦东新区2号", title = "公司地址", code = "DZ")
        val sensitive = textCard(-3L, "secret", title = "密码", code = "mm", sensitive = true)
        val selfSame = textCard(-4L, "邮箱", title = "邮箱", code = "yx")
        val items = listOf(normal, pinned, sensitive, selfSame)

        val index = buildFavoriteTriggerIndex(items, pinnedKeys = setOf(pinned.key))

        val byTitle = matchFavoriteTrigger(index, "公司地址")
        assertEquals(listOf(-2L, -1L), byTitle.map { it.id })
        assertTrue(byTitle.all { it.matchedToken == "公司地址" && !it.isCode })

        val byCode = matchFavoriteTrigger(index, "Dz")
        assertEquals(listOf(-2L, -1L), byCode.map { it.id })
        assertTrue(byCode.all { it.matchedToken == "Dz" && it.isCode })

        assertTrue(matchFavoriteTrigger(index, "密码").isEmpty())
        assertTrue(matchFavoriteTrigger(index, "邮箱").isEmpty())
        assertEquals(listOf(-4L), matchFavoriteTrigger(index, "YX").map { it.id })
        assertTrue(matchFavoriteTrigger(index, "地址").isEmpty())
    }

    @Test fun candidateBarShowsFavoriteCapsuleWithoutExpandArrowWhenNoAssociations() {
        val match = FavoriteTriggerMatch(-1L, "公司地址", "北京市朝阳区1号", "公司地址", isCode = false)
        val bar = CandidateBarState.from(
            candidates = emptyList(),
            candidateComments = emptyList(),
            inputText = "",
            isComposing = false,
            associationCandidates = emptyList(),
            isShowingRecentClipboard = false,
            hasNextPage = false,
            favoriteMatches = listOf(match),
        )
        assertTrue(bar is CandidateBarState.AssociationOnly)
        val assoc = bar as CandidateBarState.AssociationOnly
        assertEquals(listOf(match), assoc.favoriteMatches)
        assertFalse(assoc.hasMore)
    }
}
