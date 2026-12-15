package com.example

import android.Manifest
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.ScanReadinessState
import com.example.p2p.WifiDirectCompatibility
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

class ConnectivityAndTransportTest {

    @Test
    fun `Android 13 plus permissions require NEARBY_WIFI_DEVICES without requiring Fine Location`() {
        assertTrue(
            WifiDirectCompatibility.hasRequiredPermissions(
                sdkInt = 33,
                hasFineLocation = false,
                hasNearbyWifi = true
            )
        )
        assertTrue(
            WifiDirectCompatibility.hasRequiredPermissions(
                sdkInt = 35,
                hasFineLocation = false,
                hasNearbyWifi = true
            )
        )
        assertFalse(
            WifiDirectCompatibility.hasRequiredPermissions(
                sdkInt = 33,
                hasFineLocation = true,
                hasNearbyWifi = false
            )
        )
        assertTrue(
            WifiDirectCompatibility.effectiveLocationSatisfied(
                sdkInt = 34,
                hasFineLocation = false,
                hasNearbyWifi = true
            )
        )
        assertArrayEquals(
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES),
            WifiDirectCompatibility.requiredPermissionList(33)
        )
    }

    @Test
    fun `Android 12 and below require Fine Location permission instead of NEARBY_WIFI_DEVICES`() {
        // Galaxy A12 on Android 11/12 (SDK 30/31)
        assertTrue(
            WifiDirectCompatibility.hasRequiredPermissions(
                sdkInt = 31,
                hasFineLocation = true,
                hasNearbyWifi = false
            )
        )
        assertFalse(
            WifiDirectCompatibility.hasRequiredPermissions(
                sdkInt = 31,
                hasFineLocation = false,
                hasNearbyWifi = true
            )
        )
        assertArrayEquals(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            WifiDirectCompatibility.requiredPermissionList(31)
        )
    }

    @Test
    fun `buildHostGroupSpec generates valid 2_4GHz DIRECT SSID and ASCII passphrase`() {
        val spec = WifiDirectCompatibility.buildHostGroupSpec(
            deviceNameHint = "گوشی آذرخش A06!",
            random = Random(42)
        )
        assertTrue("SSID must start with DIRECT-xy- per Android API 29+ requirement", spec.networkName.matches(Regex("^DIRECT-[A-Za-z0-9]{2}-.+")))
        assertTrue("SSID must not exceed 32 chars", spec.networkName.length <= 32)
        assertTrue("Passphrase length must be in 8..63", spec.passphrase.length in 8..63)
        assertTrue("Passphrase must be printable ASCII", spec.passphrase.all { it.code in 33..126 })
        assertEquals(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ, spec.band)
        assertFalse(spec.persistent)

        val asciiSpec = WifiDirectCompatibility.buildHostGroupSpec("Galaxy-A06-LongDeviceName", Random(7))
        assertTrue(asciiSpec.networkName.startsWith("DIRECT-"))
        assertTrue(asciiSpec.networkName.contains("PeykGalaxy"))
        assertTrue(asciiSpec.networkName.length <= 32)
    }

    @Test
    fun `preferredGroupOwnerIntent forces client role 0 when peer is already Group Owner`() {
        assertEquals(0, WifiDirectCompatibility.preferredGroupOwnerIntent(peerIsGroupOwner = true))
        assertEquals(-1, WifiDirectCompatibility.preferredGroupOwnerIntent(peerIsGroupOwner = false))
    }

    @Test
    fun `frequency band descriptions and failure retry rules handle vendor cases`() {
        assertEquals("2.4 GHz", WifiDirectCompatibility.describeFrequencyBand(2412))
        assertEquals("2.4 GHz", WifiDirectCompatibility.describeFrequencyBand(2462))
        assertEquals("5 GHz", WifiDirectCompatibility.describeFrequencyBand(5180))
        assertEquals("6 GHz", WifiDirectCompatibility.describeFrequencyBand(5955))
        assertEquals("", WifiDirectCompatibility.describeFrequencyBand(0))

        assertTrue(WifiDirectCompatibility.shouldRetryOnFailure(WifiP2pManager.BUSY, 0))
        assertTrue(WifiDirectCompatibility.shouldRetryOnFailure(WifiP2pManager.BUSY, 1))
        assertFalse(WifiDirectCompatibility.shouldRetryOnFailure(WifiP2pManager.BUSY, 2))
        assertFalse(WifiDirectCompatibility.shouldRetryOnFailure(WifiP2pManager.ERROR, 0))

        assertTrue(WifiDirectCompatibility.formatConnectFailureMessage(WifiP2pManager.BUSY).contains("مشغول"))
        assertTrue(WifiDirectCompatibility.formatConnectFailureMessage(WifiP2pManager.ERROR).contains("ناموفق"))

        assertFalse(
            WifiDirectCompatibility.shouldCancelBeforeConnect(
                hadPendingConnectBeforeTap = false,
                peerStatus = WifiP2pDevice.AVAILABLE
            )
        )
        assertTrue(
            WifiDirectCompatibility.shouldCancelBeforeConnect(
                hadPendingConnectBeforeTap = true,
                peerStatus = WifiP2pDevice.AVAILABLE
            )
        )
        assertTrue(
            WifiDirectCompatibility.shouldCancelBeforeConnect(
                hadPendingConnectBeforeTap = false,
                peerStatus = WifiP2pDevice.FAILED
            )
        )
        assertEquals("AVAILABLE", WifiDirectCompatibility.describePeerStatus(WifiP2pDevice.AVAILABLE))
        assertEquals("INVITED", WifiDirectCompatibility.describePeerStatus(WifiP2pDevice.INVITED))
        assertEquals("CONNECTED", WifiDirectCompatibility.describePeerStatus(WifiP2pDevice.CONNECTED))
        assertEquals("FAILED", WifiDirectCompatibility.describePeerStatus(WifiP2pDevice.FAILED))
    }

    @Test
    fun `ScanReadinessState blocks scan whenever any prerequisite fails`() {
        val ready = ScanReadinessState(
            hasLocationPermission = true,
            hasNearbyWifiPermission = true,
            isGpsLocationEnabled = true,
            isWifiEnabled = true,
            isVpnActive = false
        )
        assertTrue(ready.isReadyToScan)
        assertFalse(ready.copy(hasNearbyWifiPermission = false).isReadyToScan)
        assertFalse(ready.copy(isGpsLocationEnabled = false).isReadyToScan)
        assertFalse(ready.copy(isWifiEnabled = false).isReadyToScan)
        assertFalse(ready.copy(isVpnActive = true).isReadyToScan)
    }

    @Test
    fun `TCP loopback two-way handshake, auth exchange, and ordered packets work cleanly`() {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val hostReceived = mutableListOf<P2pPacket>()
            val serverDone = CountDownLatch(1)

            val hostThread = thread(start = true) {
                server.accept().use { client ->
                    client.soTimeout = 5000
                    val input = DataInputStream(BufferedInputStream(client.getInputStream()))
                    val out = DataOutputStream(BufferedOutputStream(client.getOutputStream()))

                    // Server sends its Handshake + AuthChallenge immediately
                    writeFrame(out, P2pJson.encodePacket(P2pPacket.Handshake("host_id", "A12 Host", requiresAuth = true)))
                    writeFrame(out, P2pJson.encodePacket(P2pPacket.AuthChallenge("host_id", "A12 Host")))

                    // Read Handshake, AuthSubmit, and 5 ordered messages from client
                    repeat(7) {
                        val raw = readFrame(input)!!
                        val pkt = P2pJson.decodePacket(raw)!!
                        hostReceived.add(pkt)
                        when (pkt) {
                            is P2pPacket.AuthSubmit -> {
                                writeFrame(out, P2pJson.encodePacket(P2pPacket.AuthResult(accepted = pkt.password == "1234")))
                            }
                            is P2pPacket.TextMessage -> {
                                writeFrame(out, P2pJson.encodePacket(P2pPacket.MessageAck(pkt.messageId, "DELIVERED")))
                            }
                            else -> Unit
                        }
                    }
                    serverDone.countDown()
                }
            }

            Socket(InetAddress.getByName("127.0.0.1"), port).use { sock ->
                sock.soTimeout = 5000
                val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
                val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))

                writeFrame(out, P2pJson.encodePacket(P2pPacket.Handshake("client_id", "A06 Client")))
                val serverHello = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.Handshake
                assertEquals("host_id", serverHello.peerId)
                assertTrue(serverHello.requiresAuth)

                val challenge = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.AuthChallenge
                assertEquals("host_id", challenge.peerId)

                writeFrame(out, P2pJson.encodePacket(P2pPacket.AuthSubmit("1234")))
                val authResult = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.AuthResult
                assertTrue(authResult.accepted)

                for (i in 1..5) {
                    writeFrame(
                        out,
                        P2pJson.encodePacket(
                            P2pPacket.TextMessage(
                                messageId = "m_$i",
                                senderName = "A06 Client",
                                content = "پیام آزمایشی $i",
                                timestamp = 1700000000L + i
                            )
                        )
                    )
                }

                repeat(5) { idx ->
                    val ack = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.MessageAck
                    assertEquals("m_${idx + 1}", ack.messageId)
                    assertEquals("DELIVERED", ack.statusName)
                }
            }

            assertTrue(serverDone.await(5, TimeUnit.SECONDS))
            hostThread.join(3000)

            val receivedMsgs = hostReceived.filterIsInstance<P2pPacket.TextMessage>()
            assertEquals(listOf("m_1", "m_2", "m_3", "m_4", "m_5"), receivedMsgs.map { it.messageId })
        }
    }

    @Test
    fun `TCP loopback recovers cleanly after close and reconnect`() {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val secondSessionComplete = CountDownLatch(1)

            val serverThread = thread(start = true) {
                // First connection drops immediately after handshake
                server.accept().use { first ->
                    val input = DataInputStream(BufferedInputStream(first.getInputStream()))
                    val pkt = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.Handshake
                    assertEquals("c1", pkt.peerId)
                }
                // Second connection completes cleanly
                server.accept().use { second ->
                    val input = DataInputStream(BufferedInputStream(second.getInputStream()))
                    val out = DataOutputStream(BufferedOutputStream(second.getOutputStream()))
                    val pkt = P2pJson.decodePacket(readFrame(input)!!) as P2pPacket.Handshake
                    assertEquals("c1_reconnected", pkt.peerId)
                    writeFrame(out, P2pJson.encodePacket(P2pPacket.Heartbeat))
                    secondSessionComplete.countDown()
                }
            }

            Socket("127.0.0.1", port).use { s1 ->
                val out = DataOutputStream(BufferedOutputStream(s1.getOutputStream()))
                writeFrame(out, P2pJson.encodePacket(P2pPacket.Handshake("c1", "ASUS")))
            }

            Socket("127.0.0.1", port).use { s2 ->
                val out = DataOutputStream(BufferedOutputStream(s2.getOutputStream()))
                val input = DataInputStream(BufferedInputStream(s2.getInputStream()))
                writeFrame(out, P2pJson.encodePacket(P2pPacket.Handshake("c1_reconnected", "ASUS")))
                val hb = P2pJson.decodePacket(readFrame(input)!!)
                assertEquals(P2pPacket.Heartbeat, hb)
            }

            assertTrue(secondSessionComplete.await(5, TimeUnit.SECONDS))
            serverThread.join(3000)
        }
    }

    private fun writeFrame(out: DataOutputStream, json: String) {
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }

    private fun readFrame(input: DataInputStream): String? {
        val len = input.readInt()
        if (len <= 0 || len > 1024 * 1024) return null
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
