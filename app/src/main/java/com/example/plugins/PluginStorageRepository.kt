package com.example.plugins

import com.example.data.local.PluginStorageDao
import com.example.data.local.PluginStorageEntity
import com.example.data.local.PluginStorageKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

@Serializable
data class PluginStorageRecordDto(
    val collection: String,
    val recordId: String,
    val payload: JsonElement,
    val updatedAt: Long
)

@Serializable
data class PluginBatchUpsertItem(
    val collection: String,
    val recordId: String,
    val payload: JsonElement
)

@Serializable
data class PluginBatchDeleteItem(
    val collection: String,
    val recordId: String
)

@Serializable
data class PluginBatchRequest(
    val upserts: List<PluginBatchUpsertItem> = emptyList(),
    val deletes: List<PluginBatchDeleteItem> = emptyList(),
    val clearCollections: List<String> = emptyList()
)

@Serializable
data class PluginBackupEnvelope(
    val format: String = "peyk-plugin-backup",
    val formatVersion: Int = 1,
    val pluginId: String,
    val exportedAt: Long,
    val recordCount: Int,
    val records: List<PluginStorageRecordDto>
)

/**
 * Isolated per-plugin key/collection storage backed by Room `plugin_storage`.
 * Every query and write is strictly scoped to the verified [pluginId].
 * No raw SQL or DAO access is ever exposed to plugin code.
 */
class PluginStorageRepository(
    private val dao: PluginStorageDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val identifierRegex = Regex("^[a-zA-Z0-9._:-]{1,128}$")

    fun validatePluginId(pluginId: String): String {
        val clean = pluginId.trim()
        require(
            clean.isNotEmpty() &&
                clean.length <= 64 &&
                identifierRegex.matches(clean)
        ) {
            "شناسه افزونه نامعتبر است."
        }
        return clean
    }

    private fun validateCollection(collection: String): String {
        val clean = collection.trim()
        require(
            clean.isNotEmpty() &&
                clean.length <= PeykPluginConstants.MAX_COLLECTION_LENGTH &&
                identifierRegex.matches(clean)
        ) {
            "نام مجموعه (collection) نامعتبر است."
        }
        return clean
    }

    private fun validateRecordId(recordId: String): String {
        val clean = recordId.trim()
        require(
            clean.isNotEmpty() &&
                clean.length <= PeykPluginConstants.MAX_RECORD_ID_LENGTH &&
                identifierRegex.matches(clean)
        ) {
            "شناسه رکورد (recordId) نامعتبر است."
        }
        return clean
    }

    private fun encodeAndValidatePayload(payload: JsonElement): String {
        val encoded = json.encodeToString(JsonElement.serializer(), payload)
        val size = encoded.toByteArray(Charsets.UTF_8).size
        require(size <= PeykPluginConstants.MAX_RECORD_PAYLOAD_BYTES) {
            "حجم رکورد بیش از سقف مجاز است."
        }
        return encoded
    }

    suspend fun getRecord(
        pluginId: String,
        collection: String,
        recordId: String
    ): PluginStorageRecordDto? = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val col = validateCollection(collection)
        val rid = validateRecordId(recordId)
        dao.getRecord(pid, col, rid)?.toDto()
    }

    suspend fun listCollection(
        pluginId: String,
        collection: String
    ): List<PluginStorageRecordDto> = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val col = validateCollection(collection)
        dao.listCollection(pid, col).map { it.toDto() }
    }

    suspend fun listCollections(pluginId: String): List<String> = withContext(Dispatchers.IO) {
        dao.listCollections(validatePluginId(pluginId))
    }

    suspend fun setRecord(
        pluginId: String,
        collection: String,
        recordId: String,
        payload: JsonElement,
        nowMs: Long = System.currentTimeMillis()
    ): PluginStorageRecordDto = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val col = validateCollection(collection)
        val rid = validateRecordId(recordId)
        val encoded = encodeAndValidatePayload(payload)

        val existing = dao.getRecord(pid, col, rid)
        val currentBytes = dao.sumPayloadBytesForPlugin(pid)
        val existingBytes = existing?.jsonPayload?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
        val projectedBytes = currentBytes - existingBytes + encoded.toByteArray(Charsets.UTF_8).size
        require(projectedBytes <= PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES) {
            "فضای ذخیره‌سازی افزونه پر شده است (حداکثر ۱۵ مگابایت)."
        }
        if (existing == null) {
            val count = dao.countRecordsForPlugin(pid)
            require(count < PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT) {
                "تعداد رکوردهای افزونه به سقف مجاز رسیده است."
            }
        }

        val entity = PluginStorageEntity(
            pluginId = pid,
            collection = col,
            recordId = rid,
            jsonPayload = encoded,
            updatedAt = nowMs
        )
        dao.upsertRecord(entity)
        entity.toDto()
    }

    suspend fun deleteRecord(
        pluginId: String,
        collection: String,
        recordId: String
    ) = withContext(Dispatchers.IO) {
        dao.deleteRecord(
            validatePluginId(pluginId),
            validateCollection(collection),
            validateRecordId(recordId)
        )
    }

    suspend fun clearCollection(pluginId: String, collection: String) = withContext(Dispatchers.IO) {
        dao.clearCollection(validatePluginId(pluginId), validateCollection(collection))
    }

    suspend fun clearPluginData(pluginId: String) = withContext(Dispatchers.IO) {
        dao.clearPluginStorage(validatePluginId(pluginId))
    }

    suspend fun countRecords(pluginId: String): Int = withContext(Dispatchers.IO) {
        dao.countRecordsForPlugin(validatePluginId(pluginId))
    }

    suspend fun storageSizeBytes(pluginId: String): Long = withContext(Dispatchers.IO) {
        dao.sumPayloadBytesForPlugin(validatePluginId(pluginId))
    }

    /**
     * Atomically applies multiple upserts, deletes, and collection clears inside a Room @Transaction.
     * Essential for financial consistency (e.g., recording a payment + updating charge ledger together).
     */
    suspend fun applyBatch(
        pluginId: String,
        request: PluginBatchRequest,
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val totalOps = request.upserts.size + request.deletes.size + request.clearCollections.size
        require(totalOps <= PeykPluginConstants.MAX_BATCH_OPERATIONS) {
            "تعداد عملیات در یک تراکنش بیش از سقف مجاز (${PeykPluginConstants.MAX_BATCH_OPERATIONS}) است."
        }
        val cleanClears = request.clearCollections.map { validateCollection(it) }.distinct()
        val clearSet = cleanClears.toSet()
        val cleanDeletes = request.deletes.map {
            PluginStorageKey(
                collection = validateCollection(it.collection),
                recordId = validateRecordId(it.recordId)
            )
        }.distinct()
        val deleteSet = cleanDeletes.toSet()

        // Deduplicate upserts for the same key (last write wins) before quota math
        val dedupedUpserts = linkedMapOf<PluginStorageKey, PluginStorageEntity>()
        val encodedSizes = mutableMapOf<PluginStorageKey, Long>()
        for (item in request.upserts) {
            val col = validateCollection(item.collection)
            val rid = validateRecordId(item.recordId)
            val encoded = encodeAndValidatePayload(item.payload)
            val size = encoded.toByteArray(Charsets.UTF_8).size.toLong()
            val key = PluginStorageKey(col, rid)
            dedupedUpserts[key] = PluginStorageEntity(
                pluginId = pid,
                collection = col,
                recordId = rid,
                jsonPayload = encoded,
                updatedAt = nowMs
            )
            encodedSizes[key] = size
        }

        // Compute exact projected byte & record count quotas against existing storage
        val existingRecords = dao.getAllRecordsForPlugin(pid)
        val survivingBytesAndCount = existingRecords.filter { existing ->
            val key = PluginStorageKey(existing.collection, existing.recordId)
            existing.collection !in clearSet &&
                key !in deleteSet &&
                key !in dedupedUpserts
        }
        var projectedBytes = survivingBytesAndCount.sumOf {
            it.jsonPayload.toByteArray(Charsets.UTF_8).size.toLong()
        }
        var projectedCount = survivingBytesAndCount.size
        for (size in encodedSizes.values) {
            projectedBytes += size
            projectedCount += 1
        }

        require(projectedBytes <= PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES) {
            "فضای ذخیره‌سازی افزونه پر شده است (حداکثر ۱۵ مگابایت)."
        }
        require(projectedCount <= PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT) {
            "تعداد رکوردهای افزونه به سقف مجاز (${PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT}) رسیده است."
        }

        dao.applyBatch(
            pluginId = pid,
            upserts = dedupedUpserts.values.toList(),
            deletes = cleanDeletes,
            clearCollections = cleanClears
        )
    }

    suspend fun exportBackupJson(
        pluginId: String,
        nowMs: Long = System.currentTimeMillis()
    ): String = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val records = dao.getAllRecordsForPlugin(pid).map { it.toDto() }
        val envelope = PluginBackupEnvelope(
            pluginId = pid,
            exportedAt = nowMs,
            recordCount = records.size,
            records = records
        )
        json.encodeToString(envelope)
    }

    suspend fun importBackupJson(
        pluginId: String,
        rawBackupJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val pid = validatePluginId(pluginId)
        val cleanJson = rawBackupJson.removePrefix("\uFEFF").trim()
        val envelope = json.decodeFromString(PluginBackupEnvelope.serializer(), cleanJson)
        require(envelope.format == "peyk-plugin-backup") {
            "فرمت فایل پشتیبان نامعتبر است."
        }
        require(envelope.pluginId == pid) {
            "این فایل پشتیبان متعلق به افزونه «${envelope.pluginId}» است و با این افزونه مطابقت ندارد."
        }
        require(envelope.records.size <= PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT) {
            "تعداد رکوردهای پشتیبان بیش از حد مجاز است."
        }
        val deduped = linkedMapOf<PluginStorageKey, PluginStorageEntity>()
        val sizeByKey = mutableMapOf<PluginStorageKey, Long>()
        for (record in envelope.records) {
            val col = validateCollection(record.collection)
            val rid = validateRecordId(record.recordId)
            val encoded = encodeAndValidatePayload(record.payload)
            val key = PluginStorageKey(col, rid)
            deduped[key] = PluginStorageEntity(
                pluginId = pid,
                collection = col,
                recordId = rid,
                jsonPayload = encoded,
                updatedAt = if (record.updatedAt > 0L) record.updatedAt else nowMs
            )
            sizeByKey[key] = encoded.toByteArray(Charsets.UTF_8).size.toLong()
        }
        val totalBytes = sizeByKey.values.sum()
        require(totalBytes <= PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES) {
            "حجم کل داده‌های پشتیبان بیش از سقف مجاز است."
        }
        dao.replaceAllForPlugin(pid, deduped.values.toList())
        deduped.size
    }

    fun recordListToJson(records: List<PluginStorageRecordDto>): JsonElement = buildJsonArray {
        records.forEach { rec ->
            add(
                buildJsonObject {
                    put("collection", rec.collection)
                    put("recordId", rec.recordId)
                    put("payload", rec.payload)
                    put("updatedAt", rec.updatedAt)
                }
            )
        }
    }

    fun recordToJson(record: PluginStorageRecordDto?): JsonElement {
        if (record == null) return kotlinx.serialization.json.JsonNull
        return buildJsonObject {
            put("collection", record.collection)
            put("recordId", record.recordId)
            put("payload", record.payload)
            put("updatedAt", record.updatedAt)
        }
    }

    private fun PluginStorageEntity.toDto(): PluginStorageRecordDto {
        val parsed = runCatching {
            json.parseToJsonElement(jsonPayload)
        }.getOrElse {
            JsonObject(mapOf("_raw" to JsonPrimitive(jsonPayload)))
        }
        return PluginStorageRecordDto(
            collection = collection,
            recordId = recordId,
            payload = parsed,
            updatedAt = updatedAt
        )
    }
}
