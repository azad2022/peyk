package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class PeykTypeConverters {
    @TypeConverter
    fun fromChatType(value: ChatType): String = value.name

    @TypeConverter
    fun toChatType(value: String): ChatType =
        runCatching { ChatType.valueOf(value) }.getOrDefault(ChatType.DIRECT)

    @TypeConverter
    fun fromMemberRole(value: MemberRole): String = value.name

    @TypeConverter
    fun toMemberRole(value: String): MemberRole =
        runCatching { MemberRole.valueOf(value) }.getOrDefault(MemberRole.MEMBER)

    @TypeConverter
    fun fromMessageType(value: MessageType): String = value.name

    @TypeConverter
    fun toMessageType(value: String): MessageType =
        runCatching { MessageType.valueOf(value) }.getOrDefault(MessageType.TEXT)

    @TypeConverter
    fun fromMessageStatus(value: MessageStatus): String = value.name

    @TypeConverter
    fun toMessageStatus(value: String): MessageStatus =
        runCatching { MessageStatus.valueOf(value) }.getOrDefault(MessageStatus.SENT)

    @TypeConverter
    fun fromCallStatus(value: CallStatus): String = value.name

    @TypeConverter
    fun toCallStatus(value: String): CallStatus =
        runCatching { CallStatus.valueOf(value) }.getOrDefault(CallStatus.COMPLETED)

    @TypeConverter
    fun fromFileDownloadState(value: FileDownloadState): String = value.name

    @TypeConverter
    fun toFileDownloadState(value: String): FileDownloadState =
        runCatching { FileDownloadState.valueOf(value) }.getOrDefault(FileDownloadState.NONE)
}

@Database(
    entities = [
        PeerChatEntity::class,
        GroupMemberEntity::class,
        MessageEntity::class,
        CallLogEntity::class,
        InstalledGameEntity::class,
        MeshQueuedPacketEntity::class,
        MeshSeenPacketEntity::class,
        MeshKnownPeerEntity::class,
        InstalledBotEntity::class,
        GroupBotEntity::class,
        InstalledPluginEntity::class,
        PluginStorageEntity::class,
        DismissedRoomEntity::class,
        PluginScopeGrantEntity::class,
        ChatPluginConfigEntity::class,
        PluginSessionEntity::class,
        PluginErrorLogEntity::class,
        PluginTaskEntity::class,
        PluginPendingActionEntity::class,
        GameStorageEntity::class,
        GameStatsEntity::class
    ],
    version = 12,
    exportSchema = false
)
@TypeConverters(PeykTypeConverters::class)
abstract class PeykDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun messageDao(): MessageDao
    abstract fun callLogDao(): CallLogDao
    abstract fun installedGameDao(): InstalledGameDao
    abstract fun meshDao(): MeshDao
    abstract fun installedBotDao(): InstalledBotDao
    abstract fun groupBotDao(): GroupBotDao
    abstract fun installedPluginDao(): InstalledPluginDao
    abstract fun pluginStorageDao(): PluginStorageDao
    abstract fun dismissedRoomDao(): DismissedRoomDao
    abstract fun pluginScopeGrantDao(): PluginScopeGrantDao
    abstract fun chatPluginConfigDao(): ChatPluginConfigDao
    abstract fun pluginSessionDao(): PluginSessionDao
    abstract fun pluginPendingActionDao(): PluginPendingActionDao
    abstract fun pluginErrorLogDao(): PluginErrorLogDao
    abstract fun pluginTaskDao(): PluginTaskDao
    abstract fun gameStorageDao(): GameStorageDao
    abstract fun gameStatsDao(): GameStatsDao

    companion object {
        const val SAVED_MESSAGES_ID = "saved_messages"

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installed_games` (
                        `gameId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `minPlayers` INTEGER NOT NULL,
                        `maxPlayers` INTEGER NOT NULL,
                        `syncMode` TEXT NOT NULL,
                        `entryPoint` TEXT NOT NULL,
                        `iconPath` TEXT,
                        `extractDir` TEXT NOT NULL,
                        `packagePath` TEXT NOT NULL,
                        `checksumSha256` TEXT NOT NULL,
                        `installedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`gameId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE messages ADD COLUMN downloadState TEXT NOT NULL DEFAULT 'NONE'"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `mesh_queued_packets` (
                        `packetId` TEXT NOT NULL,
                        `originPeerId` TEXT NOT NULL,
                        `targetPeerId` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `hopCount` INTEGER NOT NULL,
                        `ttl` INTEGER NOT NULL,
                        `pathCsv` TEXT NOT NULL,
                        `isLocalOrigin` INTEGER NOT NULL,
                        `awaitingTargetKey` INTEGER NOT NULL,
                        `pendingPayloadKind` TEXT NOT NULL,
                        `pendingPlainJson` TEXT NOT NULL,
                        `envelopeJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packetId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `mesh_seen_packets` (
                        `packetId` TEXT NOT NULL,
                        `seenAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packetId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `mesh_known_peers` (
                        `peerId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `publicKeyBase64` TEXT NOT NULL,
                        `viaPeerId` TEXT,
                        `hopCount` INTEGER NOT NULL,
                        `lastSeenAt` INTEGER NOT NULL,
                        PRIMARY KEY(`peerId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installed_bots` (
                        `botId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `entryPoint` TEXT NOT NULL,
                        `iconPath` TEXT,
                        `extractDir` TEXT NOT NULL,
                        `packagePath` TEXT NOT NULL,
                        `checksumSha256` TEXT NOT NULL,
                        `requestedPermissionsCsv` TEXT NOT NULL,
                        `commandsJson` TEXT NOT NULL,
                        `triggersJson` TEXT NOT NULL,
                        `installedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`botId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_bots` (
                        `chatId` TEXT NOT NULL,
                        `botId` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `grantedPermissionsCsv` TEXT NOT NULL,
                        `storageJson` TEXT NOT NULL,
                        `lastError` TEXT,
                        `lastRunAt` INTEGER NOT NULL,
                        `runCount` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chatId`, `botId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installed_plugins` (
                        `pluginId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `minPeykApiVersion` INTEGER NOT NULL,
                        `schemaVersion` INTEGER NOT NULL,
                        `runtime` TEXT NOT NULL,
                        `entryPoint` TEXT NOT NULL,
                        `iconPath` TEXT,
                        `extractDir` TEXT NOT NULL,
                        `packagePath` TEXT NOT NULL,
                        `checksumSha256` TEXT NOT NULL,
                        `capabilitiesCsv` TEXT NOT NULL,
                        `isOfficial` INTEGER NOT NULL,
                        `isTrusted` INTEGER NOT NULL,
                        `installedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`pluginId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_storage` (
                        `pluginId` TEXT NOT NULL,
                        `collection` TEXT NOT NULL,
                        `recordId` TEXT NOT NULL,
                        `jsonPayload` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`pluginId`, `collection`, `recordId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `pluginCardJson` TEXT")

                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `trustTier` TEXT NOT NULL DEFAULT 'UNVERIFIED'")
                db.execSQL("UPDATE `installed_plugins` SET `trustTier` = 'OFFICIAL' WHERE `isOfficial` = 1")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `publisherId` TEXT")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `publisherName` TEXT")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `publicKeyBase64` TEXT")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `signatureBase64` TEXT")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `isEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `sdkVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `contributionsJson` TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `eventSubscriptionsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `sessionConfigJson` TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE `installed_plugins` ADD COLUMN `resourceLimitsJson` TEXT NOT NULL DEFAULT '{}'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dismissed_rooms` (
                        `chatId` TEXT NOT NULL,
                        `dismissedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chatId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_scope_grants` (
                        `pluginId` TEXT NOT NULL,
                        `scopeKey` TEXT NOT NULL,
                        `grantedCapabilitiesCsv` TEXT NOT NULL,
                        `isRevoked` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`pluginId`, `scopeKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_plugin_configs` (
                        `chatId` TEXT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `enabledByPeerId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chatId`, `pluginId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_sessions` (
                        `sessionId` TEXT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `hostPeerId` TEXT NOT NULL,
                        `hostName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `stateJson` TEXT NOT NULL,
                        `stateVersion` INTEGER NOT NULL,
                        `lastSeqByPeerJson` TEXT NOT NULL,
                        `participantsJson` TEXT NOT NULL,
                        `resultSummary` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `endedAt` INTEGER,
                        PRIMARY KEY(`sessionId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_error_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `stage` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_tasks` (
                        `taskId` TEXT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `dedupKey` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `scheduledAt` INTEGER NOT NULL,
                        `attempts` INTEGER NOT NULL,
                        `maxAttempts` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`taskId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chat_plugin_configs` ADD COLUMN `configVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `plugin_sessions` ADD COLUMN `maxParticipants` INTEGER NOT NULL DEFAULT 32")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plugin_pending_actions` (
                        `sessionId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `senderPeerId` TEXT NOT NULL,
                        `senderName` TEXT NOT NULL,
                        `seq` INTEGER NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`sessionId`, `actionId`)
                    )
                    """.trimIndent()
                )
                // Preserve existing installed plugins' personal grants during transition to explicit-grant model
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `plugin_scope_grants` (`pluginId`, `scopeKey`, `grantedCapabilitiesCsv`, `isRevoked`, `updatedAt`)
                    SELECT `pluginId`, 'personal', `capabilitiesCsv`, 0, `updatedAt` FROM `installed_plugins`
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `renderer` TEXT NOT NULL DEFAULT 'canvas2d'")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `orientation` TEXT NOT NULL DEFAULT 'any'")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `fullscreen` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `keepScreenOn` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `supportsPrivateState` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `targetFps` INTEGER NOT NULL DEFAULT 60")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `trustTier` TEXT NOT NULL DEFAULT 'UNVERIFIED'")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `publisherId` TEXT")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `publicKeyBase64` TEXT")
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `signatureBase64` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `game_storage` (
                        `gameId` TEXT NOT NULL,
                        `key` TEXT NOT NULL,
                        `valueJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`gameId`, `key`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `game_stats` (
                        `gameId` TEXT NOT NULL,
                        `playedCount` INTEGER NOT NULL,
                        `winCount` INTEGER NOT NULL,
                        `lossCount` INTEGER NOT NULL,
                        `drawCount` INTEGER NOT NULL,
                        `bestScore` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER NOT NULL,
                        `lastWinnerName` TEXT NOT NULL,
                        PRIMARY KEY(`gameId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `installed_games` ADD COLUMN `capabilitiesCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun build(context: Context): PeykDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                PeykDatabase::class.java,
                "peyk_offline_db"
            )
                .addMigrations(
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12
                )
                .build()
        }
    }
}
