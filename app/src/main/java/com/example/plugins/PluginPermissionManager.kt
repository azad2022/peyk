package com.example.plugins

import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PluginScopeGrantDao
import com.example.data.local.PluginScopeGrantEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.ConcurrentHashMap

/**
 * Controls and enforces plugin capability permissions, scoped grants (`personal` vs `chat:<id>`),
 * user revocations, and the 3-tier trust model.
 * Official status is determined strictly by host bundled verification, never by manifest self-claim.
 */
class PluginPermissionManager(
    initialTrustedOfficialChecksums: Map<String, String> = emptyMap(),
    private val scopeGrantDao: PluginScopeGrantDao? = null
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

    fun observeScopeGrants(pluginId: String): Flow<List<PluginScopeGrantEntity>> =
        scopeGrantDao?.observeGrantsForPlugin(pluginId) ?: flowOf(emptyList())

    suspend fun getScopeGrants(pluginId: String): List<PluginScopeGrantEntity> =
        scopeGrantDao?.getGrantsForPlugin(pluginId).orEmpty()

    suspend fun setScopeGrant(
        pluginId: String,
        scopeKey: String,
        grantedCapabilities: Set<PluginCapability>,
        isRevoked: Boolean = false
    ) {
        scopeGrantDao?.upsertGrant(
            PluginScopeGrantEntity(
                pluginId = pluginId,
                scopeKey = scopeKey,
                grantedCapabilitiesCsv = toCsv(grantedCapabilities),
                isRevoked = isRevoked,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun revokeCapabilityInScope(
        plugin: InstalledPluginEntity,
        scopeKey: String,
        capability: PluginCapability
    ) {
        val current = getEffectiveCapabilities(plugin, scopeKey).toMutableSet()
        current.remove(capability)
        setScopeGrant(plugin.pluginId, scopeKey, current, isRevoked = false)
    }

    suspend fun grantCapabilityInScope(
        plugin: InstalledPluginEntity,
        scopeKey: String,
        capability: PluginCapability
    ) {
        val declared = parseGrantedCsv(plugin.capabilitiesCsv)
        if (capability !in declared) return
        val current = getEffectiveCapabilities(plugin, scopeKey).toMutableSet()
        current.add(capability)
        setScopeGrant(plugin.pluginId, scopeKey, current, isRevoked = false)
    }

    suspend fun revokeAllInScope(pluginId: String, scopeKey: String) {
        setScopeGrant(pluginId, scopeKey, emptySet(), isRevoked = true)
    }

    suspend fun clearGrantsForPlugin(pluginId: String) {
        scopeGrantDao?.clearGrantsForPlugin(pluginId)
    }

    /**
     * Effective capabilities = declared capabilities intersected with any explicit user scope override.
     * Note: Room admin enablement NEVER expands personal sensitive permissions automatically.
     */
    suspend fun getEffectiveCapabilities(
        plugin: InstalledPluginEntity,
        scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY
    ): Set<PluginCapability> {
        val declared = parseGrantedCsv(plugin.capabilitiesCsv)
        val dao = scopeGrantDao ?: return declared
        val personalOverride = dao.getGrant(plugin.pluginId, PeykPluginConstants.PERSONAL_SCOPE_KEY)
        val scopeOverride = if (scopeKey != PeykPluginConstants.PERSONAL_SCOPE_KEY) {
            dao.getGrant(plugin.pluginId, scopeKey)
        } else null

        var effective = declared
        if (personalOverride != null) {
            effective = if (personalOverride.isRevoked) {
                emptySet()
            } else {
                effective.intersect(parseGrantedCsv(personalOverride.grantedCapabilitiesCsv))
            }
        }
        if (scopeOverride != null) {
            effective = if (scopeOverride.isRevoked) {
                emptySet()
            } else {
                effective.intersect(parseGrantedCsv(scopeOverride.grantedCapabilitiesCsv))
            }
        }
        return effective
    }

    suspend fun hasCapabilityInScope(
        plugin: InstalledPluginEntity,
        required: PluginCapability,
        scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY
    ): Boolean {
        if (!plugin.isEnabled) return false
        return required in getEffectiveCapabilities(plugin, scopeKey)
    }

    suspend fun requireCapabilityInScope(
        plugin: InstalledPluginEntity,
        required: PluginCapability,
        scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY
    ) {
        if (!plugin.isEnabled) {
            throw PluginPermissionException(
                capability = required.id,
                message = "افزونه «${plugin.name}» غیرفعال است."
            )
        }
        if (!hasCapabilityInScope(plugin, required, scopeKey)) {
            throw PluginPermissionException(
                capability = required.id,
                message = "افزونه «${plugin.name}» مجوز «${required.titleFa}» (${required.id}) را در این دامنه ندارد."
            )
        }
    }

    fun hasCapability(plugin: InstalledPluginEntity, required: PluginCapability): Boolean {
        if (!plugin.isEnabled) return false
        val granted = parseGrantedCsv(plugin.capabilitiesCsv)
        return required in granted
    }

    fun requireCapability(plugin: InstalledPluginEntity, required: PluginCapability) {
        if (!plugin.isEnabled) {
            throw PluginPermissionException(
                capability = required.id,
                message = "افزونه «${plugin.name}» غیرفعال است."
            )
        }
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

    fun resolveTrustEvaluation(
        manifest: PeykPluginManifest,
        checksumSha256: String,
        installedFromBundledOfficial: Boolean
    ): PluginTrustEvaluation {
        val official = installedFromBundledOfficial || isVerifiedOfficial(manifest.pluginId, checksumSha256)
        return PluginTrustVerifier.evaluate(manifest, checksumSha256, official)
    }
}
