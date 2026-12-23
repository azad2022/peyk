package com.example

import android.app.Application
import com.example.bots.HeadlessWebViewBotEvaluator
import com.example.bots.PeykBotPackageManager
import com.example.bots.PeykBotRuntimeEngine
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.games.GameSessionManager
import com.example.games.PeykGamePackageManager
import com.example.media.CallMediaEngine
import com.example.media.CallSessionManager
import com.example.media.PeykSoundEngine
import com.example.media.VoiceRecorderPlayer
import com.example.p2p.AuthSignalingEvent
import com.example.p2p.P2pTransportEngine
import com.example.p2p.WifiDirectManager
import com.example.plugins.PluginPackageManager
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginStorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val appContext: android.content.Context = application.applicationContext
    val database: PeykDatabase = PeykDatabase.build(application)
    val prefsRepository = UserPreferencesRepository(application)
    val chatRepository = ChatRepository(
        context = application,
        chatDao = database.chatDao(),
        groupMemberDao = database.groupMemberDao(),
        messageDao = database.messageDao(),
        callLogDao = database.callLogDao(),
        groupBotDao = database.groupBotDao()
    )
    val wifiDirectManager = WifiDirectManager(application)
    val transportEngine = P2pTransportEngine(
        context = application,
        chatRepository = chatRepository,
        prefsRepository = prefsRepository,
        wifiDirectManager = wifiDirectManager,
        meshDao = database.meshDao()
    )
    val voiceRecorderPlayer = VoiceRecorderPlayer(application)
    val callMediaEngine = CallMediaEngine(application)
    val soundEngine = PeykSoundEngine(application, prefsRepository)
    val callSessionManager = CallSessionManager(
        context = application,
        transportEngine = transportEngine,
        chatRepository = chatRepository,
        prefsRepository = prefsRepository,
        callMediaEngine = callMediaEngine,
        soundEngine = soundEngine
    )
    val gamePackageManager = PeykGamePackageManager(
        context = application,
        installedGameDao = database.installedGameDao()
    )
    val gameSessionManager = GameSessionManager(
        transportEngine = transportEngine,
        prefsRepository = prefsRepository,
        packageManager = gamePackageManager,
        soundEngine = soundEngine
    )
    val botPackageManager = PeykBotPackageManager(
        context = application,
        installedBotDao = database.installedBotDao(),
        groupBotDao = database.groupBotDao()
    )
    val botRuntimeEngine = PeykBotRuntimeEngine(
        chatRepository = chatRepository,
        packageManager = botPackageManager,
        groupBotDao = database.groupBotDao(),
        evaluator = HeadlessWebViewBotEvaluator(application),
        transportEngineProvider = { transportEngine }
    )
    val pluginStorageRepository = PluginStorageRepository(
        dao = database.pluginStorageDao()
    )
    val pluginPermissionManager = PluginPermissionManager()
    val pluginPackageManager = PluginPackageManager(
        context = application,
        installedPluginDao = database.installedPluginDao(),
        storageRepository = pluginStorageRepository,
        permissionManager = pluginPermissionManager
    )
    val storageManager = com.example.data.repository.PeykStorageManager(
        context = application,
        database = database,
        chatRepository = chatRepository,
        prefsRepository = prefsRepository
    )
}

class PeykApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.transportEngine.onDiagnosticLog = { msg ->
            container.wifiDirectManager.logExternalEvent(msg)
        }
        container.wifiDirectManager.onConnectionRequested = {
            container.soundEngine.playConnectionRequest()
        }
        container.transportEngine.onGroupMessageReceivedForBots = { chatId, msg ->
            container.botRuntimeEngine.onIncomingGroupMessageAsync(chatId, msg)
        }
        container.transportEngine.onGroupMemberChangedForBots = { chatId, memberId, memberName, joined ->
            container.botRuntimeEngine.onMemberEventAsync(
                chatId = chatId,
                targetMemberId = memberId,
                targetMemberName = memberName,
                joined = joined,
                isRemoteEvent = true
            )
        }
        container.transportEngine.onGroupPollVoteForBots = { chatId, messageId, voterId, voterName, optionIndex ->
            container.botRuntimeEngine.onPollVoteAsync(
                chatId = chatId,
                messageId = messageId,
                voterId = voterId,
                voterName = voterName,
                optionIndex = optionIndex,
                isRemoteEvent = true
            )
        }
        container.wifiDirectManager.initialize()

        appScope.launch {
            container.chatRepository.ensureSavedMessagesExists()
        }
        appScope.launch {
            container.pluginPackageManager.ensureOfficialBuildingPluginInstalled()
        }
        appScope.launch {
            var wasConnected = container.transportEngine.connection.value.isSocketConnected
            container.transportEngine.connection.collect { conn ->
                if (!wasConnected && conn.isSocketConnected) {
                    container.soundEngine.playPeerConnected()
                }
                wasConnected = conn.isSocketConnected
            }
        }
        appScope.launch {
            container.transportEngine.authEvents.collect { event ->
                if (event is AuthSignalingEvent.ChallengeReceived) {
                    container.soundEngine.playConnectionRequest()
                }
            }
        }
    }
}
