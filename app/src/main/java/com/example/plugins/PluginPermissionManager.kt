package com.example.plugins

import com.example.data.local.InstalledPluginEntity

import java.util.concurrent.ConcurrentHashMap

/**
 * Controls and enforces plugin capability permissions and trust status.
 * Official status is determined strictly by the host installer (bundled asset verification),
 * never by a self-declared field in `manifest.json`.
 */
class PluginPermissionManager(
    initialTrustedOfficialChecksums: Map<String, String> = emptyMap()
) {
    private val trustedOfficialChecksums = ConcurrentHashMap<String, String>(initialTrustedOfficialChecksums)

    fun registerOfficialChecksum(pluginId: String, checksumSha256: String) {
        if (pluginId.isNotBlank() && checksumSha256.isNotBlank()) {
            trustedOfficialChecksums[pluginId] = checksumSha256.lowercase()
        }
    }

    companion object {
        fun parseAndValidateCapabilities(rawCapabilities: List<String>): List<PluginCapability> {
            val result = linkedSetOf<PluginCapability>()
            for (raw in rawCapabilities) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) continue
                val cap = PluginCapability.fromId(trimmed)
                    ?: throw PluginSecurityException(
                        "مجوز ناشناخته یا غیرمجاز در manifest.json: «$trimmed». مجوزهای مجاز: ${
                            PluginCapability.allIds.sorted().joinToString(", ")
                        }"
                    )
                result.add(cap)
            }
            return result.toList()
        }

        fun parseGrantedCsv(csv: String): Set<PluginCapability> {
            if (csv.isBlank()) return emptySet()
            return csv.split(',')
                .mapNotNull { PluginCapability.fromId(it) }
                .toSet()
        }

        fun toCsv(capabilities: Collection<PluginCapability>): String =
            capabilities.joinToString(",") { it.id }
    }

    fun hasCapability(plugin: InstalledPluginEntity, required: PluginCapability): Boolean {
        val granted = parseGrantedCsv(plugin.capabilitiesCsv)
        return required in granted
    }

    fun requireCapability(plugin: InstalledPluginEntity, required: PluginCapability) {
        if (!hasCapability(plugin, required)) {
            throw PluginPermissionException(
                capability = required.id,
                message = "افزونه «${plugin.name}» مجوز «${required.titleFa}» (${required.id}) را ندارد."
            )
        }
    }

    fun isVerifiedOfficial(pluginId: String, checksumSha256: String): Boolean {
        val expected = trustedOfficialChecksums[pluginId] ?: return false
        return expected.equals(checksumSha256, ignoreCase = true)
    }

    fun resolveTrustFlags(
        pluginId: String,
        checksumSha256: String,
        installedFromBundledOfficial: Boolean
    ): Pair<Boolean, Boolean> {
        val official = installedFromBundledOfficial || isVerifiedOfficial(pluginId, checksumSha256)
        return Pair(official, official)
    }
}
