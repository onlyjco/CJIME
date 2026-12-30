package com.kingzcheung.xime.clipboard.sync

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.UUID

class FavoritesRelayTest {
    private val key = ByteArray(32) { (it * 3 + 1).toByte() }
    private val group = UUID.randomUUID().toString()
    private val phoneA = UUID.randomUUID().toString()
    private val phoneB = UUID.randomUUID().toString()

    private class MemoryStore : RelayStore {
        val files = LinkedHashMap<String, ByteArray>()
        var gets = 0
        var puts = 0
        var folders = 0
        override suspend fun ensureFolder() { folders++ }
        override suspend fun put(deviceId: String, file: ByteArray) { files[deviceId] = file; puts++ }
        override suspend fun list() = files.map { (device, data) ->
            val etag = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }.take(12)
            RelayEntry(device, etag, data.size.toLong())
        }
        override suspend fun get(deviceId: String): ByteArray? { gets++; return files[deviceId] }
    }

    @Test fun `envelope encrypts payload and binds group and device via AAD`() {
        val snapshot = FavoritesSnapshot(
            orderUpdatedAt = 500L,
            orderUpdatedBy = phoneA,
            order = listOf("id-1"),
            items = listOf(
                SyncedFavoriteEntry("id-1", "收货地址：上海市", title = "地址", code = "dz", pinned = true, updatedAt = 500L, updatedBy = phoneA, timestamp = 400L),
            ),
        )
        val sealed = FavoritesEnvelope.seal(key, group, phoneA, snapshot)
        assertEquals("CYF1", String(sealed, 0, 4, Charsets.US_ASCII))
        assertFalse(String(sealed, Charsets.UTF_8).contains("上海市"))
        val opened = FavoritesEnvelope.open(key, group, phoneA, sealed)
        assertNotNull(opened)
        assertEquals(snapshot.canonicalDigest(), opened!!.canonicalDigest())
        assertNull(FavoritesEnvelope.open(ByteArray(32) { 9 }, group, phoneA, sealed))
        assertNull(FavoritesEnvelope.open(key, UUID.randomUUID().toString(), phoneA, sealed))
        assertNull(FavoritesEnvelope.open(key, group, phoneB, sealed))
        val tampered = sealed.clone().also { it[it.size - 18] = (it[it.size - 18].toInt() xor 1).toByte() }
        assertNull(FavoritesEnvelope.open(key, group, phoneA, tampered))
        assertNull(FavoritesEnvelope.open(key, group, phoneA, sealed.copyOf(16)))
    }

    @Test fun `merge handles edit, pin, delete tombstone, pruning, and is commutative`() {
        val now = 100L * 24 * 3600 * 1000
        val staleDelete = now - FAVORITES_TOMBSTONE_RETENTION_MS - 1_000L
        val a = FavoritesSnapshot(
            orderUpdatedAt = now - 5_000L,
            orderUpdatedBy = phoneA,
            order = listOf("1", "2"),
            items = listOf(
                SyncedFavoriteEntry("1", "旧文本", title = "t1", pinned = false, updatedAt = now - 5_000L, updatedBy = phoneA, timestamp = now - 5_000L),
                SyncedFavoriteEntry("2", "会被删", pinned = true, updatedAt = now - 5_000L, updatedBy = phoneA, timestamp = now - 6_000L),
                SyncedFavoriteEntry("old-del", "", deleted = true, updatedAt = staleDelete, updatedBy = phoneA, timestamp = staleDelete),
            ),
        )
        val b = FavoritesSnapshot(
            orderUpdatedAt = now - 3_000L,
            orderUpdatedBy = phoneB,
            order = listOf("3", "1"),
            items = listOf(
                SyncedFavoriteEntry("1", "新文本", title = "t1", code = "x", pinned = true, updatedAt = now - 3_000L, updatedBy = phoneB, timestamp = now - 5_000L),
                SyncedFavoriteEntry("2", "", deleted = true, updatedAt = now - 2_000L, updatedBy = phoneB, timestamp = now - 6_000L),
                SyncedFavoriteEntry("3", "新增项", pinned = false, updatedAt = now - 2_500L, updatedBy = phoneB, timestamp = now - 2_500L),
            ),
        )
        val ab = mergeFavoritesSnapshots(a, listOf(b), nowMs = now)
        val ba = mergeFavoritesSnapshots(b, listOf(a), nowMs = now)
        assertTrue(ab.changed)
        assertEquals(ab.snapshot.canonicalDigest(), ba.snapshot.canonicalDigest())
        assertEquals(listOf("3", "1"), ab.snapshot.order)
        val live = ab.snapshot.liveItems.associateBy { it.syncId }
        assertEquals(setOf("1", "3"), live.keys)
        assertEquals("新文本", live["1"]!!.text)
        assertEquals("x", live["1"]!!.code)
        assertTrue(live["1"]!!.pinned)
        // 未过期墓碑保留，超期墓碑清理。
        val deletedIds = ab.snapshot.items.filter { it.deleted }.map { it.syncId }.toSet()
        assertEquals(setOf("2"), deletedIds)
    }

    @Test fun `duplicate live texts from independent devices converge without duplicates`() {
        val now = 10_000L
        val a = FavoritesSnapshot(
            orderUpdatedAt = 100L,
            orderUpdatedBy = phoneA,
            order = listOf("uuid-a"),
            items = listOf(SyncedFavoriteEntry("uuid-a", "谢谢", title = "礼貌", updatedAt = 100L, updatedBy = phoneA, timestamp = 100L)),
        )
        val b = FavoritesSnapshot(
            orderUpdatedAt = 120L,
            orderUpdatedBy = phoneB,
            order = listOf("uuid-b"),
            items = listOf(SyncedFavoriteEntry("uuid-b", "谢谢", code = "xx", updatedAt = 200L, updatedBy = phoneB, timestamp = 200L)),
        )
        val ab = mergeFavoritesSnapshots(a, listOf(b), nowMs = now)
        val ba = mergeFavoritesSnapshots(b, listOf(a), nowMs = now)
        assertEquals(ab.snapshot.canonicalDigest(), ba.snapshot.canonicalDigest())
        assertEquals(1, ab.snapshot.liveItems.size)
        assertEquals("uuid-b", ab.snapshot.liveItems.single().syncId)
        assertEquals("xx", ab.snapshot.liveItems.single().code)
        val tombstone = ab.snapshot.items.single { it.deleted }
        assertEquals("uuid-a", tombstone.syncId)
        assertEquals(200L, tombstone.updatedAt)
        // 再合并一次幂等不变化。
        assertFalse(mergeFavoritesSnapshots(ab.snapshot, listOf(ba.snapshot), nowMs = now).changed)
    }

    @Test fun `unseen live items prepend by timestamp and relay skips unchanged etags`() = runBlocking {
        val store = MemoryStore()
        val syncA = FavoritesRelaySync(store, key, group, phoneA)
        val syncB = FavoritesRelaySync(store, key, group, phoneB)
        val localA = FavoritesSnapshot(
            orderUpdatedAt = 100L,
            orderUpdatedBy = phoneA,
            order = listOf("a1"),
            items = listOf(SyncedFavoriteEntry("a1", "常用A", updatedAt = 100L, updatedBy = phoneA, timestamp = 100L)),
        )
        val localB = FavoritesSnapshot(
            orderUpdatedAt = 50L,
            orderUpdatedBy = phoneB,
            order = listOf("b1"),
            items = listOf(SyncedFavoriteEntry("b1", "常用B", updatedAt = 300L, updatedBy = phoneB, timestamp = 300L)),
        )
        syncA.upload(localA)
        syncB.upload(localB)

        val pullA = syncA.pull(localA, nowMs = 1_000L)
        assertTrue(pullA.changed)
        assertEquals(1, pullA.fetchedCount)
        assertEquals(listOf("b1", "a1"), pullA.merged.order)
        val getsBefore = store.gets
        val pullA2 = syncA.pull(pullA.merged, nowMs = 1_000L)
        assertFalse(pullA2.changed)
        assertEquals(0, pullA2.fetchedCount)
        assertEquals("ETag 未变化不应重复下载", getsBefore, store.gets)
    }

    @Test fun `webdav favorites store uses isolated favorites subfolder`() = runBlocking {
        val seen = ArrayList<String>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            seen += "${request.method} ${request.url.encodedPath}"
            val body = if (request.method == "PROPFIND") "<D:multistatus xmlns:D=\"DAV:\"/>" else ""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (request.method == "MKCOL") 405 else 200)
                .message("OK").body(body.toResponseBody("application/xml".toMediaType())).build()
        }).build()
        val store = WebDavRelayStore(
            root = "https://dav.example.com/dav/",
            groupId = group,
            user = "u",
            password = "p",
            client = client,
            subfolder = "favorites",
            maxFileBytes = FavoritesEnvelope.MAX_FILE_BYTES,
        )
        store.ensureFolder()
        store.put(phoneA, byteArrayOf(1, 2, 3))
        assertEquals(emptyList<RelayEntry>(), store.list())
        val base = "/dav/CyIME-Sync/$group/favorites"
        assertEquals(
            listOf(
                "MKCOL /dav/CyIME-Sync/",
                "MKCOL /dav/CyIME-Sync/$group/",
                "MKCOL $base/",
                "PUT $base/$phoneA.cyr",
                "PROPFIND $base/",
            ),
            seen,
        )
    }
}
