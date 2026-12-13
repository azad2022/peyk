package com.example.p2p.mesh

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets

@Serializable
private data class LanBeaconPacket(
    val pid: String,
    val port: Int
)

/**
 * Automatic zero-config LAN / Hotspot discovery so any phone connected to both Wi-Fi Direct (p2p0)
 * and a regular Wi-Fi router or Mobile Hotspot (wlan0 / ap0) acts as a seamless live Multi-Hop bridge.
 */
class LanMeshDiscovery(
    private val context: Context,
    private val scope: CoroutineScope,
    private val localPeerId: String,
    private val controlPort: Int,
    private val onPeerDiscovered: (peerId: String, ipAddress: String, port: Int) -> Unit
) {
    companion object {
        const val PORT_LAN_BEACON = 8992
        private const val NSD_SERVICE_TYPE = "_peykmesh._tcp."
        private const val BEACON_INTERVAL_MS = 7500L
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val nsdManager: NsdManager? by lazy {
        runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()
    }

    @Volatile
    private var isStarted = false
    private var beaconSendJob: Job? = null
    private var beaconListenJob: Job? = null
    private var nsdRefreshJob: Job? = null
    private var udpListenSocket: DatagramSocket? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun start() {
        if (isStarted) return
        isStarted = true
        startUdpBeaconSender()
        startUdpBeaconListener()
        startNsdBridge()
    }

    fun stop() {
        isStarted = false
        beaconSendJob?.cancel()
        beaconListenJob?.cancel()
        nsdRefreshJob?.cancel()
        runCatching { udpListenSocket?.close() }
        udpListenSocket = null
        unregisterNsd()
    }

    private fun startUdpBeaconSender() {
        beaconSendJob?.cancel()
        beaconSendJob = scope.launch(Dispatchers.IO) {
            while (isActive && isStarted) {
                runCatching {
                    val broadcasts = findLanBroadcastTargets()
                    if (broadcasts.isNotEmpty()) {
                        val payload = json.encodeToString(LanBeaconPacket(localPeerId, controlPort))
                            .toByteArray(StandardCharsets.UTF_8)
                        DatagramSocket().use { sock ->
                            sock.broadcast = true
                            sock.soTimeout = 2000
                            broadcasts.forEach { target ->
                                runCatching {
                                    sock.send(DatagramPacket(payload, payload.size, target, PORT_LAN_BEACON))
                                }
                            }
                        }
                    }
                }
                delay(BEACON_INTERVAL_MS)
            }
        }
    }

    private fun startUdpBeaconListener() {
        beaconListenJob?.cancel()
        beaconListenJob = scope.launch(Dispatchers.IO) {
            while (isActive && isStarted) {
                runCatching {
                    val socket = DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        bind(InetSocketAddress(PORT_LAN_BEACON))
                        soTimeout = 5000
                    }
                    udpListenSocket = socket
                    val buf = ByteArray(1024)
                    while (isActive && isStarted && !socket.isClosed) {
                        val packet = DatagramPacket(buf, buf.size)
                        val received = runCatching {
                            socket.receive(packet)
                            true
                        }.getOrDefault(false)
                        if (!received) continue
                        val senderIp = packet.address?.hostAddress ?: continue
                        if (isWifiP2pIp(senderIp) || isLocalInterfaceIp(senderIp)) continue
                        val raw = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                        val beacon = runCatching { json.decodeFromString<LanBeaconPacket>(raw) }.getOrNull()
                            ?: continue
                        if (beacon.pid.isNotBlank() &&
                            beacon.pid != localPeerId &&
                            beacon.port in 1024..65535
                        ) {
                            onPeerDiscovered(beacon.pid, senderIp, beacon.port)
                        }
                    }
                }
                delay(2000)
            }
        }
    }

    private fun startNsdBridge() {
        val mgr = nsdManager ?: return
        nsdRefreshJob?.cancel()
        nsdRefreshJob = scope.launch(Dispatchers.IO) {
            delay(600)
            registerNsdService(mgr)
            discoverNsdServices(mgr)
        }
    }

    private fun registerNsdService(mgr: NsdManager) {
        unregisterNsdRegistration(mgr)
        val info = NsdServiceInfo().apply {
            serviceName = "peyk_${localPeerId.take(8)}"
            serviceType = NSD_SERVICE_TYPE
            port = controlPort
            runCatching { setAttribute("pid", localPeerId) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun discoverNsdServices(mgr: NsdManager) {
        unregisterNsdDiscovery(mgr)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { mgr.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("_peykmesh") != true) return
                if (serviceInfo.serviceName == "peyk_${localPeerId.take(8)}") return
                @Suppress("DEPRECATION")
                runCatching {
                    mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val hostIp = resolved.host?.hostAddress ?: return
                            if (isWifiP2pIp(hostIp) || isLocalInterfaceIp(hostIp)) return
                            val remotePid = runCatching {
                                resolved.attributes["pid"]?.toString(StandardCharsets.UTF_8)
                            }.getOrNull().orEmpty()
                            if (remotePid.isBlank() || remotePid == localPeerId) return
                            val port = resolved.port.takeIf { it in 1024..65535 } ?: controlPort
                            onPeerDiscovered(remotePid, hostIp, port)
                        }
                    })
                }
            }
        }
        discoveryListener = listener
        runCatching { mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun unregisterNsd() {
        val mgr = nsdManager ?: return
        unregisterNsdRegistration(mgr)
        unregisterNsdDiscovery(mgr)
    }

    private fun unregisterNsdRegistration(mgr: NsdManager) {
        registrationListener?.let { runCatching { mgr.unregisterService(it) } }
        registrationListener = null
    }

    private fun unregisterNsdDiscovery(mgr: NsdManager) {
        discoveryListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        discoveryListener = null
    }

    private fun findLanBroadcastTargets(): List<InetAddress> {
        val targets = linkedSetOf<InetAddress>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("p2p") || name.startsWith("tun") ||
                    name.startsWith("ppp") || name.startsWith("wg")
                ) {
                    continue
                }
                for (ia in iface.interfaceAddresses) {
                    val addr = ia.address
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val host = addr.hostAddress ?: continue
                    if (isWifiP2pIp(host)) continue
                    ia.broadcast?.let { targets.add(it) }
                }
            }
        }
        return targets.toList()
    }

    private fun isLocalInterfaceIp(ip: String): Boolean {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching false
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    if (addrs.nextElement().hostAddress == ip) return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun isWifiP2pIp(ip: String): Boolean = ip.startsWith("192.168.49.")
}
