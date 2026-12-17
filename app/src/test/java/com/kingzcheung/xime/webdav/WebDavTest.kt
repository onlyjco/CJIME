package com.kingzcheung.xime.webdav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WebDavTest {
    @Test fun `join encodes folder and file name and keeps directory slash`() {
        assertEquals("https://dav.jianguoyun.com/dav/CyIME/backups/",
            WebDav.join("https://dav.jianguoyun.com/dav/", "CyIME", "backups/"))
        assertEquals("https://dav.example.com/dav/My%20Folder/backups/CyIME%E5%A4%87%E4%BB%BD-1.zip",
            WebDav.join("https://dav.example.com/dav", "/My Folder/", "backups/CyIME备份-1.zip"))
        assertEquals("https://dav.example.com/CyIME/", WebDav.join(" https://dav.example.com/ ", "CyIME", ""))
    }

    @Test fun `propfind with D prefix lists files and folders`() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/dav/CyIME/backups/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/CyIME/backups/CyIME%E5%A4%87%E4%BB%BD-2026-11-25-101010.zip</d:href><d:propstat><d:prop>
                <d:getcontentlength>12345</d:getcontentlength>
                <d:getlastmodified>Wed, 25 Nov 2026 01:10:10 GMT</d:getlastmodified>
                <d:resourcetype/></d:prop></d:propstat></d:response>
            </d:multistatus>"""
        val entries = parsePropfind(xml)
        assertEquals(2, entries.size)
        assertTrue(entries[0].directory)
        val file = entries[1]
        assertFalse(file.directory)
        assertEquals("CyIME备份-2026-11-25-101010.zip", file.name)
        assertEquals(12345L, file.size)
        val expected = Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear(); set(2026, Calendar.NOVEMBER, 25, 1, 10, 10)
        }.timeInMillis
        assertEquals(expected, file.modifiedAt)
    }

    @Test fun `propfind without prefix and with full url href`() {
        val xml = """<multistatus xmlns="DAV:"><response><href>https://dav.example.com/CyIME/a+b.zip</href>
            <propstat><prop><getcontentlength>7</getcontentlength></prop></propstat></response></multistatus>"""
        val entry = parsePropfind(xml).single()
        assertEquals("/CyIME/a+b.zip", entry.href)
        assertEquals("a+b.zip", entry.name)
        assertEquals(7L, entry.size)
    }

    @Test fun `common failures read as plain words`() {
        assertTrue(davStatusMessage(401).contains("应用密码"))
        assertTrue(davStatusMessage(503).contains("限流"))
        assertEquals("服务器返回 HTTP 500", davStatusMessage(500))
    }

    @Test fun `backup file name sorts by time`() {
        val a = WebDavBackup.fileName(java.util.Date(0))
        assertTrue(a.startsWith("CJ输入法备份-") && a.endsWith(".zip"))
        assertFalse(WebDavBackup.isAutoBackupName(a))
        val auto = WebDavBackup.autoFileName(java.util.Date(0))
        assertTrue(auto.startsWith("CJ输入法自动备份-") && auto.endsWith(".zip"))
        assertTrue(WebDavBackup.isAutoBackupName(auto))
    }

    @Test fun `selectAutoBackupsToDelete prunes oldest auto backups and never touches manual backups`() {
        val entries = listOf(
            WebDavBackup.Entry("CJ输入法备份-2026-12-01-010000.zip", 100, 1000),
            WebDavBackup.Entry("CJ输入法自动备份-2026-12-01-020000.zip", 100, 2000),
            WebDavBackup.Entry("CJ输入法自动备份-2026-12-02-020000.zip", 100, 3000),
            WebDavBackup.Entry("CJ输入法自动备份-2026-12-03-020000.zip", 100, 4000),
            WebDavBackup.Entry("CJ输入法自动备份-2026-12-04-020000.zip", 100, 5000),
            WebDavBackup.Entry("CJ输入法备份-2026-12-05-010000.zip", 100, 6000),
        )
        val toDelete = WebDavBackup.selectAutoBackupsToDelete(entries, keepCount = 2)
        assertEquals(
            listOf("CJ输入法自动备份-2026-12-02-020000.zip", "CJ输入法自动备份-2026-12-01-020000.zip"),
            toDelete.map { it.name },
        )
        assertTrue(WebDavBackup.selectAutoBackupsToDelete(entries, keepCount = 0).isEmpty())
        assertTrue(WebDavBackup.selectAutoBackupsToDelete(entries, keepCount = 5).isEmpty())
    }

    @Test fun `auto backup interval ids resolve cleanly`() {
        assertEquals(WebDavAutoBackup.Interval.OFF, WebDavAutoBackup.Interval.fromId(null))
        assertEquals(WebDavAutoBackup.Interval.OFF, WebDavAutoBackup.Interval.fromId("unknown"))
        assertEquals(WebDavAutoBackup.Interval.DAILY, WebDavAutoBackup.Interval.fromId("daily"))
        assertEquals(WebDavAutoBackup.Interval.EVERY_3_DAYS, WebDavAutoBackup.Interval.fromId("every_3_days"))
        assertEquals(WebDavAutoBackup.Interval.WEEKLY, WebDavAutoBackup.Interval.fromId("weekly"))
    }
}
