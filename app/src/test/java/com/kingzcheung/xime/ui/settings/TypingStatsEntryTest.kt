package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 关掉打字统计后要能开回来：入口已迁至「通用与系统」，统计页内保留常驻开关，
 * 搜索索引也指向同一路径，不能把标题栏小字当唯一入口。
 */
class TypingStatsEntryTest {
    private val other = File("src/main/java/com/kingzcheung/xime/ui/settings/OtherSettingsScreen.kt").readText()
    private val stats = File("src/main/java/com/kingzcheung/xime/ui/settings/TypingStatsScreen.kt").readText()
    private val search = File("src/main/java/com/kingzcheung/xime/ui/settings/SettingsSearch.kt").readText()

    @Test fun typingStatsRemainsReachableAndReEnableableWhenDisabled() {
        assertTrue("通用与系统页要有打字统计入口", other.contains("title = \"打字统计\""))
        assertTrue("统计页要保留开启开关", stats.contains("SettingsToggleItem"))
        assertTrue("统计页关闭统计后不能提前 return 藏掉开关", stats.contains("记录打字统计"))
        assertTrue("搜索索引要能直达打字统计页", search.contains("page(\"打字统计\", other, SettingsRoutes.TypingStats"))
    }
}
