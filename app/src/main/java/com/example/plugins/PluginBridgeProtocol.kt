package com.example.plugins

import com.example.data.local.InstalledPluginEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Host-side bridge delegate for interactive native capabilities that require Android UI launchers.
 * Every call is already capability-checked before invoking these hooks.
 */
interface PluginHostCapabilityDelegate {
    suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement
    suspend fun importFile(mimeTypes: List<String>): JsonElement
    suspend fun pickImage(): JsonElement
    suspend fun closePlugin()
    fun getEnvironment(): PluginRuntimeEnvironment
}

/**
 * Structured JSON RPC dispatcher for the public `window.PeykPlugin` API.
 * Strictly checks granted capabilities via [PluginPermissionManager] before executing any action.
 */
class PluginBridgeDispatcher(
    private val plugin: InstalledPluginEntity,
    private val permissionManager: PluginPermissionManager,
    private val storageRepository: PluginStorageRepository,
    private val hostDelegate: PluginHostCapabilityDelegate
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun handleRequest(rawMessage: String): String {
        val requestId: String
        val method: String
        val params: JsonObject

        try {
            val root = json.parseToJsonElement(rawMessage).jsonObject
            requestId = root["id"]?.jsonPrimitive?.contentOrNull
                ?: return errorJson("unknown", "INVALID_REQUEST", "شناسه درخواست نامعتبر است.")
            method = root["method"]?.jsonPrimitive?.contentOrNull
                ?: return errorJson(requestId, "INVALID_REQUEST", "نام متد نامعتبر است.")
            params = root["params"]?.jsonObject ?: JsonObject(emptyMap())
        } catch (e: Exception) {
            return errorJson("unknown", "INVALID_JSON", "درخواست JSON نامعتبر است.")
        }

        return try {
            val result: JsonElement = dispatchMethod(method, params)
            buildJsonObject {
                put("id", requestId)
                put("ok", true)
                put("result", result)
            }.toString()
        } catch (e: PluginPermissionException) {
            errorJson(requestId, "PERMISSION_DENIED", e.message ?: "دسترسی مجاز نیست.")
        } catch (e: IllegalArgumentException) {
            errorJson(requestId, "INVALID_ARGUMENT", e.message ?: "پارامتر نامعتبر است.")
        } catch (e: Exception) {
            errorJson(requestId, "RUNTIME_ERROR", e.message ?: "خطای داخلی در اجرای عملیات افزونه.")
        }
    }

    private suspend fun dispatchMethod(method: String, params: JsonObject): JsonElement {
        return when (method) {
            "getInfo" -> {
                val info = PluginPublicInfo(
                    pluginId = plugin.pluginId,
                    name = plugin.name,
                    description = plugin.description,
                    version = plugin.version,
                    author = plugin.author,
                    apiVersion = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
                    minPeykApiVersion = plugin.minPeykApiVersion,
                    schemaVersion = plugin.schemaVersion,
                    runtime = plugin.runtime,
                    capabilities = PluginPermissionManager.parseGrantedCsv(plugin.capabilitiesCsv)
                        .map { it.id },
                    isOfficial = plugin.isOfficial,
                    isTrusted = plugin.isTrusted
                )
                json.encodeToJsonElement(PluginPublicInfo.serializer(), info)
            }

            "getEnvironment" -> {
                json.encodeToJsonElement(
                    PluginRuntimeEnvironment.serializer(),
                    hostDelegate.getEnvironment()
                )
            }

            "storage.get" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val recordId = params.requireString("recordId")
                val record = storageRepository.getRecord(plugin.pluginId, collection, recordId)
                storageRepository.recordToJson(record)
            }

            "storage.list" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val records = storageRepository.listCollection(plugin.pluginId, collection)
                storageRepository.recordListToJson(records)
            }

            "storage.collections" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collections = storageRepository.listCollections(plugin.pluginId)
                buildJsonArray { collections.forEach { add(JsonPrimitive(it)) } }
            }

            "storage.set" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val recordId = params.requireString("recordId")
                val payload = params["payload"] ?: JsonNull
                val record = storageRepository.setRecord(plugin.pluginId, collection, recordId, payload)
                storageRepository.recordToJson(record)
            }

            "storage.delete" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val recordId = params.requireString("recordId")
                storageRepository.deleteRecord(plugin.pluginId, collection, recordId)
                buildJsonObject { put("deleted", true) }
            }

            "storage.clearCollection" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                storageRepository.clearCollection(plugin.pluginId, collection)
                buildJsonObject { put("cleared", true) }
            }

            "storage.clearAll" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                storageRepository.clearPluginData(plugin.pluginId)
                buildJsonObject { put("cleared", true) }
            }

            "storage.batch" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val upserts = params["upserts"]?.jsonArray?.map { el ->
                    val obj = el.jsonObject
                    PluginBatchUpsertItem(
                        collection = obj.requireString("collection"),
                        recordId = obj.requireString("recordId"),
                        payload = obj["payload"] ?: JsonNull
                    )
                } ?: emptyList()
                val deletes = params["deletes"]?.jsonArray?.map { el ->
                    val obj = el.jsonObject
                    PluginBatchDeleteItem(
                        collection = obj.requireString("collection"),
                        recordId = obj.requireString("recordId")
                    )
                } ?: emptyList()
                val clears = params["clearCollections"]?.jsonArray?.map {
                    it.jsonPrimitive.content
                } ?: emptyList()
                storageRepository.applyBatch(
                    plugin.pluginId,
                    PluginBatchRequest(
                        upserts = upserts,
                        deletes = deletes,
                        clearCollections = clears
                    )
                )
                buildJsonObject {
                    put("applied", true)
                    put("upserts", upserts.size)
                    put("deletes", deletes.size)
                }
            }

            "storage.exportBackup" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val raw = storageRepository.exportBackupJson(plugin.pluginId)
                buildJsonObject {
                    put("json", raw)
                }
            }

            "storage.importBackup" -> {
                permissionManager.requireCapability(plugin, PluginCapability.STORAGE_PRIVATE)
                val rawJson = params.requireString("json")
                val importedCount = storageRepository.importBackupJson(plugin.pluginId, rawJson)
                buildJsonObject {
                    put("imported", true)
                    put("count", importedCount)
                }
            }

            "files.export" -> {
                permissionManager.requireCapability(plugin, PluginCapability.FILES_EXPORT)
                val fileName = params.requireString("fileName")
                val rawMime = params["mimeType"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val mimeType = if (safeMimeRegex.matches(rawMime)) rawMime else "text/plain"
                val content = params.requireString("content")
                require(content.toByteArray(Charsets.UTF_8).size <= 15 * 1024 * 1024) {
                    "حجم فایل خروجی بیش از حد مجاز است."
                }
                hostDelegate.exportFile(sanitizeSuggestedName(fileName), mimeType, content)
            }

            "files.import" -> {
                permissionManager.requireCapability(plugin, PluginCapability.FILES_IMPORT)
                val mimeTypes = params["mimeTypes"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.ifEmpty { listOf("application/json", "text/plain", "text/csv", "*/*") }
                    ?: listOf("application/json", "text/plain", "text/csv", "*/*")
                hostDelegate.importFile(mimeTypes)
            }

            "media.pick" -> {
                permissionManager.requireCapability(plugin, PluginCapability.MEDIA_PICK)
                hostDelegate.pickImage()
            }

            "lifecycle.close" -> {
                hostDelegate.closePlugin()
                buildJsonObject { put("closing", true) }
            }

            else -> throw IllegalArgumentException("متد «$method» در API نسخه ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION} پیک وجود ندارد.")
        }
    }

    private fun JsonObject.requireString(key: String): String {
        val value = this[key]?.jsonPrimitive?.contentOrNull
        require(!value.isNullOrEmpty()) { "فیلد الزامی «$key» ارسال نشده است." }
        return value
    }

    private val safeMimeRegex = Regex("^[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+$")

    private fun sanitizeSuggestedName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
            .trim()
            .trimStart('.', '_')
        return cleaned.ifEmpty { "peyk_export.txt" }.take(80)
    }

    private fun errorJson(id: String, code: String, message: String): String =
        buildJsonObject {
            put("id", id)
            put("ok", false)
            put(
                "error",
                buildJsonObject {
                    put("code", code)
                    put("message", message)
                }
            )
        }.toString()
}

/**
 * Serves the official, minimal `window.PeykPlugin` JavaScript SDK script over `WebViewAssetLoader`.
 * Communicates strictly through the origin-restricted `WebMessageListener` (`__peykNativeBridge`).
 * No `@JavascriptInterface`, no `eval`, no external network APIs.
 */
object PeykPluginSdkScript {
    const val CSP_POLICY =
        "default-src 'none'; " +
            "script-src 'self'; " +
            "style-src 'self' 'unsafe-inline'; " +
            "img-src 'self' data: blob:; " +
            "font-src 'self'; " +
            "connect-src 'none'; " +
            "frame-src 'none'; " +
            "child-src 'none'; " +
            "object-src 'none'; " +
            "media-src 'none'; " +
            "base-uri 'none'; " +
            "form-action 'none';"

    val JS_SOURCE: String = """
        (function () {
          'use strict';
          if (window.PeykPlugin) return;

          var nativeBridge = window.${PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME};
          var pending = new Map();
          var counter = 0;

          if (nativeBridge && typeof nativeBridge.addEventListener === 'function') {
            nativeBridge.addEventListener('message', function (event) {
              var raw = event && event.data;
              if (typeof raw !== 'string') return;
              var msg;
              try {
                msg = JSON.parse(raw);
              } catch (_) {
                return;
              }
              if (!msg || !msg.id) return;
              var entry = pending.get(msg.id);
              if (!entry) return;
              pending.delete(msg.id);
              clearTimeout(entry.timer);
              if (msg.ok) {
                entry.resolve(msg.result);
              } else {
                var errObj = msg.error || {};
                var err = new Error(errObj.message || 'Plugin API error');
                err.code = errObj.code || 'RUNTIME_ERROR';
                entry.reject(err);
              }
            });
          }

          function invoke(method, params, timeoutMs) {
            return new Promise(function (resolve, reject) {
              if (!nativeBridge || typeof nativeBridge.postMessage !== 'function') {
                var unavail = new Error('پل ارتباطی امن پیک در این WebView در دسترس نیست.');
                unavail.code = 'BRIDGE_UNAVAILABLE';
                reject(unavail);
                return;
              }
              counter += 1;
              var id = 'req_' + counter + '_' + Date.now();
              var wait = typeof timeoutMs === 'number' ? timeoutMs : 30000;
              var timer = setTimeout(function () {
                if (pending.has(id)) {
                  pending.delete(id);
                  var timeoutErr = new Error('زمان پاسخ‌گویی به درخواست پایان یافت: ' + method);
                  timeoutErr.code = 'TIMEOUT';
                  reject(timeoutErr);
                }
              }, wait);
              pending.set(id, { resolve: resolve, reject: reject, timer: timer });
              try {
                nativeBridge.postMessage(JSON.stringify({
                  id: id,
                  method: method,
                  params: params || {}
                }));
              } catch (e) {
                pending.delete(id);
                clearTimeout(timer);
                reject(e);
              }
            });
          }

          var api = {
            apiVersion: ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION},
            getInfo: function () { return invoke('getInfo'); },
            getEnvironment: function () { return invoke('getEnvironment'); },
            storage: {
              get: function (collection, recordId) {
                return invoke('storage.get', { collection: collection, recordId: recordId });
              },
              list: function (collection) {
                return invoke('storage.list', { collection: collection });
              },
              collections: function () {
                return invoke('storage.collections');
              },
              set: function (collection, recordId, payload) {
                return invoke('storage.set', {
                  collection: collection,
                  recordId: recordId,
                  payload: payload
                });
              },
              delete: function (collection, recordId) {
                return invoke('storage.delete', { collection: collection, recordId: recordId });
              },
              clearCollection: function (collection) {
                return invoke('storage.clearCollection', { collection: collection });
              },
              clearAll: function () {
                return invoke('storage.clearAll');
              },
              batch: function (operations) {
                return invoke('storage.batch', operations || {});
              },
              exportBackup: function () {
                return invoke('storage.exportBackup');
              },
              importBackup: function (jsonString) {
                return invoke('storage.importBackup', { json: jsonString });
              }
            },
            files: {
              exportText: function (fileName, content, mimeType) {
                return invoke('files.export', {
                  fileName: fileName,
                  content: content,
                  mimeType: mimeType || 'text/plain'
                }, 120000);
              },
              importText: function (mimeTypes) {
                return invoke('files.import', {
                  mimeTypes: mimeTypes || ['application/json', 'text/plain', 'text/csv']
                }, 120000);
              }
            },
            media: {
              pickImage: function () {
                return invoke('media.pick', {}, 120000);
              }
            },
            lifecycle: {
              close: function () {
                return invoke('lifecycle.close');
              }
            }
          };

          Object.freeze(api.storage);
          Object.freeze(api.files);
          Object.freeze(api.media);
          Object.freeze(api.lifecycle);
          Object.freeze(api);

          Object.defineProperty(window, 'PeykPlugin', {
            value: api,
            writable: false,
            configurable: false,
            enumerable: true
          });
        })();
    """.trimIndent()
}
