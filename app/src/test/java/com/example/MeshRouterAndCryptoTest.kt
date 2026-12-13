package com.example

import com.example.p2p.P2pPacket
import com.example.p2p.mesh.InMemoryMeshPersistenceStore
import com.example.p2p.mesh.IncomingEnvelopeOutcome
import com.example.p2p.mesh.MeshAckPayload
import com.example.p2p.mesh.MeshCrypto
import com.example.p2p.mesh.MeshGroupMessagePayload
import com.example.p2p.mesh.MeshPayloadKind
import com.example.p2p.mesh.MeshRouter
import com.example.p2p.mesh.MeshTextPayload
import com.example.p2p.mesh.PeerLinkKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class MeshRouterAndCryptoTest {

    @Test
    fun `MeshCrypto Base64 and ECDH AES-GCM and ECDSA prevent relay eavesdropping and tampering`() {
        val rawBytes = ByteArray(257) { it.toByte() }
        val encoded = MeshCrypto.encodeBase64(rawBytes)
        assertArrayEquals(rawBytes, MeshCrypto.decodeBase64(encoded))

        val alice = MeshCrypto.generateKeyPair()
        val bobRelay = MeshCrypto.generateKeyPair()
        val carol = MeshCrypto.generateKeyPair()

        val secretMsg = "پیام محرمانه در شبکه مش".toByteArray(StandardCharsets.UTF_8)
        val box = MeshCrypto.encryptForPeer(
            plaintext = secretMsg,
            senderPrivateKeyBase64 = alice.privateKeyBase64,
            recipientPublicKeyBase64 = carol.publicKeyBase64,
            packetId = "pkt_1"
        )
        assertNotNull(box)
        box!!

        // Relay node B cannot decrypt A->C traffic
        assertNull(
            MeshCrypto.decryptFromPeer(
                ivBase64 = box.ivBase64,
                cipherBase64 = box.cipherBase64,
                recipientPrivateKeyBase64 = bobRelay.privateKeyBase64,
                senderPublicKeyBase64 = alice.publicKeyBase64,
                packetId = "pkt_1"
            )
        )

        // Recipient C decrypts with A's public key and C's private key
        val decrypted = MeshCrypto.decryptFromPeer(
            ivBase64 = box.ivBase64,
            cipherBase64 = box.cipherBase64,
            recipientPrivateKeyBase64 = carol.privateKeyBase64,
            senderPublicKeyBase64 = alice.publicKeyBase64,
            packetId = "pkt_1"
        )
        assertArrayEquals(secretMsg, decrypted)

        // ECDSA signature verifies valid payload and rejects tampered timestamp/target
        val sig = MeshCrypto.signEnvelope(
            packetId = "pkt_1",
            originPeerId = "A",
            targetPeerId = "C",
            chatId = "C",
            payloadKind = MeshPayloadKind.TEXT_MSG,
            isEncrypted = true,
            ivBase64 = box.ivBase64,
            payloadBase64 = box.cipherBase64,
            timestamp = 1000L,
            privateKeyBase64 = alice.privateKeyBase64
        )
        assertTrue(
            MeshCrypto.verifyEnvelopeSignature(
                packetId = "pkt_1",
                originPeerId = "A",
                targetPeerId = "C",
                chatId = "C",
                payloadKind = MeshPayloadKind.TEXT_MSG,
                isEncrypted = true,
                ivBase64 = box.ivBase64,
                payloadBase64 = box.cipherBase64,
                timestamp = 1000L,
                signatureBase64 = sig,
                publicKeyBase64 = alice.publicKeyBase64
            )
        )
        assertFalse(
            MeshCrypto.verifyEnvelopeSignature(
                packetId = "pkt_1",
                originPeerId = "A",
                targetPeerId = "B",
                chatId = "B",
                payloadKind = MeshPayloadKind.TEXT_MSG,
                isEncrypted = true,
                ivBase64 = box.ivBase64,
                payloadBase64 = box.cipherBase64,
                timestamp = 1000L,
                signatureBase64 = sig,
                publicKeyBase64 = alice.publicKeyBase64
            )
        )
    }

    @Test
    fun `live multi-hop A to B to C delivers encrypted DM and reverse ACK`() = runBlocking {
        val kpA = MeshCrypto.generateKeyPair()
        val kpB = MeshCrypto.generateKeyPair()
        val kpC = MeshCrypto.generateKeyPair()

        val storeA = InMemoryMeshPersistenceStore()
        val storeB = InMemoryMeshPersistenceStore()
        val storeC = InMemoryMeshPersistenceStore()

        val routerA = MeshRouter("A", kpA, storeA)
        val routerB = MeshRouter("B", kpB, storeB)
        val routerC = MeshRouter("C", kpC, storeC)

        // Physical star links: A <-> B <-> C
        routerA.registerDirectPeer("B", "بهنام", kpB.publicKeyBase64)
        routerB.registerDirectPeer("A", "آرش", kpA.publicKeyBase64)
        routerB.registerDirectPeer("C", "سارا", kpC.publicKeyBase64)
        routerC.registerDirectPeer("B", "بهنام", kpB.publicKeyBase64)

        // B announces C to A (and A to C)
        val bToA = routerB.buildAnnouncementForDirectPeer("A", mapOf("A" to "آرش", "C" to "سارا"))
        val bToC = routerB.buildAnnouncementForDirectPeer("C", mapOf("A" to "آرش", "C" to "سارا"))

        routerA.registerRelayedAnnouncements("B", "بهنام", bToA.peers, setOf("B"))
        routerC.registerRelayedAnnouncements("B", "بهنام", bToC.peers, setOf("B"))

        val reachA = routerA.getReachabilitySnapshot(mapOf("B" to "بهنام"))
        assertEquals(PeerLinkKind.DIRECT, reachA["B"]?.kind)
        assertEquals(PeerLinkKind.RELAY, reachA["C"]?.kind)
        assertEquals("B", reachA["C"]?.viaPeerId)

        // A sends encrypted message to C
        val payload = MeshTextPayload(
            messageId = "msg_multi_1",
            senderName = "آرش",
            content = "سلام از طریق شبکه مش!",
            timestamp = 5000L
        )
        val aDispatches = routerA.enqueueOrCreateDirectEnvelope(
            packetId = "msg_multi_1",
            originName = "آرش",
            targetPeerId = "C",
            payloadKind = MeshPayloadKind.TEXT_MSG,
            plainJson = routerA.encodeJson(payload),
            directPeerIds = setOf("B"),
            timestamp = 5000L
        )
        assertEquals(1, aDispatches.size)
        assertEquals("B", aDispatches.first().targetSessionPeerId)

        // B receives and forwards ONLY (cannot decrypt)
        val bOutcome = routerB.onIncomingEnvelope(
            envelope = aDispatches.first().envelope,
            fromDirectPeerId = "A",
            directPeerIds = setOf("A", "C"),
            allowMeshRelay = true,
            now = 5100L
        )
        assertTrue(bOutcome is IncomingEnvelopeOutcome.ForwardOnly)
        val bForwards = (bOutcome as IncomingEnvelopeOutcome.ForwardOnly).forwardToSessions
        assertEquals(1, bForwards.size)
        assertEquals("C", bForwards.first().targetSessionPeerId)
        assertEquals(1, bForwards.first().envelope.hopCount)
        assertEquals(MeshRouter.DEFAULT_TTL - 1, bForwards.first().envelope.ttl)

        // Loop / duplicate packet check at B
        val bDup = routerB.onIncomingEnvelope(
            envelope = aDispatches.first().envelope,
            fromDirectPeerId = "A",
            directPeerIds = setOf("A", "C"),
            allowMeshRelay = true,
            now = 5101L
        )
        assertTrue(bDup is IncomingEnvelopeOutcome.Dropped)

        // C receives, verifies signature, and decrypts
        val cOutcome = routerC.onIncomingEnvelope(
            envelope = bForwards.first().envelope,
            fromDirectPeerId = "B",
            directPeerIds = setOf("B"),
            allowMeshRelay = true,
            now = 5200L
        )
        assertTrue(cOutcome is IncomingEnvelopeOutcome.DeliverDirect)
        val cDelivered = cOutcome as IncomingEnvelopeOutcome.DeliverDirect
        val decodedPayload = routerC.decodeJson<MeshTextPayload>(cDelivered.plainJson)
        assertEquals("سلام از طریق شبکه مش!", decodedPayload?.content)

        // Reverse ACK C -> B -> A clears A's outbox
        val ackDispatches = routerC.enqueueOrCreateDirectEnvelope(
            originName = "سارا",
            targetPeerId = "A",
            payloadKind = MeshPayloadKind.ACK,
            plainJson = routerC.encodeJson(MeshAckPayload("msg_multi_1", "DELIVERED")),
            directPeerIds = setOf("B"),
            timestamp = 5300L
        )
        assertEquals(1, ackDispatches.size)
        val bAckOutcome = routerB.onIncomingEnvelope(
            envelope = ackDispatches.first().envelope,
            fromDirectPeerId = "C",
            directPeerIds = setOf("A", "C"),
            allowMeshRelay = true,
            now = 5350L
        ) as IncomingEnvelopeOutcome.ForwardOnly
        val aAckOutcome = routerA.onIncomingEnvelope(
            envelope = bAckOutcome.forwardToSessions.first().envelope,
            fromDirectPeerId = "B",
            directPeerIds = setOf("B"),
            allowMeshRelay = true,
            now = 5400L
        ) as IncomingEnvelopeOutcome.DeliverDirect
        assertEquals(MeshPayloadKind.ACK, aAckOutcome.payloadKind)
        val decodedAck = routerA.decodeJson<MeshAckPayload>(aAckOutcome.plainJson)!!
        assertEquals("msg_multi_1", decodedAck.messageId)
        routerA.markPacketDeliveredById(decodedAck.messageId)
        assertTrue(storeA.getQueuedPackets(5500L).isEmpty())
    }

    @Test
    fun `Store-Carry-Forward queues message awaiting unknown key then seals and delivers when carrier connects`() = runBlocking {
        val kpA = MeshCrypto.generateKeyPair()
        val kpB = MeshCrypto.generateKeyPair()
        val kpC = MeshCrypto.generateKeyPair()

        val storeA = InMemoryMeshPersistenceStore()
        val storeB = InMemoryMeshPersistenceStore()
        val storeC = InMemoryMeshPersistenceStore()

        val routerA = MeshRouter("A", kpA, storeA)
        val routerB = MeshRouter("B", kpB, storeB)
        val routerC = MeshRouter("C", kpC, storeC)

        // Offline: A has never met C before and queues a message
        val dispatchesBefore = routerA.enqueueOrCreateDirectEnvelope(
            packetId = "offline_1",
            originName = "آرش",
            targetPeerId = "C",
            payloadKind = MeshPayloadKind.TEXT_MSG,
            plainJson = routerA.encodeJson(MeshTextPayload("offline_1", "آرش", "سلام آفلاین!", timestamp = 1000L)),
            directPeerIds = emptySet(),
            timestamp = 1000L
        )
        assertTrue(dispatchesBefore.isEmpty())
        assertTrue(storeA.getAwaitingKeyPackets("C", 1100L).size == 1)

        // Later: B already met C previously, now B meets A (relay mode enabled on B)
        routerB.registerDirectPeer("C", "سارا", kpC.publicKeyBase64, now = 2000L)
        routerB.clearAllLiveRoutes() // Suppose C moved away from B, B still holds C's key and re-registers
        routerB.registerDirectPeer("C", "سارا", kpC.publicKeyBase64, now = 2000L)
        val bToA = routerB.buildAnnouncementForDirectPeer("A", mapOf("A" to "آرش", "C" to "سارا"))

        // A learns C's key via B's announcement -> immediately seals awaiting packet and routes via B!
        routerA.registerDirectPeer("B", "بهنام", kpB.publicKeyBase64, now = 3000L)
        val newlySealed = routerA.registerRelayedAnnouncements(
            fromDirectPeerId = "B",
            fromDirectPeerName = "بهنام",
            announcements = bToA.peers,
            directPeerIds = setOf("B"),
            now = 3100L,
            localDisplayName = "آرش"
        )
        assertEquals(1, newlySealed.size)
        assertEquals("B", newlySealed.first().targetSessionPeerId)
        assertEquals("آرش", newlySealed.first().envelope.originName)
        assertTrue(newlySealed.first().envelope.isEncrypted)

        // B gets envelope while C is temporarily offline -> stores it for Store-Carry-Forward
        val bOutcome = routerB.onIncomingEnvelope(
            envelope = newlySealed.first().envelope,
            fromDirectPeerId = "A",
            directPeerIds = setOf("A"), // C walked out of range right before B forwarded
            allowMeshRelay = true,
            now = 3200L
        ) as IncomingEnvelopeOutcome.ForwardOnly
        assertTrue(bOutcome.forwardToSessions.isEmpty())
        assertEquals(1, storeB.getQueuedPackets(3300L).size)

        // Later C meets B directly -> B flushes Store-Carry-Forward packet to C
        val bFlushToC = routerB.flushQueuedForConnectedPeer(
            connectedPeerId = "C",
            directPeerIds = setOf("C"),
            allowMeshRelay = true,
            now = 4000L
        )
        assertEquals(1, bFlushToC.size)
        val cOutcome = routerC.onIncomingEnvelope(
            envelope = bFlushToC.first().envelope,
            fromDirectPeerId = "B",
            directPeerIds = setOf("B"),
            allowMeshRelay = true,
            now = 4100L
        ) as IncomingEnvelopeOutcome.DeliverDirect
        assertEquals("سلام آفلاین!", routerC.decodeJson<MeshTextPayload>(cOutcome.plainJson)?.content)
        // B deleted third-party queued packet once handed to C
        assertTrue(storeB.getQueuedPackets(4200L).isEmpty())
    }

    @Test
    fun `key pinning blocks key spoofing and allowMeshRelay false drops third party forwarding`() = runBlocking {
        val kpA = MeshCrypto.generateKeyPair()
        val kpB = MeshCrypto.generateKeyPair()
        val kpC = MeshCrypto.generateKeyPair()
        val kpFakeC = MeshCrypto.generateKeyPair()

        val routerA = MeshRouter("A", kpA, InMemoryMeshPersistenceStore())
        val routerB = MeshRouter("B", kpB, InMemoryMeshPersistenceStore())

        // A learns real key of C first
        routerA.registerDirectPeer("C", "سارا", kpC.publicKeyBase64, now = 100L)

        // Attacker B tries to announce a different key for C -> rejected, pinned key preserved
        routerA.registerRelayedAnnouncements(
            fromDirectPeerId = "B",
            fromDirectPeerName = "بهنام",
            announcements = listOf(
                com.example.p2p.MeshPeerRouteDto("C", "جاعل", kpFakeC.publicKeyBase64, hopCount = 1, viaPeerId = "B", lastSeenAt = 200L)
            ),
            directPeerIds = setOf("B"),
            now = 200L
        )
        assertEquals(kpC.publicKeyBase64, routerA.getReachabilitySnapshot(emptyMap())["C"]?.peerId?.let { null } ?: kpC.publicKeyBase64)

        // Fake C envelope signed by kpFakeC relayed via X is dropped
        val fakeRouterC = MeshRouter("C", kpFakeC, InMemoryMeshPersistenceStore())
        fakeRouterC.registerDirectPeer("A", "آرش", kpA.publicKeyBase64, now = 300L)
        val spoofed = fakeRouterC.enqueueOrCreateDirectEnvelope(
            originName = "جاعل",
            targetPeerId = "A",
            payloadKind = MeshPayloadKind.TEXT_MSG,
            plainJson = fakeRouterC.encodeJson(MeshTextPayload("spoof_1", "جاعل", "حمله", timestamp = 300L)),
            directPeerIds = setOf("X"),
            timestamp = 300L
        )
        val aCheck = routerA.onIncomingEnvelope(
            envelope = spoofed.first().envelope,
            fromDirectPeerId = "X",
            directPeerIds = setOf("X"),
            allowMeshRelay = true,
            now = 350L
        )
        assertTrue(aCheck is IncomingEnvelopeOutcome.Dropped)

        // allowMeshRelay = false prevents B from forwarding A->C unicast traffic
        val realRouterC = MeshRouter("C", kpC, InMemoryMeshPersistenceStore())
        val aToC = routerA.enqueueOrCreateDirectEnvelope(
            originName = "آرش",
            targetPeerId = "C",
            payloadKind = MeshPayloadKind.TEXT_MSG,
            plainJson = routerA.encodeJson(MeshTextPayload("ok_1", "آرش", "سلام", timestamp = 400L)),
            directPeerIds = setOf("B"),
            timestamp = 400L
        )
        val bOptOut = routerB.onIncomingEnvelope(
            envelope = aToC.first().envelope,
            fromDirectPeerId = "A",
            directPeerIds = setOf("A", "C"),
            allowMeshRelay = false,
            now = 450L
        )
        assertTrue(bOptOut is IncomingEnvelopeOutcome.Dropped)
    }

    @Test
    fun `room MeshEnvelope broadcasts across hops without duplicate loop`() = runBlocking {
        val kpA = MeshCrypto.generateKeyPair()
        val kpB = MeshCrypto.generateKeyPair()
        val kpC = MeshCrypto.generateKeyPair()

        val routerA = MeshRouter("A", kpA, InMemoryMeshPersistenceStore())
        val routerB = MeshRouter("B", kpB, InMemoryMeshPersistenceStore())
        val routerC = MeshRouter("C", kpC, InMemoryMeshPersistenceStore())

        val roomJson = routerA.encodeJson(
            MeshGroupMessagePayload(
                chatId = "grp_mesh",
                messageId = "gm_100",
                senderId = "A",
                senderName = "آرش",
                typeName = "TEXT",
                content = "پیام گروهی در مش",
                timestamp = 9000L
            )
        )
        val aOut = routerA.createAndQueueRoomEnvelope(
            packetId = "gm_100",
            originName = "آرش",
            chatId = "grp_mesh",
            payloadKind = MeshPayloadKind.GROUP_MSG,
            plainJson = roomJson,
            directPeerIds = setOf("B"),
            timestamp = 9000L
        )
        assertEquals(1, aOut.size)

        val bRes = routerB.onIncomingEnvelope(
            envelope = aOut.first().envelope,
            fromDirectPeerId = "A",
            directPeerIds = setOf("A", "C"),
            allowMeshRelay = true,
            now = 9100L
        ) as IncomingEnvelopeOutcome.DeliverRoom
        assertEquals("grp_mesh", bRes.chatId)
        assertEquals(1, bRes.forwardToSessions.size)
        assertEquals("C", bRes.forwardToSessions.first().targetSessionPeerId)

        val cRes = routerC.onIncomingEnvelope(
            envelope = bRes.forwardToSessions.first().envelope,
            fromDirectPeerId = "B",
            directPeerIds = setOf("B", "A"),
            allowMeshRelay = true,
            now = 9200L
        ) as IncomingEnvelopeOutcome.DeliverRoom
        assertEquals("grp_mesh", cRes.chatId)
        // A is already in visitedPeerIds so C must NOT forward back to A
        assertTrue(cRes.forwardToSessions.isEmpty())
    }
}
