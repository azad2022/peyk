package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bots.BOT_PACKAGE_MIME
import com.example.bots.BotCommandSpec
import com.example.bots.BotPermission
import com.example.data.local.ChatType
import com.example.data.local.GroupBotEntity
import com.example.data.local.InstalledBotEntity
import com.example.data.local.PeerChatEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class InstalledBotUiItem(
    val entity: InstalledBotEntity,
    val requestedPermissions: List<BotPermission>,
    val commands: List<BotCommandSpec>
)

data class BotsHubUiState(
    val installedBots: List<InstalledBotUiItem> = emptyList(),
    val groups: List<PeerChatEntity> = emptyList(),
    val targetGroup: PeerChatEntity? = null,
    val attachedBotIdsInTargetGroup: Set<String> = emptySet(),
    val targetGroupPermissionsByBotId: Map<String, Set<BotPermission>> = emptyMap(),
    val isImporting: Boolean = false,
    val feedbackMessage: String? = null
)

class BotsViewModel(
    private val targetChatId: String?,
    private val container: AppContainer
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val feedbackMessage = MutableStateFlow<String?>(null)

    private val installedItemsFlow = container.botPackageManager.observeAllBots().map { list ->
        list.map { bot ->
            InstalledBotUiItem(
                entity = bot,
                requestedPermissions = container.botPackageManager.parseRequestedPermissions(bot),
                commands = container.botPackageManager.parseCommands(bot)
            )
        }
    }

    private val groupsFlow = container.chatRepository.allChats.map { chats ->
        chats.filter { it.chatType == ChatType.GROUP }
    }

    private val targetAttachedMapFlow = if (!targetChatId.isNullOrBlank()) {
        container.botPackageManager.observeGroupBots(targetChatId).map { list ->
            list.associate { it.botId to BotPermission.parseCsv(it.grantedPermissionsCsv) }
        }
    } else {
        MutableStateFlow(emptyMap())
    }

    val uiState: StateFlow<BotsHubUiState> = combine(
        installedItemsFlow,
        groupsFlow,
        targetAttachedMapFlow,
        isImporting,
        feedbackMessage
    ) { bots, groups, attachedMap, importing, feedback ->
        BotsHubUiState(
            installedBots = bots,
            groups = groups,
            targetGroup = targetChatId?.let { id -> groups.firstOrNull { it.peerId == id } },
            attachedBotIdsInTargetGroup = attachedMap.keys,
            targetGroupPermissionsByBotId = attachedMap,
            isImporting = importing,
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BotsHubUiState()
    )

    fun importPackage(uri: Uri) {
        viewModelScope.launch {
            isImporting.value = true
            val result = container.botPackageManager.installFromUri(uri)
            isImporting.value = false
            feedbackMessage.value = result.fold(
                onSuccess = { "ربات «${it.name}» با موفقیت نصب شد!" },
                onFailure = { "خطا در نصب بسته ربات: ${it.message ?: "فرمت نامعتبر"}" }
            )
        }
    }

    fun installSampleBot() {
        viewModelScope.launch {
            isImporting.value = true
            val result = container.botPackageManager.installStarterSampleBot()
            isImporting.value = false
            feedbackMessage.value = result.fold(
                onSuccess = { "ربات نمونه «${it.name}» نصب شد و آماده افزودن به گروه‌هاست." },
                onFailure = { "خطا در نصب ربات نمونه: ${it.message}" }
            )
        }
    }

    fun shareSampleTemplatePackage() {
        viewModelScope.launch {
            val result = container.botPackageManager.exportStarterSamplePackage()
            result.onSuccess { file ->
                container.chatRepository.shareFileWithSystem(
                    filePath = file.absolutePath,
                    mimeType = BOT_PACKAGE_MIME
                )
            }.onFailure {
                feedbackMessage.value = "امکان ساخت بسته نمونه ربات وجود ندارد: ${it.message}"
            }
        }
    }

    fun shareInstalledBot(bot: InstalledBotEntity) {
        val archive = File(bot.packagePath)
        if (!archive.exists()) {
            feedbackMessage.value = "فایل آرشیو ربات روی حافظه یافت نشد."
            return
        }
        container.chatRepository.shareFileWithSystem(
            filePath = archive.absolutePath,
            mimeType = BOT_PACKAGE_MIME
        )
    }

    fun attachBotToGroup(
        chatId: String,
        bot: InstalledBotEntity,
        grantedPermissions: Set<BotPermission>
    ) {
        viewModelScope.launch {
            container.botPackageManager.attachBotToGroup(chatId, bot.botId, grantedPermissions)
            val groupName = uiState.value.groups.firstOrNull { it.peerId == chatId }?.displayName ?: "گروه"
            feedbackMessage.value = "ربات «${bot.name}» به «$groupName» اضافه شد."
        }
    }

    fun uninstallBot(botId: String) {
        viewModelScope.launch {
            container.botRuntimeEngine.clearRateLimitState(botId = botId)
            container.botPackageManager.uninstallBot(botId)
            feedbackMessage.value = "ربات حذف شد."
        }
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    class Factory(
        private val targetChatId: String?,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BotsViewModel(targetChatId, container) as T
    }
}

data class AttachedGroupBotUiItem(
    val link: GroupBotEntity,
    val bot: InstalledBotEntity,
    val requestedPermissions: List<BotPermission>,
    val grantedPermissions: Set<BotPermission>,
    val commands: List<BotCommandSpec>
)
