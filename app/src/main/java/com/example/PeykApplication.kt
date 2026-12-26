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
import com.example.plugins.PluginErrorLogRepository
import com.example.plugins.PluginEventBus
import com.example.plugins.PluginEventEnvelope
import com.example.plugins.PluginIntentBus
import com.example.plugins.PluginPackageManager
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginSessionManager
import com.example.plugins.PluginStandardEventTypes
import com.example.plugins.PluginStorageRepository
import com.example.plugins.PluginTaskScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
        groupBotDao = database.groupBotDao(),
        dismissedRoomDao = database.dismissedRoomDao(),
        chatPluginConfigDao = database.chatPluginConfigDao(),
        pluginSessionDao = database.pluginSessionDao()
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
        soundEngine = soundEngine,
        gameStorageDao = database.gameStorageDao(),
        gameStatsDao = database.gameStatsDao()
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

    // --- Peyk Plugin Engine v2 ---
    val pluginErrorLogRepository = PluginErrorLogRepository(
        dao = database.pluginErrorLogDao()
    )
    val pluginStorageRepository = PluginStorageRepository(
        dao = database.pluginStorageDao()
    )
    val pluginPermissionManager = PluginPermissionManager(
        scopeGrantDao = database.pluginScopeGrantDao()
    )
    val pluginEventBus = PluginEventBus()
    val pluginIntentBus = PluginIntentBus()
    val pluginTaskScheduler = PluginTaskScheduler(
        dao = database.pluginTaskDao(),
        errorLogRepository = pluginErrorLogRepository,
        onTaskScheduled = { task ->
            com.example.plugins.PluginLocalAlarmHelper.schedule(application, task)
        },
        onTaskCancelled = { taskId ->
            com.example.plugins.PluginLocalAlarmHelper.cancel(application, taskId)
        }
    )
    @Volatile
    private var cachedLocalDisplayName: String = "کاربر پیک"

    fun updateCachedDisplayName(name: String) {
        if (name.isNotBlank()) cachedLocalDisplayName = name
    }

    var sessionEventDispatcher: ((eventType: String, chatId: String?, payloadJson: String) -> Unit)? = null
    lateinit var pluginPackageManager: PluginPackageManager

    val pluginSessionManager = PluginSessionManager(
        sessionDao = database.pluginSessionDao(),
        pendingActionDao = database.pluginPendingActionDao(),
        errorLogRepository = pluginErrorLogRepository,
        localPeerIdProvider = { transportEngine.localDeviceId },
        localDisplayNameProvider = { cachedLocalDisplayName },
        sendPacket = { packet -> transportEngine.sendPacket(packet) },
        sendDirectPacket = { targetPeerId, packet ->
            transportEngine.sendDirectPacketOnly(targetPeerId, packet)
        },
        onSessionEvent = { eventType, chatId, session ->
            val payload = buildJsonObject {
                put("sessionId", session.sessionId)
                put("pluginId", session.pluginId)
                put("title", session.title)
                put("status", session.status)
                put("stateVersion", session.stateVersion)
            }.toString()
            sessionEventDispatcher?.invoke(eventType, chatId.takeIf { it.isNotBlank() }, payload)
        },
        isRoomDismissed = { chatId -> chatRepository.isRoomDismissed(chatId) },
        canUsePluginInSession = { pluginId, chatId ->
            runCatching {
                val plugin = pluginPackageManager.getPluginById(pluginId)
                    ?: throw IllegalStateException("افزونه این جلسه نصب نیست.")
                if (!plugin.isEnabled) {
                    throw IllegalStateException("افزونه «${plugin.name}» غیرفعال است.")
                }
                val sessionCfg = runCatching {
                    kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                        .decodeFromString(com.example.plugins.PluginSessionConfig.serializer(), plugin.sessionConfigJson)
                }.getOrNull()
                if (sessionCfg != null && !sessionCfg.supported) {
                    throw IllegalStateException("این افزونه از جلسات مشارکتی پشتیبانی نمی‌کند.")
                }
                if (chatId.isNotBlank()) {
                    val chat = chatRepository.getChat(chatId)
                    val isRoom = chat?.chatType == com.example.data.local.ChatType.GROUP ||
                        chat?.chatType == com.example.data.local.ChatType.CHANNEL
                    if (isRoom && !pluginPackageManager.isPluginEnabledInChat(chatId, pluginId)) {
                        throw IllegalStateException("این افزونه در این گروه/کانال فعال نشده است.")
                    }
                }
                val scopeKey = if (chatId.isNotBlank()) {
                    com.example.plugins.PeykPluginConstants.chatScopeKey(chatId)
                } else {
                    com.example.plugins.PeykPluginConstants.PERSONAL_SCOPE_KEY
                }
                pluginPermissionManager.requireCapabilityInScope(
                    plugin,
                    com.example.plugins.PluginCapability.SESSION_COLLABORATE,
                    scopeKey
                )
            }
        }
    )
    init {
        pluginPackageManager = PluginPackageManager(
            context = application,
            installedPluginDao = database.installedPluginDao(),
            storageRepository = pluginStorageRepository,
            permissionManager = pluginPermissionManager,
            chatPluginConfigDao = database.chatPluginConfigDao(),
            errorLogRepository = pluginErrorLogRepository,
            taskScheduler = pluginTaskScheduler,
            eventBus = pluginEventBus,
            sessionDao = database.pluginSessionDao(),
            sessionManager = pluginSessionManager,
            intentBus = pluginIntentBus
        )
        pluginIntentBus.deliveryValidator = { sourcePluginId, targetPluginId, kind ->
            runCatching {
                val src = pluginPackageManager.getPluginById(sourcePluginId)
                    ?: throw IllegalStateException("افزونه مبدأ نصب نیست.")
                if (!src.isEnabled) throw IllegalStateException("افزونه مبدأ غیرفعال است.")
                pluginPermissionManager.requireCapabilityInScope(
                    src,
                    com.example.plugins.PluginCapability.INTENTS_SEND,
                    com.example.plugins.PeykPluginConstants.PERSONAL_SCOPE_KEY
                )
                if (!targetPluginId.isNullOrBlank()) {
                    val dst = pluginPackageManager.getPluginById(targetPluginId)
                        ?: throw IllegalStateException("افزونه مقصد نصب نیست.")
                    if (!dst.isEnabled) throw IllegalStateException("افزونه مقصد غیرفعال است.")
                    pluginPermissionManager.requireCapabilityInScope(
                        dst,
                        com.example.plugins.PluginCapability.INTENTS_RECEIVE,
                        com.example.plugins.PeykPluginConstants.PERSONAL_SCOPE_KEY
                    )
                    val contributions = runCatching {
                        kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                            .decodeFromString(com.example.plugins.PluginContributions.serializer(), dst.contributionsJson)
                    }.getOrNull()
                    if (contributions != null && contributions.intentKinds.isNotEmpty() && kind !in contributions.intentKinds) {
                        throw IllegalStateException("افزونه مقصد نوع داده «$kind» را نمی‌پذیرد.")
                    }
                }
            }
        }
    }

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

        // Wire independent Peyk Plugin Engine v2 session & event hooks
        container.sessionEventDispatcher = { eventType, chatId, payloadJson ->
            appScope.launch {
                dispatchPluginEvent(eventType = eventType, chatId = chatId, payloadJson = payloadJson)
            }
        }
        container.transportEngine.onPluginSessionPacket = { senderPeerId, packet ->
            appScope.launch {
                container.pluginSessionManager.handleIncomingPacket(senderPeerId, packet)
            }
        }
        container.transportEngine.onChatPluginConfigSync = { senderPeerId, packet ->
            container.pluginPackageManager.applyRemoteChatPluginConfig(
                chatId = packet.chatId,
                pluginId = packet.pluginId,
                isEnabled = packet.isEnabled,
                configVersion = packet.configVersion,
                updatedByPeerId = senderPeerId,
                updatedAt = packet.updatedAt
            )
        }
        container.transportEngine.getChatPluginConfigsForSync = { chatId ->
            container.pluginPackageManager.getChatConfigsForChat(chatId)
        }
        container.transportEngine.onPluginMessageEvent = { eventType, chatId, message ->
            appScope.launch {
                dispatchPluginEvent(
                    eventType = eventType,
                    chatId = chatId,
                    payloadJson = buildJsonObject {
                        put("messageId", message.id)
                        put("senderId", message.senderId)
                        put("senderName", message.senderName)
                        put("type", message.type.name)
                        put("timestamp", message.timestamp)
                    }.toString()
                )
            }
        }
        container.transportEngine.onPluginMemberEvent = { chatId, memberId, memberName, joined ->
            appScope.launch {
                val type = if (joined) {
                    PluginStandardEventTypes.CHAT_MEMBER_JOINED
                } else {
                    PluginStandardEventTypes.CHAT_MEMBER_LEFT
                }
                dispatchPluginEvent(
                    eventType = type,
                    chatId = chatId,
                    payloadJson = buildJsonObject {
                        put("memberId", memberId)
                        put("memberName", memberName)
                    }.toString()
                )
            }
        }
        container.transportEngine.onPluginPeerEvent = { peerId, peerName, connected ->
            appScope.launch {
                val type = if (connected) {
                    PluginStandardEventTypes.PEER_CONNECTED
                } else {
                    PluginStandardEventTypes.PEER_DISCONNECTED
                }
                dispatchPluginEvent(
                    eventType = type,
                    chatId = null,
                    payloadJson = buildJsonObject {
                        put("peerId", peerId)
                        put("peerName", peerName)
                    }.toString()
                )
            }
        }

        container.wifiDirectManager.initialize()

        appScope.launch {
            container.prefsRepository.settingsFlow.collect { s ->
                container.updateCachedDisplayName(s.displayName)
            }
        }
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
                    container.pluginSessionManager.requestReconnectResync()
                    container.pluginTaskScheduler.processDueTasks(
                        isPluginActive = { pid ->
                            container.pluginPackageManager.getPluginById(pid)?.isEnabled == true
                        }
                    ) { task ->
                        runCatching {
                            val plugin = container.pluginPackageManager.getPluginById(task.pluginId)
                                ?: return@runCatching Unit
                            if (!plugin.isEnabled) return@runCatching Unit
                            if (task.kind == "reminder") {
                                val mgr = androidx.core.app.NotificationManagerCompat.from(this@PeykApplication)
                                if (mgr.areNotificationsEnabled()) {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                        val nm = getSystemService(android.app.NotificationManager::class.java)
                                        nm.createNotificationChannel(
                                            android.app.NotificationChannel(
                                                "peyk_plugin_notifications",
                                                "اعلان افزونه‌های پیک",
                                                android.app.NotificationManager.IMPORTANCE_DEFAULT
                                            )
                                        )
                                    }
                                    val notif = androidx.core.app.NotificationCompat.Builder(this@PeykApplication, "peyk_plugin_notifications")
                                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                                        .setContentTitle("یادآور: ${plugin.name}")
                                        .setContentText(task.dedupKey.ifBlank { "وظیفه زمان‌بندی‌شده آماده است." })
                                        .setAutoCancel(true)
                                        .build()
                                    mgr.notify(task.taskId.hashCode(), notif)
                                }
                            }
                            dispatchPluginEvent(
                                eventType = PluginStandardEventTypes.PEER_CONNECTED,
                                chatId = task.chatId.takeIf { it.isNotBlank() },
                                payloadJson = buildJsonObject {
                                    put("taskId", task.taskId)
                                    put("kind", task.kind)
                                    put("payload", task.payloadJson)
                                }.toString()
                            )
                        }
                    }
                    dispatchPluginEvent(
                        eventType = PluginStandardEventTypes.PEER_CONNECTED,
                        chatId = null,
                        payloadJson = buildJsonObject {
                            put("peerId", conn.peerId.orEmpty())
                            put("peerName", conn.peerName.orEmpty())
                        }.toString()
                    )
                } else if (wasConnected && !conn.isSocketConnected) {
                    dispatchPluginEvent(
                        eventType = PluginStandardEventTypes.PEER_DISCONNECTED,
                        chatId = null,
                        payloadJson = buildJsonObject {
                            put("peerId", conn.peerId.orEmpty())
                        }.toString()
                    )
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

    private suspend fun dispatchPluginEvent(
        eventType: String,
        chatId: String?,
        payloadJson: String
    ) {
        val plugins = runCatching { container.pluginPackageManager.getAllPlugins() }.getOrDefault(emptyList())
        val enabledInChat = if (!chatId.isNullOrBlank()) {
            container.pluginPackageManager.getEnabledPluginIdsForChat(chatId)
        } else null
        for (plugin in plugins) {
            if (!plugin.isEnabled) continue
            if (enabledInChat != null && plugin.pluginId !in enabledInChat) continue
            val subs = container.pluginEventBus.decodeSubscriptions(plugin.eventSubscriptionsJson)
            if (eventType !in subs) continue
            val scopeKey = if (!chatId.isNullOrBlank()) {
                com.example.plugins.PeykPluginConstants.chatScopeKey(chatId)
            } else {
                com.example.plugins.PeykPluginConstants.PERSONAL_SCOPE_KEY
            }
            val allowed = container.pluginPermissionManager.hasCapabilityInScope(
                plugin,
                com.example.plugins.PluginCapability.EVENTS_SUBSCRIBE,
                scopeKey
            )
            if (!allowed) continue
            container.pluginEventBus.publishToPlugin(
                pluginId = plugin.pluginId,
                subscribedEvents = subs,
                allowedChatId = chatId,
                envelope = PluginEventEnvelope(
                    eventType = eventType,
                    chatId = chatId,
                    payloadJson = payloadJson
                )
            )
        }
    }
}
