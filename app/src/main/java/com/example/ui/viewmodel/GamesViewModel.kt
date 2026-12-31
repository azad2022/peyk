package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.InstalledGameEntity
import com.example.games.ActiveGameSession
import com.example.games.BUNDLED_PEYK_MENSCH_ID
import com.example.games.BUNDLED_PEYK_MENSCH_VERSION
import com.example.games.BUNDLED_PEYK_RACING_ID
import com.example.games.BUNDLED_PEYK_RACING_VERSION
import com.example.games.BUILT_IN_CHESS_ID
import com.example.games.BUILT_IN_CHUZAN_ID
import com.example.games.BUILT_IN_TICTACTOE_ID
import com.example.games.STARTER_SAMPLE_GAME_ID
import com.example.games.STARTER_SAMPLE_GAME_VERSION
import com.example.p2p.ActivePeerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class GameLaunchMode {
    MULTIPLAYER_P2P,
    LOCAL_TWO_PLAYER,
    VS_BOT
}

data class GamesHubUiState(
    val installedGames: List<InstalledGameEntity> = emptyList(),
    val connection: ActivePeerConnection = ActivePeerConnection(),
    val activeSession: ActiveGameSession? = null,
    val isImporting: Boolean = false,
    val feedbackMessage: String? = null
)

class GamesViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val feedbackMessage = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            val existingSample = container.gamePackageManager.getGame(STARTER_SAMPLE_GAME_ID)
            if (existingSample != null && existingSample.version != STARTER_SAMPLE_GAME_VERSION) {
                container.gamePackageManager.installStarterExampleGame()
            }
            ensureBundledPeykRacingInstalled()
            ensureBundledPeykMenschInstalled()
        }
    }

    private suspend fun ensureBundledPeykRacingInstalled(): InstalledGameEntity? {
        val existing = container.gamePackageManager.getGame(BUNDLED_PEYK_RACING_ID)
        val entryExists = existing != null && File(existing.extractDir, existing.entryPoint).exists()
        if (existing != null && existing.version == BUNDLED_PEYK_RACING_VERSION && entryExists) {
            return existing
        }
        return container.gamePackageManager.installBundledPeykRacingGame().getOrNull()
    }

    private suspend fun ensureBundledPeykMenschInstalled(): InstalledGameEntity? {
        val existing = container.gamePackageManager.getGame(BUNDLED_PEYK_MENSCH_ID)
        val entryExists = existing != null && File(existing.extractDir, existing.entryPoint).exists()
        if (existing != null && existing.version == BUNDLED_PEYK_MENSCH_VERSION && entryExists) {
            return existing
        }
        return container.gamePackageManager.installBundledPeykMenschGame().getOrNull()
    }

    val uiState: StateFlow<GamesHubUiState> = combine(
        container.gamePackageManager.observeAllGames(),
        container.transportEngine.connection,
        container.gameSessionManager.activeSession,
        isImporting,
        feedbackMessage
    ) { games, conn, activeSess, importing, feedback ->
        GamesHubUiState(
            installedGames = games,
            connection = conn,
            activeSession = activeSess,
            isImporting = importing,
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GamesHubUiState()
    )

    fun importPackage(uri: Uri) {
        viewModelScope.launch {
            isImporting.value = true
            val result = container.gamePackageManager.installFromUri(uri)
            isImporting.value = false
            feedbackMessage.value = result.fold(
                onSuccess = { "بازی «${it.title}» با موفقیت نصب شد!" },
                onFailure = { "خطا در نصب بسته بازی: ${it.message ?: "فرمت نامعتبر"}" }
            )
        }
    }

    fun installSampleGame() {
        viewModelScope.launch {
            isImporting.value = true
            val result = container.gamePackageManager.installStarterExampleGame()
            isImporting.value = false
            feedbackMessage.value = result.fold(
                onSuccess = { "بازی نمونه «${it.title}» نصب شد و آماده اجراست." },
                onFailure = { "خطا در نصب بازی نمونه: ${it.message}" }
            )
        }
    }

    fun shareSampleTemplatePackage() {
        viewModelScope.launch {
            val result = container.gamePackageManager.exportStarterExamplePackage()
            result.onSuccess { file ->
                container.chatRepository.shareFileWithSystem(
                    filePath = file.absolutePath,
                    mimeType = com.example.games.GAME_PACKAGE_MIME
                )
            }.onFailure {
                feedbackMessage.value = "امکان ساخت فایل الگو وجود ندارد: ${it.message}"
            }
        }
    }

    fun shareInstalledGame(game: InstalledGameEntity) {
        val archive = File(game.packagePath)
        if (!archive.exists()) {
            feedbackMessage.value = "فایل آرشیو بازی روی حافظه پیدا نشد."
            return
        }
        container.chatRepository.shareFileWithSystem(
            filePath = archive.absolutePath,
            mimeType = com.example.games.GAME_PACKAGE_MIME
        )
    }

    fun uninstallGame(gameId: String) {
        viewModelScope.launch {
            container.gamePackageManager.uninstallGame(gameId)
            feedbackMessage.value = "بازی حذف شد."
        }
    }

    fun launchBuiltInChess(
        mode: GameLaunchMode,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val session = when (mode) {
                GameLaunchMode.MULTIPLAYER_P2P -> {
                    if (!container.transportEngine.connection.value.isSocketConnected) {
                        feedbackMessage.value = "ابتدا از تب «دستگاه‌های نزدیک» به یک گوشی متصل شوید یا حالت ربات/دونفره محلی را انتخاب کنید."
                        return@launch
                    }
                    container.gameSessionManager.hostMultiplayerSession(
                        gameId = BUILT_IN_CHESS_ID,
                        gameTitle = "شطرنج سه‌بعدی",
                        isBuiltIn = true,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        chatId = chatId.orEmpty()
                    )
                }
                GameLaunchMode.LOCAL_TWO_PLAYER -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_CHESS_ID,
                        gameTitle = "شطرنج سه‌بعدی",
                        isBuiltIn = true,
                        isBotMode = false,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        localPlayerCount = 2
                    )
                }
                GameLaunchMode.VS_BOT -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_CHESS_ID,
                        gameTitle = "شطرنج سه‌بعدی",
                        isBuiltIn = true,
                        isBotMode = true,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        localPlayerCount = 2
                    )
                }
            }
            onSessionReady(session.sessionId)
        }
    }

    fun launchBuiltInTicTacToe(
        mode: GameLaunchMode,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val session = when (mode) {
                GameLaunchMode.MULTIPLAYER_P2P -> {
                    if (!container.transportEngine.connection.value.isSocketConnected) {
                        feedbackMessage.value = "ابتدا از تب «دستگاه‌های نزدیک» به یک گوشی متصل شوید یا حالت دونفره محلی/ربات را انتخاب کنید."
                        return@launch
                    }
                    container.gameSessionManager.hostMultiplayerSession(
                        gameId = BUILT_IN_TICTACTOE_ID,
                        gameTitle = "دوز حرفه‌ای",
                        isBuiltIn = true,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        chatId = chatId.orEmpty()
                    )
                }
                GameLaunchMode.LOCAL_TWO_PLAYER -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_TICTACTOE_ID,
                        gameTitle = "دوز حرفه‌ای",
                        isBuiltIn = true,
                        isBotMode = false,
                        minPlayers = 2,
                        maxPlayers = 2
                    )
                }
                GameLaunchMode.VS_BOT -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_TICTACTOE_ID,
                        gameTitle = "دوز حرفه‌ای",
                        isBuiltIn = true,
                        isBotMode = true,
                        minPlayers = 1,
                        maxPlayers = 2
                    )
                }
            }
            onSessionReady(session.sessionId)
        }
    }

    fun launchBuiltInChuzan(
        mode: GameLaunchMode,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val session = when (mode) {
                GameLaunchMode.MULTIPLAYER_P2P -> {
                    if (!container.transportEngine.connection.value.isSocketConnected) {
                        feedbackMessage.value = "ابتدا از تب «دستگاه‌های نزدیک» به یک گوشی متصل شوید یا حالت ربات/دونفره محلی را انتخاب کنید."
                        return@launch
                    }
                    container.gameSessionManager.hostMultiplayerSession(
                        gameId = BUILT_IN_CHUZAN_ID,
                        gameTitle = "چوزان",
                        isBuiltIn = true,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        chatId = chatId.orEmpty()
                    )
                }
                GameLaunchMode.LOCAL_TWO_PLAYER -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_CHUZAN_ID,
                        gameTitle = "چوزان",
                        isBuiltIn = true,
                        isBotMode = false,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        localPlayerCount = 2
                    )
                }
                GameLaunchMode.VS_BOT -> {
                    container.gameSessionManager.startLocalSession(
                        gameId = BUILT_IN_CHUZAN_ID,
                        gameTitle = "چوزان",
                        isBuiltIn = true,
                        isBotMode = true,
                        syncMode = "turn_based",
                        minPlayers = 2,
                        maxPlayers = 2,
                        localPlayerCount = 2
                    )
                }
            }
            onSessionReady(session.sessionId)
        }
    }

    fun launchBundledPeykRacing(
        multiplayer: Boolean,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            if (multiplayer && !container.transportEngine.connection.value.isSocketConnected) {
                feedbackMessage.value = "ابتدا از تب «دستگاه‌های نزدیک» به یک گوشی متصل شوید یا حالت تک‌نفره آفلاین / گاراژ را اجرا کنید."
                return@launch
            }
            isImporting.value = true
            val installed = ensureBundledPeykRacingInstalled()
            isImporting.value = false
            if (installed == null) {
                feedbackMessage.value = "خطا در آماده‌سازی بسته بازی پیک ریسینگ."
                return@launch
            }
            launchCustomGame(installed, multiplayer, chatId, onSessionReady)
        }
    }

    fun launchBundledPeykMensch(
        multiplayer: Boolean,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            if (multiplayer && !container.transportEngine.connection.value.isSocketConnected) {
                feedbackMessage.value = "ابتدا از تب «دستگاه‌های نزدیک» به یک گوشی متصل شوید یا حالت تک‌نفره/چندنفره روی یک گوشی را اجرا کنید."
                return@launch
            }
            isImporting.value = true
            val installed = ensureBundledPeykMenschInstalled()
            isImporting.value = false
            if (installed == null) {
                feedbackMessage.value = "خطا در آماده‌سازی بسته بازی منچ سه‌بعدی."
                return@launch
            }
            launchCustomGame(installed, multiplayer, chatId, onSessionReady)
        }
    }

    fun launchCustomGame(
        game: InstalledGameEntity,
        multiplayer: Boolean,
        chatId: String?,
        onSessionReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val session = if (multiplayer) {
                if (!container.transportEngine.connection.value.isSocketConnected) {
                    feedbackMessage.value = "برای بازی چندنفره آنلاین، ابتدا از طریق Wi-Fi Direct متصل شوید."
                    return@launch
                }
                container.gameSessionManager.hostMultiplayerSession(
                    gameId = game.gameId,
                    gameTitle = game.title,
                    isBuiltIn = false,
                    syncMode = game.syncMode,
                    minPlayers = game.minPlayers,
                    maxPlayers = game.maxPlayers,
                    chatId = chatId.orEmpty(),
                    installedGame = game
                )
            } else {
                container.gameSessionManager.startLocalSession(
                    gameId = game.gameId,
                    gameTitle = game.title,
                    isBuiltIn = false,
                    isBotMode = false,
                    syncMode = game.syncMode,
                    minPlayers = game.minPlayers,
                    maxPlayers = game.maxPlayers,
                    installedGame = game
                )
            }
            onSessionReady(session.sessionId)
        }
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = GamesViewModel(container) as T
    }
}
