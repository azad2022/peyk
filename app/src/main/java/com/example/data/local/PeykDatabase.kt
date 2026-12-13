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
        MeshKnownPeerEntity::class
    ],
    version = 6,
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

        fun build(context: Context): PeykDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                PeykDatabase::class.java,
                "peyk_offline_db"
            )
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .fallbackToDestructiveMigration(true)
                .build()
        }
    }
}
