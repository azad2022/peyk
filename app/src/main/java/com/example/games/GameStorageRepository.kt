package com.example.games

import com.example.data.local.GameStatsDao
import com.example.data.local.GameStatsEntity
import com.example.data.local.GameStorageDao
import com.example.data.local.GameStorageEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Quota-enforced, Room-backed persistent KV storage and match statistics repository for Peyk games.
 */
class GameStorageRepository(
    private val storageDao: GameStorageDao? = null,
    private val statsDao: GameStatsDao? = null
) {
    private val mutex = Mutex()
    private val memoryStorage = mutableMapOf<Pair<String, String>, String>()
    private val memoryStats = mutableMapOf<String, GameStatsEntity>()

    suspend fun get(gameId: String, key: String): String? = mutex.withLock {
        val cleanKey = key.trim().take(GameEngineConstants.MAX_STORAGE_KEY_LEN)
        if (cleanKey.isBlank()) return@withLock null
        storageDao?.getValue(gameId, cleanKey)?.valueJson ?: memoryStorage[gameId to cleanKey]
    }

    suspend fun set(gameId: String, key: String, valueJson: String): Result<Unit> = mutex.withLock {
        val cleanKey = key.trim()
        if (cleanKey.isBlank() || cleanKey.length > GameEngineConstants.MAX_STORAGE_KEY_LEN) {
            return@withLock Result.failure(IllegalArgumentException("کلید ذخیره‌سازی نامعتبر است."))
        }
        val valBytes = GameUtf8.byteLength(valueJson)
        if (valBytes > GameEngineConstants.MAX_STORAGE_VALUE_BYTES) {
            return@withLock Result.failure(IllegalArgumentException("حجم هر کلید ذخیره‌سازی بیش از سقف ۶۴KB است."))
        }
        val dao = storageDao
        if (dao != null) {
            val existing = dao.getValue(gameId, cleanKey)
            if (existing == null && dao.countKeys(gameId) >= GameEngineConstants.MAX_STORAGE_KEYS) {
                return@withLock Result.failure(IllegalArgumentException("تعداد کلیدهای ذخیره‌سازی بازی به سقف مجاز رسیده است."))
            }
            val currentBytes = dao.sumBytesForGame(gameId)
            val existingBytes = existing?.valueJson?.let(GameUtf8::byteLength) ?: 0
            if (currentBytes - existingBytes + valBytes > GameEngineConstants.MAX_STORAGE_TOTAL_BYTES) {
                return@withLock Result.failure(IllegalArgumentException("حجم کل حافظه بازی به سقف ۲MB رسیده است."))
            }
            dao.upsert(
                GameStorageEntity(
                    gameId = gameId,
                    key = cleanKey,
                    valueJson = valueJson,
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            val existingVal = memoryStorage[gameId to cleanKey]
            val keysForGame = memoryStorage.keys.count { it.first == gameId }
            if (existingVal == null && keysForGame >= GameEngineConstants.MAX_STORAGE_KEYS) {
                return@withLock Result.failure(IllegalArgumentException("تعداد کلیدهای ذخیره‌سازی بازی به سقف مجاز رسیده است."))
            }
            val currentBytes = memoryStorage.entries
                .filter { it.key.first == gameId }
                .sumOf { GameUtf8.byteLength(it.value).toLong() }
            val existingBytes = existingVal?.let(GameUtf8::byteLength) ?: 0
            if (currentBytes - existingBytes + valBytes > GameEngineConstants.MAX_STORAGE_TOTAL_BYTES) {
                return@withLock Result.failure(IllegalArgumentException("حجم کل حافظه بازی به سقف ۲MB رسیده است."))
            }
            memoryStorage[gameId to cleanKey] = valueJson
        }
        Result.success(Unit)
    }

    suspend fun remove(gameId: String, key: String) = mutex.withLock {
        val cleanKey = key.trim()
        storageDao?.deleteKey(gameId, cleanKey)
        memoryStorage.remove(gameId to cleanKey)
    }

    suspend fun listKeys(gameId: String): List<String> = mutex.withLock {
        storageDao?.getKeys(gameId)
            ?: memoryStorage.keys.filter { it.first == gameId }.map { it.second }.sorted()
    }

    suspend fun clear(gameId: String) = mutex.withLock {
        storageDao?.clearForGame(gameId)
        memoryStorage.keys.removeAll { it.first == gameId }
    }

    suspend fun getStats(gameId: String): GameStatsEntity = mutex.withLock {
        statsDao?.getStats(gameId) ?: memoryStats[gameId] ?: GameStatsEntity(gameId = gameId)
    }

    suspend fun recordMatchResult(
        gameId: String,
        isWin: Boolean,
        isDraw: Boolean,
        myScore: Int?,
        winnerName: String
    ): GameStatsEntity = mutex.withLock {
        val prev = statsDao?.getStats(gameId) ?: memoryStats[gameId] ?: GameStatsEntity(gameId = gameId)
        val updated = prev.copy(
            playedCount = prev.playedCount + 1,
            winCount = prev.winCount + if (isWin) 1 else 0,
            lossCount = prev.lossCount + if (!isWin && !isDraw) 1 else 0,
            drawCount = prev.drawCount + if (isDraw) 1 else 0,
            bestScore = if (myScore != null && myScore > prev.bestScore) myScore else prev.bestScore,
            lastPlayedAt = System.currentTimeMillis(),
            lastWinnerName = winnerName.take(64)
        )
        statsDao?.upsert(updated)
        memoryStats[gameId] = updated
        updated
    }
}
