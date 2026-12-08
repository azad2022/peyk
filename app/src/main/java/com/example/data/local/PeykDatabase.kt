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
}

@Database(
    entities = [
        PeerChatEntity::class,
        GroupMemberEntity::class,
        MessageEntity::class,
        CallLogEntity::class,
        InstalledGameEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(PeykTypeConverters::class)
abstract class PeykDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun messageDao(): MessageDao
    abstract fun callLogDao(): CallLogDao
    abstract fun installedGameDao(): InstalledGameDao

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

        fun build(context: Context): PeykDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                PeykDatabase::class.java,
                "peyk_offline_db"
            )
                .addMigrations(MIGRATION_3_4)
                .fallbackToDestructiveMigration(true)
                .build()
        }
    }
}
