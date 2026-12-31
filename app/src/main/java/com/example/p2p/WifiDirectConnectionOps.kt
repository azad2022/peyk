package com.example.p2p

import android.annotation.SuppressLint
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import kotlinx.coroutines.flow.update

@SuppressLint("MissingPermission")
internal fun WifiDirectManager.connectToPeerImpl(device: WifiP2pDevice) {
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

    // If Wi-Fi Direct group already formed in OS, re-query ConnectionInfo to wake up socket immediately.
    if (device.status == WifiP2pDevice.CONNECTED && _state.value.isConnected) {
        appendDiag("peer=${device.deviceName} از قبل CONNECTED است؛ بازیابی ConnectionInfo")
        mgr.requestConnectionInfo(ch, connectionInfoListener)
        onOperationFeedback?.invoke("لینک Wi-Fi Direct برقرار است؛ در حال همگام‌سازی چت...")
        return
    }

    val hadPendingConnectBeforeTap = _state.value.connectingPeerAddress != null
    val freshDevice = _state.value.peers.firstOrNull { it.deviceAddress == device.deviceAddress } ?: device
    val label = freshDevice.deviceName.ifBlank { "دستگاه مقابل" }
    val seq = ++connectOperationSeq
    cancelConnectWatchdog()
    onDiscoveryActivityChanged?.invoke(true)
    appendDiag(
        "connectToPeer($label, status=${WifiDirectCompatibility.describePeerStatus(freshDevice.status)}, isGO=${freshDevice.isGroupOwner})"
    )
    _state.update {
        it.copy(
            connectingPeerAddress = freshDevice.deviceAddress,
            connectingPeerName = label,
            statusMessage = "در حال ارسال درخواست اتصال به $label..."
        )
    }
    onConnectionRequested?.invoke(label)
    onOperationFeedback?.invoke("در حال ارسال درخواست اتصال به $label...")

    prepareClientBeforeConnect(
        mgr = mgr,
        ch = ch,
        device = freshDevice,
        hadPendingConnectBeforeTap = hadPendingConnectBeforeTap
    ) {
        if (seq != connectOperationSeq) return@prepareClientBeforeConnect
        connectToPeerInternal(mgr, ch, freshDevice, seq, attemptIndex = 0)
    }
}

@SuppressLint("MissingPermission")
private fun WifiDirectManager.prepareClientBeforeConnect(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    device: WifiP2pDevice,
    hadPendingConnectBeforeTap: Boolean,
    onReady: () -> Unit
) {
    val current = _state.value
    val needsRemoveOwnHostGroup = current.isConnected && current.isGroupOwner
    if (needsRemoveOwnHostGroup) {
        appendDiag("حذف گروه میزبان قبلی پیش از اتصال به‌عنوان کلاینت")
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

    if (WifiDirectCompatibility.shouldCancelBeforeConnect(hadPendingConnectBeforeTap, device.status)) {
        appendDiag("پاکسازی درخواست قبلی با cancelConnect() پیش از اتصال جدید")
        mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mainHandler.postDelayed(onReady, 150L)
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
private fun WifiDirectManager.connectToPeerInternal(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    device: WifiP2pDevice,
    seq: Long,
    attemptIndex: Int
) {
    if (seq != connectOperationSeq) return
    val latestDevice = _state.value.peers.firstOrNull { it.deviceAddress == device.deviceAddress } ?: device
    val config = WifiP2pConfig().apply {
        deviceAddress = latestDevice.deviceAddress
        wps.setup = WpsInfo.PBC
        groupOwnerIntent = WifiDirectCompatibility.preferredGroupOwnerIntent(latestDevice.isGroupOwner)
    }
    val label = latestDevice.deviceName.ifBlank { "دستگاه مقابل" }
    _state.update { it.copy(statusMessage = "در حال ارسال درخواست اتصال به $label...") }
    appendDiag("mgr.connect(addr=${latestDevice.deviceAddress}, goIntent=${config.groupOwnerIntent}, attempt=$attemptIndex)")

    // Note: Do NOT call stopPeerDiscovery() right before connect() — Android's WifiP2pService
    // stops discovery natively while keeping the peer table warm in wpa_supplicant.
    mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
            if (seq != connectOperationSeq) return
            onDiscoveryActivityChanged?.invoke(false)
            appendDiag("mgr.connect() -> onSuccess (درخواست ارسال شد)")
            _state.update {
                it.copy(
                    isDiscovering = false,
                    statusMessage = "درخواست ارسال شد؛ پنجره «تایید» را در $label بپذیرید..."
                )
            }
            startConnectWatchdog(seq, label)
            if (hasWifiPermissions()) {
                mgr.requestPeers(ch, peerListListener)
            }
            mgr.requestConnectionInfo(ch, connectionInfoListener)
        }

        override fun onFailure(reason: Int) {
            if (seq != connectOperationSeq) return
            appendDiag("mgr.connect() -> onFailure(reason=$reason, attempt=$attemptIndex)")
            if (WifiDirectCompatibility.shouldRetryOnFailure(reason, attemptIndex)) {
                stopDiscoveryThen(mgr, ch) {
                    mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            mainHandler.postDelayed({
                                connectToPeerInternal(mgr, ch, latestDevice, seq, attemptIndex + 1)
                            }, 450L * (attemptIndex + 1))
                        }

                        override fun onFailure(r: Int) {
                            mainHandler.postDelayed({
                                connectToPeerInternal(mgr, ch, latestDevice, seq, attemptIndex + 1)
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

internal fun WifiDirectManager.startConnectWatchdog(seq: Long, label: String) {
    cancelConnectWatchdog()
    val runnable = Runnable {
        if (seq != connectOperationSeq) return@Runnable
        val current = _state.value
        if (!current.isConnected && current.connectingPeerAddress != null) {
            val timeoutMsg = "پاسخی از $label نرسید؛ روی هر دو گوشی «پویش هوایی» بزنید و تایید سیستم را بپذیرید"
            appendDiag("Watchdog 25s: اتصالی برقرار نشد ($label)")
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

internal fun WifiDirectManager.cancelConnectWatchdog() {
    connectWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
    connectWatchdogRunnable = null
}

@SuppressLint("MissingPermission")
internal fun WifiDirectManager.cancelConnectImpl() {
    connectOperationSeq++
    cancelConnectWatchdog()
    onDiscoveryActivityChanged?.invoke(false)
    appendDiag("cancelConnect() توسط کاربر")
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
internal fun WifiDirectManager.createGroupImpl() {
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
        createGroupInternal(mgr, ch, allowRetryOnBusy = true)
    }
}

@SuppressLint("MissingPermission")
private fun WifiDirectManager.createGroupInternal(
    mgr: WifiP2pManager,
    ch: WifiP2pManager.Channel,
    allowRetryOnBusy: Boolean
) {
    _state.update { it.copy(statusMessage = "در حال راه‌اندازی گروه میزبان...") }
    appendDiag("createGroup() استاندارد شروع شد (retry=$allowRetryOnBusy)")

    val listener = object : WifiP2pManager.ActionListener {
        override fun onSuccess() {
            onDiscoveryActivityChanged?.invoke(false)
            appendDiag("createGroup() -> onSuccess")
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
            appendDiag("createGroup() -> onFailure(reason=$reason)")
            if (reason == WifiP2pManager.BUSY && allowRetryOnBusy) {
                stopDiscoveryThen(mgr, ch) {
                    mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            mainHandler.postDelayed({
                                createGroupInternal(mgr, ch, allowRetryOnBusy = false)
                            }, 350L)
                        }

                        override fun onFailure(r: Int) {
                            mgr.cancelConnect(ch, object : WifiP2pManager.ActionListener {
                                override fun onSuccess() {
                                    mainHandler.postDelayed({
                                        createGroupInternal(mgr, ch, allowRetryOnBusy = false)
                                    }, 350L)
                                }

                                override fun onFailure(r2: Int) {
                                    mainHandler.postDelayed({
                                        createGroupInternal(mgr, ch, allowRetryOnBusy = false)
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
                    val msg = "امکان ساخت گروه میزبان نیست (کد $reason) — هر دو گوشی از «پویش هوایی» استفاده کنند"
                    _state.update { it.copy(statusMessage = msg) }
                    onOperationFeedback?.invoke(msg)
                }
            }
        }
    }

    // Standard OS-managed P2P group creation preserves WPS-PBC compatibility across Samsung, ASUS, Xiaomi & Pixel.
    mgr.createGroup(ch, listener)
}

@SuppressLint("MissingPermission")
internal fun WifiDirectManager.refreshHostGroupMetadataAndListen() {
    val mgr = manager ?: return
    val ch = channel ?: return
    if (!hasWifiPermissions()) return

    mgr.requestGroupInfo(ch) { group: WifiP2pGroup? ->
        if (group != null && group.isGroupOwner) {
            val freq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) group.frequency else 0
            val netName = group.networkName ?: ""
            val bandLabel = WifiDirectCompatibility.describeFrequencyBand(freq)
            appendDiag("Host GroupInfo: ssid=$netName freq=${freq}MHz clients=${group.clientList.size}")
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

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !p2pListeningActive) {
        runCatching {
            mgr.startListening(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    p2pListeningActive = true
                    appendDiag("startListening() موفق (قابل کشف در کانال‌های ۲.۴)")
                }

                override fun onFailure(reason: Int) {
                    appendDiag("startListening() در حالت میزبان پشتیبانی نشد (کد $reason)")
                }
            })
        }
    }
}

@SuppressLint("MissingPermission")
internal fun WifiDirectManager.stopHostListeningAndServices() {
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
internal fun WifiDirectManager.stopDiscoveryThen(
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
