package com.example.overlay

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface OverlayCommandEvent {
    data object EmergencyStopAll : OverlayCommandEvent
    data object OpenVoiceAssistant : OverlayCommandEvent
    data object OpenChatAssistant : OverlayCommandEvent
    data object OpenScreenContext : OverlayCommandEvent
    data object OverlayDisabledByUser : OverlayCommandEvent
}

sealed interface OverlayVisualEffect {
    data class HopAround(val hops: Int = 5) : OverlayVisualEffect
    data class MoveToPoint(val xPx: Float, val yPx: Float, val statusHint: String? = null) : OverlayVisualEffect
    data class MoveToRatio(val xRatio: Float, val yRatio: Float, val statusHint: String? = null) : OverlayVisualEffect
    data class HighlightRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val label: String
    ) : OverlayVisualEffect
    data object ClearHighlight : OverlayVisualEffect
    data class ProjectOnScreen(
        val queryOrUrl: String,
        val title: String? = null,
        val isTextOnly: Boolean = false
    ) : OverlayVisualEffect
    data object ClearProjection : OverlayVisualEffect
}

object OverlayStateBridge {
    private val _isOverlayActive = MutableStateFlow(false)
    val isOverlayActive: StateFlow<Boolean> = _isOverlayActive.asStateFlow()

    private val _statusLabel = MutableStateFlow("Bereit")
    val statusLabel: StateFlow<String> = _statusLabel.asStateFlow()

    private val _lastHighlightedLabel = MutableStateFlow<String?>(null)
    val lastHighlightedLabel: StateFlow<String?> = _lastHighlightedLabel.asStateFlow()

    private val _activeProjectionLabel = MutableStateFlow<String?>(null)
    val activeProjectionLabel: StateFlow<String?> = _activeProjectionLabel.asStateFlow()

    private val _events = MutableSharedFlow<OverlayCommandEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private val _visualEffects = MutableSharedFlow<OverlayVisualEffect>(extraBufferCapacity = 16)
    val visualEffects = _visualEffects.asSharedFlow()

    fun setOverlayActive(active: Boolean) {
        _isOverlayActive.value = active
    }

    fun updateStatus(label: String) {
        _statusLabel.value = label
    }

    fun emitEvent(event: OverlayCommandEvent) {
        _events.tryEmit(event)
    }

    fun emitVisualEffect(effect: OverlayVisualEffect) {
        when (effect) {
            is OverlayVisualEffect.HighlightRect -> _lastHighlightedLabel.value = effect.label
            OverlayVisualEffect.ClearHighlight -> _lastHighlightedLabel.value = null
            is OverlayVisualEffect.ProjectOnScreen -> _activeProjectionLabel.value = effect.title ?: effect.queryOrUrl
            OverlayVisualEffect.ClearProjection -> _activeProjectionLabel.value = null
            else -> Unit
        }
        _visualEffects.tryEmit(effect)
    }
}
