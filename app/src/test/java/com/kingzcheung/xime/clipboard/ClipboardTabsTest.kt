package com.kingzcheung.xime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardTabsTest {
    @Test fun normalizeOrderKeepsValidOrderDeduplicatesAndAppendsMissing() {
        val order = normalizeClipboardTabOrder("IMAGE,LINK,INVALID,IMAGE,ALL")
        assertEquals(
            listOf(
                ClipboardFilter.IMAGE,
                ClipboardFilter.LINK,
                ClipboardFilter.ALL,
                ClipboardFilter.TEXT,
                ClipboardFilter.ADDRESS,
                ClipboardFilter.PHONE,
                ClipboardFilter.EMAIL,
            ),
            order,
        )
    }

    @Test fun normalizeHiddenNeverHidesAll() {
        val hidden = normalizeHiddenClipboardTabs("ALL,PHONE,EMAIL,UNKNOWN")
        assertEquals(setOf(ClipboardFilter.PHONE, ClipboardFilter.EMAIL), hidden)
    }

    @Test fun resolveVisibleTabsRespectsOrderHiddenAndSwipe() {
        val tabs = resolveVisibleClipboardTabs("IMAGE,ALL,TEXT,LINK", "TEXT,EMAIL,ADDRESS,PHONE,ALL")
        assertEquals(
            listOf(
                ClipboardFilter.IMAGE.name,
                ClipboardFilter.ALL.name,
                ClipboardFilter.LINK.name,
            ),
            tabs.map { it.key },
        )
        assertEquals(ClipboardFilter.ALL.name, tabs.afterSwipe(tabs[0], 1).key)
        assertEquals(ClipboardFilter.LINK.name, tabs.afterSwipe(tabs[1], 1).key)
        assertEquals(ClipboardFilter.IMAGE.name, tabs.resolve(ClipboardTab.Category(ClipboardFilter.TEXT)).key)
    }
}
