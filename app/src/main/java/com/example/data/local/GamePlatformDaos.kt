package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameStorageDao {
    @Query("SELECT * FROM game_storage WHERE gameId = :gameId AND `key` = :key LIMIT 1")
    suspend fun getValue(gameId: String, key: String): GameStorageEntity?

    @Query("SELECT `key` FROM game_storage WHERE gameId = :gameId ORDER BY `key` ASC")
    suspend fun getKeys(gameId: String): List<String>

    @Query("SELECT COUNT(*) FROM game_storage WHERE gameId = :gameId")
    suspend fun countKeys(gameId: String): Int

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(valueJson AS BLOB))), 0) FROM game_storage WHERE gameId = :gameId")
    suspend fun sumBytesForGame(gameId: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: GameStorageEntity)

    @Query("DELETE FROM game_storage WHERE gameId = :gameId AND `key` = :key")
    suspend fun deleteKey(gameId: String, key: String)

    @Query("DELETE FROM game_storage WHERE gameId = :gameId")
    suspend fun clearForGame(gameId: String)

    @Query("DELETE FROM game_storage")
    suspend fun clearAll()
}

@Dao
interface GameStatsDao {
    @Query("SELECT * FROM game_stats WHERE gameId = :gameId LIMIT 1")
    suspend fun getStats(gameId: String): GameStatsEntity?

    @Query("SELECT * FROM game_stats WHERE gameId = :gameId LIMIT 1")
    fun observeStats(gameId: String): Flow<GameStatsEntity?>

    @Query("SELECT * FROM game_stats ORDER BY lastPlayedAt DESC")
    fun observeAllStats(): Flow<List<GameStatsEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: GameStatsEntity)

    @Query("DELETE FROM game_stats WHERE gameId = :gameId")
    suspend fun deleteForGame(gameId: String)

    @Query("DELETE FROM game_stats")
    suspend fun clearAll()
}
