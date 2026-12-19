package com.example.p2p

import android.Manifest
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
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

    /**
     * Only cancel an in-flight P2P request when the peer explicitly failed/invited
     * OR a previous connect attempt was ALREADY pending before this user tap.
     */
    fun shouldCancelBeforeConnect(
        hadPendingConnectBeforeTap: Boolean,
        peerStatus: Int
    ): Boolean {
        return hadPendingConnectBeforeTap || peerStatus == WifiP2pDevice.FAILED
    }

    fun describePeerStatus(status: Int): String = when (status) {
        WifiP2pDevice.AVAILABLE -> "AVAILABLE"
        WifiP2pDevice.INVITED -> "INVITED"
        WifiP2pDevice.CONNECTED -> "CONNECTED"
        WifiP2pDevice.FAILED -> "FAILED"
        WifiP2pDevice.UNAVAILABLE -> "UNAVAILABLE"
        else -> "UNKNOWN($status)"
    }

    fun formatConnectFailureMessage(reason: Int): String {
        return when (reason) {
            WifiP2pManager.BUSY -> "وای‌فای دایرکت مشغول است؛ چند ثانیه صبر کنید یا «قطع اتصال» را بزنید"
            WifiP2pManager.P2P_UNSUPPORTED -> "این دستگاه از اتصال Wi-Fi Direct پشتیبانی نمی‌کند"
            else -> "برقراری اتصال ناموفق بود (کد $reason) — هر دو گوشی پویش هوایی را روشن بگذارند"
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
    val statusMessage: String = "آماده اتصال وای‌فای دایرکت",
    val diagnosticLogs: List<String> = emptyList()
)
