package com.example.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.UserSettings
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.ChatRepository
import com.example.data.repository.PeykStorageStats
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@Immutable
data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val localDeviceId: String = "",
    val localWifiDeviceName: String = "",
    val isWifiP2pEnabled: Boolean = false,
    val isSocketConnected: Boolean = false,
    val connectedPeerName: String = "",
    val storageStats: PeykStorageStats = PeykStorageStats(),
    val isRefreshingStorage: Boolean = false,
    val isBusyStorageOp: Boolean = false,
    val feedbackMessage: String? = null
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val storageStats = MutableStateFlow(PeykStorageStats())
    private val isRefreshingStorage = MutableStateFlow(false)
    private val isBusyStorageOp = MutableStateFlow(false)
    private val feedbackMessage = MutableStateFlow<String?>(null)

    private val storageFlagsFlow = combine(
        storageStats,
        isRefreshingStorage,
        isBusyStorageOp,
        feedbackMessage
    ) { stats, refreshing, busy, feedback ->
        StorageUiTuple(stats, refreshing, busy, feedback)
    }

    private val connectionSummaryFlow = container.transportEngine.connection
        .map { it.isSocketConnected to it.peerName }
        .distinctUntilChanged()

    private val wifiSummaryFlow = container.wifiDirectManager.state
        .map { it.isWifiP2pEnabled to it.localDeviceName }
        .distinctUntilChanged()

    private data class StorageUiTuple(
        val stats: PeykStorageStats,
        val refreshing: Boolean,
        val busy: Boolean,
        val feedback: String?
    )

    val uiState: StateFlow<SettingsUiState> = combine(
        container.prefsRepository.settingsFlow,
        connectionSummaryFlow,
        wifiSummaryFlow,
        storageFlagsFlow
    ) { settings, connSummary, wifiSummary, tuple ->
        SettingsUiState(
            settings = settings,
            localDeviceId = container.transportEngine.localDeviceId,
            localWifiDeviceName = wifiSummary.second,
            isWifiP2pEnabled = wifiSummary.first,
            isSocketConnected = connSummary.first,
            connectedPeerName = connSummary.second,
            storageStats = tuple.stats,
            isRefreshingStorage = tuple.refreshing,
            isBusyStorageOp = tuple.busy,
            feedbackMessage = tuple.feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(
            localDeviceId = container.transportEngine.localDeviceId
        )
    )

    init {
        refreshStorageStats()
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            isRefreshingStorage.value = true
            runCatching { container.storageManager.inspectStorage() }
                .onSuccess { storageStats.value = it }
            isRefreshingStorage.value = false
        }
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    fun showFeedback(msg: String) {
        feedbackMessage.value = msg
    }

    fun setDisplayName(name: String) {
        viewModelScope.launch {
            container.prefsRepository.setDisplayName(name)
            container.transportEngine.broadcastProfileUpdate()
            feedbackMessage.value = "نام نمایشی با موفقیت ذخیره شد"
        }
    }

    fun updateProfileAvatar(uri: Uri) {
        viewModelScope.launch {
            val savedPath = container.prefsRepository.saveProfileAvatarFromUri(uri)
            if (savedPath != null) {
                container.transportEngine.broadcastProfileUpdate()
                feedbackMessage.value = "تصویر پروفایل با موفقیت ذخیره شد"
            } else {
                feedbackMessage.value = "امکان خواندن تصویر انتخاب‌شده وجود نداشت؛ فایل دیگری امتحان کنید"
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
        return File(dir, "avatar_settings_${System.currentTimeMillis()}.jpg")
    }

    fun setVisualStyle(style: ChatVisualStyle) {
        viewModelScope.launch {
            container.prefsRepository.setVisualStyle(style)
        }
    }

    fun setDarkMode(mode: AppDarkMode) {
        viewModelScope.launch {
            container.prefsRepository.setDarkMode(mode)
        }
    }

    fun setFontScale(scale: Float) {
        val clamped = UserPreferencesRepository.clampFontScale(scale)
        viewModelScope.launch {
            container.prefsRepository.setFontScale(clamped)
        }
    }

    fun setConnectionPasswordConfig(enabled: Boolean, password: String) {
        val clean = password.trim()
        viewModelScope.launch {
            container.prefsRepository.setConnectionPasswordConfig(enabled, clean)
            if (enabled && clean.isNotEmpty()) {
                container.transportEngine.enforceConnectionPasswordOnSessions()
                feedbackMessage.value = "رمز عبور ارتباط P2P فعال شد"
            } else {
                feedbackMessage.value = "رمز عبور ارتباط P2P غیرفعال شد"
            }
        }
    }

    fun setAppLockConfig(enabled: Boolean, pin: String) {
        val clean = pin.trim()
        viewModelScope.launch {
            container.prefsRepository.setAppLockConfig(enabled, clean)
            feedbackMessage.value = if (enabled && clean.length >= 4) {
                "قفل ورود با رمز PIN فعال شد"
            } else {
                "قفل ورود به برنامه غیرفعال شد"
            }
        }
    }

    fun setConfirmDownloadPrivate(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setConfirmDownloadPrivate(enabled)
            container.transportEngine.broadcastCapabilities()
            feedbackMessage.value = if (enabled) {
                "تایید دستی دریافت فایل در چت خصوصی فعال شد"
            } else {
                "دریافت خودکار فایل در چت خصوصی فعال شد"
            }
        }
    }

    fun setConfirmDownloadRooms(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setConfirmDownloadRooms(enabled)
            container.transportEngine.broadcastCapabilities()
            feedbackMessage.value = if (enabled) {
                "تایید دستی دریافت فایل در گروه‌ها و کانال‌ها فعال شد"
            } else {
                "دریافت خودکار فایل در گروه‌ها و کانال‌ها فعال شد"
            }
        }
    }

    fun setSendReadReceipts(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setSendReadReceipts(enabled)
        }
    }

    fun setShareTypingIndicator(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setShareTypingIndicator(enabled)
        }
    }

    fun setAllowMeshRelay(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setAllowMeshRelay(enabled)
            feedbackMessage.value = if (enabled) {
                "همکاری رمزنگاری‌شده در ارسال پیام‌های شبکه مش فعال شد"
            } else {
                "ارسال پیام‌های دیگران از طریق شبکه مش متوقف شد"
            }
        }
    }

    fun setVideoCallQuality(quality: VideoCallQuality) {
        viewModelScope.launch {
            container.prefsRepository.setVideoCallQuality(quality)
            feedbackMessage.value = "کیفیت ویدیو روی «${quality.label}» ذخیره شد"
        }
    }

    fun setKeepScreenOnInCalls(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setKeepScreenOnInCalls(enabled)
        }
    }

    fun setCallRingtoneEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setCallRingtoneEnabled(enabled)
        }
    }

    fun setSoundEffectsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.prefsRepository.setSoundEffectsEnabled(enabled)
        }
    }

    fun clearTempCache() {
        if (isBusyStorageOp.value) return
        viewModelScope.launch {
            isBusyStorageOp.value = true
            val freed = runCatching { container.storageManager.clearTempCache() }.getOrDefault(0L)
            storageStats.value = runCatching { container.storageManager.inspectStorage() }
                .getOrDefault(storageStats.value)
            isBusyStorageOp.value = false
            feedbackMessage.value = if (freed > 0L) {
                "کش موقت پاکسازی شد (${ChatRepository.formatFileSize(freed)} آزاد شد)"
            } else {
                "حافظه کش موقت هم‌اکنون خالی است"
            }
        }
    }

    fun clearChatMediaFiles() {
        if (isBusyStorageOp.value) return
        viewModelScope.launch {
            isBusyStorageOp.value = true
            val freed = runCatching { container.storageManager.clearChatMediaFiles() }.getOrDefault(0L)
            storageStats.value = runCatching { container.storageManager.inspectStorage() }
                .getOrDefault(storageStats.value)
            isBusyStorageOp.value = false
            feedbackMessage.value = "فایل‌ها و رسانه‌های ذخیره شده چت‌ها پاکسازی شد (${ChatRepository.formatFileSize(freed)} آزاد شد)"
        }
    }

    fun clearCallLogs() {
        if (isBusyStorageOp.value) return
        viewModelScope.launch {
            isBusyStorageOp.value = true
            runCatching { container.storageManager.clearCallLogs() }
            storageStats.value = runCatching { container.storageManager.inspectStorage() }
                .getOrDefault(storageStats.value)
            isBusyStorageOp.value = false
            feedbackMessage.value = "تاریخچه تماس‌ها با موفقیت پاک شد"
        }
    }

    fun clearAllAppData(resetPreferences: Boolean) {
        if (isBusyStorageOp.value) return
        viewModelScope.launch {
            isBusyStorageOp.value = true
            runCatching { container.storageManager.clearAllAppData(resetPreferences) }
            storageStats.value = runCatching { container.storageManager.inspectStorage() }
                .getOrDefault(PeykStorageStats())
            isBusyStorageOp.value = false
            feedbackMessage.value = if (resetPreferences) {
                "تمام داده‌ها، فایل‌ها و تنظیمات برنامه بازنشانی شد"
            } else {
                "تمام پیام‌ها، فایل‌ها و بازی‌های نصب‌شده پاکسازی شد"
            }
        }
    }

    fun restartAllSpotlightTours() {
        viewModelScope.launch {
            container.prefsRepository.resetAllSpotlightTours()
            feedbackMessage.value = "تورهای راهنمای تمام بخش‌ها بازنشانی شد و با ورود به هر بخش نمایش داده می‌شوند"
        }
    }

    fun markAppRated() {
        viewModelScope.launch {
            container.prefsRepository.markAppRated()
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
    }
}
