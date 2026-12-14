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
    @Volatile
    private var isPausedForP2p = false
    @Volatile
    private var isNsdRegistered = false
    @Volatile
    private var isNsdDiscovering = false
    @Volatile
    private var isResolvingService = false

    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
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
        syncNsdState()
    }

    fun setP2pBusy(busy: Boolean) {
        if (isPausedForP2p == busy) return
        isPausedForP2p = busy
        if (busy) {
            nsdManager?.let { mgr ->
                unregisterNsdDiscovery(mgr)
            }
        } else if (isStarted) {
            syncNsdState()
        }
    }

    fun stop() {
        isStarted = false
        beaconSendJob?.cancel()
        beaconListenJob?.cancel()
        nsdRefreshJob?.cancel()
        synchronized(resolveQueue) {
            resolveQueue.clear()
            isResolvingService = false
        }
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
                        if (!isPausedForP2p && (!isNsdRegistered || !isNsdDiscovering)) {
                            syncNsdState()
                        }
                        if (!isPausedForP2p) {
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
                    } else if (isNsdDiscovering || isNsdRegistered) {
                        unregisterNsd()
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

    private fun syncNsdState() {
        val mgr = nsdManager ?: return
        if (!isStarted || isPausedForP2p) return
        if (findLanBroadcastTargets().isEmpty()) return
        nsdRefreshJob?.cancel()
        nsdRefreshJob = scope.launch(Dispatchers.IO) {
            delay(400)
            if (!isStarted || isPausedForP2p) return@launch
            if (!isNsdRegistered) registerNsdService(mgr)
            if (!isNsdDiscovering) discoverNsdServices(mgr)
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
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                isNsdRegistered = true
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                isNsdRegistered = false
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                isNsdRegistered = false
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                isNsdRegistered = false
            }
        }
        registrationListener = listener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun discoverNsdServices(mgr: NsdManager) {
        unregisterNsdDiscovery(mgr)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                isNsdDiscovering = true
            }
            override fun onDiscoveryStopped(serviceType: String) {
                isNsdDiscovering = false
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                isNsdDiscovering = false
                runCatching { mgr.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                isNsdDiscovering = false
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("_peykmesh") != true) return
                if (serviceInfo.serviceName == "peyk_${localPeerId.take(8)}") return
                enqueueResolveService(mgr, serviceInfo)
            }
        }
        discoveryListener = listener
        runCatching { mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun enqueueResolveService(mgr: NsdManager, serviceInfo: NsdServiceInfo) {
        val next: NsdServiceInfo? = synchronized(resolveQueue) {
            resolveQueue.addLast(serviceInfo)
            if (isResolvingService) {
                null
            } else {
                isResolvingService = true
                resolveQueue.removeFirstOrNull()
            }
        }
        if (next != null) {
            resolveNextService(mgr, next)
        }
    }

    private fun resolveNextService(mgr: NsdManager, serviceInfo: NsdServiceInfo) {
        @Suppress("DEPRECATION")
        val started = runCatching {
            mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {
                    advanceResolveQueue(mgr)
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    runCatching {
                        val hostIp = resolved.host?.hostAddress
                        if (!hostIp.isNullOrBlank() && !isWifiP2pIp(hostIp) && !isLocalInterfaceIp(hostIp)) {
                            val remotePid = resolved.attributes["pid"]?.toString(StandardCharsets.UTF_8).orEmpty()
                            if (remotePid.isNotBlank() && remotePid != localPeerId) {
                                val port = resolved.port.takeIf { it in 1024..65535 } ?: controlPort
                                onPeerDiscovered(remotePid, hostIp, port)
                            }
                        }
                    }
                    advanceResolveQueue(mgr)
                }
            })
            true
        }.getOrDefault(false)
        if (!started) {
            advanceResolveQueue(mgr)
        }
    }

    private fun advanceResolveQueue(mgr: NsdManager) {
        val next: NsdServiceInfo? = synchronized(resolveQueue) {
            if (!isStarted || isPausedForP2p) {
                resolveQueue.clear()
                isResolvingService = false
                null
            } else {
                val head = resolveQueue.removeFirstOrNull()
                if (head == null) {
                    isResolvingService = false
                }
                head
            }
        }
        if (next != null) {
            resolveNextService(mgr, next)
        }
    }

    private fun unregisterNsd() {
        val mgr = nsdManager ?: return
        unregisterNsdRegistration(mgr)
        unregisterNsdDiscovery(mgr)
    }

    private fun unregisterNsdRegistration(mgr: NsdManager) {
        isNsdRegistered = false
        registrationListener?.let { runCatching { mgr.unregisterService(it) } }
        registrationListener = null
    }

    private fun unregisterNsdDiscovery(mgr: NsdManager) {
        isNsdDiscovering = false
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
