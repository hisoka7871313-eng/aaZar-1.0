package com.example.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class HighlightedScreenMatch(
    val matchedText: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

object AccessibilityBridge {

    private var serviceRef: WeakReference<AaZarAccessibilityService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _currentPackage = MutableStateFlow<String?>(null)
    val currentPackage: StateFlow<String?> = _currentPackage.asStateFlow()

    private val _lastActionFeedback = MutableStateFlow<String?>(null)
    val lastActionFeedback: StateFlow<String?> = _lastActionFeedback.asStateFlow()

    private val _isExecutingAction = MutableStateFlow(false)
    val isExecutingAction: StateFlow<Boolean> = _isExecutingAction.asStateFlow()

    fun attach(service: AaZarAccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
        _lastActionFeedback.value = "Bedienungshilfe verbunden"
    }

    fun detach() {
        serviceRef = null
        _isConnected.value = false
        _isExecutingAction.value = false
    }

    fun updateCurrentPackage(packageName: String?) {
        _currentPackage.value = packageName
    }

    fun setExecuting(executing: Boolean, feedback: String? = null) {
        _isExecutingAction.value = executing
        if (feedback != null) {
            _lastActionFeedback.value = feedback
        }
    }

    fun serviceOrNull(): AaZarAccessibilityService? = serviceRef?.get()

    fun performBack(): Boolean = serviceOrNull()?.performBackAction() ?: false

    fun performHome(): Boolean = serviceOrNull()?.performHomeAction() ?: false

    fun performRecents(): Boolean = serviceOrNull()?.performRecentsAction() ?: false

    fun performScroll(forward: Boolean, steps: Int = 1): Boolean =
        serviceOrNull()?.performScrollAction(forward, steps) ?: false

    fun performSwipe(direction: String): Boolean = serviceOrNull()?.performSwipeGesture(direction) ?: false

    fun performTapRatio(xRatio: Float, yRatio: Float): Boolean =
        serviceOrNull()?.performTapGestureRatio(xRatio, yRatio) ?: false

    fun clickNodeByText(targetText: String): Boolean =
        serviceOrNull()?.clickNodeMatchingText(targetText) ?: false

    fun highlightTextOnScreen(targetText: String): HighlightedScreenMatch? =
        serviceOrNull()?.highlightNodeMatchingText(targetText)

    fun captureVisibleUiSummaryOnRequest(): String? =
        serviceOrNull()?.collectVisibleUiSummary()

    fun emergencyStopAllActions() {
        serviceOrNull()?.cancelPendingActions()
        _isExecutingAction.value = false
        _lastActionFeedback.value = "Alle Bedienungshilfe-Aktionen gestoppt."
    }
}
