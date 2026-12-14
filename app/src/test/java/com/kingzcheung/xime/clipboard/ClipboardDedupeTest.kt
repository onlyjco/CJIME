package com.kingzcheung.xime.clipboard

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.db.ClipboardDatabase
import com.kingzcheung.xime.clipboard.db.ClipboardEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 剪贴板去重（用户 10-30）：同一段文字只留一条，首尾空白不算区别；固定内容和它的编码不丢。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class ClipboardDedupeTest {
    private val database = Room.inMemoryDatabaseBuilder<ClipboardDatabase>(
        ApplicationProvider.getApplicationContext<Context>(),
    ).setDriver(AndroidSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
    private val dao = database.clipboardDao()

    @After fun close() = database.close()

    private suspend fun all() = dao.observeAll().first()

    @Test fun copyingTheSameTextWithDifferentEndsKeepsOneRecordWithTheNewestText() = runBlocking {
        assertTrue(dao.upsert("送到前台", 100))
        assertFalse(dao.upsert("送到前台\n", 200))
        assertFalse(dao.upsert("　送到前台 ", 300))
        val records = all()
        assertEquals(1, records.size)
        assertEquals("　送到前台 ", records.single().text)
        assertEquals(300L, records.single().timestamp)
        // Different text inside still counts as different.
        assertTrue(dao.upsert("送到 前台", 400))
        assertEquals(2, all().size)
    }

    @Test fun copyingFixedTextKeepsTheFixedRecordAndItsText() = runBlocking {
        val fixed = dao.insertPinnedText("我的地址", "dz", 100)
        assertFalse(dao.upsert("我的地址\n", 200))
        val records = all()
        assertEquals(1, records.size)
        assertEquals(fixed, records.single().id)
        assertEquals("我的地址", records.single().text)
        assertEquals("dz", records.single().code)
        assertEquals(200L, records.single().timestamp)
    }

    @Test fun fixingTextFromHistoryPinsThatRecordInsteadOfAddingOne() = runBlocking {
        dao.upsert("会议室 302", 100)
        val history = all().single().id
        assertEquals(history, dao.addPinned("会议室 302", "", 200))
        val records = all()
        assertEquals(1, records.size)
        assertTrue(records.single().isPinned)
        // The same fixed text and code again only moves up.
        assertEquals(history, dao.addPinned("会议室 302", "", 300))
        assertEquals(1, all().size)
        // A different trigger code on equal text is a separate fixed record, as before.
        dao.addPinned("会议室 302", "hys", 400)
        assertEquals(2, all().size)
    }

    @Test fun existingDuplicatesAreRemovedOnceKeepingTheNewestAndEveryFixedRecord() = runBlocking {
        dao.insert(ClipboardEntry(text = "旧的重复", timestamp = 100))
        dao.insert(ClipboardEntry(text = "旧的重复 ", timestamp = 300))
        dao.insert(ClipboardEntry(text = "旧的重复", timestamp = 200))
        dao.insert(ClipboardEntry(text = "固定过的", timestamp = 50, isPinned = true, code = "a"))
        dao.insert(ClipboardEntry(text = "固定过的", timestamp = 60, isPinned = true, code = "b"))
        dao.insert(ClipboardEntry(text = "固定过的\n", timestamp = 500))
        dao.insert(ClipboardEntry(text = "只有一条", timestamp = 400))
        assertEquals(3, dao.deleteDuplicateHistory())
        val records = all()
        assertEquals(listOf("只有一条", "旧的重复 ", "固定过的", "固定过的"), records.map { it.text })
        assertEquals(setOf("a", "b"), records.filter { it.isPinned }.map { it.code }.toSet())
        assertEquals(0, dao.deleteDuplicateHistory())
    }

    @Test fun editingIntoExistingTextLeavesOneRecord() = runBlocking {
        dao.upsert("甲", 100)
        dao.upsert("乙", 200)
        val edited = all().first { it.text == "乙" }.id
        assertTrue(dao.updateClipboardItemAndDeduplicate(edited, "甲", null, 300, "j"))
        assertEquals(listOf(edited), all().map { it.id })
        assertEquals("j", dao.findById(edited)?.searchKey)
    }

    @Test fun editingMissingRecordDoesNotDeleteOtherHistoryCopies() = runBlocking {
        dao.upsert("保留历史", 100)
        val survivorId = all().single().id
        val updated = dao.updateClipboardItemAndDeduplicate(
            id = 999_999L,
            text = "保留历史",
            code = null,
            now = 200,
            searchKey = "blls",
        )
        assertFalse(updated)
        assertEquals(listOf(survivorId), all().map { it.id })
    }

    @Test fun staleSearchKeyBackfillCannotOverwriteFreshEdit() = runBlocking {
        val id = dao.insert(ClipboardEntry(text = "旧标题", timestamp = 100, searchKey = ""))
        val staleBatch = dao.missingSearchKeys(10)
        assertEquals(1, staleBatch.size)
        // 回填落库前用户完成了编辑并同语句写入新检索键
        assertTrue(dao.updateClipboardItemAndDeduplicate(id, "新内容", null, 200, "xnr"))
        // 迟到的旧批次尝试回填旧词检索键，必须受条件拦截影响 0 行
        val affected = dao.setSearchKeyIfUnchanged(staleBatch.single().id, staleBatch.single().text, "jbt")
        assertEquals(0, affected)
        assertEquals("xnr", dao.findById(id)?.searchKey)
    }

    @Test fun transactionalEditRollsBackEvictionWhenUpdateFails() = runBlocking {
        dao.insert(ClipboardEntry(text = "F".repeat(160), timestamp = 50, isPinned = true))
        val oldestId = dao.insert(ClipboardEntry(text = "H".repeat(30), timestamp = 100))
        val lockedId = dao.insert(ClipboardEntry(text = "旧", timestamp = 150, isQuickSend = true))
        // stored=190, capacity=200 (1/4=50), growth=23<=50：makeRoom 会实际删掉 oldestId 腾空间，
        // 随后目标因 isQuickSend=1 更新 0 行抛错，整个 SQLite 事务必须回滚并保住 oldestId。
        val threw = runCatching {
            dao.saveEditedClipboardInTransaction(
                id = lockedId,
                newText = "A".repeat(25),
                newCode = null,
                now = 200,
                searchKey = "a",
                capacity = 200,
            )
        }.isFailure
        assertTrue(threw)
        assertTrue(all().any { it.id == oldestId })
    }

    @Test fun transactionalEditReturnsStorageFullWithoutDeletingHistory() = runBlocking {
        val fixedId = dao.insert(ClipboardEntry(text = "F".repeat(40), timestamp = 100, isPinned = true))
        val targetId = dao.insert(ClipboardEntry(text = "短", timestamp = 200))
        val outcome = dao.saveEditedClipboardInTransaction(
            id = targetId,
            newText = "B".repeat(40),
            newCode = null,
            now = 300,
            searchKey = "b",
            capacity = 50,
        )
        assertEquals(-1, outcome)
        assertEquals(setOf(fixedId, targetId), all().map { it.id }.toSet())
    }

    @Test fun unmarkSensitiveIfTextMatchesDoesNotOverwriteFreshEdit() = runBlocking {
        val id = dao.insert(ClipboardEntry(text = "secret", timestamp = 100, sensitive = true, searchKey = ""))
        // 并发编辑已把正文改为普通内容并写入新检索键
        assertTrue(dao.updateClipboardItemAndDeduplicate(id, "普通文本", null, 200, "ptwb"))
        // 迟到的“不是密码”解除动作只携带旧文本与旧索引：取消敏感标记但不覆盖并发编辑写入的新检索键
        val affected = dao.unmarkSensitiveIfTextMatches(id, "secret", "sec")
        assertEquals(1, affected)
        val row = dao.findById(id)
        assertEquals(false, row?.sensitive)
        assertEquals("ptwb", row?.searchKey)
    }
}
