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
import com.example.p2p.mesh.PeerReachability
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
    val peerReachability: Map<String, PeerReachability> = emptyMap(),
    val settings: UserSettings = UserSettings(),
    val searchQuery: String = "",
    val selectedTab: Int = 0,
    val folderFilter: ChatFolderFilter = ChatFolderFilter.ALL,
    val feedbackMessage: String? = null,
    val spotlightRestartTrigger: Long = 0L
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedTab = MutableStateFlow(0)
    private val folderFilter = MutableStateFlow(ChatFolderFilter.ALL)
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val spotlightRestartTrigger = MutableStateFlow(0L)

    init {
        container.wifiDirectManager.onOperationFeedback = { msg ->
            feedbackMessage.value = msg
        }
    }

    private val uiControlsFlow = combine(
        searchQuery,
        selectedTab,
        folderFilter,
        feedbackMessage,
        spotlightRestartTrigger
    ) { query, tab, folder, feedback, tourTrigger ->
        ControlTuple(query, tab, folder, feedback, tourTrigger)
    }

    private data class ControlTuple(
        val query: String,
        val tab: Int,
        val folder: ChatFolderFilter,
        val feedback: String?,
        val tourTrigger: Long
    )

    val uiState: StateFlow<HomeUiState> = combine(
        container.chatRepository.allChats,
        container.chatRepository.allCallLogs,
        container.wifiDirectManager.state,
        container.transportEngine.connection,
        container.prefsRepository.settingsFlow,
        uiControlsFlow,
        container.wifiDirectManager.scanReadiness,
        container.transportEngine.peerReachability
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allChats = values[0] as List<PeerChatEntity>
        @Suppress("UNCHECKED_CAST")
        val calls = values[1] as List<CallLogEntity>
        val wifi = values[2] as WifiDirectState
        val conn = values[3] as ActivePeerConnection
        val settings = values[4] as UserSettings
        val controls = values[5] as ControlTuple
        val query = controls.query
        val tab = controls.tab
        val folder = controls.folder
        val feedback = controls.feedback
        val tourTrigger = controls.tourTrigger
        val readiness = values[6] as ScanReadinessState
        @Suppress("UNCHECKED_CAST")
        val reachability = values[7] as Map<String, PeerReachability>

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
            peerReachability = reachability,
            settings = settings,
            searchQuery = query,
            selectedTab = tab,
            folderFilter = folder,
            feedbackMessage = feedback,
            spotlightRestartTrigger = tourTrigger
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun showFeedback(message: String) {
        feedbackMessage.value = message
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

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
        container.transportEngine.clearManualDisconnectCooldown()
        val hasLiveSocket = container.transportEngine.connection.value.isSocketConnected
        container.wifiDirectManager.discoverPeers(allowExitEmptyHostGroup = !hasLiveSocket)
    }

    fun refreshScanReadiness(): ScanReadinessState = container.wifiDirectManager.refreshScanReadiness()

    fun connectToPeer(device: WifiP2pDevice) {
        container.transportEngine.clearManualDisconnectCooldown()
        container.wifiDirectManager.connectToPeer(device)
    }

    fun cancelConnect() {
        container.wifiDirectManager.cancelConnect()
    }

    fun createHostGroup() {
        container.transportEngine.clearManualDisconnectCooldown()
        container.wifiDirectManager.createGroup()
    }

    fun disconnectWifiDirect() {
        container.transportEngine.disconnectAllSessions()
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
            val savedPath = container.prefsRepository.saveProfileAvatarFromUri(uri)
            if (savedPath != null) {
                container.transportEngine.broadcastProfileUpdate()
                feedbackMessage.value = "تصویر پروفایل با موفقیت ذخیره شد"
            } else {
                feedbackMessage.value = "امکان خواندن تصویر انتخاب‌شده وجود نداشت؛ لطفاً فایل دیگری امتحان کنید"
            }
        }
    }

    fun updateProfileAvatarFromFile(file: File) {
        viewModelScope.launch {
            val savedPath = container.prefsRepository.saveProfileAvatarFromFile(file)
            runCatching { file.delete() }
            if (savedPath != null) {
                container.transportEngine.broadcastProfileUpdate()
                feedbackMessage.value = "تصویر پروفایل با کیفیت بالا ذخیره شد"
            } else {
                feedbackMessage.value = "خطا در ذخیره تصویر پروفایل"
            }
        }
    }

    fun removeProfileAvatar() {
        viewModelScope.launch {
            container.prefsRepository.clearProfileAvatar()
            container.transportEngine.broadcastProfileUpdate()
            feedbackMessage.value = "تصویر پروفایل به آیکن رسمی پیک بازگردانده شد"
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

    fun deleteChat(chatId: String) {
        if (chatId == com.example.data.local.PeykDatabase.SAVED_MESSAGES_ID) {
            feedbackMessage.value = "گفتگوی پیام‌های ذخیره‌شده قابل حذف نیست"
            return
        }
        viewModelScope.launch {
            container.chatRepository.deleteChat(chatId)
            feedbackMessage.value = "گفتگو حذف شد"
        }
    }

    fun completeSpotlightTour() {
        viewModelScope.launch {
            container.prefsRepository.setSpotlightTourCompleted(true)
        }
    }

    fun completeSpotlightSection(sectionId: String) {
        viewModelScope.launch {
            container.prefsRepository.markSpotlightSectionCompleted(sectionId)
        }
    }

    fun restartSpotlightTour() {
        spotlightRestartTrigger.value += 1L
    }

    fun markRatingPromptShown() {
        viewModelScope.launch {
            container.prefsRepository.markRatingPromptShown()
        }
    }

    fun snoozeRatingPrompt() {
        viewModelScope.launch {
            container.prefsRepository.snoozeRatingPrompt()
        }
    }

    fun markAppRated() {
        viewModelScope.launch {
            container.prefsRepository.markAppRated()
        }
    }

    fun neverShowRatingPrompt() {
        viewModelScope.launch {
            container.prefsRepository.setRatingNeverShowAgain(true)
        }
    }

    override fun onCleared() {
        container.wifiDirectManager.onOperationFeedback = null
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(container) as T
    }
}
