package com.example.ui.viewmodel

import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.CallLogEntity
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.prefs.UserSettings
import com.example.p2p.ActivePeerConnection
import com.example.p2p.ScanReadinessState
import com.example.p2p.WifiDirectState
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class ChatFolderFilter(val label: String) {
    ALL("همه"),
    DIRECT("شخصی"),
    GROUPS("گروه‌ها"),
    CHANNELS("کانال‌ها")
}

data class HomeUiState(
    val chats: List<PeerChatEntity> = emptyList(),
    val callLogs: List<CallLogEntity> = emptyList(),
    val wifiState: WifiDirectState = WifiDirectState(),
    val scanReadiness: ScanReadinessState = ScanReadinessState(),
    val activeConnection: ActivePeerConnection = ActivePeerConnection(),
    val settings: UserSettings = UserSettings(),
    val searchQuery: String = "",
    val selectedTab: Int = 0,
    val folderFilter: ChatFolderFilter = ChatFolderFilter.ALL
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedTab = MutableStateFlow(0)
    private val folderFilter = MutableStateFlow(ChatFolderFilter.ALL)

    val uiState: StateFlow<HomeUiState> = combine(
        container.chatRepository.allChats,
        container.chatRepository.allCallLogs,
        container.wifiDirectManager.state,
        container.transportEngine.connection,
        container.prefsRepository.settingsFlow,
        searchQuery,
        selectedTab,
        folderFilter,
        container.wifiDirectManager.scanReadiness
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allChats = values[0] as List<PeerChatEntity>
        @Suppress("UNCHECKED_CAST")
        val calls = values[1] as List<CallLogEntity>
        val wifi = values[2] as WifiDirectState
        val conn = values[3] as ActivePeerConnection
        val settings = values[4] as UserSettings
        val query = values[5] as String
        val tab = values[6] as Int
        val folder = values[7] as ChatFolderFilter
        val readiness = values[8] as ScanReadinessState

        val folderFiltered = when (folder) {
            ChatFolderFilter.ALL -> allChats
            ChatFolderFilter.DIRECT -> allChats.filter {
                it.chatType == ChatType.DIRECT || it.chatType == ChatType.SAVED_MESSAGES
            }
            ChatFolderFilter.GROUPS -> allChats.filter { it.chatType == ChatType.GROUP }
            ChatFolderFilter.CHANNELS -> allChats.filter { it.chatType == ChatType.CHANNEL }
        }

        val filteredChats = if (query.isBlank()) {
            folderFiltered
        } else {
            folderFiltered.filter {
                it.displayName.contains(query, ignoreCase = true) ||
                    it.lastMessagePreview.contains(query, ignoreCase = true)
            }
        }
        HomeUiState(
            chats = filteredChats,
            callLogs = calls,
            wifiState = wifi,
            scanReadiness = readiness,
            activeConnection = conn,
            settings = settings,
            searchQuery = query,
            selectedTab = tab,
            folderFilter = folder
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onSelectTab(index: Int) {
        selectedTab.value = index
    }

    fun onSelectFolder(filter: ChatFolderFilter) {
        folderFilter.value = filter
    }

    fun discoverPeers() {
        container.wifiDirectManager.discoverPeers()
    }

    fun refreshScanReadiness(): ScanReadinessState = container.wifiDirectManager.refreshScanReadiness()

    fun connectToPeer(device: WifiP2pDevice) {
        container.wifiDirectManager.connectToPeer(device)
    }

    fun createHostGroup() {
        container.wifiDirectManager.createGroup()
    }

    fun disconnectWifiDirect() {
        container.wifiDirectManager.disconnect()
    }

    fun hasWifiPermissions(): Boolean = container.wifiDirectManager.hasWifiPermissions()
    fun requiredWifiPermissions(): Array<String> = container.wifiDirectManager.requiredWifiPermissions()

    fun setDisplayName(name: String) {
        viewModelScope.launch {
            container.prefsRepository.setDisplayName(name)
            container.transportEngine.broadcastProfileUpdate()
        }
    }

    fun updateProfileAvatar(uri: Uri) {
        viewModelScope.launch {
            container.prefsRepository.saveProfileAvatarFromUri(uri)
            container.transportEngine.broadcastProfileUpdate()
        }
    }

    fun updateProfileAvatarFromFile(file: File) {
        viewModelScope.launch {
            container.prefsRepository.saveProfileAvatarFromFile(file)
            container.transportEngine.broadcastProfileUpdate()
        }
    }

    fun removeProfileAvatar() {
        viewModelScope.launch {
            container.prefsRepository.clearProfileAvatar()
            container.transportEngine.broadcastProfileUpdate()
        }
    }

    fun createAvatarCameraTempFile(): File {
        val dir = container.chatRepository.getCameraCacheDir()
        return File(dir, "avatar_cam_${System.currentTimeMillis()}.jpg")
    }

    fun setVisualStyle(style: ChatVisualStyle) {
        viewModelScope.launch { container.prefsRepository.setVisualStyle(style) }
    }

    fun setDarkMode(mode: AppDarkMode) {
        viewModelScope.launch { container.prefsRepository.setDarkMode(mode) }
    }

    fun clearCallLogs() {
        viewModelScope.launch { container.chatRepository.clearCallLogs() }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(container) as T
    }
}
