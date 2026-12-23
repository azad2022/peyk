package com.example.plugins

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PluginLifecyclePhase {
    IDLE,
    LOADING,
    RUNNING,
    PAUSED,
    ERROR,
    UNSUPPORTED_WEBVIEW,
    STOPPED
}

data class PluginLifecycleState(
    val pluginId: String? = null,
    val phase: PluginLifecyclePhase = PluginLifecyclePhase.IDLE,
    val errorMessage: String? = null,
    val startedAtMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Tracks lifecycle transitions and error isolation for the active plugin runtime instance.
 */
class PluginLifecycleController {
    private val _state = MutableStateFlow(PluginLifecycleState())
    val state: StateFlow<PluginLifecycleState> = _state.asStateFlow()

    fun beginLoading(pluginId: String) {
        val now = System.currentTimeMillis()
        _state.value = PluginLifecycleState(
            pluginId = pluginId,
            phase = PluginLifecyclePhase.LOADING,
            errorMessage = null,
            startedAtMs = now,
            updatedAtMs = now
        )
    }

    fun markRunning(pluginId: String) {
        val current = _state.value
        val now = System.currentTimeMillis()
        _state.value = current.copy(
            pluginId = pluginId,
            phase = PluginLifecyclePhase.RUNNING,
            errorMessage = null,
            startedAtMs = if (current.startedAtMs > 0L) current.startedAtMs else now,
            updatedAtMs = now
        )
    }

    fun markPaused() {
        val current = _state.value
        if (current.phase == PluginLifecyclePhase.RUNNING || current.phase == PluginLifecyclePhase.LOADING) {
            _state.value = current.copy(
                phase = PluginLifecyclePhase.PAUSED,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun markResumed() {
        val current = _state.value
        if (current.phase == PluginLifecyclePhase.PAUSED && current.pluginId != null) {
            _state.value = current.copy(
                phase = PluginLifecyclePhase.RUNNING,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun markError(pluginId: String?, message: String) {
        _state.value = PluginLifecycleState(
            pluginId = pluginId ?: _state.value.pluginId,
            phase = PluginLifecyclePhase.ERROR,
            errorMessage = message,
            startedAtMs = _state.value.startedAtMs,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun markUnsupportedWebView(pluginId: String?, message: String) {
        _state.value = PluginLifecycleState(
            pluginId = pluginId ?: _state.value.pluginId,
            phase = PluginLifecyclePhase.UNSUPPORTED_WEBVIEW,
            errorMessage = message,
            startedAtMs = _state.value.startedAtMs,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun markStopped() {
        _state.value = PluginLifecycleState(
            pluginId = _state.value.pluginId,
            phase = PluginLifecyclePhase.STOPPED,
            errorMessage = null,
            startedAtMs = _state.value.startedAtMs,
            updatedAtMs = System.currentTimeMillis()
        )
    }
}
