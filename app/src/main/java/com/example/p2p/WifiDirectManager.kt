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
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.NetworkInterface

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
    val statusMessage: String = "آماده اتصال وای‌فای دایرکت"
)

class WifiDirectManager(private val context: Context) {

    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false
    private var networkCallbackRegistered = false

    private val _state = MutableStateFlow(
        WifiDirectState(isSupported = manager != null)
    )
    val state: StateFlow<WifiDirectState> = _state.asStateFlow()

    private val _scanReadiness = MutableStateFlow(ScanReadinessState())
    val scanReadiness: StateFlow<ScanReadinessState> = _scanReadiness.asStateFlow()

    var onConnectionEstablished: ((info: WifiP2pInfo) -> Unit)? = null
    var onConnectionLost: (() -> Unit)? = null

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            addAction(LocationManager.MODE_CHANGED_ACTION)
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
        val devices = peerList.deviceList.toList()
        _state.update {
            it.copy(
                peers = devices,
                statusMessage = if (devices.isEmpty()) {
                    "دستگاهی در اطراف یافت نشد"
                } else {
                    "${devices.size} دستگاه پیدا شد"
                }
            )
        }
    }

    private val connectionInfoListener = WifiP2pManager.ConnectionInfoListener { info ->
        if (info.groupFormed) {
            val goIp = info.groupOwnerAddress?.hostAddress
            _state.update {
                it.copy(
                    isConnected = true,
                    isGroupOwner = info.isGroupOwner,
                    groupOwnerIp = goIp,
                    isDiscovering = false,
                    statusMessage = if (info.isGroupOwner) {
                        "متصل (میزبان گروه • ${goIp ?: ""})"
                    } else {
                        "متصل به میزبان (${goIp ?: ""})"
                    }
                )
            }
            onConnectionEstablished?.invoke(info)
        } else {
            _state.update {
                it.copy(
                    isConnected = false,
                    isGroupOwner = false,
                    groupOwnerIp = null
                )
            }
            onConnectionLost?.invoke()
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
                    _state.update {
                        it.copy(
                            isWifiP2pEnabled = enabled,
                            statusMessage = if (enabled) "وای‌فای دایرکت فعال است" else "لطفاً Wi-Fi را روشن کنید"
                        )
                    }
                    refreshScanReadiness()
                }

                LocationManager.PROVIDERS_CHANGED_ACTION,
                LocationManager.MODE_CHANGED_ACTION -> {
                    refreshScanReadiness()
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasWifiPermissions()) {
                        channel?.let { ch -> manager?.requestPeers(ch, peerListListener) }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (networkInfo?.isConnected == true) {
                        channel?.let { ch -> manager?.requestConnectionInfo(ch, connectionInfoListener) }
                    } else {
                        _state.update {
                            it.copy(
                                isConnected = false,
                                isGroupOwner = false,
                                groupOwnerIp = null,
                                statusMessage = "اتصال وای‌فای دایرکت قطع شد"
                            )
                        }
                        onConnectionLost?.invoke()
                    }
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<WifiP2pDevice>(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE)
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

    fun initialize() {
        if (manager == null) {
            _state.update { it.copy(isSupported = false, statusMessage = "این دستگاه از Wi-Fi Direct پشتیبانی نمی‌کند") }
            return
        }
        if (channel == null) {
            channel = manager.initialize(context, Looper.getMainLooper(), null)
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
        val ch = channel ?: return
        if (!hasWifiPermissions()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            manager?.requestDeviceInfo(ch) { device ->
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
        manager?.requestConnectionInfo(ch, connectionInfoListener)
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers(): Boolean {
        val mgr = manager ?: return false
        val ch = channel ?: return false
        val readiness = refreshScanReadiness()
        if (!readiness.isReadyToScan) {
            val blockReason = when {
                !readiness.hasLocationPermission -> "برای اسکن، ابتدا دسترسی موقعیت مکانی (GPS) را تایید کنید"
                !readiness.hasNearbyWifiPermission -> "برای اسکن، دسترسی دستگاه‌های نزدیک را تایید کنید"
                !readiness.isGpsLocationEnabled -> "برای اسکن، سرویس موقعیت مکانی (GPS) گوشی را روشن کنید"
                readiness.isVpnActive -> "برای جلوگیری از اختلال شبکه آفلاین، ابتدا VPN را خاموش کنید"
                else -> "لطفاً Wi-Fi گوشی را روشن کنید"
            }
            _state.update { it.copy(isDiscovering = false, statusMessage = blockReason) }
            return false
        }
        _state.update { it.copy(isDiscovering = true, statusMessage = "در حال اسکن دستگاه‌های اطراف...") }
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mgr.requestPeers(ch, peerListListener)
            }

            override fun onFailure(reason: Int) {
                val reasonMsg = when (reason) {
                    WifiP2pManager.P2P_UNSUPPORTED -> "سخت‌افزار وای‌فای دایرکت در دسترس نیست"
                    WifiP2pManager.BUSY -> "سیستم مشغول است، دوباره تلاش کنید"
                    else -> "خطا در اسکن (کد $reason) — از روشن بودن Wi-Fi و GPS مطمئن شوید"
                }
                _state.update { it.copy(isDiscovering = false, statusMessage = reasonMsg) }
            }
        })
        return true
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(device: WifiP2pDevice) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasWifiPermissions()) return
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
        }
        _state.update { it.copy(statusMessage = "در حال ارسال درخواست اتصال به ${device.deviceName}...") }
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update { it.copy(statusMessage = "درخواست اتصال ارسال شد، منتظر تایید دستگاه مقابل...") }
            }

            override fun onFailure(reason: Int) {
                _state.update { it.copy(statusMessage = "خطا در برقراری اتصال (کد $reason)") }
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun createGroup() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasWifiPermissions()) return
        mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update { it.copy(statusMessage = "گروه میزبان ساخته شد، آماده پذیرش اتصال") }
            }

            override fun onFailure(reason: Int) {
                _state.update { it.copy(statusMessage = "امکان ساخت گروه نیست (کد $reason)") }
            }
        })
    }

    fun disconnect() {
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update {
                    it.copy(
                        isConnected = false,
                        isGroupOwner = false,
                        groupOwnerIp = null,
                        statusMessage = "اتصال قطع شد"
                    )
                }
                onConnectionLost?.invoke()
            }

            override fun onFailure(reason: Int) {
                mgr.cancelConnect(ch, null)
            }
        })
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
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
        return hasLocationPermission() && hasNearbyWifiPermission()
    }

    fun requiredWifiPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.NEARBY_WIFI_DEVICES,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    fun isGpsLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isWifiEnabled(): Boolean {
        if (_state.value.isWifiP2pEnabled) return true
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        return runCatching { wm?.isWifiEnabled == true }.getOrDefault(false)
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
        val next = ScanReadinessState(
            hasLocationPermission = hasLocationPermission(),
            hasNearbyWifiPermission = hasNearbyWifiPermission(),
            isGpsLocationEnabled = isGpsLocationEnabled(),
            isWifiEnabled = isWifiEnabled(),
            isVpnActive = isVpnActive()
        )
        _scanReadiness.value = next
        return next
    }

    fun unregister() {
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
