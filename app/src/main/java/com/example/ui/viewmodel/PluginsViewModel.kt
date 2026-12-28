package com.example.ui.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.ChatPluginConfigEntity
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PluginErrorLogEntity
import com.example.data.local.PluginSessionEntity
import com.example.plugins.PendingPluginPreview
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PluginCapability
import com.example.plugins.PluginPackageManager
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginStorageRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PluginUiItem(
    val entity: InstalledPluginEntity,
    val storageRecordCount: Int = 0,
    val storageSizeBytes: Long = 0L,
    val activeRoomCount: Int = 0,
    val effectiveCapabilities: Set<PluginCapability>? = null
)

data class PluginsHubUiState(
    val plugins: List<PluginUiItem> = emptyList(),
    val activeSessions: List<PluginSessionEntity> = emptyList(),
    val errorLogs: List<PluginErrorLogEntity> = emptyList(),
    val chatConfigs: List<ChatPluginConfigEntity> = emptyList(),
    val isBusy: Boolean = false,
    val pendingPreview: PendingPluginPreview? = null,
    val feedbackMessage: String? = null
)

class PluginsViewModel(
    private val container: AppContainer,
    private val packageManager: PluginPackageManager = container.pluginPackageManager,
    private val storageRepository: PluginStorageRepository = container.pluginStorageRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PluginsHubUiState())
    val uiState: StateFlow<PluginsHubUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                packageManager.installedPluginsFlow,
                packageManager.observeAllChatPluginConfigs()
            ) { entities, configs ->
                entities to configs
            }.collect { (entities, configs) ->
                val items = buildUiItems(entities, configs)
                _uiState.update { it.copy(plugins = items, chatConfigs = configs) }
            }
        }
        viewModelScope.launch {
            container.pluginSessionManager.observeActiveSessions().collect { sessions ->
                _uiState.update { it.copy(activeSessions = sessions) }
            }
        }
        viewModelScope.launch {
            container.pluginErrorLogRepository.observeRecentLogs(60).collect { logs ->
                _uiState.update { it.copy(errorLogs = logs) }
            }
        }
        viewModelScope.launch {
            packageManager.ensureAllOfficialPluginsInstalled()
        }
    }

    private suspend fun buildUiItems(
        entities: List<InstalledPluginEntity>,
        configs: List<ChatPluginConfigEntity>? = null
    ): List<PluginUiItem> {
        val enabledRoomCountByPlugin = configs
            ?.asSequence()
            ?.filter { it.isEnabled }
            ?.groupingBy { it.pluginId }
            ?.eachCount()
        return entities.map { entity ->
            val roomCount = enabledRoomCountByPlugin?.get(entity.pluginId)
                ?: if (enabledRoomCountByPlugin != null) {
                    0
                } else {
                    runCatching {
                        packageManager.getChatConfigsForPlugin(entity.pluginId).count { it.isEnabled }
                    }.getOrDefault(0)
                }
            val effCaps = runCatching {
                container.pluginPermissionManager.getEffectiveCapabilities(
                    entity,
                    PeykPluginConstants.PERSONAL_SCOPE_KEY
                )
            }.getOrDefault(emptySet())
            PluginUiItem(
                entity = entity,
                storageRecordCount = runCatching { storageRepository.countRecords(entity.pluginId) }.getOrDefault(0),
                storageSizeBytes = runCatching { storageRepository.storageSizeBytes(entity.pluginId) }.getOrDefault(0L),
                activeRoomCount = roomCount,
                effectiveCapabilities = effCaps
            )
        }
    }

    fun inspectPackageUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
            val result = packageManager.inspectArchiveFromUri(uri)
            result.fold(
                onSuccess = { preview ->
                    _uiState.update { current ->
                        current.pendingPreview?.let { packageManager.discardPendingPreview(it) }
                        current.copy(isBusy = false, pendingPreview = preview)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = error.message ?: "خطا در بررسی بسته افزونه."
                        )
                    }
                }
            )
        }
    }

    fun confirmPendingInstall(selectedCapabilities: Set<PluginCapability>) {
        var previewToInstall: PendingPluginPreview? = null
        _uiState.update { current ->
            if (current.isBusy || current.pendingPreview == null) {
                current
            } else {
                previewToInstall = current.pendingPreview
                current.copy(isBusy = true, pendingPreview = null)
            }
        }
        val preview = previewToInstall ?: return
        viewModelScope.launch {
            val result = packageManager.installFromArchiveFile(
                archiveFile = preview.archiveFile,
                installedFromBundledOfficial = false,
                selectedCapabilities = selectedCapabilities
            )
            packageManager.discardPendingPreview(preview)
            result.fold(
                onSuccess = { installed ->
                    refreshStorageMetrics()
                    val msg = if (installed.isUpdate) {
                        "افزونه «${installed.plugin.name}» به‌روزرسانی شد (${installed.preservedStorageRecords} رکورد قبلی حفظ شد)."
                    } else {
                        "افزونه «${installed.plugin.name}» با موفقیت نصب شد."
                    }
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = msg) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = error.message ?: "نصب افزونه ناموفق بود."
                        )
                    }
                }
            )
        }
    }

    fun dismissPendingPreview() {
        val preview = _uiState.value.pendingPreview ?: return
        packageManager.discardPendingPreview(preview)
        _uiState.update { it.copy(pendingPreview = null) }
    }

    fun togglePluginEnabled(pluginId: String, enabled: Boolean) {
        viewModelScope.launch {
            packageManager.setPluginEnabled(pluginId, enabled)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            feedbackMessage = if (enabled) "افزونه فعال شد." else "افزونه غیرفعال شد."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(feedbackMessage = err.message ?: "تغییر وضعیت ناموفق بود.") }
                }
        }
    }

    fun toggleCapabilityPermission(plugin: InstalledPluginEntity, cap: PluginCapability, allow: Boolean) {
        viewModelScope.launch {
            if (allow) {
                container.pluginPermissionManager.grantCapabilityInScope(
                    plugin,
                    PeykPluginConstants.PERSONAL_SCOPE_KEY,
                    cap
                )
            } else {
                container.pluginPermissionManager.revokeCapabilityInScope(
                    plugin,
                    PeykPluginConstants.PERSONAL_SCOPE_KEY,
                    cap
                )
            }
            refreshStorageMetrics()
            _uiState.update {
                it.copy(
                    feedbackMessage = if (allow) {
                        "مجوز «${cap.titleFa}» فعال شد."
                    } else {
                        "مجوز «${cap.titleFa}» لغو شد."
                    }
                )
            }
        }
    }

    fun clearAllErrorLogs() {
        viewModelScope.launch {
            container.pluginErrorLogRepository.clearAll()
            _uiState.update { it.copy(feedbackMessage = "گزارش خطاها پاک شد.") }
        }
    }

    fun uninstallPlugin(pluginId: String, deletePrivateData: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = packageManager.uninstallPlugin(pluginId, deletePrivateData)
            result.fold(
                onSuccess = {
                    val msg = if (deletePrivateData) {
                        "افزونه و تمام اطلاعات اختصاصی آن حذف شد."
                    } else {
                        "افزونه حذف شد؛ داده‌های اختصاصی آن برای نصب مجدد نگهداری شدند."
                    }
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = msg) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = error.message ?: "حذف افزونه ناموفق بود."
                        )
                    }
                }
            )
        }
    }

    fun shareInstalledPlugin(plugin: InstalledPluginEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = packageManager.prepareShareableArchive(plugin.pluginId)
            _uiState.update { it.copy(isBusy = false) }
            result.fold(
                onSuccess = { archiveFile ->
                    launchShareIntent(archiveFile, "اشتراک‌گذاری افزونه ${plugin.name}")
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(feedbackMessage = error.message ?: "آماده‌سازی فایل خروجی افزونه ناموفق بود.")
                    }
                }
            )
        }
    }

    fun shareStarterTemplate() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = packageManager.prepareStarterTemplateArchive()
            _uiState.update { it.copy(isBusy = false) }
            result.fold(
                onSuccess = { archiveFile ->
                    launchShareIntent(archiveFile, "قالب نمونه افزونه پیک (.peykplugin)")
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(feedbackMessage = error.message ?: "آماده‌سازی قالب نمونه ناموفق بود.")
                    }
                }
            )
        }
    }

    fun ensureOfficialPlugin() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = packageManager.ensureAllOfficialPluginsInstalled()
            result.fold(
                onSuccess = {
                    refreshStorageMetrics()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = "افزونه‌های رسمی پیک (مدیریت ساختمان و خودرویار پیک) آماده اجرا هستند."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = error.message ?: "بارگذاری افزونه‌های رسمی ناموفق بود."
                        )
                    }
                }
            )
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun refreshStorageMetrics() {
        viewModelScope.launch {
            val entities = packageManager.getAllPlugins()
            _uiState.update { it.copy(plugins = buildUiItems(entities)) }
        }
    }

    private fun launchShareIntent(file: java.io.File, title: String) {
        val context = container.appContext
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = PeykPluginConstants.PLUGIN_PACKAGE_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
            .onFailure {
                _uiState.update { state ->
                    state.copy(feedbackMessage = "برنامه‌ای برای اشتراک‌گذاری فایل پیدا نشد.")
                }
            }
    }

    override fun onCleared() {
        _uiState.value.pendingPreview?.let { packageManager.discardPendingPreview(it) }
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PluginsViewModel(container) as T
        }
    }
}
