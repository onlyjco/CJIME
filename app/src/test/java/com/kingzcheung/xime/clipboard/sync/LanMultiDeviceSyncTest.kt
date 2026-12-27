package com.kingzcheung.xime.clipboard.sync

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

class LanMultiDeviceSyncTest {
    @Before @After fun resetClock() {
        ClipboardClock.resetForTest()
    }
    @Test fun noteLocalNeverFallsBehindPreviouslyReceivedTimestamp() {
        val futureStamp = System.currentTimeMillis() + 60_000L
        val receivedHash = "received-${UUID.randomUUID()}"
        assertTrue(ClipboardClock.accept(receivedHash, futureStamp))

        val localHash = "local-${UUID.randomUUID()}"
        val localStamp = ClipboardClock.noteLocal(localHash, futureStamp - 120_000L)
        assertTrue("slow local clock must advance past last received stamp", localStamp > futureStamp)
        assertEquals(localStamp, ClipboardClock.noteLocal(localHash, futureStamp - 120_000L))
    }

    @Test fun mergeLanSyncPeerRowsDeduplicatesByIdAndPreservesSameNamePeers() {
        val p1 = WindowsPeer("id-1", "我的手机", "https://192.168.1.10:18741", "a".repeat(64), "t".repeat(43))
        val p2 = WindowsPeer("id-2", "我的手机", "https://192.168.1.11:18741", "b".repeat(64), "u".repeat(43))
        val p3 = WindowsPeer("id-3", "旧电脑", "https://192.168.1.12:18740", "c".repeat(64), "v".repeat(43))
        val h1 = HostedDevice("dev-1", "id-1", "我的手机", "hash-1")
        val hOnly = HostedDevice("dev-4", "id-4", "平板", "hash-4")
        val event1 = PeerSyncEvent("我的手机", incoming = true, timestampMs = 1_700_000_000_000L)

        val rows = mergeLanSyncPeerRows(
            saved = listOf(p1, p2, p3),
            hosted = listOf(h1, hOnly),
            reachable = mapOf("id-1" to true, "id-2" to false, "id-3" to true),
            pushStates = mapOf("id-1" to PeerPushState.BIDIRECTIONAL, "id-3" to PeerPushState.PEER_PUSH_OFF),
            lastErrors = mapOf("id-2" to "连接超时"),
            syncEvents = mapOf("id-1" to event1),
            syncEnabled = true,
        )
        assertEquals(4, rows.size)
        assertEquals("双向直推", rows[0].direction)
        assertEquals(true, rows[0].online)
        assertTrue(rows[0].detail.orEmpty().endsWith("收到"))
        assertEquals(h1, rows[0].hostedDevice)

        assertEquals("本机推送", rows[1].direction)
        assertEquals(false, rows[1].online)
        assertEquals("连接超时", rows[1].detail)
        assertNull(rows[1].hostedDevice)

        assertEquals("对方未开接收", rows[2].direction)
        assertEquals("仅对方连入", rows[3].direction)
        assertNull(rows[3].savedPeer)
        assertEquals(hOnly, rows[3].hostedDevice)

        val paused = mergeLanSyncPeerRows(listOf(p1), emptyList(), mapOf("id-1" to true), emptyMap(), emptyMap(), emptyMap(), false)
        assertEquals("同步已暂停", paused[0].detail)

        val diag = mergeLanSyncPeerRows(
            saved = listOf(p1, p2, p3),
            hosted = emptyList(),
            reachable = mapOf("id-1" to true, "id-2" to true, "id-3" to true),
            pushStates = mapOf(
                "id-1" to PeerPushState.REGISTER_FAILED,
                "id-2" to PeerPushState.PEER_PUSH_FAILED,
                "id-3" to PeerPushState.LEGACY_POLL,
            ),
            lastErrors = emptyMap(),
            syncEvents = emptyMap(),
            syncEnabled = true,
        )
        assertEquals("反向注册失败", diag[0].direction)
        assertEquals("对方推送失败", diag[1].direction)
        assertEquals("旧版轮询", diag[2].direction)
    }

    @Test fun introducePairExchangesGrantsAndIntroductionsInBothDirections() = runBlocking {
        val peerB = WindowsPeer("22222222-2222-2222-2222-222222222222", "平板", "https://192.168.1.20:18741", "b".repeat(64), "B".repeat(43))
        val peerC = WindowsPeer("33333333-3333-3333-3333-333333333333", "手机C", "https://192.168.1.30:18741", "c".repeat(64), "C".repeat(43))
        val calls = mutableListOf<Triple<String, String, JSONObject>>()
        val tokenForC = "x".repeat(43)
        val tokenForB = "y".repeat(43)
        val transport = WindowsSecureTransport(
            exchange = { target, path, body, authed, _ ->
                assertTrue(authed)
                calls += Triple(target.id, path, requireNotNull(body))
                when {
                    path == "/api/grant" && target.id == peerB.id -> 200 to JSONObject().put("v", 2).put("token", tokenForC)
                    path == "/api/grant" && target.id == peerC.id -> 200 to JSONObject().put("v", 2).put("token", tokenForB)
                    path == "/api/introduce" -> 200 to JSONObject().put("v", 2)
                    else -> 404 to null
                }
            },
            peer = { peerB },
        )
        assertTrue(introducePair(transport, peerC, peerB))
        assertEquals(4, calls.size)
        assertEquals(Triple(peerB.id, "/api/grant", calls[0].third), calls[0])
        assertEquals(peerC.id, calls[0].third.getString("client_id"))
        assertEquals(peerC.id, calls[1].first)
        assertEquals("/api/introduce", calls[1].second)
        assertEquals(peerB.id, calls[1].third.getString("id"))
        assertEquals(tokenForC, calls[1].third.getString("token"))
        assertEquals(peerC.id, calls[2].first)
        assertEquals("/api/grant", calls[2].second)
        assertEquals(peerB.id, calls[2].third.getString("client_id"))
        assertEquals(peerB.id, calls[3].first)
        assertEquals("/api/introduce", calls[3].second)
        assertEquals(peerC.id, calls[3].third.getString("id"))
        assertEquals(tokenForB, calls[3].third.getString("token"))
    }

    @Test fun introducePairSkipsLegacyOrFullPeerGracefully() = runBlocking {
        val peerB = WindowsPeer("22222222-2222-2222-2222-222222222222", "旧电脑", "https://192.168.1.20:18740", "b".repeat(64), "B".repeat(43))
        val peerC = WindowsPeer("33333333-3333-3333-3333-333333333333", "手机C", "https://192.168.1.30:18741", "c".repeat(64), "C".repeat(43))
        val transport = WindowsSecureTransport(
            exchange = { _, path, _, _, _ -> if (path == "/api/grant") 404 to null else 409 to null },
            peer = { peerB },
        )
        assertFalse(introducePair(transport, peerC, peerB))
    }
}
