package com.example.p2p

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Parcelable
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.net.NetworkInterface

/**
 * Stateless permission, readiness, VPN/Wi-Fi/GPS detection, and peer-matching helpers
 * extracted from [WifiDirectManager].
 */
internal object WifiDirectReadinessHelper {

    fun detectP2pHardwareSupported(context: Context, manager: WifiP2pManager?): Boolean {
        if (manager == null) return false
        return runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        }.getOrDefault(true)
    }

    fun <T : Parcelable> getParcelableExtraCompat(intent: Intent, key: String, clazz: Class<T>): T? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(key, clazz)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(key) as? T
            }
        }.getOrNull()
    }

    fun findMatchingPeer(
        peers: List<WifiP2pDevice>,
        deviceName: String,
        deviceAddress: String
    ): WifiP2pDevice? {
        val cleanMac = deviceAddress.trim()
        val hasUsableMac = cleanMac.isNotBlank() &&
            !cleanMac.equals("02:00:00:00:00:00", ignoreCase = true) &&
            !cleanMac.equals("00:00:00:00:00:00", ignoreCase = true)
        val cleanName = deviceName.trim()
        if (hasUsableMac) {
            peers.firstOrNull { it.deviceAddress.equals(cleanMac, ignoreCase = true) }?.let { return it }
        }
        if (cleanName.isNotBlank()) {
            peers.firstOrNull { it.deviceName.trim().equals(cleanName, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun buildReadinessBlockMessage(readiness: ScanReadinessState): String {
        return when {
            !readiness.hasNearbyWifiPermission -> "برای اسکن و اتصال، دسترسی دستگاه‌های نزدیک را تایید کنید"
            !readiness.hasLocationPermission -> "برای اسکن، ابتدا دسترسی موقعیت مکانی (GPS) را تایید کنید"
            !readiness.isGpsLocationEnabled -> "برای اسکن، سرویس موقعیت مکانی (GPS) گوشی را روشن کنید"
            readiness.isVpnActive -> "برای جلوگیری از اختلال شبکه آفلاین، ابتدا VPN را خاموش کنید"
            else -> "لطفاً Wi-Fi گوشی را روشن کنید"
        }
    }

    fun hasNearbyWifiPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return WifiDirectCompatibility.effectiveLocationSatisfied(
            sdkInt = Build.VERSION.SDK_INT,
            hasFineLocation = fine,
            hasNearbyWifi = hasNearbyWifiPermission(context)
        )
    }

    fun hasWifiPermissions(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return WifiDirectCompatibility.hasRequiredPermissions(
            sdkInt = Build.VERSION.SDK_INT,
            hasFineLocation = fine,
            hasNearbyWifi = hasNearbyWifiPermission(context)
        )
    }

    fun isGpsLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isWifiEnabled(context: Context, fallbackP2pEnabled: Boolean): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wm != null) {
            val enabled = runCatching { wm.isWifiEnabled }.getOrNull()
            if (enabled != null) return enabled
        }
        return fallbackP2pEnabled
    }

    @Suppress("DEPRECATION")
    fun isVpnActive(context: Context): Boolean {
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
}
