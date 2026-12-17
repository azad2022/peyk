package com.example

import android.app.Application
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
        callLogDao = database.callLogDao()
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
        container.wifiDirectManager.initialize()

        appScope.launch {
            container.chatRepository.ensureSavedMessagesExists()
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
