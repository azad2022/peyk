package com.example.p2p

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.NetworkInterface
import kotlin.random.Random

data class HostGroupConfigSpec(
    val networkName: String,
    val passphrase: String,
    val band: Int,
    val persistent: Boolean = false
)

object WifiDirectCompatibility {
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"

    fun hasRequiredPermissions(
        sdkInt: Int,
        hasFineLocation: Boolean,
        hasNearbyWifi: Boolean
    ): Boolean {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            hasNearbyWifi
        } else {
            hasFineLocation
        }
    }

    fun effectiveLocationSatisfied(
        sdkInt: Int,
        hasFineLocation: Boolean,
        hasNearbyWifi: Boolean
    ): Boolean {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            hasFineLocation || hasNearbyWifi
        } else {
            hasFineLocation
        }
    }

    fun requiredPermissionList(sdkInt: Int): Array<String> {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    fun buildHostGroupSpec(deviceNameHint: String, random: Random = Random): HostGroupConfigSpec {
        val cleanHint = deviceNameHint.replace(Regex("[^A-Za-z0-9]"), "").take(8)
        val tag = buildString {
            repeat(2) { append(ALPHANUM[random.nextInt(ALPHANUM.length)]) }
        }
        val ssid = if (cleanHint.isNotEmpty()) {
            "DIRECT-$tag-Peyk$cleanHint"
        } else {
            "DIRECT-$tag-Peyk"
        }.take(32)
        val pass = buildString {
            repeat(12) { append(ALPHANUM[random.nextInt(ALPHANUM.length)]) }
        }
        val band24 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiP2pConfig.GROUP_OWNER_BAND_2GHZ
        } else {
            1
        }
        return HostGroupConfigSpec(
            networkName = ssid,
            passphrase = pass,
            band = band24,
            persistent = false
        )
    }

    /**
     * Uses 0 (MIN intent) when joining an already-formed Group Owner so vendor drivers
     * execute P2P Join instead of conflicting GO Negotiation. Uses -1 (AUTO) otherwise.
     */
    fun preferredGroupOwnerIntent(peerIsGroupOwner: Boolean): Int {
        return if (peerIsGroupOwner) 0 else -1
    }

    fun describeFrequencyBand(frequencyMhz: Int): String {
        return when {
            frequencyMhz in 2400..2500 -> "2.4 GHz"
            frequencyMhz in 4900..5900 -> "5 GHz"
            frequencyMhz in 5925..7125 -> "6 GHz"
            else -> ""
        }
    }

    fun shouldRetryOnFailure(reason: Int, attemptIndex: Int, maxRetries: Int = 2): Boolean {
        return reason == WifiP2pManager.BUSY && attemptIndex < maxRetries
    }

    fun formatConnectFailureMessage(reason: Int): String {
        return when (reason) {
            WifiP2pManager.BUSY -> "وای‌فای دایرکت مشغول است؛ چند ثانیه صبر کنید یا «قطع اتصال» را بزنید"
            WifiP2pManager.P2P_UNSUPPORTED -> "این دستگاه از اتصال Wi-Fi Direct پشتیبانی نمی‌کند"
            else -> "برقراری اتصال ناموفق بود (کد $reason) — از آماده بودن گوشی مقابل مطمئن شوید"
        }
    }
}

data class ScanReadinessState(
    val hasLocationPermission: Boolean = false,
    val hasNearbyWifiPermission: Boolean = false,
    val isGpsLocationEnabled: Boolean = false,
    val isWifiEnabled: Boolean = false,
    val isVpnActive: Boolean = false
) {
    val hasAllPermissions: Boolean
        get() = hasLocationPermission && hasNearbyWifiPermission

    val isReadyToScan: Boolean
        get() = hasAllPermissions && isGpsLocationEnabled && isWifiEnabled && !isVpnActive
}

data class WifiDirectState(
    val isSupported: Boolean = true,
    val isWifiP2pEnabled: Boolean = false,
    val isDiscovering: Boolean = false,
    val localDeviceName: String = Build.MODEL,
    val localDeviceAddress: String = "",
    val peers: List<WifiP2pDevice> = emptyList(),
    val isConnected: Boolean = false,
    val isGroupOwner: Boolean = false,
    val groupOwnerIp: String? = null,
    val connectingPeerAddress: String? = null,
    val connectingPeerName: String? = null,
    val hostFrequencyMhz: Int = 0,
    val hostNetworkName: String = "",
    val statusMessage: String = "آماده اتصال وای‌فای دایرکت"
)

class WifiDirectManager(private val context: Context) {

    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private var channel: WifiP2pManager.Channel? = null
    private var channelReinitCount = 0
    private var receiverRegistered = false
    private var networkCallbackRegistered = false
    private var localServiceRegistered = false
    private var p2pListeningActive = false
    private var connectOperationSeq = 0L
    private var connectWatchdogRunnable: Runnable? = null

    private val _state = MutableStateFlow(
        WifiDirectState(isSupported = detectP2pHardwareSupported())
    )
    val state: StateFlow<WifiDirectState> = _state.asStateFlow()

    private val _scanReadiness = MutableStateFlow(ScanReadinessState())
    val scanReadiness: StateFlow<ScanReadinessState> = _scanReadiness.asStateFlow()

    var onConnectionEstablished: ((info: WifiP2pInfo) -> Unit)? = null
    var onConnectionLost: (() -> Unit)? = null
    var onOperationFeedback: ((String) -> Unit)? = null
    var onDiscoveryActivityChanged: ((Boolean) -> Unit)? = null

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION)
        addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
    }

    private val channelListener = object : WifiP2pManager.ChannelListener {
        override fun onChannelDisconnected() {
            val mgr = manager ?: return
            if (channelReinitCount < 5) {
                channelReinitCount += 1
                channel = runCatching {
                    mgr.initialize(context, Looper.getMainLooper(), this)
                }.getOrNull()
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshScanReadiness()
        }

        override fun onLost(network: Network) {
            refreshScanReadiness()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshScanReadiness()
        }
    }

    private val peerListListener = WifiP2pManager.PeerListListener { peerList ->
        applyUpdatedPeerList(peerList.deviceList.toList())
    }

    private fun applyUpdatedPeerList(devices: List<WifiP2pDevice>) {
        _state.update { current ->
            val targetAddr = current.connectingPeerAddress
            val targetPeer = if (targetAddr != null) devices.firstOrNull { it.deviceAddress == targetAddr } else null
            val clearConnecting = targetAddr != null && (
                current.isConnected ||
                    targetPeer == null && current.peers.none { it.deviceAddress == targetAddr } ||
                    targetPeer?.status == WifiP2pDevice.CONNECTED ||
                    targetPeer?.status == WifiP2pDevice.FAILED ||
                    targetPeer?.status == WifiP2pDevice.UNAVAILABLE
                )
            if (clearConnecting) {
                cancelConnectWatchdog()
            }
            val nextStatus = when {
                current.isConnected -> current.statusMessage
                targetPeer?.status == WifiP2pDevice.FAILED -> "اتصال به ${targetPeer.deviceName.ifBlank { "دستگاه" }} ناموفق بود؛ دوباره تلاش کنید"
                targetPeer?.status == WifiP2pDevice.INVITED -> "درخواست اتصال ارسال شد؛ در گوشی مقابل تایید را بزنید"
                current.connectingPeerAddress != null && !clearConnecting -> current.statusMessage
                devices.isEmpty() -> if (current.isDiscovering) "در حال اسکن دستگاه‌های اطراف..." else "دستگاهی در اطراف یافت نشد"
                else -> "${devices.size} دستگاه پیدا شد"
            }
            current.copy(
                peers = devices,
                connectingPeerAddress = if (clearConnecting) null else current.connectingPeerAddress,
                connectingPeerName = if (clearConnecting) null else current.connectingPeerName,
                statusMessage = nextStatus
            )
        }
    }

    @SuppressLint("MissingPermission")
    private val connectionInfoListener: WifiP2pManager.ConnectionInfoListener =
        WifiP2pManager.ConnectionInfoListener { info -> handleConnectionInfo(info) }

    @SuppressLint("MissingPermission")
    private fun handleConnectionInfo(info: WifiP2pInfo) {
        if (info.groupFormed) {
            val goIp = info.groupOwnerAddress?.hostAddress
            if (!info.isGroupOwner && goIp.isNullOrBlank()) {
                mainHandler.postDelayed({
                    val ch = channel
                    if (ch != null && hasWifiPermissions()) {
                        manager?.requestConnectionInfo(ch, connectionInfoListener)
                    }
                }, 350L)
                return
            }

            cancelConnectWatchdog()
            onDiscoveryActivityChanged?.invoke(false)
            _state.update {
                it.copy(
                    isConnected = true,
                    isGroupOwner = info.isGroupOwner,
                    groupOwnerIp = goIp,
                    isDiscovering = false,
                    connectingPeerAddress = null,
                    connectingPeerName = null,
                    statusMessage = if (info.isGroupOwner) {
                        val bandTag = WifiDirectCompatibility.describeFrequencyBand(it.hostFrequencyMhz)
                        val bandSuffix = if (bandTag.isNotEmpty()) " • $bandTag" else ""
                        "میزبان گروه فعال (${goIp ?: "192.168.49.1"}$bandSuffix)"
                    } else {
                        "متصل به میزبان (${goIp ?: ""})"
                    }
                )
            }
            if (info.isGroupOwner) {
                refreshHostGroupMetadataAndListen()
            }
            onConnectionEstablished?.invoke(info)
        } else {
            val wasConnected = _state.value.isConnected
            _state.update {
                it.copy(
                    isConnected = false,
                    isGroupOwner = false,
                    groupOwnerIp = null,
                    hostFrequencyMhz = 0,
                    hostNetworkName = "",
                    statusMessage = if (wasConnected) "اتصال وای‌فای دایرکت قطع شد" else it.statusMessage
                )
            }
            if (wasConnected) {
                stopHostListeningAndServices()
                onConnectionLost?.invoke()
            }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val stateInt = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED
                    )
                    val enabled = stateInt == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    if (!enabled) {
                        cancelConnectWatchdog()
                        onDiscoveryActivityChanged?.invoke(false)
                    }
                    val wasConnected = _state.value.isConnected
                    _state.update {
                        it.copy(
                            isWifiP2pEnabled = enabled,
                            isDiscovering = if (enabled) it.isDiscovering else false,
                            peers = if (enabled) it.peers else emptyList(),
                            isConnected = if (enabled) it.isConnected else false,
                            isGroupOwner = if (enabled) it.isGroupOwner else false,
                            groupOwnerIp = if (enabled) it.groupOwnerIp else null,
                            connectingPeerAddress = if (enabled) it.connectingPeerAddress else null,
                            connectingPeerName = if (enabled) it.connectingPeerName else null,
                            hostFrequencyMhz = if (enabled) it.hostFrequencyMhz else 0,
                            hostNetworkName = if (enabled) it.hostNetworkName else "",
                            statusMessage = if (enabled) "وای‌فای دایرکت فعال است" else "لطفاً Wi-Fi را روشن کنید"
                        )
                    }
                    if (!enabled && wasConnected) {
                        onConnectionLost?.invoke()
                    }
                    refreshScanReadiness()
                }

                WifiManager.WIFI_STATE_CHANGED_ACTION,
                LocationManager.PROVIDERS_CHANGED_ACTION,
                LocationManager.MODE_CHANGED_ACTION -> {
                    refreshScanReadiness()
                }

                WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION -> {
                    val discoveryState = intent.getIntExtra(
                        WifiP2pManager.EXTRA_DISCOVERY_STATE,
                        WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED
                    )
                    val discovering = discoveryState == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED
                    onDiscoveryActivityChanged?.invoke(discovering)
                    _state.update { current ->
                        val nextStatus = if (!discovering && current.statusMessage == "در حال اسکن دستگاه‌های اطراف...") {
                            if (current.peers.isEmpty()) "دستگاهی در اطراف یافت نشد" else "${current.peers.size} دستگاه پیدا شد"
                        } else {
                            current.statusMessage
                        }
                        current.copy(
                            isDiscovering = discovering,
                            statusMessage = nextStatus
                        )
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val extraList = getParcelableExtraCompat(
                        intent,
                        WifiP2pManager.EXTRA_P2P_DEVICE_LIST,
                        WifiP2pDeviceList::class.java
                    )
                    if (extraList != null) {
                        applyUpdatedPeerList(extraList.deviceList.toList())
                    }
                    if (hasWifiPermissions()) {
                        channel?.let { ch -> manager?.requestPeers(ch, peerListListener) }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val networkInfo = getParcelableExtraCompat(
                        intent,
                        WifiP2pManager.EXTRA_NETWORK_INFO,
                        NetworkInfo::class.java
                    )
                    val p2pInfo = getParcelableExtraCompat(
                        intent,
                        WifiP2pManager.EXTRA_WIFI_P2P_INFO,
                        WifiP2pInfo::class.java
                    )
                    val ch = channel
                    if (ch != null) {
                        // Always query authoritative ConnectionInfo instead of trusting deprecated EXTRA_NETWORK_INFO alone.
                        manager?.requestConnectionInfo(ch, connectionInfoListener)
                    } else if (p2pInfo != null) {
                        connectionInfoListener.onConnectionInfoAvailable(p2pInfo)
                    } else if (networkInfo?.isConnected != true && _state.value.isConnected) {
                        forceResetLocalDisconnectState("اتصال وای‌فای دایرکت قطع شد")
                    }
                    if (hasWifiPermissions() && ch != null) {
                        manager?.requestPeers(ch, peerListListener)
                    }
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val device = getParcelableExtraCompat(
                        intent,
                        WifiP2pManager.EXTRA_WIFI_P2P_DEVICE,
                        WifiP2pDevice::class.java
                    )
                    if (device != null) {
                        _state.update {
                            it.copy(
                                localDeviceName = device.deviceName.ifBlank { Build.MODEL },
                                localDeviceAddress = device.deviceAddress ?: ""
                            )
                        }
                    }
                }
            }
        }
    }

    private fun detectP2pHardwareSupported(): Boolean {
        if (manager == null) return false
        return runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        }.getOrDefault(true)
    }

    private fun <T : Parcelable> getParcelableExtraCompat(intent: Intent, key: String, clazz: Class<T>): T? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(key, clazz)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(key) as? T
            }
        }.getOrNull()
    }

    fun initialize() {
        if (manager == null) {
            _state.update { it.copy(isSupported = false, statusMessage = "این دستگاه از Wi-Fi Direct پشتیبانی نمی‌کند") }
            return
        }
        if (channel == null) {
            channelReinitCount = 0
            channel = manager.initialize(context, Looper.getMainLooper(), channelListener)
        }
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                receiver,
                intentFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        if (!networkCallbackRegistered) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                runCatching {
                    val req = NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build()
                    cm.registerNetworkCallback(req, networkCallback)
                    networkCallbackRegistered = true
                }
            }
        }
        refreshScanReadiness()
        refreshDeviceInfo()
    }

    @SuppressLint("MissingPermission")
    fun refreshDeviceInfo() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                mgr.requestP2pState(ch) { p2pState ->
                    val enabled = p2pState == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.update {
                        it.copy(
                            isWifiP2pEnabled = enabled,
                            statusMessage = if (!enabled) "لطفاً Wi-Fi را روشن کنید"
                            else if (it.statusMessage == "لطفاً Wi-Fi را روشن کنید") "وای‌فای دایرکت فعال است"
                            else it.statusMessage
                        )
                    }
                }
            }
        }
        if (!hasWifiPermissions()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                mgr.requestDeviceInfo(ch) { device ->
                    if (device != null) {
                        _state.update {
                            it.copy(
                                localDeviceName = device.deviceName.ifBlank { Build.MODEL },
                                localDeviceAddress = device.deviceAddress ?: ""
                            )
                        }
                    }
                }
            }
        }
        mgr.requestConnectionInfo(ch, connectionInfoListener)
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers(): Boolean {
        return discoverPeersInternal(allowRetryOnBusy = true)
    }

    @SuppressLint("MissingPermission")
    private fun discoverPeersInternal(allowRetryOnBusy: Boolean): Boolean {
        val mgr = manager ?: return false
        val ch = ensureChannel() ?: return false
        val readiness = refreshScanReadiness()
        if (!readiness.isReadyToScan) {
            val blockReason = buildReadinessBlockMessage(readiness)
            _state.update { it.copy(isDiscovering = false, statusMessage = blockReason) }
            onOperationFeedback?.invoke(blockReason)
            return false
        }
        refreshDeviceInfo()
        onDiscoveryActivityChanged?.invoke(true)
        _state.update { it.copy(isDiscovering = true, statusMessage = "در حال اسکن دستگاه‌های اطراف...") }
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mgr.requestPeers(ch, peerListListener)
            }

            override fun onFailure(reason: Int) {
                if (reason == WifiP2pManager.BUSY && allowRetryOnBusy) {
                    stopDiscoveryThen(mgr, ch) {
                        mainHandler.postDelayed({
                            discoverPeersInternal(allowRetryOnBusy = false)
                        }, 300L)
                    }
                    return
                }
                onDiscoveryActivityChanged?.invoke(false)
                val reasonMsg = when (reason) {
                    WifiP2pManager.P2P_UNSUPPORTED -> "سخت‌افزار وای‌فای دایرکت در دسترس نیست"
                    WifiP2pManager.BUSY -> "سیستم مشغول است، لطفاً چند لحظه بعد دوباره تلاش کنید"
                    else -> "خطا در اسکن (کد $reason) — از روشن بودن Wi-Fi و GPS مطمئن شوید"
                }
                _state.update { it.copy(isDiscovering = false, statusMessage = reasonMsg) }
                onOperationFeedback?.invoke(reasonMsg)
            }
        })
        return true
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(device: WifiP2pDevice) {
        val mgr = manager ?: run {
            val msg = "این دستگاه از Wi-Fi Direct پشتیبانی نمی‌کند"
            _state.update { it.copy(statusMessage = msg) }
            onOperationFeedback?.invoke(msg)
            return
        }
        val ch = ensureChannel() ?: return
        val readiness = refreshScanReadiness()
        if (!hasWifiPermissions()) {
            val msg = "برای برقراری اتصال، ابتدا مجوز دستگاه‌های نزدیک را تایید کنید"
            _state.update { it.copy(statusMessage = msg) }
            onOperationFeedback?.invoke(msg)
            return
        }
        if (!readiness.isWifiEnabled) {
            val msg = "ابتدا Wi-Fi گوشی را روشن کنید"
            _state.update { it.copy(statusMessage = msg) }
            onOperationFeedback?.invoke(msg)
            return
        }
        if (device.status == WifiP2pDevice.INVITED) {
            cancelConnect()
            return
        }

        val label = device.deviceName.ifBlank { "دستگاه مقابل" }
        val seq = ++connectOperationSeq
        cancelConnectWatchdog()
        onDiscoveryActivityChanged?.invoke(true)
        _state.update {
            it.copy(
                connectingPeerAddress = device.deviceAddress,
                connectingPeerName = label,
                statusMessage = "در حال آماده‌سازی اتصال به $label..."
            )
        }
        onOperationFeedback?.invoke("در حال ارسال درخواست اتصال به $label...")

        stopDiscoveryThen(mgr, ch) {
            if (seq != connectOperationSeq) return@stopDiscoveryThen
            prepareClientBeforeConnect(mgr, ch, device) {
                if (seq != connectOperationSeq) return@prepareClientBeforeConnect
                connectToPeerInternal(mgr, ch, device, seq, attemptIndex = 0)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun prepareClientBeforeConnect(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        device: WifiP2pDevice,
        onReady: () -> Unit
    ) {
        val current = _state.value
        val needsRemoveOwnHostGroup = current.isConnected && current.isGroupOwner
        if (needsRemoveOwnHostGroup) {
            stopHostListeningAndServices()
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update {
                        it.copy(
                            isConnected = false,
                            isGroupOwner = false,
                            groupOwnerIp = null,
                            hostFrequencyMhz = 0,
                            hostNetworkName = ""
                        )
                    }
                    mainHandler.postDelayed(onReady, 220L)
                }

                override fun onFailure(reason: Int) {
                    mainHandler.postDelayed(onReady, 220L)
                }
            })
            return
        }

        if (device.status == WifiP2pDevice.FAILED || current.connectingPeerAddress != null) {
            mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    mainHandler.postDelayed(onReady, 120L)
                }

                override fun onFailure(reason: Int) {
                    mainHandler.post(onReady)
                }
            })
            return
        }

        onReady()
    }

    @SuppressLint("MissingPermission")
    private fun connectToPeerInternal(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        device: WifiP2pDevice,
        seq: Long,
        attemptIndex: Int
    ) {
        if (seq != connectOperationSeq) return
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = WifiDirectCompatibility.preferredGroupOwnerIntent(device.isGroupOwner)
        }
        val label = device.deviceName.ifBlank { "دستگاه مقابل" }
        _state.update { it.copy(statusMessage = "در حال ارسال درخواست اتصال به $label...") }

        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (seq != connectOperationSeq) return
                onDiscoveryActivityChanged?.invoke(false)
                _state.update {
                    it.copy(
                        isDiscovering = false,
                        statusMessage = "درخواست اتصال به $label ارسال شد؛ منتظر تایید روی گوشی مقابل..."
                    )
                }
                startConnectWatchdog(seq, label)
                if (hasWifiPermissions()) {
                    mgr.requestPeers(ch, peerListListener)
                }
            }

            override fun onFailure(reason: Int) {
                if (seq != connectOperationSeq) return
                if (WifiDirectCompatibility.shouldRetryOnFailure(reason, attemptIndex)) {
                    stopDiscoveryThen(mgr, ch) {
                        mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() {
                                mainHandler.postDelayed({
                                    connectToPeerInternal(mgr, ch, device, seq, attemptIndex + 1)
                                }, 450L * (attemptIndex + 1))
                            }

                            override fun onFailure(r: Int) {
                                mainHandler.postDelayed({
                                    connectToPeerInternal(mgr, ch, device, seq, attemptIndex + 1)
                                }, 450L * (attemptIndex + 1))
                            }
                        })
                    }
                    return
                }
                cancelConnectWatchdog()
                onDiscoveryActivityChanged?.invoke(false)
                val errorText = WifiDirectCompatibility.formatConnectFailureMessage(reason)
                _state.update {
                    it.copy(
                        connectingPeerAddress = null,
                        connectingPeerName = null,
                        statusMessage = errorText
                    )
                }
                onOperationFeedback?.invoke(errorText)
            }
        })
    }

    private fun startConnectWatchdog(seq: Long, label: String) {
        cancelConnectWatchdog()
        val runnable = Runnable {
            if (seq != connectOperationSeq) return@Runnable
            val current = _state.value
            if (!current.isConnected && current.connectingPeerAddress != null) {
                val timeoutMsg = "پاسخی از $label دریافت نشد؛ پنجره تایید روی گوشی میزبان را بررسی کنید یا دوباره بزنید"
                _state.update {
                    it.copy(
                        connectingPeerAddress = null,
                        connectingPeerName = null,
                        statusMessage = timeoutMsg
                    )
                }
                onOperationFeedback?.invoke(timeoutMsg)
            }
        }
        connectWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 25_000L)
    }

    private fun cancelConnectWatchdog() {
        connectWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        connectWatchdogRunnable = null
    }

    @SuppressLint("MissingPermission")
    fun cancelConnect() {
        connectOperationSeq++
        cancelConnectWatchdog()
        onDiscoveryActivityChanged?.invoke(false)
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update {
                    it.copy(
                        connectingPeerAddress = null,
                        connectingPeerName = null,
                        statusMessage = "درخواست اتصال لغو شد"
                    )
                }
                onOperationFeedback?.invoke("درخواست اتصال لغو شد")
                if (hasWifiPermissions()) {
                    mgr.requestPeers(ch, peerListListener)
                }
            }

            override fun onFailure(reason: Int) {
                _state.update {
                    it.copy(
                        connectingPeerAddress = null,
                        connectingPeerName = null,
                        statusMessage = "اتصال در وضعیت آماده قرار گرفت"
                    )
                }
                if (hasWifiPermissions()) {
                    mgr.requestPeers(ch, peerListListener)
                }
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun createGroup() {
        val mgr = manager ?: run {
            val msg = "این دستگاه از Wi-Fi Direct پشتیبانی نمی‌کند"
            _state.update { it.copy(statusMessage = msg) }
            onOperationFeedback?.invoke(msg)
            return
        }
        val ch = ensureChannel() ?: return
        val readiness = refreshScanReadiness()
        if (!readiness.isReadyToScan) {
            val msg = buildReadinessBlockMessage(readiness)
            _state.update { it.copy(statusMessage = msg) }
            onOperationFeedback?.invoke(msg)
            return
        }
        stopDiscoveryThen(mgr, ch) {
            createGroupInternal(mgr, ch, preferExplicit24Ghz = true, allowRetryOnBusy = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createGroupInternal(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        preferExplicit24Ghz: Boolean,
        allowRetryOnBusy: Boolean
    ) {
        _state.update { it.copy(statusMessage = "در حال راه‌اندازی گروه میزبان (باند ۲.۴ گیگاهرتز)...") }

        val listener = object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                onDiscoveryActivityChanged?.invoke(false)
                _state.update {
                    it.copy(
                        isDiscovering = false,
                        statusMessage = "گروه میزبان ساخته شد، آماده پذیرش اتصال"
                    )
                }
                refreshHostGroupMetadataAndListen()
                mgr.requestConnectionInfo(ch, connectionInfoListener)
            }

            override fun onFailure(reason: Int) {
                if (preferExplicit24Ghz && reason != WifiP2pManager.BUSY && reason != WifiP2pManager.P2P_UNSUPPORTED) {
                    // Fallback if a particular OEM HAL rejects custom WifiP2pConfig in createGroup()
                    createGroupInternal(mgr, ch, preferExplicit24Ghz = false, allowRetryOnBusy = allowRetryOnBusy)
                    return
                }
                if (reason == WifiP2pManager.BUSY && allowRetryOnBusy) {
                    stopDiscoveryThen(mgr, ch) {
                        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() {
                                mainHandler.postDelayed({
                                    createGroupInternal(mgr, ch, preferExplicit24Ghz, allowRetryOnBusy = false)
                                }, 350L)
                            }

                            override fun onFailure(r: Int) {
                                mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
                                    override fun onSuccess() {
                                        mainHandler.postDelayed({
                                            createGroupInternal(mgr, ch, preferExplicit24Ghz, allowRetryOnBusy = false)
                                        }, 350L)
                                    }

                                    override fun onFailure(r2: Int) {
                                        mainHandler.postDelayed({
                                            createGroupInternal(mgr, ch, preferExplicit24Ghz, allowRetryOnBusy = false)
                                        }, 350L)
                                    }
                                })
                            }
                        })
                    }
                    return
                }
                mgr.requestConnectionInfo(ch) { info ->
                    if (info.groupFormed) {
                        connectionInfoListener.onConnectionInfoAvailable(info)
                    } else {
                        val msg = "امکان ساخت گروه میزبان نیست (کد $reason)"
                        _state.update { it.copy(statusMessage = msg) }
                        onOperationFeedback?.invoke(msg)
                    }
                }
            }
        }

        if (preferExplicit24Ghz && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hostSpec = WifiDirectCompatibility.buildHostGroupSpec(_state.value.localDeviceName)
            val builtConfig = runCatching {
                WifiP2pConfig.Builder()
                    .setNetworkName(hostSpec.networkName)
                    .setPassphrase(hostSpec.passphrase)
                    .setGroupOperatingBand(hostSpec.band)
                    .enablePersistentMode(hostSpec.persistent)
                    .build()
            }.getOrNull()
            if (builtConfig != null) {
                runCatching {
                    mgr.createGroup(ch, builtConfig, listener)
                }.onFailure {
                    mgr.createGroup(ch, listener)
                }
                return
            }
        }
        mgr.createGroup(ch, listener)
    }

    @SuppressLint("MissingPermission")
    private fun refreshHostGroupMetadataAndListen() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasWifiPermissions()) return

        mgr.requestGroupInfo(ch) { group: WifiP2pGroup? ->
            if (group != null && group.isGroupOwner) {
                val freq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) group.frequency else 0
                val netName = group.networkName ?: ""
                val bandLabel = WifiDirectCompatibility.describeFrequencyBand(freq)
                _state.update { current ->
                    val suffix = if (bandLabel.isNotEmpty()) " • $bandLabel" else ""
                    current.copy(
                        hostFrequencyMhz = freq,
                        hostNetworkName = netName,
                        statusMessage = if (current.isConnected && current.isGroupOwner) {
                            "میزبان گروه فعال (${current.groupOwnerIp ?: "192.168.49.1"}$suffix)"
                        } else {
                            current.statusMessage
                        }
                    )
                }
            }
        }

        if (!localServiceRegistered) {
            val svcInfo = WifiP2pDnsSdServiceInfo.newInstance(
                "peyk_host",
                "_peyk._tcp",
                mapOf("app" to "peyk", "port" to P2pTransportEngine.PORT_CONTROL.toString())
            )
            runCatching {
                mgr.clearLocalServices(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        runCatching {
                            mgr.addLocalService(ch, svcInfo, object : WifiP2pManager.ActionListener {
                                override fun onSuccess() {
                                    localServiceRegistered = true
                                }
                                override fun onFailure(reason: Int) = Unit
                            })
                        }
                    }

                    override fun onFailure(reason: Int) {
                        runCatching {
                            mgr.addLocalService(ch, svcInfo, null)
                            localServiceRegistered = true
                        }
                    }
                })
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !p2pListeningActive) {
            runCatching {
                mgr.startListening(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        p2pListeningActive = true
                    }
                    override fun onFailure(reason: Int) = Unit
                })
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopHostListeningAndServices() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (localServiceRegistered) {
            localServiceRegistered = false
            runCatching { mgr.clearLocalServices(ch, null) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && p2pListeningActive) {
            p2pListeningActive = false
            runCatching { mgr.stopListening(ch, null) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopDiscoveryThen(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        onStopped: () -> Unit
    ) {
        if (!_state.value.isDiscovering) {
            onStopped()
            return
        }
        var invoked = false
        val proceedOnce = {
            if (!invoked) {
                invoked = true
                _state.update { it.copy(isDiscovering = false) }
                onStopped()
            }
        }
        val failsafe = Runnable { proceedOnce() }
        mainHandler.postDelayed(failsafe, 450L)
        runCatching {
            mgr.stopPeerDiscovery(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    mainHandler.removeCallbacks(failsafe)
                    proceedOnce()
                }

                override fun onFailure(reason: Int) {
                    mainHandler.removeCallbacks(failsafe)
                    proceedOnce()
                }
            })
        }.onFailure {
            mainHandler.removeCallbacks(failsafe)
            proceedOnce()
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        connectOperationSeq++
        cancelConnectWatchdog()
        onDiscoveryActivityChanged?.invoke(false)
        val mgr = manager
        val ch = channel
        if (mgr == null || ch == null) {
            forceResetLocalDisconnectState()
            return
        }
        stopHostListeningAndServices()
        runCatching { mgr.stopPeerDiscovery(ch, null) }
        runCatching { mgr.cancelConnect(ch, null) }
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                forceResetLocalDisconnectState()
                if (hasWifiPermissions()) {
                    mgr.requestPeers(ch, peerListListener)
                }
            }

            override fun onFailure(reason: Int) {
                forceResetLocalDisconnectState()
                if (hasWifiPermissions()) {
                    mgr.requestPeers(ch, peerListListener)
                }
            }
        })
    }

    private fun forceResetLocalDisconnectState(message: String = "اتصال قطع شد") {
        _state.update {
            it.copy(
                isConnected = false,
                isGroupOwner = false,
                groupOwnerIp = null,
                isDiscovering = false,
                connectingPeerAddress = null,
                connectingPeerName = null,
                hostFrequencyMhz = 0,
                hostNetworkName = "",
                statusMessage = message
            )
        }
        onConnectionLost?.invoke()
    }

    private fun ensureChannel(): WifiP2pManager.Channel? {
        val mgr = manager ?: return null
        if (channel == null) {
            channel = runCatching {
                mgr.initialize(context, Looper.getMainLooper(), channelListener)
            }.getOrNull()
        }
        return channel
    }

    private fun buildReadinessBlockMessage(readiness: ScanReadinessState): String {
        return when {
            !readiness.hasNearbyWifiPermission -> "برای اسکن و اتصال، دسترسی دستگاه‌های نزدیک را تایید کنید"
            !readiness.hasLocationPermission -> "برای اسکن، ابتدا دسترسی موقعیت مکانی (GPS) را تایید کنید"
            !readiness.isGpsLocationEnabled -> "برای اسکن، سرویس موقعیت مکانی (GPS) گوشی را روشن کنید"
            readiness.isVpnActive -> "برای جلوگیری از اختلال شبکه آفلاین، ابتدا VPN را خاموش کنید"
            else -> "لطفاً Wi-Fi گوشی را روشن کنید"
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return WifiDirectCompatibility.effectiveLocationSatisfied(
            sdkInt = Build.VERSION.SDK_INT,
            hasFineLocation = fine,
            hasNearbyWifi = hasNearbyWifiPermission()
        )
    }

    fun hasNearbyWifiPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasWifiPermissions(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return WifiDirectCompatibility.hasRequiredPermissions(
            sdkInt = Build.VERSION.SDK_INT,
            hasFineLocation = fine,
            hasNearbyWifi = hasNearbyWifiPermission()
        )
    }

    fun requiredWifiPermissions(): Array<String> {
        return WifiDirectCompatibility.requiredPermissionList(Build.VERSION.SDK_INT)
    }

    fun isGpsLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isWifiEnabled(): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wm != null) {
            val enabled = runCatching { wm.isWifiEnabled }.getOrNull()
            if (enabled != null) return enabled
        }
        return _state.value.isWifiP2pEnabled
    }

    @Suppress("DEPRECATION")
    fun isVpnActive(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val activeCap = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (activeCap?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return true
            val anyVpn = runCatching {
                cm.allNetworks.any { net ->
                    cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }
            }.getOrDefault(false)
            if (anyVpn) return true
        }
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isUp && !iface.isLoopback) {
                    val name = iface.name.lowercase()
                    if (name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("wg")) {
                        return true
                    }
                }
            }
            false
        }.getOrDefault(false)
    }

    fun refreshScanReadiness(): ScanReadinessState {
        val previouslyHadPerms = _scanReadiness.value.hasAllPermissions
        val next = ScanReadinessState(
            hasLocationPermission = hasLocationPermission(),
            hasNearbyWifiPermission = hasNearbyWifiPermission(),
            isGpsLocationEnabled = isGpsLocationEnabled(),
            isWifiEnabled = isWifiEnabled(),
            isVpnActive = isVpnActive()
        )
        _scanReadiness.value = next
        if (!previouslyHadPerms && next.hasAllPermissions) {
            refreshDeviceInfo()
        }
        return next
    }

    fun unregister() {
        cancelConnectWatchdog()
        mainHandler.removeCallbacksAndMessages(null)
        stopHostListeningAndServices()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        if (networkCallbackRegistered) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
    }
}
