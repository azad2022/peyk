package com.example.plugins

import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PluginScopeGrantDao
import com.example.data.local.PluginScopeGrantEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.ConcurrentHashMap

/**
 * Controls and enforces explicit capability permissions, independent scoped grants
 * (`personal` ceiling vs `chat:<id>` scope), immediate revocation, non-escalating upgrades,
 * and the 3-tier trust model.
 *
 * Security invariants:
 * - Manifest `capabilities` represents the *requested* ceiling, NOT auto-granted permissions.
 * - Fail-closed: if no explicit `personal` grant row exists, effective capabilities are EMPTY.
 * - Enabling a plugin in a group/channel NEVER expands personal permissions.
 * - Upgrades NEVER silently grant newly added capabilities.
 */
class PluginPermissionManager(
    initialTrustedOfficialChecksums: Map<String, String> = emptyMap(),
    private val scopeGrantDao: PluginScopeGrantDao? = null
) {
    private val trustedOfficialChecksums = ConcurrentHashMap<String, String>(initialTrustedOfficialChecksums)
    private val inMemoryGrants = ConcurrentHashMap<Pair<String, String>, PluginScopeGrantEntity>()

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

        /**
         * Default pre-selected capabilities for a fresh third-party install preview:
         * non-sensitive capabilities only. Sensitive capabilities ALWAYS require explicit user consent.
         */
        fun defaultSuggestedCapabilities(requested: Collection<PluginCapability>): Set<PluginCapability> =
            requested.filterNot { it.isSensitive }.toSet()
    }

    fun observeScopeGrants(pluginId: String): Flow<List<PluginScopeGrantEntity>> =
        scopeGrantDao?.observeGrantsForPlugin(pluginId) ?: flowOf(
            inMemoryGrants.entries.filter { it.key.first == pluginId }.map { it.value }
        )

    suspend fun getScopeGrants(pluginId: String): List<PluginScopeGrantEntity> =
        scopeGrantDao?.getGrantsForPlugin(pluginId)
            ?: inMemoryGrants.entries.filter { it.key.first == pluginId }.map { it.value }

    private suspend fun readGrant(pluginId: String, scopeKey: String): PluginScopeGrantEntity? =
        scopeGrantDao?.getGrant(pluginId, scopeKey) ?: inMemoryGrants[pluginId to scopeKey]

    suspend fun setScopeGrant(
        pluginId: String,
        scopeKey: String,
        grantedCapabilities: Set<PluginCapability>,
        isRevoked: Boolean = false
    ) {
        val entity = PluginScopeGrantEntity(
            pluginId = pluginId,
            scopeKey = scopeKey,
            grantedCapabilitiesCsv = toCsv(grantedCapabilities),
            isRevoked = isRevoked,
            updatedAt = System.currentTimeMillis()
        )
        inMemoryGrants[pluginId to scopeKey] = entity
        scopeGrantDao?.upsertGrant(entity)
    }

    /**
     * Persists explicit user-chosen permissions during install or upgrade.
     * - Fresh install: strictly grants only `selectedCapabilities ∩ requestedCapabilities`.
     * - Upgrade: never silently expands permissions beyond previous grants unless explicitly
     *   approved in `explicitlyAddedOnUpgrade`.
     */
    suspend fun recordInstallOrUpgradeGrants(
        pluginId: String,
        requestedCapabilities: Collection<PluginCapability>,
        isUpdate: Boolean,
        selectedCapabilities: Set<PluginCapability>?,
        grantAllForBundledOfficial: Boolean = false
    ): Set<PluginCapability> {
        val requestedSet = requestedCapabilities.toSet()
        val existingPersonal = readGrant(pluginId, PeykPluginConstants.PERSONAL_SCOPE_KEY)

        val finalGrants: Set<PluginCapability> = when {
            grantAllForBundledOfficial -> requestedSet
            !isUpdate -> {
                // Fresh install: grant strictly what the user selected (or non-sensitive only if null)
                (selectedCapabilities ?: defaultSuggestedCapabilities(requestedSet))
                    .intersect(requestedSet)
            }
            existingPersonal == null -> {
                // Upgrade with no prior explicit record: fail-closed to selected or non-sensitive
                (selectedCapabilities ?: defaultSuggestedCapabilities(requestedSet))
                    .intersect(requestedSet)
            }
            existingPersonal.isRevoked -> {
                if (selectedCapabilities != null) selectedCapabilities.intersect(requestedSet) else emptySet()
            }
            else -> {
                val previousGranted = parseGrantedCsv(existingPersonal.grantedCapabilitiesCsv)
                if (selectedCapabilities != null) {
                    // User reviewed checkboxes during update; grant exactly their selection capped by manifest
                    selectedCapabilities.intersect(requestedSet)
                } else {
                    // Non-interactive upgrade: NEVER escalate — intersect with previously granted set
                    previousGranted.intersect(requestedSet)
                }
            }
        }

        setScopeGrant(
            pluginId = pluginId,
            scopeKey = PeykPluginConstants.PERSONAL_SCOPE_KEY,
            grantedCapabilities = finalGrants,
            isRevoked = false
        )
        return finalGrants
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
        if (scopeKey != PeykPluginConstants.PERSONAL_SCOPE_KEY) {
            // A chat scope grant can NEVER exceed the user's personal approval ceiling
            val personal = readGrant(plugin.pluginId, PeykPluginConstants.PERSONAL_SCOPE_KEY) ?: return
            if (personal.isRevoked) return
            val personalSet = parseGrantedCsv(personal.grantedCapabilitiesCsv)
            if (capability !in personalSet) return
        }
        val current = getEffectiveCapabilities(plugin, scopeKey).toMutableSet()
        current.add(capability)
        setScopeGrant(plugin.pluginId, scopeKey, current, isRevoked = false)
    }

    suspend fun revokeAllInScope(pluginId: String, scopeKey: String) {
        setScopeGrant(pluginId, scopeKey, emptySet(), isRevoked = true)
    }

    suspend fun clearGrantsForPlugin(pluginId: String) {
        inMemoryGrants.keys.removeAll { it.first == pluginId }
        scopeGrantDao?.clearGrantsForPlugin(pluginId)
    }

    /**
     * Effective capabilities = declared ceiling ∩ explicit personal grant ∩ optional chat scope grant.
     * Fails CLOSED (returns empty set) if no explicit `personal` grant row exists.
     */
    suspend fun getEffectiveCapabilities(
        plugin: InstalledPluginEntity,
        scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY
    ): Set<PluginCapability> {
        val declared = parseGrantedCsv(plugin.capabilitiesCsv)
        val personalGrant = readGrant(plugin.pluginId, PeykPluginConstants.PERSONAL_SCOPE_KEY)
            ?: return emptySet()
        if (personalGrant.isRevoked) return emptySet()

        var effective = declared.intersect(parseGrantedCsv(personalGrant.grantedCapabilitiesCsv))
        if (scopeKey != PeykPluginConstants.PERSONAL_SCOPE_KEY) {
            val scopeGrant = readGrant(plugin.pluginId, scopeKey)
            if (scopeGrant != null) {
                effective = if (scopeGrant.isRevoked) {
                    emptySet()
                } else {
                    effective.intersect(parseGrantedCsv(scopeGrant.grantedCapabilitiesCsv))
                }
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

    /**
     * Synchronous check routed through explicit cached personal grant (never bypasses revocation!).
     * Prefer [hasCapabilityInScope] in suspending contexts.
     */
    fun hasCapability(plugin: InstalledPluginEntity, required: PluginCapability): Boolean {
        if (!plugin.isEnabled) return false
        val personal = inMemoryGrants[plugin.pluginId to PeykPluginConstants.PERSONAL_SCOPE_KEY]
            ?: return false
        if (personal.isRevoked) return false
        val declared = parseGrantedCsv(plugin.capabilitiesCsv)
        return required in declared && required in parseGrantedCsv(personal.grantedCapabilitiesCsv)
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
        archiveChecksumSha256: String,
        canonicalSigningDigestSha256: String,
        installedFromBundledOfficial: Boolean
    ): PluginTrustEvaluation {
        val official = installedFromBundledOfficial || isVerifiedOfficial(manifest.pluginId, archiveChecksumSha256)
        return PluginTrustVerifier.evaluate(manifest, canonicalSigningDigestSha256, official)
    }
}
